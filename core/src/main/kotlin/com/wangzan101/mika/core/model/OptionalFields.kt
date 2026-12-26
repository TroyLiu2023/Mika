package com.wangzan101.mika.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * 请求里可有可无的字段(回复上限、关并行工具调用、提示词缓存键、流式用量选项、加密思考…)被服务端拒了怎么办,
 * 四个对话适配器共用一套:服务端回 [statuses] 之一(默认 400,或 422,如 Mistral 不收多余字段)并点了某个这次带了的字段的名
 * (不认这个字段,或数超过这个模型的上限)时,去掉它再发,这个模型之后的请求都不带,按服务端默认;不会因为它们让请求失败,
 * 也不会每次请求先白挨一个 400。每个字段最多去一次。回 422 却一个字段的名都没点时只拿提示词缓存键试一次(见 [Field.unnamed])。
 *
 * 每个任务建一个模型,子任务和它共用,可能几个协程同时用。
 */
internal class OptionalFields(private val statuses: Set<Int> = setOf(400, 422)) {
    /**
     * 一个可选字段。[name] 是适配器发请求时认的名字;服务端的报错 `error.param` 是它,或内容里出现 [marks] 之一
     * (默认就是 [name]),算点了它的名。[unnamed] 的字段(提示词缓存键)在服务端回 422 却一个字段的名都没点时也先去掉试一次,见 [send]。
     */
    class Field(val name: String, val marks: List<String> = listOf(name), val unnamed: Boolean = false)

    private val rejected: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * 发一次;[sent] 是这次请求会带上的可选字段(已经被拒过的不用自己去掉),[send] 收到的是这次不发的字段名。
     * 被点了名就记下、去掉再发,直到服务端不再点名。
     *
     * 回 422 却一个字段的名都没点时(有的网关对不认的字段只回一句「参数不支持」,不说哪个,issue #1616):
     * 先去掉 [Field.unnamed] 的那个试一次,成了才记下;去掉之后还是被拒就按原来那一次交回、不记。
     * 猜错了不能让这个模型从此丢掉缓存路由。不点名的 400 不试:多半是别的事(上下文超长、试调用没通过),试调用失败只发一次请求。
     * 只试能盲试的字段:去掉回复上限、关并行工具调用这类会改回复,不猜。
     */
    suspend fun send(sent: List<Field>, send: suspend (omit: Set<String>) -> RawResponse): RawResponse {
        while (true) {
            val omit = rejected.toSet()
            val response = send(omit)
            if (response.status !in statuses) return response
            val param = paramOf(response.body)
            val carried = sent.filter { it.name !in omit }
            val named = carried.firstOrNull { f -> param == f.name || f.marks.any { it in response.body } }
            if (named != null) {
                rejected += named.name
                continue
            }
            // 没点名时只对 422 试:它多半是「不收多余字段」;不点名的 400 常是别的意思(上下文超长、试调用没通过),不猜
            val guess = carried.firstOrNull { it.unnamed }?.takeIf { param.isNullOrEmpty() && response.status == 422 } ?: return response
            val retry = send(omit + guess.name)
            if (retry.status in 200..299) {
                rejected += guess.name
                return retry
            }
            // 没成:还是 400 / 422 就不是它的事,按原来那一次交回、不记;别的状态码(换密钥、退避)照常交回那一次
            return if (retry.status in statuses) response else retry
        }
    }

    private fun paramOf(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        return (((root["error"] as? JsonObject)?.get("param") ?: root["param"]) as? JsonPrimitive)?.contentOrNull
    }
}
