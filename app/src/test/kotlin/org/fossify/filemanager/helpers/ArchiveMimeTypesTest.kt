package org.fossify.filemanager.helpers

import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveMimeTypesTest {
    @Test
    fun archiveFormatsUseTheArchiveDefaultForLocalFilesAndProviderUris() {
        val extensions = listOf(
            "zip", "jar", "rar", "7z", "tar", "gz", "tgz", "tar.gz", "bz2", "tbz2", "xz", "txz", "zst", "lzma",
            "lz4", "z", "cab", "arj", "lzh", "lha", "alz", "egg"
        )
        extensions.forEach { extension ->
            val filename = "/storage/Example.${extension.uppercase(Locale.ROOT)}"
            val mime = requireNotNull(DefaultAppFeature.fileMimeType(filename)) { extension }
            assertEquals(extension, DefaultAppFeature.ARCHIVE, DefaultAppFeature.fromMimeType(mime))
            assertTrue(mime in DefaultAppFeature.ARCHIVE.discoveryMimeTypes)
            assertEquals(mime, DocumentMimeTypes.resolveMimeType("application/octet-stream", filename))
        }
    }

    @Test
    fun namesReportedByAndroidAndOtherProvidersAreRecognized() {
        val names = listOf(
            "application/rar", "application/x-rar-compressed", "application/x-zip-compressed", "application/x-gzip",
            "application/x-gtar-compressed", "application/x-compressed", "application/x-cab", "application/x-lzh"
        )
        names.forEach { assertEquals(it, DefaultAppFeature.ARCHIVE, DefaultAppFeature.fromMimeType(" $it; a=b ")) }
    }

    @Test
    fun everyNameOfTheFormatIsTriedStartingWithTheReportedOne() {
        val rar = ArchiveMimeTypes.sameFormat(" Application/RAR ")
        assertEquals("application/rar", rar.first())
        assertTrue(rar.containsAll(listOf("application/vnd.rar", "application/x-rar-compressed", "application/x-rar")))
        assertEquals(rar.distinct(), rar)
        assertFalse("application/zip" in rar)
        assertTrue("application/zip" in ArchiveMimeTypes.sameFormat("application/java-archive"))
        assertFalse("application/java-archive" in ArchiveMimeTypes.sameFormat("application/zip"))
    }

    @Test
    fun otherFilesBasedOnZipKeepTheirOwnDefault() {
        val files = mapOf(
            "book.epub" to DefaultAppFeature.EBOOK,
            "report.docx" to DefaultAppFeature.WORD,
            "report.hwpx" to DefaultAppFeature.HANGUL,
            "app.apk" to DefaultAppFeature.APK
        )
        files.forEach { (name, feature) ->
            val mime = requireNotNull(DefaultAppFeature.fileMimeType(name))
            assertEquals(feature, DefaultAppFeature.fromMimeType(mime))
            assertFalse(mime in DefaultAppFeature.ARCHIVE.discoveryMimeTypes)
        }
        assertNull(ArchiveMimeTypes.fromFilename("/folder.zip/readme"))
        assertNull(ArchiveMimeTypes.fromFilename("backup.apk+"))
    }

    @Test
    fun theManifestOffersTheBuiltInExtractorForExactlyTheReadableFormats() {
        val activity = File("src/main/AndroidManifest.xml").readText()
            .substringAfter(".activities.DecompressActivity\"").substringBefore("</activity>")
        val declared = Regex("android:mimeType=\"([^\"]+)\"").findAll(activity).map { it.groupValues[1] }.toList()
        assertEquals(ArchiveMimeTypes.extractable, declared)
    }
}
