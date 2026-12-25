import com.techomato.dailyboard.data.State
import com.techomato.dailyboard.data.Task
import com.techomato.dailyboard.data.encode
import com.techomato.dailyboard.sync.blobRows
import com.techomato.dailyboard.sync.fromRecords
import com.techomato.dailyboard.sync.oldWebData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportTest {
    @Test fun oldSaveBecomesRowsThatStillNeedSending() {
        val old = State().apply { personal = mutableListOf(Task(id = 7, t = "Pay rent")); cur = "$" }
        val rows = blobRows(old.encode())
        assertTrue(rows.all { it.dirty && it.ver == 0L })
        val back = fromRecords(rows.associate { it.k to it.json!! })!!
        assertEquals(listOf("Pay rent"), back.personal.map { it.t })
        assertEquals("$", back.cur)
    }

    @Test fun oldWebStorageIsBroughtOver() {
        val old = mapOf(
            "dailyboard:rec" to """{"notes/5":{"k":"notes/5","json":"{\"id\":5}","ver":3,"base":null,"dirty":1}}""",
            "dailyboard:kv" to """{"owner":"u1","cursor":"9"}""",
        )
        val (rows, kv) = oldWebData(old::get)!!
        assertEquals("""{"id":5}""", rows.single().json)
        assertEquals(3L to true, rows.single().ver to rows.single().dirty)
        assertEquals("u1", kv["owner"])

        val blob = mapOf("techomato-lifeboard:v2" to State().apply { cur = "$" }.encode(), "techomato-lifeboard:v2:uid" to "u2")
        assertEquals("u2", oldWebData(blob::get)!!.second["owner"])
        assertNull(oldWebData { null })
    }

    @Test fun unreadableSaveIsNotTurnedIntoAnEmptyBoard() {
        assertFails { blobRows("{broken") }
    }
}
