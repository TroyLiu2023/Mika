package com.wangzan101.mika.cap.web

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 往别的线程派一次性任务的时限与撤回:边界用虚拟时钟钉死。 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AwaitPostedTest {
    @Test fun taskRunsInTimeDeliversValue() = runTest {
        val result = awaitPosted(1_000L, post = { it.run(); true }, retract = {}) { "typed" }
        assertEquals("typed", result)
    }

    /** 线程已死(post 直接 false):立刻 null,不等满时限。 */
    @Test fun postRejectedReturnsNullAtOnce() = runTest {
        val result = awaitPosted<String>(60_000L, post = { false }, retract = {}) { "typed" }
        assertNull(result)
    }

    /** 线程卡死:到点 null、任务被撤回;撤回后被存下的任务再跑也不生效(迟到的输入不落字)。 */
    @Test(timeout = 10_000) fun stuckThreadTimesOutRetractsAndLateRunIsDead() = runTest {
        var stored: Runnable? = null
        var retracted: Runnable? = null
        var blockRan = false
        val wait = async {
            awaitPosted(1_000L, post = { stored = it; true }, retract = { retracted = it }) { blockRan = true; "typed" }
        }
        runCurrent()
        assertNotNull("任务已派出去", stored)
        advanceTimeBy(999); runCurrent()
        assertFalse("差一毫秒不该放弃", wait.isCompleted)
        advanceTimeBy(1); runCurrent()
        assertNull(wait.await())
        assertTrue("到点要撤回任务", retracted === stored)
        stored!!.run() // 撤回之后内核「缓过来」再跑:活性检查挡着,block 不得执行
        assertFalse(blockRan)
    }

    /** 等的一方被取消(任务整体被停):也要撤回,别留一个孤儿任务在别的线程。 */
    @Test fun cancellingTheWaitRetractsTheTask() = runTest {
        var stored: Runnable? = null
        var retracted: Runnable? = null
        val wait = async {
            awaitPosted(60_000L, post = { stored = it; true }, retract = { retracted = it }) { "typed" }
        }
        runCurrent()
        wait.cancelAndJoin()
        assertTrue(retracted === stored)
    }

    /** block 抛异常按没成(null)报,和改动前 runCatching 的语义一致。 */
    @Test fun blockThrowingIsNull() = runTest {
        val result = awaitPosted<String>(1_000L, post = { it.run(); true }, retract = {}) { throw IllegalStateException("x") }
        assertNull(result)
    }
}
