package id.larus.pdf.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import id.larus.pdf.R
import java.io.File

/**
 * Editing a Markdown file. A screen of its own rather than part of the preview dialog: a
 * dialog's window does not reliably make room for the keyboard on every Android version.
 */
@Composable
fun EditorScreen(file: File, viewModel: EditorViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val state = viewModel.state
    val editing = state as? EditorState.Editing
    val isChanged by remember(editing) { derivedStateOf { editing?.isChanged == true } }
    var isPreviewing by rememberSaveable { mutableStateOf(false) }
    var isLeaving by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(file) { viewModel.open(file) }
    LaunchedEffect(viewModel.message) {
        viewModel.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.messageShown()
        }
    }
    LifecycleStartEffect(viewModel) {
        onStopOrDispose { viewModel.keepDraft() }
    }

    fun close() {
        viewModel.close()
        onClose()
    }

    fun leave() {
        if (isChanged) isLeaving = true else close()
    }
    BackHandler { leave() }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::leave) {
                Icon(Icons.Default.Close, stringResource(R.string.action_close))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    (editing?.file ?: file).name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                if (isChanged) {
                    Text(
                        stringResource(R.string.editor_unsaved),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (editing != null) {
                TextButton(onClick = { isPreviewing = !isPreviewing }) {
                    Text(
                        stringResource(
                            if (isPreviewing) R.string.action_edit else R.string.action_preview
                        )
                    )
                }
                TextButton(
                    onClick = { viewModel.save {} },
                    enabled = isChanged && !viewModel.isSaving,
                ) { Text(stringResource(R.string.action_save)) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                state is EditorState.Failed -> Text(
                    stringResource(R.string.editor_failed),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(32.dp),
                )
                editing == null -> CircularProgressIndicator()
                isPreviewing -> MarkdownText(editing.field.text.toString())
                else -> Editor(editing.field)
            }
        }
        if (editing != null && !isPreviewing) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FormatBar(editing.field)
        }
    }

    if (isLeaving) {
        LeaveDialog(
            onSave = {
                isLeaving = false
                viewModel.save(::close)
            },
            onDiscard = ::close,
            onStay = { isLeaving = false },
        )
    }
}

@Composable
private fun Editor(field: TextFieldState) {
    // The padding sits inside the scrolled area's edge, so the whole surface takes taps.
    BasicTextField(
        state = field,
        textStyle = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorator = { inner -> Box(Modifier.padding(16.dp)) { inner() } },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Markdown's own punctuation is two keyboard pages away on a phone. */
@OptIn(ExperimentalFoundationApi::class) // For undoState only.
@Composable
private fun FormatBar(field: TextFieldState) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val undo = field.undoState
        IconButton(onClick = undo::undo, enabled = undo.canUndo) {
            Icon(painterResource(R.drawable.ic_undo), stringResource(R.string.action_undo))
        }
        IconButton(onClick = undo::redo, enabled = undo.canRedo) {
            Icon(
                painterResource(R.drawable.ic_undo),
                stringResource(R.string.action_redo),
                Modifier.scale(scaleX = -1f, scaleY = 1f),
            )
        }
        FormatButton("H", R.string.format_heading) { field.cycleHeading() }
        FormatButton("B", R.string.format_bold, TextStyle(fontWeight = FontWeight.Black)) {
            field.toggleAround("**")
        }
        FormatButton("I", R.string.format_italic, TextStyle(fontStyle = FontStyle.Italic)) {
            field.toggleAround("_")
        }
        FormatButton("•", R.string.format_list) { field.toggleLines("- ") }
        FormatButton("☐", R.string.format_task) { field.toggleLines("- [ ] ") }
        FormatButton("❝", R.string.format_quote) { field.toggleLines("> ") }
        FormatButton("</>", R.string.format_code) { field.toggleAround("`") }
    }
}

@Composable
private fun FormatButton(
    label: String,
    @StringRes description: Int,
    style: TextStyle = TextStyle.Default,
    onClick: () -> Unit,
) {
    val spoken = stringResource(description)
    IconButton(onClick, Modifier.semantics { contentDescription = spoken }) {
        Text(label, style = MaterialTheme.typography.titleMedium.merge(style), maxLines = 1)
    }
}

@Composable
private fun LeaveDialog(onSave: () -> Unit, onDiscard: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(R.string.editor_leave_title)) },
        text = { Text(stringResource(R.string.editor_leave_body)) },
        confirmButton = {
            TextButton(onClick = onSave) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onStay) { Text(stringResource(R.string.action_cancel)) }
                TextButton(onClick = onDiscard) {
                    Text(
                        stringResource(R.string.action_discard),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    )
}
