package id.larus.pdf.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Small previews of pictures, videos, album art and the PDFs that have been read. */
class Thumbnails private constructor(private val context: Context) {

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private val slots = Semaphore(3)

    fun cached(item: FileItem): Bitmap? = cache.get(keyOf(item))

    suspend fun load(item: FileItem): Bitmap? {
        cached(item)?.let { return it }
        val bitmap = slots.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    when (item.kind) {
                        FileKind.Image -> decodeImage(item.file, EDGE_PX)
                        FileKind.Video -> video(item.file)
                        FileKind.Audio -> audio(item.file)
                        FileKind.Pdf -> firstPage(item)
                        else -> null
                    }
                }.getOrNull()
            }
        } ?: return null
        cache.put(keyOf(item), bitmap)
        return bitmap
    }

    private fun video(file: File): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createVideoThumbnail(file, SIZE, null)
        } else {
            withRetriever(file) {
                it.getScaledFrameAtTime(
                    -1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, EDGE_PX, EDGE_PX,
                )
            }
        }

    private fun audio(file: File): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createAudioThumbnail(file, SIZE, null)
        } else {
            withRetriever(file) { retriever ->
                retriever.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
        }

    // Not `use`: the retriever only became closeable in Android 10.
    private fun withRetriever(file: File, read: (MediaMetadataRetriever) -> Bitmap?): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            read(retriever)
        } finally {
            retriever.release()
        }
    }

    /**
     * PDF previews are left behind by the reader, never rendered while browsing. Each render
     * needs the sandbox process, which dies when its last document closes; previews opening
     * and closing it in the background left the reader waiting on a sandbox that was gone.
     */
    private fun firstPage(item: FileItem): Bitmap? {
        val page = pageFile(Storage.uriFor(context, item.file))
        if (page.lastModified() < item.modified) return null
        return BitmapFactory.decodeFile(page.path)
    }

    suspend fun keepFirstPage(uri: Uri, render: suspend (width: Int) -> Bitmap?) {
        // Documents handed over by other apps never show up in the listing.
        if (uri.authority != "${context.packageName}.files") return
        val bitmap = render(EDGE_PX) ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                val page = pageFile(uri)
                page.parentFile?.mkdirs()
                page.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    private fun pageFile(uri: Uri) =
        File(context.cacheDir, "first-pages/${uri.toString().hashCode()}.png")

    // Size and date are part of the key so an edited picture does not keep its old preview.
    private fun keyOf(item: FileItem) = "${item.path}:${item.size}:${item.modified}"

    companion object {
        private const val EDGE_PX = 256
        private val SIZE = Size(EDGE_PX, EDGE_PX)

        @Volatile
        private var instance: Thumbnails? = null

        fun get(context: Context): Thumbnails = instance ?: synchronized(this) {
            instance ?: Thumbnails(context.applicationContext).also { instance = it }
        }

        /** Decoded no larger than needed: a phone photo at full size is 50 MB of bitmap. */
        fun decodeImage(file: File, edgePx: Int): Bitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val scale = minOf(info.size.width, info.size.height) / edgePx
                decoder.setTargetSampleSize(scale.coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
    }
}
