package com.example.musiczui.soundcloud

import com.example.musiczui.data.NetworkClient
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal object SoundCloudApiClient {
    const val API_BASE = "https://api-v2.soundcloud.com"
    private const val WEB_HOME = "https://soundcloud.com"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val JS_BUNDLE_REGEX = Regex("""https://a-v2\.sndcdn\.com/assets/[^"]+\.js""")
    private val CLIENT_ID_REGEX_1 = Regex("""client_id:"([a-zA-Z0-9]{20,40})"""")
    private val CLIENT_ID_REGEX_2 = Regex("""client_id=([a-zA-Z0-9]{20,40})""")

    private val clientIdLock = Any()
    @Volatile
    private var cachedClientId: String? = null

    fun httpGetText(url: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", WEB_HOME)
            .header("Referer", "$WEB_HOME/")
            .build()
        NetworkClient.sharedHttpClient.newCall(req).execute().use { resp ->
            return resp.code to (resp.body?.string() ?: "")
        }
    }

    @Throws(IOException::class)
    fun getClientId(forceRefresh: Boolean = false): String {
        if (!forceRefresh) {
            cachedClientId?.let { return it }
        }
        synchronized(clientIdLock) {
            if (!forceRefresh) {
                cachedClientId?.let { return it }
            }
            val (code, html) = httpGetText(WEB_HOME)
            if (code !in 200..299 || html.isBlank()) {
                throw IOException("No se pudo conectar con SoundCloud (HTTP $code)")
            }
            val bundles = JS_BUNDLE_REGEX.findAll(html).map { it.value }.toList()
            for (bundleUrl in bundles.takeLast(12).asReversed()) {
                val (bCode, js) = runCatching { httpGetText(bundleUrl) }.getOrNull() ?: continue
                if (bCode !in 200..299 || js.isBlank()) continue
                val match = CLIENT_ID_REGEX_1.find(js) ?: CLIENT_ID_REGEX_2.find(js)
                val found = match?.groupValues?.getOrNull(1)
                if (!found.isNullOrBlank()) {
                    cachedClientId = found
                    return found
                }
            }
            throw IOException("No se pudo obtener el identificador de SoundCloud")
        }
    }

    private fun executeWithClientId(
        urlOrPath: String,
        params: Map<String, String>,
        cid: String
    ): Pair<Int, String> {
        val base = if (urlOrPath.startsWith("http")) urlOrPath else "$API_BASE$urlOrPath"
        val builder = base.toHttpUrlOrNull()?.newBuilder()
            ?: throw IOException("URL de SoundCloud inválida: $base")
        params.forEach { (k, v) -> builder.setQueryParameter(k, v) }
        builder.setQueryParameter("client_id", cid)
        return httpGetText(builder.build().toString())
    }

    @Throws(IOException::class)
    fun apiGetJson(urlOrPath: String, params: Map<String, String> = emptyMap()): JSONObject {
        var cid = getClientId(forceRefresh = false)
        var (code, body) = executeWithClientId(urlOrPath, params, cid)
        if (code == 401 || code == 403) {
            cid = getClientId(forceRefresh = true)
            val retry = executeWithClientId(urlOrPath, params, cid)
            code = retry.first
            body = retry.second
        }
        if (code !in 200..299) {
            throw IOException("SoundCloud HTTP $code")
        }
        if (body.isBlank()) {
            throw IOException("Respuesta vacía de SoundCloud")
        }
        return JSONObject(body)
    }

    @Throws(IOException::class)
    fun apiGetJsonArray(urlOrPath: String, params: Map<String, String> = emptyMap()): JSONArray {
        var cid = getClientId(forceRefresh = false)
        var (code, body) = executeWithClientId(urlOrPath, params, cid)
        if (code == 401 || code == 403) {
            cid = getClientId(forceRefresh = true)
            val retry = executeWithClientId(urlOrPath, params, cid)
            code = retry.first
            body = retry.second
        }
        if (code !in 200..299 || body.isBlank()) {
            throw IOException("SoundCloud HTTP $code")
        }
        return JSONArray(body)
    }
}
