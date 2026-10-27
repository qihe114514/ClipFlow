package com.qihe.clipflow.data.music

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 协程取消不能伪装成业务失败。
 *
 * `runCatching` 会把 `CancellationException` 一起吞掉，用户快速重新搜索时会看到
 * 「Job was cancelled」这种假错误。
 */
class RethrowOnCancelTest {

    @Test
    fun successIsWrapped() {
        val result = rethrowOnCancel { 42 }

        assertEquals(42, result.getOrNull())
    }

    @Test
    fun ordinaryExceptionBecomesFailure() {
        val result = rethrowOnCancel<Int> { throw IllegalStateException("boom") }

        assertTrue(result.isFailure)
        assertEquals("boom", result.exceptionOrNull()?.message)
    }

    @Test
    fun cancellationIsRethrownInsteadOfBecomingFailure() {
        try {
            rethrowOnCancel<Int> { throw CancellationException("cancelled") }
            fail("CancellationException 应当被重新抛出")
        } catch (e: CancellationException) {
            assertEquals("cancelled", e.message)
        }
    }
}
