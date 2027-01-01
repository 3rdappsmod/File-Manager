package org.fossify.filemanager.helpers

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.createDirectorySync
import org.fossify.commons.extensions.deleteFile
import org.fossify.commons.extensions.getDoesFilePathExist
import org.fossify.commons.extensions.getFileOutputStreamSync
import org.fossify.commons.extensions.getIsPathDirectory
import org.fossify.commons.extensions.getMimeType
import org.fossify.commons.extensions.toFileDirItem
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.CONFLICT_OVERWRITE
import org.fossify.commons.helpers.CONFLICT_SKIP
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.FileDirItem
import org.fossify.filemanager.R
import org.fossify.filemanager.extensions.showArchiveError

/** Writes the content of one archive to storage. Use a new instance each time. */
class ArchiveExtractor(
    private val activity: BaseSimpleActivity,
    private val reader: ArchiveReader,
    private val password: String?
) {
    private val createdDirectories = LinkedHashSet<String>()
    private val writtenFiles = HashSet<String>()

    /**
     * Ask what to do with existing files, then extract. Without a [selection], everything goes into a folder
     * named after the archive. [onStarted] and [onFinished] are called on the main thread; neither is called
     * when the user closes the question about existing files.
     */
    fun extract(
        items: List<ArchiveItem>,
        parent: File,
        selection: ArchiveSelection? = null,
        onStarted: () -> Unit,
        onFinished: (success: Boolean) -> Unit
    ) = ensureBackgroundThread {
        handlingErrors(onFinished) {
            val destination = if (selection != null || items.singleOrNull()?.isOnlyFile == true) {
                parent
            } else {
                resolveArchiveEntry(parent, ArchiveMimeTypes.baseName(reader.filename))
            }
            val targetOf = { item: ArchiveItem ->
                val path = if (selection == null) item.path.ifEmpty { null } else selection.targetOf(item)
                path?.let { resolveArchiveEntry(destination, it) }
            }
            val existing = items.filter { !it.isDirectory && !it.isLink }.mapNotNull(targetOf).distinct()
                .filter { activity.getDoesFilePathExist(it.path) }
                .map { FileDirItem(it.path, it.relativeTo(destination).path) }
            activity.runOnUiThread {
                activity.checkConflicts(ArrayList(existing), destination.path, 0, LinkedHashMap()) { resolutions ->
                    onStarted()
                    ensureBackgroundThread {
                        handlingErrors(onFinished) {
                            writeOrCleanUp(targetOf, resolutions)
                            activity.runOnUiThread { onFinished(true) }
                        }
                    }
                }
            }
        }
    }

    // A damaged or hostile archive can make a parser fail in any way. That must not close the app.
    @Suppress("TooGenericExceptionCaught")
    private fun handlingErrors(onFinished: (Boolean) -> Unit, action: () -> Unit) = try {
        action()
    } catch (exception: Exception) {
        activity.runOnUiThread {
            activity.showArchiveError(exception)
            onFinished(false)
        }
    }

    private fun writeOrCleanUp(targetOf: (ArchiveItem) -> File?, resolutions: Map<String, Int>) {
        var isComplete = false
        try {
            write(targetOf, resolutions)
            isComplete = true
        } finally {
            // Files extracted so far are kept. Deleting a folder only succeeds when it is empty.
            if (!isComplete) createdDirectories.toList().asReversed().forEach { File(it).delete() }
        }
    }

    private fun write(targetOf: (ArchiveItem) -> File?, resolutions: Map<String, Int>) {
        val folderTimes = ArrayList<Pair<File, Long>>()
        var links = 0
        reader.forEach(password) { item, input ->
            val target = targetOf(item)
            when {
                target == null -> Unit
                item.isLink -> links++
                item.isDirectory -> {
                    ensureDirectory(target)
                    folderTimes.add(target to item.modified)
                }

                else -> resolveConflict(target, resolutions)?.let { writeFile(it, input, item.modified) }
            }
            true
        }
        // Writing into a folder changes its time, so folders come last and the innermost first.
        folderTimes.asReversed().filter { it.first.path in createdDirectories }
            .forEach { (folder, modified) -> setModified(folder, modified) }
        if (links > 0) activity.toast(activity.getString(R.string.archive_links_skipped, links))
    }

    private fun resolveConflict(target: File, resolutions: Map<String, Int>): File? {
        // An archive can hold several versions of a file, of which the last one counts.
        if (target.path in writtenFiles || !activity.getDoesFilePathExist(target.path)) return target
        return when (resolutions[""] ?: resolutions[target.path]) {
            CONFLICT_SKIP -> null
            CONFLICT_OVERWRITE -> {
                // Do not remove a whole directory to replace it with a file.
                if (activity.getIsPathDirectory(target.path)) throw differentType(target)
                target
            }
            // Keep both, also for names that only differ in upper and lower case, which storage treats as equal.
            else -> activity.getAlternativeFile(target)
        }
    }

    private fun ensureDirectory(directory: File) {
        val path = directory.path
        if (path in createdDirectories) return
        if (activity.getDoesFilePathExist(path)) {
            if (!activity.getIsPathDirectory(path)) throw differentType(directory)
            return
        }
        directory.parentFile?.let { ensureDirectory(it) }
        if (!activity.createDirectorySync(path) && !activity.getDoesFilePathExist(path)) throw cannotCreate(path)
        createdDirectories.add(path)
    }

    private fun writeFile(output: File, input: InputStream, modified: Long) {
        output.parentFile?.let { ensureDirectory(it) }
        val isNew = !activity.getDoesFilePathExist(output.path)
        val stream = activity.getFileOutputStreamSync(output.path, output.path.getMimeType())
            ?: throw cannotCreate(output.path)
        var isComplete = false
        try {
            stream.use { input.copyTo(it) }
            isComplete = true
        } finally {
            if (!isComplete && isNew) activity.deleteFile(output.toFileDirItem(activity))
        }
        writtenFiles.add(output.path)
        setModified(output, modified)
    }

    private fun setModified(file: File, modified: Long) {
        if (modified > 0L) file.setLastModified(modified)
    }

    private fun cannotCreate(path: String) =
        IOException(String.format(activity.getString(R.string.could_not_create_file), path))

    private fun differentType(file: File) =
        IOException("Archive entry conflicts with a different file type: ${file.path}")
}
