package com.wangzan101.mika.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * 通话语音的凭据对话框里,密钥输入框的标签(`voice_field_api_key`)和 OpenAI 实时语音下的说明(`calls_voice_openai_key`)
 * 以前写死在界面代码里,非英语界面也显示英文。接上资源后,每种非英语语言都要有译文,条目缺失也算;
 * 本来就同形的(简体的「OpenAI API Key」、越南语的「API key」)列在 [sameSpelling] 里。
 */
class CallVoiceCredentialTranslationTest {
    private val entries = listOf("calls_voice_openai_key", "voice_field_api_key")

    private val others = listOf(
        "values-zh" to Locale.SIMPLIFIED_CHINESE,
        "values-b+zh+Hant" to Locale.TRADITIONAL_CHINESE,
        "values-ja" to Locale.JAPANESE,
        "values-ko" to Locale.KOREAN,
        "values-es" to Locale.forLanguageTag("es"),
        "values-pt" to Locale.forLanguageTag("pt"),
        "values-ru" to Locale.forLanguageTag("ru"),
        "values-tr" to Locale.forLanguageTag("tr"),
        "values-ar" to Locale.forLanguageTag("ar"),
        "values-fa" to Locale.forLanguageTag("fa"),
        // 印尼语的资源文件夹沿用安卓的旧语言代码 in
        "values-in" to Locale.forLanguageTag("id"),
        "values-vi" to Locale.forLanguageTag("vi"),
    )

    /** 条目名 to 可以与英文拼写相同的语言文件夹。 */
    private val sameSpelling = mapOf(
        "calls_voice_openai_key" to setOf("values-zh"),
        "voice_field_api_key" to setOf("values-vi"),
    )

    private val en = ResFileTexts.english

    @Test
    fun credentialDialogTextsAreTranslatedEverywhere() {
        val texts = others.associate { (folder, locale) -> folder to ResFileTexts(folder, locale) }
        val notTranslated = entries.flatMap { name ->
            assertTrue("English entry is missing: $name", en.strings.containsKey(name))
            others.filter { (folder, _) -> folder !in sameSpelling[name].orEmpty() }
                .filter { (folder, _) -> texts.getValue(folder).strings[name].let { it == null || it == en.strings[name] } }
                .map { (folder, _) -> "$folder/$name" }
        }
        assertEquals(emptyList<String>(), notTranslated)
    }
}
