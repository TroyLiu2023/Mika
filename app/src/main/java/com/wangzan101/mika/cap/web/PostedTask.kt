package com.wangzan101.mika.cap.web

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 往另一个线程派一次性任务([post]/[retract] 即 Handler::post / Handler::removeCallbacks),最多等 [timeoutMs]:
 * 跑完交出结果;线程卡死、到点还没跑就撤回任务、返回 null——撤回让它缓过来时也不会迟到的再执行一遍
 * (网页输入落字不能迟到)。任务体开头先查协程还活着才执行:撤回输掉竞态、任务已被取出时也不会真跑;
 * 仅剩的窗口是检查通过后超时恰好落在 block 执行里,那一刻结果丢弃、按超时算。
 * [post] 直接失败(线程已死)立刻 null,不等满时限。纯逻辑,线程边界由调用方注入,测试用虚拟时钟。
 * (与无障碍那边的 awaitSystemCallback 同族;放在这而不是共享包,是因为能力目录之间不许互相引用。)
 */
internal suspend fun <T> awaitPosted(
    timeoutMs: Long,
    post: (Runnable) -> Boolean,
    retract: (Runnable) -> Unit,
    block: () -> T,
): T? = withTimeoutOrNull(timeoutMs) {
    suspendCancellableCoroutine<T?> { c ->
        val task = Runnable { if (c.isActive) c.resume(runCatching(block).getOrNull()) }
        c.invokeOnCancellation { retract(task) }
        if (!post(task) && c.isActive) c.resume(null)
    }
}
