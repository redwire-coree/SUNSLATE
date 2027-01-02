package app.sunslate.planner

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import app.sunslate.planner.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

data class Note(val id: String, val body: String, val updated: Long)
data class Snapshot(
    val tasks: List<Task> = emptyList(), val events: List<Event> = emptyList(),
    val habits: List<Habit> = emptyList(), val notes: List<Note> = emptyList(),
)

private val TABLES = linkedMapOf(
    "tasks" to "id TEXT PRIMARY KEY, title TEXT NOT NULL, notes TEXT NOT NULL, priority INTEGER NOT NULL, due INTEGER, day INTEGER, start INTEGER, duration INTEGER NOT NULL, repeat INTEGER NOT NULL, remind INTEGER NOT NULL, done_on INTEGER, created INTEGER NOT NULL, spawned_id TEXT",
    "events" to "id TEXT PRIMARY KEY, title TEXT NOT NULL, day INTEGER NOT NULL, start INTEGER NOT NULL, \"end\" INTEGER NOT NULL, repeat INTEGER NOT NULL, block INTEGER NOT NULL, remind INTEGER NOT NULL",
    "habits" to "id TEXT PRIMARY KEY, name TEXT NOT NULL, created INTEGER NOT NULL",
    "habit_schedule" to "habit_id TEXT NOT NULL REFERENCES habits(id) ON DELETE CASCADE, from_day INTEGER NOT NULL, mask INTEGER NOT NULL, PRIMARY KEY(habit_id, from_day)",
    "habit_log" to "habit_id TEXT NOT NULL REFERENCES habits(id) ON DELETE CASCADE, day INTEGER NOT NULL, PRIMARY KEY(habit_id, day)",
    "notes" to "id TEXT PRIMARY KEY, body TEXT NOT NULL, updated INTEGER NOT NULL",
)

/** All database access runs on one background thread; the UI reads an immutable snapshot. */
class Store private constructor(private val app: Context) : SQLiteOpenHelper(app, "sunslate.db", null, 1) {
    companion object {
        @Volatile private var instance: Store? = null
        fun get(c: Context) = instance ?: synchronized(this) {
            instance ?: Store(c.applicationContext).also { instance = it }
        }
        fun newId() = UUID.randomUUID().toString()
    }

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    var data = Snapshot(); private set
    var loaded = false; private set
    var onChange: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
    override fun onCreate(db: SQLiteDatabase) {
        TABLES.forEach { (name, cols) -> db.execSQL("CREATE TABLE $name ($cols)") }
        db.execSQL("CREATE INDEX tasks_day ON tasks(day)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit // version 1

    /** Runs [work] in one transaction, reloads, reschedules reminders, then notifies the UI. */
    fun write(done: () -> Unit = {}, work: (SQLiteDatabase) -> Unit = {}) {
        io.execute {
            var error: String? = null
            try {
                val db = writableDatabase
                db.beginTransaction()
                try { work(db); db.setTransactionSuccessful() } finally { db.endTransaction() }
            } catch (e: Exception) { error = "That change could not be saved." }
            try {
                val snap = load()
                runCatching { Reminders.sync(app, snap) } // a reminder problem must not hide saved changes
                runCatching { TodayWidget.refresh(app, snap) }
                main.post {
                    val changed = !loaded || snap != data
                    data = snap; loaded = true
                    if (changed) onChange?.invoke()
                    error?.let { onError?.invoke(it) }; done()
                }
            } catch (e: Exception) {
                main.post { onError?.invoke("Your data could not be loaded."); done() }
            }
        }
    }

    /** Reads on the database thread and waits. Never call it from that thread or the main one. */
    fun snapshot(): Snapshot = io.submit(java.util.concurrent.Callable { load() }).get()

    private fun <T> rows(sql: String, map: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(map(c)) } }

    private fun Cursor.day(i: Int) = if (isNull(i)) null else LocalDate.ofEpochDay(getLong(i))

    private fun load(): Snapshot {
        val schedules = rows("SELECT habit_id, from_day, mask FROM habit_schedule") { it.getString(0) to Schedule(it.day(1)!!, it.getInt(2)) }.groupBy({ it.first }, { it.second })
        val logs = rows("SELECT habit_id, day FROM habit_log") { it.getString(0) to it.day(1)!! }.groupBy({ it.first }, { it.second })
        return Snapshot(
            rows("SELECT id,title,notes,priority,due,day,start,duration,repeat,remind,done_on,created,spawned_id FROM tasks ORDER BY created, rowid") {
                Task(it.getString(0), it.getString(1), it.getString(2), it.getInt(3), it.day(4), it.day(5),
                    if (it.isNull(6)) null else it.getInt(6), it.getInt(7), Repeat.entries[it.getInt(8)],
                    it.getInt(9) == 1, it.day(10), it.day(11)!!, it.getString(12))
            },
            rows("SELECT id,title,day,start,\"end\",repeat,block,remind FROM events ORDER BY start") {
                Event(it.getString(0), it.getString(1), it.day(2)!!, it.getInt(3), it.getInt(4),
                    Repeat.entries[it.getInt(5)], it.getInt(6) == 1, it.getInt(7) == 1)
            },
            rows("SELECT id,name,created FROM habits ORDER BY rowid") {
                val id = it.getString(0)
                Habit(id, it.getString(1), it.day(2)!!, schedules[id].orEmpty(), logs[id].orEmpty().toSet())
            },
            rows("SELECT id,body,updated FROM notes ORDER BY updated DESC") { Note(it.getString(0), it.getString(1), it.getLong(2)) },
        )
    }

    private fun SQLiteDatabase.upsert(table: String, id: String, v: ContentValues) {
        if (update(table, v, "id=?", arrayOf(id)) == 0) { v.put("id", id); insertOrThrow(table, null, v) }
    }

    private fun put(db: SQLiteDatabase, t: Task) = db.upsert("tasks", t.id, ContentValues().apply {
        put("title", t.title); put("notes", t.notes); put("priority", t.priority)
        put("due", t.due?.toEpochDay()); put("day", t.day?.toEpochDay()); put("start", t.start)
        put("duration", t.duration); put("repeat", t.repeat.ordinal); put("remind", if (t.remind) 1 else 0)
        put("done_on", t.doneOn?.toEpochDay()); put("created", t.created.toEpochDay()); put("spawned_id", t.spawnedId)
    })

    fun save(t: Task) = write { put(it, t) }
    fun saveAll(ts: List<Task>) = write { db -> ts.forEach { put(db, it) } }
    fun delete(table: String, id: String) = write { it.delete(table, "id=?", arrayOf(id)) }

    /** The rules live in [Completion]; this only applies the change inside one transaction. */
    fun setDone(id: String, done: Boolean, finished: () -> Unit = {}) = write(finished) { db ->
        val all = load().tasks
        val t = all.find { it.id == id } ?: return@write
        val change = (if (done) Completion.complete(t, LocalDate.now(), ::newId)
            else Completion.undo(t, all.find { it.id == t.spawnedId })) ?: return@write
        change.remove?.let { db.delete("tasks", "id=?", arrayOf(it)) }
        change.add?.let { put(db, it) }
        put(db, change.task)
    }

    fun save(e: Event) = write {
        it.upsert("events", e.id, ContentValues().apply {
            put("title", e.title); put("day", e.day.toEpochDay()); put("start", e.start); put("\"end\"", e.end)
            put("repeat", e.repeat.ordinal); put("block", if (e.block) 1 else 0); put("remind", if (e.remind) 1 else 0)
        })
    }

    fun saveHabit(id: String, name: String, mask: Int, created: LocalDate) = write { db ->
        val isNew = load().habits.none { it.id == id }
        db.upsert("habits", id, ContentValues().apply { put("name", name); put("created", created.toEpochDay()) })
        // A new schedule version applies from today, so past days keep the schedule they had.
        val from = if (isNew) created else LocalDate.now()
        db.insertWithOnConflict("habit_schedule", null, ContentValues().apply {
            put("habit_id", id); put("from_day", from.toEpochDay()); put("mask", mask)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun toggleHabit(id: String, day: LocalDate) = write { db ->
        val args = arrayOf(id, day.toEpochDay().toString())
        if (db.delete("habit_log", "habit_id=? AND day=?", args) == 0)
            db.insertOrThrow("habit_log", null, ContentValues().apply { put("habit_id", id); put("day", day.toEpochDay()) })
    }

    fun saveNote(id: String, body: String) = write { db ->
        if (body.isBlank()) db.delete("notes", "id=?", arrayOf(id))
        else db.upsert("notes", id, ContentValues().apply { put("body", body); put("updated", System.currentTimeMillis()) })
    }

    private fun prefs() = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun export(done: (String?) -> Unit) = io.execute {
        val json = runCatching {
            val root = JSONObject().put("app", Backup.APP).put("version", Backup.VERSION)
            root.put("settings", JSONObject(Backup.settings(prefs().all)))
            TABLES.keys.forEach { table ->
                val arr = JSONArray()
                rows("SELECT * FROM $table") { c ->
                    JSONObject().also { o ->
                        for (i in 0 until c.columnCount) if (!c.isNull(i)) {
                            if (c.getType(i) == Cursor.FIELD_TYPE_INTEGER) o.put(c.getColumnName(i), c.getLong(i))
                            else o.put(c.getColumnName(i), c.getString(i))
                        }
                    }
                }.forEach { arr.put(it) }
                root.put(table, arr)
            }
            root.toString(2)
        }.getOrNull()
        main.post { done(json) }
    }

    /** A backup that has passed every check and is safe to restore. */
    class Parsed(val tables: Map<String, List<Map<String, Any?>>>, val settings: Map<String, Any>)

    /** Returns the checked backup, or a sentence saying why it cannot be used. Touches no data. */
    fun parse(text: String): Pair<Parsed?, String?> = runCatching<Pair<Parsed?, String?>> {
        val root = JSONObject(text)
        fun map(o: JSONObject) = o.keys().asSequence().associateWith<String, Any?> { k -> o.get(k).takeIf { it != JSONObject.NULL } }
        val tables = Backup.tableNames.associateWith { name ->
            root.optJSONArray(name)?.let { a -> List(a.length()) { map(a.getJSONObject(it)) } }
        }
        val problem = Backup.problem(root.opt("app"), root.opt("version"), tables)
        if (problem != null) null to problem
        else Parsed(tables.mapValues { it.value!! }, root.optJSONObject("settings")?.let { Backup.settings(map(it)) }.orEmpty()) to null
    }.getOrElse { null to "The file is damaged or is not a Sunslate backup." }

    /** Replaces everything. It is one transaction, so a failure leaves the current data untouched. */
    fun restore(backup: Parsed, done: (Boolean) -> Unit) = io.execute {
        val ok = runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                TABLES.keys.reversed().forEach { db.delete(it, null, null) }
                TABLES.keys.forEach { table ->
                    backup.tables.getValue(table).forEach { row ->
                        val v = ContentValues()
                        row.forEach { (k, x) ->
                            val key = if (k == "end") "\"end\"" else k // names were checked against the format
                            when (x) { null -> Unit; is Number -> v.put(key, x.toLong()); else -> v.put(key, x.toString()) }
                        }
                        db.insertOrThrow(table, null, v)
                    }
                }
                load() // a last check before committing
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }.isSuccess
        if (ok) prefs().edit().apply {
            backup.settings.forEach { (k, x) ->
                when (x) { is Boolean -> putBoolean(k, x); is Int -> putInt(k, x); is String -> putString(k, x) }
            }
        }.commit()
        main.post { write({ done(ok) }) }
    }
}
