package com.zenkit.comics.data

import java.io.File

/**
 * 封面缩略图磁盘缓存：
 * - 本地漫画：`<staging>/thumb.v1.jpg`，与页面索引 / 尺寸缓存同目录，随漫画删除一并清理；
 * - 在线漫画：应用私有目录 `cover_thumbs/<bookId>_<reqW>x<reqH>.v1.jpg`，刷新封面时按前缀清理。
 * 缩略图以 JPEG 字节存盘，重开应用后直接解码小图，不再重复解码原始大图。
 */
class CoverThumbStore(private val onlineDir: File) {
    fun localFile(sourcePath: String): File? = stagingDirOf(sourcePath)?.let { File(it, LOCAL_NAME) }

    fun onlineFile(bookId: Long, reqW: Int, reqH: Int): File =
        File(onlineDir, "${bookId}_${reqW}x$reqH.v1.jpg")

    fun read(file: File?): ByteArray? {
        if (file == null || !file.isFile) return null
        return runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** 原子写入缩略图字节（先写 .tmp 再改名）；写入失败返回 false，不影响正常显示。 */
    fun write(file: File?, bytes: ByteArray): Boolean {
        if (file == null || bytes.isEmpty()) return false
        return runCatching {
            val dir = file.parentFile ?: return false
            if (!dir.isDirectory && !dir.mkdirs()) return false
            val temp = File(dir, file.name + ".tmp")
            temp.writeBytes(bytes)
            if (!temp.renameTo(file)) {
                file.delete()
                if (!temp.renameTo(file)) {
                    temp.delete()
                    return false
                }
            }
            true
        }.getOrDefault(false)
    }

    /** 删除某本在线漫画的所有缩略图（刷新封面 / 删除漫画时用）。 */
    fun clearOnline(bookId: Long) {
        val prefix = "${bookId}_"
        runCatching {
            onlineDir.listFiles()?.forEach { file ->
                if (file.name.startsWith(prefix) && file.name.endsWith(".jpg")) file.delete()
            }
        }
    }

    /** 删除本地漫画的缩略图（刷新封面时用）。 */
    fun clearLocal(sourcePath: String) {
        runCatching { localFile(sourcePath)?.takeIf { it.isFile }?.delete() }
    }

    companion object {
        const val LOCAL_NAME = "thumb.v1.jpg"
    }
}
