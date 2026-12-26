package id.larus.pdf

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import id.larus.pdf.ui.cycleHeading
import id.larus.pdf.ui.toggleAround
import id.larus.pdf.ui.toggleLines
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownEditsTest {

    private fun field(text: String, start: Int, end: Int = start) =
        TextFieldState(text, TextRange(start, end))

    private fun TextFieldState.assertIs(text: String, start: Int, end: Int = start) {
        assertEquals(text, this.text.toString())
        assertEquals(TextRange(start, end), selection)
    }

    @Test
    fun `bold goes on and comes off again`() {
        val field = field("a word b", 2, 6)
        field.toggleAround("**")
        field.assertIs("a **word** b", 4, 8)
        field.toggleAround("**")
        field.assertIs("a word b", 2, 6)
    }

    @Test
    fun `with nothing selected the cursor lands between the marks`() {
        val field = field("", 0)
        field.toggleAround("**")
        field.assertIs("****", 2)
    }

    @Test
    fun `a list covers every selected line and no other`() {
        val field = field("one\ntwo\nthree", 1, 5)
        field.toggleLines("- ")
        field.assertIs("- one\n- two\nthree", 0, 11)
        field.toggleLines("- ")
        field.assertIs("one\ntwo\nthree", 0, 7)
    }

    @Test
    fun `the cursor keeps its place in the line`() {
        val field = field("one\ntwo", 5)
        field.toggleLines("> ")
        field.assertIs("one\n> two", 7)
    }

    @Test
    fun `heading steps through three levels and back to none`() {
        val field = field("title\nbody", 5)
        listOf("# title", "## title", "### title", "title").forEach {
            field.cycleHeading()
            field.assertIs("$it\nbody", it.length)
        }
    }
}
