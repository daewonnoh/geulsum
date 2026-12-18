package com.myreader.app.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID

data class VoiceMemoState(
    val isRecording: Boolean = false,
    val playingAnnotationId: Long? = null,
    val errorMessage: String? = null
)

/**
 * 원터치 음성 메모 녹음(.m4a AAC) 및 재생 관리자.
 */
class VoiceMemoManager(private val context: Context) {
    private val _state = MutableStateFlow(VoiceMemoState())
    val state: StateFlow<VoiceMemoState> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var activeRecordingFile: File? = null
    private var recordingStartMs: Long = 0L

    fun startRecording(): Boolean {
        stopPlayback()
        if (_state.value.isRecording) return true

        return runCatching {
            val dir = File(context.filesDir, "voice_memos").apply { mkdirs() }
            val outFile = File(dir, "memo_${UUID.randomUUID()}.m4a")

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }

            recorder = rec
            activeRecordingFile = outFile
            recordingStartMs = System.currentTimeMillis()
            _state.update { it.copy(isRecording = true, errorMessage = null) }
            true
        }.getOrElse { err ->
            _state.update {
                it.copy(
                    isRecording = false,
                    errorMessage = err.message ?: "마이크 녹음을 시작할 수 없습니다."
                )
            }
            false
        }
    }

    fun stopRecording(): Pair<String, Long>? {
        val rec = recorder ?: return null
        val file = activeRecordingFile
        val duration = (System.currentTimeMillis() - recordingStartMs).coerceAtLeast(300L)
        recorder = null
        activeRecordingFile = null

        val success = runCatching {
            rec.stop()
            rec.release()
            true
        }.getOrElse {
            runCatching { rec.release() }
            false
        }

        _state.update { it.copy(isRecording = false) }
        return if (success && file != null && file.exists() && file.length() > 0L) {
            file.absolutePath to duration
        } else {
            runCatching { file?.delete() }
            null
        }
    }

    fun togglePlayMemo(annotationId: Long, filePath: String) {
        if (_state.value.playingAnnotationId == annotationId) {
            stopPlayback()
            return
        }
        stopPlayback()
        val file = File(filePath)
        if (!file.exists()) {
            _state.update { it.copy(errorMessage = "음성 메모 파일을 찾을 수 없습니다.") }
            return
        }
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                }
                start()
            }
            player = mp
            _state.update { it.copy(playingAnnotationId = annotationId, errorMessage = null) }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    playingAnnotationId = null,
                    errorMessage = err.message ?: "음성 메모를 재생할 수 없습니다."
                )
            }
        }
    }

    fun stopPlayback() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        _state.update { it.copy(playingAnnotationId = null) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        if (_state.value.isRecording) {
            stopRecording()
        }
        stopPlayback()
    }
}
