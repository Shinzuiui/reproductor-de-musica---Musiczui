This file is a merged representation of a subset of the codebase, containing specifically included files, combined into a single document by Repomix.

# File Summary

## Purpose
This file contains a packed representation of a subset of the repository's contents that is considered the most important context.
It is designed to be easily consumable by AI systems for analysis, code review,
or other automated processes.

## File Format
The content is organized as follows:
1. This summary section
2. Repository information
3. Directory structure
4. Repository files (if enabled)
5. Multiple file entries, each consisting of:
  a. A header with the file path (## File: path/to/file)
  b. The full contents of the file in a code block

## Usage Guidelines
- This file should be treated as read-only. Any changes should be made to the
  original repository files, not this packed version.
- When processing this file, use the file path to distinguish
  between different files in the repository.
- Be aware that this file may contain sensitive information. Handle it with
  the same level of security as you would the original repository.

## Notes
- Some files may have been excluded based on .gitignore rules and Repomix's configuration
- Binary files are not included in this packed representation. Please refer to the Repository Structure section for a complete list of file paths, including binary files
- Only files matching these patterns are included: app/src/main/java/**, app/src/main/AndroidManifest.xml, app/build.gradle.kts
- Files matching patterns in .gitignore are excluded
- Files matching default ignore patterns are excluded
- Files are sorted by Git change count (files with more changes are at the bottom)

# Directory Structure
```
app/
  src/
    main/
      java/
        com/
          example/
            musiczui/
              ui/
                theme/
                  Color.kt
                  Theme.kt
                  Type.kt
              MainActivity.kt
              MusicRepository.kt
              PlaybackService.kt
              RubberBandAudioProcessor.kt
              RubberBandNative.kt
              SoundTouchAudioProcessor.kt
              SoundTouchNative.kt
              YouTubeHelper.kt
      AndroidManifest.xml
  build.gradle.kts
```

# Files

## File: app/src/main/java/com/example/musiczui/ui/theme/Color.kt
```kotlin
package com.example.musiczui.ui.theme

import androidx.compose.ui.graphics.Color

val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)
```

## File: app/src/main/java/com/example/musiczui/ui/theme/Theme.kt
```kotlin
package com.example.musiczui.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40

    /* Other default colors to override
    background = Color(0xFFFFFBFE),
    surface = Color(0xFFFFFBFE),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    */
)

@Composable
fun MusiczuiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
```

## File: app/src/main/java/com/example/musiczui/ui/theme/Type.kt
```kotlin
package com.example.musiczui.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Set of Material typography styles to start with
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
    /* Other default text styles to override
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
    */
)
```

## File: app/src/main/java/com/example/musiczui/PlaybackService.kt
```kotlin
package com.example.musiczui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultDataSource

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    companion object {
        var rubberBandProcessor: RubberBandAudioProcessor? = null
    }

    override fun onCreate() {
        super.onCreate()

        rubberBandProcessor = RubberBandAudioProcessor()

        // 1. Búfer de salida corto (factor 2): cambios de Pitch/Tempo/Reverb casi al instante
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setPcmBufferMultiplicationFactor(2)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .setAudioProcessors(arrayOf(rubberBandProcessor!!))
                    .build()
            }
        }

        // 2. Arranque rápido para streaming de YouTube (suena al acumular solo 400ms)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000, // Búfer mínimo que mantiene en segundo plano (15s)
                50_000, // Búfer máximo a descargar por adelantado (50s)
                400,    // Empieza a sonar con solo 0.4s descargados (antes era 2.5s)
                1_000   // Si se corta el internet, reanuda con 1s
            )
            .build()

        // 1. Configuración HTTP para YouTube (User-Agent de escritorio y timeouts)
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)

        // 2. Envoltorio híbrido: Lee archivos locales (content://) y usa HTTP para YouTube
        val hybridDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(hybridDataSourceFactory)

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
        rubberBandProcessor = null
        super.onDestroy()
    }
}
```

## File: app/src/main/java/com/example/musiczui/RubberBandAudioProcessor.kt
```kotlin
package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RubberBandAudioProcessor : BaseAudioProcessor() {

    private var handle: Long = 0L
    private var pitchSemiTones: Float = 0f
    private var tempo: Float = 1.0f
    private var reverbWet: Float = 0f
    private var formantPreserved: Boolean = false

    fun setPitchSemiTones(semiTones: Float) {
        if (pitchSemiTones != semiTones) {
            pitchSemiTones = semiTones
            if (handle != 0L) {
                RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
            }
        }
    }

    fun setTempo(newTempo: Float) {
        if (tempo != newTempo) {
            tempo = newTempo
            if (handle != 0L) {
                RubberBandNative.setTempo(handle, tempo)
            }
        }
    }

    fun setFormantPreserved(preserved: Boolean) {
        if (formantPreserved != preserved) {
            formantPreserved = preserved
            if (handle != 0L) {
                RubberBandNative.setFormantPreserved(handle, formantPreserved)
            }
        }
    }

    fun updateReverb(roomSize: Float, damp: Float, wet: Float) {
        reverbWet = wet
        RubberBandNative.setReverbParams(roomSize, damp, wet)
    }

    fun resetEffects() {
        pitchSemiTones = 0f
        tempo = 1.0f
        reverbWet = 0f
        formantPreserved = false

        if (handle != 0L) {
            RubberBandNative.setPitchSemiTones(handle, 0f)
            RubberBandNative.setTempo(handle, 1.0f)
            RubberBandNative.setFormantPreserved(handle, false)
            RubberBandNative.reset(handle)
        }
        RubberBandNative.setReverbParams(0.5f, 0.2f, 0f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        if (handle != 0L) {
            RubberBandNative.deleteInstance(handle)
        }
        handle = RubberBandNative.createInstance(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount
        )
        RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
        RubberBandNative.setTempo(handle, tempo)
        RubberBandNative.setFormantPreserved(handle, formantPreserved)

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        if (tempo == 1.0f && pitchSemiTones == 0f && reverbWet <= 0.001f) {
            val bytes = inputBuffer.remaining()
            val outBuffer = replaceOutputBuffer(bytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()

            if (handle != 0L && RubberBandNative.available(handle) > 0) {
                RubberBandNative.reset(handle)
            }
            return
        }

        if (handle == 0L) return

        val channelCount = inputAudioFormat.channelCount
        val bytesToRead = inputBuffer.remaining()
        val numFrames = (bytesToRead / 2) / channelCount

        RubberBandNative.processDirect(
            handle,
            inputBuffer,
            inputBuffer.position(),
            numFrames
        )
        inputBuffer.position(inputBuffer.position() + bytesToRead)

        val availableFrames = RubberBandNative.available(handle)
        if (availableFrames > 512) {
            drainOutput(channelCount, availableFrames)
        }
    }

    override fun onQueueEndOfStream() {
        if (handle != 0L) {
            val availableFrames = RubberBandNative.available(handle)
            if (availableFrames > 0) {
                drainOutput(inputAudioFormat.channelCount, availableFrames)
            }
        }
    }

    private fun drainOutput(channelCount: Int, availableFrames: Int) {
        val bytesNeeded = availableFrames * channelCount * 2
        val outBuffer = replaceOutputBuffer(bytesNeeded)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val retrievedFrames = RubberBandNative.retrieveDirect(
            handle,
            outBuffer,
            availableFrames
        )

        if (retrievedFrames > 0) {
            outBuffer.position(0)
            outBuffer.limit(retrievedFrames * channelCount * 2)
        }
    }

    override fun onFlush() {
        if (handle != 0L) {
            RubberBandNative.reset(handle)
        }
    }

    override fun onReset() {
        if (handle != 0L) {
            RubberBandNative.deleteInstance(handle)
            handle = 0L
        }
    }
}
```

## File: app/src/main/java/com/example/musiczui/RubberBandNative.kt
```kotlin
package com.example.musiczui

import java.nio.ByteBuffer

object RubberBandNative {
    init {
        System.loadLibrary("rubberband-lib")
    }

    external fun createInstance(sampleRate: Int, channels: Int): Long
    external fun deleteInstance(handle: Long)
    external fun setPitchSemiTones(handle: Long, semiTones: Float)
    external fun setTempo(handle: Long, tempo: Float)
    external fun processDirect(handle: Long, buffer: ByteBuffer, positionBytes: Int, numFrames: Int)
    external fun available(handle: Long): Int
    external fun retrieveDirect(handle: Long, buffer: ByteBuffer, maxFrames: Int): Int
    external fun reset(handle: Long)
    external fun setReverbParams(roomSize: Float, damp: Float, wet: Float)
    external fun setFormantPreserved(handle: Long, preserved: Boolean)

}
```

## File: app/src/main/java/com/example/musiczui/SoundTouchAudioProcessor.kt
```kotlin
package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SoundTouchAudioProcessor : BaseAudioProcessor() {

    private var soundTouchHandle: Long = 0L
    private var pitchSemiTones: Float = 0f
    private var tempo: Float = 1.0f

    fun setPitchSemiTones(semiTones: Float) {
        if (pitchSemiTones != semiTones) {
            pitchSemiTones = semiTones
            if (soundTouchHandle != 0L) {
                SoundTouchNative.setPitchSemiTones(soundTouchHandle, pitchSemiTones)
            }
        }
    }

    fun setTempo(newTempo: Float) {
        if (tempo != newTempo) {
            tempo = newTempo
            if (soundTouchHandle != 0L) {
                SoundTouchNative.setTempo(soundTouchHandle, tempo)
            }
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        if (soundTouchHandle != 0L) {
            SoundTouchNative.deleteInstance(soundTouchHandle)
        }
        soundTouchHandle = SoundTouchNative.createInstance()
        SoundTouchNative.setSampleRate(soundTouchHandle, inputAudioFormat.sampleRate)
        SoundTouchNative.setChannels(soundTouchHandle, inputAudioFormat.channelCount)
        SoundTouchNative.setPitchSemiTones(soundTouchHandle, pitchSemiTones)
        SoundTouchNative.setTempo(soundTouchHandle, tempo)

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (soundTouchHandle == 0L || !inputBuffer.hasRemaining()) return

        val channelCount = inputAudioFormat.channelCount
        val bytesToRead = inputBuffer.remaining()
        val numSamples = (bytesToRead / 2) / channelCount

        // Envío directo de puntero C++
        SoundTouchNative.putSamplesDirect(
            soundTouchHandle,
            inputBuffer,
            inputBuffer.position(),
            numSamples
        )
        inputBuffer.position(inputBuffer.position() + bytesToRead)

        drainOutput(channelCount)
    }

    private fun drainOutput(channelCount: Int) {
        val availableSamples = SoundTouchNative.numSamples(soundTouchHandle)
        if (availableSamples <= 0) return

        val bytesNeeded = availableSamples * channelCount * 2
        val outBuffer = replaceOutputBuffer(bytesNeeded)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        // Escritura directa al buffer de Media3
        val received = SoundTouchNative.receiveSamplesDirect(
            soundTouchHandle,
            outBuffer,
            availableSamples
        )

        if (received > 0) {
            outBuffer.position(0)
            outBuffer.limit(received * channelCount * 2)
        }
    }

    override fun onFlush() {
        if (soundTouchHandle != 0L) {
            SoundTouchNative.flush(soundTouchHandle)
            SoundTouchNative.clear(soundTouchHandle)
        }
    }

    override fun onReset() {
        if (soundTouchHandle != 0L) {
            SoundTouchNative.deleteInstance(soundTouchHandle)
            soundTouchHandle = 0L
        }
    }
}
```

## File: app/src/main/java/com/example/musiczui/SoundTouchNative.kt
```kotlin
package com.example.musiczui

import java.nio.ByteBuffer

object SoundTouchNative {
    init {
        System.loadLibrary("soundtouch-lib")
    }

    external fun getVersion(): String
    external fun createInstance(): Long
    external fun deleteInstance(handle: Long)
    external fun setPitchSemiTones(handle: Long, semiTones: Float)
    external fun setTempo(handle: Long, tempo: Float)
    external fun setSampleRate(handle: Long, sampleRate: Int)
    external fun setChannels(handle: Long, channels: Int)

    // Funciones directas sin intermediarios de memoria
    external fun putSamplesDirect(handle: Long, buffer: ByteBuffer, positionBytes: Int, numSamples: Int)
    external fun numSamples(handle: Long): Int
    external fun receiveSamplesDirect(handle: Long, buffer: ByteBuffer, maxSamples: Int): Int

    external fun flush(handle: Long)
    external fun clear(handle: Long)
}
```

## File: app/src/main/java/com/example/musiczui/YouTubeHelper.kt
```kotlin
package com.example.musiczui

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelExtractor
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NewPipeRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistExtractor
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.TimeUnit

data class YouTubeSearchResult(
    val title: String,
    val uploader: String,
    val url: String,
    val thumbnailUrl: String?,
    val durationText: String
)

data class YouTubeArtistResult(
    val name: String,
    val url: String,
    val thumbnailUrl: String?
)

data class YouTubeAlbumResult(
    val title: String,
    val artist: String,
    val url: String,
    val thumbnailUrl: String?,
    val trackCountText: String
)

data class YouTubeArtistDetails(
    val songs: List<YouTubeSearchResult>,
    val albums: List<YouTubeAlbumResult>
)

data class YouTubeSearchResponse(
    val artist: YouTubeArtistResult?,
    val songs: List<YouTubeSearchResult>
)

data class YouTubePlaylistResult(
    val title: String,
    val uploader: String,
    val bannerUrl: String?,
    val tracks: List<YouTubeSearchResult>
)

class OkHttpDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .readTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: NewPipeRequest): Response {
        val httpMethod = request.httpMethod()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> dataToSend.toRequestBody(null)
            httpMethod == "POST" -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val okRequestBuilder = Request.Builder()
            .url(request.url())
            .method(httpMethod, requestBody)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"
            )
            .header("Accept-Language", "es-CL,es;q=0.9,en;q=0.8")

        request.headers().forEach { (key, values) ->
            okRequestBuilder.removeHeader(key)
            values.forEach { value -> okRequestBuilder.addHeader(key, value) }
        }

        val okResponse = client.newCall(okRequestBuilder.build()).execute()
        if (okResponse.code == 429) {
            okResponse.close()
            throw ReCaptchaException("Rate Limit Exceeded", request.url())
        }

        val responseBodyString = okResponse.body?.string()
        return Response(
            okResponse.code,
            okResponse.message,
            okResponse.headers.toMultimap(),
            responseBodyString,
            okResponse.request.url.toString()
        )
    }
}

object YouTubeHelper {
    private var isInitialized = false

    private fun ensureInit() {
        if (!isInitialized) {
            NewPipe.init(OkHttpDownloader(), Localization("es", "CL"))
            isInitialized = true
        }
    }

    suspend fun extractSongFromUrl(
        youtubeUrl: String,
        fetchRelated: Boolean = true
    ): Result<Pair<Song, List<YouTubeSearchResult>>> {
        return withContext(Dispatchers.IO) {
            try {
                ensureInit()
                val service = ServiceList.YouTube
                val streamInfo = StreamInfo.getInfo(service, youtubeUrl)

                val bestAudioStream = streamInfo.audioStreams
                    .filter { it.content.isNotEmpty() }
                    .maxByOrNull { stream ->
                        val isOpus = stream.format?.name?.contains("WEBM", ignoreCase = true) == true
                        (if (isOpus) 1000 else 0) + stream.averageBitrate
                    }
                    ?: return@withContext Result.failure(Exception("No se encontró stream de audio"))

                val streamAudioUri = Uri.parse(bestAudioStream.content)
                val thumbnailUri = streamInfo.thumbnails.lastOrNull()?.url?.let { Uri.parse(it) }

                val song = Song(
                    id = youtubeUrl.hashCode().toLong(),
                    title = streamInfo.name ?: "Audio de YouTube",
                    artist = streamInfo.uploaderName ?: "YouTube Music",
                    uri = streamAudioUri,
                    albumArtUri = thumbnailUri
                )

                val relatedSongs = if (fetchRelated) {
                    streamInfo.relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .map { item ->
                            val durationSec = item.duration
                            val durationFormatted = if (durationSec > 0) {
                                "%02d:%02d".format(durationSec / 60, durationSec % 60)
                            } else ""

                            YouTubeSearchResult(
                                title = item.name ?: "Sin título",
                                uploader = item.uploaderName ?: "Artista",
                                url = item.url,
                                thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                durationText = durationFormatted
                            )
                        }
                } else {
                    emptyList()
                }

                Result.success(Pair(song, relatedSongs))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    // Extrae álbumes o playlists protegiendo los getters contra ParsingException
    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "Varios"
    ): Result<YouTubePlaylistResult> {
        return withContext(Dispatchers.IO) {
            try {
                ensureInit()
                val service = ServiceList.YouTube
                val playlistExtractor: PlaylistExtractor = service.getPlaylistExtractor(playlistUrl)
                playlistExtractor.fetchPage()

                val tracks = playlistExtractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { item ->
                        val durationSec = item.duration
                        val durationFormatted = if (durationSec > 0) {
                            "%02d:%02d".format(durationSec / 60, durationSec % 60)
                        } else ""

                        YouTubeSearchResult(
                            title = item.name ?: "Sin título",
                            uploader = item.uploaderName ?: fallbackArtist,
                            url = item.url,
                            thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                            durationText = durationFormatted
                        )
                    }

                // Protegemos todas las propiedades que puedan fallar en álbumes de YouTube Music
                val title = runCatching { playlistExtractor.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Álbum"
                val uploader = runCatching { playlistExtractor.uploaderName }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallbackArtist
                val bannerUrl = runCatching { playlistExtractor.thumbnails.lastOrNull()?.url }.getOrNull()

                val result = YouTubePlaylistResult(
                    title = title,
                    uploader = uploader,
                    bannerUrl = bannerUrl,
                    tracks = tracks
                )

                Result.success(result)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun search(query: String): Result<YouTubeSearchResponse> = withContext(Dispatchers.IO) {
        try {
            ensureInit()

            val artistDeferred = async {
                try {
                    val artistExtractor = ServiceList.YouTube.getSearchExtractor(
                        query,
                        listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS),
                        ""
                    )
                    artistExtractor.fetchPage()
                    artistExtractor.initialPage.items
                        .filterIsInstance<ChannelInfoItem>()
                        .firstOrNull()?.let { item ->
                            YouTubeArtistResult(
                                name = item.name ?: query,
                                url = item.url,
                                thumbnailUrl = item.thumbnails.lastOrNull()?.url
                            )
                        }
                } catch (_: Exception) {
                    null
                }
            }

            val songsDeferred = async {
                val extractor: SearchExtractor = ServiceList.YouTube.getSearchExtractor(
                    query,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                    ""
                )
                extractor.fetchPage()

                extractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { item ->
                        val durationSec = item.duration
                        val durationFormatted = if (durationSec > 0) {
                            "%02d:%02d".format(durationSec / 60, durationSec % 60)
                        } else ""

                        YouTubeSearchResult(
                            title = item.name ?: "Sin título",
                            uploader = item.uploaderName ?: "Artista",
                            url = item.url,
                            thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                            durationText = durationFormatted
                        )
                    }
            }

            val foundArtist = artistDeferred.await()
            val songResults = songsDeferred.await()

            Result.success(YouTubeSearchResponse(artist = foundArtist, songs = songResults))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Canciones populares y Álbumes con filtro de autenticidad
    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            ensureInit()

            // 1. Canciones populares (con purga de versiones TikTok / fan edits)
            val songsDeferred = async {
                try {
                    val extractor = ServiceList.YouTube.getSearchExtractor(
                        artistName,
                        listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                        ""
                    )
                    extractor.fetchPage()
                    val rawSongs = extractor.initialPage.items
                        .filterIsInstance<StreamInfoItem>()
                        .map { item ->
                            val durationSec = item.duration
                            val durationFormatted = if (durationSec > 0) {
                                "%02d:%02d".format(durationSec / 60, durationSec % 60)
                            } else ""

                            YouTubeSearchResult(
                                title = item.name ?: "Sin título",
                                uploader = item.uploaderName ?: artistName,
                                url = item.url,
                                thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                durationText = durationFormatted
                            )
                        }

                    val cleanArtist = artistName.trim().lowercase()
                    val spamKeywords = listOf("tiktok", "tik tok", "sped up", "speed up", "slowed", "nightcore", "bass boost", "8d audio")

                    // Filtro estricto: El canal que sube la pista debe coincidir con el artista y no tener títulos truchos
                    val officialSongs = rawSongs.filter { song ->
                        val uploader = song.uploader.trim().lowercase()
                        val title = song.title.trim().lowercase()

                        val matchesArtist = uploader.contains(cleanArtist) || cleanArtist.contains(uploader)
                        val isSpam = spamKeywords.any { kw -> title.contains(kw) }

                        matchesArtist && !isSpam
                    }

                    if (officialSongs.size >= 3) {
                        officialSongs
                    } else {
                        // Fallback por si el canal oficial está etiquetado con su sello discográfico
                        rawSongs.filter { song ->
                            val title = song.title.trim().lowercase()
                            !spamKeywords.any { kw -> title.contains(kw) }
                        }
                    }
                } catch (_: Exception) {
                    emptyList<YouTubeSearchResult>()
                }
            }

            // 2. Álbumes y EPs oficiales
            val albumsDeferred = async {
                try {
                    val albumExtractor = ServiceList.YouTube.getSearchExtractor(
                        artistName,
                        listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS),
                        ""
                    )
                    albumExtractor.fetchPage()
                    albumExtractor.initialPage.items
                        .filterIsInstance<PlaylistInfoItem>()
                        .map { item ->
                            val count = item.streamCount
                            val countText = if (count > 0) "$count canciones" else "Álbum / EP"
                            YouTubeAlbumResult(
                                title = item.name ?: "Álbum",
                                artist = item.uploaderName ?: artistName,
                                url = item.url,
                                thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                trackCountText = countText
                            )
                        }
                } catch (_: Exception) {
                    emptyList<YouTubeAlbumResult>()
                }
            }

            val songs = songsDeferred.await()
            val albums = albumsDeferred.await()

            Result.success(YouTubeArtistDetails(songs = songs, albums = albums))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
```

## File: app/src/main/java/com/example/musiczui/MusicRepository.kt
```kotlin
package com.example.musiczui

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Immutable

@Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri,
    val albumArtUri: Uri?
)

fun getLocalSongs(context: Context): List<Song> {
    val songs = mutableListOf<Song>()
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }

    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM_ID
    )

    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"

    context.contentResolver.query(
        collection,
        projection,
        selection,
        null,
        "${MediaStore.Audio.Media.TITLE} ASC"
    )?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)

        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idColumn)
            val title = cursor.getString(titleColumn) ?: "Sin título"
            val artist = cursor.getString(artistColumn) ?: "Desconocido"
            val albumId = cursor.getLong(albumIdColumn)

            val contentUri = ContentUris.withAppendedId(collection, id)
            val albumArtUri = ContentUris.withAppendedId(albumArtBaseUri, albumId)

            songs.add(Song(id, title, artist, contentUri, albumArtUri))
        }
    }
    return songs
}
```

## File: app/src/main/java/com/example/musiczui/MainActivity.kt
```kotlin
package com.example.musiczui

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.musiczui.ui.theme.MusiczuiTheme
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults

enum class SortOrder(val label: String) {
    TITLE_ASC("🔤 A-Z"),
    TITLE_DESC("🔤 Z-A"),
    ARTIST("🎤 Artista"),
    RECENT("🕒 Recientes")
}

enum class SearchScope(val label: String) {
    ALL("Todo"),
    TITLE("Título"),
    ARTIST("Artista")
}

private fun Song.toMediaItem(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setArtworkUri(albumArtUri)
        .build()

    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(metadata)
        .build()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusiczuiTheme {
                MainAppHost()
            }
        }
    }
}

@Composable
fun MainAppHost() {
    val context = LocalContext.current
    val permissionToCheck = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var isPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permissionToCheck) == PackageManager.PERMISSION_GRANTED
        )
    }
    var songList by remember { mutableStateOf(emptyList<Song>()) }

    LaunchedEffect(isPermissionGranted) {
        if (isPermissionGranted) {
            songList = withContext(Dispatchers.IO) {
                getLocalSongs(context)
            }
        }
    }

    if (!isPermissionGranted) {
        AudioPermissionScreen(
            onPermissionGranted = {
                isPermissionGranted = true
            }
        )
    } else {
        MusicPlayerContainer(allSongs = songList)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerContainer(allSongs: List<Song>) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val latestSongs by rememberUpdatedState(allSongs)

    var currentSong by remember { mutableStateOf<Song?>(null) }
    var showPlayerSheet by remember { mutableStateOf(false) }

    var mediaController by remember { mutableStateOf<MediaController?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var totalDuration by remember { mutableLongStateOf(0L) }

    // Estados de Cola, Shuffle y Repeat
    val queueList = remember { mutableStateListOf<Song>() }
    var currentQueueIndex by remember { mutableIntStateOf(0) }
    var isShuffleEnabled by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }

    val coroutineScope = rememberCoroutineScope()
    val pendingYouTubeQueue = remember { mutableStateListOf<YouTubeSearchResult>() }
    var isPrefetchingYouTube by remember { mutableStateOf(false) }

    // Estados persistentes de DSP
    var speed by remember { mutableFloatStateOf(1f) }
    var pitchSemiTones by remember { mutableFloatStateOf(0f) }
    var reverbWet by remember { mutableFloatStateOf(0f) }
    var isVinylLinked by remember { mutableStateOf(false) }
    var isFormantPreserved by remember { mutableStateOf(false) }

    // Caché en RAM de colores dominantes
    val paletteCache = remember { mutableStateMapOf<Long, Color>() }

    // Estados de repetición de bucle A-B
    var loopA by remember { mutableStateOf<Long?>(null) }
    var loopB by remember { mutableStateOf<Long?>(null) }
    var isLoopActive by remember { mutableStateOf(false) }

    // Inicia reproducción cargando la cola activa
    val playSongQueue: (Song, List<Song>, Boolean) -> Unit = { selectedSong, queue, shuffleStart ->
        currentSong = selectedSong
        loopA = null
        loopB = null
        isLoopActive = false

        queueList.clear()
        queueList.addAll(queue)

        mediaController?.let { controller ->
            val mediaItems = queue.map { it.toMediaItem() }
            val startIndex = queue.indexOfFirst { it.id == selectedSong.id }.coerceAtLeast(0)
            currentQueueIndex = startIndex

            controller.shuffleModeEnabled = shuffleStart
            isShuffleEnabled = shuffleStart

            controller.setMediaItems(mediaItems, startIndex, 0L)
            controller.prepare()
            controller.play()
            isPlaying = true
        }
    }

    // Función que precarga la siguiente canción en segundo plano para evitar silencios
    val prefetchNextYouTubeTrack: () -> Unit = {
        if (pendingYouTubeQueue.isNotEmpty() && !isPrefetchingYouTube) {
            val nextTrack = pendingYouTubeQueue.removeAt(0)
            isPrefetchingYouTube = true
            coroutineScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(nextTrack.url, fetchRelated = false)
                isPrefetchingYouTube = false
                res.onSuccess { (song, _) ->
                    mediaController?.let { controller ->
                        controller.addMediaItem(song.toMediaItem())
                        queueList.add(song)
                    }
                }
            }
        }
    }

    val playPendingYouTubeTrack: (Int) -> Unit = { pendingIndex ->
        if (pendingIndex in pendingYouTubeQueue.indices && !isPrefetchingYouTube) {
            val targetTrack = pendingYouTubeQueue.removeAt(pendingIndex)
            isPrefetchingYouTube = true
            Toast.makeText(context, "Cargando: ${targetTrack.title}", Toast.LENGTH_SHORT).show()
            coroutineScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(targetTrack.url, fetchRelated = false)
                isPrefetchingYouTube = false
                res.onSuccess { (song, _) ->
                    mediaController?.let { controller ->
                        val insertIndex = controller.mediaItemCount
                        controller.addMediaItem(song.toMediaItem())
                        queueList.add(song)
                        controller.seekToDefaultPosition(insertIndex)
                        controller.play()
                        currentQueueIndex = insertIndex
                        currentSong = song
                    }
                    prefetchNextYouTubeTrack()
                }.onFailure { err ->
                    Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val skipToNextTrack: () -> Unit = {
        val controller = mediaController
        if (controller != null) {
            // Si ExoPlayer ya tiene la siguiente canción precargada en su memoria, avanza de inmediato
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
            }
            // Si la precarga aún no terminaba o estamos al final, extrae y reproduce la siguiente de la playlist
            else if (pendingYouTubeQueue.isNotEmpty()) {
                playPendingYouTubeTrack(0)
            }
            else if (repeatMode == Player.REPEAT_MODE_ALL && queueList.isNotEmpty()) {
                controller.seekToDefaultPosition(0)
                controller.play()
            }
        }
    }

    val skipToPreviousTrack: () -> Unit = {
        val controller = mediaController
        if (controller != null) {
            if (controller.currentPosition > 3000L || !controller.hasPreviousMediaItem()) {
                controller.seekTo(0L)
            } else {
                controller.seekToPreviousMediaItem()
            }
        }
    }

    val playYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit = { firstSong, pendingTracks ->
        pendingYouTubeQueue.clear()
        pendingYouTubeQueue.addAll(pendingTracks)
        playSongQueue(firstSong, listOf(firstSong), false)
        // Precarga de inmediato la segunda canción para que ExoPlayer no se detenga al terminar la primera
        prefetchNextYouTubeTrack()
        prefetchNextYouTubeTrack()
    }

    val playerListener = remember {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val controller = mediaController
                if (controller != null) {
                    currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)

                    // Mantenemos siempre un colchón de 2 canciones precargadas por delante
                    val remainingInPlayer = controller.mediaItemCount - (currentQueueIndex + 1)
                    if (pendingYouTubeQueue.isNotEmpty() && remainingInPlayer < 2) {
                        prefetchNextYouTubeTrack()
                    }
                }
                val nextId = mediaItem?.mediaId?.toLongOrNull()
                if (nextId != null) {
                    val found = queueList.getOrNull(currentQueueIndex)?.takeIf { it.id == nextId }
                        ?: latestSongs.find { it.id == nextId }
                    if (found != null) {
                        currentSong = found
                        loopA = null
                        loopB = null
                        isLoopActive = false
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Si la canción actual terminó y ExoPlayer no tenía otra encolada de inmediato:
                if (playbackState == Player.STATE_ENDED) {
                    if (pendingYouTubeQueue.isNotEmpty()) {
                        playPendingYouTubeTrack(0)
                    } else if (repeatMode == Player.REPEAT_MODE_ALL && queueList.isNotEmpty()) {
                        mediaController?.seekToDefaultPosition(0)
                        mediaController?.play()
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onShuffleModeEnabledChanged(shuffleEnabled: Boolean) {
                isShuffleEnabled = shuffleEnabled
            }

            override fun onRepeatModeChanged(mode: Int) {
                repeatMode = mode
            }
        }
    }

    val applyPreset: (Float, Float, Float) -> Unit = { newSpeed, newPitch, newReverb ->
        speed = newSpeed
        pitchSemiTones = newPitch
        reverbWet = newReverb
        isVinylLinked = false
        PlaybackService.rubberBandProcessor?.setTempo(newSpeed)
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        PlaybackService.rubberBandProcessor?.updateReverb(0.65f, 0.25f, newReverb)
    }

    val updateSpeed: (Float) -> Unit = { newSpeed ->
        speed = newSpeed
        if (isVinylLinked) {
            pitchSemiTones = (12.0 * log2(newSpeed.toDouble())).toFloat()
            PlaybackService.rubberBandProcessor?.setPitchSemiTones(pitchSemiTones)
        }
        PlaybackService.rubberBandProcessor?.setTempo(newSpeed)
    }

    val updatePitch: (Float) -> Unit = { newPitch ->
        pitchSemiTones = newPitch
        if (isVinylLinked) {
            speed = (2.0.pow(newPitch.toDouble() / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            PlaybackService.rubberBandProcessor?.setTempo(speed)
        }
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
    }

    val updateReverb: (Float) -> Unit = { newReverb ->
        reverbWet = newReverb
        PlaybackService.rubberBandProcessor?.updateReverb(0.65f, 0.25f, newReverb)
    }

    val toggleFormant: () -> Unit = {
        isFormantPreserved = !isFormantPreserved
        PlaybackService.rubberBandProcessor?.setFormantPreserved(isFormantPreserved)
    }

    val toggleShuffle: () -> Unit = {
        val newShuffle = !isShuffleEnabled
        isShuffleEnabled = newShuffle

        mediaController?.let { controller ->
            if (pendingYouTubeQueue.isNotEmpty()) {
                // En YouTube barajamos la lista en memoria; ExoPlayer debe reproducir secuencialmente
                controller.shuffleModeEnabled = false
                if (newShuffle) {
                    pendingYouTubeQueue.shuffle()
                    Toast.makeText(context, "🔀 Playlist barajada", Toast.LENGTH_SHORT).show()
                }
            } else {
                controller.shuffleModeEnabled = newShuffle
            }
        }
    }

    val toggleRepeat: () -> Unit = {
        mediaController?.let { controller ->
            val newMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            repeatMode = newMode

            if (pendingYouTubeQueue.isNotEmpty()) {
                // Si hay playlist de YouTube en curso, solo dejamos que ExoPlayer repita si es REPEAT_ONE
                // Para REPEAT_ALL, dejamos que STATE_ENDED controle la transición completa
                controller.repeatMode = if (newMode == Player.REPEAT_MODE_ONE) {
                    Player.REPEAT_MODE_ONE
                } else {
                    Player.REPEAT_MODE_OFF
                }
            } else {
                controller.repeatMode = newMode
            }
        }
    }

    DisposableEffect(Unit) {
        var localFuture: ListenableFuture<MediaController>? = null
        try {
            val sessionToken = SessionToken(context.applicationContext, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context.applicationContext, sessionToken).buildAsync()
            localFuture = future

            future.addListener({
                try {
                    if (future.isDone && !future.isCancelled) {
                        val controller = future.get()
                        mediaController = controller
                        isShuffleEnabled = controller.shuffleModeEnabled
                        repeatMode = controller.repeatMode
                        controller.addListener(playerListener)
                    }
                } catch (e: Exception) {
                    Log.e("Musiczui", "Error conectando MediaController", e)
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (e: Exception) {
            Log.e("Musiczui", "Error creando SessionToken", e)
        }

        onDispose {
            try {
                mediaController?.removeListener(playerListener)
                mediaController = null
                localFuture?.let { MediaController.releaseFuture(it) }
            } catch (e: Exception) {
                Log.e("Musiczui", "Error liberando MediaController", e)
            }
        }
    }

    LaunchedEffect(mediaController, lifecycleOwner, isLoopActive, loopA, loopB) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                mediaController?.let { player ->
                    isPlaying = player.isPlaying
                    currentPosition = player.currentPosition
                    totalDuration = player.duration.coerceAtLeast(0L)
                    currentQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)

                    if (isLoopActive && loopA != null && loopB != null && loopB!! > loopA!!) {
                        if (currentPosition >= loopB!! || currentPosition < loopA!!) {
                            player.seekTo(loopA!!)
                        }
                    }
                }
                delay(120)
            }
        }
    }

    // Inserta una canción justo después de la actual ("Reproducir a continuación" estilo YouTube)
    val playNextInQueue: (Song) -> Unit = { songToInsert ->
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToInsert, listOf(songToInsert), false)
            showPlayerSheet = true
        } else {
            val insertIndex = (controller.currentMediaItemIndex + 1).coerceAtMost(controller.mediaItemCount)
            controller.addMediaItem(insertIndex, songToInsert.toMediaItem())
            if (insertIndex <= queueList.size) {
                queueList.add(insertIndex, songToInsert)
            } else {
                queueList.add(songToInsert)
            }
            Toast.makeText(context, "⏭ Siguiente: ${songToInsert.title}", Toast.LENGTH_SHORT).show()
        }
    }

    // Agrega una canción al final de la cola actual
    val addToEndOfQueue: (Song) -> Unit = { songToAdd ->
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToAdd, listOf(songToAdd), false)
            showPlayerSheet = true
        } else {
            controller.addMediaItem(songToAdd.toMediaItem())
            queueList.add(songToAdd)
            Toast.makeText(context, "➕ En cola: ${songToAdd.title}", Toast.LENGTH_SHORT).show()
        }
    }

    // Salta a un índice específico dentro de la cola actual
    val skipToQueueIndex: (Int) -> Unit = { targetIndex ->
        mediaController?.let { controller ->
            if (targetIndex in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(targetIndex)
                controller.play()
                currentQueueIndex = targetIndex
                queueList.getOrNull(targetIndex)?.let { currentSong = it }
            }
        }
    }

    // Mueve una canción de la cola para que suene inmediatamente después de la actual
    val moveQueueItemToNext: (Int) -> Unit = { fromIndex ->
        mediaController?.let { controller ->
            val currentIdx = controller.currentMediaItemIndex
            if (fromIndex in 0 until controller.mediaItemCount && fromIndex != currentIdx) {
                val targetIndex = if (fromIndex < currentIdx) currentIdx else (currentIdx + 1).coerceAtMost(controller.mediaItemCount - 1)
                controller.moveMediaItem(fromIndex, targetIndex)
                if (fromIndex in queueList.indices) {
                    val movedSong = queueList.removeAt(fromIndex)
                    queueList.add(targetIndex.coerceIn(0, queueList.size), movedSong)
                }
                currentQueueIndex = controller.currentMediaItemIndex
                Toast.makeText(context, "Movida a siguiente", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Elimina una canción de la cola
    val removeQueueItem: (Int) -> Unit = { indexToRemove ->
        mediaController?.let { controller ->
            if (indexToRemove in 0 until controller.mediaItemCount && indexToRemove != controller.currentMediaItemIndex) {
                controller.removeMediaItem(indexToRemove)
                if (indexToRemove in queueList.indices) {
                    queueList.removeAt(indexToRemove)
                }
                currentQueueIndex = controller.currentMediaItemIndex
            }
        }
    }

    val togglePlayPause: () -> Unit = {
        mediaController?.let { controller ->
            if (controller.isPlaying) {
                controller.pause()
                isPlaying = false
            } else {
                controller.play()
                isPlaying = true
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            SongListScreen(
                songs = allSongs,
                currentPlayingSongId = currentSong?.id,
                onSongSelected = { song, activeQueue ->
                    pendingYouTubeQueue.clear() // Limpia radio si se elige un tema local
                    playSongQueue(song, activeQueue, false)
                    showPlayerSheet = true
                },
                onPlayYouTubeWithQueue = { song, pending ->
                    playYouTubeWithQueue(song, pending)
                    showPlayerSheet = true
                },
                onShufflePlayAll = { activeQueue ->
                    if (activeQueue.isNotEmpty()) {
                        val randomSong = activeQueue.random()
                        playSongQueue(randomSong, activeQueue, true)
                        showPlayerSheet = true
                    }
                },
                onPlayNext = playNextInQueue,
                onAddToQueue = addToEndOfQueue
            )

            AnimatedVisibility(
                visible = currentSong != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                currentSong?.let { song ->
                    MiniPlayerBar(
                        song = song,
                        isPlaying = isPlaying,
                        currentPosition = currentPosition,
                        totalDuration = totalDuration,
                        onTogglePlay = togglePlayPause,
                        onNext = skipToNextTrack,
                        onClick = { showPlayerSheet = true }
                    )
                }
            }
        }

        if (showPlayerSheet && currentSong != null) {
            ModalBottomSheet(
                onDismissRequest = { showPlayerSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface,
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                FullPlayerContent(
                    song = currentSong!!,
                    isPlaying = isPlaying,
                    currentPosition = currentPosition,
                    totalDuration = totalDuration,
                    speed = speed,
                    pitchSemiTones = pitchSemiTones,
                    reverbWet = reverbWet,
                    isVinylLinked = isVinylLinked,
                    isFormantPreserved = isFormantPreserved,
                    isShuffleEnabled = isShuffleEnabled,
                    repeatMode = repeatMode,
                    queueList = queueList,
                    currentQueueIndex = currentQueueIndex,
                    paletteCache = paletteCache,
                    onSpeedChange = updateSpeed,
                    onPitchChange = updatePitch,
                    onReverbChange = updateReverb,
                    onVinylLinkedToggle = { isVinylLinked = !isVinylLinked },
                    onFormantToggle = toggleFormant,
                    onShuffleToggle = toggleShuffle,
                    onRepeatToggle = toggleRepeat,
                    onApplyPreset = applyPreset,
                    onSelectQueueIndex = skipToQueueIndex,
                    onMoveQueueItemToNext = moveQueueItemToNext,
                    onRemoveQueueItem = removeQueueItem,
                    loopA = loopA,
                    loopB = loopB,
                    isLoopActive = isLoopActive,
                    onSetLoopA = { loopA = currentPosition },
                    onSetLoopB = { loopB = currentPosition; isLoopActive = (loopA != null && currentPosition > loopA!!) },
                    onToggleLoop = { isLoopActive = !isLoopActive },
                    onClearLoop = {
                        loopA = null
                        loopB = null
                        isLoopActive = false
                    },
                    pendingYouTubeQueue = pendingYouTubeQueue,
                    onSelectPendingTrack = playPendingYouTubeTrack,
                    onTogglePlay = togglePlayPause,
                    onPrevious = skipToPreviousTrack,
                    onNext = skipToNextTrack,
                    onSeek = { mediaController?.seekTo(it) }
                )
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    song: Song,
    isPlaying: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onClick: () -> Unit
) {
    val progress = if (totalDuration > 0) {
        (currentPosition.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .shadow(10.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 6.dp
    ) {
        Column {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = song.albumArtUri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Text("🎵", style = MaterialTheme.typography.bodyMedium)
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onTogglePlay) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pausa" else "Play",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                IconButton(onClick = onNext) {
                    Text("⏭", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun FullPlayerContent(
    song: Song,
    isPlaying: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    speed: Float,
    pitchSemiTones: Float,
    reverbWet: Float,
    isVinylLinked: Boolean,
    isFormantPreserved: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    queueList: List<Song>,
    currentQueueIndex: Int,
    pendingYouTubeQueue: List<YouTubeSearchResult> = emptyList(),
    paletteCache: MutableMap<Long, Color>,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onVinylLinkedToggle: () -> Unit,
    onFormantToggle: () -> Unit,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onApplyPreset: (Float, Float, Float) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onSelectPendingTrack: (Int) -> Unit = {},
    onMoveQueueItemToNext: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    loopA: Long?,
    loopB: Long?,
    isLoopActive: Boolean,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val context = LocalContext.current

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    var showQueueTab by remember { mutableStateOf(false) }

    val defaultBgColor = MaterialTheme.colorScheme.surface
    var dominantColor by remember(song.id) {
        mutableStateOf(paletteCache[song.id] ?: defaultBgColor)
    }

    LaunchedEffect(song.id, song.albumArtUri) {
        if (paletteCache.containsKey(song.id)) {
            dominantColor = paletteCache[song.id]!!
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            val loader = ImageLoader(context)
            val req = ImageRequest.Builder(context)
                .data(song.albumArtUri)
                .allowHardware(false)
                .build()
            val result = loader.execute(req).drawable
            if (result is BitmapDrawable) {
                val palette = Palette.from(result.bitmap).generate()
                val colorInt = palette.dominantSwatch?.rgb
                    ?: palette.vibrantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                if (colorInt != null) {
                    val extractedColor = Color(colorInt)
                    paletteCache[song.id] = extractedColor
                    dominantColor = extractedColor
                }
            }
        }
    }

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.88f,
        animationSpec = tween(durationMillis = 350),
        label = "coverScale"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        dominantColor.copy(alpha = 0.5f),
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Selector superior: Controles vs Cola de reproducción ("Siguiente")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !showQueueTab,
                    onClick = { showQueueTab = false },
                    label = { Text("🎛️ Reproductor y Efectos") }
                )
                Spacer(modifier = Modifier.width(10.dp))
                FilterChip(
                    selected = showQueueTab,
                    onClick = { showQueueTab = true },
                    label = { Text("📋 Cola (${queueList.size})") }
                )
            }

            if (showQueueTab) {
                // --- VISTA DE LA COLA DE REPRODUCCIÓN (ESTILO YOUTUBE) ---
                QueueSheetView(
                    queueList = queueList,
                    currentQueueIndex = currentQueueIndex,
                    pendingYouTubeQueue = pendingYouTubeQueue,
                    onSelectQueueIndex = onSelectQueueIndex,
                    onSelectPendingTrack = onSelectPendingTrack,
                    onMoveToNext = onMoveQueueItemToNext,
                    onRemoveItem = onRemoveQueueItem
                )
            } else {
                // --- VISTA NORMAL DEL REPRODUCTOR Y CONTROLES DSP ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(185.dp)
                            .scale(coverScale)
                            .shadow(16.dp, RoundedCornerShape(20.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = song.albumArtUri,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Text("🎵", style = MaterialTheme.typography.displayMedium)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Presets rápidos
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SuggestionChip(
                            onClick = { onApplyPreset(1.0f, 0f, 0f) },
                            label = { Text("Original") }
                        )
                        SuggestionChip(
                            onClick = { onApplyPreset(1.15f, 2.0f, 0f) },
                            label = { Text("⚡ Nightcore") }
                        )
                        SuggestionChip(
                            onClick = { onApplyPreset(0.85f, -2.0f, 0.35f) },
                            label = { Text("🌊 Slowed + Reverb") }
                        )
                        SuggestionChip(
                            onClick = { onApplyPreset(1.0f, -0.32f, 0f) },
                            label = { Text("✨ 432 Hz") }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val displayTime = if (isScrubbing) scrubPosition.toLong() else currentPosition
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = formatTimeMs(displayTime), style = MaterialTheme.typography.bodySmall)
                        Text(text = formatTimeMs(totalDuration), style = MaterialTheme.typography.bodySmall)
                    }

                    Slider(
                        value = if (totalDuration > 0) displayTime.toFloat().coerceIn(0f, totalDuration.toFloat()) else 0f,
                        onValueChange = {
                            isScrubbing = true
                            scrubPosition = it
                        },
                        onValueChangeFinished = {
                            onSeek(scrubPosition.toLong())
                            isScrubbing = false
                        },
                        valueRange = 0f..(if (totalDuration > 0) totalDuration.toFloat() else 1f)
                    )

                    // Panel Looper A-B
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onSetLoopA) {
                                Text(if (loopA != null) "A: ${formatTimeMs(loopA)}" else "[ A ]")
                            }

                            TextButton(onClick = onSetLoopB) {
                                Text(if (loopB != null) "B: ${formatTimeMs(loopB)}" else "[ B ]")
                            }

                            FilterChip(
                                selected = isLoopActive,
                                onClick = onToggleLoop,
                                enabled = loopA != null && loopB != null && loopB > loopA,
                                label = { Text(if (isLoopActive) "🔁 Activo" else "Bucle A-B") }
                            )

                            if (loopA != null || loopB != null) {
                                TextButton(onClick = onClearLoop) {
                                    Text("Limpiar", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Velocidad
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { onSpeedChange((speed - 0.05f).coerceAtLeast(0.5f)) }) {
                            Text("-0.05")
                        }

                        Text(
                            text = "Velocidad: ${"%.2f".format(speed)}x",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onSpeedChange(1f) }
                        )

                        TextButton(onClick = { onSpeedChange((speed + 0.05f).coerceAtMost(2.0f)) }) {
                            Text("+0.05")
                        }
                    }

                    Slider(
                        value = speed,
                        onValueChange = onSpeedChange,
                        valueRange = 0.5f..2.0f
                    )

                    // Pitch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { onPitchChange((pitchSemiTones - 0.1f).coerceAtLeast(-12f)) }) {
                            Text("-0.1")
                        }

                        Text(
                            text = "Pitch: ${if (pitchSemiTones > 0) "+" else ""}${"%.2f".format(pitchSemiTones)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onPitchChange(0f) }
                        )

                        TextButton(onClick = { onPitchChange((pitchSemiTones + 0.1f).coerceAtMost(12f)) }) {
                            Text("+0.1")
                        }
                    }

                    Slider(
                        value = pitchSemiTones,
                        onValueChange = onPitchChange,
                        valueRange = -12f..12f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        FilterChip(
                            selected = isVinylLinked,
                            onClick = onVinylLinkedToggle,
                            label = { Text("🔗 Modo Vinilo", style = MaterialTheme.typography.bodySmall) }
                        )
                        FilterChip(
                            selected = isFormantPreserved,
                            onClick = onFormantToggle,
                            label = { Text("🎙️ Voz Natural", style = MaterialTheme.typography.bodySmall) }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Reverb
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reverb: ${(reverbWet * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.clickable { onReverbChange(0f) }
                        )
                    }

                    Slider(
                        value = reverbWet,
                        onValueChange = onReverbChange,
                        valueRange = 0f..0.8f
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // --- FILA DE CONTROLES: SHUFFLE - ANTERIOR - PLAY/PAUSA - SIGUIENTE - REPEAT ---
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Botón Aleatorio (Shuffle)
                        FilledTonalIconButton(
                            onClick = onShuffleToggle,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isShuffleEnabled)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    Color.Transparent
                            )
                        ) {
                            Text(
                                text = "🔀",
                                fontSize = 20.sp,
                                color = if (isShuffleEnabled)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.size(50.dp)
                        ) {
                            Text("⏮", style = MaterialTheme.typography.headlineMedium)
                        }

                        Button(
                            onClick = onTogglePlay,
                            modifier = Modifier.size(66.dp),
                            shape = RoundedCornerShape(33.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(50.dp)
                        ) {
                            Text("⏭", style = MaterialTheme.typography.headlineMedium)
                        }

                        val repeatIcon = when (repeatMode) {
                            Player.REPEAT_MODE_ONE -> "🔂"
                            else -> "🔁"
                        }
                        val isRepeatActive = repeatMode != Player.REPEAT_MODE_OFF

                        FilledTonalIconButton(
                            onClick = onRepeatToggle,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isRepeatActive)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    Color.Transparent
                            )
                        ) {
                            Text(
                                text = repeatIcon,
                                fontSize = 20.sp,
                                color = if (isRepeatActive)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Etiqueta informativa del estado actual de repetición/aleatorio
                    Text(
                        text = buildString {
                            append(if (isShuffleEnabled) "Aleatorio activado" else "Orden secuencial")
                            append(" • ")
                            append(
                                when (repeatMode) {
                                    Player.REPEAT_MODE_ONE -> "Repitiendo 1 canción"
                                    Player.REPEAT_MODE_ALL -> "Repitiendo toda la cola"
                                    else -> "Sin repetición"
                                }
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QueueSheetView(
    queueList: List<Song>,
    currentQueueIndex: Int,
    pendingYouTubeQueue: List<YouTubeSearchResult> = emptyList(),
    onSelectQueueIndex: (Int) -> Unit,
    onSelectPendingTrack: (Int) -> Unit,
    onMoveToNext: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentQueueIndex.coerceAtLeast(0)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 350.dp, max = 580.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cola de reproducción (${queueList.size + pendingYouTubeQueue.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (pendingYouTubeQueue.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Playlist YouTube (${pendingYouTubeQueue.size} en fila)",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // 1. CANCIONES CON AUDIO YA LISTO (EN REPRODUCCIÓN / PRECARGADAS)
            itemsIndexed(
                items = queueList,
                key = { index, song -> "ready_${song.id}_$index" }
            ) { index, itemSong ->
                val isCurrent = index == currentQueueIndex

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clickable { onSelectQueueIndex(index) },
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isCurrent)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isCurrent) "▶" else "${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isCurrent)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(28.dp)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = itemSong.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = itemSong.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isCurrent) {
                            TextButton(
                                onClick = { onMoveToNext(index) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("⏭ Sig.", style = MaterialTheme.typography.labelSmall)
                            }

                            IconButton(
                                onClick = { onRemoveItem(index) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Text("✕", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // 2. CANCIONES PENDIENTES DE LA PLAYLIST (SE EXTRAEN AL TOCARLAS O AL LLEGAR SU TURNO)
            if (pendingYouTubeQueue.isNotEmpty()) {
                item {
                    Text(
                        text = "Siguientes en la lista (toca para reproducir)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp)
                    )
                }

                itemsIndexed(
                    items = pendingYouTubeQueue,
                    key = { pIdx, pItem -> "pending_${pItem.url}_$pIdx" }
                ) { pIndex, pTrack ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable { onSelectPendingTrack(pIndex) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${queueList.size + pIndex + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.width(28.dp)
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pTrack.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${pTrack.uploader} • ${pTrack.durationText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Text(
                                text = "⏳ En cola",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioPermissionScreen(onPermissionGranted: () -> Unit) {
    var hasPermission by remember { mutableStateOf(false) }

    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        hasPermission = isGranted
        if (isGranted) onPermissionGranted()
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (hasPermission) {
            Text(text = "¡Permiso concedido!")
        } else {
            Text(text = "La app necesita acceso a tu música.")
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = { permissionLauncher.launch(permissionToRequest) }) {
                Text(text = "Conceder Permiso")
            }
        }
    }
}

@Composable
fun SongListScreen(
    songs: List<Song>,
    currentPlayingSongId: Long?,
    onSongSelected: (Song, List<Song>) -> Unit,
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit
) {
    // 0 = Música Local, 1 = YouTube
    var selectedTab by remember { mutableIntStateOf(0) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedSort by remember { mutableStateOf(SortOrder.TITLE_ASC) }
    var selectedScope by remember { mutableStateOf(SearchScope.ALL) }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val filteredSongs = remember(searchQuery, songs, selectedSort, selectedScope) {
        val base = if (searchQuery.isBlank()) {
            songs
        } else {
            songs.filter { song ->
                when (selectedScope) {
                    SearchScope.ALL -> song.title.contains(searchQuery, ignoreCase = true) ||
                            song.artist.contains(searchQuery, ignoreCase = true)
                    SearchScope.TITLE -> song.title.contains(searchQuery, ignoreCase = true)
                    SearchScope.ARTIST -> song.artist.contains(searchQuery, ignoreCase = true)
                }
            }
        }

        when (selectedSort) {
            SortOrder.TITLE_ASC -> base.sortedBy { it.title.lowercase() }
            SortOrder.TITLE_DESC -> base.sortedByDescending { it.title.lowercase() }
            SortOrder.ARTIST -> base.sortedBy { it.artist.lowercase() }
            SortOrder.RECENT -> base.sortedByDescending { it.id }
        }
    }

    var isDraggingScrollbar by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    val totalItems = filteredSongs.size
    val currentScrollFraction = if (isDraggingScrollbar) {
        dragFraction
    } else if (totalItems > 1) {
        (listState.firstVisibleItemIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val currentBubbleChar = remember(currentScrollFraction, filteredSongs, selectedSort) {
        if (filteredSongs.isEmpty()) ""
        else {
            val idx = (currentScrollFraction * (filteredSongs.size - 1)).roundToInt()
                .coerceIn(0, filteredSongs.lastIndex)
            val targetSong = filteredSongs[idx]
            val referenceText = if (selectedSort == SortOrder.ARTIST) targetSong.artist else targetSong.title
            val firstChar = referenceText.trim().firstOrNull()?.uppercaseChar() ?: '#'
            if (firstChar.isLetter()) firstChar.toString() else "#"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // --- PESTAÑAS SUPERIORES: LOCAL vs YOUTUBE ---
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("📁 Local (${songs.size})", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("🔴 YouTube", fontWeight = FontWeight.SemiBold) }
            )
        }

        if (selectedTab == 1) {
            // --- CONTENIDO DE LA PESTAÑA YOUTUBE ---
            YouTubeSearchTab(
                onPlayYouTubeWithQueue = onPlayYouTubeWithQueue,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue
            )
        } else {
            // --- CONTENIDO DE LA PESTAÑA MÚSICA LOCAL ---
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                placeholder = { Text("Buscar por ${selectedScope.label.lowercase()}...") },
                leadingIcon = { Text("🔍", fontSize = 16.sp, modifier = Modifier.padding(start = 6.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Text("✕", fontWeight = FontWeight.Bold)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )

            androidx.compose.animation.AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Buscar en:", style = MaterialTheme.typography.labelSmall)
                    SearchScope.entries.forEach { scope ->
                        FilterChip(
                            selected = selectedScope == scope,
                            onClick = { selectedScope = scope },
                            label = { Text(scope.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = { onShufflePlayAll(filteredSongs) },
                    label = { Text("🎲 Aleatorio (${filteredSongs.size})", fontWeight = FontWeight.SemiBold) }
                )

                SortOrder.entries.forEach { sortOption ->
                    FilterChip(
                        selected = selectedSort == sortOption,
                        onClick = {
                            selectedSort = sortOption
                            coroutineScope.launch { listState.scrollToItem(0) }
                        },
                        label = { Text(sortOption.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 28.dp,
                        top = 2.dp,
                        bottom = 94.dp
                    )
                ) {
                    itemsIndexed(
                        items = filteredSongs,
                        key = { index, song -> "${song.id}_$index" }
                    ) { _, song ->
                        val isCurrentlyPlaying = song.id == currentPlayingSongId
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { onSongSelected(song, filteredSongs) },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrentlyPlaying)
                                    MaterialTheme.colorScheme.secondaryContainer
                                else
                                    MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = song.albumArtUri,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    Text(if (isCurrentlyPlaying) "🔊" else "🎵", style = MaterialTheme.typography.titleMedium)
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (isCurrentlyPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isCurrentlyPlaying)
                                            MaterialTheme.colorScheme.primary
                                        else
                                            MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = song.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "Opciones de cola"
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                menuExpanded = false
                                                onPlayNext(song)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                menuExpanded = false
                                                onAddToQueue(song)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredSongs.size > 8) {
                    val thumbSizeDp = 42.dp
                    val density = LocalDensity.current
                    val thumbSizePx = with(density) { thumbSizeDp.toPx() }

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(top = 8.dp, bottom = 96.dp, end = 2.dp)
                            .width(26.dp)
                            .onGloballyPositioned { coordinates ->
                                trackHeightPx = coordinates.size.height.toFloat().coerceAtLeast(1f)
                            }
                            .pointerInput(filteredSongs.size) {
                                detectTapGestures { offset ->
                                    val fraction = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                                    dragFraction = fraction
                                    val targetIndex = (fraction * (filteredSongs.size - 1)).roundToInt()
                                        .coerceIn(0, filteredSongs.lastIndex)
                                    coroutineScope.launch {
                                        listState.scrollToItem(targetIndex)
                                    }
                                }
                            }
                            .pointerInput(filteredSongs.size) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset ->
                                        isDraggingScrollbar = true
                                        val fraction = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                                        dragFraction = fraction
                                        val targetIndex = (fraction * (filteredSongs.size - 1)).roundToInt()
                                            .coerceIn(0, filteredSongs.lastIndex)
                                        coroutineScope.launch {
                                            listState.scrollToItem(targetIndex)
                                        }
                                    },
                                    onVerticalDrag = { change, _ ->
                                        change.consume()
                                        val fraction = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                                        dragFraction = fraction
                                        val targetIndex = (fraction * (filteredSongs.size - 1)).roundToInt()
                                            .coerceIn(0, filteredSongs.lastIndex)
                                        coroutineScope.launch {
                                            listState.scrollToItem(targetIndex)
                                        }
                                    },
                                    onDragEnd = { isDraggingScrollbar = false },
                                    onDragCancel = { isDraggingScrollbar = false }
                                )
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f))
                        )

                        val maxOffsetPx = (trackHeightPx - thumbSizePx).coerceAtLeast(0f)
                        val thumbOffsetY = (currentScrollFraction * maxOffsetPx).roundToInt()

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                                .align(Alignment.TopCenter)
                                .width(if (isDraggingScrollbar) 12.dp else 8.dp)
                                .height(thumbSizeDp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isDraggingScrollbar)
                                        MaterialTheme.colorScheme.primary
                                    else
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                )
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isDraggingScrollbar && currentBubbleChar.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(84.dp)
                                .shadow(12.dp, CircleShape),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = currentBubbleChar,
                                    style = MaterialTheme.typography.displayMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun YouTubeSearchTab(
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var ytQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isExtractingStream by remember { mutableStateOf(false) }

    var searchResults by remember { mutableStateOf(emptyList<YouTubeSearchResult>()) }
    var foundArtist by remember { mutableStateOf<YouTubeArtistResult?>(null) }

    // Estados de navegación del Artista
    var viewingArtist by remember { mutableStateOf<YouTubeArtistResult?>(null) }
    var artistTracks by remember { mutableStateOf(emptyList<YouTubeSearchResult>()) }
    var artistAlbums by remember { mutableStateOf(emptyList<YouTubeAlbumResult>()) }
    var isLoadingArtistDetails by remember { mutableStateOf(false) }

    // Estados de navegación de un Álbum seleccionado
    var viewingAlbum by remember { mutableStateOf<YouTubeAlbumResult?>(null) }
    var albumTracks by remember { mutableStateOf(emptyList<YouTubeSearchResult>()) }
    var isLoadingAlbumTracks by remember { mutableStateOf(false) }

    val performSearchOrExtract: () -> Unit = {
        val cleanInput = ytQuery.trim()
        if (cleanInput.isNotEmpty() && !isSearching && !isExtractingStream) {
            viewingArtist = null
            viewingAlbum = null

            if (cleanInput.contains("list=")) {
                isExtractingStream = true
                Toast.makeText(context, "Importando playlist...", Toast.LENGTH_SHORT).show()
                coroutineScope.launch {
                    val playlistRes = YouTubeHelper.extractPlaylist(cleanInput)
                    if (playlistRes.isSuccess) {
                        val playlist = playlistRes.getOrThrow()
                        if (playlist.tracks.isNotEmpty()) {
                            val firstTrack = playlist.tracks.first()
                            val remainingTracks = playlist.tracks.drop(1)
                            val firstSongRes = YouTubeHelper.extractSongFromUrl(firstTrack.url, fetchRelated = false)
                            isExtractingStream = false
                            firstSongRes.onSuccess { (song, _) ->
                                Toast.makeText(context, "▶ Lista: ${playlist.title}", Toast.LENGTH_SHORT).show()
                                onPlayYouTubeWithQueue(song, remainingTracks)
                            }.onFailure { err ->
                                Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        } else {
                            isExtractingStream = false
                            Toast.makeText(context, "Playlist vacía", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        isExtractingStream = false
                        Toast.makeText(context, "Error importando playlist", Toast.LENGTH_LONG).show()
                    }
                }
            } else if (cleanInput.startsWith("http://") || cleanInput.startsWith("https://") || cleanInput.contains("youtu.be")) {
                isExtractingStream = true
                coroutineScope.launch {
                    val res = YouTubeHelper.extractSongFromUrl(cleanInput, fetchRelated = true)
                    isExtractingStream = false
                    res.onSuccess { (song, related) ->
                        onPlayYouTubeWithQueue(song, related)
                    }.onFailure { err ->
                        Toast.makeText(context, "Error con el link: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                isSearching = true
                coroutineScope.launch {
                    val res = YouTubeHelper.search(cleanInput)
                    isSearching = false
                    res.onSuccess { response ->
                        foundArtist = response.artist
                        searchResults = response.songs
                    }.onFailure { err ->
                        Toast.makeText(context, "Error buscando: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val extractAndAction: (YouTubeSearchResult, (Song) -> Unit) -> Unit = { item, action ->
        if (!isExtractingStream) {
            isExtractingStream = true
            Toast.makeText(context, "Cargando audio...", Toast.LENGTH_SHORT).show()
            coroutineScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = false)
                isExtractingStream = false
                res.onSuccess { (song, _) ->
                    action(song)
                }.onFailure { err ->
                    Toast.makeText(context, "Error al extraer: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val openArtistDiscography: (YouTubeArtistResult) -> Unit = { artist ->
        viewingArtist = artist
        viewingAlbum = null
        isLoadingArtistDetails = true
        artistTracks = emptyList()
        artistAlbums = emptyList()
        coroutineScope.launch {
            val res = YouTubeHelper.getArtistDetails(artist.name, artist.url)
            isLoadingArtistDetails = false
            res.onSuccess { details ->
                artistTracks = details.songs
                artistAlbums = details.albums
            }.onFailure { err ->
                Toast.makeText(context, "Error cargando artista: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val openAlbumView: (YouTubeAlbumResult) -> Unit = { album ->
        viewingAlbum = album
        isLoadingAlbumTracks = true
        albumTracks = emptyList()
        coroutineScope.launch {
            // Le pasamos fallbackArtist = album.artist
            val res = YouTubeHelper.extractPlaylist(album.url, fallbackArtist = album.artist)
            isLoadingAlbumTracks = false
            res.onSuccess { playlist ->
                albumTracks = playlist.tracks
            }.onFailure { err ->
                Toast.makeText(context, "Error abriendo álbum: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // ==========================================================
        // MODO 1: VISTA DE UN ÁLBUM O EP SELECCIONADO
        // ==========================================================
        if (viewingAlbum != null) {
            val currentAlbum = viewingAlbum!!

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { viewingAlbum = null }) {
                    Text("← Volver a ${viewingArtist?.name ?: "Artista"}", fontWeight = FontWeight.SemiBold)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(140.dp)
                                .shadow(8.dp, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = currentAlbum.thumbnailUrl,
                                contentDescription = currentAlbum.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = currentAlbum.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${currentAlbum.artist} • ${currentAlbum.trackCountText}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = {
                                if (albumTracks.isNotEmpty()) {
                                    val first = albumTracks.first()
                                    val rest = albumTracks.drop(1)
                                    isExtractingStream = true
                                    Toast.makeText(context, "Reproduciendo álbum...", Toast.LENGTH_SHORT).show()
                                    coroutineScope.launch {
                                        val res = YouTubeHelper.extractSongFromUrl(first.url, fetchRelated = false)
                                        isExtractingStream = false
                                        res.onSuccess { (song, _) ->
                                            onPlayYouTubeWithQueue(song, rest)
                                        }.onFailure { err ->
                                            Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                            enabled = albumTracks.isNotEmpty() && !isExtractingStream,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text("▶ Reproducir álbum completo", fontWeight = FontWeight.Bold)
                        }

                        if (isLoadingAlbumTracks) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = albumTracks,
                    key = { idx, item -> "alb_${item.url}_$idx" }
                ) { index, item ->
                    var menuExpanded by remember { mutableStateOf(false) }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .clickable(enabled = !isExtractingStream) {
                                isExtractingStream = true
                                Toast.makeText(context, "Cargando audio...", Toast.LENGTH_SHORT).show()
                                coroutineScope.launch {
                                    val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = false)
                                    isExtractingStream = false
                                    res.onSuccess { (song, _) ->
                                        val remainingFromHere = albumTracks.drop(index + 1)
                                        onPlayYouTubeWithQueue(song, remainingFromHere)
                                    }.onFailure { err ->
                                        Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(28.dp)
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.durationText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("⏭ Reproducir a continuación") },
                                        onClick = {
                                            menuExpanded = false
                                            extractAndAction(item, onPlayNext)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("➕ Agregar al final de la cola") },
                                        onClick = {
                                            menuExpanded = false
                                            extractAndAction(item, onAddToQueue)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // ==========================================================
        // MODO 2: PERFIL DEL ARTISTA (DISCOGRAFÍA + ÁLBUMES + TEMAS)
        // ==========================================================
        else if (viewingArtist != null) {
            val currentArtist = viewingArtist!!

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { viewingArtist = null }) {
                    Text("← Volver a la búsqueda", fontWeight = FontWeight.SemiBold)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(108.dp)
                                .shadow(8.dp, CircleShape)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = currentArtist.thumbnailUrl,
                                contentDescription = currentArtist.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = currentArtist.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        ) {
                            Text(
                                text = "✓ Artista oficial • YouTube Music",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                        ) {
                            Button(
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val first = artistTracks.first()
                                        val rest = artistTracks.drop(1)
                                        isExtractingStream = true
                                        Toast.makeText(context, "Reproduciendo canciones...", Toast.LENGTH_SHORT).show()
                                        coroutineScope.launch {
                                            val res = YouTubeHelper.extractSongFromUrl(first.url, fetchRelated = false)
                                            isExtractingStream = false
                                            res.onSuccess { (song, _) ->
                                                onPlayYouTubeWithQueue(song, rest)
                                            }.onFailure { err ->
                                                Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Text("▶ Reproducir populares", fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val shuffled = artistTracks.shuffled()
                                        val first = shuffled.first()
                                        val rest = shuffled.drop(1)
                                        isExtractingStream = true
                                        Toast.makeText(context, "🔀 Modo aleatorio...", Toast.LENGTH_SHORT).show()
                                        coroutineScope.launch {
                                            val res = YouTubeHelper.extractSongFromUrl(first.url, fetchRelated = false)
                                            isExtractingStream = false
                                            res.onSuccess { (song, _) ->
                                                onPlayYouTubeWithQueue(song, rest)
                                            }.onFailure { err ->
                                                Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            ) {
                                Text("🔀 Aleatorio", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (isLoadingArtistDetails) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }

                // --- SECCIÓN: ÁLBUMES Y EPS (CARRUSEL HORIZONTAL) ---
                if (artistAlbums.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
                            Text(
                                text = "Álbumes y EPs",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artistAlbums) { album ->
                                    Card(
                                        modifier = Modifier
                                            .width(135.dp)
                                            .clickable { openAlbumView(album) },
                                        shape = RoundedCornerShape(12.dp),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(119.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = album.thumbnailUrl,
                                                    contentDescription = album.title,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            Text(
                                                text = album.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = album.trackCountText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // --- SECCIÓN: CANCIONES POPULARES (LISTA VERTICAL) ---
                if (artistTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = "Canciones populares",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }

                    itemsIndexed(
                        items = artistTracks,
                        key = { idx, item -> "art_${item.url}_$idx" }
                    ) { index, item ->
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp)
                                .clickable(enabled = !isExtractingStream) {
                                    isExtractingStream = true
                                    Toast.makeText(context, "Cargando audio...", Toast.LENGTH_SHORT).show()
                                    coroutineScope.launch {
                                        val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = true)
                                        isExtractingStream = false
                                        res.onSuccess { (song, related) ->
                                            onPlayYouTubeWithQueue(song, related)
                                        }.onFailure { err ->
                                            Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(24.dp)
                                )

                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.durationText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onPlayNext)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onAddToQueue)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // ==========================================================
        // MODO 3: BUSCADOR GENERAL (CON TARJETA DE ARTISTA ARRIBA)
        // ==========================================================
        else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = ytQuery,
                    onValueChange = { ytQuery = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Canción, artista o playlist...") },
                    leadingIcon = { Text("🔴", fontSize = 15.sp, modifier = Modifier.padding(start = 6.dp)) },
                    trailingIcon = {
                        if (ytQuery.isNotEmpty()) {
                            IconButton(onClick = { ytQuery = "" }) {
                                Text("✕", fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = performSearchOrExtract,
                    enabled = ytQuery.isNotBlank() && !isSearching && !isExtractingStream,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text("Buscar")
                }
            }

            if (isSearching || isExtractingStream) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (searchResults.isEmpty() && foundArtist == null && !isSearching) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Busca un artista, grupo, canción o pega un enlace de YouTube Music.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 94.dp)
                ) {
                    if (foundArtist != null) {
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .clickable { openArtistDiscography(foundArtist!!) },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = foundArtist!!.thumbnailUrl,
                                            contentDescription = foundArtist!!.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = foundArtist!!.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Artista oficial • Toca para ver discografía",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Text(
                                        text = "➔",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Canciones",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp)
                            )
                        }
                    }

                    itemsIndexed(
                        items = searchResults,
                        key = { idx, item -> "${item.url}_$idx" }
                    ) { _, item ->
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable(enabled = !isExtractingStream) {
                                    isExtractingStream = true
                                    Toast.makeText(context, "Iniciando radio de YouTube...", Toast.LENGTH_SHORT).show()
                                    coroutineScope.launch {
                                        val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = true)
                                        isExtractingStream = false
                                        res.onSuccess { (song, related) ->
                                            onPlayYouTubeWithQueue(song, related)
                                        }.onFailure { err ->
                                            Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(84.dp)
                                        .height(50.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    if (item.durationText.isNotEmpty()) {
                                        Surface(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(3.dp),
                                            color = Color.Black.copy(alpha = 0.75f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = item.durationText,
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.uploader,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onPlayNext)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onAddToQueue)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}



fun formatTimeMs(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}
```

## File: app/src/main/AndroidManifest.xml
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
    <uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
    <uses-permission android:name="android.permission.INTERNET" />
    <application
        android:allowBackup="true"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.Musiczui">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:label="@string/app_name"
            android:theme="@style/Theme.Musiczui"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service
            android:name=".PlaybackService"
            android:foregroundServiceType="mediaPlayback"
            android:exported="true">
            <intent-filter>
                <action android:name="androidx.media3.session.MediaSessionService" />
            </intent-filter>
        </service>
    </application>

</manifest>
```

## File: app/build.gradle.kts
```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.musiczui"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.musiczui"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // --- OPTIMIZACIÓN NDK: Fuerza C++ en modo Release aún en pruebas Debug ---
        externalNativeBuild {
            cmake {
                arguments += listOf("-DCMAKE_BUILD_TYPE=Release")
                cppFlags += listOf("-O3", "-ftree-vectorize")
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    flavorDimensions += "distribution"

    productFlavors {
        create("playStore") {
            dimension = "distribution"
            // Paquete final: com.example.musiczui.store
            applicationIdSuffix = ".store"
            versionNameSuffix = "-store"
        }
        create("github") {
            dimension = "distribution"
            // Paquete final: com.example.musiczui.full
            applicationIdSuffix = ".full"
            versionNameSuffix = "-full"
        }
    }
}


dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-session:1.2.1")
    // Carga fluida de imágenes para Jetpack Compose
    implementation("io.coil-kt:coil-compose:2.6.0")

    // Extracción de paleta de colores desde carátulas
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    "playStoreImplementation"("com.google.android.gms:play-services-ads:23.0.0")

    // --- SOLO PARA VERSIÓN GITHUB (Extractor de YouTube) ---
    "githubImplementation"("com.github.TeamNewPipe:NewPipeExtractor:dev-SNAPSHOT")

}
```
