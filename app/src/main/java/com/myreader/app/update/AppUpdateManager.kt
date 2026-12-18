package com.myreader.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.myreader.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class AppUpdateManager(
    private val context: Context,
    private val owner: String = BuildConfig.GITHUB_OWNER,
    private val repo: String = BuildConfig.GITHUB_REPO,
    val currentVersionName: String = BuildConfig.VERSION_NAME
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val releasesPageUrl: String
        get() = "https://github.com/$owner/$repo/releases"

    private val latestReleaseApiUrl: String
        get() = "https://api.github.com/repos/$owner/$repo/releases/latest"

    suspend fun checkLatestRelease(): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(latestReleaseApiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Geulsum-Android/$currentVersionName")
                .build()

            apiClient.newCall(request).execute().use { response ->
                when (response.code) {
                    404 -> return@runCatching UpdateCheckResult.NoReleasePublished
                    403 -> throw IllegalStateException("GitHub 요청 한도를 일시적으로 초과했습니다. 잠시 후 다시 시도해 주세요.")
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException("업데이트 서버 응답 오류 (HTTP ${response.code})")
                }
                val body = response.body?.string()
                    ?: throw IllegalStateException("업데이트 정보를 읽지 못했습니다.")

                val release = json.decodeFromString<GitHubReleaseResponse>(body)
                if (release.draft || release.tagName.isBlank()) {
                    return@runCatching UpdateCheckResult.NoReleasePublished
                }

                if (!VersionComparator.isRemoteNewer(currentVersionName, release.tagName)) {
                    return@runCatching UpdateCheckResult.UpToDate
                }

                val apkAsset = selectApkAsset(release.assets)
                val normalizedVersion = VersionComparator.normalize(release.tagName)
                val info = AppUpdateInfo(
                    versionTag = release.tagName,
                    versionName = normalizedVersion,
                    releaseTitle = release.name?.takeIf { it.isNotBlank() } ?: "글숨 v$normalizedVersion",
                    releaseNotes = release.body?.trim().orEmpty(),
                    releasePageUrl = release.htmlUrl.ifBlank { releasesPageUrl },
                    apkDownloadUrl = apkAsset?.browserDownloadUrl?.takeIf { it.isNotBlank() },
                    apkFileName = apkAsset?.name?.takeIf { it.isNotBlank() },
                    apkSizeBytes = apkAsset?.size ?: 0L
                )
                UpdateCheckResult.UpdateAvailable(info)
            }
        }
    }

    suspend fun downloadApk(
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = info.apkDownloadUrl
                ?: throw IllegalStateException("이 릴리스에 첨부된 APK 파일이 없습니다. 웹페이지에서 확인해 주세요.")

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            cleanupOldApks(updatesDir)

            val safeFileName = (info.apkFileName ?: "geulsum-v${info.versionName}.apk")
                .replace(Regex("[^A-Za-z0-9._\\-]"), "_")
                .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

            val targetFile = File(updatesDir, safeFileName)
            val tempFile = File(updatesDir, "$safeFileName.part")
            if (tempFile.exists()) tempFile.delete()

            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "Geulsum-Android/$currentVersionName")
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("APK 다운로드 실패 (HTTP ${response.code})")
                }
                val body = response.body
                    ?: throw IllegalStateException("다운로드 응답이 비어 있습니다.")

                val contentLength = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes
                var downloaded = 0L
                var lastReportMs = 0L

                try {
                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportMs >= 100L || downloaded == contentLength) {
                                    lastReportMs = now
                                    onProgress(downloaded, contentLength)
                                }
                            }
                            output.flush()
                        }
                    }
                } catch (e: Throwable) {
                    runCatching { tempFile.delete() }
                    throw e
                }

                if (!isValidApkFile(tempFile)) {
                    runCatching { tempFile.delete() }
                    throw IllegalStateException("다운로드된 파일이 올바른 APK 형식이 아닙니다.")
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    runCatching { tempFile.delete() }
                }

                onProgress(targetFile.length(), targetFile.length())
                targetFile
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun buildInstallPermissionIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildOpenReleasesPageIntent(url: String = releasesPageUrl): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    internal fun selectApkAsset(assets: List<GitHubAssetResponse>): GitHubAssetResponse? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null
        return apks.firstOrNull {
            it.name.contains("geulsum", ignoreCase = true) && !it.name.contains("debug", ignoreCase = true)
        } ?: apks.firstOrNull {
            !it.name.contains("debug", ignoreCase = true)
        } ?: apks.first()
    }

    private fun cleanupOldApks(updatesDir: File) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".apk", ignoreCase = true) || file.name.endsWith(".part", ignoreCase = true))) {
                runCatching { file.delete() }
            }
        }
    }

    private fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < 1024L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(2)
                val count = input.read(header)
                count == 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
            }
        }.getOrDefault(false)
    }
}
