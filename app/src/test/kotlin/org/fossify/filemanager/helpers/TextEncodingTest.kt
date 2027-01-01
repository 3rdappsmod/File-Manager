package org.fossify.filemanager.helpers

import java.nio.charset.Charset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TextEncodingTest {
    private val korean = "안녕하세요 갂\r\nsecond line\n"
    private val cp949 = Charset.forName("MS949")

    private fun edit(original: ByteArray, change: (String) -> String): ByteArray {
        val (text, encoding) = TextEncoding.read(original)
        return encoding.encode(change(text))
    }

    @Test
    fun editingKeepsTheOriginalEncoding() {
        listOf(Charsets.UTF_8, cp949).forEach { charset ->
            val original = korean.toByteArray(charset)
            assertEquals(korean, TextEncoding.read(original).first)
            assertArrayEquals((korean + "끝").toByteArray(charset), edit(original) { it + "끝" })
        }
    }

    @Test
    fun byteOrderMarksAreHiddenFromTheEditorAndWrittenBack() {
        mapOf(
            Charsets.UTF_8 to byteArrayOf(-17, -69, -65),
            Charsets.UTF_16LE to byteArrayOf(-1, -2),
            Charsets.UTF_16BE to byteArrayOf(-2, -1)
        ).forEach { (charset, bom) ->
            val original = bom + korean.toByteArray(charset)
            assertEquals(korean, TextEncoding.read(original).first)
            assertArrayEquals(bom + (korean + "끝").toByteArray(charset), edit(original) { it + "끝" })
        }
    }

    @Test
    fun unsupportedCharactersConvertTheDocumentInsteadOfBecomingQuestionMarks() {
        val saved = edit(korean.toByteArray(cp949)) { "$it😀" }
        assertEquals("$korean😀", saved.toString(Charsets.UTF_8))
    }

    @Test
    fun unknownBytesSurviveSaving() {
        val binary = ByteArray(256) { it.toByte() }
        assertArrayEquals(binary, edit(binary) { it })
        val oddUtf16 = byteArrayOf(-1, -2, 65)
        assertArrayEquals(oddUtf16, edit(oddUtf16) { it })
        assertEquals("", TextEncoding.read(ByteArray(0)).first)
    }
}
