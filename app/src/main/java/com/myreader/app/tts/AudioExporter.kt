package com.myreader.app.tts

import android.content.Context
import com.myreader.app.model.SpeechSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Edge Neural TTS 오디오 사전 캐싱(오프라인 재생) 및 단일 MP3 병합 내보내기 유틸.
 */
object AudioExporter {

    suspend fun cacheDocumentAudio(
        segments: List<SpeechSegment>,
        edgeClient: EdgeNeuralTtsClient,
        resolveVoice: (SpeechSegment) -> Triple<String, Float, Float>,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val total = segments.size
            var done = 0
            for (seg in segments) {
                if (!isActive) break
                val text = seg.spokenText.take(2800).trim()
                if (text.isNotEmpty()) {
                    val (voice, rate, pitch) = resolveVoice(seg)
                    edgeClient.synthesizeToFile(text, voice, rate, pitch).getOrThrow()
                }
                done++
                onProgress(done, total)
            }
            done
        }
    }

    suspend fun exportDocumentToMp3(
        context: Context,
        documentTitle: String,
        segments: List<SpeechSegment>,
        edgeClient: EdgeNeuralTtsClient,
        resolveVoice: (SpeechSegment) -> Triple<String, Float, Float>,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeName = documentTitle.replace(Regex("[^가-힣A-Za-z0-9_\\- ]"), "_").take(40).ifBlank { "Geulsum_Audio" }
            val outFile = File(exportsDir, "${safeName}.mp3")

            val total = segments.size
            var done = 0
            BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                for (seg in segments) {
                    if (!isActive) throw IllegalStateException("내보내기가 취소되었습니다.")
                    val text = seg.spokenText.take(2800).trim()
                    if (text.isNotEmpty()) {
                        val (voice, rate, pitch) = resolveVoice(seg)
                        val chunkFile = edgeClient.synthesizeToFile(text, voice, rate, pitch).getOrThrow()
                        val bytes = chunkFile.readBytes()
                        val payloadStart = skipId3v2Header(bytes)
                        if (payloadStart < bytes.size) {
                            bos.write(bytes, payloadStart, bytes.size - payloadStart)
                        }
                    }
                    done++
                    onProgress(done, total)
                }
                bos.flush()
            }
            outFile
        }
    }

    private fun skipId3v2Header(bytes: ByteArray): Int {
        if (bytes.size >= 10 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) {
            val size = ((bytes[6].toInt() and 0x7F) shl 21) or
                ((bytes[7].toInt() and 0x7F) shl 14) or
                ((bytes[8].toInt() and 0x7F) shl 7) or
                (bytes[9].toInt() and 0x7F)
            val totalHeader = 10 + size
            return if (totalHeader < bytes.size) totalHeader else 0
        }
        return 0
    }
}
