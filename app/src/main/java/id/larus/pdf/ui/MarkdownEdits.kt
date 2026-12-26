package id.larus.pdf.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange

/** Puts [marker] on both sides of the selection, or takes it away if it is already there. */
fun TextFieldState.toggleAround(marker: String) = edit {
    val start = selection.min
    val end = selection.max
    val size = marker.length
    val isMarked = start >= size && end + size <= length &&
        asCharSequence().substring(start - size, start) == marker &&
        asCharSequence().substring(end, end + size) == marker
    if (isMarked) {
        replace(end, end + size, "")
        replace(start - size, start, "")
        selection = TextRange(start - size, end - size)
    } else {
        replace(end, end, marker)
        replace(start, start, marker)
        selection = TextRange(start + size, end + size)
    }
}

/** Starts every selected line with [prefix], or takes it away if all of them have it. */
fun TextFieldState.toggleLines(prefix: String) = changeLines { lines ->
    if (lines.all { it.startsWith(prefix) }) {
        lines.map { it.removePrefix(prefix) }
    } else {
        lines.map { if (it.startsWith(prefix)) it else prefix + it }
    }
}

/** Steps through no heading, #, ## and ###, following the first selected line. */
fun TextFieldState.cycleHeading() = changeLines { lines ->
    val level = HeadingMark.find(lines.first())?.value?.trim()?.length ?: 0
    val mark = if (level >= 3) "" else "#".repeat(level + 1) + " "
    lines.map { mark + it.replace(HeadingMark, "") }
}

private fun TextFieldState.changeLines(change: (List<String>) -> List<String>) = edit {
    val all = asCharSequence().toString()
    val wasCollapsed = selection.collapsed
    val cursorFromEnd = length - selection.max
    val start = if (selection.min == 0) 0 else all.lastIndexOf('\n', selection.min - 1) + 1
    val end = all.indexOf('\n', selection.max).let { if (it < 0) all.length else it }
    val changed = change(all.substring(start, end).split('\n')).joinToString("\n")
    replace(start, end, changed)
    val cursor = (length - cursorFromEnd).coerceAtLeast(start)
    selection = if (wasCollapsed) TextRange(cursor) else TextRange(start, start + changed.length)
}

private val HeadingMark = Regex("^#{1,6} ")
