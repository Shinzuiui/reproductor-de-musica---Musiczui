package com.example.musiczui.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Immutable
data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long,
    val isNewer: Boolean
)

/**
 * Comprueba releases publicadas en GitHub, descarga el APK dentro de cacheDir/updates
 * y lanza el instalador nativo vía FileProvider.
 */
object GitHubUpdater {
    private const val REPO_LATEST_API =
        "https://api.github.com/repos/Shinzuiui/reproductor-de-musica---Musiczui/releases/latest"

    private val downloadHttpClient by lazy {
        NetworkClient.sharedHttpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    fun getCurrentVersionName(context: Context): String {
        return runCatching {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pInfo.versionName ?: "1.0"
        }.getOrDefault("1.0")
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return cleaned.split('.')
            .mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
    }

    private fun isRemoteNewer(remoteTag: String, currentVersion: String): Boolean {
        val r = parseVersionParts(remoteTag)
        val c = parseVersionParts(currentVersion)
        if (r.isEmpty()) return false
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    suspend fun checkLatestRelease(context: Context): Result<GitHubReleaseInfo> =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url(REPO_LATEST_API)
                    .get()
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Musiczui-Android-Updater")
                    .build()

                NetworkClient.sharedHttpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 404) {
                        return@withContext Result.failure(
                            IOException("Aún no hay releases publicadas en GitHub")
                        )
                    }
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IOException("GitHub respondió HTTP ${resp.code}")
                        )
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) {
                        return@withContext Result.failure(IOException("Respuesta vacía de GitHub"))
                    }
                    val obj = JSONObject(body)
                    val tag = obj.optString("tag_name", "").ifBlank { "v0.0.0" }
                    val name = obj.optString("name", tag).ifBlank { tag }
                    val notes = obj.optString("body", "").trim()
                    val htmlUrl = obj.optString(
                        "html_url",
                        "https://github.com/Shinzuiui/reproductor-de-musica---Musiczui/releases"
                    )

                    val assets = obj.optJSONArray("assets")
                    var chosenUrl: String? = null
                    var chosenSize = 0L
                    var bestScore = -1
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val aName = asset.optString("name", "").lowercase()
                            if (!aName.endsWith(".apk")) continue
                            val dlUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                                ?: continue
                            var score = 1
                            if (aName.contains("github") || aName.contains("full")) score += 4
                            if (aName.contains("arm64")) score += 3
                            if (aName.contains("release")) score += 2
                            if (aName.contains("store")) score -= 10
                            if (score > bestScore) {
                                bestScore = score
                                chosenUrl = dlUrl
                                chosenSize = asset.optLong("size", 0L)
                            }
                        }
                    }

                    val currentVer = getCurrentVersionName(context)
                    Result.success(
                        GitHubReleaseInfo(
                            tagName = tag,
                            title = name,
                            releaseNotes = notes,
                            htmlUrl = htmlUrl,
                            apkDownloadUrl = chosenUrl,
                            apkSizeBytes = chosenSize,
                            isNewer = isRemoteNewer(tag, currentVer)
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "musiczui-update.apk")
            if (apkFile.exists()) apkFile.delete()

            val req = Request.Builder()
                .url(downloadUrl)
                .get()
                .header("User-Agent", "Musiczui-Android-Updater")
                .build()

            downloadHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IOException("Error descargando APK (HTTP ${resp.code})"))
                }
                val body = resp.body ?: return@withContext Result.failure(IOException("APK vacío"))
                val total = body.contentLength().coerceAtLeast(-1L)
                var readTotal = 0L
                var lastEmit = 0L

                apkFile.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                            readTotal += r
                            val now = System.currentTimeMillis()
                            if (total > 0L && now - lastEmit >= 100L) {
                                lastEmit = now
                                onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                onProgress(1f)
            }
            Result.success(apkFile)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Lanza el instalador de APK o abre la autorización de orígenes desconocidos si falta.
     * Retorna true si se lanzó el instalador, false si se pidió permiso primero.
     */
    fun launchApkInstall(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return false
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    fun openReleasePage(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
