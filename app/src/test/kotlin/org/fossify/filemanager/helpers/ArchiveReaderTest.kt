package org.fossify.filemanager.helpers

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveReaderTest {
    private fun zip(charset: Charset, vararg names: String): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer, charset).use { zip ->
            names.forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                if (!name.endsWith('/')) zip.write(name.toByteArray())
                zip.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    private fun encryptedZip(password: String): ByteArray {
        val buffer = ByteArrayOutputStream()
        net.lingala.zip4j.io.outputstream.ZipOutputStream(buffer, password.toCharArray()).use { zip ->
            zip.putNextEntry(ZipParameters().apply {
                fileNameInZip = "secret.txt"
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
            })
            zip.write("secret data".toByteArray())
            zip.closeEntry()
        }
        return buffer.toByteArray()
    }

    private fun reader(name: String, bytes: ByteArray) = ArchiveReader(name) { ByteArrayInputStream(bytes) }

    private fun paths(reader: ArchiveReader) = ArrayList<String>().also { paths ->
        reader.forEach(null) { item, _ -> paths.add(item.path) }
    }

    @Test
    fun koreanNamesAreReadableWithAndWithoutTheUtf8Flag() {
        val names = arrayOf("한글 문서.txt", "사진/", "사진/바다.jpg")
        val expected = listOf("한글 문서.txt", "사진", "사진/바다.jpg")
        assertEquals(expected, paths(reader("a.zip", zip(Charsets.UTF_8, *names))))
        assertEquals(expected, paths(reader("a.zip", zip(Charset.forName("MS949"), *names))))
    }

    @Test
    fun namesThatAreNeitherUtf8NorKoreanUseTheZipDefault() {
        assertEquals(listOf("é.txt"), paths(reader("a.zip", zip(Charset.forName("Cp437"), "é.txt"))))
    }

    @Test
    fun contentDecidesTheFormatInsteadOfTheName() {
        assertEquals(listOf("a.txt"), paths(reader("misnamed.rar", zip(Charsets.UTF_8, "a.txt"))))
    }

    @Test
    fun readingStopsWhenTheWantedFileWasFound() {
        val found = ArrayList<String>()
        reader("a.zip", zip(Charsets.UTF_8, "1", "2", "3")).forEach(null) { item, input ->
            found.add(input.readBytes().decodeToString())
            item.path != "2"
        }
        assertEquals(listOf("1", "2"), found)
    }

    @Test
    fun missingAndWrongPasswordsAreTheSameKindOfFailure() {
        val reader = reader("a.zip", encryptedZip("right"))
        listOf(null, "wrong").forEach { password ->
            assertThrows(ArchivePasswordException::class.java) { reader.forEach(password) { _, _ -> true } }
        }
        val contents = ArrayList<String>()
        reader.forEach("right") { _, input -> contents.add(input.readBytes().decodeToString()) }
        assertEquals(listOf("secret data"), contents)
    }

    @Test
    fun foldersAreShownEvenWhenTheArchiveOnlyStoresFiles() {
        val items = ArrayList<ArchiveItem>()
        reader("a.zip", zip(Charsets.UTF_8, "b.txt", "x/y/c.txt", "x/A.txt", "x/")).forEach(null) { item, _ ->
            items.add(item)
        }
        val tree = ArchiveTree(items)
        assertEquals(listOf("x", "b.txt"), tree.children("").map { it.path })
        assertEquals(listOf("x/y", "x/A.txt"), tree.children("x").map { it.path })
        assertTrue(tree.children("x").first().isDirectory)
        assertEquals(listOf("x/y/c.txt"), tree.children("x/y").map { it.path })
        assertEquals(emptyList<String>(), tree.children("missing").map { it.path })
    }

    @Test
    fun linksAndTheRootEntryOfTarArchivesAreNotListed() {
        val items = listOf(
            ArchiveItem("./", true, 0L), ArchiveItem("./docs/", true, 0L), ArchiveItem("./docs/a.txt", false, 0L),
            ArchiveItem("./link", false, 0L, isLink = true)
        )
        assertEquals(listOf("docs"), ArchiveTree(items).children("").map { it.path })
    }

    @Test
    fun selectionKeepsOnlyTheFoldersBelowTheOpenOne() {
        val selection = ArchiveSelection("a/b", setOf("a/b/folder", "a/b/file.txt"))
        fun target(path: String) = selection.targetOf(ArchiveItem(path, false, 0L))
        assertEquals("file.txt", target("a/b/file.txt"))
        assertEquals("folder", target("a/b/folder/"))
        assertEquals("folder/deep/x.txt", target("a/b/folder/deep/x.txt"))
        listOf("a/b/file.txt.bak", "a/b/folder2/x.txt", "a/b", "a/other.txt", "").forEach {
            assertEquals(null, target(it))
        }
        val atRoot = ArchiveSelection("", setOf("folder"))
        assertEquals("folder/x.txt", atRoot.targetOf(ArchiveItem("folder/x.txt", false, 0L)))
    }

    @Test
    fun unsafePathsStayRecognizable() {
        assertEquals("../escape.txt", ArchiveItem("..\\escape.txt", false, 0L).path)
        assertEquals("etc/hosts", ArchiveItem("/etc/hosts", false, 0L).path)
    }

    @Test
    fun folderNamesLeaveOutTheWholeArchiveExtension() {
        mapOf(
            "a.zip" to "a", "a.b.7z" to "a.b", "photos.TAR.GZ" to "photos", "photos.tgz" to "photos",
            "plain" to "plain", "v1.2" to "v1.2"
        ).forEach { (filename, expected) -> assertEquals(expected, ArchiveMimeTypes.baseName(filename)) }
    }

    @Test
    fun onlyReadableFormatsOfferExtraction() {
        listOf("a.zip", "a.RAR", "a.7z", "a.tar.xz", "a.lzh").forEach {
            assertTrue(it, ArchiveMimeTypes.canExtract(it))
        }
        listOf("a.egg", "a.alz", "a.arj", "a.txt", "zip").forEach {
            assertFalse(it, ArchiveMimeTypes.canExtract(it))
        }
    }
}
