package com.zenkit.comics.data

import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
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

    // ---- RAR4（stored，不压缩）夹具：头部 CRC16 与字段布局同 junrar 逐字节对齐 ----

    private fun crc32Of(data: ByteArray): Int {
        val crc = CRC32()
        crc.update(data)
        return crc.value.toInt()
    }

    private fun ByteArrayOutputStream.writeLittleEndianShort(value: Int) {
        write(value and 0xff)
        write((value shr 8) and 0xff)
    }

    private fun ByteArrayOutputStream.writeLittleEndianInt(value: Int) {
        for (shift in 0 until 4) write((value shr (8 * shift)) and 0xff)
    }

    /** 基础块（7 字节）+ 块体，headCRC = CRC32(字节 [2, headerSize)) 的低 16 位。 */
    private fun rarBlock(type: Int, flags: Int, body: ByteArray): ByteArray {
        val header = ByteArrayOutputStream()
        header.writeLittleEndianShort(0)
        header.write(type and 0xff)
        header.writeLittleEndianShort(flags)
        header.writeLittleEndianShort(7 + body.size)
        header.write(body)
        val bytes = header.toByteArray()
        val crc = CRC32()
        crc.update(bytes, 2, bytes.size - 2)
        val crc16 = (crc.value and 0xffffL).toInt()
        bytes[0] = (crc16 and 0xff).toByte()
        bytes[1] = ((crc16 shr 8) and 0xff).toByte()
        return bytes
    }

    /** RAR3 文件头：方法 0x30（stored）、unpVersion 29、UTF-8 文件名。 */
    private fun rarFileHeader(name: String, data: ByteArray): ByteArray {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val body = ByteArrayOutputStream()
        body.writeLittleEndianInt(data.size)
        body.write(2)
        body.writeLittleEndianInt(crc32Of(data))
        body.writeLittleEndianInt(0x3A8C5C00)
        body.write(29)
        body.write(0x30)
        body.writeLittleEndianShort(nameBytes.size)
        body.writeLittleEndianInt(0x20)
        body.write(nameBytes)
        val blockBody = ByteArrayOutputStream()
        blockBody.writeLittleEndianInt(data.size)
        blockBody.write(body.toByteArray())
        return rarBlock(0x74, 0x0000, blockBody.toByteArray())
    }

    private fun writeRar(file: File, entries: List<Pair<String, String>>) {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00))
        val mainBody = ByteArrayOutputStream()
        mainBody.writeLittleEndianShort(0)
        mainBody.writeLittleEndianInt(0)
        out.write(rarBlock(0x73, 0x0000, mainBody.toByteArray()))
        entries.forEach { (name, content) ->
            val data = content.toByteArray(Charsets.UTF_8)
            out.write(rarFileHeader(name, data))
            out.write(data)
        }
        out.write(byteArrayOf(0xC4.toByte(), 0x3D, 0x7B, 0x00, 0x40, 0x07, 0x00))
        file.writeBytes(out.toByteArray())
    }

    private fun writeSevenZ(file: File, entries: List<Pair<String, String>>) {
        SevenZOutputFile(file).use { out ->
            entries.forEach { (name, content) ->
                val data = content.toByteArray(Charsets.UTF_8)
                val entry = SevenZArchiveEntry()
                entry.setName(name)
                entry.setSize(data.size.toLong())
                out.putArchiveEntry(entry)
                out.write(data)
                out.closeArchiveEntry()
            }
        }
    }

    // ---- EPUB 夹具：container.xml → OPF（spine 顺序 p2 → p1，清单封面 cover.jpg） ----

    private val epubContainer = """
        <?xml version="1.0" encoding="utf-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml" />
          </rootfiles>
        </container>
    """.trimIndent()

    private val epubOpf = """
        <?xml version="1.0" encoding="utf-8"?>
        <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>EPUB 标题</dc:title>
            <dc:creator>EPUB 作者</dc:creator>
            <meta name="cover" content="cover-img" />
          </metadata>
          <manifest>
            <item id="cover-img" href="images/cover.jpg" media-type="image/jpeg" />
            <item id="p1" href="text/page1.xhtml" media-type="application/xhtml+xml" />
            <item id="p2" href="text/page2.xhtml" media-type="application/xhtml+xml" />
          </manifest>
          <spine>
            <itemref idref="p2" />
            <itemref idref="p1" />
          </spine>
        </package>
    """.trimIndent()

    private fun epubPage(image: String): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <html xmlns="http://www.w3.org/1999/xhtml"><body><img src="../images/$image" /></body></html>
    """.trimIndent()

    private fun epubEntries(extra: List<Pair<String, String>> = emptyList()): List<Pair<String, String>> = listOf(
        "META-INF/container.xml" to epubContainer,
        "OEBPS/content.opf" to epubOpf,
        "OEBPS/text/page1.xhtml" to epubPage("page1.jpg"),
        "OEBPS/text/page2.xhtml" to epubPage("page2.jpg"),
        "OEBPS/images/cover.jpg" to "cover",
        "OEBPS/images/page1.jpg" to "1",
        "OEBPS/images/page2.jpg" to "2",
    ) + extra

    private fun archiveComic(
        id: Long,
        format: ComicFormat,
        file: File,
        coverKey: String? = null,
        pageCount: Int = 2,
    ) = Comic(
        id = id,
        title = "归档漫画",
        author = null,
        format = format,
        sourcePath = file.absolutePath,
        coverKey = coverKey,
        pageCount = pageCount,
        importedAt = 0,
        lastReadAt = null,
    )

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
        val comic = archiveComic(id = 2, format = ComicFormat.ZIP, file = file, coverKey = "page10.jpg")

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
        val comic = archiveComic(id = 3, format = ComicFormat.CBZ, file = file, coverKey = "removed.jpg")

        ComicScanner.open(comic).use { source ->
            assertEquals("page1.jpg", source.coverKey)
        }
    }

    @Test
    fun `rar scan reads comic info and natural page order`() {
        val file = tempDir().resolve("vol1.cbr")
        writeRar(
            file,
            listOf(
                "page10.jpg" to "10",
                "page2.jpg" to "2",
                "notes.txt" to "text",
                "ComicInfo.xml" to comicInfo,
            ),
        )

        val scanned = ComicScanner.scanRar(file, ComicFormat.CBR, "vol1.cbr")

        assertEquals(ComicFormat.CBR, scanned.format)
        assertEquals("灌篮高手", scanned.title)
        assertEquals("井上雄彦", scanned.author)
        assertEquals(listOf("page2.jpg", "page10.jpg"), scanned.pages)
        assertEquals("page2.jpg", scanned.coverKey)
    }

    @Test
    fun `opening a rar comic extracts pages and rejects unknown keys`() {
        val file = tempDir().resolve("vol2.rar")
        writeRar(file, listOf("page2.jpg" to "2", "page10.jpg" to "10", "第1页.jpg" to "1"))
        val comic = archiveComic(id = 10, format = ComicFormat.RAR, file = file, pageCount = 3)

        ComicScanner.open(comic).use { source ->
            assertTrue(source.materializeOnOpen)
            assertEquals(listOf("page2.jpg", "page10.jpg", "第1页.jpg"), source.pages)
            assertEquals("2", source.openPage(0).bufferedReader().use { it.readText() })
            assertEquals("1", source.openEntry("第1页.jpg").bufferedReader().use { it.readText() })
            assertFailsWith<IllegalArgumentException> { source.openEntry("missing.jpg") }
        }
    }

    @Test
    fun `scanning a file that is not a rar reports a read error`() {
        val file = tempDir().resolve("broken.rar")
        file.writeText("this is not a rar archive")

        assertFailsWith<ArchiveReadException> { ComicScanner.scanRar(file, ComicFormat.RAR, "broken.rar") }
    }

    @Test
    fun `seven z scan reads comic info and natural page order`() {
        val file = tempDir().resolve("vol1.cb7")
        writeSevenZ(
            file,
            listOf(
                "page10.jpg" to "10",
                "page2.jpg" to "2",
                "notes.txt" to "text",
                "ComicInfo.xml" to comicInfo,
            ),
        )

        val scanned = ComicScanner.scanSevenZ(file, ComicFormat.CB7, "vol1.cb7")

        assertEquals(ComicFormat.CB7, scanned.format)
        assertEquals("灌篮高手", scanned.title)
        assertEquals("井上雄彦", scanned.author)
        assertEquals(listOf("page2.jpg", "page10.jpg"), scanned.pages)
        assertEquals("page2.jpg", scanned.coverKey)
    }

    @Test
    fun `opening a seven z comic reads entries and rejects unknown keys`() {
        val file = tempDir().resolve("vol2.7z")
        writeSevenZ(file, listOf("page2.jpg" to "2", "page10.jpg" to "10"))
        val comic = archiveComic(id = 11, format = ComicFormat.SEVEN_Z, file = file)

        ComicScanner.open(comic).use { source ->
            assertTrue(source.materializeOnOpen)
            assertEquals(listOf("page2.jpg", "page10.jpg"), source.pages)
            assertEquals("2", source.openPage(0).bufferedReader().use { it.readText() })
            assertEquals("10", source.openEntry("page10.jpg").bufferedReader().use { it.readText() })
            assertFailsWith<IllegalArgumentException> { source.openEntry("missing.jpg") }
        }
    }

    @Test
    fun `scanning a file that is not a seven z archive reports a read error`() {
        val file = tempDir().resolve("broken.cb7")
        file.writeText("this is not a 7z archive")

        assertFailsWith<ArchiveReadException> { ComicScanner.scanSevenZ(file, ComicFormat.CB7, "broken.cb7") }
    }

    @Test
    fun `epub scan follows the spine order and reads opf metadata`() {
        val file = tempDir().resolve("book.epub")
        writeZip(file, epubEntries())

        val scanned = ComicScanner.scanEpub(file, "book.epub")

        assertEquals(ComicFormat.EPUB, scanned.format)
        assertEquals("EPUB 标题", scanned.title)
        assertEquals("EPUB 作者", scanned.author)
        assertEquals(listOf("OEBPS/images/page2.jpg", "OEBPS/images/page1.jpg"), scanned.pages)
        assertEquals("OEBPS/images/cover.jpg", scanned.coverKey)
    }

    @Test
    fun `epub without a readable opf falls back to natural order`() {
        val file = tempDir().resolve("plain.epub")
        writeZip(file, listOf("page10.jpg" to "10", "page2.jpg" to "2"))

        val scanned = ComicScanner.scanEpub(file, "plain.epub")

        assertEquals("plain", scanned.title)
        assertNull(scanned.author)
        assertEquals(listOf("page2.jpg", "page10.jpg"), scanned.pages)
        assertEquals("page2.jpg", scanned.coverKey)
    }

    @Test
    fun `epub comic info overrides opf metadata`() {
        val file = tempDir().resolve("override.epub")
        val info = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Series>ComicInfo 标题</Series>
              <Writer>ComicInfo 作者</Writer>
              <Pages>
                <Page Image="OEBPS/images/page1.jpg" Type="FrontCover" />
              </Pages>
            </ComicInfo>
        """.trimIndent()
        writeZip(file, epubEntries(listOf("ComicInfo.xml" to info)))

        val scanned = ComicScanner.scanEpub(file, "override.epub")

        assertEquals("ComicInfo 标题", scanned.title)
        assertEquals("ComicInfo 作者", scanned.author)
        assertEquals(listOf("OEBPS/images/page2.jpg", "OEBPS/images/page1.jpg"), scanned.pages)
        assertEquals("OEBPS/images/page1.jpg", scanned.coverKey)
    }

    @Test
    fun `opening an epub reads spine pages and the manifest cover`() {
        val file = tempDir().resolve("open.epub")
        writeZip(file, epubEntries())
        val comic = archiveComic(
            id = 20,
            format = ComicFormat.EPUB,
            file = file,
            coverKey = "OEBPS/images/cover.jpg",
        )

        ComicScanner.open(comic).use { source ->
            assertEquals(listOf("OEBPS/images/page2.jpg", "OEBPS/images/page1.jpg"), source.pages)
            assertEquals("OEBPS/images/cover.jpg", source.coverKey)
            assertEquals("2", source.openPage(0).bufferedReader().use { it.readText() })
            assertEquals("cover", source.openEntry("OEBPS/images/cover.jpg").bufferedReader().use { it.readText() })
        }
    }
}
