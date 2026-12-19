package com.myreader.app.tts

import com.myreader.app.model.SpeechLanguage
import com.myreader.app.model.VoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Microsoft Edge Read Aloud Neural TTS 클라이언트 (무료, 가입 불필요).
 * - 한국어: 선희(SunHi), 인준(InJoon), 현수 다국어(HyunsuMultilingual)
 * - 영어: Aria, Andrew, Jenny, Guy
 * - 로컬 캐시로 동일 문장 재요청 방지
 */
class EdgeNeuralTtsClient(private val cacheDir: File) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()

    private val audioCacheDir = File(cacheDir, "edge_tts_cache").apply { mkdirs() }

    suspend fun synthesizeToFile(
        text: String,
        voiceName: String,
        rate: Float,
        pitch: Float
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) throw IllegalArgumentException("빈 텍스트입니다.")

            val rateStr = formatRate(rate)
            val pitchStr = formatPitch(pitch)
            val cacheKey = sha256Hex("$voiceName|$rateStr|$pitchStr|$cleanText")
            val cachedFile = File(audioCacheDir, "$cacheKey.mp3")
            if (cachedFile.exists() && cachedFile.length() > 256L) {
                return@runCatching cachedFile
            }

            // 일시적 WebSocket 끊김/Rate-Limit 방어를 위해 최대 3회 자동 재시도
            var lastError: Throwable? = null
            var bytes = ByteArray(0)
            val delaysMs = longArrayOf(0L, 350L, 850L)
            for (attempt in delaysMs.indices) {
                if (delaysMs[attempt] > 0L) delay(delaysMs[attempt])
                try {
                    val result = withTimeout(18_000L) {
                        requestAudioBytes(cleanText, voiceName, rateStr, pitchStr)
                    }
                    if (result.size > 256) {
                        bytes = result
                        break
                    }
                    lastError = IllegalStateException("Edge Neural 음성 데이터가 비어 있습니다.")
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    lastError = t
                }
            }

            if (bytes.size <= 256) {
                throw lastError ?: IllegalStateException("Edge Neural 음성 데이터를 받지 못했습니다.")
            }

            // 원자적 파일 쓰기 (.tmp -> rename)로 취소 시 손상된 캐시 파일 방지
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

    private suspend fun requestAudioBytes(
        text: String,
        voiceName: String,
        rateStr: String,
        pitchStr: String
    ): ByteArray = suspendCancellableCoroutine { cont ->
        val reqId = UUID.randomUUID().toString().replace("-", "")
        val muid = UUID.randomUUID().toString().replace("-", "").uppercase()
        val secMsGec = generateSecMsGec()
        val url = "wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1" +
            "?Ocp-Apim-Subscription-Key=$TRUSTED_CLIENT_TOKEN" +
            "&Sec-MS-GEC=$secMsGec" +
            "&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION" +
            "&ConnectionId=$reqId"

        val request = Request.Builder()
            .url(url)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("Cookie", "muid=$muid")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0"
            )
            .build()

        val audioBuffer = ByteArrayOutputStream()
        var finished = false

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val configMsg = "Content-Type:application/json; charset=utf-8\r\n" +
                    "Path:speech.config\r\n\r\n" +
                    """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}"""
                webSocket.send(configMsg)

                val escapedText = escapeXml(text)
                val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='ko-KR'>" +
                    "<voice name='$voiceName'>" +
                    "<prosody pitch='$pitchStr' rate='$rateStr' volume='+0%'>$escapedText</prosody>" +
                    "</voice></speak>"

                val ssmlMsg = "X-RequestId:$reqId\r\n" +
                    "Content-Type:application/ssml+xml\r\n" +
                    "Path:ssml\r\n\r\n" +
                    ssml
                webSocket.send(ssmlMsg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    finished = true
                    webSocket.close(1000, "done")
                    if (cont.isActive) {
                        cont.resume(audioBuffer.toByteArray())
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val arr = bytes.toByteArray()
                if (arr.size < 2) return
                val headerLen = ((arr[0].toInt() and 0xFF) shl 8) or (arr[1].toInt() and 0xFF)
                val dataOffset = 2 + headerLen
                if (dataOffset < arr.size) {
                    val headerStr = String(arr, 2, headerLen, Charsets.US_ASCII)
                    if (headerStr.contains("Path:audio")) {
                        audioBuffer.write(arr, dataOffset, arr.size - dataOffset)
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!finished && cont.isActive) {
                    cont.resume(ByteArray(0))
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!finished && cont.isActive) {
                    cont.resume(audioBuffer.toByteArray())
                }
            }
        })

        cont.invokeOnCancellation {
            ws.cancel()
        }
    }

    fun isCached(text: String, voiceName: String, rate: Float, pitch: Float): Boolean {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return false
        val cacheKey = sha256Hex("$voiceName|${formatRate(rate)}|${formatPitch(pitch)}|$cleanText")
        val file = File(audioCacheDir, "$cacheKey.mp3")
        return file.exists() && file.length() > 256L
    }

    fun getCacheStats(): Pair<Int, Long> {
        val files = audioCacheDir.listFiles() ?: return 0 to 0L
        return files.size to files.sumOf { it.length() }
    }

    fun clearCache() {
        audioCacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun trimCacheIfNeeded() {
        val files = audioCacheDir.listFiles() ?: return
        if (files.size <= 2000) return
        files.sortedBy { it.lastModified() }
            .take(files.size - 120)
            .forEach { runCatching { it.delete() } }
    }

    companion object {
        const val ENGINE_PACKAGE = "com.myreader.edge_neural"
        const val ENGINE_LABEL = "Microsoft Edge Neural (온라인 전용 · 고음질 무료)"
        private const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
        private const val SEC_MS_GEC_VERSION = "1-143.0.3650.75"
        private const val WIN_EPOCH_SEC = 11_644_473_600L

        val KOREAN_VOICES = listOf(
            VoiceOption(
                name = "ko-KR-SunHiNeural",
                displayName = "한국어 선희 (여성 · 명확/차분)",
                localeTag = "ko-KR",
                language = SpeechLanguage.KOREAN,
                isNetwork = true,
                quality = 500
            ),
            VoiceOption(
                name = "ko-KR-InJoonNeural",
                displayName = "한국어 인준 (남성 · 자연/친근)",
                localeTag = "ko-KR",
                language = SpeechLanguage.KOREAN,
                isNetwork = true,
                quality = 500
            ),
            VoiceOption(
                name = "ko-KR-HyunsuMultilingualNeural",
                displayName = "한국어 현수 다국어 (남성 · 한영혼용 최적)",
                localeTag = "ko-KR",
                language = SpeechLanguage.KOREAN,
                isNetwork = true,
                quality = 500
            )
        )

        val ENGLISH_VOICES = listOf(
            VoiceOption(
                name = "en-US-AriaNeural",
                displayName = "English Aria (여성 · 명확/학술)",
                localeTag = "en-US",
                language = SpeechLanguage.ENGLISH,
                isNetwork = true,
                quality = 500
            ),
            VoiceOption(
                name = "en-US-AndrewMultilingualNeural",
                displayName = "English Andrew (남성 · 다국어)",
                localeTag = "en-US",
                language = SpeechLanguage.ENGLISH,
                isNetwork = true,
                quality = 500
            ),
            VoiceOption(
                name = "en-US-JennyNeural",
                displayName = "English Jenny (여성 · 자연)",
                localeTag = "en-US",
                language = SpeechLanguage.ENGLISH,
                isNetwork = true,
                quality = 500
            ),
            VoiceOption(
                name = "en-US-GuyNeural",
                displayName = "English Guy (남성 · 낭독)",
                localeTag = "en-US",
                language = SpeechLanguage.ENGLISH,
                isNetwork = true,
                quality = 500
            )
        )

        internal fun generateSecMsGec(unixSeconds: Long = System.currentTimeMillis() / 1000L): String {
            var ticks = unixSeconds + WIN_EPOCH_SEC
            ticks -= (ticks % 300L)
            val winTicks = ticks * 10_000_000L
            val input = "$winTicks$TRUSTED_CLIENT_TOKEN"
            return sha256Hex(input).uppercase()
        }

        internal fun formatRate(rate: Float): String {
            val pct = ((rate.coerceIn(0.5f, 3.0f) - 1.0f) * 100f).roundToInt()
            return if (pct >= 0) "+$pct%" else "$pct%"
        }

        internal fun formatPitch(pitch: Float): String {
            val hz = ((pitch.coerceIn(0.6f, 1.5f) - 1.0f) * 50f).roundToInt()
            return if (hz >= 0) "+${hz}Hz" else "${hz}Hz"
        }

        internal fun escapeXml(input: String): String {
            return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
        }

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
