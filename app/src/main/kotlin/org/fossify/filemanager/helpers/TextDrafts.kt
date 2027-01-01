package org.fossify.filemanager.helpers

import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Unsaved text lives in files: the saved instance state crashes the app above about 1 MB. */
internal class TextDrafts(private val folder: File) {
    fun write(previousId: String?, text: String): String? {
        val id = previousId ?: UUID.randomUUID().toString()
        return try {
            folder.mkdirs()
            File(folder, id).writeText(text)
            id
        } catch (_: IOException) {
            null
        }
    }

    fun read(id: String): String? = try {
        File(folder, id).readText()
    } catch (_: IOException) {
        null
    }

    fun delete(id: String) {
        File(folder, id).delete()
    }

    /** Drafts stay behind when a task is dismissed while its process is not running. */
    fun deleteStale(now: Long = System.currentTimeMillis()) {
        folder.listFiles()?.filter { now - it.lastModified() > MAX_AGE }?.forEach { it.delete() }
    }

    private companion object {
        val MAX_AGE = TimeUnit.DAYS.toMillis(30)
    }
}
