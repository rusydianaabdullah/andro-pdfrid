package id.larus.pdf.files

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files

enum class Placement { Copy, Move }

/**
 * Copying, moving and deleting real files. Two promises hold throughout: nothing that already
 * exists is ever overwritten, and a source is only removed once its copy is complete.
 */
object FileOps {

    /** "report.pdf" becomes "report 2.pdf" when taken, the way Finder keeps both. */
    fun freeName(folder: File, name: String, isFolder: Boolean): File {
        val first = File(folder, name)
        if (!first.exists()) return first
        val dot = if (isFolder) -1 else name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val suffix = if (dot > 0) name.substring(dot) else ""
        return generateSequence(2) { it + 1 }
            .map { File(folder, "$stem $it$suffix") }
            .first { !it.exists() }
    }

    /** A folder cannot go inside itself: the copy would chase its own tail until the disk fills. */
    fun canPlace(source: File, target: File): Boolean =
        !target.canonicalFile.startsWith(source.canonicalFile)

    /** The new file, or null if [source] could not be placed. A move within a folder is a no-op. */
    suspend fun place(
        source: File,
        target: File,
        placement: Placement,
        onBytes: (Long) -> Unit = {},
    ): File? {
        if (!source.exists() || !target.isDirectory || !canPlace(source, target)) return null
        if (placement == Placement.Move) {
            if (source.canonicalFile.parentFile == target.canonicalFile) return source
            val renamed = freeName(target, source.name, source.isDirectory)
            // Instant on the same volume; between volumes it fails and the bytes have to travel.
            if (source.renameTo(renamed)) return renamed
        }
        val copy = freeName(target, source.name, source.isDirectory)
        try {
            copyTree(source, copy, durable = placement == Placement.Move, onBytes)
        } catch (e: Exception) {
            deleteTree(copy)
            if (e is CancellationException) throw e
            return null
        }
        // A source that will not go away leaves two copies, which is untidy but loses nothing.
        return if (placement == Placement.Copy || deleteTree(source)) copy else null
    }

    private suspend fun copyTree(
        source: File,
        copy: File,
        durable: Boolean,
        onBytes: (Long) -> Unit,
    ) {
        currentCoroutineContext().ensureActive()
        if (source.isDirectory) {
            // An unreadable folder must fail the whole copy: treating it as empty would let a
            // move go on to delete contents it never copied.
            val children = source.listFiles() ?: throw IOException("cannot read $source")
            if (!copy.mkdir()) throw IOException("cannot create $copy")
            children.forEach { copyTree(it, File(copy, it.name), durable, onBytes) }
        } else {
            source.inputStream().use { input ->
                FileOutputStream(copy).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        onBytes(count.toLong())
                    }
                    // The original is about to be deleted, so the copy has to be on the card
                    // and not merely in a cache that a pulled SD card would take with it.
                    if (durable) output.fd.sync()
                }
            }
            if (copy.length() != source.length()) throw IOException("short copy of $source")
        }
        copy.setLastModified(source.lastModified())
    }

    fun deleteTree(file: File): Boolean {
        // A link is removed, never followed: what it points at was not what was selected.
        if (!Files.isSymbolicLink(file.toPath())) {
            file.listFiles()?.forEach { deleteTree(it) }
        }
        return file.delete() || !file.exists()
    }

    fun rename(file: File, name: String): File? {
        val clean = name.trim()
        if (clean.isEmpty() || clean == "." || clean == ".." || '/' in clean) return null
        if (clean == file.name) return file
        val renamed = File(file.parentFile, clean)
        // Shared storage ignores case, so "a.pdf" to "A.pdf" finds itself already there.
        if (renamed.exists() && !clean.equals(file.name, ignoreCase = true)) return null
        return renamed.takeIf { file.renameTo(it) }
    }

    /** Like [totalBytes], but gives up as soon as nobody is waiting for the answer. */
    suspend fun folderSize(folder: File): Long {
        var total = 0L
        folder.walkTopDown().forEach {
            currentCoroutineContext().ensureActive()
            total += if (it.isFile) it.length() else 0
        }
        return total
    }

    fun totalBytes(files: List<File>): Long =
        files.sumOf { root -> root.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    private const val BUFFER_BYTES = 256 * 1024
}
