package org.fossify.filemanager.helpers

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/**
 * The encoding a document was read with. Saving must use it again: decoding a CP949 file as UTF-8 replaces
 * every Korean character, and writing that text back destroys the original.
 */
internal class TextEncoding(val charset: Charset, private val bom: ByteArray = ByteArray(0)) {
    /** Characters that the original encoding cannot represent switch the whole document to UTF-8. */
    fun encode(text: String): ByteArray = charset.encodeOrNull(text)?.let { bom + it } ?: text.toByteArray()

    fun decode(bytes: ByteArray): String? = if (bytes.startsWith(bom)) {
        charset.decodeOrNull(ByteBuffer.wrap(bytes, bom.size, bytes.size - bom.size))
    } else {
        null
    }

    companion object {
        val UTF_8 = TextEncoding(Charsets.UTF_8)

        private val withBom = listOf(
            TextEncoding(Charsets.UTF_8, byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())),
            TextEncoding(Charsets.UTF_16LE, byteArrayOf(0xFF.toByte(), 0xFE.toByte())),
            TextEncoding(Charsets.UTF_16BE, byteArrayOf(0xFE.toByte(), 0xFF.toByte()))
        )

        // Latin-1 maps every byte to one character, so even an unknown file is written back unchanged.
        private val withoutBom = listOf(
            UTF_8, TextEncoding(Charset.forName("MS949")), TextEncoding(Charsets.ISO_8859_1)
        )

        fun read(bytes: ByteArray): Pair<String, TextEncoding> {
            // A decoder can accept bytes that it would write differently; such a file must not use it.
            return (withBom.filter { bytes.startsWith(it.bom) } + withoutBom).firstNotNullOf { encoding ->
                encoding.decode(bytes)?.takeIf { encoding.encode(it).contentEquals(bytes) }?.let { it to encoding }
            }
        }
    }
}

private fun ByteArray.startsWith(prefix: ByteArray) =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private fun Charset.decodeOrNull(bytes: ByteBuffer): String? = try {
    newDecoder().decode(bytes).toString()
} catch (_: CharacterCodingException) {
    null
}

private fun Charset.encodeOrNull(text: String): ByteArray? = try {
    val buffer = newEncoder().encode(CharBuffer.wrap(text))
    ByteArray(buffer.remaining()).also { buffer.get(it) }
} catch (_: CharacterCodingException) {
    null
}
