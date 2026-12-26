package com.wangzan101.mika.core.model

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Chat Completions 和 Responses 都把对话的会话号发作 `prompt_cache_key`:同一段对话每一步、每个模型都是同一个键,
 * 换一段对话就不同;服务端点名不认这个字段时去掉重发,这个模型之后都不带。
 */
class PromptCacheKeyTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private val caps = Capabilities(true, false, 128000, false)
    private val user = listOf(Message(Role.User, listOf(Part.Text("hi")), Author.User))
    private fun base() = server.url("/v1").toString().trimEnd('/')
    private fun sent(): JsonObject = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
    private fun key(body: JsonObject) = body["prompt_cache_key"]?.jsonPrimitive?.content
    private fun chatOk() = MockResponse().setHeader("Content-Type", "application/json")
        .setBody("""{"choices":[{"message":{"content":"a"}}]}""")
    private fun responsesOk() = MockResponse().setHeader("Content-Type", "text/event-stream")
        .setBody("""data: {"type":"response.completed","response":{"status":"completed"}}""" + "\n\n")
    private fun rejected(status: Int) = MockResponse().setResponseCode(status)
        .setBody("""{"error":{"message":"Unrecognized request argument: prompt_cache_key","param":"prompt_cache_key"}}""")

    private fun chat(session: ModelSession?) =
        OpenAiCompatModel(base(), "sk", "m", caps, OkHttpClient(), promptCacheKey = session?.id)
    private fun responses(session: ModelSession?) =
        ResponsesModel(base(), BearerToken.fixed("k"), "gpt-x", caps, OkHttpClient(), promptCacheKey = session?.id)

    @Test fun sameConversationSharesOneKeyAcrossStepsAndModels() = runTest {
        val a = ModelSession.of("conv-a")
        // 主模型走 Responses、看图/轻量走 Chat Completions,各自重新建出来(同一段对话里每一步都按对话 id 取会话号)
        repeat(2) {
            server.enqueue(responsesOk()); responses(ModelSession.of("conv-a")).complete("s", user, emptyList())
            server.enqueue(chatOk()); chat(ModelSession.of("conv-a")).complete("s", user, emptyList())
        }
        val keys = List(4) { key(sent()) }
        assertEquals(List(4) { a.id }, keys)

        server.enqueue(chatOk()); chat(ModelSession.of("conv-b")).complete("s", user, emptyList())
        assertNotEquals(a.id, key(sent()))

        server.enqueue(chatOk()); chat(null).complete("s", user, emptyList())
        assertFalse(sent().containsKey("prompt_cache_key"))
    }

    @Test fun rejectedKeyIsDroppedAndNotSentAgain() = runTest {
        val session = ModelSession.of("conv-a")
        for (status in listOf(400, 422)) {
            val m = chat(session)
            server.enqueue(rejected(status)); server.enqueue(chatOk()); server.enqueue(chatOk())
            m.complete("s", user, emptyList())
            m.complete("s", user, emptyList())
            assertEquals(session.id, key(sent()))
            assertFalse(sent().containsKey("prompt_cache_key"))
            assertFalse(sent().containsKey("prompt_cache_key"))
        }

        val r = responses(session)
        server.enqueue(rejected(400)); server.enqueue(responsesOk()); server.enqueue(responsesOk())
        r.complete("s", user, emptyList())
        r.complete("s", user, emptyList())
        assertEquals(session.id, key(sent()))
        assertFalse(sent().containsKey("prompt_cache_key"))
        assertFalse(sent().containsKey("prompt_cache_key"))
    }

    private fun rejectedWithoutName(status: Int) = MockResponse().setResponseCode(status)
        .setBody("""{"error":{"message":"字段不受支持或格式错误，请检查请求参数。","param":""}}""")

    /** issue #1616:网关不认这个字段却不说名字(422、param 为空)→ 先去掉它试一次,成了这个模型之后都不带。 */
    @Test fun unnamedRejectionDropsTheKeyOnceAndKeepsItDropped() = runTest {
        val session = ModelSession.of("conv-a")
        val m = chat(session)
        server.enqueue(rejectedWithoutName(422)); server.enqueue(chatOk()); server.enqueue(chatOk())
        m.complete("s", user, emptyList())
        m.complete("s", user, emptyList())
        assertEquals(session.id, key(sent()))
        assertFalse(sent().containsKey("prompt_cache_key"))
        assertFalse(sent().containsKey("prompt_cache_key"))

        val r = responses(session)
        server.enqueue(rejectedWithoutName(422)); server.enqueue(responsesOk()); server.enqueue(responsesOk())
        r.complete("s", user, emptyList())
        r.complete("s", user, emptyList())
        assertEquals(session.id, key(sent()))
        assertFalse(sent().containsKey("prompt_cache_key"))
        assertFalse(sent().containsKey("prompt_cache_key"))
    }

    /** 不带字段名的失败也常和缓存键无关:422 去掉它还被拒就照常报错、不记,之后的请求照旧带键;不点名的 400 根本不试,只发一个请求。 */
    @Test fun unrelatedUnnamedFailuresKeepTheKey() = runTest {
        val session = ModelSession.of("conv-a")
        val m = chat(session)
        fun otherField() = MockResponse().setResponseCode(422)
            .setBody("""{"error":{"message":"Input validation error","detail":"messages[1].role is required"}}""")
        server.enqueue(otherField()); server.enqueue(otherField()); server.enqueue(chatOk())
        assertTrue(runCatching { m.complete("s", user, emptyList()) }.isFailure)
        assertEquals(2, server.requestCount)
        assertEquals(session.id, key(sent()))
        assertFalse(sent().containsKey("prompt_cache_key"))
        m.complete("s", user, emptyList())
        assertEquals(session.id, key(sent()))

        val n = chat(session)
        val before = server.requestCount
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":"context_length_exceeded","message":"too long","param":null}}"""))
        assertTrue(runCatching { n.complete("s", user, emptyList()) }.isFailure)
        assertEquals(before + 1, server.requestCount)
        assertEquals(session.id, key(sent()))
    }
}
