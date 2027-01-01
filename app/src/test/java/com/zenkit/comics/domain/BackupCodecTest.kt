package com.zenkit.comics.domain

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BackupCodecTest {
    private val sample = BackupSnapshot(
        settings = BackupSettings(
            themeMode = ThemeMode.DARK,
            shelfSort = ShelfSort.TITLE,
            reader = ReaderSettings(
                readingMode = ReadingMode.DOUBLE,
                direction = ReadingDirection.RTL,
                webtoonGap = false,
                background = ReaderBackground.WHITE,
                keepScreenOn = false,
                doublePageCover = true,
                brightness = 0.55f,
                volumeKeys = true,
                pageRotation = PageRotation.CLOCKWISE_90,
                cropMargins = true,
                landscapeDoublePage = false,
            ),
        ),
        sources = listOf(
            BackupSource(
                id = "demo.source",
                name = "示例图源",
                version = "1.2",
                description = "含 \"引号\" 与换行\n的说明",
                enabled = false,
                ruleJson = """{"id":"demo.source","name":"示例图源"}""",
                importedAt = 1000L,
                updatedAt = 2000L,
            ),
        ),
        comics = listOf(
            BackupComic(
                title = "本地测试漫画",
                author = "作者甲",
                format = ComicFormat.CBZ,
                coverKey = "001.jpg",
                pageCount = 42,
                importedAt = 3000L,
                lastReadAt = 4000L,
                sourceId = null,
                remoteUrl = null,
                coverUrl = null,
            ),
            BackupComic(
                title = "在线测试漫画",
                author = null,
                format = ComicFormat.ONLINE,
                coverKey = null,
                pageCount = 0,
                importedAt = 5000L,
                lastReadAt = null,
                sourceId = "demo.source",
                remoteUrl = "https://example.com/comic/1",
                coverUrl = "https://example.com/cover.jpg",
            ),
        ),
        progress = listOf(
            BackupProgress(
                comicIndex = 0,
                pageIndex = 7,
                updatedAt = 6000L,
                chapterUrl = null,
                chapterTitle = null,
            ),
            BackupProgress(
                comicIndex = 1,
                pageIndex = 3,
                updatedAt = 6500L,
                chapterUrl = "https://example.com/comic/1/ch/2",
                chapterTitle = "第 2 话",
            ),
        ),
        bookmarks = listOf(
            BackupBookmark(comicIndex = 0, pageIndex = 5, createdAt = 7000L),
            BackupBookmark(comicIndex = 1, pageIndex = 1, createdAt = 8000L),
        ),
    )

    private fun envelope(
        payload: String,
        version: Int = BackupCodec.VERSION,
        format: String = BackupCodec.FORMAT,
        checksum: String = BackupCodec.sha256Hex(payload),
    ): String = """{"format":"$format","version":$version,"payload":${JsonPrimitive(payload)},"checksum":"$checksum"}"""

    @Test
    fun `encode then decode round trips every field`() {
        val encoded = BackupCodec.encode(sample, createdAt = 9_000L)
        val result = BackupCodec.decode(encoded)
        assertIs<BackupDecodeResult.Valid>(result)
        assertEquals(sample, result.snapshot)
    }

    @Test
    fun `decode tolerates BOM and surrounding whitespace`() {
        val encoded = "\uFEFF  " + BackupCodec.encode(sample, createdAt = 1L) + "\n"
        val result = BackupCodec.decode(encoded)
        assertIs<BackupDecodeResult.Valid>(result)
        assertEquals(sample, result.snapshot)
    }

    @Test
    fun `decode rejects empty and non json text`() {
        val empty = BackupCodec.decode("   \n")
        assertIs<BackupDecodeResult.Invalid>(empty)
        assertEquals("备份文件为空", empty.message)

        val garbage = BackupCodec.decode("{ not json")
        assertIs<BackupDecodeResult.Invalid>(garbage)
        assertTrue(garbage.message.contains("不是有效的 JSON 对象"))

        val array = BackupCodec.decode("[1,2,3]")
        assertIs<BackupDecodeResult.Invalid>(array)
        assertTrue(array.message.contains("不是有效的 JSON 对象"))
    }

    @Test
    fun `decode rejects wrong format marker`() {
        val encoded = BackupCodec.encode(sample, createdAt = 1L).replace(BackupCodec.FORMAT, "other-app-backup")
        val result = BackupCodec.decode(encoded)
        assertIs<BackupDecodeResult.Invalid>(result)
        assertTrue(result.message.contains("不是 ZenKit 漫画的备份文件"))
    }

    @Test
    fun `decode rejects newer and unsupported versions`() {
        val payload = """{"settings":{}}"""
        val newer = BackupCodec.decode(envelope(payload, version = BackupCodec.VERSION + 1))
        assertIs<BackupDecodeResult.Invalid>(newer)
        assertTrue(newer.message.contains("版本过新"))
        assertTrue(newer.message.contains("v${BackupCodec.VERSION + 1}"))

        val older = BackupCodec.decode("""{"format":"${BackupCodec.FORMAT}","version":0,"payload":"{}","checksum":"x"}""")
        assertIs<BackupDecodeResult.Invalid>(older)
        assertTrue(older.message.contains("不支持的备份版本"))
    }

    @Test
    fun `decode rejects missing payload or checksum`() {
        val noPayload = BackupCodec.decode("""{"format":"${BackupCodec.FORMAT}","version":1,"checksum":"abc"}""")
        assertIs<BackupDecodeResult.Invalid>(noPayload)
        assertTrue(noPayload.message.contains("payload"))

        val noChecksum = BackupCodec.decode("""{"format":"${BackupCodec.FORMAT}","version":1,"payload":"{}"}""")
        assertIs<BackupDecodeResult.Invalid>(noChecksum)
        assertTrue(noChecksum.message.contains("checksum"))
    }

    @Test
    fun `decode rejects tampered payload and tampered checksum`() {
        val encoded = BackupCodec.encode(sample, createdAt = 1L)
        val tamperedPayload = encoded.replace("本地测试漫画", "被篡改的漫画")
        val payloadResult = BackupCodec.decode(tamperedPayload)
        assertIs<BackupDecodeResult.Invalid>(payloadResult)
        assertTrue(payloadResult.message.contains("校验失败"))

        val payload = """{"settings":{}}"""
        val wrongChecksum = BackupCodec.decode(envelope(payload, checksum = "0".repeat(64)))
        assertIs<BackupDecodeResult.Invalid>(wrongChecksum)
        assertTrue(wrongChecksum.message.contains("校验失败"))
    }

    @Test
    fun `decode rejects payload that is not a json object`() {
        val result = BackupCodec.decode(envelope("\"just a string\""))
        assertIs<BackupDecodeResult.Invalid>(result)
        assertTrue(result.message.contains("payload 不是 JSON 对象"))
    }

    @Test
    fun `decode validates enum names and clamps brightness`() {
        val invalidTheme = BackupCodec.decode(envelope("""{"settings":{"themeMode":"NEON"}}"""))
        assertIs<BackupDecodeResult.Invalid>(invalidTheme)
        assertTrue(invalidTheme.message.contains("主题模式无效：NEON"))

        val invalidRotation = BackupCodec.decode(envelope("""{"settings":{"reader":{"pageRotation":"SIDEWAYS"}}}"""))
        assertIs<BackupDecodeResult.Invalid>(invalidRotation)
        assertTrue(invalidRotation.message.contains("页面旋转无效：SIDEWAYS"))

        val clamped = BackupCodec.decode(envelope("""{"settings":{"reader":{"brightness":9.5}}}"""))
        assertIs<BackupDecodeResult.Valid>(clamped)
        assertEquals(1f, clamped.snapshot.settings.reader.brightness)
        val defaults = BackupCodec.decode(envelope("{}"))
        assertIs<BackupDecodeResult.Valid>(defaults)
        assertEquals(BackupSnapshot(), defaults.snapshot)
    }

    @Test
    fun `decode validates sources`() {
        val blankId = BackupCodec.decode(envelope("""{"sources":[{"id":"  ","ruleJson":"{}"}]}"""))
        assertIs<BackupDecodeResult.Invalid>(blankId)
        assertTrue(blankId.message.contains("缺少 id"))

        val blankRule = BackupCodec.decode(envelope("""{"sources":[{"id":"s1","ruleJson":"   "}]}"""))
        assertIs<BackupDecodeResult.Invalid>(blankRule)
        assertTrue(blankRule.message.contains("规则内容为空"))

        val negativeTime = BackupCodec.decode(envelope("""{"sources":[{"id":"s1","ruleJson":"{}","importedAt":-1}]}"""))
        assertIs<BackupDecodeResult.Invalid>(negativeTime)
        assertTrue(negativeTime.message.contains("时间戳无效"))

        val minimal = BackupCodec.decode(envelope("""{"sources":[{"id":"s1","ruleJson":"{}"}]}"""))
        assertIs<BackupDecodeResult.Valid>(minimal)
        val source = minimal.snapshot.sources.single()
        assertEquals("s1", source.name)
        assertEquals(true, source.enabled)
    }

    @Test
    fun `decode validates comics`() {
        val blankTitle = BackupCodec.decode(envelope("""{"comics":[{"title":" ","format":"ZIP","pageCount":1}]}"""))
        assertIs<BackupDecodeResult.Invalid>(blankTitle)
        assertTrue(blankTitle.message.contains("缺少标题"))

        val badFormat = BackupCodec.decode(envelope("""{"comics":[{"title":"A","format":"PDF","pageCount":1}]}"""))
        assertIs<BackupDecodeResult.Invalid>(badFormat)
        assertTrue(badFormat.message.contains("格式无效：PDF"))

        val negativePages = BackupCodec.decode(envelope("""{"comics":[{"title":"A","format":"ZIP","pageCount":-2}]}"""))
        assertIs<BackupDecodeResult.Invalid>(negativePages)
        assertTrue(negativePages.message.contains("页数无效"))

        val onlineMissing = BackupCodec.decode(
            envelope("""{"comics":[{"title":"在线","format":"ONLINE","pageCount":0,"sourceId":"s1"}]}"""),
        )
        assertIs<BackupDecodeResult.Invalid>(onlineMissing)
        assertTrue(onlineMissing.message.contains("缺少图源 id 或详情地址"))
    }

    @Test
    fun `decode validates progress and bookmark references`() {
        val payload = """{"comics":[{"title":"A","format":"ZIP","pageCount":2}],%s}"""
        val outOfRange = BackupCodec.decode(envelope(payload.format(""""progress":[{"comicIndex":1,"pageIndex":0,"updatedAt":1}]""")))
        assertIs<BackupDecodeResult.Invalid>(outOfRange)
        assertTrue(outOfRange.message.contains("不存在的漫画序号 1"))

        val negativePage = BackupCodec.decode(
            envelope(payload.format(""""bookmarks":[{"comicIndex":0,"pageIndex":-1,"createdAt":1}]""")),
        )
        assertIs<BackupDecodeResult.Invalid>(negativePage)
        assertTrue(negativePage.message.contains("页码无效"))

        val missingIndex = BackupCodec.decode(envelope(payload.format(""""progress":[{"pageIndex":0}]""")))
        assertIs<BackupDecodeResult.Invalid>(missingIndex)
        assertTrue(missingIndex.message.contains("缺少漫画序号"))

        val wrongType = BackupCodec.decode(envelope("""{"settings":"nope"}"""))
        assertIs<BackupDecodeResult.Invalid>(wrongType)
        assertTrue(wrongType.message.contains("应为 JSON 对象"))
    }

    @Test
    fun `sha256Hex matches known vector`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            BackupCodec.sha256Hex("abc"),
        )
    }
}
