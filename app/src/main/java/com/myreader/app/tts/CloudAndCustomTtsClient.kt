package com.myreader.app.tts

import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.TtsSettings
import com.myreader.app.model.VoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * 1순위 클라우드 무료 티어(BYOK) 및 커스텀 OpenAI 호환 로컬 TTS 서버 통합 클라이언트.
 * - Google Cloud TTS (Neural2 / WaveNet · 월 100만~400만 자 무료)
 * - Azure AI Speech (F0 무료 티어 월 50만 자 · 한국어 9성우 + 영어 4성우)
 * - Custom OpenAI-compatible Server (CosyVoice 3.0 · Qwen3-TTS · Fish Speech · Kokoro-FastAPI)
 */
class CloudAndCustomTtsClient(cacheDir: File) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val audioCacheDir = File(cacheDir, "cloud_tts_cache").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun synthesizeToFile(
        enginePackage: String,
        text: String,
        voiceName: String,
        language: SpeechLanguage,
        rate: Float,
        pitch: Float,
        settings: TtsSettings
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) throw IllegalArgumentException("빈 텍스트입니다.")

            val clampedRate = rate.coerceIn(0.5f, 2.5f)
            val clampedPitch = pitch.coerceIn(0.6f, 1.5f)

            val cacheKey = sha256Hex(
                "$enginePackage|$voiceName|${language.localeTag}|${"%.2f".format(clampedRate)}|${"%.2f".format(clampedPitch)}|$cleanText"
            )
            val cachedFile = File(audioCacheDir, "$cacheKey.mp3")
            if (cachedFile.exists() && cachedFile.length() > 256L) {
                return@runCatching cachedFile
            }

            val bytes = when (enginePackage) {
                ENGINE_GOOGLE_CLOUD -> synthesizeGoogleCloud(
                    text = cleanText,
                    voiceName = voiceName,
                    language = language,
                    rate = clampedRate,
                    pitch = clampedPitch,
                    apiKey = settings.googleCloudApiKey.trim()
                )
                ENGINE_AZURE_SPEECH -> synthesizeAzureSpeech(
                    text = cleanText,
                    voiceName = voiceName,
                    language = language,
                    rate = clampedRate,
                    pitch = clampedPitch,
                    apiKey = settings.azureSpeechKey.trim(),
                    region = settings.azureSpeechRegion.trim().ifBlank { "koreacentral" }
                )
                ENGINE_CUSTOM_OPENAI -> synthesizeCustomOpenAi(
                    text = cleanText,
                    voiceName = settings.customTtsVoice.trim().ifBlank { voiceName.ifBlank { "alloy" } },
                    model = settings.customTtsModel.trim().ifBlank { "tts-1" },
                    rate = clampedRate,
                    baseUrl = settings.customTtsBaseUrl.trim(),
                    apiKey = settings.customTtsApiKey.trim()
                )
                else -> throw IllegalArgumentException("지원하지 않는 클라우드/커스텀 엔진입니다: $enginePackage")
            }

            if (bytes.size <= 256) {
                throw IllegalStateException("서버에서 유효한 오디오 데이터를 받지 못했습니다.")
            }

            val tempFile = File(audioCacheDir, "$cacheKey.${UUID.randomUUID()}.tmp")
            tempFile.writeBytes(bytes)
            if (cachedFile.exists()) cachedFile.delete()
            if (!tempFile.renameTo(cachedFile)) {
                tempFile.copyTo(cachedFile, overwrite = true)
                runCatching { tempFile.delete() }
            }
            trimCacheIfNeeded()
            cachedFile
        }
    }

    private fun synthesizeGoogleCloud(
        text: String,
        voiceName: String,
        language: SpeechLanguage,
        rate: Float,
        pitch: Float,
        apiKey: String
    ): ByteArray {
        if (apiKey.isBlank()) {
            throw IllegalStateException("Google Cloud API 키를 설정창에서 입력해 주세요.")
        }
        val bodyStr = buildGoogleCloudRequestJson(text, voiceName, language, rate, pitch)
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val url = "https://texttospeech.googleapis.com/v1/text:synthesize?key=$encodedKey"
        val req = Request.Builder()
            .url(url)
            .post(bodyStr.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(req).execute().use { resp ->
            val respText = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Google Cloud TTS 오류 (${resp.code}): ${respText.take(160)}")
            }
            val root = json.parseToJsonElement(respText).jsonObject
            val audioB64 = root["audioContent"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Google Cloud 응답에 audioContent가 없습니다.")
            return Base64.getDecoder().decode(audioB64)
        }
    }

    private fun synthesizeAzureSpeech(
        text: String,
        voiceName: String,
        language: SpeechLanguage,
        rate: Float,
        pitch: Float,
        apiKey: String,
        region: String
    ): ByteArray {
        if (apiKey.isBlank()) {
            throw IllegalStateException("Azure Speech API 키를 설정창에서 입력해 주세요.")
        }
        val ssml = buildAzureSsml(text, voiceName, language, rate, pitch)
        val url = "https://${region}.tts.speech.microsoft.com/cognitiveservices/v1"
        val req = Request.Builder()
            .url(url)
            .header("Ocp-Apim-Subscription-Key", apiKey)
            .header("Content-Type", "application/ssml+xml")
            .header("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
            .header("User-Agent", "GeulsumReader")
            .post(ssml.toRequestBody(SSML_MEDIA_TYPE))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException("Azure Speech 오류 (${resp.code}): ${errBody.take(160)}")
            }
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun synthesizeCustomOpenAi(
        text: String,
        voiceName: String,
        model: String,
        rate: Float,
        baseUrl: String,
        apiKey: String
    ): ByteArray {
        if (baseUrl.isBlank()) {
            throw IllegalStateException("커스텀 TTS 서버 URL을 설정창에서 입력해 주세요.")
        }
        val endpoint = normalizeCustomSpeechEndpoint(baseUrl)
        val bodyStr = buildCustomOpenAiRequestJson(text, model, voiceName, rate)
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(bodyStr.toRequestBody(JSON_MEDIA_TYPE))
        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException("커스텀 TTS 서버 오류 (${resp.code}): ${errBody.take(160)}")
            }
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun trimCacheIfNeeded(maxBytes: Long = 80L * 1024L * 1024L) {
        val files = audioCacheDir.listFiles()?.filter { it.isFile && it.extension == "mp3" } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes * 3 / 4) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    companion object {
        const val ENGINE_GOOGLE_CLOUD = "__google_cloud_tts__"
        const val ENGINE_GOOGLE_CLOUD_LABEL = "Google Cloud TTS (Neural2/WaveNet · 월 100만~400만자 무료)"

        const val ENGINE_AZURE_SPEECH = "__azure_speech_tts__"
        const val ENGINE_AZURE_SPEECH_LABEL = "Azure AI Speech (한국어 9성우 · 월 50만자 무료)"

        const val ENGINE_CUSTOM_OPENAI = "__custom_openai_tts__"
        const val ENGINE_CUSTOM_OPENAI_LABEL = "커스텀 로컬 TTS 서버 (CosyVoice · Qwen3 · Fish Speech)"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val SSML_MEDIA_TYPE = "application/ssml+xml; charset=utf-8".toMediaType()

        fun isCloudOrCustomEngine(enginePackage: String?): Boolean {
            return enginePackage == ENGINE_GOOGLE_CLOUD ||
                enginePackage == ENGINE_AZURE_SPEECH ||
                enginePackage == ENGINE_CUSTOM_OPENAI
        }

        fun buildGoogleCloudRequestJson(
            text: String,
            voiceName: String,
            language: SpeechLanguage,
            rate: Float,
            pitch: Float
        ): String {
            val speakingRate = rate.coerceIn(0.25f, 4.0f).toDouble()
            // Google Cloud pitch is in semitones [-20.0, 20.0]; map 0.6..1.5 around 1.0 -> -8..+8
            val pitchSemitones = ((pitch.coerceIn(0.6f, 1.5f) - 1.0f) * 16.0f).coerceIn(-12.0f, 12.0f).toDouble()
            return buildJsonObject {
                putJsonObject("input") {
                    put("text", text)
                }
                putJsonObject("voice") {
                    put("languageCode", language.localeTag)
                    put("name", voiceName)
                }
                putJsonObject("audioConfig") {
                    put("audioEncoding", "MP3")
                    put("speakingRate", speakingRate)
                    put("pitch", pitchSemitones)
                }
            }.toString()
        }

        fun buildAzureSsml(
            text: String,
            voiceName: String,
            language: SpeechLanguage,
            rate: Float,
            pitch: Float
        ): String {
            val ratePct = ((rate.coerceIn(0.5f, 2.5f) - 1.0f) * 100f).roundToInt()
            val rateStr = if (ratePct >= 0) "+${ratePct}%" else "${ratePct}%"
            val pitchHz = ((pitch.coerceIn(0.6f, 1.5f) - 1.0f) * 50f).roundToInt()
            val pitchStr = if (pitchHz >= 0) "+${pitchHz}Hz" else "${pitchHz}Hz"
            val escaped = text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
            return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='${language.localeTag}'>" +
                "<voice name='$voiceName'>" +
                "<prosody rate='$rateStr' pitch='$pitchStr'>$escaped</prosody>" +
                "</voice></speak>"
        }

        fun normalizeCustomSpeechEndpoint(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            return if (trimmed.endsWith("/audio/speech") || trimmed.endsWith("/tts")) {
                trimmed
            } else if (trimmed.endsWith("/v1")) {
                "$trimmed/audio/speech"
            } else {
                "$trimmed/v1/audio/speech"
            }
        }

        fun buildCustomOpenAiRequestJson(
            text: String,
            model: String,
            voiceName: String,
            rate: Float
        ): String {
            val speed = rate.coerceIn(0.25f, 4.0f).toDouble()
            return buildJsonObject {
                put("model", model.ifBlank { "tts-1" })
                put("input", text)
                put("voice", voiceName.ifBlank { "alloy" })
                put("speed", speed)
                put("response_format", "mp3")
            }.toString()
        }

        val GOOGLE_KOREAN_VOICES = listOf(
            VoiceOption("ko-KR-Neural2-A", "Google Neural2 A (여성 · 차분)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-Neural2-B", "Google Neural2 B (여성 · 밝음)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-Neural2-C", "Google Neural2 C (남성 · 아나운서)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-Wavenet-A", "Google WaveNet A (여성 · 월400만자)", "ko-KR", SpeechLanguage.KOREAN, true, 480),
            VoiceOption("ko-KR-Wavenet-B", "Google WaveNet B (여성 · 월400만자)", "ko-KR", SpeechLanguage.KOREAN, true, 480),
            VoiceOption("ko-KR-Wavenet-C", "Google WaveNet C (남성 · 월400만자)", "ko-KR", SpeechLanguage.KOREAN, true, 480),
            VoiceOption("ko-KR-Wavenet-D", "Google WaveNet D (남성 · 월400만자)", "ko-KR", SpeechLanguage.KOREAN, true, 480)
        )

        val GOOGLE_ENGLISH_VOICES = listOf(
            VoiceOption("en-US-Neural2-F", "Google Neural2 F (Female · US)", "en-US", SpeechLanguage.ENGLISH, true, 500),
            VoiceOption("en-US-Neural2-D", "Google Neural2 D (Male · US)", "en-US", SpeechLanguage.ENGLISH, true, 500),
            VoiceOption("en-US-Wavenet-F", "Google WaveNet F (Female · US)", "en-US", SpeechLanguage.ENGLISH, true, 480),
            VoiceOption("en-US-Wavenet-D", "Google WaveNet D (Male · US)", "en-US", SpeechLanguage.ENGLISH, true, 480)
        )

        val AZURE_KOREAN_VOICES = listOf(
            VoiceOption("ko-KR-SunHiNeural", "선희 SunHi (여성 · 차분/낭독)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-InJoonNeural", "인준 InJoon (남성 · 뉴스/논문)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-HyunsuMultilingualNeural", "현수 Hyunsu (남성 · 다국어)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-JiMinNeural", "지민 JiMin (여성 · 부드러움)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-BongJinNeural", "봉진 BongJin (남성 · 중저음)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-GookMinNeural", "국민 GookMin (남성 · 또렷함)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-SeoHyeonNeural", "서현 SeoHyeon (여성 · 맑음)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-SoonBokNeural", "순복 SoonBok (여성 · 따뜻한 톤)", "ko-KR", SpeechLanguage.KOREAN, true, 500),
            VoiceOption("ko-KR-YuJinNeural", "유진 YuJin (여성 · 자연스러움)", "ko-KR", SpeechLanguage.KOREAN, true, 500)
        )

        val AZURE_ENGLISH_VOICES = listOf(
            VoiceOption("en-US-AriaNeural", "Aria (Female · Natural)", "en-US", SpeechLanguage.ENGLISH, true, 500),
            VoiceOption("en-US-AndrewMultilingualNeural", "Andrew (Male · Multilingual)", "en-US", SpeechLanguage.ENGLISH, true, 500),
            VoiceOption("en-US-JennyNeural", "Jenny (Female · Clear)", "en-US", SpeechLanguage.ENGLISH, true, 500),
            VoiceOption("en-US-GuyNeural", "Guy (Male · Broadcast)", "en-US", SpeechLanguage.ENGLISH, true, 500)
        )

        val CUSTOM_KOREAN_VOICES = listOf(
            VoiceOption("alloy", "서버 지정 기본 성우 (설정값 사용)", "ko-KR", SpeechLanguage.KOREAN, true, 500)
        )

        val CUSTOM_ENGLISH_VOICES = listOf(
            VoiceOption("alloy", "Server Default Voice", "en-US", SpeechLanguage.ENGLISH, true, 500)
        )
    }
}
