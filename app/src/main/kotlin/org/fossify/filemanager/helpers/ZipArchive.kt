package org.fossify.filemanager.helpers

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import net.lingala.zip4j.io.inputstream.ZipInputStream
import net.lingala.zip4j.model.LocalFileHeader

/** Names are read with one character for each byte, because zip4j cannot tell which encoding they use. */
internal val ZIP_NAME_BYTES = Charsets.ISO_8859_1

/**
 * Consume each entry synchronously and close the archive before reporting success to the caller.
 * Stops when [consume] returns false.
 */
internal fun forEachZipEntry(
    openInput: () -> InputStream?,
    password: CharArray? = null,
    consume: (ZipInputStream, LocalFileHeader) -> Boolean
) {
    val input = openInput() ?: throw IOException("Cannot open archive")
    input.use { source ->
        ZipInputStream(BufferedInputStream(source), password, ZIP_NAME_BYTES).use { zip ->
            var entry = zip.nextEntry
            while (entry != null && consume(zip, entry)) {
                entry = zip.nextEntry
            }
        }
    }
}
