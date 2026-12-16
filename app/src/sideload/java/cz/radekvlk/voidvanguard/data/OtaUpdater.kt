package cz.radekvlk.voidvanguard.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import cz.radekvlk.voidvanguard.BuildConfig
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

data class OtaReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val publishedAt: String,
    val apkSha256: String? = null
)

enum class OtaInstallResult {
    LAUNCHED_INSTALLER,
    NEEDS_INSTALL_PERMISSION,
    ERROR
}

sealed interface OtaCheckResult {
    data class UpdateAvailable(val release: OtaReleaseInfo) : OtaCheckResult
    data class UpToDate(val currentVersion: String) : OtaCheckResult
    data class RepoNotReady(val message: String) : OtaCheckResult
    data class Error(val message: String) : OtaCheckResult
}

object OtaUpdater {
    const val DEFAULT_GITHUB_REPO = "radekvlk/void-vanguard"

    fun normalizeRepoSlug(rawInput: String): String {
        val cleaned = rawInput.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = cleaned.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else cleaned
    }

    fun formatChangelog(rawBody: String): String {
        return rawBody.lines()
            .filterNot { line ->
                val t = line.trim()
                t.startsWith("### ") || t.startsWith("# ") ||
                    t.startsWith("versionCode", ignoreCase = true)
            }
            .joinToString("\n") { line ->
                line.replace("**", "")
                    .replace("`", "")
                    .replace(Regex("^\\s*-\\s+"), "• ")
            }
            .trim()
    }

    fun isRemoteNewer(
        remoteVersion: String,
        currentVersion: String,
        changelog: String = "",
        currentVersionCode: Int = 0
    ): Boolean {
        val codeMatch = Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(changelog)
        val remoteCode = codeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (remoteCode != null && currentVersionCode > 0) {
            return remoteCode > currentVersionCode
        }

        val rBase = remoteVersion.substringBefore("-").trim()
        val cBase = currentVersion.substringBefore("-").trim()

        val rParts = rBase.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val cParts = cBase.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    fun parseReleaseJson(
        rawJson: String,
        currentVersionName: String,
        currentVersionCode: Int
    ): OtaCheckResult {
        val targetJson = JSONObject(rawJson)
        val tagName = targetJson.optString("tag_name", "").trim()
        val cleanRemoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
        val releaseTitle = targetJson.optString("name", tagName).ifBlank { "v$cleanRemoteVersion" }
        val rawChangelog = targetJson.optString("body", "").trim()
        val publishedAt = targetJson.optString("published_at", "").take(10)

        val assets = targetJson.optJSONArray("assets")
        var chosenUrl = ""
        var chosenName = ""
        var chosenSize = 0L
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    val dlUrl = asset.optString("browser_download_url", "")
                    if (!isAllowedOtaDownloadUrl(dlUrl)) continue
                    val size = asset.optLong("size", 0L)
                    if (chosenUrl.isEmpty() || name.contains("VoidVanguard", ignoreCase = true)) {
                        chosenUrl = dlUrl
                        chosenName = name
                        chosenSize = size
                    }
                }
            }
        }

        if (cleanRemoteVersion.isEmpty() || chosenUrl.isEmpty()) {
            return OtaCheckResult.RepoNotReady("Release $tagName does not contain a verified .apk asset.")
        }

        val newer = isRemoteNewer(
            remoteVersion = cleanRemoteVersion,
            currentVersion = currentVersionName,
            changelog = rawChangelog,
            currentVersionCode = currentVersionCode
        )

        return if (newer) {
            OtaCheckResult.UpdateAvailable(
                OtaReleaseInfo(
                    tagName = tagName,
                    versionName = cleanRemoteVersion,
                    title = releaseTitle,
                    changelog = formatChangelog(rawChangelog),
                    apkDownloadUrl = chosenUrl,
                    apkFileName = chosenName,
                    apkSizeBytes = chosenSize,
                    publishedAt = publishedAt,
                    apkSha256 = extractExpectedSha256(rawChangelog)
                )
            )
        } else {
            OtaCheckResult.UpToDate(currentVersionName)
        }
    }

    fun checkLatestRelease(repoSlug: String = DEFAULT_GITHUB_REPO): OtaCheckResult {
        val slug = normalizeRepoSlug(repoSlug)
        if (!slug.contains("/")) {
            return OtaCheckResult.Error("Invalid repository slug (expected owner/repo).")
        }

        return try {
            val apiUrl = "https://api.github.com/repos/$slug/releases/latest"
            val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "VoidVanguard-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = conn.responseCode
            if (code == 403 || code == 429) {
                conn.disconnect()
                return checkViaWebRedirect(slug)
            }
            if (code == 404) {
                conn.disconnect()
                return OtaCheckResult.RepoNotReady("No GitHub Release found yet in $slug.")
            }
            if (code !in 200..299) {
                conn.disconnect()
                return checkViaWebRedirect(slug)
            }

            val bodyStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            parseReleaseJson(
                rawJson = bodyStr,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE
            )
        } catch (_: Exception) {
            checkViaWebRedirect(slug)
        }
    }

    private fun checkViaWebRedirect(slug: String): OtaCheckResult {
        return try {
            val latestUrl = URL("https://github.com/$slug/releases/latest")
            val conn = (latestUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                useCaches = false
                requestMethod = "HEAD"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "VoidVanguard-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location") ?: ""
            conn.disconnect()

            if (code !in 300..399 || !location.contains("/releases/tag/")) {
                return OtaCheckResult.RepoNotReady("No GitHub Release found yet in $slug.")
            }

            val tagName = location.substringAfterLast("/releases/tag/").substringBefore("?").trim()
            val cleanRemoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
            if (cleanRemoteVersion.isEmpty()) {
                return OtaCheckResult.Error("Could not parse release tag.")
            }

            if (!isRemoteNewer(cleanRemoteVersion, BuildConfig.VERSION_NAME)) {
                return OtaCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }

            var apkUrl = "https://github.com/$slug/releases/download/$tagName/VoidVanguard_$tagName.apk"
            var apkName = "VoidVanguard_$tagName.apk"
            try {
                val assetsUrl = URL("https://github.com/$slug/releases/expanded_assets/$tagName")
                val assetsConn = (assetsUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                    setRequestProperty("User-Agent", "VoidVanguard-Android/${BuildConfig.VERSION_NAME}")
                }
                if (assetsConn.responseCode in 200..299) {
                    val html = assetsConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val apkHrefMatch = Regex("""href="(/[^"]+/releases/download/[^"]+\.apk)"""").find(html)
                    val relHref = apkHrefMatch?.groupValues?.getOrNull(1)
                    if (!relHref.isNullOrBlank()) {
                        val candidateUrl = "https://github.com$relHref"
                        if (isAllowedOtaDownloadUrl(candidateUrl)) {
                            apkUrl = candidateUrl
                            apkName = relHref.substringAfterLast("/")
                        }
                    }
                }
                assetsConn.disconnect()
            } catch (_: Exception) {
            }

            if (!isAllowedOtaDownloadUrl(apkUrl)) {
                return OtaCheckResult.Error("Invalid update package URL.")
            }

            OtaCheckResult.UpdateAvailable(
                OtaReleaseInfo(
                    tagName = tagName,
                    versionName = cleanRemoteVersion,
                    title = "Void Vanguard $tagName",
                    changelog = "New Void Vanguard $tagName release is ready to download and install.",
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = 0L,
                    publishedAt = ""
                )
            )
        } catch (e: Exception) {
            OtaCheckResult.Error("GitHub connection failed (${e.javaClass.simpleName}).")
        }
    }

    fun cleanupCachedUpdates(context: Context) {
        try {
            val updatesDir = File(context.cacheDir, "updates")
            if (updatesDir.exists() && updatesDir.isDirectory) {
                updatesDir.listFiles()?.forEach { file ->
                    if (file.isFile) file.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun sanitizeVersionToken(raw: String): String {
        val replaced = raw.trim()
            .replace(Regex("[^0-9A-Za-z._-]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trimStart('.', '_')
            .take(40)
        return replaced.ifEmpty { "update" }
    }

    fun isAllowedOtaDownloadUrl(rawUrl: String): Boolean {
        val uri = try {
            URI(rawUrl.trim())
        } catch (_: Exception) {
            return false
        }
        if (uri.scheme?.lowercase() != "https") return false
        if (uri.rawUserInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        return host == "github.com" ||
            host == "api.github.com" ||
            (host.endsWith(".githubusercontent.com") && host.length > ".githubusercontent.com".length)
    }

    fun extractExpectedSha256(changelogBody: String): String? {
        return Regex("(?i)(?:apk[_\\s-]*)?sha-?256\\s*[:=]\\s*([0-9a-f]{64})")
            .find(changelogBody)
            ?.groupValues
            ?.getOrNull(1)
            ?.lowercase()
    }

    fun hasMatchingSigningCertDigests(
        installedDigests: Set<String>,
        candidateDigests: Set<String>
    ): Boolean {
        return installedDigests.isNotEmpty() &&
            candidateDigests.isNotEmpty() &&
            installedDigests == candidateDigests
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = fis.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    private fun getSigningCertDigests(packageInfo: PackageInfo): Set<String> {
        val sigs: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = packageInfo.signingInfo
            when {
                si == null -> emptyArray()
                si.hasMultipleSigners() -> si.apkContentsSigners ?: emptyArray()
                else -> si.signingCertificateHistory ?: si.apkContentsSigners ?: emptyArray()
            }
        } else {
            @Suppress("DEPRECATION")
            packageInfo.signatures ?: emptyArray()
        }
        return sigs.map { sha256Hex(it.toByteArray()) }.toSet()
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha256: String? = null
    ): String? {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return "Downloaded APK file is empty or missing."
        }
        if (!expectedSha256.isNullOrBlank()) {
            val actualSha = computeFileSha256(apkFile)
            if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
                return "SHA-256 checksum mismatch on downloaded APK."
            }
        }
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: return "Downloaded file is not a valid Android APK package."
        if (archiveInfo.packageName != context.packageName) {
            return "Downloaded APK package name mismatch (${archiveInfo.packageName})."
        }
        val installedInfo = try {
            pm.getPackageInfo(context.packageName, flags)
        } catch (_: Exception) {
            return "Could not verify installed app signing certificate."
        }
        val installedDigests = getSigningCertDigests(installedInfo)
        val candidateDigests = getSigningCertDigests(archiveInfo)
        if (!hasMatchingSigningCertDigests(installedDigests, candidateDigests)) {
            return "Downloaded APK signing certificate does not match installed app."
        }
        return null
    }

    fun downloadApk(
        context: Context,
        release: OtaReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File {
        cleanupCachedUpdates(context)
        val updatesDir = File(context.cacheDir, "updates").apply {
            if (!exists()) mkdirs()
        }

        val safeVer = sanitizeVersionToken(release.versionName)
        val targetFile = File(updatesDir, "VoidVanguard_v$safeVer.apk")
        val tempFile = File(updatesDir, "VoidVanguard_v$safeVer.apk.tmp")
        if (targetFile.canonicalFile.parentFile != updatesDir.canonicalFile) {
            throw SecurityException("Invalid update target path.")
        }

        var currentUrl = release.apkDownloadUrl
        var conn: HttpURLConnection? = null
        for (redirectCount in 0 until 6) {
            if (!isAllowedOtaDownloadUrl(currentUrl)) {
                throw SecurityException("Disallowed or insecure update URL.")
            }
            val url = URL(currentUrl)
            val attempt = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 12000
                readTimeout = 20000
                setRequestProperty("User-Agent", "VoidVanguard-Android/${BuildConfig.VERSION_NAME}")
            }
            val status = attempt.responseCode
            if (status in 300..399) {
                val loc = attempt.getHeaderField("Location")
                attempt.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Empty redirect location")
                currentUrl = URL(url, loc).toString()
            } else {
                conn = attempt
                break
            }
        }

        val activeConn = conn ?: throw IllegalStateException("Too many redirects")
        try {
            val code = activeConn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val totalBytes = activeConn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
            var downloaded = 0L

            BufferedInputStream(activeConn.inputStream).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var lastNotifyTime = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyTime >= 80L) {
                            lastNotifyTime = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, totalBytes)

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val verifyError = verifyDownloadedApk(context, targetFile, release.apkSha256)
            if (verifyError != null) {
                targetFile.delete()
                throw SecurityException(verifyError)
            }
            return targetFile
        } finally {
            activeConn.disconnect()
        }
    }

    fun installApk(context: Context, apkFile: File): OtaInstallResult {
        if (verifyDownloadedApk(context, apkFile) != null) {
            return OtaInstallResult.ERROR
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return OtaInstallResult.NEEDS_INSTALL_PERMISSION
        }

        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            OtaInstallResult.LAUNCHED_INSTALLER
        } catch (_: Exception) {
            OtaInstallResult.ERROR
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
