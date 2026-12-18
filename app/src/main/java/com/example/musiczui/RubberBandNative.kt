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
    external fun processDirect(handle: Long, buffer: ByteBuffer, positionBytes: Int, numFrames: Int)
    external fun processDirectFloat(handle: Long, buffer: ByteBuffer, positionBytes: Int, numFrames: Int)
    external fun available(handle: Long): Int
    external fun retrieveDirect(handle: Long, buffer: ByteBuffer, maxFrames: Int): Int
    external fun retrieveDirectFloat(handle: Long, buffer: ByteBuffer, maxFrames: Int): Int
    external fun reset(handle: Long)
    external fun transitionToBypass(handle: Long)
    external fun finishStream(handle: Long)
    external fun processReverbOnlyDirect(
        handle: Long,
        inBuffer: ByteBuffer,
        inPositionBytes: Int,
        outBuffer: ByteBuffer,
        numFrames: Int
    )
    external fun setReverbParams(handle: Long, roomSize: Float, damp: Float, wet: Float)
    external fun setFormantPreserved(handle: Long, preserved: Boolean)
}
