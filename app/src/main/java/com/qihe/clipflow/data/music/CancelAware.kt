package com.qihe.clipflow.data.music

import kotlinx.coroutines.CancellationException

/**
 * 与 [runCatching] 相同，但让协程取消正常传播。
 *
 * `runCatching` 会把 `CancellationException` 一起捕获成 `Result.failure`，
 * 于是「用户快速重新搜索」会显示成「Job was cancelled」这类假失败。
 * 协程取消不是业务失败，必须原样抛出。
 */
internal inline fun <T> rethrowOnCancel(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
