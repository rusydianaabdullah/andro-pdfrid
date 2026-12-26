package id.larus.pdf.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.larus.pdf.R
import id.larus.pdf.files.FileItem
import id.larus.pdf.files.FileKind
import id.larus.pdf.files.Thumbnails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** What a file turned out to hold; [Failed] keeps "Open with" on screen as the way forward. */
private sealed interface Preview {
    data object Loading : Preview
    data object Failed : Preview
    data class Picture(val bitmap: Bitmap) : Preview
    data class Markdown(val text: String) : Preview
}

fun canPreview(item: FileItem): Boolean = item.kind == FileKind.Image || isMarkdown(item.file)

private fun isMarkdown(file: File) = file.extension.lowercase() in setOf("md", "markdown")

/** A look inside a file without leaving the folder, after the Mac feature of the same name. */
@Composable
fun QuickLook(
    file: File,
    onEdit: () -> Unit,
    onOpenWith: () -> Unit,
    onDismiss: () -> Unit,
) {
    val preview by produceState<Preview>(Preview.Loading, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (isMarkdown(file)) {
                    if (file.length() > MAX_TEXT_BYTES) throw IOException("too long to lay out")
                    Preview.Markdown(file.readText())
                } else {
                    Preview.Picture(Thumbnails.decodeImage(file, PICTURE_EDGE_PX))
                }
            }.getOrDefault(Preview.Failed)
        }
    }

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(12.dp).fillMaxWidth().fillMaxHeight(0.92f),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, stringResource(R.string.action_close))
                    }
                    Text(
                        file.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isMarkdown(file)) {
                        TextButton(onClick = onEdit) {
                            Text(stringResource(R.string.action_edit))
                        }
                    }
                    TextButton(onClick = onOpenWith) {
                        Text(stringResource(R.string.action_open_with))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when (val current = preview) {
                        Preview.Loading -> CircularProgressIndicator()
                        Preview.Failed -> Text(
                            stringResource(R.string.preview_failed),
                            modifier = Modifier.padding(32.dp),
                        )
                        is Preview.Picture -> Picture(current.bitmap)
                        is Preview.Markdown -> MarkdownText(current.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun Picture(bitmap: Bitmap) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Image(
        bitmap.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, change, _ ->
                    zoom = (zoom * change).coerceIn(1f, MAX_PICTURE_ZOOM)
                    // Held to the frame, so a picture can never be flung out of sight.
                    val reachX = size.width * (zoom - 1) / 2
                    val reachY = size.height * (zoom - 1) / 2
                    offset = Offset(
                        (offset.x + pan.x).coerceIn(-reachX, reachX),
                        (offset.y + pan.y).coerceIn(-reachY, reachY),
                    )
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        zoom = if (zoom > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    },
                )
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            },
    )
}

private const val PICTURE_EDGE_PX = 1600
private const val MAX_PICTURE_ZOOM = 6f
private const val MAX_TEXT_BYTES = 2L * 1024 * 1024
