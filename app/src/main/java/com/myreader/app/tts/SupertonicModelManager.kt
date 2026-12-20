package com.myreader.app.tts

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class SupertonicModelState(
    val isInstalled: Boolean = false,
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "",
    val installedSizeMb: Int = 0,
    val errorMessage: String? = null
)

enum class SupertonicVariant(
    val dirName: String,
    val hfBaseUrl: String,
    val estimatedMb: Int,
    val labelKo: String,
    val installedNoteKo: String
) {
    V3(
        dirName = "supertonic_v3",
        hfBaseUrl = "https://huggingface.co/Supertone/supertonic-3/resolve/main",
        estimatedMb = 380,
        labelKo = "Supertonic 3",
        installedNoteKo = "오프라인 31개 언어 · 10성우"
    ),
    V2(
        dirName = "supertonic_v2",
        hfBaseUrl = "https://huggingface.co/Supertone/supertonic-2/resolve/main",
        estimatedMb = 251,
        labelKo = "Supertonic 2",
        installedNoteKo = "오프라인 경량 · 10성우"
    )
}

/**
 * Hugging Face `Supertone/supertonic-3` / `supertonic-2` ONNX 모델 및 10성우 스타일 벡터의
 * 온디맨드 Wi-Fi 다운로드 · 진행률 추적 · 삭제를 관리합니다.
 */
class SupertonicModelManager(
    baseFilesDir: File,
    val variant: SupertonicVariant = SupertonicVariant.V3
) {

    val modelRootDir = File(baseFilesDir, variant.dirName)
    val onnxDir = File(modelRootDir, "onnx")
    val voiceStylesDir = File(modelRootDir, "voice_styles")

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(computeCurrentState())
    val state: StateFlow<SupertonicModelState> = _state.asStateFlow()

    fun refreshState() {
        _state.value = computeCurrentState()
    }

    fun isModelReady(): Boolean {
        return REQUIRED_FILES.all { rel ->
            val f = File(modelRootDir, rel)
            f.exists() && f.length() > 64L
        }
    }

    private fun computeCurrentState(): SupertonicModelState {
        val ready = isModelReady()
        val totalBytes = if (modelRootDir.exists()) {
            modelRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            0L
        }
        val sizeMb = (totalBytes / (1024L * 1024L)).toInt()
        return SupertonicModelState(
            isInstalled = ready,
            isDownloading = false,
            progress = if (ready) 1f else 0f,
            statusText = if (ready) "설치 완료 (${sizeMb}MB · ${variant.installedNoteKo})" else "미설치 (약 ${variant.estimatedMb}MB · Wi-Fi 권장)",
            installedSizeMb = sizeMb,
            errorMessage = null
        )
    }

    suspend fun downloadAllModels(): Result<Unit> = withContext(Dispatchers.IO) {
        if (_state.value.isDownloading) {
            return@withContext Result.failure(IllegalStateException("이미 다운로드가 진행 중입니다."))
        }
        _state.update {
            it.copy(
                isDownloading = true,
                progress = 0f,
                statusText = "모델 목록 확인 중...",
                errorMessage = null
            )
        }

        try {
            onnxDir.mkdirs()
            voiceStylesDir.mkdirs()

            val totalEstimatedBytes = variant.estimatedMb.toLong() * 1024L * 1024L
            var downloadedSoFar = 0L

            for ((idx, relPath) in REQUIRED_FILES.withIndex()) {
                if (!isActive) throw CancellationException("다운로드가 취소되었습니다.")

                val targetFile = File(modelRootDir, relPath)
                if (targetFile.exists() && targetFile.length() > 64L) {
                    downloadedSoFar += targetFile.length()
                    val pct = (downloadedSoFar.toFloat() / totalEstimatedBytes.toFloat()).coerceIn(0f, 0.99f)
                    _state.update {
                        it.copy(
                            progress = pct,
                            statusText = "확인 완료 (${idx + 1}/${REQUIRED_FILES.size}): ${targetFile.name}"
                        )
                    }
                    continue
                }

                targetFile.parentFile?.mkdirs()
                val tmpFile = File(targetFile.parentFile, "${targetFile.name}.part")
                val url = "${variant.hfBaseUrl}/$relPath"
                val req = Request.Builder().url(url).build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("다운로드 실패 (${resp.code}): $relPath")
                    }
                    val body = resp.body ?: throw IllegalStateException("빈 응답: $relPath")
                    val buffer = ByteArray(32 * 1024)
                    var lastEmitTime = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { output ->
                            while (true) {
                                if (!isActive) {
                                    tmpFile.delete()
                                    throw CancellationException("다운로드가 취소되었습니다.")
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloadedSoFar += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= 150L) {
                                    lastEmitTime = now
                                    val mb = downloadedSoFar / (1024.0 * 1024.0)
                                    val pct = (downloadedSoFar.toFloat() / totalEstimatedBytes.toFloat()).coerceIn(0f, 0.99f)
                                    _state.update {
                                        it.copy(
                                            progress = pct,
                                            statusText = "${targetFile.name} (${"%.1f".format(mb)} MB / ~${variant.estimatedMb} MB)"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
            }

            _state.value = computeCurrentState()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            _state.value = computeCurrentState().copy(
                statusText = "다운로드가 취소되었습니다."
            )
            Result.failure(ce)
        } catch (e: Throwable) {
            _state.value = computeCurrentState().copy(
                errorMessage = e.message ?: "모델 다운로드 중 오류가 발생했습니다."
            )
            Result.failure(e)
        }
    }

    suspend fun exportModelsToDownloads(context: Context): Result<String> = withContext(Dispatchers.IO) {
        if (!isModelReady()) {
            return@withContext Result.failure(IllegalStateException("먼저 모델을 다운로드해 주세요."))
        }
        val relFolder = "Download/Geulsum/${variant.dirName}"
        _state.update {
            it.copy(
                isDownloading = true,
                progress = 0f,
                statusText = "$relFolder 폴더로 내보내는 중...",
                errorMessage = null
            )
        }
        try {
            val resolver = context.contentResolver
            for ((idx, relPath) in REQUIRED_FILES.withIndex()) {
                val src = File(modelRootDir, relPath)
                if (!src.exists()) continue
                val fileName = src.name
                val mime = if (fileName.endsWith(".json")) "application/json" else "application/octet-stream"

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, relFolder)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    // Delete existing entry with same name in this folder to avoid duplicate (1) suffixes
                    runCatching {
                        resolver.delete(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ?",
                            arrayOf(fileName, "$relFolder/")
                        )
                    }
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("파일을 생성할 수 없습니다: $fileName")
                    resolver.openOutputStream(uri)?.use { out ->
                        src.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IllegalStateException("파일 쓰기 스트림을 열 수 없습니다: $fileName")
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    resolver.update(uri, doneValues, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val destDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "Geulsum/${variant.dirName}"
                    )
                    destDir.mkdirs()
                    src.copyTo(File(destDir, fileName), overwrite = true)
                }

                val pct = (idx + 1).toFloat() / REQUIRED_FILES.size.toFloat()
                _state.update {
                    it.copy(
                        progress = pct,
                        statusText = "내보내는 중 (${idx + 1}/${REQUIRED_FILES.size}): $fileName"
                    )
                }
            }
            _state.value = computeCurrentState().copy(
                statusText = "내보내기 완료: $relFolder (16개 파일)"
            )
            Result.success(relFolder)
        } catch (e: Throwable) {
            _state.value = computeCurrentState().copy(
                errorMessage = "내보내기 실패: ${e.message ?: "알 수 없는 오류"}"
            )
            Result.failure(e)
        }
    }

    suspend fun deleteAllModels() = withContext(Dispatchers.IO) {
        runCatching {
            if (modelRootDir.exists()) {
                modelRootDir.deleteRecursively()
            }
        }
        _state.value = computeCurrentState()
    }

    companion object {
        private const val HF_BASE_URL = "https://huggingface.co/Supertone/supertonic-3/resolve/main"

        val REQUIRED_FILES = listOf(
            "onnx/tts.json",
            "onnx/unicode_indexer.json",
            "onnx/duration_predictor.onnx",
            "onnx/text_encoder.onnx",
            "onnx/vector_estimator.onnx",
            "onnx/vocoder.onnx",
            "voice_styles/F1.json",
            "voice_styles/F2.json",
            "voice_styles/F3.json",
            "voice_styles/F4.json",
            "voice_styles/F5.json",
            "voice_styles/M1.json",
            "voice_styles/M2.json",
            "voice_styles/M3.json",
            "voice_styles/M4.json",
            "voice_styles/M5.json"
        )
    }
}
