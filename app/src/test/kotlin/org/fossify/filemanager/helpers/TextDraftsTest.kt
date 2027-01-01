package org.fossify.filemanager.helpers

import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TextDraftsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun keepsLargeDraftsOfSeveralDocumentsApart() {
        val drafts = TextDrafts(File(temporary.root, "drafts"))
        val large = "가나다 ".repeat(1_000_000)
        val first = drafts.write(null, large)!!
        val second = drafts.write(null, "second")!!
        assertNotEquals(first, second)
        assertEquals(first, drafts.write(first, large + "edited"))
        assertEquals(large + "edited", drafts.read(first))
        drafts.delete(first)
        assertNull(drafts.read(first))
        assertEquals("second", drafts.read(second))
    }

    @Test
    fun removesOnlyAbandonedDrafts() {
        val drafts = TextDrafts(temporary.root)
        val id = drafts.write(null, "draft")!!
        drafts.deleteStale()
        assertEquals("draft", drafts.read(id))
        drafts.deleteStale(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(31))
        assertNull(drafts.read(id))
    }

    @Test
    fun reportsAnUnwritableFolder() {
        val file = temporary.newFile("not-a-folder")
        assertNull(TextDrafts(file).write(null, "draft"))
    }
}
