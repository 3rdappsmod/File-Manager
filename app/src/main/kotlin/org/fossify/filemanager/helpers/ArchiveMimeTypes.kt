package org.fossify.filemanager.helpers

import java.util.Locale

/**
 * Providers and archive apps use many unofficial names for the same format. An app is found only
 * by a name that it declares, so all names of a format have to be tried.
 */
internal object ArchiveMimeTypes {
    /** Some archive apps declare no specific type, and a few formats have no agreed name at all. */
    const val GENERIC = "application/octet-stream"

    private class Format(val extensions: List<String>, vararg names: String, val canExtract: Boolean = true) {
        val names = names.toList()
    }

    private val formats = listOf(
        Format(
            listOf("zip"),
            "application/zip", "application/x-zip-compressed", "application/x-zip", "multipart/x-zip"
        ),
        // A JAR file is a ZIP archive, so apps that only open ZIP files can be used as well.
        Format(
            listOf("jar"),
            "application/java-archive", "application/x-java-archive", "application/x-jar", "application/zip"
        ),
        Format(
            listOf("rar"),
            "application/vnd.rar", "application/x-rar-compressed", "application/rar", "application/x-rar"
        ),
        Format(listOf("7z"), "application/x-7z-compressed"),
        Format(listOf("tar"), "application/x-tar", "application/x-gtar"),
        Format(
            listOf("gz", "tgz", "taz"),
            "application/gzip", "application/x-gzip", "application/x-compressed-tar",
            "application/x-gtar-compressed", "application/x-compressed"
        ),
        Format(
            listOf("bz2", "tbz", "tbz2"),
            "application/x-bzip2", "application/bzip2", "application/x-bzip", "application/x-bzip-compressed-tar",
            "application/x-bzip2-compressed-tar"
        ),
        Format(listOf("xz", "txz"), "application/x-xz", "application/x-xz-compressed-tar"),
        Format(listOf("zst", "tzst"), "application/zstd", "application/x-zstd", "application/x-zstd-compressed-tar"),
        Format(listOf("lzma"), "application/x-lzma"),
        Format(listOf("lz4"), "application/x-lz4"),
        Format(listOf("z"), "application/x-compress"),
        Format(listOf("cab"), "application/vnd.ms-cab-compressed", "application/x-cab"),
        Format(listOf("arj"), "application/x-arj", canExtract = false),
        Format(
            listOf("lzh", "lha"),
            "application/x-lzh", "application/x-lha", "application/x-lzh-compressed"
        ),
        Format(listOf("alz"), "application/x-alz", "application/x-alz-compressed", canExtract = false),
        Format(listOf("egg"), "application/x-egg", "application/x-egg-compressed", canExtract = false)
    )

    private val byExtension = formats.flatMap { format -> format.extensions.map { it to format.names.first() } }.toMap()

    val all: List<String> = formats.flatMap { it.names }.distinct()

    /** The names of the formats that [ArchiveReader] can read. The manifest has to declare the same ones. */
    val extractable: List<String> = formats.filter { it.canExtract }.flatMap { it.names }.distinct()

    fun fromFilename(path: String): String? =
        byExtension[path.substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)]

    fun canExtract(path: String): Boolean = fromFilename(path) in extractable

    /** The name without its archive extension, which has two parts in names such as photos.tar.gz. */
    fun baseName(filename: String): String {
        if (fromFilename(filename) == null) return filename
        val name = filename.substringBeforeLast('.')
        return if (name.endsWith(".tar", true)) name.substringBeforeLast('.') else name
    }

    /** The given name comes first, followed by the other names that an app may use instead. */
    fun sameFormat(mimeType: String): List<String> {
        val mime = DefaultAppFeature.normalizeMimeType(mimeType)
        return (listOf(mime) + formats.find { mime in it.names }?.names.orEmpty()).distinct()
    }
}
