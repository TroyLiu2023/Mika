package com.wangzan101.mika.cap.phonedata

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class AwaitOutcomeTest {
    private val direct = Executor { it.run() }

    /** 系统服务一直不回话:到点返回 null,不再无限等(改动前这里会永远挂起)。timeout 兜底:真挂起时 10 秒内判红。 */
    @Test(timeout = 10_000) fun noAnswerReturnsNullAfterTimeout() = runTest {
        val result = awaitOutcome<String, Exception>(timeoutMs = 50, executor = direct) { _, _ -> }
        assertNull(result)
    }

    @Test fun resultBeforeTimeoutIsReturned() = runTest {
        val result = awaitOutcome<String, Exception>(timeoutMs = 1_000, executor = direct) { r, _ -> r.onResult("rows") }
        assertEquals("rows", result)
    }

    /** onError 经 mapError 换成调用方认的异常再抛(HealthData 靠它把安全错误换成 SecurityException)。 */
    @Test fun errorIsMappedBeforeThrowing() = runTest {
        val thrown = runCatching {
            // 协程恢复异常时会做栈恢复(复制一份),断言类型和消息、不断言同一实例
            awaitOutcome<String, Exception>(timeoutMs = 1_000, executor = direct, mapError = { SecurityException("denied") }) { r, _ -> r.onError(Exception("security")) }
        }.exceptionOrNull()
        assertTrue(thrown is SecurityException)
        assertEquals("denied", thrown?.message)
    }

    /** 请求本身同步抛(如权限在调用瞬间被拒):原样传播,和改动前的语义一致。 */
    @Test fun callThrowingSynchronouslyPropagates() = runTest {
        val thrown = runCatching {
            awaitOutcome<String, Exception>(timeoutMs = 1_000, executor = direct) { _, _ -> throw SecurityException("gone") }
        }.exceptionOrNull()
        assertTrue(thrown is SecurityException)
    }
}
