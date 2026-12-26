package id.larus.pdf.files

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/** A shortcut in the strip above the files. [label] is null for a card, which shows its name. */
data class Place(val file: File, val label: PlaceLabel?)

enum class PlaceLabel { Storage, Downloads, Documents, Pictures, Camera, Movies, Music }

object Storage {

    val primary: File get() = Environment.getExternalStorageDirectory()

    /**
     * Android 11 replaced the storage permission with "All files access"; before it, the plain
     * read/write pair covers the same ground.
     */
    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }

    fun places(context: Context): List<Place> {
        val folders = listOf(
            PlaceLabel.Downloads to Environment.DIRECTORY_DOWNLOADS,
            PlaceLabel.Documents to Environment.DIRECTORY_DOCUMENTS,
            PlaceLabel.Pictures to Environment.DIRECTORY_PICTURES,
            PlaceLabel.Camera to Environment.DIRECTORY_DCIM,
            PlaceLabel.Movies to Environment.DIRECTORY_MOVIES,
            PlaceLabel.Music to Environment.DIRECTORY_MUSIC,
        ).map { (label, name) -> Place(File(primary, name), label) }.filter { it.file.isDirectory }
        return listOf(Place(primary, PlaceLabel.Storage)) +
            cards(context).map { Place(it, null) } + folders
    }

    /**
     * Volume roots, found by trimming the app's own folder on each one: StorageVolume only
     * exposes its directory from Android 11.
     */
    private fun cards(context: Context): List<File> =
        context.getExternalFilesDirs(null).filterNotNull()
            .map { File(it.path.substringBefore("/Android/")) }
            .filter { it != primary && it.isDirectory }

    /** The top of the volume [file] is on, which is as far up as browsing goes. */
    fun rootOf(file: File, places: List<Place>): File =
        places.filter { it.label == null || it.label == PlaceLabel.Storage }
            .map { it.file }
            .firstOrNull { file.startsWith(it) } ?: primary

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    // Spelled out for APKs because not every phone's table has them, and the installer answers
    // to nothing else.
    fun mimeType(file: File): String =
        if (file.extension.equals("apk", ignoreCase = true)) {
            "application/vnd.android.package-archive"
        } else {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
                ?: "application/octet-stream"
        }
}
