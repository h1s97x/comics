package com.zenkit.comics.domain.source

/** 规则引擎执行失败（中文消息）；[retryable] 表示是否值得让用户重试（如超时、5xx、429）。 */
class SourceRequestException(
    message: String,
    val retryable: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)
