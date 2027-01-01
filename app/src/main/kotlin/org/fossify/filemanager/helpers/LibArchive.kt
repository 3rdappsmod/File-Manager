package org.fossify.filemanager.helpers

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.EOFException
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException

/** Reads the formats other than ZIP. libarchive cannot decrypt them, so there is no password. */
internal class LibArchive(private val source: FileInputStream, private val filename: String) {
    private val rar5Checksums by lazy { Rar5Checksums(source.channel) }
    private var entryCount = 0
    private var hasReadContent = false

    fun forEach(consume: (ArchiveItem, InputStream) -> Boolean) {
        ParcelFileDescriptor.dup(source.fd).use { file ->
            var filter = Archive.FILTER_NONE
            val isComplete = open(file, ::enableArchives) { archive ->
                readEntries(archive, consume).also { filter = Archive.filterCode(archive, 0) }
            }
            if (isComplete && hasReadContent) checkCompression(file, filter)
        }
    }

    private fun <T> open(file: ParcelFileDescriptor, enableFormats: (Long) -> Unit, action: (Long) -> T): T {
        Os.lseek(file.fileDescriptor, 0, OsConstants.SEEK_SET)
        val archive = Archive.readNew()
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            listOf(
                Archive.FILTER_GZIP, Archive.FILTER_BZIP2, Archive.FILTER_XZ, Archive.FILTER_ZSTD, Archive.FILTER_LZMA,
                Archive.FILTER_LZ4, Archive.FILTER_COMPRESS
            ).forEach { Archive.readSupportFilterByCode(archive, it) }
            enableFormats(archive)
            Archive.readOpenFd(archive, file.fd, BLOCK_SIZE)
            return action(archive)
        } catch (exception: ArchiveException) {
            if (Archive.readHasEncryptedEntries(archive) <= 0) throw exception
            throw UnsupportedArchiveException(true).apply { initCause(exception) }
        } finally {
            Archive.readFree(archive)
        }
    }

    private fun enableArchives(archive: Long) {
        Archive.readSupportFormatTar(archive)
        Archive.readSupportFormat7zip(archive)
        Archive.readSupportFormatRar(archive)
        Archive.readSupportFormatRar5(archive)
        Archive.readSupportFormatCab(archive)
        Archive.readSupportFormatLha(archive)
        // Only used when no other format matches: a compressed file that is not an archive.
        Archive.readSupportFormatRaw(archive)
    }

    /**
     * libarchive skips the checksum of GZIP, and does not reach that of LZ4 because it stops at the end of the
     * TAR archive inside. Without this second pass, damaged files would count as extracted successfully.
     */
    private fun checkCompression(file: ParcelFileDescriptor, filter: Int) {
        if (filter == Archive.FILTER_GZIP) {
            Os.lseek(file.fileDescriptor, 0, OsConstants.SEEK_SET)
            try {
                GZIPInputStream(FileInputStream(file.fileDescriptor)).readToEnd()
            } catch (exception: ZipException) {
                throw DamagedArchiveException().apply { initCause(exception) }
            } catch (exception: EOFException) {
                throw DamagedArchiveException().apply { initCause(exception) }
            }
        } else if (filter == Archive.FILTER_LZ4) {
            open(file, Archive::readSupportFormatRaw) { archive ->
                readEntries(archive) { _, input ->
                    input.readToEnd()
                    true
                }
            }
        }
    }

    private fun InputStream.readToEnd() {
        val buffer = ByteArray(BLOCK_SIZE.toInt())
        while (read(buffer) >= 0) Unit
    }

    /** Returns false when [consume] stopped before the end. */
    private fun readEntries(archive: Long, consume: (ArchiveItem, InputStream) -> Boolean): Boolean {
        val entry = ArchiveEntry.new2(archive)
        try {
            var wanted = true
            while (wanted && nextEntry(archive, entry)) {
                val item = item(archive, entry)
                val size = if (ArchiveEntry.sizeIsSet(entry)) ArchiveEntry.size(entry) else null
                wanted = consume(item, EntryInputStream(archive, entryCount, item.path, size))
                entryCount++
            }
            return wanted
        } finally {
            ArchiveEntry.free(entry)
        }
    }

    private fun nextEntry(archive: Long, entry: Long): Boolean {
        // After a fatal failure libarchive leaves the entry untouched, which must not look like a new one.
        ArchiveEntry.clear(entry)
        return try {
            Archive.readNextHeader2(archive, entry) != 0L
        } catch (exception: ArchiveException) {
            // Warnings arrive here as well, for example about a name that is not UTF-8. The entry is usable then.
            if (nameOf(entry) == null) throw exception
            true
        }
    }

    private fun nameOf(entry: Long): String? =
        ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.let { decodeArchiveName(it) }

    private fun item(archive: Long, entry: Long): ArchiveItem {
        val modified = if (ArchiveEntry.mtimeIsSet(entry)) ArchiveEntry.mtime(entry) * MILLIS else 0L
        if (Archive.format(archive) == Archive.FORMAT_RAW) {
            if (Archive.filterCode(archive, 0) == Archive.FILTER_NONE) throw UnsupportedArchiveException(false)
            return ArchiveItem(filename.substringBeforeLast('.'), false, modified, isOnlyFile = true)
        }
        val type = ArchiveEntry.filetype(entry)
        val hasContent = type == ArchiveEntry.AE_IFREG || type == ArchiveEntry.AE_IFDIR || type == 0
        return ArchiveItem(
            name = nameOf(entry).orEmpty(),
            isDirectory = type == ArchiveEntry.AE_IFDIR,
            modified = modified,
            isLink = !hasContent || ArchiveEntry.hardlinkIsSet(entry)
        )
    }

    /** Fails at the end of the file when its content is not what the archive announced. */
    private inner class EntryInputStream(
        private val archive: Long,
        private val index: Int,
        private val path: String,
        private val expectedSize: Long?
    ) : InputStream() {
        private val buffer by lazy { ByteBuffer.allocateDirect(BLOCK_SIZE.toInt()).apply { limit(0) } }
        private val checksum = CRC32()
        private var size = 0L

        override fun read(): Int {
            val single = ByteArray(1)
            return if (read(single, 0, 1) < 0) -1 else single[0].toUByte().toInt()
        }

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            hasReadContent = true
            if (!buffer.hasRemaining()) {
                buffer.clear()
                Archive.readData(archive, buffer)
                buffer.flip()
            }
            val count = minOf(length, buffer.remaining())
            if (count == 0) {
                checkContent()
                return -1
            }
            buffer.get(bytes, offset, count)
            checksum.update(bytes, offset, count)
            size += count
            return count
        }

        private fun checkContent() {
            val isRar5 = Archive.format(archive) == Archive.FORMAT_RAR_V5
            val expected = if (isRar5) rar5Checksums.find(index, path) else null
            val isSizeRight = expectedSize == null || expectedSize == size
            if (!isSizeRight || (expected != null && expected != checksum.value)) throw DamagedArchiveException()
        }
    }

    private companion object {
        const val BLOCK_SIZE = 65536L
        const val MILLIS = 1000L
    }
}
