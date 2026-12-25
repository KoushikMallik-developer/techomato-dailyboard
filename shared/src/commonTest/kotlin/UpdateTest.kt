import com.techomato.dailyboard.app.Update
import com.techomato.dailyboard.app.newerBuild
import kotlin.test.*

class UpdateTest {
    @Test fun onlyAHigherBuildCountsAsNew() {
        val file = """{"versionCode":101,"versionName":"1.0.1","size":11495613,"released":"2026-12-26"}"""
        assertEquals(Update(101, "1.0.1"), newerBuild(file, 100))
        assertNull(newerBuild(file, 101))
        assertNull(newerBuild(file, 102))
        assertFailsWith<Exception> { newerBuild("<html>not found</html>", 100) }
        assertFailsWith<Exception> { newerBuild("""{"versionName":"1.0.1"}""", 100) }
    }
}
