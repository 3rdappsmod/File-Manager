package org.fossify.filemanager.helpers

import android.content.Context
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit

/** Temporary copies, so that other apps can show a file without extracting the whole archive. */
internal class ArchivePreview(context: Context) {
    private val root = File(context.cacheDir, "archive_preview")

    fun extract(reader: ArchiveReader, password: String?, path: String): File {
        val folder = File(root, System.currentTimeMillis().toString())
        val file = resolveArchiveEntry(folder, path.substringAfterLast('/'))
        folder.mkdirs()
        reader.forEach(password) { item, input ->
            val isWanted = item.path == path && !item.isDirectory
            if (isWanted) file.outputStream().use { input.copyTo(it) }
            !isWanted
        }
        // Changes would be lost together with this copy. An editor has to fail instead of seeming to save them.
        if (!file.setReadOnly()) throw FileNotFoundException(path)
        return file
    }

    /** Other apps may still be showing recent files. */
    fun removeOld() {
        val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        root.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.deleteRecursively() }
    }
}
