package com.wangzan101.mika.backup

import com.wangzan101.mika.settings.AesGcmKeyCipher
import com.wangzan101.mika.settings.KeyCipher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.xml.parsers.DocumentBuilderFactory

/**
 * [BackupPrefs] on its own. The export key stands for the old install's KeyStore key, the
 * import key for the fresh install's; a third key encrypts the entries nobody can read.
 */
class BackupPrefsTest {
    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val exportKey = newKey()
    private val importKey = newKey()
    private val exportCipher: KeyCipher = AesGcmKeyCipher { exportKey }
    private val importCipher: KeyCipher = AesGcmKeyCipher { importKey }
    private val lostCipher: KeyCipher = AesGcmKeyCipher { newKey() }

    private fun sealed(cipher: KeyCipher, plain: String): String =
        Base64.getEncoder().encodeToString(cipher.encrypt(plain.toByteArray()))

    private fun opened(cipher: KeyCipher, value: String): String =
        String(cipher.decrypt(Base64.getDecoder().decode(value)), Charsets.UTF_8)

    private fun map(vararg entries: Pair<String, String>): String =
        JsonObject(entries.toMap().mapValues { JsonPrimitive(it.value) }).toString()

    /** {名字: 文本} 形式的 JSON 值。 */
    private fun stringMap(json: String): Map<String, String> =
        Json.parseToJsonElement(json).jsonObject.mapValues { it.value.jsonPrimitive.content }

    private fun xml(vararg entries: Pair<String, String>): ByteArray =
        ("""<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>""" +
            entries.joinToString("") { """<string name="${it.first}">${it.second}</string>""" } + "</map>").toByteArray()

    private fun value(xml: ByteArray, key: String): String? {
        val strings = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.inputStream()).getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val element = strings.item(i) as Element
            if (element.getAttribute("name") == key) return element.textContent
        }
        return null
    }

    private fun export(vararg entries: Pair<String, String>) =
        BackupPrefs.transformForExport(xml(*entries), "feature_flags.xml") { exportCipher }

    private fun import(aliases: Map<String, String>, vararg entries: Pair<String, String>) =
        BackupPrefs.transformForImport(xml(*entries), "feature_flags.xml", aliases) { importCipher }

    /**
     * image_service_keys / video_service_keys 里是 {服务 id: 各自加密的 base64 密文}。导出时逐个解开:
     * 解不开的那几段不带走,其余照常带走,不整个丢掉。
     */
    @Test fun jsonMapEntriesAreDecryptedOneByOne() {
        val (plain, transformed, skipped) = export(
            "image_service_keys" to map("relay" to sealed(exportCipher, "sk-a"), "lost" to sealed(lostCipher, "sk-b")),
        )
        assertEquals(mapOf("image_service_keys" to "mika-provider-keys"), transformed)
        assertTrue(skipped.isEmpty())
        assertEquals(mapOf("relay" to "sk-a"), stringMap(value(plain, "image_service_keys")!!))
    }

    /** 最后一个服务删掉以后存的是空对象,这是正常状态:照常带走,不算解不开。 */
    @Test fun emptyJsonMapIsKeptAndNotSkipped() {
        val (plain, transformed, skipped) = export("image_service_keys" to "{}")
        assertEquals(mapOf("image_service_keys" to "mika-provider-keys"), transformed)
        assertTrue(skipped.isEmpty())
        assertEquals("{}", value(plain, "image_service_keys"))
    }

    /** 值不是 JSON 对象、或一段都解不开:和单个值解不开一样,整个键丢掉并报出来。 */
    @Test fun jsonMapWithNothingReadableIsDropped() {
        val (single, transformed, skipped) = export("image_service_keys" to sealed(exportCipher, "not a map"))
        assertEquals(emptyMap<String, String>(), transformed)
        assertEquals(listOf("image_service_keys"), skipped)
        assertNull(value(single, "image_service_keys"))

        val (allLost, transformed2, skipped2) = export("video_service_keys" to map("relay" to sealed(lostCipher, "sk-b")))
        assertEquals(emptyMap<String, String>(), transformed2)
        assertEquals(listOf("video_service_keys"), skipped2)
        assertNull(value(allLost, "video_service_keys"))
    }

    /** 导入:包里的 {服务 id: 明文} 逐个用新装的密钥加密成设置读取端读的格式。 */
    @Test fun jsonMapIsEncryptedEntryByEntryOnImport() {
        val aliases = mapOf("image_service_keys" to "mika-provider-keys")
        val stored = stringMap(value(import(aliases, "image_service_keys" to map("relay" to "sk-a", "second" to "sk-b")), "image_service_keys")!!)
        assertEquals(setOf("relay", "second"), stored.keys)
        assertEquals(mapOf("relay" to "sk-a", "second" to "sk-b"), stored.mapValues { opened(importCipher, it.value) })

        assertTrue(stringMap(value(import(aliases, "image_service_keys" to "{}"), "image_service_keys")!!).isEmpty())
    }

    /** 没登记的键原样拷贝;登记成整值加密的键还是整值解开、整值加密。 */
    @Test fun otherKindsAreUnchanged() {
        val (plain, transformed, skipped) = export(
            "image_settings" to """{"services":[{"id":"img-1"}]}""",
            "speech_doubao_credentials_encrypted" to sealed(exportCipher, """{"apiKey":"db-key"}"""),
        )
        assertEquals(mapOf("speech_doubao_credentials_encrypted" to "mika-speech-keys"), transformed)
        assertTrue(skipped.isEmpty())
        assertEquals("""{"services":[{"id":"img-1"}]}""", value(plain, "image_settings"))
        assertEquals("""{"apiKey":"db-key"}""", value(plain, "speech_doubao_credentials_encrypted"))

        val restored = import(
            transformed,
            "image_settings" to """{"services":[]}""",
            "speech_doubao_credentials_encrypted" to """{"apiKey":"db-key"}""",
        )
        assertEquals("""{"services":[]}""", value(restored, "image_settings"))
        assertEquals("""{"apiKey":"db-key"}""", opened(importCipher, value(restored, "speech_doubao_credentials_encrypted")!!))
    }
}
