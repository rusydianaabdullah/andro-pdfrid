package id.larus.pdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemMarker
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import org.commonmark.node.Text as TextNode

private val MarkdownParser: Parser by lazy {
    Parser.builder()
        .extensions(
            listOf(
                TablesExtension.create(),
                StrikethroughExtension.create(),
                TaskListItemsExtension.create(),
            )
        )
        .build()
}

private fun Node.children(): List<Node> = generateSequence(firstChild) { it.next }.toList()

/** A Markdown document laid out for reading. Lazy by block, so a long one opens at once. */
@Composable
fun MarkdownText(text: String) {
    val blocks = remember(text) { MarkdownParser.parse(text).children() }
    SelectionContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(blocks) { Block(it) }
        }
    }
}

@Composable
private fun Blocks(parent: Node, spacing: Int = 8) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing.dp)) {
        parent.children().forEach { Block(it) }
    }
}

@Composable
private fun Block(node: Node) {
    when (node) {
        is Heading -> Column {
            Inline(node, headingStyle(node.level).copy(fontWeight = FontWeight.Bold))
            if (node.level <= 2) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        is BulletList -> Items(node) { "•" }
        is OrderedList -> Items(node) { index -> "${(node.markerStartNumber ?: 1) + index}." }
        is FencedCodeBlock -> CodeBlock(node.literal)
        is IndentedCodeBlock -> CodeBlock(node.literal)
        // Shown as written: running a page's HTML is a browser's job, hiding it would lose text.
        is HtmlBlock -> CodeBlock(node.literal)
        is BlockQuote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp))
            )
            Box(Modifier.padding(start = 12.dp)) { Blocks(node) }
        }
        is ThematicBreak -> HorizontalDivider()
        is TableBlock -> Table(node)
        is TaskListItemMarker -> Unit
        else -> Inline(node, MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun headingStyle(level: Int): TextStyle = when (level) {
    1 -> MaterialTheme.typography.headlineSmall
    2 -> MaterialTheme.typography.titleLarge
    3 -> MaterialTheme.typography.titleMedium
    else -> MaterialTheme.typography.titleSmall
}

@Composable
private fun Items(list: Node, marker: (Int) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.children().forEachIndexed { index, item ->
            val task = item.firstChild as? TaskListItemMarker
            Row {
                Text(
                    when (task?.isChecked) {
                        true -> "☑"
                        false -> "☐"
                        null -> marker(index)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 4.dp, end = 8.dp),
                )
                Blocks(item, spacing = 6)
            }
        }
    }
}

@Composable
private fun CodeBlock(code: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            // Scrolled sideways rather than wrapped: indentation is part of what code says.
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Text(
            code.trimEnd('\n'),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            softWrap = false,
        )
    }
}

@Composable
private fun Table(table: TableBlock) {
    val rows = table.children().flatMap { it.children() }.filterIsInstance<TableRow>()
    val columns = rows.maxOfOrNull { it.children().size } ?: return
    val line = MaterialTheme.colorScheme.outlineVariant
    // Built column by column, which is what keeps every cell in a column equally wide.
    Row(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, line)) {
        repeat(columns) { column ->
            Column(Modifier.width(IntrinsicSize.Max)) {
                rows.forEach { row ->
                    val cell = row.children().getOrNull(column) as? TableCell
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .border(0.5.dp, line)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (cell != null) {
                            Inline(
                                cell,
                                MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (cell.isHeader) FontWeight.Bold else null,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Inline(node: Node, style: TextStyle) {
    val link = MaterialTheme.colorScheme.primary
    val code = MaterialTheme.colorScheme.surfaceVariant
    Text(remember(node, link, code) { inlineText(node, link, code) }, style = style)
}

internal fun inlineText(parent: Node, link: Color, code: Color): AnnotatedString =
    buildAnnotatedString { parent.children().forEach { appendInline(it, link, code) } }

private fun AnnotatedString.Builder.appendInline(node: Node, link: Color, code: Color) {
    fun children() = node.children().forEach { appendInline(it, link, code) }
    when (node) {
        is TextNode -> append(node.literal)
        is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) {
            append(node.literal)
        }
        is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children() }
        is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children() }
        is Strikethrough ->
            withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { children() }
        is Link -> {
            val style = SpanStyle(color = link, textDecoration = TextDecoration.Underline)
            // Only addresses another app can take: a relative path would crash the tap.
            if (LinkSchemes.any { node.destination.startsWith(it, ignoreCase = true) }) {
                withLink(LinkAnnotation.Url(node.destination, TextLinkStyles(style))) {
                    children()
                }
            } else {
                withStyle(style) { children() }
            }
        }
        // Pictures would mostly have to come from the network, which this app does not have.
        is Image -> {
            append("🖼 ")
            children()
        }
        is HtmlInline -> append(node.literal)
        is SoftLineBreak -> append(' ')
        is HardLineBreak -> append('\n')
        else -> children()
    }
}

private val LinkSchemes = listOf("https://", "http://", "mailto:")
