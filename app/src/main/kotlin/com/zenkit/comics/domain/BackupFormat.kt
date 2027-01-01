package com.zenkit.comics.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest

/** 备份中的设置快照（主题、书架排序与全部阅读设置）。 */
data class BackupSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val shelfSort: ShelfSort = ShelfSort.RECENT_READ,
    val reader: ReaderSettings = ReaderSettings(),
)

/** 备份中的图源：完整规则 JSON 与启用状态，导入时原样恢复。 */
data class BackupSource(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val ruleJson: String,
    val importedAt: Long,
    val updatedAt: Long,
)

/** 备份中的书架条目：本地漫画只记录元数据（不含文件本体），在线漫画靠图源 + 详情地址重新关联。 */
data class BackupComic(
    val title: String,
    val author: String?,
    val format: ComicFormat,
    val coverKey: String?,
    val pageCount: Int,
    val importedAt: Long,
    val lastReadAt: Long?,
    val sourceId: String?,
    val remoteUrl: String?,
    val coverUrl: String?,
)

/** 备份中的阅读进度，comicIndex 指向同一次备份里的 comics 下标。 */
data class BackupProgress(
    val comicIndex: Int,
    val pageIndex: Int,
    val updatedAt: Long,
    val chapterUrl: String?,
    val chapterTitle: String?,
)

/** 备份中的书签，comicIndex 指向同一次备份里的 comics 下标。 */
data class BackupBookmark(
    val comicIndex: Int,
    val pageIndex: Int,
    val createdAt: Long,
)

/** 备份正文：设置 + 图源 + 书架 + 进度 + 书签。 */
data class BackupSnapshot(
    val settings: BackupSettings = BackupSettings(),
    val sources: List<BackupSource> = emptyList(),
    val comics: List<BackupComic> = emptyList(),
    val progress: List<BackupProgress> = emptyList(),
    val bookmarks: List<BackupBookmark> = emptyList(),
)

sealed interface BackupDecodeResult {
    data class Valid(val snapshot: BackupSnapshot) : BackupDecodeResult

    data class Invalid(val message: String) : BackupDecodeResult
}

/** 备份格式校验异常，消息直接面向用户（中文）。 */
private class BackupFormatException(message: String) : Exception(message)

/**
 * 备份文件编解码：
 * - 外层信封包含 format 标识、version 版本号、createdAt、payload（正文 JSON 字符串）与 checksum（payload 的 SHA-256）；
 * - 解码先校验格式与版本，再校验 SHA-256，最后解析并校验正文，任何一步失败都返回中文错误。
 */
object BackupCodec {
    const val FORMAT = "zenkit-comics-backup"
    const val VERSION = 1

    fun encode(snapshot: BackupSnapshot, createdAt: Long): String {
        val payload = encodeSnapshot(snapshot).toString()
        val envelope = buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("createdAt", createdAt)
            put("payload", payload)
            put("checksum", sha256Hex(payload))
        }
        return envelope.toString()
    }

    fun decode(text: String): BackupDecodeResult = try {
        decodeInternal(text)
    } catch (e: BackupFormatException) {
        BackupDecodeResult.Invalid(e.message ?: "备份数据格式错误")
    } catch (e: Exception) {
        BackupDecodeResult.Invalid("备份数据格式错误：${e.message ?: "无法解析"}")
    }

    private fun decodeInternal(text: String): BackupDecodeResult {
        val trimmed = text.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return BackupDecodeResult.Invalid("备份文件为空")
        val root = runCatching { Json.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject
            ?: return BackupDecodeResult.Invalid("备份文件不是有效的 JSON 对象")
        val format = root.stringOrNull("format")
        if (format != FORMAT) {
            return BackupDecodeResult.Invalid("这不是 ZenKit 漫画的备份文件（缺少 format=$FORMAT 标记）")
        }
        val version = root.intOrNull("version")
            ?: return BackupDecodeResult.Invalid("备份文件缺少版本号")
        if (version != VERSION) {
            val message = if (version > VERSION) {
                "备份文件版本过新（v$version），当前最多支持 v$VERSION，请先升级应用"
            } else {
                "不支持的备份版本：v$version（当前仅支持 v$VERSION）"
            }
            return BackupDecodeResult.Invalid(message)
        }
        val payload = root.stringOrNull("payload")
            ?: return BackupDecodeResult.Invalid("备份文件缺少数据内容（payload）")
        val checksum = root.stringOrNull("checksum")
            ?: return BackupDecodeResult.Invalid("备份文件缺少校验值（checksum）")
        if (!sha256Hex(payload).equals(checksum.trim(), ignoreCase = true)) {
            return BackupDecodeResult.Invalid("备份校验失败：文件内容可能被修改或已损坏")
        }
        val payloadObj = runCatching { Json.parseToJsonElement(payload) }.getOrNull() as? JsonObject
            ?: return BackupDecodeResult.Invalid("备份数据格式错误：payload 不是 JSON 对象")
        return runCatching { parseSnapshot(payloadObj) }.fold(
            onSuccess = { BackupDecodeResult.Valid(it) },
            onFailure = { error ->
                BackupDecodeResult.Invalid(
                    if (error is BackupFormatException) error.message ?: "备份数据格式错误" else "备份数据格式错误：${error.message ?: "无法解析"}",
                )
            },
        )
    }

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun encodeSnapshot(snapshot: BackupSnapshot): JsonObject {
        val reader = snapshot.settings.reader
        val settings = buildJsonObject {
            put("themeMode", snapshot.settings.themeMode.name)
            put("shelfSort", snapshot.settings.shelfSort.name)
            put(
                "reader",
                buildJsonObject {
                    put("readingMode", reader.readingMode.name)
                    put("direction", reader.direction.name)
                    put("webtoonGap", reader.webtoonGap)
                    put("background", reader.background.name)
                    put("keepScreenOn", reader.keepScreenOn)
                    put("doublePageCover", reader.doublePageCover)
                    put("brightness", reader.brightness)
                    put("volumeKeys", reader.volumeKeys)
                    put("pageRotation", reader.pageRotation.name)
                    put("cropMargins", reader.cropMargins)
                    put("landscapeDoublePage", reader.landscapeDoublePage)
                },
            )
        }
        val sources = buildJsonArray {
            snapshot.sources.forEach { source ->
                add(
                    buildJsonObject {
                        put("id", source.id)
                        put("name", source.name)
                        put("version", source.version)
                        put("description", source.description)
                        put("enabled", source.enabled)
                        put("ruleJson", source.ruleJson)
                        put("importedAt", source.importedAt)
                        put("updatedAt", source.updatedAt)
                    },
                )
            }
        }
        val comics = buildJsonArray {
            snapshot.comics.forEach { comic ->
                add(
                    buildJsonObject {
                        put("title", comic.title)
                        put("author", comic.author)
                        put("format", comic.format.name)
                        put("coverKey", comic.coverKey)
                        put("pageCount", comic.pageCount)
                        put("importedAt", comic.importedAt)
                        put("lastReadAt", comic.lastReadAt)
                        put("sourceId", comic.sourceId)
                        put("remoteUrl", comic.remoteUrl)
                        put("coverUrl", comic.coverUrl)
                    },
                )
            }
        }
        val progress = buildJsonArray {
            snapshot.progress.forEach { item ->
                add(
                    buildJsonObject {
                        put("comicIndex", item.comicIndex)
                        put("pageIndex", item.pageIndex)
                        put("updatedAt", item.updatedAt)
                        put("chapterUrl", item.chapterUrl)
                        put("chapterTitle", item.chapterTitle)
                    },
                )
            }
        }
        val bookmarks = buildJsonArray {
            snapshot.bookmarks.forEach { item ->
                add(
                    buildJsonObject {
                        put("comicIndex", item.comicIndex)
                        put("pageIndex", item.pageIndex)
                        put("createdAt", item.createdAt)
                    },
                )
            }
        }
        return buildJsonObject {
            put("settings", settings)
            put("sources", sources)
            put("comics", comics)
            put("progress", progress)
            put("bookmarks", bookmarks)
        }
    }

    private fun parseSnapshot(obj: JsonObject): BackupSnapshot {
        val settingsObj = obj.objectOrEmpty("settings")
        val readerObj = settingsObj.objectOrEmpty("reader")
        val reader = ReaderSettings(
            readingMode = enumOrDefault(readerObj.stringOrNull("readingMode"), ReadingMode.SINGLE, "阅读模式"),
            direction = enumOrDefault(readerObj.stringOrNull("direction"), ReadingDirection.LTR, "翻页方向"),
            webtoonGap = readerObj.boolOr("webtoonGap", true),
            background = enumOrDefault(readerObj.stringOrNull("background"), ReaderBackground.BLACK, "背景颜色"),
            keepScreenOn = readerObj.boolOr("keepScreenOn", true),
            doublePageCover = readerObj.boolOr("doublePageCover", false),
            brightness = ReaderSettings.clampBrightness(readerObj.floatOr("brightness", 1f)),
            volumeKeys = readerObj.boolOr("volumeKeys", false),
            pageRotation = enumOrDefault(readerObj.stringOrNull("pageRotation"), PageRotation.NONE, "页面旋转"),
            cropMargins = readerObj.boolOr("cropMargins", false),
            landscapeDoublePage = readerObj.boolOr("landscapeDoublePage", true),
        )
        val settings = BackupSettings(
            themeMode = enumOrDefault(settingsObj.stringOrNull("themeMode"), ThemeMode.SYSTEM, "主题模式"),
            shelfSort = enumOrDefault(settingsObj.stringOrNull("shelfSort"), ShelfSort.RECENT_READ, "书架排序"),
            reader = reader,
        )
        val sources = obj.arrayOrEmpty("sources").mapIndexed { index, element -> parseSource(element, index) }
        val comics = obj.arrayOrEmpty("comics").mapIndexed { index, element -> parseComic(element, index) }
        val progress = obj.arrayOrEmpty("progress").mapIndexed { index, element -> parseProgress(element, index, comics.size) }
        val bookmarks = obj.arrayOrEmpty("bookmarks").mapIndexed { index, element -> parseBookmark(element, index, comics.size) }
        return BackupSnapshot(settings, sources, comics, progress, bookmarks)
    }

    private fun parseSource(element: Any?, index: Int): BackupSource {
        val obj = element as? JsonObject ?: fail("图源 #${index + 1} 格式错误")
        val id = obj.stringOrNull("id")?.trim().orEmpty()
        if (id.isEmpty()) fail("图源 #${index + 1} 缺少 id")
        val ruleJson = obj.stringOrNull("ruleJson") ?: fail("图源「$id」缺少规则内容（ruleJson）")
        if (ruleJson.isBlank()) fail("图源「$id」的规则内容为空")
        val importedAt = obj.longOr("importedAt", 0L)
        val updatedAt = obj.longOr("updatedAt", importedAt)
        if (importedAt < 0L || updatedAt < 0L) fail("图源「$id」的时间戳无效")
        return BackupSource(
            id = id,
            name = obj.stringOrNull("name")?.takeIf { it.isNotBlank() } ?: id,
            version = obj.stringOrNull("version").orEmpty(),
            description = obj.stringOrNull("description").orEmpty(),
            enabled = obj.boolOr("enabled", true),
            ruleJson = ruleJson,
            importedAt = importedAt,
            updatedAt = updatedAt,
        )
    }

    private fun parseComic(element: Any?, index: Int): BackupComic {
        val label = "漫画 #${index + 1}"
        val obj = element as? JsonObject ?: fail("$label 格式错误")
        val title = obj.stringOrNull("title")?.trim().orEmpty()
        if (title.isEmpty()) fail("$label 缺少标题")
        val format = enumOrDefault(obj.stringOrNull("format"), ComicFormat.DIRECTORY, "$label 的格式")
        val pageCount = obj.intOr("pageCount", 0)
        if (pageCount < 0) fail("$label 的页数无效")
        val importedAt = obj.longOr("importedAt", 0L)
        if (importedAt < 0L) fail("$label 的导入时间无效")
        val lastReadAt = obj.longOrNull("lastReadAt")
        if (lastReadAt != null && lastReadAt < 0L) fail("$label 的最后阅读时间无效")
        val comic = BackupComic(
            title = title,
            author = obj.stringOrNull("author"),
            format = format,
            coverKey = obj.stringOrNull("coverKey"),
            pageCount = pageCount,
            importedAt = importedAt,
            lastReadAt = lastReadAt,
            sourceId = obj.stringOrNull("sourceId"),
            remoteUrl = obj.stringOrNull("remoteUrl"),
            coverUrl = obj.stringOrNull("coverUrl"),
        )
        if (format == ComicFormat.ONLINE) {
            if (comic.sourceId.isNullOrBlank() || comic.remoteUrl.isNullOrBlank()) {
                fail("$label 是在线漫画，但缺少图源 id 或详情地址")
            }
        }
        return comic
    }

    private fun parseProgress(element: Any?, index: Int, comicCount: Int): BackupProgress {
        val label = "阅读进度 #${index + 1}"
        val obj = element as? JsonObject ?: fail("$label 格式错误")
        val comicIndex = obj.intOrNull("comicIndex") ?: fail("$label 缺少漫画序号")
        if (comicIndex !in 0 until comicCount) fail("$label 引用了不存在的漫画序号 $comicIndex")
        val pageIndex = obj.intOrNull("pageIndex") ?: fail("$label 缺少页码")
        if (pageIndex < 0) fail("$label 的页码无效")
        val updatedAt = obj.longOr("updatedAt", 0L)
        if (updatedAt < 0L) fail("$label 的更新时间无效")
        return BackupProgress(
            comicIndex = comicIndex,
            pageIndex = pageIndex,
            updatedAt = updatedAt,
            chapterUrl = obj.stringOrNull("chapterUrl"),
            chapterTitle = obj.stringOrNull("chapterTitle"),
        )
    }

    private fun parseBookmark(element: Any?, index: Int, comicCount: Int): BackupBookmark {
        val label = "书签 #${index + 1}"
        val obj = element as? JsonObject ?: fail("$label 格式错误")
        val comicIndex = obj.intOrNull("comicIndex") ?: fail("$label 缺少漫画序号")
        if (comicIndex !in 0 until comicCount) fail("$label 引用了不存在的漫画序号 $comicIndex")
        val pageIndex = obj.intOrNull("pageIndex") ?: fail("$label 缺少页码")
        if (pageIndex < 0) fail("$label 的页码无效")
        val createdAt = obj.longOr("createdAt", 0L)
        if (createdAt < 0L) fail("$label 的创建时间无效")
        return BackupBookmark(comicIndex = comicIndex, pageIndex = pageIndex, createdAt = createdAt)
    }

    private fun fail(message: String): Nothing = throw BackupFormatException(message)

    private fun JsonObject.stringOrNull(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: fail("字段 $key 应为字符串")
        if (!primitive.isString) fail("字段 $key 应为字符串")
        return primitive.content
    }

    private fun JsonObject.intOrNull(key: String): Int? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        return (element as? JsonPrimitive)?.intOrNull
    }

    private fun JsonObject.intOr(key: String, default: Int): Int = intOrNull(key) ?: default

    private fun JsonObject.longOrNull(key: String): Long? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        return (element as? JsonPrimitive)?.longOrNull
    }

    private fun JsonObject.longOr(key: String, default: Long): Long = longOrNull(key) ?: default

    private fun JsonObject.floatOr(key: String, default: Float): Float =
        (this[key] as? JsonPrimitive)?.floatOrNull ?: default

    private fun JsonObject.boolOr(key: String, default: Boolean): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

    private fun JsonObject.objectOrEmpty(key: String): JsonObject {
        val element = this[key] ?: return JsonObject(emptyMap())
        if (element is JsonNull) return JsonObject(emptyMap())
        return element as? JsonObject ?: fail("字段 $key 应为 JSON 对象")
    }

    private fun JsonObject.arrayOrEmpty(key: String): List<Any> {
        val element = this[key] ?: return emptyList()
        if (element is JsonNull) return emptyList()
        val array = element as? JsonArray ?: fail("字段 $key 应为数组")
        return array.toList()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T, label: String): T {
        if (raw == null) return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: fail("备份中的${label}无效：$raw")
    }
}
