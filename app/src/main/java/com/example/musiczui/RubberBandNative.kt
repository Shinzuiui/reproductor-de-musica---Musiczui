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
    external fun setTransientsOption(handle: Long, mode: Int)
    external fun setFormantPreserved(handle: Long, preserved: Boolean)
    external fun setReverbParams(handle: Long, roomSize: Float, damp: Float, wet: Float)
    external fun setReverbAdvancedParams(
        handle: Long,
        roomSize: Float,
        damp: Float,
        wet: Float,
        lowCutHz: Float,
        highCutHz: Float,
        preDelayMs: Float,
        width: Float
    )
    external fun setSpatialParams(handle: Long, mode: Int, intensity: Float)
    external fun processStretcherInput(
        handle: Long,
        buffer: ByteBuffer,
        positionBytes: Int,
        inputIsFloat: Boolean,
        numFrames: Int
    )
    external fun processVinylToFloat(
        handle: Long,
        inBuffer: ByteBuffer,
        inPositionBytes: Int,
        inputIsFloat: Boolean,
        outBuffer: ByteBuffer,
        maxOutFrames: Int,
        numFrames: Int
    ): Int
    external fun processBypassOrEffectsToFloat(
        handle: Long,
        inBuffer: ByteBuffer,
        inPositionBytes: Int,
        inputIsFloat: Boolean,
        outBuffer: ByteBuffer,
        numFrames: Int
    )
    external fun available(handle: Long): Int
    external fun retrieveDirectFloat(handle: Long, buffer: ByteBuffer, maxFrames: Int): Int
    external fun finishStream(handle: Long)
    external fun transitionToBypass(handle: Long)
    external fun reset(handle: Long)
}
