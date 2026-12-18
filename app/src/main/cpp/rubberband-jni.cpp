//
// Created by Edgar on 11-10-2026.
// Modernized with ARM NEON SIMD & Float 32-bit Audiophile Pipeline
//
#include <jni.h>
#include <vector>
#include <cmath>
#include <cstring>
#include <algorithm>
#include "rubberband/RubberBandStretcher.h"
#include "Freeverb.hpp"

#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#define HAS_ARM_NEON 1
#endif

using namespace RubberBand;

static constexpr size_t kPreallocatedFrames = 8192;
static constexpr size_t kHistoryFrames = 6144;
static constexpr size_t kXfadeFrames = 128;

struct RubberBandContext {
    RubberBandStretcher *stretcher = nullptr;
    Freeverb reverb;
    size_t channels = 2;
    double currentTimeRatio = 1.0;
    double currentPitchScale = 1.0;
    bool isPrimed = false;
    size_t pendingDiscard = 0;

    std::vector<std::vector<float>> inChannels;
    std::vector<float*> inPointers;
    std::vector<std::vector<float>> outChannels;
    std::vector<float*> outPointers;

    // Historial circular de audio previo al stretcher para transición sin pausas Bypass -> Stretcher
    std::vector<std::vector<float>> historyChannels;
    std::vector<std::vector<float>> padChannels;
    std::vector<float*> auxPointers;
    size_t historyWritePos = 0;
    size_t historyCount = 0;

    // Búferes de crossfade (~2.7 ms) para evitar chasquidos en bordes Bypass <-> Stretcher
    std::vector<std::vector<float>> entryDryScratch;
    bool hasEntryXfade = false;
    size_t entryXfadeFrames = 0;

    std::vector<std::vector<float>> bypassBlendTail;
    size_t bypassBlendFrames = 0;
    size_t bypassBlendOffset = 0;
};

static void ensureBufferCapacity(std::vector<std::vector<float>> &buffers, size_t channels, size_t neededFrames) {
    if (!buffers.empty() && buffers[0].size() < neededFrames) {
        for (size_t c = 0; c < channels; ++c) {
            buffers[c].resize(neededFrames, 0.0f);
        }
    }
}

static void deinterleaveInt16(
        const int16_t *src,
        size_t channels,
        int numFrames,
        std::vector<std::vector<float>> &dst) {
    if (channels == 2) {
        float *l = dst[0].data();
        float *r = dst[1].data();
#if defined(HAS_ARM_NEON)
        int i = 0;
        const int limit = numFrames - 7;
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
            for (size_t c = 0; c < channels; ++c) {
                dst[c][i] = static_cast<float>(*src++) * invMaxInt16;
            }
        }
    }
}

static void pushHistoryFloats(RubberBandContext *ctx, const std::vector<std::vector<float>> &src, int numFrames) {
    if (numFrames <= 0) return;
    const size_t n = static_cast<size_t>(numFrames);
    if (n >= kHistoryFrames) {
        const size_t start = n - kHistoryFrames;
        for (size_t c = 0; c < ctx->channels; ++c) {
            std::copy_n(src[c].data() + start, kHistoryFrames, ctx->historyChannels[c].data());
        }
        ctx->historyWritePos = 0;
        ctx->historyCount = kHistoryFrames;
        return;
    }

    const size_t firstPart = std::min(n, kHistoryFrames - ctx->historyWritePos);
    const size_t secondPart = n - firstPart;
    for (size_t c = 0; c < ctx->channels; ++c) {
        std::copy_n(src[c].data(), firstPart, ctx->historyChannels[c].data() + ctx->historyWritePos);
        if (secondPart > 0) {
            std::copy_n(src[c].data() + firstPart, secondPart, ctx->historyChannels[c].data());
        }
    }
    ctx->historyWritePos = (ctx->historyWritePos + n) % kHistoryFrames;
    ctx->historyCount = std::min(kHistoryFrames, ctx->historyCount + n);
}

static void discardStretcherOutput(RubberBandContext *ctx, size_t framesToDiscard) {
    if (framesToDiscard == 0 || !ctx->stretcher) return;
    const size_t chunkCap = std::max<size_t>(1, ctx->outChannels[0].size());
    size_t remaining = framesToDiscard;
    while (remaining > 0) {
        int avail = ctx->stretcher->available();
        if (avail <= 0) break;
        size_t req = std::min({remaining, chunkCap, static_cast<size_t>(avail)});
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->outPointers[c] = ctx->outChannels[c].data();
        }
        size_t got = ctx->stretcher->retrieve(ctx->outPointers.data(), req);
        if (got == 0) break;
        remaining -= got;
    }
}

static void feedZeroPadFrames(RubberBandContext *ctx, size_t totalZeros) {
    size_t remaining = totalZeros;
    while (remaining > 0) {
        size_t chunk = std::min(remaining, kPreallocatedFrames);
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->auxPointers[c] = ctx->padChannels[c].data();
        }
        ctx->stretcher->process(ctx->auxPointers.data(), chunk, false);
        remaining -= chunk;
    }
}

static void feedHistoryRingFrames(RubberBandContext *ctx) {
    if (ctx->historyCount == 0) return;
    const size_t startIdx = (ctx->historyWritePos + kHistoryFrames - ctx->historyCount) % kHistoryFrames;
    const size_t firstPart = std::min(ctx->historyCount, kHistoryFrames - startIdx);
    const size_t secondPart = ctx->historyCount - firstPart;

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->auxPointers[c] = ctx->historyChannels[c].data() + startIdx;
    }
    ctx->stretcher->process(ctx->auxPointers.data(), firstPart, false);

    if (secondPart > 0) {
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->auxPointers[c] = ctx->historyChannels[c].data();
        }
        ctx->stretcher->process(ctx->auxPointers.data(), secondPart, false);
    }
}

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
    const jint safeChannels = channels > 0 ? channels : 2;
    const jint safeSampleRate = sampleRate > 0 ? sampleRate : 44100;
    ctx->channels = static_cast<size_t>(safeChannels);
    ctx->inChannels.resize(ctx->channels);
    ctx->inPointers.resize(ctx->channels);
    ctx->outChannels.resize(ctx->channels);
    ctx->outPointers.resize(ctx->channels);
    ctx->historyChannels.resize(ctx->channels);
    ctx->padChannels.resize(ctx->channels);
    ctx->auxPointers.resize(ctx->channels);
    ctx->entryDryScratch.resize(ctx->channels);
    ctx->bypassBlendTail.resize(ctx->channels);

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inChannels[c].resize(kPreallocatedFrames, 0.0f);
        ctx->inPointers[c] = ctx->inChannels[c].data();
        ctx->outChannels[c].resize(kPreallocatedFrames, 0.0f);
        ctx->outPointers[c] = ctx->outChannels[c].data();
        ctx->historyChannels[c].resize(kHistoryFrames, 0.0f);
        ctx->padChannels[c].resize(kPreallocatedFrames, 0.0f);
        ctx->auxPointers[c] = ctx->padChannels[c].data();
        ctx->entryDryScratch[c].resize(kXfadeFrames, 0.0f);
        ctx->bypassBlendTail[c].resize(kXfadeFrames, 0.0f);
    }

    ctx->reverb.setSampleRate(safeSampleRate);

    int options = RubberBandStretcher::OptionProcessRealTime |
                  RubberBandStretcher::OptionPitchHighQuality |
                  RubberBandStretcher::OptionChannelsTogether |
                  RubberBandStretcher::OptionTransientsMixed  |
                  RubberBandStretcher::OptionEngineFiner;

    ctx->stretcher = new RubberBandStretcher(safeSampleRate, safeChannels, options, 1.0, 1.0);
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
        ctx->currentPitchScale = scale;
        ctx->stretcher->setPitchScale(scale);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setTempo(
        JNIEnv *env, jobject /* this */, jlong handle, jfloat tempo) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && ctx->stretcher && tempo > 0.001f) {
        double ratio = 1.0 / static_cast<double>(tempo);
        ctx->currentTimeRatio = ratio;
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

static void interleaveInt16WithSoftClip(
        const std::vector<std::vector<float>> &src,
        size_t channels,
        size_t numFrames,
        int16_t *dst) {
    for (size_t i = 0; i < numFrames; ++i) {
        for (size_t c = 0; c < channels; ++c) {
            float cleanSample = softClip(src[c][i]);
            float scaled = std::max(-32768.0f, std::min(32767.0f, cleanSample * 32767.0f));
            *dst++ = static_cast<int16_t>(scaled);
        }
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
        ensureBufferCapacity(ctx->inChannels, ctx->channels, static_cast<size_t>(numFrames));
        ctx->stretcher->setMaxProcessSize(numFrames);
    }

    deinterleaveInt16(src, ctx->channels, numFrames, ctx->inChannels);

    const bool transitioningFromWarmBypass = (!ctx->isPrimed && ctx->historyCount > 0);
    if (!ctx->isPrimed) {
        const size_t startPad = ctx->stretcher->getPreferredStartPad();
        if (transitioningFromWarmBypass) {
            const size_t xfadeLen = std::min(static_cast<size_t>(numFrames), kXfadeFrames);
            for (size_t c = 0; c < ctx->channels; ++c) {
                std::copy_n(ctx->inChannels[c].data(), xfadeLen, ctx->entryDryScratch[c].data());
            }
            ctx->entryXfadeFrames = xfadeLen;
            ctx->hasEntryXfade = true;

            const size_t requiredPre = std::max<size_t>(startPad * 2 + 1024, 5120);
            if (ctx->historyCount < requiredPre) {
                feedZeroPadFrames(ctx, requiredPre - ctx->historyCount);
            }
            feedHistoryRingFrames(ctx);
            ctx->pendingDiscard = 0;
        } else {
            feedZeroPadFrames(ctx, startPad);
            ctx->pendingDiscard = ctx->stretcher->getStartDelay();
        }
        ctx->isPrimed = true;
    }

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inPointers[c] = ctx->inChannels[c].data();
    }
    ctx->stretcher->process(ctx->inPointers.data(), numFrames, false);
    pushHistoryFloats(ctx, ctx->inChannels, numFrames);

    if (transitioningFromWarmBypass) {
        const size_t targetOut = std::max<size_t>(
                1,
                static_cast<size_t>(std::llround(static_cast<double>(numFrames) * ctx->currentTimeRatio))
        );
        const int avail = ctx->stretcher->available();
        if (avail > static_cast<int>(targetOut)) {
            discardStretcherOutput(ctx, static_cast<size_t>(avail) - targetOut);
        }
    } else if (ctx->pendingDiscard > 0) {
        const int avail = ctx->stretcher->available();
        if (avail > 0) {
            const size_t d = std::min(ctx->pendingDiscard, static_cast<size_t>(avail));
            discardStretcherOutput(ctx, d);
            ctx->pendingDiscard -= d;
        }
    }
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

    if (ctx->hasEntryXfade) {
        ctx->hasEntryXfade = false;
        const size_t fadeLen = std::min(retrieved, ctx->entryXfadeFrames);
        for (size_t i = 0; i < fadeLen; ++i) {
            float w = static_cast<float>(i + 1) / static_cast<float>(fadeLen + 1);
            float alpha = 0.5f - 0.5f * std::cos(3.14159265f * w);
            for (size_t c = 0; c < ctx->channels; ++c) {
                ctx->outChannels[c][i] = ctx->entryDryScratch[c][i] * (1.0f - alpha) +
                                         ctx->outChannels[c][i] * alpha;
            }
        }
    }

    if (ctx->reverb.isActive() && ctx->channels >= 1) {
        ctx->reverb.process(ctx->outPointers.data(), static_cast<int>(retrieved), static_cast<int>(ctx->channels));
    }

    interleaveInt16WithSoftClip(ctx->outChannels, ctx->channels, retrieved, dst);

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

    if (ctx->reverb.isActive() && ctx->channels >= 1) {
        ctx->reverb.process(ctx->outPointers.data(), static_cast<int>(retrieved), static_cast<int>(ctx->channels));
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
Java_com_example_musiczui_RubberBandNative_finishStream(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->stretcher) return;
    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inPointers[c] = ctx->inChannels[c].data();
    }
    ctx->stretcher->process(ctx->inPointers.data(), 0, true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_transitionToBypass(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx) return;

    ctx->bypassBlendFrames = 0;
    ctx->bypassBlendOffset = 0;
    if (ctx->stretcher) {
        if (ctx->isPrimed) {
            for (size_t c = 0; c < ctx->channels; ++c) {
                ctx->inPointers[c] = ctx->inChannels[c].data();
            }
            ctx->stretcher->process(ctx->inPointers.data(), 0, true);
            const int avail = ctx->stretcher->available();
            if (avail > 0) {
                const size_t take = std::min(static_cast<size_t>(avail), kXfadeFrames);
                for (size_t c = 0; c < ctx->channels; ++c) {
                    ctx->outPointers[c] = ctx->bypassBlendTail[c].data();
                }
                ctx->bypassBlendFrames = ctx->stretcher->retrieve(ctx->outPointers.data(), take);
            }
        }
        ctx->stretcher->reset();
    }
    ctx->isPrimed = false;
    ctx->pendingDiscard = 0;
    ctx->hasEntryXfade = false;
    ctx->entryXfadeFrames = 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_processReverbOnlyDirect(
        JNIEnv *env, jobject /* this */, jlong handle,
        jobject inBuffer, jint inPositionBytes, jobject outBuffer, jint numFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !inBuffer || !outBuffer || numFrames <= 0) return;

    char *rawIn = static_cast<char *>(env->GetDirectBufferAddress(inBuffer));
    char *rawOut = static_cast<char *>(env->GetDirectBufferAddress(outBuffer));
    if (!rawIn || !rawOut) return;

    const int16_t *src = reinterpret_cast<const int16_t *>(rawIn + inPositionBytes);
    int16_t *dst = reinterpret_cast<int16_t *>(rawOut);

    ensureBufferCapacity(ctx->outChannels, ctx->channels, static_cast<size_t>(numFrames));
    deinterleaveInt16(src, ctx->channels, numFrames, ctx->outChannels);
    pushHistoryFloats(ctx, ctx->outChannels, numFrames);

    const bool hasBlend = (ctx->bypassBlendOffset < ctx->bypassBlendFrames);
    if (!ctx->reverb.isActive() && !hasBlend) {
        std::memcpy(dst, src, static_cast<size_t>(numFrames) * ctx->channels * sizeof(int16_t));
        return;
    }

    if (hasBlend) {
        const size_t totalFade = ctx->bypassBlendFrames;
        const size_t count = std::min(static_cast<size_t>(numFrames), totalFade - ctx->bypassBlendOffset);
        for (size_t i = 0; i < count; ++i) {
            const size_t idx = ctx->bypassBlendOffset + i;
            float w = static_cast<float>(idx + 1) / static_cast<float>(totalFade + 1);
            float alpha = 0.5f - 0.5f * std::cos(3.14159265f * w);
            for (size_t c = 0; c < ctx->channels; ++c) {
                ctx->outChannels[c][i] = ctx->bypassBlendTail[c][idx] * (1.0f - alpha) +
                                         ctx->outChannels[c][i] * alpha;
            }
        }
        ctx->bypassBlendOffset += count;
    }

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->outPointers[c] = ctx->outChannels[c].data();
    }

    if (ctx->reverb.isActive() && ctx->channels >= 1) {
        ctx->reverb.process(ctx->outPointers.data(), numFrames, static_cast<int>(ctx->channels));
    }

    interleaveInt16WithSoftClip(ctx->outChannels, ctx->channels, static_cast<size_t>(numFrames), dst);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_reset(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        if (ctx->stretcher) {
            ctx->stretcher->reset();
        }
        ctx->reverb.clear();
        ctx->isPrimed = false;
        ctx->pendingDiscard = 0;
        ctx->historyWritePos = 0;
        ctx->historyCount = 0;
        ctx->hasEntryXfade = false;
        ctx->entryXfadeFrames = 0;
        ctx->bypassBlendFrames = 0;
        ctx->bypassBlendOffset = 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setReverbParams(
        JNIEnv *env, jobject /* this */, jlong handle, jfloat roomSize, jfloat damp, jfloat wet) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        ctx->reverb.setRoomSize(roomSize);
        ctx->reverb.setDamp(damp);
        ctx->reverb.setWet(wet);
    }
}
