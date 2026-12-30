package com.zenkit.comics.data

import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComicScannerTest {
    private fun tempDir(): File = Files.createTempDirectory("comics-scan-test").toFile()

    private fun writeZip(file: File, entries: List<Pair<String, String>>) {
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (name, content) ->
                out.putNextEntry(ZipEntry(name))
                out.write(content.toByteArray())
                out.closeEntry()
            }
        }
    }

    private val comicInfo = """
        <?xml version="1.0" encoding="utf-8"?>
        <ComicInfo>
          <Series>灌篮高手</Series>
          <Writer>井上雄彦</Writer>
          <Pages>
            <Page Image="page1.jpg" />
            <Page Image="page2.jpg" Type="FrontCover" />
          </Pages>
        </ComicInfo>
    """.trimIndent()

    @Test
    fun `directory scan sorts pages naturally and skips hidden files`() {
        val root = tempDir()
        root.resolve("page10.jpg").writeText("10")
        root.resolve("page2.jpg").writeText("2")
        root.resolve("page1.jpg").writeText("1")
        root.resolve(".hidden.jpg").writeText("x")
        root.resolve("notes.txt").writeText("x")
        val extra = root.resolve("extra").apply { mkdirs() }
        extra.resolve("page3.png").writeText("3")

        val scanned = ComicScanner.scanDirectory(root, "漫画 A")

        assertEquals(ComicFormat.DIRECTORY, scanned.format)
        assertEquals("漫画 A", scanned.title)
        assertNull(scanned.author)
        assertEquals(
            listOf("extra/page3.png", "page1.jpg", "page2.jpg", "page10.jpg"),
            scanned.pages,
        )
        assertEquals("extra/page3.png", scanned.coverKey)
    }

    @Test
    fun `directory scan reads comic info for title author and cover`() {
        val root = tempDir()
        root.resolve("page1.jpg").writeText("1")
        root.resolve("page2.jpg").writeText("2")
        root.resolve("ComicInfo.xml").writeText(comicInfo)

        val scanned = ComicScanner.scanDirectory(root, "fallback")

        assertEquals("灌篮高手", scanned.title)
        assertEquals("井上雄彦", scanned.author)
        assertEquals(listOf("page1.jpg", "page2.jpg"), scanned.pages)
        assertEquals("page2.jpg", scanned.coverKey)
    }

    @Test
    fun `empty directory yields no pages`() {
        val scanned = ComicScanner.scanDirectory(tempDir(), "空目录")

        assertTrue(scanned.pages.isEmpty())
        assertNull(scanned.coverKey)
    }

    @Test
    fun `archive scan normalises entries and skips macos metadata`() {
        val file = tempDir().resolve("vol1.cbz")
        writeZip(
            file,
            listOf(
                "page10.jpg" to "10",
                "./page2.jpg" to "2",
                "__MACOSX/._page2.jpg" to "junk",
                "notes.txt" to "text",
                "ComicInfo.xml" to comicInfo,
            ),
        )

        val scanned = ComicScanner.scanArchive(file, ComicFormat.CBZ, "vol1.cbz")

        assertEquals(ComicFormat.CBZ, scanned.format)
        assertEquals("灌篮高手", scanned.title)
        assertEquals("井上雄彦", scanned.author)
        assertEquals(listOf("page2.jpg", "page10.jpg"), scanned.pages)
        assertEquals("page2.jpg", scanned.coverKey)
    }

    @Test
    fun `archive without comic info falls back to the file name`() {
        val file = tempDir().resolve("My Comic.zip")
        writeZip(file, listOf("b.jpg" to "b", "a.jpg" to "a"))

        val scanned = ComicScanner.scanArchive(file, ComicFormat.ZIP, "My Comic.zip")

        assertEquals("My Comic", scanned.title)
        assertNull(scanned.author)
        assertEquals(listOf("a.jpg", "b.jpg"), scanned.pages)
        assertEquals("a.jpg", scanned.coverKey)
    }

    @Test
    fun `opening a directory comic reads pages in natural order`() {
        val root = tempDir()
        root.resolve("page10.jpg").writeText("10")
        root.resolve("page2.jpg").writeText("2")
        val comic = Comic(
            id = 1,
            title = "目录漫画",
            author = null,
            format = ComicFormat.DIRECTORY,
            sourcePath = root.absolutePath,
            coverKey = null,
            pageCount = 2,
            importedAt = 0,
            lastReadAt = null,
        )

        ComicScanner.open(comic).use { source ->
            assertEquals(listOf("page2.jpg", "page10.jpg"), source.pages)
            assertEquals("page2.jpg", source.coverKey)
            assertEquals("2", source.openPage(0).bufferedReader().use { it.readText() })
            assertEquals("10", source.openPage(1).bufferedReader().use { it.readText() })
        }
    }

    @Test
    fun `opening an archive comic reads entries and rejects unknown keys`() {
        val file = tempDir().resolve("vol2.zip")
        writeZip(file, listOf("page2.jpg" to "2", "page10.jpg" to "10"))
        val comic = Comic(
            id = 2,
            title = "归档漫画",
            author = null,
            format = ComicFormat.ZIP,
            sourcePath = file.absolutePath,
            coverKey = "page10.jpg",
            pageCount = 2,
            importedAt = 0,
            lastReadAt = null,
        )

        ComicScanner.open(comic).use { source ->
            assertEquals(listOf("page2.jpg", "page10.jpg"), source.pages)
            assertEquals("page10.jpg", source.coverKey)
            assertEquals("2", source.openPage(0).bufferedReader().use { it.readText() })
            assertFailsWith<IllegalArgumentException> { source.openEntry("missing.jpg") }
        }
    }

    @Test
    fun `opening an archive falls back to the first page when the stored cover is gone`() {
        val file = tempDir().resolve("vol3.cbz")
        writeZip(file, listOf("page1.jpg" to "1", "page2.jpg" to "2"))
        val comic = Comic(
            id = 3,
            title = "封面丢失",
            author = null,
            format = ComicFormat.CBZ,
            sourcePath = file.absolutePath,
            coverKey = "removed.jpg",
            pageCount = 2,
            importedAt = 0,
            lastReadAt = null,
        )

        ComicScanner.open(comic).use { source ->
            assertEquals("page1.jpg", source.coverKey)
        }
    }
}
