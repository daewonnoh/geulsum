package com.myreader.app.tts

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.VoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Random
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Supertone Supertonic 2 (ONNX) 100% 오프라인 온디바이스 TTS 엔진.
 * - 공식 `Supertone/supertonic-2` 4-모듈 파이프라인(duration_predictor → text_encoder → vector_estimator 5-step → vocoder) 포팅
 * - 44.1kHz mono 16-bit WAV 생성 및 로컬 캐싱
 * - 한국어·영어 10성우(F1~F5 여성, M1~M5 남성) 지원
 */
class SupertonicOnnxTtsClient(
    private val modelManager: SupertonicModelManager,
    cacheDir: File
) {
    private val audioCacheDir = File(
        cacheDir,
        if (modelManager.variant == SupertonicVariant.V2) "supertonic_cache_v2" else "supertonic_cache"
    ).apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }
    private val inferMutex = Mutex()

    private var env: OrtEnvironment? = null
    private var dpSession: OrtSession? = null
    private var textEncSession: OrtSession? = null
    private var vectorEstSession: OrtSession? = null
    private var vocoderSession: OrtSession? = null
    private var unicodeIndexer: IntArray? = null

    private var sampleRate: Int = 44100
    private var baseChunkSize: Int = 512
    private var chunkCompressFactor: Int = 6
    private var latentDim: Int = 24

    private data class VoiceStyleData(
        val ttlDims: LongArray,
        val ttlData: FloatArray,
        val dpDims: LongArray,
        val dpData: FloatArray
    )

    private val styleCache = mutableMapOf<String, VoiceStyleData>()

    @Volatile
    private var protectedCachePaths: Set<String> = emptySet()

    fun setProtectedCachePaths(paths: Set<String>) {
        protectedCachePaths = paths
    }

    fun computeCacheKey(text: String, voiceId: String, language: SpeechLanguage, synthSpeed: Float): String {
        val cleanText = text.trim()
        val langCode = if (language == SpeechLanguage.ENGLISH) "en" else "ko"
        val resolvedVoice = voiceId.takeIf { VALID_VOICE_IDS.contains(it) } ?: "F1"
        val clampedSpeed = synthSpeed.coerceIn(0.85f, 1.15f)
        val keyPrefix = if (modelManager.variant == SupertonicVariant.V2) "st2v2" else "st3v1"
        return sha256Hex("$keyPrefix|$resolvedVoice|$langCode|${"%.2f".format(clampedSpeed)}|$DEFAULT_FLOW_STEPS|$cleanText")
    }

    suspend fun synthesizeToFile(
        text: String,
        voiceId: String,
        language: SpeechLanguage,
        rate: Float
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) throw IllegalArgumentException("빈 텍스트입니다.")
            if (!modelManager.isModelReady()) {
                throw IllegalStateException("${modelManager.variant.labelKo} 오프라인 모델이 설치되지 않았습니다. 설정창에서 모델을 먼저 다운로드해 주세요.")
            }

            val langCode = if (language == SpeechLanguage.ENGLISH) "en" else "ko"
            // 배속은 MediaPlayer.playbackParams로 처리하여 ONNX latent 압축으로 인한 발음 씹힘을 방지합니다.
            val speed = rate.coerceIn(0.85f, 1.15f)
            val resolvedVoice = voiceId.takeIf { VALID_VOICE_IDS.contains(it) } ?: "F1"

            val cacheKey = computeCacheKey(cleanText, resolvedVoice, language, speed)
            val cachedFile = File(audioCacheDir, "$cacheKey.wav")
            if (cachedFile.exists() && cachedFile.length() > 1024L) {
                runCatching { cachedFile.setLastModified(System.currentTimeMillis()) }
                return@runCatching cachedFile
            }

            val pcmFloat = inferMutex.withLock {
                ensureInitialized()
                val style = loadVoiceStyle(resolvedVoice)
                val maxLen = if (langCode == "ko") 65 else 240
                val chunks = chunkText(cleanText, maxLen)
                val sentenceSilenceSamples = (0.22f * sampleRate).roundToInt()
                val clauseSilenceSamples = (0.10f * sampleRate).roundToInt()
                val allSamples = ArrayList<Float>()

                for ((i, chunk) in chunks.withIndex()) {
                    val chunkWav = inferSingleChunk(
                        rawText = chunk,
                        lang = langCode,
                        style = style,
                        totalStep = DEFAULT_FLOW_STEPS,
                        speed = speed
                    )
                    applyEdgeFade(chunkWav, sampleRate)
                    if (i > 0) {
                        val prevEndsSentence = Regex("[.!?。]$").containsMatchIn(chunks[i - 1].trim())
                        val gap = if (prevEndsSentence) sentenceSilenceSamples else clauseSilenceSamples
                        repeat(gap) { allSamples.add(0f) }
                    }
                    for (s in chunkWav) allSamples.add(s)
                }

                FloatArray(allSamples.size) { allSamples[it] }
            }

            val wavBytes = encodeWav16BitMono(pcmFloat, sampleRate)
            val tempFile = File(audioCacheDir, "$cacheKey.${UUID.randomUUID()}.tmp")
            tempFile.writeBytes(wavBytes)
            if (cachedFile.exists()) cachedFile.delete()
            if (!tempFile.renameTo(cachedFile)) {
                tempFile.copyTo(cachedFile, overwrite = true)
                runCatching { tempFile.delete() }
            }
            trimCacheIfNeeded()
            cachedFile
        }
    }

    private fun ensureInitialized() {
        if (dpSession != null && textEncSession != null && vectorEstSession != null && vocoderSession != null && unicodeIndexer != null) {
            return
        }

        val onnxDir = modelManager.onnxDir
        val cfgObj = json.parseToJsonElement(File(onnxDir, "tts.json").readText()).jsonObject
        val aeObj = cfgObj["ae"]?.jsonObject
        val ttlObj = cfgObj["ttl"]?.jsonObject
        sampleRate = aeObj?.get("sample_rate")?.jsonPrimitive?.int ?: 44100
        baseChunkSize = aeObj?.get("base_chunk_size")?.jsonPrimitive?.int ?: 512
        chunkCompressFactor = ttlObj?.get("chunk_compress_factor")?.jsonPrimitive?.int ?: 6
        latentDim = ttlObj?.get("latent_dim")?.jsonPrimitive?.int ?: 24

        val idxArr = json.parseToJsonElement(File(onnxDir, "unicode_indexer.json").readText()).jsonArray
        unicodeIndexer = IntArray(idxArr.size) { idxArr[it].jsonPrimitive.int }

        val ortEnv = OrtEnvironment.getEnvironment()
        env = ortEnv
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(max(2, Runtime.getRuntime().availableProcessors().coerceAtMost(4)))
        }
        dpSession = ortEnv.createSession(File(onnxDir, "duration_predictor.onnx").absolutePath, opts)
        textEncSession = ortEnv.createSession(File(onnxDir, "text_encoder.onnx").absolutePath, opts)
        vectorEstSession = ortEnv.createSession(File(onnxDir, "vector_estimator.onnx").absolutePath, opts)
        vocoderSession = ortEnv.createSession(File(onnxDir, "vocoder.onnx").absolutePath, opts)
    }

    private fun loadVoiceStyle(voiceId: String): VoiceStyleData {
        styleCache[voiceId]?.let { return it }
        val file = File(modelManager.voiceStylesDir, "$voiceId.json")
        val root = json.parseToJsonElement(file.readText()).jsonObject

        val ttlObj = root["style_ttl"]!!.jsonObject
        val ttlDims = ttlObj["dims"]!!.jsonArray.map { it.jsonPrimitive.int.toLong() }.toLongArray()
        val ttlData = flattenFloatJson(ttlObj["data"]!!)

        val dpObj = root["style_dp"]!!.jsonObject
        val dpDims = dpObj["dims"]!!.jsonArray.map { it.jsonPrimitive.int.toLong() }.toLongArray()
        val dpData = flattenFloatJson(dpObj["data"]!!)

        return VoiceStyleData(ttlDims, ttlData, dpDims, dpData).also {
            styleCache[voiceId] = it
        }
    }

    private fun flattenFloatJson(element: JsonElement): FloatArray {
        val out = ArrayList<Float>(1024)
        fun walk(el: JsonElement) {
            if (el is JsonArray) {
                for (child in el) walk(child)
            } else {
                out.add(el.jsonPrimitive.float)
            }
        }
        walk(element)
        return FloatArray(out.size) { out[it] }
    }

    private fun inferSingleChunk(
        rawText: String,
        lang: String,
        style: VoiceStyleData,
        totalStep: Int,
        speed: Float
    ): FloatArray {
        val ortEnv = env!!
        val indexer = unicodeIndexer!!
        val processed = preprocessText(rawText, lang)

        val textIds = mapTextToSupportedTokenIds(processed, indexer)
        if (textIds.isEmpty()) {
            return FloatArray(max(1, (0.05f * sampleRate).roundToInt()))
        }
        val textLen = textIds.size
        val textMaskArr = FloatArray(textLen) { 1.0f }

        val textIdsTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(textIds), longArrayOf(1L, textLen.toLong()))
        val textMaskTensor = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(textMaskArr), longArrayOf(1L, 1L, textLen.toLong()))
        val styleDpTensor = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(style.dpData), style.dpDims)
        val styleTtlTensor = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(style.ttlData), style.ttlDims)

        try {
            // 1. Duration Predictor
            val durSec = dpSession!!.run(
                mapOf(
                    "text_ids" to textIdsTensor,
                    "style_dp" to styleDpTensor,
                    "text_mask" to textMaskTensor
                )
            ).use { res ->
                val raw = res[0].value
                val d = when (raw) {
                    is FloatArray -> raw[0]
                    is Array<*> -> (raw[0] as? FloatArray)?.get(0) ?: 1.0f
                    else -> 1.0f
                }
                (d / speed).coerceIn(0.15f, 30.0f)
            }

            // 2. Text Encoder
            val textEncRes = textEncSession!!.run(
                mapOf(
                    "text_ids" to textIdsTensor,
                    "style_ttl" to styleTtlTensor,
                    "text_mask" to textMaskTensor
                )
            )
            val textEmbTensor = textEncRes[0] as OnnxTensor

            try {
                // 3. Flow-matching Vector Estimator (5 steps)
                val chunkSize = baseChunkSize * chunkCompressFactor
                val wavLen = max(1, (durSec * sampleRate).toInt())
                val latentLen = max(1, ceil(wavLen.toDouble() / chunkSize.toDouble()).toInt())
                val latentChannels = latentDim * chunkCompressFactor

                val rng = Random(42L)
                var xtData = FloatArray(latentChannels * latentLen) { rng.nextGaussian().toFloat() }
                val latentMaskData = FloatArray(latentLen) { 1.0f }
                val latentMaskTensor = OnnxTensor.createTensor(
                    ortEnv,
                    FloatBuffer.wrap(latentMaskData),
                    longArrayOf(1L, 1L, latentLen.toLong())
                )
                val totalStepTensor = OnnxTensor.createTensor(
                    ortEnv,
                    FloatBuffer.wrap(floatArrayOf(totalStep.toFloat())),
                    longArrayOf(1L)
                )

                try {
                    for (step in 0 until totalStep) {
                        val xtTensor = OnnxTensor.createTensor(
                            ortEnv,
                            FloatBuffer.wrap(xtData),
                            longArrayOf(1L, latentChannels.toLong(), latentLen.toLong())
                        )
                        val curStepTensor = OnnxTensor.createTensor(
                            ortEnv,
                            FloatBuffer.wrap(floatArrayOf(step.toFloat())),
                            longArrayOf(1L)
                        )
                        try {
                            vectorEstSession!!.run(
                                mapOf(
                                    "noisy_latent" to xtTensor,
                                    "text_emb" to textEmbTensor,
                                    "style_ttl" to styleTtlTensor,
                                    "text_mask" to textMaskTensor,
                                    "latent_mask" to latentMaskTensor,
                                    "current_step" to curStepTensor,
                                    "total_step" to totalStepTensor
                                )
                            ).use { stepRes ->
                                val outTensor = stepRes[0] as OnnxTensor
                                val fb = outTensor.floatBuffer
                                val nextArr = FloatArray(fb.remaining())
                                fb.get(nextArr)
                                xtData = nextArr
                            }
                        } finally {
                            xtTensor.close()
                            curStepTensor.close()
                        }
                    }

                    // 4. Vocoder
                    val finalLatentTensor = OnnxTensor.createTensor(
                        ortEnv,
                        FloatBuffer.wrap(xtData),
                        longArrayOf(1L, latentChannels.toLong(), latentLen.toLong())
                    )
                    return try {
                        vocoderSession!!.run(mapOf("latent" to finalLatentTensor)).use { vocRes ->
                            val wavTensor = vocRes[0] as OnnxTensor
                            val fb = wavTensor.floatBuffer
                            val outWav = FloatArray(fb.remaining())
                            fb.get(outWav)
                            val targetSamples = wavLen.coerceIn(1, outWav.size)
                            outWav.copyOf(targetSamples)
                        }
                    } finally {
                        finalLatentTensor.close()
                    }
                } finally {
                    latentMaskTensor.close()
                    totalStepTensor.close()
                }
            } finally {
                textEncRes.close()
            }
        } finally {
            textIdsTensor.close()
            textMaskTensor.close()
            styleDpTensor.close()
            styleTtlTensor.close()
        }
    }

    fun release() {
        runCatching { dpSession?.close() }
        runCatching { textEncSession?.close() }
        runCatching { vectorEstSession?.close() }
        runCatching { vocoderSession?.close() }
        dpSession = null
        textEncSession = null
        vectorEstSession = null
        vocoderSession = null
        styleCache.clear()
    }

    private fun trimCacheIfNeeded(maxBytes: Long = 100L * 1024L * 1024L) {
        val protected = protectedCachePaths
        val files = audioCacheDir.listFiles()?.filter { it.isFile && it.extension == "wav" } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes * 3 / 4) break
            if (f.absolutePath in protected) continue
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    companion object {
        const val ENGINE_PACKAGE = "__supertonic_onnx_tts__"
        const val ENGINE_LABEL = "Supertone Supertonic 3 (100% 오프라인 · 10성우)"
        const val ENGINE_PACKAGE_V2 = "com.myreader.supertonic2.offline"
        const val ENGINE_LABEL_V2 = "Supertone Supertonic 2 (오프라인 경량 · 10성우)"
        private const val DEFAULT_FLOW_STEPS = 10

        private val VALID_VOICE_IDS = setOf("F1", "F2", "F3", "F4", "F5", "M1", "M2", "M3", "M4", "M5")

        val KOREAN_VOICES = listOf(
            VoiceOption("F1", "Supertonic F1 (여성 · 차분/기본)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("F2", "Supertonic F2 (여성 · 명확/낭독)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("F3", "Supertonic F3 (여성 · 따뜻함)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("F4", "Supertonic F4 (여성 · 또렷함)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("F5", "Supertonic F5 (여성 · 부드러움)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("M1", "Supertonic M1 (남성 · 중저음)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("M2", "Supertonic M2 (남성 · 아나운서)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("M3", "Supertonic M3 (남성 · 친근함)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("M4", "Supertonic M4 (남성 · 차분함)", "ko-KR", SpeechLanguage.KOREAN, false, 500),
            VoiceOption("M5", "Supertonic M5 (남성 · 학술/낭독)", "ko-KR", SpeechLanguage.KOREAN, false, 500)
        )

        val ENGLISH_VOICES = listOf(
            VoiceOption("F1", "Supertonic F1 (Female · Calm)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("F2", "Supertonic F2 (Female · Clear)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("F3", "Supertonic F3 (Female · Warm)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("F4", "Supertonic F4 (Female · Crisp)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("F5", "Supertonic F5 (Female · Soft)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("M1", "Supertonic M1 (Male · Deep)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("M2", "Supertonic M2 (Male · Broadcast)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("M3", "Supertonic M3 (Male · Friendly)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("M4", "Supertonic M4 (Male · Calm)", "en-US", SpeechLanguage.ENGLISH, false, 500),
            VoiceOption("M5", "Supertonic M5 (Male · Academic)", "en-US", SpeechLanguage.ENGLISH, false, 500)
        )

        /**
         * unicode_indexer.json에서 음수(-1, 미지원 문자)를 완전히 제거해
         * ONNX Gather 연산의 잘못된 토큰 매핑(웅얼거림·발음 씹힘)을 원천 차단합니다.
         */
        fun mapTextToSupportedTokenIds(processedText: String, indexer: IntArray): LongArray {
            val out = ArrayList<Long>(processedText.length)
            for (i in 0 until processedText.length) {
                val cp = processedText[i].code
                if (cp in indexer.indices) {
                    val tokenId = indexer[cp]
                    if (tokenId >= 0) {
                        out.add(tokenId.toLong())
                    }
                }
            }
            return LongArray(out.size) { out[it] }
        }

        private fun applyEdgeFade(samples: FloatArray, sampleRate: Int) {
            val fadeLen = ((0.005f * sampleRate).roundToInt()).coerceAtMost(samples.size / 2)
            if (fadeLen <= 1) return
            for (i in 0 until fadeLen) {
                val gain = i.toFloat() / fadeLen.toFloat()
                samples[i] *= gain
                samples[samples.size - 1 - i] *= gain
            }
        }

        fun preprocessText(rawText: String, lang: String): String {
            val safeLang = if (lang == "en") "en" else "ko"
            var text = rawText
            // 한국어/학술 문서에서 자주 나타나는 미지원 유니코드 기호를 NFKD 이전에 자연스러운 문자로 치환
            val preReplacements = linkedMapOf(
                "·" to ", ",
                "ㆍ" to ", ",
                "…" to ", ",
                "「" to "\"",
                "」" to "\"",
                "『" to "\"",
                "』" to "\"",
                "〈" to " ",
                "〉" to " ",
                "《" to " ",
                "》" to " ",
                "【" to " ",
                "】" to " ",
                "Ⅰ" to if (safeLang == "ko") "1" else "I",
                "Ⅱ" to if (safeLang == "ko") "2" else "II",
                "Ⅲ" to if (safeLang == "ko") "3" else "III",
                "Ⅳ" to if (safeLang == "ko") "4" else "IV",
                "Ⅴ" to if (safeLang == "ko") "5" else "V",
                "Ⅵ" to if (safeLang == "ko") "6" else "VI",
                "Ⅶ" to if (safeLang == "ko") "7" else "VII",
                "Ⅷ" to if (safeLang == "ko") "8" else "VIII",
                "Ⅸ" to if (safeLang == "ko") "9" else "IX",
                "Ⅹ" to if (safeLang == "ko") "10" else "X",
                "Ⅺ" to if (safeLang == "ko") "11" else "XI",
                "Ⅻ" to if (safeLang == "ko") "12" else "XII",
                "ⅰ" to if (safeLang == "ko") "1" else "i",
                "ⅱ" to if (safeLang == "ko") "2" else "ii",
                "ⅲ" to if (safeLang == "ko") "3" else "iii",
                "ⅳ" to if (safeLang == "ko") "4" else "iv",
                "ⅴ" to if (safeLang == "ko") "5" else "v",
                "ⅵ" to if (safeLang == "ko") "6" else "vi",
                "ⅶ" to if (safeLang == "ko") "7" else "vii",
                "ⅷ" to if (safeLang == "ko") "8" else "viii",
                "ⅸ" to if (safeLang == "ko") "9" else "ix",
                "ⅹ" to if (safeLang == "ko") "10" else "x",
                "ⅺ" to if (safeLang == "ko") "11" else "xi",
                "ⅻ" to if (safeLang == "ko") "12" else "xii",
                "①" to "1. ",
                "②" to "2. ",
                "③" to "3. ",
                "④" to "4. ",
                "⑤" to "5. ",
                "⑥" to "6. ",
                "⑦" to "7. ",
                "⑧" to "8. ",
                "⑨" to "9. ",
                "⑩" to "10. "
            )
            for ((k, v) in preReplacements) {
                text = text.replace(k, v)
            }
            if (safeLang == "ko") {
                text = text.replace(Regex("(\\d)\\s*[~～]\\s*(\\d)"), "$1에서 $2")
                text = text.replace("~", ", ").replace("～", ", ")
                text = text.replace("%", " 퍼센트").replace("℃", " 도")
                text = text.replace("@", " 골뱅이 ")
                    .replace("e.g.,", "예를 들어, ")
                    .replace("i.e.,", "즉, ")
            }

            text = Normalizer.normalize(text, Normalizer.Form.NFKD)
            // Remove surrogate-pair emojis and misc symbols
            text = text.replace(Regex("[\\u2600-\\u27BF]|\\p{So}"), "")
            val replacements = mapOf(
                "–" to "-",
                "‑" to "-",
                "—" to "-",
                "_" to " ",
                "\u201c" to "\"",
                "\u201d" to "\"",
                "\u2018" to "'",
                "\u2019" to "'",
                "´" to "'",
                "`" to "'",
                "[" to " ",
                "]" to " ",
                "|" to " ",
                "/" to " ",
                "#" to " ",
                "→" to " ",
                "←" to " ",
                "@" to " at ",
                "e.g.," to "for example, ",
                "i.e.," to "that is, "
            )
            for ((k, v) in replacements) {
                text = text.replace(k, v)
            }
            text = text.replace(Regex("[♥☆♡©\\\\]"), "")
            while (text.contains("\"\"")) text = text.replace("\"\"", "\"")
            while (text.contains("''")) text = text.replace("''", "'")
            text = text.replace(" ,", ",")
                .replace(" .", ".")
                .replace(" !", "!")
                .replace(" ?", "?")
                .replace(" ;", ";")
                .replace(" :", ":")
                .replace(" '", "'")
            text = text.replace(Regex(",{2,}"), ",")
            text = text.replace(Regex("\\.{2,}"), ".")
            text = text.replace(Regex("\\s+"), " ").trim()
            if (text.isNotEmpty() && !Regex("[.!?;:,'\")\\]}]$").containsMatchIn(text)) {
                text += "."
            }
            return "<$safeLang>$text</$safeLang>"
        }

        fun chunkText(text: String, maxLen: Int): List<String> {
            val cleaned = text.trim()
            if (cleaned.length <= maxLen) return listOf(cleaned)
            val result = mutableListOf<String>()
            val sentences = cleaned.split(Regex("(?<=[.!?。])\\s+"))
            val current = StringBuilder()

            fun flushCurrent() {
                if (current.isNotEmpty()) {
                    result.add(current.toString().trim())
                    current.clear()
                }
            }

            fun splitLongSegment(seg: String) {
                val clauses = seg.split(Regex("(?<=[,;:])\\s+"))
                for (clause in clauses) {
                    val trimmedClause = clause.trim()
                    if (trimmedClause.isEmpty()) continue
                    if (trimmedClause.length <= maxLen) {
                        if (current.isEmpty()) {
                            current.append(trimmedClause)
                        } else if (current.length + 1 + trimmedClause.length <= maxLen) {
                            current.append(' ').append(trimmedClause)
                        } else {
                            flushCurrent()
                            current.append(trimmedClause)
                        }
                        continue
                    }
                    // 절도 maxLen을 초과하면 어절(공백) 단위로 분할해 단어 중간 절단을 방지
                    val words = trimmedClause.split(Regex("\\s+"))
                    for (word in words) {
                        if (word.isEmpty()) continue
                        if (word.length > maxLen) {
                            flushCurrent()
                            var start = 0
                            while (start < word.length) {
                                val end = (start + maxLen).coerceAtMost(word.length)
                                result.add(word.substring(start, end))
                                start = end
                            }
                        } else if (current.isEmpty()) {
                            current.append(word)
                        } else if (current.length + 1 + word.length <= maxLen) {
                            current.append(' ').append(word)
                        } else {
                            flushCurrent()
                            current.append(word)
                        }
                    }
                }
            }

            for (s in sentences) {
                val part = s.trim()
                if (part.isEmpty()) continue
                if (part.length <= maxLen) {
                    if (current.isEmpty()) {
                        current.append(part)
                    } else if (current.length + 1 + part.length <= maxLen) {
                        current.append(' ').append(part)
                    } else {
                        flushCurrent()
                        current.append(part)
                    }
                } else {
                    flushCurrent()
                    splitLongSegment(part)
                }
            }
            flushCurrent()
            return result.ifEmpty { listOf(cleaned.take(maxLen)) }
        }

        fun encodeWav16BitMono(samples: FloatArray, sampleRate: Int): ByteArray {
            val dataSize = samples.size * 2
            val byteRate = sampleRate * 2
            val out = ByteArrayOutputStream(44 + dataSize)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + dataSize)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM chunk size
                putShort(1) // PCM format
                putShort(1) // Mono
                putInt(sampleRate)
                putInt(byteRate)
                putShort(2) // Block align
                putShort(16) // Bits per sample
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize)
            }
            out.write(header.array())
            val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in samples) {
                val clamped = sample.coerceIn(-1.0f, 1.0f)
                pcmBuf.putShort((clamped * 32767f).roundToInt().toShort())
            }
            out.write(pcmBuf.array())
            return out.toByteArray()
        }
    }
}
