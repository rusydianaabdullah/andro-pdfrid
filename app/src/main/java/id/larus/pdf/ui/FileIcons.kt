package id.larus.pdf.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.larus.pdf.files.FileItem
import id.larus.pdf.files.FileKind
import id.larus.pdf.files.Thumbnails

/** A folder, a preview where the file has one, or a sheet of paper carrying its extension. */
@Composable
fun FileIcon(item: FileItem, size: Dp) {
    if (item.isFolder) {
        if (item.isEmpty) EmptyFolderIcon(size) else FolderIcon(size)
        return
    }
    val thumbnails = Thumbnails.get(LocalContext.current)
    val preview by produceState(thumbnails.cached(item), item) {
        if (value == null) value = thumbnails.load(item)
    }
    val bitmap = preview
    if (bitmap == null) {
        PaperIcon(item, size)
        return
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(size * 0.1f)
        Image(
            bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(
                    // A first page stays page-shaped; pictures fill the square.
                    width = if (item.kind == FileKind.Pdf) size * 0.76f else size,
                    height = size,
                )
                .clip(shape)
                .background(Color.White)
                .border(0.5.dp, Color.Black.copy(alpha = 0.2f), shape),
        )
        if (item.kind == FileKind.Video) {
            Box(
                Modifier
                    .size(size * 0.45f)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.32f),
                )
            }
        }
    }
}

@Composable
fun FolderIcon(size: Dp) {
    Canvas(Modifier.size(size)) {
        val width = this.size.width
        val height = this.size.height
        val corner = CornerRadius(width * 0.07f)
        drawRoundRect(
            FolderBack,
            topLeft = Offset(width * 0.04f, height * 0.14f),
            size = Size(width * 0.42f, height * 0.3f),
            cornerRadius = corner,
        )
        drawRoundRect(
            FolderBack,
            topLeft = Offset(width * 0.04f, height * 0.21f),
            size = Size(width * 0.92f, height * 0.6f),
            cornerRadius = corner,
        )
        drawRoundRect(
            Brush.verticalGradient(
                listOf(FolderTop, FolderBottom), startY = height * 0.3f, endY = height * 0.86f,
            ),
            topLeft = Offset(width * 0.04f, height * 0.3f),
            size = Size(width * 0.92f, height * 0.56f),
            cornerRadius = corner,
        )
    }
}

/** Hollow where a full folder is solid, so the empty ones stand out down a long list. */
@Composable
private fun EmptyFolderIcon(size: Dp) {
    Canvas(Modifier.size(size)) {
        val width = this.size.width
        val height = this.size.height
        val left = width * 0.07f
        val right = width * 0.93f
        val outline = Path().apply {
            moveTo(left, height * 0.18f)
            lineTo(width * 0.38f, height * 0.18f)
            lineTo(width * 0.46f, height * 0.28f)
            lineTo(right, height * 0.28f)
            lineTo(right, height * 0.83f)
            lineTo(left, height * 0.83f)
            close()
        }
        val dash = width * 0.09f
        drawPath(outline, EmptyOrange.copy(alpha = 0.12f))
        drawPath(
            outline,
            EmptyOrange,
            style = Stroke(
                width = width * 0.045f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.6f)),
            ),
        )
    }
}

@Composable
private fun PaperIcon(item: FileItem, size: Dp) {
    val color = item.kind.color()
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val width = this.size.width
            val height = this.size.height
            val left = width * 0.14f
            val right = width * 0.86f
            val top = height * 0.03f
            val bottom = height * 0.97f
            val fold = width * 0.22f
            val sheet = Path().apply {
                moveTo(left, top)
                lineTo(right - fold, top)
                lineTo(right, top + fold)
                lineTo(right, bottom)
                lineTo(left, bottom)
                close()
            }
            val ear = Path().apply {
                moveTo(right - fold, top)
                lineTo(right - fold, top + fold)
                lineTo(right, top + fold)
                close()
            }
            drawPath(sheet, Color.White)
            drawPath(ear, color.copy(alpha = 0.35f))
            drawPath(sheet, Color(0xFFB9B9C0), style = Stroke(width * 0.015f + 0.5f))
            drawRect(
                color,
                topLeft = Offset(left, height * 0.62f),
                size = Size(right - left, height * 0.24f),
            )
        }
        // At list size the band alone says enough; letters that small are only noise.
        if (size >= 48.dp) {
            Text(
                item.extension.take(4).uppercase(),
                color = Color.White,
                fontSize = (size.value * 0.16f).sp,
                lineHeight = (size.value * 0.18f).sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.offset(y = size * 0.24f),
            )
        }
    }
}

private fun FileKind.color(): Color = when (this) {
    FileKind.Pdf -> PdfRed
    FileKind.Image -> Color(0xFF34A853)
    FileKind.Video -> Color(0xFF8E44AD)
    FileKind.Audio -> Color(0xFFE91E63)
    FileKind.Text -> Color(0xFF6B7280)
    FileKind.Document -> Color(0xFF2F6FED)
    FileKind.Archive -> Color(0xFFB7791F)
    FileKind.App -> Color(0xFF0F9D7A)
    FileKind.Folder, FileKind.Other -> Color(0xFF8E8E93)
}

/** Marks a folder with nothing in it, both on its icon and on its label. */
val EmptyOrange = Color(0xFFE07A10)

private val FolderBack = Color(0xFF3C9BDC)
private val FolderTop = Color(0xFF7CCBF7)
private val FolderBottom = Color(0xFF4DAEEA)
