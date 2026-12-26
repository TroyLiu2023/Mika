package com.wangzan101.mika.core.model

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** 可有可无的字段被服务端点名拒绝时去掉再发、之后不带:四个对话适配器共用的规则。 */
class OptionalFieldsTest {
    private val ok = RawResponse(200, null, "{}")
    private fun fields(vararg names: String) = names.map { OptionalFields.Field(it) }

    /** 照 [replies] 依次回,记下每次不发的字段。 */
    private suspend fun run(optional: OptionalFields, sent: List<OptionalFields.Field>, vararg replies: RawResponse): Pair<RawResponse, List<Set<String>>> {
        val omitted = mutableListOf<Set<String>>()
        val queue = ArrayDeque(replies.toList())
        return optional.send(sent) { omit -> omitted += omit; queue.removeFirst() } to omitted
    }

    @Test fun namedFieldsAreDroppedOneByOneAndStayDropped() = runTest {
        val optional = OptionalFields()
        val (reply, omitted) = run(optional, fields("alpha", "beta", "gamma"),
            RawResponse(400, null, """{"error":{"message":"Unknown parameter: 'beta'"}}"""),
            RawResponse(422, null, """{"detail":"extra field alpha not permitted"}"""), ok)
        assertEquals(200, reply.status)
        assertEquals(listOf(emptySet(), setOf("beta"), setOf("alpha", "beta")), omitted)
        // 之后的请求一上来就不带
        assertEquals(listOf(setOf("alpha", "beta")), run(optional, fields("alpha", "beta", "gamma"), ok).second)
    }

    @Test fun errorParamAndRegisteredMarksNameAField() = runTest {
        val include = OptionalFields.Field("include", listOf("reasoning.encrypted_content"))
        assertEquals(listOf(emptySet(), setOf("include")),
            run(OptionalFields(), listOf(include), RawResponse(400, null, """{"error":{"param":"include","message":"no"}}"""), ok).second)
        assertEquals(listOf(emptySet(), setOf("include")),
            run(OptionalFields(), listOf(include), RawResponse(400, null, "reasoning.encrypted_content is not supported"), ok).second)
    }

    @Test fun otherFailuresAreReturnedAsTheyAre() = runTest {
        // 没带的字段被提到、别的状态码、没点任何字段的名:都不重发
        for (reply in listOf(RawResponse(400, null, "beta is wrong"), RawResponse(500, null, "alpha"), RawResponse(400, null, "bad request"))) {
            val (got, omitted) = run(OptionalFields(), fields("alpha"), reply)
            assertEquals(reply, got)
            assertEquals(listOf(emptySet<String>()), omitted)
        }
    }

    /** 没点名的 422(issue #1616 的网关不认缓存键却不说名字):先拿标了 unnamed 的字段试一次,成了才记住。 */
    @Test fun unnamedRejectionTriesTheGuessOnceAndRemembersItOnlyOnSuccess() = runTest {
        val key = OptionalFields.Field("prompt_cache_key", unnamed = true)
        val optional = OptionalFields()
        val (reply, omitted) = run(optional, fields("max_tokens") + key,
            RawResponse(422, null, """{"error":{"message":"字段不受支持或格式错误，请检查请求参数。","param":""}}"""), ok)
        assertEquals(200, reply.status)
        assertEquals(listOf(emptySet(), setOf("prompt_cache_key")), omitted)
        // 成了才记住:之后的请求一上来就不带
        assertEquals(listOf(setOf("prompt_cache_key")), run(optional, fields("max_tokens") + key, ok).second)

        // 去掉了还是 422(说的是别的字段):不是它的事,按原来那一次交回,也不记住
        val other = OptionalFields()
        fun otherField() = RawResponse(422, null, """{"error":{"message":"Input validation error","detail":"messages[1].role is required"}}""")
        val first = otherField()
        val (got, tried) = run(other, fields("max_tokens") + key, first, otherField())
        assertSame(first, got)
        assertEquals(listOf(emptySet(), setOf("prompt_cache_key")), tried)
        assertEquals(listOf(emptySet<String>()), run(other, fields("max_tokens") + key, ok).second)

        // 不点名的 400 多半是别的意思(上下文超长、试调用没通过):不试
        val (bad, omitted400) = run(OptionalFields(), fields("max_tokens") + key, RawResponse(400, null, "bad request"))
        assertEquals(400, bad.status)
        assertEquals(listOf(emptySet<String>()), omitted400)

        // 试了撞上别的失败(限流、服务端错误):交回那一次,照常走退避;也不记
        val (later, omittedLater) = run(OptionalFields(), fields("max_tokens") + key,
            RawResponse(422, null, "bad"), RawResponse(500, null, "boom"))
        assertEquals(500, later.status)
        assertEquals(listOf(emptySet(), setOf("prompt_cache_key")), omittedLater)
    }

    @Test fun unnamedRejectionIsNotGuessedWithoutACandidateOrWhenAnotherFieldIsNamed() = runTest {
        // 没带可盲试的字段:不试
        val (none, omittedNone) = run(OptionalFields(), fields("max_tokens"), RawResponse(422, null, "bad"))
        assertEquals(422, none.status)
        assertEquals(listOf(emptySet<String>()), omittedNone)
        // 服务端点了名、点的不是可选字段:它在说别的事,不猜
        val key = OptionalFields.Field("prompt_cache_key", unnamed = true)
        val (named, omittedNamed) = run(OptionalFields(), fields("max_tokens") + key,
            RawResponse(422, null, """{"error":{"param":"messages","message":"bad"}}"""))
        assertEquals(422, named.status)
        assertEquals(listOf(emptySet<String>()), omittedNamed)
    }

    /** 原来没有这条路的 Gemini:回复上限超过模型上限被点名时去掉再发,之后不带。 */
    @Test fun geminiDropsARejectedOutputLimit() = runTest {
        val server = MockWebServer().also { it.start() }
        try {
            val model = GeminiModel(server.url("/").toString().trimEnd('/'), "k", "m", Capabilities(true, false, 32000, false, maxOutputTokens = 8000), OkHttpClient())
            val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))
            val reply = """{"candidates":[{"content":{"parts":[{"text":"ok"}]},"finishReason":"STOP"}]}"""
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"maxOutputTokens value of 8000 but the supported range is from 1 to 4097","status":"INVALID_ARGUMENT"}}"""))
            server.enqueue(MockResponse().setBody(reply))
            server.enqueue(MockResponse().setBody(reply))
            model.complete("s", user, emptyList())
            model.complete("s", user, emptyList())
            fun sentLimit() = (Json.parseToJsonElement(server.takeRequest().body.readUtf8()) as JsonObject).toString().contains("maxOutputTokens")
            assertTrue(sentLimit())
            assertFalse(sentLimit())
            assertFalse(sentLimit())
        } finally { server.shutdown() }
    }
}
