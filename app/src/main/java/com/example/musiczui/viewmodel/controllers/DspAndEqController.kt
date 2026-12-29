package com.example.musiczui.viewmodel.controllers

import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.session.MediaController
import com.example.musiczui.PlaybackService
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.DspSettings
import com.example.musiczui.data.RouteDspProfile
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.util.SpatialToastManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

@Stable
class DspAndEqController(
    private val scope: CoroutineScope,
    private val settingsDataStore: SettingsDataStore,
    private val mediaControllerProvider: () -> MediaController?,
    private val isAbLoopActiveProvider: () -> Boolean
) {
    private var syncSpeedJob: Job? = null
    private var persistDspJob: Job? = null
    private var hasInitializedOutputRoute = false

    // Efectos DSP nativos (RubberBand / Freeverb)
    var speed by mutableFloatStateOf(1f)
        private set

    var pitchSemiTones by mutableFloatStateOf(0f)
        private set

    var reverbWet by mutableFloatStateOf(0f)
        private set

    var isVinylLinked by mutableStateOf(false)
        private set

    var isFormantPreserved by mutableStateOf(false)
        private set

    var transientMode by mutableIntStateOf(1) // 0: Crisp (Short Window), 1: Balanced, 2: Smooth
        private set

    var reverbRoomSize by mutableFloatStateOf(0.55f)
        private set

    var reverbLowCutHz by mutableFloatStateOf(150f)
        private set

    var reverbHighCutHz by mutableFloatStateOf(6500f)
        private set

    var reverbPreDelayMs by mutableFloatStateOf(18f)
        private set

    var spatialMode by mutableIntStateOf(0) // 0: Off, 1: Estudio, 2: Sala 3D, 3: HRTF, 4: 8D Orbital
        private set

    var spatialIntensity by mutableFloatStateOf(0.65f)
        private set

    var normalizationEnabled by mutableStateOf(true)
        private set

    var crossfadeSeconds by mutableIntStateOf(0)
        private set

    var autoRouteProfilesEnabled by mutableStateOf(false)
        private set

    var currentOutputRoute by mutableStateOf(PlaybackService.outputRouteFlow.value)
        private set

    val customDspPresets = mutableStateListOf<CustomDspPreset>()

    // --- ESTADOS DEL ECUALIZADOR NATIVO ---
    var isEqEnabled by mutableStateOf(false)
        private set

    var eqBandFrequencies = mutableStateListOf<Int>() // Frecuencias en Hz (ej: 60, 230, 910, 3600, 14000)
    var eqBandLevels = mutableStateListOf<Int>()      // Niveles en mB (-1500 a 1500)
    var eqMinLevel by mutableIntStateOf(-1500)
    var eqMaxLevel by mutableIntStateOf(1500)

    var bassBoostStrength by mutableFloatStateOf(0f)  // 0.0 a 1.0 (0% a 100%)
        private set

    var eqPresets = mutableStateListOf<String>()
        private set

    var preAmpGainDb by mutableFloatStateOf(0f)
        private set

    fun start() {
        loadSavedDspSettings()
        scope.launch {
            delay(500L)
            syncEqualizerFromHardware()
        }
    }

    private fun loadSavedDspSettings() {
        scope.launch {
            val saved = settingsDataStore.dspSettingsFlow.first()
            speed = saved.speed
            pitchSemiTones = saved.pitchSemiTones
            reverbWet = saved.reverbWet
            isVinylLinked = saved.isVinylLinked
            isFormantPreserved = saved.isFormantPreserved
            transientMode = saved.transientMode
            reverbRoomSize = saved.reverbRoomSize
            reverbLowCutHz = saved.reverbLowCutHz
            reverbHighCutHz = saved.reverbHighCutHz
            reverbPreDelayMs = saved.reverbPreDelayMs
            spatialMode = saved.spatialMode
            spatialIntensity = saved.spatialIntensity
            normalizationEnabled = saved.normalizationEnabled

            val savedPreamp = settingsDataStore.preAmpGainFlow.first()
            preAmpGainDb = savedPreamp

            crossfadeSeconds = settingsDataStore.crossfadeSecondsFlow.first()
            PlaybackService.setCrossfadeSeconds(crossfadeSeconds)

            autoRouteProfilesEnabled = settingsDataStore.autoRouteProfilesFlow.first()
            customDspPresets.clear()
            customDspPresets.addAll(settingsDataStore.getCustomDspPresetsSync())

            PlaybackService.isAbLoopActiveProvider = isAbLoopActiveProvider
            applyCurrentDspToHardware()
            PlaybackService.preAmpProcessor?.setGain(savedPreamp)
            PlaybackService.preAmpProcessor?.setNormalizationEnabled(normalizationEnabled)

            scope.launch {
                PlaybackService.outputRouteFlow.collect { newRoute ->
                    val prevRoute = currentOutputRoute
                    if (!hasInitializedOutputRoute) {
                        hasInitializedOutputRoute = true
                        currentOutputRoute = newRoute
                        return@collect
                    }
                    if (newRoute == prevRoute) return@collect
                    if (autoRouteProfilesEnabled) {
                        settingsDataStore.saveRouteProfileSync(prevRoute, buildCurrentRouteProfile())
                        currentOutputRoute = newRoute
                        val targetProfile = settingsDataStore.getRouteProfileSync(newRoute)
                        if (targetProfile != null) {
                            applyRouteProfile(targetProfile)
                            SpatialToastManager.show("Perfil DSP cambiado a ${newRoute.label}")
                        } else {
                            settingsDataStore.saveRouteProfileSync(newRoute, buildCurrentRouteProfile())
                            SpatialToastManager.show("Perfil ${newRoute.label} inicializado")
                        }
                    } else {
                        currentOutputRoute = newRoute
                    }
                }
            }
        }
    }

    private fun persistDspSettings() {
        persistDspJob?.cancel()
        persistDspJob = scope.launch {
            delay(250L)
            settingsDataStore.saveDspSettings(
                speed = speed,
                pitch = pitchSemiTones,
                reverb = reverbWet,
                vinyl = isVinylLinked,
                formant = isFormantPreserved,
                transientMode = transientMode,
                reverbRoomSize = reverbRoomSize,
                reverbLowCutHz = reverbLowCutHz,
                reverbHighCutHz = reverbHighCutHz,
                reverbPreDelayMs = reverbPreDelayMs,
                spatialMode = spatialMode,
                spatialIntensity = spatialIntensity,
                normalizationEnabled = normalizationEnabled
            )
            if (autoRouteProfilesEnabled) {
                settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            }
        }
    }

    fun buildCurrentDspSettings(): DspSettings = DspSettings(
        speed = speed,
        pitchSemiTones = pitchSemiTones,
        reverbWet = reverbWet,
        isVinylLinked = isVinylLinked,
        isFormantPreserved = isFormantPreserved,
        transientMode = transientMode,
        reverbRoomSize = reverbRoomSize,
        reverbLowCutHz = reverbLowCutHz,
        reverbHighCutHz = reverbHighCutHz,
        reverbPreDelayMs = reverbPreDelayMs,
        spatialMode = spatialMode,
        spatialIntensity = spatialIntensity,
        normalizationEnabled = normalizationEnabled
    )

    private fun buildCurrentRouteProfile(): RouteDspProfile = RouteDspProfile(
        dsp = buildCurrentDspSettings(),
        preAmpGainDb = preAmpGainDb,
        eqEnabled = isEqEnabled,
        eqBands = eqBandLevels.toList(),
        bassBoost = bassBoostStrength
    )

    private fun applyDspSnapshot(dsp: DspSettings, newPreAmpGainDb: Float) {
        speed = dsp.speed
        pitchSemiTones = dsp.pitchSemiTones
        reverbWet = dsp.reverbWet
        isVinylLinked = dsp.isVinylLinked
        isFormantPreserved = dsp.isFormantPreserved
        transientMode = dsp.transientMode
        reverbRoomSize = dsp.reverbRoomSize
        reverbLowCutHz = dsp.reverbLowCutHz
        reverbHighCutHz = dsp.reverbHighCutHz
        reverbPreDelayMs = dsp.reverbPreDelayMs
        spatialMode = dsp.spatialMode
        spatialIntensity = dsp.spatialIntensity
        normalizationEnabled = dsp.normalizationEnabled
        preAmpGainDb = newPreAmpGainDb
        applyCurrentDspToHardware()
        scope.launch {
            settingsDataStore.savePreAmpGain(newPreAmpGainDb)
        }
    }

    private fun applyRouteProfile(profile: RouteDspProfile) {
        applyDspSnapshot(profile.dsp, profile.preAmpGainDb)
        isEqEnabled = profile.eqEnabled
        bassBoostStrength = profile.bassBoost
        try {
            val eq = PlaybackService.equalizer
            if (eq != null && profile.eqBands.size == eq.numberOfBands.toInt()) {
                eqBandLevels.clear()
                for (i in profile.eqBands.indices) {
                    val lvl = profile.eqBands[i]
                    eqBandLevels.add(lvl)
                    eq.setBandLevel(i.toShort(), lvl.toShort())
                }
            }
            eq?.enabled = profile.eqEnabled
            PlaybackService.bassBoost?.apply {
                setStrength((profile.bassBoost * 1000f).toInt().coerceIn(0, 1000).toShort())
                enabled = profile.eqEnabled && profile.bassBoost > 0f
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al aplicar perfil EQ de salida", e)
        }
        persistEqSettings()
        persistDspSettings()
    }

    fun updatePreAmpGain(newGainDb: Float) {
        preAmpGainDb = newGainDb
        PlaybackService.preAmpProcessor?.setGain(newGainDb)
        scope.launch {
            settingsDataStore.savePreAmpGain(newGainDb)
            if (autoRouteProfilesEnabled) {
                settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            }
        }
    }

    fun toggleNormalization() {
        normalizationEnabled = !normalizationEnabled
        PlaybackService.preAmpProcessor?.setNormalizationEnabled(normalizationEnabled)
        persistDspSettings()
    }

    fun updateCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 8)
        crossfadeSeconds = clamped
        PlaybackService.setCrossfadeSeconds(clamped)
        scope.launch {
            settingsDataStore.saveCrossfadeSeconds(clamped)
        }
    }

    fun toggleAutoRouteProfiles() {
        val next = !autoRouteProfilesEnabled
        autoRouteProfilesEnabled = next
        if (next) {
            settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            SpatialToastManager.show("Perfil automático activo para ${currentOutputRoute.label}")
        }
        scope.launch {
            settingsDataStore.saveAutoRouteProfiles(next)
        }
    }

    fun saveCustomDspPreset(rawName: String) {
        val name = rawName.trim().take(28)
        if (name.isBlank()) return
        val preset = CustomDspPreset(
            id = UUID.randomUUID().toString(),
            name = name,
            dsp = buildCurrentDspSettings(),
            preAmpGainDb = preAmpGainDb
        )
        customDspPresets.add(0, preset)
        while (customDspPresets.size > 16) {
            customDspPresets.removeAt(customDspPresets.lastIndex)
        }
        settingsDataStore.saveCustomDspPresetsSync(customDspPresets.toList())
        SpatialToastManager.show("Preset \"$name\" guardado")
    }

    fun applyCustomDspPreset(preset: CustomDspPreset) {
        applyDspSnapshot(preset.dsp, preset.preAmpGainDb)
        persistDspSettings()
        SpatialToastManager.show("Preset \"${preset.name}\" aplicado")
    }

    fun deleteCustomDspPreset(presetId: String) {
        customDspPresets.removeAll { it.id == presetId }
        settingsDataStore.saveCustomDspPresetsSync(customDspPresets.toList())
    }

    fun syncEqualizerFromHardware() {
        val eq = PlaybackService.equalizer ?: return
        val bb = PlaybackService.bassBoost

        scope.launch {
            try {
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                if (range.size >= 2) {
                    eqMinLevel = range[0].toInt()
                    eqMaxLevel = range[1].toInt()
                }

                // Carga frecuencias si aún no están inicializadas
                if (eqBandFrequencies.isEmpty()) {
                    for (i in 0 until numBands) {
                        eqBandFrequencies.add(eq.getCenterFreq(i.toShort()) / 1000)
                        eqBandLevels.add(eq.getBandLevel(i.toShort()).toInt())
                    }

                    // Presets nativos (Rock, Pop, Jazz, etc.)
                    val presetCount = eq.numberOfPresets.toInt()
                    eqPresets.clear()
                    for (p in 0 until presetCount) {
                        eqPresets.add(eq.getPresetName(p.toShort()))
                    }
                }

                // Carga valores guardados en DataStore si existen
                val savedEnabled = settingsDataStore.eqEnabledFlow.first()
                val savedBands = settingsDataStore.eqBandsFlow.first()
                val savedBass = settingsDataStore.bassBoostFlow.first()

                isEqEnabled = savedEnabled
                eq.enabled = savedEnabled

                if (savedBands.size == numBands) {
                    for (i in 0 until numBands) {
                        eqBandLevels[i] = savedBands[i]
                        eq.setBandLevel(i.toShort(), savedBands[i].toShort())
                    }
                }

                bassBoostStrength = savedBass
                bb?.enabled = savedEnabled && savedBass > 0f
                bb?.setStrength((savedBass * 1000f).toInt().coerceIn(0, 1000).toShort())
            } catch (e: Exception) {
                Log.e("Musiczui", "Error sincronizando Equalizer nativo", e)
            }
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        isEqEnabled = enabled
        try {
            PlaybackService.equalizer?.enabled = enabled
            PlaybackService.bassBoost?.enabled = enabled && bassBoostStrength > 0f
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al alternar Equalizer/BassBoost nativo", e)
        }
        persistEqSettings()
    }

    fun setBandLevel(bandIndex: Int, level: Int) {
        if (bandIndex in eqBandLevels.indices) {
            eqBandLevels[bandIndex] = level
            try {
                PlaybackService.equalizer?.setBandLevel(bandIndex.toShort(), level.toShort())
            } catch (e: Exception) {
                Log.w("Musiczui", "Fallo al ajustar banda $bandIndex del Equalizer", e)
            }
            persistEqSettings()
        }
    }

    fun setBassBoost(strength: Float) {
        bassBoostStrength = strength
        try {
            PlaybackService.bassBoost?.apply {
                enabled = isEqEnabled && strength > 0f
                setStrength((strength * 1000f).toInt().coerceIn(0, 1000).toShort())
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al ajustar BassBoost nativo", e)
        }
        persistEqSettings()
    }

    fun applyEqPreset(presetIndex: Int) {
        val eq = PlaybackService.equalizer ?: return
        try {
            if (presetIndex in 0 until eq.numberOfPresets.toInt()) {
                eq.usePreset(presetIndex.toShort())
                for (i in 0 until eq.numberOfBands.toInt()) {
                    if (i in eqBandLevels.indices) {
                        eqBandLevels[i] = eq.getBandLevel(i.toShort()).toInt()
                    }
                }
                persistEqSettings()
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al aplicar preset $presetIndex del Equalizer", e)
        }
    }

    private fun persistEqSettings() {
        scope.launch {
            settingsDataStore.saveEqSettings(
                enabled = isEqEnabled,
                bands = eqBandLevels.toList(),
                bassBoost = bassBoostStrength
            )
            if (autoRouteProfilesEnabled) {
                settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            }
        }
    }

    // --- ACCIONES DSP ---

    private fun syncPlaybackSpeedToAudioEngine(
        targetSpeed: Float,
        immediateControllerSync: Boolean = false
    ) {
        val clamped = targetSpeed.coerceIn(0.25f, 4.0f)
        // Aplica el tempo directo en RubberBand junto al pitch para cambios instantáneos y sin pausas
        PlaybackService.rubberBandProcessor?.setTempo(clamped)
        val controller = mediaControllerProvider() ?: return
        syncSpeedJob?.cancel()
        if (abs(controller.playbackParameters.speed - clamped) <= 0.001f) {
            return
        }
        if (immediateControllerSync) {
            controller.setPlaybackSpeed(clamped)
        } else {
            syncSpeedJob = scope.launch {
                delay(90L)
                mediaControllerProvider()?.let { live ->
                    val latest = speed.coerceIn(0.25f, 4.0f)
                    if (abs(live.playbackParameters.speed - latest) > 0.001f) {
                        live.setPlaybackSpeed(latest)
                    }
                }
            }
        }
    }

    fun applyCurrentDspToHardware() {
        PlaybackService.rubberBandProcessor?.let { dsp ->
            dsp.setVinylLinked(isVinylLinked)
            dsp.setPitchSemiTones(pitchSemiTones)
            dsp.setFormantPreserved(isFormantPreserved)
            dsp.setTransientMode(transientMode)
            dsp.updateReverbAdvanced(
                roomSize = reverbRoomSize,
                damp = 0.25f,
                wet = reverbWet,
                lowCutHz = reverbLowCutHz,
                highCutHz = reverbHighCutHz,
                preDelayMs = reverbPreDelayMs
            )
            dsp.updateSpatial3D(spatialMode, spatialIntensity)
        }
        syncPlaybackSpeedToAudioEngine(speed, immediateControllerSync = true)
        PlaybackService.preAmpProcessor?.apply {
            setGain(preAmpGainDb)
            setNormalizationEnabled(normalizationEnabled)
        }
    }

    fun updateTransientMode(mode: Int) {
        transientMode = mode
        PlaybackService.rubberBandProcessor?.setTransientMode(mode)
        persistDspSettings()
    }

    fun updateSpeed(newSpeed: Float) {
        speed = newSpeed
        if (isVinylLinked) {
            pitchSemiTones = (12.0 * log2(newSpeed.toDouble())).toFloat()
            PlaybackService.rubberBandProcessor?.setPitchSemiTones(pitchSemiTones)
        }
        syncPlaybackSpeedToAudioEngine(newSpeed)
        persistDspSettings()
    }

    fun updatePitch(newPitch: Float) {
        pitchSemiTones = newPitch
        if (isVinylLinked) {
            speed = (2.0.pow(newPitch.toDouble() / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            syncPlaybackSpeedToAudioEngine(speed)
        }
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        persistDspSettings()
    }

    fun updateReverb(newReverb: Float) {
        updateReverbAdvanced(
            wet = newReverb,
            roomSize = reverbRoomSize,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs
        )
    }

    fun updateReverbAdvanced(
        wet: Float = reverbWet,
        roomSize: Float = reverbRoomSize,
        lowCutHz: Float = reverbLowCutHz,
        highCutHz: Float = reverbHighCutHz,
        preDelayMs: Float = reverbPreDelayMs
    ) {
        reverbWet = wet.coerceIn(0f, 1f)
        reverbRoomSize = roomSize.coerceIn(0.15f, 0.92f)
        reverbLowCutHz = lowCutHz.coerceIn(20f, 500f)
        reverbHighCutHz = highCutHz.coerceIn(1500f, 16000f)
        reverbPreDelayMs = preDelayMs.coerceIn(0f, 80f)
        PlaybackService.rubberBandProcessor?.updateReverbAdvanced(
            roomSize = reverbRoomSize,
            damp = 0.25f,
            wet = reverbWet,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs
        )
        persistDspSettings()
    }

    fun applyReverbPreset(
        roomSize: Float,
        lowCutHz: Float,
        highCutHz: Float,
        preDelayMs: Float,
        wet: Float = reverbWet.takeIf { it > 0.05f } ?: 0.35f
    ) {
        updateReverbAdvanced(
            wet = wet,
            roomSize = roomSize,
            lowCutHz = lowCutHz,
            highCutHz = highCutHz,
            preDelayMs = preDelayMs
        )
    }

    fun updateSpatialMode(mode: Int) {
        spatialMode = mode.coerceIn(0, 4)
        PlaybackService.rubberBandProcessor?.updateSpatial3D(spatialMode, spatialIntensity)
        persistDspSettings()
    }

    fun updateSpatialIntensity(intensity: Float) {
        spatialIntensity = intensity.coerceIn(0f, 1f)
        PlaybackService.rubberBandProcessor?.updateSpatial3D(spatialMode, spatialIntensity)
        persistDspSettings()
    }

    fun toggleVinylLinked() {
        isVinylLinked = !isVinylLinked
        PlaybackService.rubberBandProcessor?.setVinylLinked(isVinylLinked)
        persistDspSettings()
    }

    fun toggleFormant() {
        isFormantPreserved = !isFormantPreserved
        PlaybackService.rubberBandProcessor?.setFormantPreserved(isFormantPreserved)
        persistDspSettings()
    }

    fun applyPreset(newSpeed: Float, newPitch: Float, newReverb: Float) {
        speed = newSpeed
        pitchSemiTones = newPitch
        reverbWet = newReverb
        isVinylLinked = false
        PlaybackService.rubberBandProcessor?.setVinylLinked(false)
        syncPlaybackSpeedToAudioEngine(newSpeed, immediateControllerSync = true)
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        PlaybackService.rubberBandProcessor?.updateReverbAdvanced(
            roomSize = reverbRoomSize,
            damp = 0.25f,
            wet = newReverb,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs
        )
        persistDspSettings()
    }

    fun mergeAndRestoreFromBackup(
        customPresets: List<CustomDspPreset>,
        dsp: DspSettings?,
        preAmpGainDb: Float?,
        crossfadeSeconds: Int?,
        autoRouteProfilesEnabled: Boolean?,
        eqEnabled: Boolean?,
        eqBands: List<Int>?,
        bassBoost: Float?
    ): Int {
        // Fusionar presets personalizados
        val presetIds = customDspPresets.map { it.id }.toHashSet()
        var mergedPresets = 0
        for (cp in customPresets) {
            if (cp.id !in presetIds) {
                customDspPresets.add(cp)
                presetIds.add(cp.id)
                mergedPresets++
            }
        }
        if (mergedPresets > 0) {
            settingsDataStore.saveCustomDspPresetsSync(customDspPresets.toList())
        }

        dsp?.let { snapshot ->
            applyDspSnapshot(snapshot, preAmpGainDb ?: this.preAmpGainDb)
            persistDspSettings()
        }
        crossfadeSeconds?.let { updateCrossfadeSeconds(it) }
        autoRouteProfilesEnabled?.let { enabled ->
            this.autoRouteProfilesEnabled = enabled
            scope.launch { settingsDataStore.saveAutoRouteProfiles(enabled) }
        }
        if (eqEnabled != null && eqBands != null && bassBoost != null) {
            isEqEnabled = eqEnabled
            bassBoostStrength = bassBoost
            if (eqBands.size == eqBandLevels.size && eqBands.isNotEmpty()) {
                eqBandLevels.clear()
                eqBandLevels.addAll(eqBands)
            }
            persistEqSettings()
        }
        return mergedPresets
    }
}
