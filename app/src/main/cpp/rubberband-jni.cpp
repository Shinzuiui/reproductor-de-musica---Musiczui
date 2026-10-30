//
// Created by Edgar on 11-10-2026.
//
#include <jni.h>
#include <vector>
#include <cmath>
#include <algorithm>
#include "rubberband/RubberBandStretcher.h"
#include "Freeverb.hpp"

static Freeverb g_reverb;

using namespace RubberBand;

static constexpr size_t kPreallocatedFrames = 8192;

struct RubberBandContext {
    RubberBandStretcher *stretcher = nullptr;
    size_t channels = 2;
    std::vector<std::vector<float>> inChannels;
    std::vector<float*> inPointers;
    std::vector<std::vector<float>> outChannels;
    std::vector<float*> outPointers;
};

// Limitador suave de rodilla (Soft-Knee Limiter)
inline float softClip(float x) {
    constexpr float threshold = 0.90f;
    constexpr float knee = 1.0f - threshold;
    if (x > threshold) {
        return threshold + knee * std::tanh((x - threshold) / knee);
    } else if (x < -threshold) {
        return -threshold - knee * std::tanh((-x - threshold) / knee);
    }
    return x;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_musiczui_RubberBandNative_createInstance(
        JNIEnv *env, jobject /* this */, jint sampleRate, jint channels) {
    RubberBandContext *ctx = new RubberBandContext();
    ctx->channels = static_cast<size_t>(channels);
    ctx->inChannels.resize(ctx->channels);
    ctx->inPointers.resize(ctx->channels);
    ctx->outChannels.resize(ctx->channels);
    ctx->outPointers.resize(ctx->channels);

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inChannels[c].resize(kPreallocatedFrames, 0.0f);
        ctx->outChannels[c].resize(kPreallocatedFrames, 0.0f);
    }

    int options = RubberBandStretcher::OptionProcessRealTime |
                  RubberBandStretcher::OptionPitchHighQuality |
                  RubberBandStretcher::OptionChannelsTogether |
                  RubberBandStretcher::OptionTransientsMixed  |
                  RubberBandStretcher::OptionEngineFiner;

    ctx->stretcher = new RubberBandStretcher(sampleRate, channels, options, 1.0, 1.0);
    // Pre-asigna los búferes internos FFT del motor R3 para evitar tirones en tiempo real
    ctx->stretcher->setMaxProcessSize(kPreallocatedFrames);

    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_deleteInstance(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        delete ctx->stretcher;
        delete ctx;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setPitchSemiTones(
        JNIEnv *env, jobject /* this */, jlong handle, jfloat semiTones) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && ctx->stretcher) {
        double scale = std::pow(2.0, static_cast<double>(semiTones) / 12.0);
        ctx->stretcher->setPitchScale(scale);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setTempo(
        JNIEnv *env, jobject /* this */, jlong handle, jfloat tempo) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && ctx->stretcher && tempo > 0.001f) {
        double ratio = 1.0 / static_cast<double>(tempo);
        ctx->stretcher->setTimeRatio(ratio);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setFormantPreserved(
        JNIEnv *env, jobject /* this */, jlong handle, jboolean preserved) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && ctx->stretcher) {
        ctx->stretcher->setFormantOption(
                preserved ? RubberBandStretcher::OptionFormantPreserved
                          : RubberBandStretcher::OptionFormantShifted
        );
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_processDirect(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint positionBytes, jint numFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->stretcher || !byteBuffer || numFrames <= 0) return;

    char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
    if (!rawBuffer) return;

    const int16_t *src = reinterpret_cast<const int16_t *>(rawBuffer + positionBytes);

    if (ctx->inChannels[0].size() < static_cast<size_t>(numFrames)) {
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->inChannels[c].resize(numFrames);
        }
        ctx->stretcher->setMaxProcessSize(numFrames);
    }

    constexpr float invMaxInt16 = 1.0f / 32768.0f;
    for (int i = 0; i < numFrames; ++i) {
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->inChannels[c][i] = static_cast<float>(*src++) * invMaxInt16;
        }
    }

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inPointers[c] = ctx->inChannels[c].data();
    }

    ctx->stretcher->process(ctx->inPointers.data(), numFrames, false);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_musiczui_RubberBandNative_available(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    return (ctx && ctx->stretcher) ? static_cast<jint>(ctx->stretcher->available()) : 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_musiczui_RubberBandNative_retrieveDirect(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint maxFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->stretcher || !byteBuffer || maxFrames <= 0) return 0;

    char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
    if (!rawBuffer) return 0;

    int16_t *dst = reinterpret_cast<int16_t *>(rawBuffer);

    if (ctx->outChannels[0].size() < static_cast<size_t>(maxFrames)) {
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->outChannels[c].resize(maxFrames);
        }
    }

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->outPointers[c] = ctx->outChannels[c].data();
    }

    size_t retrieved = ctx->stretcher->retrieve(ctx->outPointers.data(), maxFrames);
    if (retrieved == 0) return 0;

    if (g_reverb.isActive() && ctx->channels >= 1) {
        g_reverb.process(ctx->outPointers.data(), static_cast<int>(retrieved), static_cast<int>(ctx->channels));
    }

    for (size_t i = 0; i < retrieved; ++i) {
        for (size_t c = 0; c < ctx->channels; ++c) {
            float cleanSample = softClip(ctx->outChannels[c][i]);
            *dst++ = static_cast<int16_t>(cleanSample * 32767.0f);
        }
    }

    return static_cast<jint>(retrieved);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_reset(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && ctx->stretcher) {
        ctx->stretcher->reset();
    }
    g_reverb.clear();
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setReverbParams(
        JNIEnv *env, jobject /* this */, jfloat roomSize, jfloat damp, jfloat wet) {
    g_reverb.setRoomSize(roomSize);
    g_reverb.setDamp(damp);
    g_reverb.setWet(wet);
}