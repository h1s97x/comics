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
import java.io.File
import java.io.IOException
import java.util.zip.ZipException

sealed interface ImportResult {
    data class Success(val bookId: Long, val title: String, val pageCount: Int) : ImportResult

    data class Failure(val message: String) : ImportResult
}

/** 通过系统文件选择器（SAF）导入漫画：文件夹、ZIP / CBZ 复制到应用私有目录后入库。 */
class ComicImporter(
    private val resolver: ContentResolver,
    private val fileStore: ComicFileStore,
    private val repository: ComicRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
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

    /** 导入 ZIP / CBZ 压缩包（ACTION_OPEN_DOCUMENT 返回的文档 URI）。 */
    suspend fun importArchive(uri: Uri): ImportResult {
        val fileName = queryDocumentName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名漫画"
        val format = PathInference.archiveFormat(fileName)
            ?: return ImportResult.Failure("仅支持 ZIP / CBZ 压缩包，RAR / 7Z 等格式将在后续版本支持")
        val staging = fileStore.newStagingDir()
        val sourceDir = fileStore.sourceDir(staging)
        try {
            val archive = File(sourceDir, "archive.${format.name.lowercase()}")
            val input = resolver.openInputStream(uri) ?: return fail(staging, "无法打开所选文件")
            input.use { source -> archive.outputStream().use { target -> source.copyTo(target) } }
            val scanned = try {
                ComicScanner.scanArchive(archive, format, fileName)
            } catch (_: ZipException) {
                return fail(staging, "无法读取压缩包，文件可能已损坏或不是 ZIP 格式")
            }
            if (scanned.pages.isEmpty()) {
                return fail(staging, "压缩包中没有找到图片（支持 JPG / PNG / WebP / GIF / BMP）")
            }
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
        } catch (e: Exception) {
            return fail(staging, "导入失败：${e.message ?: "未知错误"}")
        }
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
