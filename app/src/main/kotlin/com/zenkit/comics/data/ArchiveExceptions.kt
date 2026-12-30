package com.zenkit.comics.data

import com.github.junrar.exception.NotRarArchiveException
import com.github.junrar.exception.UnsupportedDictionarySizeException
import com.github.junrar.exception.UnsupportedRarEncryptedException
import com.github.junrar.exception.UnsupportedRarMethodException
import com.github.junrar.exception.UnsupportedRarVersionException
import com.github.junrar.exception.WrongPasswordException
import java.io.IOException

/** 归档读取失败（损坏、加密或不支持的压缩方式），message 直接展示给用户。 */
class ArchiveReadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** 把 junrar 的异常翻译成面向用户的提示。 */
internal fun rarErrorMessage(error: Throwable): String = when (error) {
    is NotRarArchiveException -> "不是有效的 RAR 压缩包"
    is UnsupportedRarVersionException -> "暂不支持该版本的 RAR 压缩包"
    is WrongPasswordException, is UnsupportedRarEncryptedException -> "RAR 压缩包已加密，暂不支持带密码的压缩包"
    is UnsupportedRarMethodException -> "RAR 使用了不支持的压缩方式"
    is UnsupportedDictionarySizeException -> "RAR 压缩参数（字典大小）超出支持范围"
    else -> "无法读取 RAR 压缩包，文件可能已损坏（${error.message ?: error.javaClass.simpleName}）"
}
