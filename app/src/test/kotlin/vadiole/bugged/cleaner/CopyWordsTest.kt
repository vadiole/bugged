package vadiole.bugged.cleaner

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CopyWordsTest {
    private val words = CopyWords(File("src/main/assets/copy-words.txt").readText())

    @Test
    fun cases() {
        val failures = File("src/test/resources/copy-words-cases.txt").readLines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('\t')
                val expected = parts[0][1] == '+'
                val actual = if (parts[0][0] == 'l') words.isLabel(parts[2]) else words.isToast(parts[2])
                if (actual == expected) null else line
            }
        assertEquals("", failures.joinToString("\n"))
    }
}
