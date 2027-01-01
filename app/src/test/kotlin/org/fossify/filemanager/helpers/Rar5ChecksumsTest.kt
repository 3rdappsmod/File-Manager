package org.fossify.filemanager.helpers

import java.io.File
import java.io.FileInputStream
import java.util.Base64
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Rar5ChecksumsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    // Made with "rar a -m0 -r": dir/사진.jpg, a.txt and the folder dir.
    private val archive = Base64.getDecoder().decode(
        "UmFyIRoHAQAzkrXlCgEFBgAFAQGAgAA2KbUqLAIDC5UABJUAtIMCeWDhsYAAAQ5kaXIv7IKs7KeELmpwZwoDE9qyN2" +
        "sUWtcpcGhvdG8gZGF0YSBwaG90byBkYXRh4+RGMyMCAwuFAASFALSDAoamEDaAAAEFYS50eHQKAxPasjdrFFrXKWhl" +
        "bGxvjBNtJBsCAwsAAQD9gwGAAAEDZGlyCgMT2rI3axRa1ykdd1ZRAwUEAA=="
    )

    private fun <T> read(bytes: ByteArray, action: (Rar5Checksums) -> T): T {
        val file = File(temporary.root, "a.rar").apply { writeBytes(bytes) }
        return FileInputStream(file).use { action(Rar5Checksums(it.channel)) }
    }

    private fun crc(text: String) = CRC32().apply { update(text.toByteArray()) }.value

    @Test
    fun checksumsFollowTheStoredOrder() = read(archive) { checksums ->
        assertEquals(crc("photo data photo data"), checksums.find(PHOTO, "dir/사진.jpg"))
        assertEquals(crc("hello"), checksums.find(TEXT, "a.txt"))
    }

    @Test
    fun anUnexpectedOrderIsNotCompared() = read(archive) { checksums ->
        assertNull(checksums.find(PHOTO, "a.txt"))
        assertNull(checksums.find(99, "a.txt"))
    }

    @Test
    fun damagedHeadersEndTheListWithoutFailing() {
        for (length in archive.indices) read(archive.copyOf(length)) { it.find(0, "") }
        for (index in archive.indices) {
            val damaged = archive.copyOf().also { it[index] = (it[index] + 0x7F).toByte() }
            read(damaged) { it.find(0, "") }
        }
    }

    private companion object {
        const val PHOTO = 0
        const val TEXT = 1
    }
}
