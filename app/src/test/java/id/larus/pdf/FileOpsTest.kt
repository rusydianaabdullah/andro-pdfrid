package id.larus.pdf

import id.larus.pdf.files.FileItem
import id.larus.pdf.files.FileOps
import id.larus.pdf.files.Listing
import id.larus.pdf.files.Outline
import id.larus.pdf.files.Placement
import id.larus.pdf.files.SortBy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/** These functions delete people's files, so the tests run against a real directory. */
class FileOpsTest {

    @get:Rule
    val disk = TemporaryFolder()

    private lateinit var from: File
    private lateinit var to: File

    @Before
    fun setUp() {
        from = disk.newFolder("from")
        to = disk.newFolder("to")
    }

    private fun place(source: File, target: File, placement: Placement) =
        runBlocking { FileOps.place(source, target, placement) }

    @Test
    fun `copy keeps the source and the contents`() {
        val source = File(from, "a.txt").apply { writeText("hello") }
        val copy = place(source, to, Placement.Copy)!!
        assertEquals("hello", copy.readText())
        assertTrue(source.exists())
    }

    @Test
    fun `nothing is overwritten by a copy or a move`() {
        val existing = File(to, "a.txt").apply { writeText("old") }
        val source = File(from, "a.txt").apply { writeText("new") }
        assertEquals("a 2.txt", place(source, to, Placement.Copy)!!.name)
        assertEquals("a 3.txt", place(source, to, Placement.Move)!!.name)
        assertEquals("old", existing.readText())
        assertFalse(source.exists())
    }

    @Test
    fun `copying into the same folder makes a second one`() {
        val folder = File(from, "v1.0").apply { mkdir() }
        assertEquals("v1.0 2", place(folder, from, Placement.Copy)!!.name)
    }

    @Test
    fun `moving into the same folder changes nothing`() {
        val source = File(from, "a.txt").apply { writeText("x") }
        assertEquals(source, place(source, from, Placement.Move))
        assertEquals(listOf("a.txt"), from.list()!!.toList())
    }

    @Test
    fun `a folder cannot go inside itself`() {
        val inner = File(from, "inner").apply { mkdir() }
        assertNull(place(from, inner, Placement.Move))
        assertNull(place(from, from, Placement.Copy))
        assertTrue(inner.isDirectory)
    }

    @Test
    fun `a similar name is not mistaken for a parent`() {
        val sibling = disk.newFolder("from-other")
        assertTrue(FileOps.canPlace(from, sibling))
    }

    @Test
    fun `folders are copied whole, hidden files included`() {
        File(from, "deep/er").mkdirs()
        File(from, "deep/er/.hidden").writeText("h")
        val copy = place(File(from, "deep"), to, Placement.Copy)!!
        assertEquals("h", File(copy, "er/.hidden").readText())
    }

    @Test
    fun `an unreadable folder fails the copy and leaves no half behind`() {
        val locked = File(from, "f/locked").apply { mkdirs() }
        assumeTrue(locked.setReadable(false) && locked.listFiles() == null)
        assertNull(place(File(from, "f"), to, Placement.Copy))
        assertTrue(to.list()!!.isEmpty())
        locked.setReadable(true)
    }

    @Test
    fun `cancelling removes the partial copy and keeps the source`() {
        val source = File(from, "big").apply { writeBytes(ByteArray(1_000_000)) }
        val thrown = runCatching {
            runBlocking {
                FileOps.place(source, to, Placement.Copy) { throw CancellationException() }
            }
        }.exceptionOrNull()
        assertTrue(thrown is CancellationException)
        assertTrue(to.list()!!.isEmpty())
        assertEquals(1_000_000, source.length())
    }

    @Test
    fun `deleting a link leaves what it points at`() {
        val kept = File(to, "kept.txt").apply { writeText("x") }
        Files.createSymbolicLink(File(from, "link").toPath(), to.toPath())
        assertTrue(FileOps.deleteTree(from))
        assertFalse(from.exists())
        assertTrue(kept.exists())
    }

    @Test
    fun `rename refuses taken and unsafe names`() {
        val file = File(from, "a.txt").apply { writeText("a") }
        File(from, "b.txt").writeText("b")
        listOf("b.txt", "", "  ", "..", "../x", "x/y").forEach {
            assertNull(it, FileOps.rename(file, it))
        }
        assertNotNull(FileOps.rename(file, "c.txt"))
        assertEquals("b", File(from, "b.txt").readText())
    }

    @Test
    fun `selecting a folder and its contents acts on the folder once`() {
        val folder = File(from, "f")
        val files = listOf(File(folder, "x"), folder, File(from, "f2"))
        assertEquals(listOf(folder, File(from, "f2")), Outline.topLevel(files))
    }

    @Test
    fun `expanded folders open in place, folders first, hidden files hidden`() {
        val folder = File(from, "z").apply { mkdir() }
        File(folder, "child.txt").writeText("")
        File(from, "a.txt").writeText("")
        File(from, ".secret").writeText("")
        val listings = listOf(from, folder).associate { parent ->
            parent.path to Listing(parent.listFiles()!!.map(FileItem::of))
        }
        fun names(expanded: Set<String>, showHidden: Boolean = false) =
            Outline.rows(from.path, listings, expanded, SortBy.Name, showHidden)
                .map { it.item.name to it.depth }
        assertEquals(listOf("z" to 0, "a.txt" to 0), names(emptySet()))
        assertEquals(
            listOf("z" to 0, "child.txt" to 1, "a.txt" to 0), names(setOf(folder.path)),
        )
        assertEquals(3, names(emptySet(), showHidden = true).size)
    }
}
