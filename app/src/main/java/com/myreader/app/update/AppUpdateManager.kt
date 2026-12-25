package com.myreader.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.myreader.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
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

    val releasesPageUrl: String
        get() = "https://daewonnoh.github.io/geulsum/"

    private val latestReleaseApiUrl: String
        get() = "https://api.github.com/repos/$owner/$repo/releases/latest"

    private val latestReleaseWebUrl: String
        get() = "https://github.com/$owner/$repo/releases/latest"

    suspend fun checkLatestRelease(): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        val apiResult = runCatching {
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
        if (apiResult.isSuccess) return@withContext apiResult

        // 공용 Wi-Fi 등에서 GitHub API 403 레이트 리밋 시 웹 리다이렉트 폴백
        val fallbackResult = checkLatestReleaseViaWebRedirect()
        if (fallbackResult.isSuccess) fallbackResult else apiResult
    }

    private fun checkLatestReleaseViaWebRedirect(): Result<UpdateCheckResult> = runCatching {
        val request = Request.Builder()
            .url(latestReleaseWebUrl)
            .header("User-Agent", "Geulsum-Android/$currentVersionName")
            .build()

        apiClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("릴리스 페이지 응답 오류 (HTTP ${response.code})")
            }
            val finalUrl = response.request.url.toString()
            val tag = parseTagFromReleaseUrl(finalUrl)
                ?: return@runCatching UpdateCheckResult.NoReleasePublished

            if (!VersionComparator.isRemoteNewer(currentVersionName, tag)) {
                return@runCatching UpdateCheckResult.UpToDate
            }

            val normalizedVersion = VersionComparator.normalize(tag)
            val apkUrl = buildFallbackApkDownloadUrl(owner, repo, tag)
            val info = AppUpdateInfo(
                versionTag = tag,
                versionName = normalizedVersion,
                releaseTitle = "글숨 v$normalizedVersion",
                releaseNotes = "",
                releasePageUrl = finalUrl,
                apkDownloadUrl = apkUrl,
                apkFileName = "geulsum-$tag.apk",
                apkSizeBytes = 0L
            )
            UpdateCheckResult.UpdateAvailable(info)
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

    companion object {
        private val RELEASE_TAG_REGEX = Regex("/releases/tag/([^/?#]+)")

        internal fun parseTagFromReleaseUrl(url: String): String? {
            val match = RELEASE_TAG_REGEX.find(url) ?: return null
            return match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        }

        internal fun buildFallbackApkDownloadUrl(owner: String, repo: String, tag: String): String {
            return "https://github.com/$owner/$repo/releases/download/$tag/geulsum-$tag.apk"
        }
    }
}
