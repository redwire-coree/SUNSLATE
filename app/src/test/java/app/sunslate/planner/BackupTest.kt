package app.sunslate.planner

import app.sunslate.planner.core.Backup
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val task = mapOf<String, Any?>("id" to "t", "title" to "T", "notes" to "", "priority" to 0,
        "duration" to 30, "repeat" to 0, "remind" to 0, "created" to 20000)
    private fun tables(vararg change: Pair<String, List<Map<String, Any?>>?>) =
        Backup.tableNames.associateWith<String, List<Map<String, Any?>>?> { emptyList() } + change
    private fun problem(vararg change: Pair<String, List<Map<String, Any?>>?>, version: Any? = 2) =
        Backup.problem("sunslate", version, tables(*change))

    @Test fun acceptsCurrentAndVersionOne() {
        assertNull(problem("tasks" to listOf(task)))
        assertNull(problem("tasks" to listOf(task), version = 1))
    }
    @Test fun rejectsWrongAppAndNewerVersion() {
        assertNotNull(Backup.problem("other", 2, tables()))
        assertTrue(problem(version = 3)!!.contains("newer"))
        assertNotNull(problem(version = "2"))
    }
    @Test fun rejectsMissingTableFieldTypeAndRange() {
        assertNotNull(problem("notes" to null))
        assertNotNull(problem("tasks" to listOf(task - "title")))
        assertNotNull(problem("tasks" to listOf(task + ("priority" to "high"))))
        assertNotNull(problem("tasks" to listOf(task + ("priority" to 9))))
        assertNotNull(problem("tasks" to listOf(task + ("start" to 1440))))
        assertNotNull(problem("tasks" to listOf(task + ("evil) --" to 1))))
    }
    @Test fun rejectsDuplicatesAndBrokenRelations() {
        assertNotNull(problem("tasks" to listOf(task, task)))
        assertNotNull(problem("habit_log" to listOf(mapOf("habit_id" to "gone", "day" to 1))))
    }
    @Test fun rejectsBackwardsEvent() {
        val e = mapOf<String, Any?>("id" to "e", "title" to "E", "day" to 1, "start" to 600, "end" to 600,
            "repeat" to 0, "block" to 0, "remind" to 0)
        assertNotNull(problem("events" to listOf(e)))
    }
    @Test fun settingsAreFiltered() {
        val s = Backup.settings(mapOf("name" to "A", "workStart" to 600, "workEnd" to 500, "sound" to true, "x" to 1))
        assertEquals(mapOf("name" to "A", "sound" to true), s)
    }
}
