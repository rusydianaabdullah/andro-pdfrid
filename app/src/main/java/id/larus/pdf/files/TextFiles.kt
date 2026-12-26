package id.larus.pdf.files

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/** Text as an editor wants it, plus what is needed to put it back the way it was found. */
data class OpenedText(
    val text: String,
    private val usesCrlf: Boolean,
    private val modified: Long,
    private val length: Long,
) {
    fun isStale(file: File) =
        file.exists() && (file.lastModified() != modified || file.length() != length)

    fun encode(text: String): ByteArray =
        (if (usesCrlf) text.replace("\n", "\r\n") else text).toByteArray()
}

object TextFiles {

    /** Fails on anything that is not UTF-8: saving a wrong guess would garble the whole file. */
    fun read(file: File): OpenedText {
        if (file.length() > MAX_BYTES) throw IOException("too large to edit")
        // Taken before reading, so a write that lands meanwhile is noticed when saving.
        val modified = file.lastModified()
        val bytes = file.readBytes()
        val raw = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        val unix = raw.replace("\r\n", "\n")
        // Mixed endings cannot be restored from one flag, so those files are left as they are.
        val usesCrlf = unix != raw && unix.replace("\n", "\r\n") == raw
        return OpenedText(if (usesCrlf) unix else raw, usesCrlf, modified, bytes.size.toLong())
    }

    /**
     * Writes [text] and returns where it went: normally [file], but a numbered copy beside it if
     * something else changed the file since it was [opened]. The old contents stay in place until
     * the new ones are safely on disk.
     */
    fun save(file: File, text: String, opened: OpenedText): File {
        val target = if (opened.isStale(file)) {
            FileOps.freeName(file.parentFile!!, file.name, isFolder = false)
        } else {
            file
        }
        val partial = File.createTempFile(".saving-", ".tmp", file.parentFile)
        try {
            FileOutputStream(partial).use {
                it.write(opened.encode(text))
                it.fd.sync()
            }
            if (!partial.renameTo(target)) throw IOException("cannot replace $target")
        } finally {
            partial.delete()
        }
        return target
    }

    /** The text field lays out everything at once, and typing drags well before memory runs out. */
    private const val MAX_BYTES = 256L * 1024
}
