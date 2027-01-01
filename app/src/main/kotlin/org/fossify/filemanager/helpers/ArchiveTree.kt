package org.fossify.filemanager.helpers

private fun parentOf(path: String) = path.substringBeforeLast('/', "")

/** The folders of an archive. Many archives only store files, so folders are also taken from their paths. */
class ArchiveTree(items: List<ArchiveItem>) {
    private val children: Map<String, List<ArchiveItem>>

    init {
        val known = LinkedHashMap<String, ArchiveItem>()
        items.filter { it.path.isNotEmpty() && !it.isLink }.forEach { item ->
            known[item.path] = item
            var parent = parentOf(item.path)
            while (parent.isNotEmpty() && known[parent]?.isDirectory != true) {
                known[parent] = ArchiveItem(parent, true, item.modified)
                parent = parentOf(parent)
            }
        }
        children = known.values.groupBy { parentOf(it.path) }
    }

    fun children(folder: String): List<ArchiveItem> =
        children[folder].orEmpty().sortedWith(compareBy({ !it.isDirectory }, { it.path.lowercase() }))
}

/** Entries picked inside [folder]. They are extracted without the folders above them. */
class ArchiveSelection(private val folder: String, private val paths: Set<String>) {
    /** Where to store the entry, or null when neither it nor a folder around it is selected. */
    fun targetOf(item: ArchiveItem): String? {
        val isSelected = generateSequence(item.path) { parentOf(it).ifEmpty { null } }.any { it in paths }
        return if (isSelected) item.path.removePrefix("$folder/") else null
    }
}
