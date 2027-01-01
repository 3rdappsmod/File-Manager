package org.fossify.filemanager.helpers

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * The CRC32 of each file in a RAR 5 archive. libarchive never compares it for files stored without
 * compression, such as most photos and videos, and would return damaged ones as if they were fine.
 */
internal class Rar5Checksums(private val channel: FileChannel) {
    private val files = ArrayList<Pair<String, Long?>>()

    init {
        try {
            var position = SIGNATURE_LENGTH
            while (position in 0 until channel.size()) position = readHeader(position)
        } catch (_: BufferUnderflowException) {
            // libarchive reports the damaged header itself. The files before it can still be compared.
        }
    }

    /** Null when the archive has no checksum for the file, or stores its files in an unexpected way. */
    fun find(index: Int, path: String): Long? = files.getOrNull(index)?.takeIf { it.first == path }?.second

    /** Returns the position of the next header, or [END] when there is none. */
    private fun readHeader(position: Long): Long {
        val start = read(position, MAX_START_LENGTH).apply { getInt() } // the header's own checksum
        val length = start.number()
        if (length !in 1..MAX_HEADER_LENGTH) return END
        val headerPosition = position + start.position()
        val header = read(headerPosition, length.toInt())
        val type = header.number()
        val flags = header.number()
        if (flags has HEADER_HAS_EXTRA) header.number()
        val dataLength = if (flags has HEADER_HAS_DATA) header.number() else 0L
        if (type == TYPE_FILE) files.add(readFile(header, flags))
        val isLast = type == TYPE_ENCRYPTION || type == TYPE_END || dataLength < 0
        return if (isLast) END else headerPosition + length + dataLength
    }

    private fun readFile(header: ByteBuffer, flags: Long): Pair<String, Long?> {
        val fileFlags = header.number()
        repeat(2) { header.number() } // size and attributes
        if (fileFlags has FILE_HAS_TIME) header.getInt()
        val checksum = if (fileFlags has FILE_HAS_CHECKSUM) header.getInt().toUInt().toLong() else null
        repeat(2) { header.number() } // compression and operating system
        val name = ByteArray(header.number().coerceIn(0, header.remaining().toLong()).toInt()).also { header.get(it) }
        // A file that continues in another volume only has the checksum of this part.
        val isWhole = !(flags has HEADER_IS_PART)
        return ArchiveItem(name.decodeToString(), false, 0L).path to checksum.takeIf { isWhole }
    }

    private fun read(position: Long, length: Int): ByteBuffer {
        val buffer = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN)
        while (buffer.hasRemaining() && channel.read(buffer, position + buffer.position()) > 0) Unit
        buffer.flip()
        return buffer
    }

    /** Seven bits for each byte, lowest first. The highest bit tells whether another byte follows. */
    private fun ByteBuffer.number(): Long {
        var value = 0L
        var shift = 0
        do {
            val byte = get().toLong()
            value = value or ((byte and NUMBER_BITS) shl shift)
            shift += NUMBER_BIT_COUNT
        } while (byte < 0 && shift < Long.SIZE_BITS)
        return value
    }

    private infix fun Long.has(flag: Long) = this and flag != 0L

    private companion object {
        const val SIGNATURE_LENGTH = 8L
        const val MAX_START_LENGTH = 7
        const val MAX_HEADER_LENGTH = 2097152L
        const val END = -1L
        const val TYPE_FILE = 2L
        const val TYPE_ENCRYPTION = 4L
        const val TYPE_END = 5L
        const val HEADER_HAS_EXTRA = 0x1L
        const val HEADER_HAS_DATA = 0x2L
        const val HEADER_IS_PART = 0x18L
        const val FILE_HAS_TIME = 0x2L
        const val FILE_HAS_CHECKSUM = 0x4L
        const val NUMBER_BITS = 0x7FL
        const val NUMBER_BIT_COUNT = 7
    }
}
