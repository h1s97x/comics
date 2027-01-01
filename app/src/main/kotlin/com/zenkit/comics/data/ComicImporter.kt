package com.zenkit.comics.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.ImageFiles
import com.zenkit.comics.domain.PathInference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipException

sealed interface ImportResult {
    data class Success(val bookId: Long, val title: String, val pageCount: Int) : ImportResult

    data class Failure(val message: String) : ImportResult
}

/** 通过系统文件选择器（SAF）导入漫画：文件夹或 ZIP / RAR / 7Z / EPUB 等压缩包复制到应用私有目录后入库。 */
class ComicImporter(
    private val resolver: ContentResolver,
    private val fileStore: ComicFileStore,
    private val repository: ComicRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * 读取系统文件选择器选中的文本文件（如用户自备的图源 JSON），限制最大字节数，UTF-8 去 BOM。
     * 读不到或超过上限返回 null，由界面给出中文提示。
     */
    suspend fun readText(uri: Uri, maxBytes: Int = 64 * 1024): String? = withContext(Dispatchers.IO) {
        runCatching {
            resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(maxBytes + 1)
                var read = 0
                while (read < buffer.size) {
                    val count = input.read(buffer, read, buffer.size - read)
                    if (count < 0) break
                    read += count
                }
                if (read > maxBytes) null else String(buffer, 0, read, Charsets.UTF_8).removePrefix("\uFEFF")
            }
        }.getOrNull()
    }

    /** 把文本写入系统文件选择器选中的文件（如导出备份 JSON），返回是否写入成功。 */
    suspend fun writeText(uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            resolver.openOutputStream(uri, "wt")?.use { output ->
                output.write(text.toByteArray(Charsets.UTF_8))
                output.flush()
                true
            } ?: false
        }.getOrDefault(false)
    }

    /** 导入文件夹（ACTION_OPEN_DOCUMENT_TREE 返回的树 URI），只复制图片与 ComicInfo.xml。 */
    suspend fun importTree(treeUri: Uri): ImportResult {
        val staging = fileStore.newStagingDir()
        val sourceDir = fileStore.sourceDir(staging)
        try {
            val rootName = queryTreeName(treeUri) ?: "未命名漫画"
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            copyChildren(treeUri, rootDocId, sourceDir)
            val scanned = ComicScanner.scanDirectory(sourceDir, rootName)
            if (scanned.pages.isEmpty()) {
                return fail(staging, "文件夹中没有找到图片（支持 JPG / PNG / WebP / GIF / BMP）")
            }
            ComicIndexStore.save(sourceDir.absolutePath, scanned.pages)
            val bookId = repository.insertComic(
                Comic(
                    id = 0,
                    title = scanned.title,
                    author = scanned.author,
                    format = ComicFormat.DIRECTORY,
                    sourcePath = sourceDir.absolutePath,
                    coverKey = scanned.coverKey,
                    pageCount = scanned.pages.size,
                    importedAt = now(),
                    lastReadAt = null,
                ),
            )
            return ImportResult.Success(bookId, scanned.title, scanned.pages.size)
        } catch (e: CancellationException) {
            runCatching { staging.deleteRecursively() }
            throw e
        } catch (e: Exception) {
            return fail(staging, "读取文件夹失败：${e.message ?: "未知错误"}")
        }
    }

    /** 导入压缩包（ACTION_OPEN_DOCUMENT 返回的文档 URI）：ZIP / CBZ / RAR / CBR / 7Z / CB7 / EPUB。 */
    suspend fun importArchive(uri: Uri): ImportResult {
        val fileName = queryDocumentName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名漫画"
        val format = PathInference.archiveFormat(fileName)
            ?: return ImportResult.Failure("仅支持 ZIP / CBZ / RAR / CBR / 7Z / CB7 / EPUB 压缩包")
        val staging = fileStore.newStagingDir()
        val sourceDir = fileStore.sourceDir(staging)
        try {
            val archive = File(sourceDir, "archive.${format.name.lowercase()}")
            val input = resolver.openInputStream(uri) ?: return fail(staging, "无法打开所选文件")
            input.use { source -> archive.outputStream().use { target -> source.copyTo(target) } }
            val scanned = scanArchive(archive, format, fileName)
                ?: return fail(staging, zipErrorMessage(format))
            if (scanned.pages.isEmpty()) {
                return fail(staging, "压缩包中没有找到图片（支持 JPG / PNG / WebP / GIF / BMP）")
            }
            ComicIndexStore.save(archive.absolutePath, scanned.pages)
            val bookId = repository.insertComic(
                Comic(
                    id = 0,
                    title = scanned.title,
                    author = scanned.author,
                    format = format,
                    sourcePath = archive.absolutePath,
                    coverKey = scanned.coverKey,
                    pageCount = scanned.pages.size,
                    importedAt = now(),
                    lastReadAt = null,
                ),
            )
            return ImportResult.Success(bookId, scanned.title, scanned.pages.size)
        } catch (e: CancellationException) {
            runCatching { staging.deleteRecursively() }
            throw e
        } catch (e: ArchiveReadException) {
            return fail(staging, e.message ?: "无法读取压缩包")
        } catch (e: Exception) {
            return fail(staging, "导入失败：${e.message ?: "未知错误"}")
        }
    }

    /** 按格式分发扫描；ZIP 系归档损坏时返回 null，其余错误以 ArchiveReadException 抛出。 */
    private fun scanArchive(file: File, format: ComicFormat, fileName: String): ScannedComic? = try {
        when (format) {
            ComicFormat.ZIP, ComicFormat.CBZ -> ComicScanner.scanArchive(file, format, fileName)
            ComicFormat.RAR, ComicFormat.CBR -> ComicScanner.scanRar(file, format, fileName)
            ComicFormat.SEVEN_Z, ComicFormat.CB7 -> ComicScanner.scanSevenZ(file, format, fileName)
            ComicFormat.EPUB -> ComicScanner.scanEpub(file, fileName)
            ComicFormat.DIRECTORY, ComicFormat.ONLINE -> null
        }
    } catch (e: ArchiveReadException) {
        throw e
    } catch (_: ZipException) {
        null
    } catch (e: IOException) {
        throw ArchiveReadException("无法读取压缩包，文件可能已损坏（${e.message ?: "读取失败"}）", e)
    }

    private fun zipErrorMessage(format: ComicFormat): String = when (format) {
        ComicFormat.EPUB -> "无法读取 EPUB，文件可能已损坏或不是有效的 EPUB"
        else -> "无法读取压缩包，文件可能已损坏或不是有效的 ZIP 格式"
    }

    private fun fail(staging: File, message: String): ImportResult.Failure {
        runCatching { staging.deleteRecursively() }
        return ImportResult.Failure(message)
    }

    private fun copyChildren(treeUri: Uri, parentDocId: String, targetDir: File) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val cursor = resolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("无法读取文件夹内容")
        cursor.use { c ->
            while (c.moveToNext()) {
                val docId = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2)
                if (isUnsafeName(name) || ImageFiles.isIgnoredSegment(name)) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val subDir = File(targetDir, name)
                    copyChildren(treeUri, docId, subDir)
                } else if (ImageFiles.isImage(name) || ImageFiles.isComicInfo(name)) {
                    targetDir.mkdirs()
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val input = resolver.openInputStream(docUri) ?: throw IOException("无法打开 $name")
                    input.use { source ->
                        File(targetDir, name).outputStream().use { target -> source.copyTo(target) }
                    }
                }
            }
        }
    }

    private fun isUnsafeName(name: String): Boolean =
        name.isEmpty() || name == "." || name == ".." || name.contains('/') || name.contains('\\')

    private fun queryTreeName(treeUri: Uri): String? = runCatching {
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )
        resolver.query(rootDocUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    private fun queryDocumentName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()
}
