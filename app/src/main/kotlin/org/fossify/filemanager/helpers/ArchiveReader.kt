package org.fossify.filemanager.helpers

import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import net.lingala.zip4j.exception.ZipException

/** One entry of an archive. Its path has no leading or trailing slash, and is empty for the archive's root. */
class ArchiveItem(
    name: String,
    val isDirectory: Boolean,
    val modified: Long = 0L,
    /** Links cannot be stored on shared storage, and have no content of their own. */
    val isLink: Boolean = false,
    /** A compressed file without an archive format, such as log.txt.gz, holds one file and nothing else. */
    val isOnlyFile: Boolean = false
) {
    val path = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")
}

class ArchivePasswordException : IOException("The archive password is missing or wrong")

/** Some content is not what was packed, although it could be read. */
class DamagedArchiveException : IOException("The archive is damaged")

class UnsupportedArchiveException(val isEncrypted: Boolean) : IOException("The archive cannot be read")

/** Reads an archive of any supported format. Its content decides the format, since names can be wrong. */
class ArchiveReader(val filename: String, private val openInput: () -> InputStream?) {
    /** Go through the entries in their stored order until [consume] returns false. */
    fun forEach(password: String?, consume: (ArchiveItem, InputStream) -> Boolean) {
        if (isZip()) {
            readZip(password, consume)
        } else {
            open().use { input ->
                // The other formats need random access, which only an opened file can offer.
                LibArchive(input as? FileInputStream ?: throw UnsupportedArchiveException(false), filename)
                    .forEach(consume)
            }
        }
    }

    private fun open() = openInput() ?: throw IOException("Cannot open archive")

    private fun isZip(): Boolean = open().use { input ->
        String(CharArray(ZIP_SIGNATURE_LENGTH) { input.read().toChar() }) in zipSignatures
    }

    private fun readZip(password: String?, consume: (ArchiveItem, InputStream) -> Boolean) = try {
        forEachZipEntry(openInput, password?.toCharArray()) { zip, entry ->
            val name = if (entry.isFileNameUTF8Encoded) {
                entry.fileName.toByteArray(ZIP_NAME_BYTES).decodeToString()
            } else {
                decodeArchiveName(entry.fileName.toByteArray(ZIP_NAME_BYTES))
            }
            consume(ArchiveItem(name, entry.isDirectory, entry.lastModifiedTimeEpoch), zip)
        }
    } catch (exception: ZipException) {
        throw if (exception.type == ZipException.Type.WRONG_PASSWORD) {
            ArchivePasswordException().apply { initCause(exception) }
        } else {
            exception
        }
    }

    private companion object {
        const val ZIP_SIGNATURE_LENGTH = 4
        val zipSignatures = setOf("PK\u0003\u0004", "PK\u0005\u0006", "PK\u0007\u0008")
    }
}

/** Korean Windows apps store CP949 names without saying so, while the ZIP format expects CP437. */
internal fun decodeArchiveName(bytes: ByteArray): String {
    val (name, encoding) = TextEncoding.read(bytes)
    return if (encoding.charset == Charsets.ISO_8859_1) String(bytes, Charset.forName("Cp437")) else name
}
