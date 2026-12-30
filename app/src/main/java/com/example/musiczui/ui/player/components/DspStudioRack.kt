package com.example.musiczui.ui.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musiczui.viewmodel.controllers.DspAndEqController
import com.example.musiczui.viewmodel.controllers.PlaybackController

@Composable
fun DspStudioRack(
    dsp: DspAndEqController,
    playback: PlaybackController,
    liveNormDbProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DspRouteAndPresetsCard(dsp = dsp)
        DspPitchAndTempoSection(dsp = dsp)
        DspSpatialAndReverbSection(dsp = dsp)
        DspPreAmpAndCrossfadeSection(
            dsp = dsp,
            liveNormDbProvider = liveNormDbProvider
        )
        DspLooperSection(playback = playback)
    }
}

@Composable
private fun DspLooperSection(playback: PlaybackController) {
    LooperBar(
        loopA = playback.loopA,
        loopB = playback.loopB,
        isLoopActive = playback.isLoopActive,
        onSetLoopA = playback::setLoopA,
        onSetLoopB = playback::setLoopB,
        onToggleLoop = playback::toggleLoop,
        onClearLoop = playback::clearLoop
    )
}
