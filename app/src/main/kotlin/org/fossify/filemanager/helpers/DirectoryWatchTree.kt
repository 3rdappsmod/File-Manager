package org.fossify.filemanager.helpers

import java.io.File
import java.nio.file.Files

/**
 * Enumerate on a worker thread. Do not follow child symlinks out of the tree or into cycles.
 * Without [includeDescendants] only the root and its direct children are returned.
 */
fun directoryWatchTree(root: File, includeDescendants: Boolean = true): List<File> {
    val directories = ArrayList<File>()
    val pending = ArrayDeque<File>()
    pending.add(root)
    while (pending.isNotEmpty() && !Thread.currentThread().isInterrupted) {
        val directory = pending.removeLast()
        if (!directory.isDirectory) continue
        directories.add(directory)
        if (includeDescendants || directory === root) pending.addAll(childDirectories(directory))
    }
    return directories
}

private fun childDirectories(directory: File): List<File> =
    directory.listFiles()?.filter { !Files.isSymbolicLink(it.toPath()) && it.isDirectory }.orEmpty()
