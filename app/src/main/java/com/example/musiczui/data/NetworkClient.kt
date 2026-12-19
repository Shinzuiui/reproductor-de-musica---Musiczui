package com.example.musiczui.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.TimeoutCancellationException
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP compartido y utilidades de red/identificadores independientes de NewPipeExtractor.
 */
object NetworkClient {
    val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNetwork = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    fun extractVideoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val parsed = Uri.parse(url)
            val fromQuery = parsed.getQueryParameter("v")?.takeIf { it.isNotBlank() }
            if (fromQuery != null) return fromQuery

            val host = parsed.host?.lowercase() ?: ""
            val segments = parsed.pathSegments
            when {
                host.contains("youtu.be") -> segments.firstOrNull()?.takeIf { it.isNotBlank() }
                segments.size >= 2 && (segments[0] == "shorts" || segments[0] == "embed" || segments[0] == "live") ->
                    segments[1].takeIf { it.isNotBlank() }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isSoundCloudUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.contains("soundcloud.com") ||
            lower.contains("sndcdn.com") ||
            lower.contains("media-streaming.soundcloud.cloud")
    }

    fun isSoundCloudCdnMediaUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.contains("media-streaming.soundcloud.cloud") || lower.contains("sndcdn.com")
    }

    fun canonicalizeSoundCloudUrl(url: String): String {
        val trimmed = url.trim()
        return try {
            val parsed = Uri.parse(trimmed)
            val host = (parsed.host ?: "").lowercase().replace(Regex("^m\\."), "")
            val path = (parsed.path ?: "").lowercase().trimEnd('/')
            if (host.isNotBlank()) "https://$host$path" else trimmed.substringBefore('?').substringBefore('#').trimEnd('/').lowercase()
        } catch (_: Exception) {
            trimmed.substringBefore('?').substringBefore('#').trimEnd('/').lowercase()
        }
    }

    private fun fnv1a64(input: String): Long {
        var hash = -3750763034362895579L // 0xcbf29ce484222325L (FNV-1a offset basis)
        val prime = 1099511628211L
        for (i in input.indices) {
            hash = hash xor input[i].code.toLong()
            hash *= prime
        }
        return hash
    }

    fun buildCacheKey(sourceUrl: String?): String? {
        if (sourceUrl.isNullOrBlank()) return null
        if (isSoundCloudUrl(sourceUrl)) {
            val canonical = canonicalizeSoundCloudUrl(sourceUrl)
            return "sc_${fnv1a64(canonical).toULong().toString(16)}"
        }
        val videoId = extractVideoId(sourceUrl)
        return if (videoId != null) {
            "yt_$videoId"
        } else {
            "yt_h_${sourceUrl.hashCode().toUInt().toString(16)}"
        }
    }

    fun buildStableOnlineSongId(url: String): Long {
        if (isSoundCloudUrl(url)) {
            val canonical = "sc:" + canonicalizeSoundCloudUrl(url)
            return fnv1a64(canonical) or Long.MIN_VALUE
        }
        val canonical = extractVideoId(url) ?: url.trim()
        return fnv1a64(canonical) or Long.MIN_VALUE
    }

    /**
     * Genera un identificador estable negativo de 64 bits (FNV-1a) usando el videoId canónico,
     * evitando colisiones con IDs positivos de MediaStore y duplicados entre youtu.be / music.youtube / www.
     */
    fun buildStableYouTubeSongId(url: String): Long = buildStableOnlineSongId(url)

    fun getFriendlyErrorMessage(t: Throwable?, context: Context? = null): String =
        classifyErrorMessage(
            t = t,
            context = context,
            fallbackOnline = "No hay conexión a internet o el servicio no responde",
            shortForm = false
        )

    fun getShortPlaybackErrorReason(t: Throwable?, context: Context? = null): String =
        classifyErrorMessage(
            t = t,
            context = context,
            fallbackOnline = "No se puede reproducir actualmente",
            shortForm = true
        )

    private fun classifyErrorMessage(
        t: Throwable?,
        context: Context?,
        fallbackOnline: String,
        shortForm: Boolean
    ): String {
        if (context != null && !isNetworkAvailable(context)) {
            return "No hay conexión a internet"
        }

        var cur = t
        while (cur != null) {
            val msg = cur.message ?: ""
            val className = cur.javaClass.simpleName

            if (cur is java.net.UnknownHostException ||
                cur is java.net.ConnectException ||
                cur is java.net.NoRouteToHostException ||
                cur is java.net.PortUnreachableException ||
                cur is java.net.SocketException ||
                msg.contains("UnknownHost", ignoreCase = true) ||
                msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("No address associated", ignoreCase = true) ||
                msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("ENETUNREACH", ignoreCase = true) ||
                msg.contains("EHOSTUNREACH", ignoreCase = true) ||
                msg.contains("ECONNREFUSED", ignoreCase = true) ||
                msg.contains("ECONNRESET", ignoreCase = true) ||
                msg.contains("Network is unreachable", ignoreCase = true) ||
                msg.contains("Software caused connection abort", ignoreCase = true) ||
                msg.contains("Connection reset", ignoreCase = true)
            ) {
                return if (shortForm) "Sin conexión o señal débil" else "No hay conexión a internet o la señal es muy débil"
            }

            if (cur is java.net.SocketTimeoutException ||
                cur is java.io.InterruptedIOException ||
                cur is TimeoutCancellationException ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true)
            ) {
                return if (shortForm) "Tiempo de espera agotado" else "Conexión lenta o inestable. Intenta de nuevo"
            }

            if (className.contains("AgeRestricted", ignoreCase = true) ||
                msg.contains("sign in to confirm your age", ignoreCase = true) ||
                msg.contains("age-restricted", ignoreCase = true) ||
                msg.contains("age restricted", ignoreCase = true)
            ) {
                return "Restringida por edad"
            }

            if (msg.contains("protegidas por DRM", ignoreCase = true) ||
                msg.contains("sin audio sin DRM", ignoreCase = true)
            ) {
                return if (shortForm) "Protegida por DRM" else "Este álbum usa cifrado DRM (solo app oficial de SoundCloud)"
            }

            if (msg.contains("sin pistas gratuitas", ignoreCase = true) ||
                msg.contains("no tiene pistas gratuitas", ignoreCase = true)
            ) {
                return if (shortForm) "Solo SoundCloud Go+" else "Este set solo tiene pistas de SoundCloud Go+ (sin audio gratuito)"
            }

            if (msg.contains("SoundCloud Go+", ignoreCase = true) ||
                msg.contains("preview de 30 s", ignoreCase = true)
            ) {
                return "Solo para SoundCloud Go+"
            }

            if (msg.contains("no corresponde a un álbum", ignoreCase = true) ||
                msg.contains("No se encontró el perfil en SoundCloud", ignoreCase = true) ||
                msg.contains("No se pudieron cargar las pistas del set", ignoreCase = true)
            ) {
                return msg
            }

            if (msg.contains("DRM", ignoreCase = true)) {
                return "Protegida por DRM"
            }

            if (className.contains("PaidContent", ignoreCase = true) ||
                className.contains("MusicPremium", ignoreCase = true) ||
                msg.contains("YouTube Music Premium", ignoreCase = true) ||
                msg.contains("members-only", ignoreCase = true) ||
                msg.contains("members only", ignoreCase = true) ||
                msg.contains("requires payment", ignoreCase = true)
            ) {
                return "Solo para YouTube Premium"
            }

            if (className.contains("GeographicRestriction", ignoreCase = true) ||
                msg.contains("your country", ignoreCase = true) ||
                msg.contains("in your region", ignoreCase = true) ||
                msg.contains("en tu región", ignoreCase = true) ||
                msg.contains("blocked it in your country", ignoreCase = true)
            ) {
                return "No disponible en tu región"
            }

            if (msg.contains("copyright", ignoreCase = true)) {
                return "Bloqueada por derechos de autor"
            }

            if (className.contains("PrivateContent", ignoreCase = true) ||
                msg.contains("private video", ignoreCase = true) ||
                msg.contains("video is private", ignoreCase = true) ||
                msg.contains("has been removed", ignoreCase = true) ||
                msg.contains("deleted", ignoreCase = true)
            ) {
                return "Video privado o eliminado"
            }

            if (className.contains("ReCaptcha", ignoreCase = true) ||
                msg.contains("Rate Limit", ignoreCase = true) ||
                msg.contains("ReCaptcha", ignoreCase = true) ||
                msg.contains("429")
            ) {
                return if (shortForm) "Límite de YouTube alcanzado" else "Límite de solicitudes alcanzado. Espera unos momentos"
            }

            if (className.contains("ContentNotAvailable", ignoreCase = true) ||
                msg.contains("not available", ignoreCase = true) ||
                msg.contains("unavailable", ignoreCase = true)
            ) {
                return "No disponible en este momento"
            }

            if (className.contains("InvalidResponseCodeException", ignoreCase = true) ||
                msg.contains("Response code: 403", ignoreCase = true) ||
                msg.contains("Response code: 404", ignoreCase = true) ||
                msg.contains("Response code: 410", ignoreCase = true)
            ) {
                return "Enlace rechazado o no disponible"
            }

            if (msg.contains("No se encontró stream", ignoreCase = true) ||
                className.contains("ParsingException", ignoreCase = true) ||
                className.contains("LiveNotStart", ignoreCase = true)
            ) {
                return "Audio no disponible"
            }

            cur = cur.cause
        }

        if (t is PlaybackException) {
            return when (t.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                    if (shortForm) "Fallo de conexión" else "No hay conexión a internet o la señal es muy débil"
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Tiempo de espera agotado"
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
                    "Enlace no disponible o rechazado"
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                    "Formato de audio incompatible"
                else -> fallbackOnline
            }
        }

        return fallbackOnline
    }
}
