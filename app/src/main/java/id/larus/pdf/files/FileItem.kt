package id.larus.pdf.files

import java.io.File

enum class FileKind { Folder, Pdf, Image, Video, Audio, Text, Document, Archive, App, Other }

/** One file or folder, read once so that sorting and drawing never go back to the disk. */
data class FileItem(
    val file: File,
    val isFolder: Boolean,
    val size: Long,
    val modified: Long,
    val childCount: Int = 0,
    /** Nothing inside at all. A folder holding only hidden files is not empty. */
    val isEmpty: Boolean = false,
) {
    val path: String get() = file.path
    val name: String get() = file.name
    val extension: String get() = file.extension.lowercase()
    val kind: FileKind get() = if (isFolder) FileKind.Folder else kindOf(extension)

    companion object {
        fun of(file: File): FileItem {
            val isFolder = file.isDirectory
            val children = if (isFolder) file.list() else null
            return FileItem(
                file = file,
                isFolder = isFolder,
                size = if (isFolder) 0 else file.length(),
                modified = file.lastModified(),
                childCount = children?.count { !it.startsWith(".") } ?: 0,
                isEmpty = children?.isEmpty() == true,
            )
        }

        fun kindOf(extension: String): FileKind = when (extension) {
            "pdf" -> FileKind.Pdf
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif" -> FileKind.Image
            "mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v" -> FileKind.Video
            "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr" -> FileKind.Audio
            "txt", "md", "log", "csv", "json", "xml", "html", "yml", "yaml" -> FileKind.Text
            "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub" ->
                FileKind.Document
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> FileKind.Archive
            "apk", "apks", "xapk" -> FileKind.App
            else -> FileKind.Other
        }
    }
}

enum class SortBy { Name, Date, Size, Kind }

enum class FilesView { List, Grid }

/** What a folder held when it was last read; [readable] is false when Android refused. */
data class Listing(val items: List<FileItem>, val readable: Boolean = true)

/** A line of the outline: an item, and how many opened folders it sits inside. */
data class OutlineRow(val item: FileItem, val depth: Int)

object Outline {

    /** Folders come first whatever the order, so navigating never means hunting for them. */
    fun sort(
        items: List<FileItem>,
        by: SortBy,
        folderSizes: Map<String, Long> = emptyMap(),
    ): List<FileItem> {
        val byName = compareBy<FileItem, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val order = when (by) {
            SortBy.Name -> byName
            SortBy.Date -> compareByDescending<FileItem> { it.modified }.then(byName)
            SortBy.Size -> compareByDescending<FileItem> { folderSizes[it.path] ?: it.size }
                .then(byName)
            SortBy.Kind -> compareBy<FileItem>({ it.kind }, { it.extension }).then(byName)
        }
        return items.sortedWith(compareByDescending<FileItem> { it.isFolder }.then(order))
    }

    /** The folder's contents with every expanded folder's contents spliced in beneath it. */
    fun rows(
        folder: String,
        listings: Map<String, Listing>,
        expanded: Set<String>,
        sortBy: SortBy,
        showHidden: Boolean,
        folderSizes: Map<String, Long> = emptyMap(),
        depth: Int = 0,
    ): List<OutlineRow> {
        val items = listings[folder]?.items.orEmpty().filter { showHidden || !it.file.isHidden }
        return sort(items, sortBy, folderSizes).flatMap { item ->
            val own = listOf(OutlineRow(item, depth))
            if (item.isFolder && item.path in expanded) {
                own + rows(
                    item.path, listings, expanded, sortBy, showHidden, folderSizes, depth + 1,
                )
            } else {
                own
            }
        }
    }

    /**
     * Drops anything already covered by a selected folder. In an expanded outline both can be
     * ticked, and acting on the child after its folder has moved would report a false failure.
     */
    fun topLevel(files: Collection<File>): List<File> =
        files.filter { file -> files.none { it != file && file.startsWith(it) } }
}
