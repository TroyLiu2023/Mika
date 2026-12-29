package com.wangzan101.mika.voice.model

import android.content.ContextWrapper
import com.wangzan101.mika.core.model.TtsCapabilities
import com.wangzan101.mika.core.model.TtsRequest
import com.wangzan101.mika.voice.model.adapters.VendorTtsAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.concurrent.TimeUnit

/** 目录表单里给 ElevenLabs 朗读模型填的「接口地址」是合成请求的基地址(和火山、百炼、MiniMax 一样),不是只收下不用。 */
class ElevenLabsEndpointTtsTest {
    private val server = MockWebServer().apply { start() }

    @After fun stop() = server.shutdown()

    private fun model(endpoint: String) = ResolvedVoiceModel(
        service = VoiceService("elevenlabs", "ElevenLabs", VoiceAccount.None),
        model = VoiceModel("elevenlabs", "eleven_multilingual_v2", "Multilingual v2", tts = TtsBinding(TtsProtocol.ElevenLabsSpeech, endpoint, voice = "voice-1")),
        account = ResolvedAccount.VoiceOwned("s", VoiceCredentials(apiKey = "k")),
        configurationFingerprint = "test",
    )

    @Test fun `the endpoint saved for an elevenlabs model is where synthesis goes`() = runBlocking {
        server.enqueue(MockResponse().setBody("pcm"))
        val speech = async(Dispatchers.IO) {
            VendorTtsAdapter(TtsProtocol.ElevenLabsSpeech).create(ContextWrapper(null), model(server.url("").toString().trimEnd('/')), TtsCapabilities())
                .synthesize(TtsRequest("hi"))
        }
        try {
            // 旧代码打的是官方地址:这里等不到请求
            val request = server.takeRequest(10, TimeUnit.SECONDS)
            assertNotNull("no request reached the saved endpoint", request)
            assertEquals("/v1/text-to-speech/voice-1?output_format=pcm_24000", request!!.path)
            assertEquals("k", request.getHeader("xi-api-key"))
        } finally {
            speech.cancel()
        }
    }
}
