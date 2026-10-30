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