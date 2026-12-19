//
// Created by Edgar on 11-10-2026.
// Modernized with ARM NEON SIMD, 32-bit Float Pipeline, Sinc Vinyl Mode,
// Advanced Studio Freeverb, and Binaural Spatializer3D
//
#include <jni.h>
#include <vector>
#include <cmath>
#include <cstring>
#include <algorithm>
#include "rubberband/RubberBandStretcher.h"
#include "common/Resampler.h"
#include "Freeverb.hpp"
#include "Spatializer3D.hpp"

#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#define HAS_ARM_NEON 1
#endif

using namespace RubberBand;

static constexpr size_t kPreallocatedFrames = 8192;
static constexpr size_t kHistoryFrames = 6144;
static constexpr size_t kXfadeFrames = 128;
static constexpr float kStretcherPreGain = 0.90f;
static constexpr float kStretcherPostGain = 1.06f;

struct RubberBandContext {
    RubberBandStretcher *stretcher = nullptr;
    Resampler *vinylResampler = nullptr;
    Freeverb reverb;
    Spatializer3D spatializer;

    int sampleRate = 44100;
    size_t channels = 2;
    int transientMode = 1; // 0: Crisp (OptionWindowShort), 1: Balance, 2: Suave
    bool formantPreserved = false;
    double currentTimeRatio = 1.0;
    double currentPitchScale = 1.0;

    bool isPrimed = false;
    bool vinylPrimed = false;
    size_t pendingDiscard = 0;

    std::vector<std::vector<float>> inChannels;
    std::vector<float*> inPointers;
    std::vector<std::vector<float>> outChannels;
    std::vector<float*> outPointers;

    // Deinterleaved clean history used to warm-start R3 without pause
    std::vector<std::vector<float>> historyChannels;
    std::vector<std::vector<float>> padChannels;
    std::vector<float*> auxPointers;
    size_t historyWritePos = 0;
    size_t historyCount = 0;

    // Raw interleaved float ring buffer for zero-deinterleave Original bypass
    std::vector<float> rawBypassRing;
    size_t rawBypassWriteFrame = 0;
    size_t rawBypassCount = 0;
    bool historyDirtyFromRaw = false;

    // Short cosine crossfade buffers (~2.7 ms) for seamless mode transitions
    std::vector<std::vector<float>> entryDryScratch;
    bool hasEntryXfade = false;
    size_t entryXfadeFrames = 0;

    std::vector<std::vector<float>> vinylLastTail;
    size_t vinylLastTailFrames = 0;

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

// Soft-knee studio limiter: transparent up to |x| <= 0.92f (-0.7 dBFS)
inline float softClip(float x) {
    if (!std::isfinite(x)) return 0.0f;
    constexpr float threshold = 0.92f;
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

static void deinterleaveFloat(
        const float *src,
        size_t channels,
        int numFrames,
        std::vector<std::vector<float>> &dst,
        size_t dstOffset = 0) {
    if (channels == 2) {
        float *l = dst[0].data() + dstOffset;
        float *r = dst[1].data() + dstOffset;
#if defined(HAS_ARM_NEON)
        int i = 0;
        const int limit = numFrames - 3;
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
            for (size_t c = 0; c < channels; ++c) {
                dst[c][dstOffset + i] = *src++;
            }
        }
    }
}

static void deinterleaveInput(
        const char *rawBuffer,
        jint positionBytes,
        bool inputIsFloat,
        size_t channels,
        int numFrames,
        std::vector<std::vector<float>> &dst) {
    if (inputIsFloat) {
        deinterleaveFloat(reinterpret_cast<const float *>(rawBuffer + positionBytes), channels, numFrames, dst);
    } else {
        deinterleaveInt16(reinterpret_cast<const int16_t *>(rawBuffer + positionBytes), channels, numFrames, dst);
    }
}

static void interleaveFloatWithSoftClip(
        const std::vector<std::vector<float>> &src,
        size_t channels,
        size_t numFrames,
        float *dst) {
    if (channels == 2) {
        const float *l = src[0].data();
        const float *r = src[1].data();
        for (size_t i = 0; i < numFrames; ++i) {
            *dst++ = softClip(l[i]);
            *dst++ = softClip(r[i]);
        }
    } else {
        for (size_t i = 0; i < numFrames; ++i) {
            for (size_t c = 0; c < channels; ++c) {
                *dst++ = softClip(src[c][i]);
            }
        }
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

static void pushRawBypassFloat(RubberBandContext *ctx, const float *src, int numFrames) {
    if (numFrames <= 0 || ctx->rawBypassRing.empty()) return;
    const size_t n = static_cast<size_t>(numFrames);
    const size_t ch = ctx->channels;

    if (n >= kHistoryFrames) {
        const size_t startFrame = n - kHistoryFrames;
        std::memcpy(
                ctx->rawBypassRing.data(),
                src + startFrame * ch,
                kHistoryFrames * ch * sizeof(float)
        );
        ctx->rawBypassWriteFrame = 0;
        ctx->rawBypassCount = kHistoryFrames;
        ctx->historyDirtyFromRaw = true;
        return;
    }

    const size_t firstPart = std::min(n, kHistoryFrames - ctx->rawBypassWriteFrame);
    const size_t secondPart = n - firstPart;
    std::memcpy(
            ctx->rawBypassRing.data() + ctx->rawBypassWriteFrame * ch,
            src,
            firstPart * ch * sizeof(float)
    );
    if (secondPart > 0) {
        std::memcpy(
                ctx->rawBypassRing.data(),
                src + firstPart * ch,
                secondPart * ch * sizeof(float)
        );
    }
    ctx->rawBypassWriteFrame = (ctx->rawBypassWriteFrame + n) % kHistoryFrames;
    ctx->rawBypassCount = std::min(kHistoryFrames, ctx->rawBypassCount + n);
    ctx->historyDirtyFromRaw = true;
}

static void syncRawBypassToHistoryChannels(RubberBandContext *ctx) {
    if (!ctx->historyDirtyFromRaw) return;
    ctx->historyDirtyFromRaw = false;
    const size_t count = ctx->rawBypassCount;
    if (count == 0) return;

    const size_t ch = ctx->channels;
    const size_t startFrame = (ctx->rawBypassWriteFrame + kHistoryFrames - count) % kHistoryFrames;
    const size_t firstPart = std::min(count, kHistoryFrames - startFrame);
    const size_t secondPart = count - firstPart;

    deinterleaveFloat(
            ctx->rawBypassRing.data() + startFrame * ch,
            ch,
            static_cast<int>(firstPart),
            ctx->historyChannels,
            0
    );
    if (secondPart > 0) {
        deinterleaveFloat(
                ctx->rawBypassRing.data(),
                ch,
                static_cast<int>(secondPart),
                ctx->historyChannels,
                firstPart
        );
    }
    ctx->historyWritePos = count % kHistoryFrames;
    ctx->historyCount = count;
    ctx->rawBypassWriteFrame = 0;
    ctx->rawBypassCount = 0;
}

static void pushHistoryFloats(RubberBandContext *ctx, const std::vector<std::vector<float>> &src, int numFrames) {
    if (numFrames <= 0) return;
    ctx->historyDirtyFromRaw = false;
    ctx->rawBypassWriteFrame = 0;
    ctx->rawBypassCount = 0;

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

static void feedHistoryRingFrames(RubberBandContext *ctx, size_t maxFrames) {
    const size_t toFeed = std::min(ctx->historyCount, maxFrames);
    if (toFeed == 0) return;
    const size_t startIdx = (ctx->historyWritePos + kHistoryFrames - toFeed) % kHistoryFrames;
    const size_t firstPart = std::min(toFeed, kHistoryFrames - startIdx);
    const size_t secondPart = toFeed - firstPart;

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

static void applyEntryCrossfadeIfPending(RubberBandContext *ctx, size_t numFrames) {
    if (!ctx->hasEntryXfade || ctx->entryXfadeFrames == 0 || numFrames == 0) return;
    ctx->hasEntryXfade = false;
    const size_t fadeLen = std::min(numFrames, ctx->entryXfadeFrames);
    for (size_t i = 0; i < fadeLen; ++i) {
        float w = static_cast<float>(i + 1) / static_cast<float>(fadeLen + 1);
        float alpha = 0.5f - 0.5f * std::cos(3.14159265f * w);
        for (size_t c = 0; c < ctx->channels; ++c) {
            ctx->outChannels[c][i] = ctx->entryDryScratch[c][i] * (1.0f - alpha) +
                                     ctx->outChannels[c][i] * alpha;
        }
    }
}

static void applyPostEffects(RubberBandContext *ctx, int numFrames) {
    if (numFrames <= 0 || ctx->channels < 1) return;
    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->outPointers[c] = ctx->outChannels[c].data();
    }
    if (ctx->reverb.isActive()) {
        ctx->reverb.process(ctx->outPointers.data(), numFrames, static_cast<int>(ctx->channels));
    }
    if (ctx->spatializer.isActive() && ctx->channels >= 2) {
        ctx->spatializer.process(ctx->outPointers.data(), numFrames, static_cast<int>(ctx->channels));
    }
}

static void rebuildStretcherLocked(RubberBandContext *ctx) {
    if (ctx->stretcher) {
        delete ctx->stretcher;
        ctx->stretcher = nullptr;
    }

    int options = RubberBandStretcher::OptionProcessRealTime |
                  RubberBandStretcher::OptionPitchHighQuality |
                  RubberBandStretcher::OptionChannelsTogether |
                  RubberBandStretcher::OptionEngineFiner;
    if (ctx->transientMode == 0) {
        // Real R3 short-window crisp transient mode (effective in R3 engine)
        options |= RubberBandStretcher::OptionWindowShort;
    }

    ctx->stretcher = new RubberBandStretcher(
            ctx->sampleRate,
            static_cast<int>(ctx->channels),
            options,
            ctx->currentTimeRatio,
            ctx->currentPitchScale
    );
    ctx->stretcher->setFormantOption(
            ctx->formantPreserved ? RubberBandStretcher::OptionFormantPreserved
                                  : RubberBandStretcher::OptionFormantShifted
    );
    // 0.0 enables automatic scaling in R3 (1.0 / pitchScale when OptionFormantPreserved).
    // Passing 1.0 overrides the option and disables formant preservation completely.
    ctx->stretcher->setFormantScale(0.0);
    const size_t maxProc = std::max(kPreallocatedFrames, ctx->inChannels.empty() ? kPreallocatedFrames : ctx->inChannels[0].size());
    ctx->stretcher->setMaxProcessSize(maxProc);
    ctx->isPrimed = false;
    ctx->pendingDiscard = 0;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_musiczui_RubberBandNative_createInstance(
        JNIEnv *env, jobject /* this */, jint sampleRate, jint channels) {
    RubberBandContext *ctx = new RubberBandContext();
    const jint safeChannels = channels > 0 ? channels : 2;
    const jint safeSampleRate = sampleRate > 0 ? sampleRate : 44100;
    ctx->sampleRate = safeSampleRate;
    ctx->channels = static_cast<size_t>(safeChannels);

    ctx->inChannels.resize(ctx->channels);
    ctx->inPointers.resize(ctx->channels);
    ctx->outChannels.resize(ctx->channels);
    ctx->outPointers.resize(ctx->channels);
    ctx->historyChannels.resize(ctx->channels);
    ctx->padChannels.resize(ctx->channels);
    ctx->auxPointers.resize(ctx->channels);
    ctx->entryDryScratch.resize(ctx->channels);
    ctx->vinylLastTail.resize(ctx->channels);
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
        ctx->vinylLastTail[c].resize(kXfadeFrames, 0.0f);
        ctx->bypassBlendTail[c].resize(kXfadeFrames, 0.0f);
    }

    ctx->rawBypassRing.assign(kHistoryFrames * ctx->channels, 0.0f);
    ctx->reverb.setSampleRate(safeSampleRate);
    ctx->spatializer.setSampleRate(safeSampleRate);

    Resampler::Parameters rParams;
    rParams.quality = Resampler::Best;
    rParams.dynamism = Resampler::RatioOftenChanging;
    rParams.ratioChange = Resampler::SmoothRatioChange;
    rParams.initialSampleRate = static_cast<double>(safeSampleRate);
    rParams.maxBufferSize = static_cast<int>(kPreallocatedFrames);
    ctx->vinylResampler = new Resampler(rParams, safeChannels);

    rebuildStretcherLocked(ctx);

    return reinterpret_cast<jlong>(ctx);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_deleteInstance(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        delete ctx->stretcher;
        delete ctx->vinylResampler;
        delete ctx;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setPitchSemiTones(
        JNIEnv *env, jobject /* this */, jlong handle, jfloat semiTones) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        double scale = std::pow(2.0, static_cast<double>(semiTones) / 12.0);
        ctx->currentPitchScale = scale;
        if (ctx->stretcher) {
            ctx->stretcher->setPitchScale(scale);
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setTempo(
        JNIEnv *env, jobject /* this */, jlong handle, jfloat tempo) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx && tempo > 0.001f) {
        double ratio = 1.0 / static_cast<double>(tempo);
        ctx->currentTimeRatio = ratio;
        if (ctx->stretcher) {
            ctx->stretcher->setTimeRatio(ratio);
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setFormantPreserved(
        JNIEnv *env, jobject /* this */, jlong handle, jboolean preserved) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        ctx->formantPreserved = (preserved == JNI_TRUE);
        if (ctx->stretcher) {
            ctx->stretcher->setFormantOption(
                    ctx->formantPreserved ? RubberBandStretcher::OptionFormantPreserved
                                          : RubberBandStretcher::OptionFormantShifted
            );
            // Keep 0.0 so R3 derives 1.0 / pitchScale automatically when preserving formants.
            ctx->stretcher->setFormantScale(0.0);
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setTransientsOption(
        JNIEnv *env, jobject /* this */, jlong handle, jint mode) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx) return;
    const bool prevShort = (ctx->transientMode == 0);
    const bool nextShort = (mode == 0);
    ctx->transientMode = mode;
    if (prevShort != nextShort || !ctx->stretcher) {
        syncRawBypassToHistoryChannels(ctx);
        rebuildStretcherLocked(ctx);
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

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setReverbAdvancedParams(
        JNIEnv *env, jobject /* this */, jlong handle,
        jfloat roomSize, jfloat damp, jfloat wet,
        jfloat lowCutHz, jfloat highCutHz, jfloat preDelayMs, jfloat width) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        ctx->reverb.setAdvancedParams(roomSize, damp, wet, lowCutHz, highCutHz, preDelayMs, width);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_setSpatialParams(
        JNIEnv *env, jobject /* this */, jlong handle, jint mode, jfloat intensity) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        ctx->spatializer.setParams(mode, intensity);
    }
}

static void processStretcherInputInternal(
        RubberBandContext *ctx,
        const char *rawBuffer,
        jint positionBytes,
        bool inputIsFloat,
        jint numFrames) {
    if (!ctx || !ctx->stretcher || !rawBuffer || numFrames <= 0) return;

    syncRawBypassToHistoryChannels(ctx);

    if (ctx->inChannels[0].size() < static_cast<size_t>(numFrames)) {
        ensureBufferCapacity(ctx->inChannels, ctx->channels, static_cast<size_t>(numFrames));
        ctx->stretcher->setMaxProcessSize(numFrames);
    }

    deinterleaveInput(rawBuffer, positionBytes, inputIsFloat, ctx->channels, numFrames, ctx->inChannels);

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

            // Feed only the recent frames R3 needs instead of dumping all 6,144 history frames at once
            const size_t requiredPre = std::min<size_t>(kHistoryFrames, startPad + 512);
            if (ctx->historyCount < requiredPre) {
                feedZeroPadFrames(ctx, requiredPre - ctx->historyCount);
            }
            feedHistoryRingFrames(ctx, requiredPre);
            ctx->pendingDiscard = 0;
        } else {
            feedZeroPadFrames(ctx, startPad);
            ctx->pendingDiscard = ctx->stretcher->getStartDelay();
        }
        ctx->isPrimed = true;
    }

    // Keep clean unscaled history before applying internal headroom gain
    pushHistoryFloats(ctx, ctx->inChannels, numFrames);

    // Apply internal headroom (~-0.9 dB) to prevent inter-sample distortion during pitch shift
    for (size_t c = 0; c < ctx->channels; ++c) {
        float *ch = ctx->inChannels[c].data();
        for (int i = 0; i < numFrames; ++i) {
            ch[i] *= kStretcherPreGain;
        }
        ctx->inPointers[c] = ch;
    }

    ctx->stretcher->process(ctx->inPointers.data(), numFrames, false);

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
Java_com_example_musiczui_RubberBandNative_processStretcherInput(
        JNIEnv *env, jobject /* this */, jlong handle,
        jobject byteBuffer, jint positionBytes, jboolean inputIsFloat, jint numFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !byteBuffer || numFrames <= 0) return;
    char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
    if (!rawBuffer) return;
    processStretcherInputInternal(ctx, rawBuffer, positionBytes, inputIsFloat == JNI_TRUE, numFrames);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_musiczui_RubberBandNative_processVinylToFloat(
        JNIEnv *env, jobject /* this */, jlong handle,
        jobject inBuffer, jint inPositionBytes, jboolean inputIsFloat,
        jobject outBuffer, jint maxOutFrames, jint numFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->vinylResampler || !inBuffer || !outBuffer || numFrames <= 0 || maxOutFrames <= 0) return 0;

    char *rawIn = static_cast<char *>(env->GetDirectBufferAddress(inBuffer));
    char *rawOut = static_cast<char *>(env->GetDirectBufferAddress(outBuffer));
    if (!rawIn || !rawOut) return 0;

    syncRawBypassToHistoryChannels(ctx);
    ensureBufferCapacity(ctx->inChannels, ctx->channels, static_cast<size_t>(numFrames));
    ensureBufferCapacity(ctx->outChannels, ctx->channels, static_cast<size_t>(maxOutFrames));

    deinterleaveInput(rawIn, inPositionBytes, inputIsFloat == JNI_TRUE, ctx->channels, numFrames, ctx->inChannels);

    if (!ctx->vinylPrimed) {
        if (ctx->historyCount > 0) {
            const size_t xfadeLen = std::min(static_cast<size_t>(numFrames), kXfadeFrames);
            for (size_t c = 0; c < ctx->channels; ++c) {
                std::copy_n(ctx->inChannels[c].data(), xfadeLen, ctx->entryDryScratch[c].data());
            }
            ctx->entryXfadeFrames = xfadeLen;
            ctx->hasEntryXfade = true;
        }
        ctx->vinylResampler->reset();
        ctx->vinylPrimed = true;
    }

    pushHistoryFloats(ctx, ctx->inChannels, numFrames);

    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->inPointers[c] = ctx->inChannels[c].data();
        ctx->outPointers[c] = ctx->outChannels[c].data();
    }

    const int written = ctx->vinylResampler->resample(
            ctx->outPointers.data(),
            maxOutFrames,
            ctx->inPointers.data(),
            numFrames,
            ctx->currentTimeRatio,
            false
    );
    if (written <= 0) return 0;

    applyEntryCrossfadeIfPending(ctx, static_cast<size_t>(written));

    // Remember short tail so Vinyl -> Bypass/Stretcher crossfades cleanly
    const size_t tailKeep = std::min(static_cast<size_t>(written), kXfadeFrames);
    const size_t tailStart = static_cast<size_t>(written) - tailKeep;
    for (size_t c = 0; c < ctx->channels; ++c) {
        std::copy_n(ctx->outChannels[c].data() + tailStart, tailKeep, ctx->vinylLastTail[c].data());
    }
    ctx->vinylLastTailFrames = tailKeep;

    applyPostEffects(ctx, written);

    float *dst = reinterpret_cast<float *>(rawOut);
    interleaveFloatWithSoftClip(ctx->outChannels, ctx->channels, static_cast<size_t>(written), dst);
    return static_cast<jint>(written);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_processBypassOrEffectsToFloat(
        JNIEnv *env, jobject /* this */, jlong handle,
        jobject inBuffer, jint inPositionBytes, jboolean inputIsFloat,
        jobject outBuffer, jint numFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !inBuffer || !outBuffer || numFrames <= 0) return;

    char *rawIn = static_cast<char *>(env->GetDirectBufferAddress(inBuffer));
    char *rawOut = static_cast<char *>(env->GetDirectBufferAddress(outBuffer));
    if (!rawIn || !rawOut) return;

    float *dst = reinterpret_cast<float *>(rawOut);
    const bool isFloat = (inputIsFloat == JNI_TRUE);
    const bool hasBlend = (ctx->bypassBlendOffset < ctx->bypassBlendFrames);
    const bool hasFx = ctx->reverb.isActive() || ctx->spatializer.isActive();

    // Zero-deinterleave fast path for pure Original float32 playback
    if (isFloat && !hasFx && !hasBlend) {
        const float *src = reinterpret_cast<const float *>(rawIn + inPositionBytes);
        std::memcpy(dst, src, static_cast<size_t>(numFrames) * ctx->channels * sizeof(float));
        pushRawBypassFloat(ctx, src, numFrames);
        return;
    }

    syncRawBypassToHistoryChannels(ctx);
    ensureBufferCapacity(ctx->outChannels, ctx->channels, static_cast<size_t>(numFrames));
    deinterleaveInput(rawIn, inPositionBytes, isFloat, ctx->channels, numFrames, ctx->outChannels);
    pushHistoryFloats(ctx, ctx->outChannels, numFrames);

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

    if (hasFx) {
        applyPostEffects(ctx, numFrames);
    }

    interleaveFloatWithSoftClip(ctx->outChannels, ctx->channels, static_cast<size_t>(numFrames), dst);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_musiczui_RubberBandNative_available(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    return (ctx && ctx->stretcher) ? static_cast<jint>(ctx->stretcher->available()) : 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_musiczui_RubberBandNative_retrieveDirectFloat(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint maxFrames) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (!ctx || !ctx->stretcher || !byteBuffer || maxFrames <= 0) return 0;

    char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
    if (!rawBuffer) return 0;

    ensureBufferCapacity(ctx->outChannels, ctx->channels, static_cast<size_t>(maxFrames));
    for (size_t c = 0; c < ctx->channels; ++c) {
        ctx->outPointers[c] = ctx->outChannels[c].data();
    }

    const size_t retrieved = ctx->stretcher->retrieve(ctx->outPointers.data(), maxFrames);
    if (retrieved == 0) return 0;

    // Gentle makeup after pre-headroom scaling
    for (size_t c = 0; c < ctx->channels; ++c) {
        float *ch = ctx->outChannels[c].data();
        for (size_t i = 0; i < retrieved; ++i) {
            ch[i] *= kStretcherPostGain;
        }
    }

    applyEntryCrossfadeIfPending(ctx, retrieved);
    applyPostEffects(ctx, static_cast<int>(retrieved));

    float *dst = reinterpret_cast<float *>(rawBuffer);
    interleaveFloatWithSoftClip(ctx->outChannels, ctx->channels, retrieved, dst);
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
    if (ctx->isPrimed && ctx->stretcher) {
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
        ctx->stretcher->reset();
    } else if (ctx->vinylPrimed) {
        if (ctx->vinylLastTailFrames > 0) {
            const size_t take = std::min(ctx->vinylLastTailFrames, kXfadeFrames);
            for (size_t c = 0; c < ctx->channels; ++c) {
                std::copy_n(ctx->vinylLastTail[c].data(), take, ctx->bypassBlendTail[c].data());
            }
            ctx->bypassBlendFrames = take;
        }
        if (ctx->vinylResampler) {
            ctx->vinylResampler->reset();
        }
    } else {
        if (ctx->stretcher) ctx->stretcher->reset();
        if (ctx->vinylResampler) ctx->vinylResampler->reset();
    }

    ctx->isPrimed = false;
    ctx->vinylPrimed = false;
    ctx->vinylLastTailFrames = 0;
    ctx->pendingDiscard = 0;
    ctx->hasEntryXfade = false;
    ctx->entryXfadeFrames = 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_RubberBandNative_reset(
        JNIEnv *env, jobject /* this */, jlong handle) {
    RubberBandContext *ctx = reinterpret_cast<RubberBandContext *>(handle);
    if (ctx) {
        if (ctx->stretcher) {
            ctx->stretcher->reset();
        }
        if (ctx->vinylResampler) {
            ctx->vinylResampler->reset();
        }
        ctx->reverb.clear();
        ctx->spatializer.clear();
        ctx->isPrimed = false;
        ctx->vinylPrimed = false;
        ctx->vinylLastTailFrames = 0;
        ctx->pendingDiscard = 0;
        ctx->historyWritePos = 0;
        ctx->historyCount = 0;
        ctx->rawBypassWriteFrame = 0;
        ctx->rawBypassCount = 0;
        ctx->historyDirtyFromRaw = false;
        ctx->hasEntryXfade = false;
        ctx->entryXfadeFrames = 0;
        ctx->bypassBlendFrames = 0;
        ctx->bypassBlendOffset = 0;
    }
}
