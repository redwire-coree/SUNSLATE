package app.sunslate.planner

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.sunslate.planner.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Runs against the real SQLite database on a device or emulator. It replaces that install's data. */
@RunWith(AndroidJUnit4::class)
class StoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = Store.get(context)
    private val today = LocalDate.now()

    private fun <T> await(start: ((T) -> Unit) -> Unit): T {
        val latch = CountDownLatch(1)
        var out: T? = null
        start { out = it; latch.countDown() }
        assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        @Suppress("UNCHECKED_CAST") return out as T
    }
    private fun settle() = await<Unit> { done -> store.write({ done(Unit) }) }
    private fun empty() = JSONObject().put("app", "sunslate").put("version", 2).also { root ->
        Backup.tableNames.forEach { root.put(it, org.json.JSONArray()) }
    }
    private fun restore(text: String): Boolean {
        val (backup, problem) = store.parse(text)
        assertNull(problem)
        return await { done -> store.restore(backup!!, done) }
    }
    private fun export(): String = await { done -> store.export { done(it!!) } }

    @Before fun clear() { assertTrue(restore(empty().toString())) }

    private fun repeating() = Task("t1", "Water plants", day = today, repeat = Repeat.DAILY, created = today)

    @Test fun completingTwiceMakesOneNextOccurrenceAndUndoRemovesIt() {
        store.save(repeating())
        store.setDone("t1", true)
        store.setDone("t1", true)
        settle()
        assertEquals(2, store.data.tasks.size)
        store.setDone("t1", false)
        settle()
        assertEquals(listOf("t1"), store.data.tasks.map { it.id })
    }

    @Test fun undoKeepsACompletedNextOccurrence() {
        store.save(repeating())
        store.setDone("t1", true)
        settle()
        val next = store.data.tasks.first { it.id != "t1" }
        store.setDone(next.id, true) // still tomorrow's work, so nothing happens
        settle()
        assertNull(store.data.tasks.first { it.id == next.id }.doneOn)
        store.save(next.copy(day = today))
        store.setDone(next.id, true)
        store.setDone("t1", false)
        settle()
        assertNotNull(store.data.tasks.first { it.id == next.id }.doneOn)
        store.setDone("t1", true)
        settle()
        assertEquals(3, store.data.tasks.size) // first, second (done) and the second's next; no duplicate
    }

    @Test fun deletingAHabitRemovesItsHistory() {
        store.saveHabit("h1", "Read", 127, today)
        store.toggleHabit("h1", today)
        store.delete("habits", "h1")
        settle()
        val json = JSONObject(export())
        assertEquals(0, json.getJSONArray("habit_log").length())
        assertEquals(0, json.getJSONArray("habit_schedule").length())
    }

    @Test fun exportThenRestoreBringsBackDataAndSettings() {
        val prefs = context.getSharedPreferences("settings", 0)
        prefs.edit().putString("name", "Tester").putInt("workStart", 600).putInt("workEnd", 960).commit()
        store.save(repeating())
        store.save(Event("e1", "Class", today, 540, 600, Repeat.WEEKLY))
        store.saveHabit("h1", "Read", 21, today)
        store.saveNote("n1", "Line one\nLine two")
        settle()
        val before = store.data
        val file = export()
        assertTrue(restore(empty().toString()))
        prefs.edit().clear().commit()
        assertTrue(store.data.tasks.isEmpty())
        assertTrue(restore(file))
        assertEquals(before, store.data)
        assertEquals("Tester", prefs.getString("name", ""))
        assertEquals(600, prefs.getInt("workStart", 0))
    }

    @Test fun aRejectedFileLeavesDataAlone() {
        store.save(repeating())
        settle()
        assertNotNull(store.parse("{not json").second)
        assertNotNull(store.parse("""{"app":"sunslate","version":1}""").second)
        assertEquals(1, store.data.tasks.size)
    }

    @Test fun aFailureDuringRestoreRollsBack() {
        store.save(repeating())
        settle()
        // Passes no validation on purpose: the second row breaks the primary key inside the transaction.
        val row = mapOf<String, Any?>("id" to "x", "title" to "X", "notes" to "", "priority" to 0, "duration" to 30,
            "repeat" to 0, "remind" to 0, "created" to today.toEpochDay())
        val bad = Store.Parsed(Backup.tableNames.associateWith { if (it == "tasks") listOf(row, row) else emptyList() }, emptyMap())
        assertFalse(await { done -> store.restore(bad, done) })
        assertEquals(listOf("t1"), store.data.tasks.map { it.id })
    }

    @Test fun aVersionOneBackupStillRestores() {
        val old = empty().put("version", 1)
        old.getJSONArray("notes").put(JSONObject().put("id", "n").put("body", "Old note").put("updated", 1L))
        assertTrue(restore(old.toString()))
        assertEquals("Old note", store.data.notes.single().body)
    }
}
