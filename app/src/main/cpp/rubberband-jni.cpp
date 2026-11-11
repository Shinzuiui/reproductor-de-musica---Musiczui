//
// Created by Edgar on 11-10-2026.
// Modernized with ARM NEON SIMD & Float 32-bit Audiophile Pipeline
//
#include <jni.h>
#include <vector>
#include <cmath>
#include <algorithm>
#include "rubberband/RubberBandStretcher.h"
#include "Freeverb.hpp"

#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#define HAS_ARM_NEON 1
#endif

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

// Limitador suave de rodilla de grado estudio (Soft-Knee Studio Limiter)
// Para |x| <= 0.85f: lineal exacto (100% bit-perfect y transparente)
// Para |x| > 0.85f: curva asintótica suave continua que satura armónicamente sin clipeo digital
inline float softClip(float x) {
    constexpr float threshold = 0.85f;
    constexpr float margin = 1.0f - threshold;
    if (x > threshold) {
        float diff = x - threshold;
        return threshold + margin * (diff / (margin + diff));
    } else if (x < -threshold) {
        float diff = -x - threshold;
        return -(threshold + margin * (diff / (margin + diff)));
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
Java_com_example_musiczui_RubberBandNative_setTransientsOption(
        JNIEnv *env, jobject /* this */, jlong handle, jint mode) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && ctx->stretcher) {
        RubberBandStretcher::Options opt;
        switch (mode) {
            case 0:
                opt = RubberBandStretcher::OptionTransientsCrisp;
                break;
            case 2:
                opt = RubberBandStretcher::OptionTransientsSmooth;
                break;
            case 1:
            default:
                opt = RubberBandStretcher::OptionTransientsMixed;
                break;
        }
        ctx->stretcher->setTransientsOption(opt);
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

    if (ctx->channels == 2) {
        float *l = ctx->inChannels[0].data();
        float *r = ctx->inChannels[1].data();
#if defined(HAS_ARM_NEON)
        int i = 0;
        int limit = numFrames - 7;
        const float32x4_t vScale = vdupq_n_f32(1.0f / 32768.0f);
        for (; i <= limit; i += 8) {
            int16x8x2_t deint = vld2q_s16(src);
            src += 16;
            int32x4_t lLow = vmovl_s16(vget_low_s16(deint.val[0]));
            int32x4_t lHigh = vmovl_s16(vget_high_s16(deint.val[0]));
            vst1q_f32(l + i, vmulq_f32(vcvtq_f32_s32(lLow), vScale));
            vst1q_f32(l + i + 4, vmulq_f32(vcvtq_f32_s32(lHigh), vScale));

            int32x4_t rLow = vmovl_s16(vget_low_s16(deint.val[1]));
            int32x4_t rHigh = vmovl_s16(vget_high_s16(deint.val[1]));
            vst1q_f32(r + i, vmulq_f32(vcvtq_f32_s32(rLow), vScale));
            vst1q_f32(r + i + 4, vmulq_f32(vcvtq_f32_s32(rHigh), vScale));
        }
        for (; i < numFrames; ++i) {
            l[i] = static_cast<float>(*src++) * (1.0f / 32768.0f);
            r[i] = static_cast<float>(*src++) * (1.0f / 32768.0f);
        }
#else
        constexpr float invMaxInt16 = 1.0f / 32768.0f;
        for (int i = 0; i < numFrames; ++i) {
            l[i] = static_cast<float>(*src++) * invMaxInt16;
            r[i] = static_cast<float>(*src++) * invMaxInt16;
        }
#endif
    } else {
        constexpr float invMaxInt16 = 1.0f / 32768.0f;
        for (int i = 0; i < numFrames; ++i) {
            for (size_t c = 0; c < ctx->channels; ++c) {
                ctx->inChannels[c][i] = static_cast<float>(*src++) * invMaxInt16;
            }
        }
    }

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inPointers[c] = ctx->inChannels[c].data();
    }

    ctx->stretcher->process(ctx->inPointers.data(), numFrames, false);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_processDirectFloat(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint positionBytes, jint numFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->stretcher || !byteBuffer || numFrames <= 0) return;

    char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
    if (!rawBuffer) return;

    const float *src = reinterpret_cast<const float *>(rawBuffer + positionBytes);

    if (ctx->inChannels[0].size() < static_cast<size_t>(numFrames)) {
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->inChannels[c].resize(numFrames);
        }
        ctx->stretcher->setMaxProcessSize(numFrames);
    }

    if (ctx->channels == 2) {
        float *l = ctx->inChannels[0].data();
        float *r = ctx->inChannels[1].data();
#if defined(HAS_ARM_NEON)
        int i = 0;
        int limit = numFrames - 3;
        for (; i <= limit; i += 4) {
            float32x4x2_t deint = vld2q_f32(src);
            src += 8;
            vst1q_f32(l + i, deint.val[0]);
            vst1q_f32(r + i, deint.val[1]);
        }
        for (; i < numFrames; ++i) {
            l[i] = *src++;
            r[i] = *src++;
        }
#else
        for (int i = 0; i < numFrames; ++i) {
            l[i] = *src++;
            r[i] = *src++;
        }
#endif
    } else {
        for (int i = 0; i < numFrames; ++i) {
            for (size_t c = 0; c < ctx->channels; ++c) {
                ctx->inChannels[c][i] = *src++;
            }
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

extern "C" JNIEXPORT jint JNICALL
Java_com_example_musiczui_RubberBandNative_retrieveDirectFloat(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint maxFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->stretcher || !byteBuffer || maxFrames <= 0) return 0;

    char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
    if (!rawBuffer) return 0;

    float *dst = reinterpret_cast<float *>(rawBuffer);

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

    if (ctx->channels == 2) {
        const float *l = ctx->outChannels[0].data();
        const float *r = ctx->outChannels[1].data();
#if defined(HAS_ARM_NEON)
        int i = 0;
        int limit = static_cast<int>(retrieved) - 3;
        for (; i <= limit; i += 4) {
            float32x4x2_t stereo;
            stereo.val[0] = vld1q_f32(l + i);
            stereo.val[1] = vld1q_f32(r + i);
            vst2q_f32(dst, stereo);
            dst += 8;
        }
        for (; i < static_cast<int>(retrieved); ++i) {
            *dst++ = l[i];
            *dst++ = r[i];
        }
#else
        for (size_t i = 0; i < retrieved; ++i) {
            *dst++ = l[i];
            *dst++ = r[i];
        }
#endif
    } else {
        for (size_t i = 0; i < retrieved; ++i) {
            for (size_t c = 0; c < ctx->channels; ++c) {
                *dst++ = ctx->outChannels[c][i];
            }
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
