package com.liquidglass.timer.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.liquidglass.timer.alarm.AlarmPermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val sha256SumsUrl: String?,
    val publishedAt: String = ""
)

sealed interface ReleaseHistoryResult {
    data class Success(val releases: List<GitHubReleaseInfo>) : ReleaseHistoryResult
    data class Error(val message: String) : ReleaseHistoryResult
}

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String?) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_INSTALL_PERMISSION,
    FAILED
}

/**
 * Pure-Kotlin Semantic Versioning comparator supporting tags like "v1.2.0", "1.2.0",
 * and pre-release suffixes like "v1.2.0-rc1".
 */
object SemVerComparator {

    data class ParsedVersion(
        val parts: List<Int>,
        val isPreRelease: Boolean
    )

    fun parse(raw: String): ParsedVersion {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        val dashIdx = trimmed.indexOf('-')
        val core = if (dashIdx >= 0) trimmed.substring(0, dashIdx) else trimmed
        val isPre = dashIdx >= 0
        val nums = core.split(".")
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
            .ifEmpty { listOf(0) }
        return ParsedVersion(parts = nums, isPreRelease = isPre)
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remote = parse(remoteTag)
        val current = parse(currentVersion)
        val maxLen = maxOf(remote.parts.size, current.parts.size)
        for (i in 0 until maxLen) {
            val r = remote.parts.getOrElse(i) { 0 }
            val c = current.parts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        // Same base version: final release beats pre-release
        return !remote.isPreRelease && current.isPreRelease
    }
}

/**
 * Watches GitHub Releases (`kimbad1992/eomddokddak`) for newer APK builds,
 * downloads them with streaming progress & optional SHA-256 check, and invokes
 * Android's native Package Installer via FileProvider.
 */
object AppUpdateManager {

    const val REPO_OWNER = "kimbad1992"
    const val REPO_NAME = "eomddokddak"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases"
    private const val USER_AGENT = "Eomddokddak-Android-Updater"

    fun formatReleaseDate(
        isoTimestamp: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val trimmed = isoTimestamp.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val zdt = Instant.parse(trimmed).atZone(zoneId)
            String.format(Locale.US, "%04d.%02d.%02d", zdt.year, zdt.monthValue, zdt.dayOfMonth)
        }.getOrElse {
            trimmed.take(10).replace('-', '.')
        }
    }

    internal fun parseReleaseJson(json: JSONObject): GitHubReleaseInfo? {
        if (json.optBoolean("draft", false)) return null
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isBlank()) return null

        val title = json.optString("name", tagName).ifBlank { tagName }
        val notes = json.optString("body", "").trim()
        val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL)
        val publishedAt = json.optString("published_at", "").ifBlank {
            json.optString("created_at", "")
        }

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        var shaSumsUrl: String? = null

        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val downloadUrl = asset.optString("browser_download_url", "")
                val size = asset.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    // Prefer non-debug release APK if multiple APKs are attached
                    val isBetter = apkUrl == null ||
                        (!name.contains("debug", ignoreCase = true) &&
                            apkName?.contains("debug", ignoreCase = true) == true)
                    if (isBetter) {
                        apkUrl = downloadUrl
                        apkName = name
                        apkSize = size
                    }
                } else if (name.equals("SHA256SUMS", ignoreCase = true) && downloadUrl.isNotBlank()) {
                    shaSumsUrl = downloadUrl
                }
            }
        }

        return GitHubReleaseInfo(
            tagName = tagName,
            title = title,
            releaseNotes = notes,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkFileName = apkName,
            apkSizeBytes = apkSize,
            sha256SumsUrl = shaSumsUrl,
            publishedAt = publishedAt
        )
    }

    suspend fun checkLatestRelease(currentVersionName: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", USER_AGENT)
                }

                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext UpdateCheckResult.UpToDate(
                        currentVersion = currentVersionName,
                        latestTag = null
                    )
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("GitHub 응답 오류 (HTTP $code)")
                }

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val release = parseReleaseJson(JSONObject(body))
                    ?: return@withContext UpdateCheckResult.UpToDate(currentVersionName, null)

                if (SemVerComparator.isNewerVersion(release.tagName, currentVersionName)) {
                    UpdateCheckResult.UpdateAvailable(release)
                } else {
                    UpdateCheckResult.UpToDate(currentVersionName, release.tagName)
                }
            } catch (e: Exception) {
                UpdateCheckResult.Error("업데이트 확인 실패: ${e.localizedMessage ?: "네트워크 오류"}")
            } finally {
                connection?.disconnect()
            }
        }

    suspend fun fetchReleaseHistory(perPage: Int = 20): ReleaseHistoryResult =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val safeLimit = perPage.coerceIn(1, 30)
                connection = (URL("$RELEASES_LIST_API?per_page=$safeLimit").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", USER_AGENT)
                }

                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext ReleaseHistoryResult.Success(emptyList())
                }
                if (code !in 200..299) {
                    return@withContext ReleaseHistoryResult.Error("릴리즈 목록을 불러오지 못했습니다 (HTTP $code)")
                }

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val array = JSONArray(body)
                val releases = buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        parseReleaseJson(obj)?.let { add(it) }
                    }
                }
                ReleaseHistoryResult.Success(releases)
            } catch (e: Exception) {
                ReleaseHistoryResult.Error("릴리즈 목록 불러오기 실패: ${e.localizedMessage ?: "네트워크 오류"}")
            } finally {
                connection?.disconnect()
            }
        }

    suspend fun downloadApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("릴리즈에 첨부된 APK 파일이 없습니다."))

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Remove stale cached APKs
        updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

        val safeName = (release.apkFileName ?: "eomddokddak-${release.tagName}.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(updatesDir, safeName)
        val tmpFile = File(updatesDir, "$safeName.part")

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(downloadUrl)
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("APK 다운로드 실패 (HTTP $code)"))
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L

            connection.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, totalBytes)
                    }
                    output.flush()
                }
            }

            // Optional SHA256SUMS verification when published alongside the release
            val sumsUrl = release.sha256SumsUrl
            if (!sumsUrl.isNullOrBlank() && release.apkFileName != null) {
                val expectedHash = fetchExpectedSha256(sumsUrl, release.apkFileName)
                if (expectedHash != null) {
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                        tmpFile.delete()
                        return@withContext Result.failure(
                            SecurityException("APK SHA-256 무결성 검증에 실패했습니다.")
                        )
                    }
                }
            }

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }

            Result.success(destFile)
        } catch (e: Exception) {
            tmpFile.delete()
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED

        if (!context.packageManager.canRequestPackageInstalls()) {
            AlarmPermissionHelper.openUnknownAppSourcesSettings(context)
            return InstallLaunchResult.NEEDS_INSTALL_PERMISSION
        }

        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        } catch (_: Exception) {
            InstallLaunchResult.FAILED
        }
    }

    private fun openFollowingRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) throw IllegalStateException("리다이렉트 주소가 비어 있습니다.")
                currentUrl = next
            } else {
                return conn
            }
        }
        throw IllegalStateException("다운로드 리다이렉트 횟수 초과")
    }

    private fun fetchExpectedSha256(sumsUrl: String, targetFileName: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(sumsUrl)
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            text.lineSequence()
                .map { it.trim() }
                .firstOrNull { line -> line.endsWith(targetFileName) }
                ?.substringBefore(' ')
                ?.trim()
                ?.takeIf { it.length == 64 }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
