package id.larus.pdf

import id.larus.pdf.files.TextFiles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Saving replaces someone's file, so the tests run against a real directory. */
class TextFilesTest {

    @get:Rule
    val disk = TemporaryFolder()

    private fun file(content: String) = File(disk.root, "a.md").apply { writeText(content) }

    @Test
    fun `saving replaces the text and leaves nothing else behind`() {
        val file = file("old")
        val saved = TextFiles.save(file, "new é", TextFiles.read(file))
        assertEquals(file, saved)
        assertEquals("new é", file.readText())
        assertEquals(listOf("a.md"), disk.root.list()!!.toList())
    }

    @Test
    fun `windows line endings survive an edit`() {
        val file = file("one\r\ntwo\r\n")
        val opened = TextFiles.read(file)
        assertEquals("one\ntwo\n", opened.text)
        TextFiles.save(file, opened.text + "three\n", opened)
        assertEquals("one\r\ntwo\r\nthree\r\n", file.readText())
    }

    @Test
    fun `mixed line endings are left exactly as they were`() {
        val file = file("one\r\ntwo\n")
        val opened = TextFiles.read(file)
        TextFiles.save(file, opened.text, opened)
        assertEquals("one\r\ntwo\n", file.readText())
    }

    @Test
    fun `a file changed elsewhere is not overwritten`() {
        val file = file("old")
        val opened = TextFiles.read(file)
        file.writeText("someone else's")
        val saved = TextFiles.save(file, "mine", opened)
        assertEquals("a 2.md", saved.name)
        assertEquals("mine", saved.readText())
        assertEquals("someone else's", file.readText())
    }

    @Test
    fun `text that is not utf-8 is refused`() {
        val bytes = byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())
        val file = File(disk.root, "latin.md").apply { writeBytes(bytes) }
        assertThrows(IOException::class.java) { TextFiles.read(file) }
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test
    fun `a failed save keeps the old text`() {
        val file = file("old")
        val opened = TextFiles.read(file)
        disk.root.setWritable(false)
        assumeTrue(!disk.root.canWrite())
        try {
            assertThrows(IOException::class.java) { TextFiles.save(file, "new", opened) }
        } finally {
            disk.root.setWritable(true)
        }
        assertEquals("old", file.readText())
    }
}
