#pragma once
#include <vector>
#include <algorithm>
#include <cmath>
#include <cstring>
#include "fftconvolver/FFTConvolver.h"
#include "mit_kemar_e00.hpp"

#if defined(__aarch64__)
#include <arm_neon.h>
#define SPATIAL_HAS_NEON 1
#endif

/**
 * Real-time headphone 3D spatializer powered by:
 * - HiFi-LoFi/FFTConvolver (MIT License) with Mid/Side symmetry (2x FFT instead of 4x — bit-equivalent, -50% CPU)
 * - Measured MIT KEMAR diffuse-field equalized HRTFs (mit_kemar_e00.hpp, MIT License)
 * - ARM NEON SIMD mirrored-buffer FIR convolution for 8D Orbital mode
 *
 * Modes:
 * - 0: Off        (zero CPU bypass)
 * - 1: Estudio    (2nd-order 105 Hz bass-mono crossover + M/S width + Orban all-pass pseudo-stereo + air shelf)
 * - 2: Sala 3D    (real measured MIT KEMAR ±35° BRIR with directional reflections via 2x M/S FFTConvolver)
 * - 3: HRTF       (real measured anechoic MIT KEMAR ±45° HRTF via 2x M/S FFTConvolver, delay-aligned blend)
 * - 4: 8D Orbital (smooth 360° orbit interpolating real measured MIT KEMAR 0..180° e00 HRIRs + room halo)
 */
class Spatializer3D {
    static constexpr float kPi = 3.14159265358979323846f;
    static constexpr float kTwoPi = 6.28318530717958647692f;
    static constexpr int kConvChunk = 256;
    static constexpr int kMaxHrirTaps = 140;
    static constexpr int kNumHaloTaps = 6;

    struct Biquad {
        float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
        float a1 = 0.0f, a2 = 0.0f;
        float z1 = 0.0f, z2 = 0.0f;

        void reset() { z1 = 0.0f; z2 = 0.0f; }

        void setLowPass(float fs, float freq, float q) {
            const float fc = std::max(20.0f, std::min(freq, fs * 0.45f));
            const float w0 = kTwoPi * fc / fs;
            const float cosw = std::cos(w0);
            const float alpha = std::sin(w0) / (2.0f * q);
            const float a0 = 1.0f + alpha;
            b0 = ((1.0f - cosw) * 0.5f) / a0;
            b1 = (1.0f - cosw) / a0;
            b2 = b0;
            a1 = (-2.0f * cosw) / a0;
            a2 = (1.0f - alpha) / a0;
        }

        void setHighPass(float fs, float freq, float q) {
            const float fc = std::max(20.0f, std::min(freq, fs * 0.45f));
            const float w0 = kTwoPi * fc / fs;
            const float cosw = std::cos(w0);
            const float alpha = std::sin(w0) / (2.0f * q);
            const float a0 = 1.0f + alpha;
            b0 = ((1.0f + cosw) * 0.5f) / a0;
            b1 = -(1.0f + cosw) / a0;
            b2 = b0;
            a1 = (-2.0f * cosw) / a0;
            a2 = (1.0f - alpha) / a0;
        }

        void setHighShelf(float fs, float freq, float gainDb, float slope = 0.75f) {
            const float fc = std::max(100.0f, std::min(freq, fs * 0.45f));
            const float a = std::pow(10.0f, gainDb / 40.0f);
            const float w0 = kTwoPi * fc / fs;
            const float cosw = std::cos(w0);
            const float sinw = std::sin(w0);
            const float alpha = (sinw * 0.5f) * std::sqrt(std::max(0.0f, (a + 1.0f / a) * (1.0f / slope - 1.0f) + 2.0f));
            const float twoSqrtAAlpha = 2.0f * std::sqrt(a) * alpha;
            const float a0 = (a + 1.0f) - (a - 1.0f) * cosw + twoSqrtAAlpha;
            b0 = (a * ((a + 1.0f) + (a - 1.0f) * cosw + twoSqrtAAlpha)) / a0;
            b1 = (-2.0f * a * ((a - 1.0f) + (a + 1.0f) * cosw)) / a0;
            b2 = (a * ((a + 1.0f) + (a - 1.0f) * cosw - twoSqrtAAlpha)) / a0;
            a1 = (2.0f * ((a - 1.0f) - (a + 1.0f) * cosw)) / a0;
            a2 = ((a + 1.0f) - (a - 1.0f) * cosw - twoSqrtAAlpha) / a0;
        }

        inline float process(float x) {
            const float y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            if (std::fabs(z1) < 1e-20f) z1 = 0.0f;
            if (std::fabs(z2) < 1e-20f) z2 = 0.0f;
            return y;
        }
    };

    struct AllPass1 {
        float coeff = 0.5f;
        float xPrev = 0.0f;
        float yPrev = 0.0f;

        void setFrequency(float fs, float freq) {
            const float fc = std::max(40.0f, std::min(freq, fs * 0.45f));
            const float t = std::tan(kPi * fc / fs);
            coeff = (t - 1.0f) / (t + 1.0f);
        }

        void reset() { xPrev = 0.0f; yPrev = 0.0f; }

        inline float process(float x) {
            const float y = coeff * x + xPrev - coeff * yPrev;
            xPrev = x;
            yPrev = (std::fabs(y) < 1e-20f) ? 0.0f : y;
            return yPrev;
        }
    };

    int sampleRate = 48000;
    int mode = 0;
    float intensity = 0.65f;
    float smoothIntensity = 0.65f;
    float lastAppliedIntensity = -1.0f;

    // 2nd-order Butterworth crossovers:
    // - 105 Hz for Estudio / 8D Orbital (tight sub-bass, wide vocals)
    // - 220 Hz for KEMAR convolvers (bridges compact 128/140-tap FIR low-end roll-off)
    Biquad bassLpL, bassLpR;
    Biquad bassLpConvL, bassLpConvR;

    // Orban / Lauridsen 3-stage all-pass pseudo-stereo network
    AllPass1 apMid[3];
    // Air shelf on Side for Estudio
    Biquad sideAir;

    // Normalized active KEMAR horizontal plane (37 azimuths: 0..180 deg, 5 deg step)
    int kemarTaps = mit_kemar::kTaps48;
    float kemarLeft[mit_kemar::kAzimuthCount][kMaxHrirTaps] = {};
    float kemarRight[mit_kemar::kAzimuthCount][kMaxHrirTaps] = {};
    int kemarDirectDelay = 16;

    // Mid/Side decomposed IRs (exact symmetry: H_mid = H_ipsi + H_contra, H_side = H_ipsi - H_contra)
    // Halves FFTConvolver instances from 4 -> 2 with bit-equivalent stereo binaural output.
    std::vector<float> brirMid;
    std::vector<float> brirSide;
    std::vector<float> hrtfMid;
    std::vector<float> hrtfSide;

    // 2x Partitioned FFTConvolver instances each for Sala 3D (BRIR) and HRTF (anechoic KEMAR ±45°)
    fftconvolver::FFTConvolver roomConvM, roomConvS;
    fftconvolver::FFTConvolver hrtfConvM, hrtfConvS;

    // Pre-allocated chunk scratch buffers (zero heap allocation inside process())
    float lowScratch[kConvChunk] = {};
    float hiInL[kConvChunk] = {};
    float hiInR[kConvChunk] = {};
    float midIn[kConvChunk] = {};
    float sideIn[kConvChunk] = {};
    float tmpM[kConvChunk] = {};
    float tmpS[kConvChunk] = {};

    // Delay-aligned dry + low-band rings for comb-free, phase-aligned blend with KEMAR convolvers
    static constexpr int kDryRingLen = 64;
    float dryRingL[kDryRingLen] = {};
    float dryRingR[kDryRingLen] = {};
    float dryLowRing[kDryRingLen] = {};
    int dryRingIdx = 0;

    // Mode 4: 8D Orbital mirrored contiguous buffer + pre-reversed taps for NEON SIMD dot products
    float orbitPhase = 0.0f;
    float orbitFirHist[2 * kMaxHrirTaps] = {};
    int orbitFirIdx = 0;
    float orbitTapLRev[kMaxHrirTaps] = {};
    float orbitTapRRev[kMaxHrirTaps] = {};
    int orbitUpdateCounter = 0;
    Biquad haloHp, haloLp;
    std::vector<float> haloDelay;
    int haloIdx = 0;
    int haloTaps[kNumHaloTaps] = {540, 790, 1090, 1380, 1680, 1980};

public:
    Spatializer3D() {
        setSampleRate(48000);
    }

    void setSampleRate(int sr) {
        sampleRate = std::max(8000, std::min(sr, 384000));
        const float fs = static_cast<float>(sampleRate);

        bassLpL.setLowPass(fs, 105.0f, 0.7071f);
        bassLpR.setLowPass(fs, 105.0f, 0.7071f);
        bassLpConvL.setLowPass(fs, 220.0f, 0.7071f);
        bassLpConvR.setLowPass(fs, 220.0f, 0.7071f);

        apMid[0].setFrequency(fs, 260.0f);
        apMid[1].setFrequency(fs, 980.0f);
        apMid[2].setFrequency(fs, 3600.0f);

        haloHp.setHighPass(fs, 260.0f, 0.7071f);
        haloLp.setLowPass(fs, 5200.0f, 0.7071f);

        const float haloMs[kNumHaloTaps] = {11.3f, 16.5f, 22.7f, 28.9f, 35.1f, 41.3f};
        for (int i = 0; i < kNumHaloTaps; ++i) {
            haloTaps[i] = std::max(2, static_cast<int>(fs * (haloMs[i] * 0.001f) + 0.5f));
        }
        haloDelay.assign(haloTaps[kNumHaloTaps - 1] + 16, 0.0f);
        haloIdx = 0;

        loadKemarHorizontalPlane(sampleRate);
        buildConvolverImpulseResponses(fs);
        initConvolvers();

        lastAppliedIntensity = -1.0f;
        sideAir.setHighShelf(fs, 4800.0f, 1.0f * intensity, 0.7f);
        clearBuffers();
        clearStates();
    }

    void setParams(int newMode, float newIntensity) {
        const int clampedMode = std::max(0, std::min(newMode, 4));
        if (clampedMode != mode) {
            mode = clampedMode;
            if (mode == 2) {
                initRoomConvolvers();
                clearDryRing();
            } else if (mode == 3) {
                initHrtfConvolvers();
                clearDryRing();
            } else if (mode == 4) {
                orbitPhase = 0.0f;
                orbitUpdateCounter = 0;
                std::memset(orbitFirHist, 0, sizeof(orbitFirHist));
                orbitFirIdx = 0;
                std::fill(haloDelay.begin(), haloDelay.end(), 0.0f);
                haloIdx = 0;
            }
        }
        intensity = std::max(0.0f, std::min(newIntensity, 1.0f));
    }

    bool isActive() const {
        return mode != 0 && intensity > 0.001f;
    }

    void clear() {
        clearBuffers();
        clearStates();
        if (mode == 2) {
            initRoomConvolvers();
        } else if (mode == 3) {
            initHrtfConvolvers();
        }
    }

    void process(float* const* channels, int numFrames, int numChannels) {
        if (!isActive() || numChannels < 2 || numFrames <= 0) return;

        float* left = channels[0];
        float* right = channels[1];
        const float fs = static_cast<float>(sampleRate);
        const float targetInt = intensity;

        if (std::fabs(targetInt - lastAppliedIntensity) > 0.01f) {
            sideAir.setHighShelf(fs, 4800.0f, 1.0f * targetInt, 0.7f);
            lastAppliedIntensity = targetInt;
        }

        if (mode == 1) {
            processEstudio(left, right, numFrames, targetInt);
        } else if (mode == 2) {
            processRoomBrir(left, right, numFrames, targetInt);
        } else if (mode == 3) {
            processHrtfKemar(left, right, numFrames, targetInt);
        } else {
            processOrbit8DKemar(left, right, numFrames, fs, targetInt);
        }
    }

private:
    void loadKemarHorizontalPlane(int sr) {
        const bool use44 = (sr <= 45000);
        const int srcSr = use44 ? 44100 : 48000;
        const int srcTaps = use44 ? mit_kemar::kTaps44 : mit_kemar::kTaps48;
        const bool needResample = (sr != 44100 && sr != 48000);
        kemarTaps = needResample
                ? std::max(32, std::min(kMaxHrirTaps, static_cast<int>(srcTaps * (static_cast<double>(sr) / srcSr) + 0.5)))
                : srcTaps;

        for (int a = 0; a < mit_kemar::kAzimuthCount; ++a) {
            for (int t = 0; t < kMaxHrirTaps; ++t) {
                kemarLeft[a][t] = 0.0f;
                kemarRight[a][t] = 0.0f;
            }
            const int16_t* srcL = use44 ? mit_kemar::kDiffuse44[a].left : mit_kemar::kDiffuse48[a].left;
            const int16_t* srcR = use44 ? mit_kemar::kDiffuse44[a].right : mit_kemar::kDiffuse48[a].right;
            const float scale = 1.0f / 32768.0f;

            if (!needResample) {
                for (int t = 0; t < srcTaps; ++t) {
                    kemarLeft[a][t] = static_cast<float>(srcL[t]) * scale;
                    kemarRight[a][t] = static_cast<float>(srcR[t]) * scale;
                }
            } else {
                const double ratio = static_cast<double>(srcSr) / static_cast<double>(sr);
                for (int t = 0; t < kemarTaps; ++t) {
                    const double pos = t * ratio;
                    const int i0 = std::min(srcTaps - 1, static_cast<int>(pos));
                    const int i1 = std::min(srcTaps - 1, i0 + 1);
                    const float frac = static_cast<float>(pos - i0);
                    kemarLeft[a][t] = (srcL[i0] * (1.0f - frac) + srcL[i1] * frac) * scale;
                    kemarRight[a][t] = (srcR[i0] * (1.0f - frac) + srcR[i1] * frac) * scale;
                }
            }
        }

        // Normalize pair energy using +45 deg reference (right[] = ipsi, left[] = contra)
        float refEnergy = 0.0f;
        for (int t = 0; t < kemarTaps; ++t) {
            const float l = kemarLeft[9][t];
            const float r = kemarRight[9][t];
            refEnergy += l * l + r * r;
        }
        const float norm = (refEnergy > 1e-8f) ? (0.90f / std::sqrt(refEnergy)) : 1.0f;
        for (int a = 0; a < mit_kemar::kAzimuthCount; ++a) {
            for (int t = 0; t < kemarTaps; ++t) {
                kemarLeft[a][t] *= norm;
                kemarRight[a][t] *= norm;
            }
        }

        int peakIdx = 0;
        float peakVal = 0.0f;
        for (int t = 0; t < kemarTaps; ++t) {
            const float v = std::fabs(kemarRight[9][t]);
            if (v > peakVal) {
                peakVal = v;
                peakIdx = t;
            }
        }
        kemarDirectDelay = std::max(0, std::min(peakIdx, kDryRingLen - 2));
    }

    void buildConvolverImpulseResponses(float fs) {
        // 1. Anechoic MIT KEMAR ±45° (index 9) decomposed into exact Mid/Side IRs
        hrtfMid.assign(kemarTaps, 0.0f);
        hrtfSide.assign(kemarTaps, 0.0f);
        for (int t = 0; t < kemarTaps; ++t) {
            const float ipsi = kemarRight[9][t];
            const float contra = kemarLeft[9][t];
            hrtfMid[t] = ipsi + contra;
            hrtfSide[t] = ipsi - contra;
        }

        // 2. Binaural Room Impulse Response (BRIR) for Mode 2 (Sala 3D):
        // Direct ±35° MIT KEMAR (index 7) + directional side/corner/rear reflections
        // decomposed into exact Mid/Side BRIRs for 2x FFTConvolver (-50% CPU).
        const int brirLen = std::max(1024, std::min(2560, static_cast<int>(fs * 0.044f) + kemarTaps));
        std::vector<float> brirIpsi(brirLen, 0.0f);
        std::vector<float> brirContra(brirLen, 0.0f);

        auto stampSpeaker = [&](int delaySamples, int azIdx, bool sameSide, float gain) {
            const int safeAz = std::max(0, std::min(azIdx, mit_kemar::kAzimuthCount - 1));
            for (int t = 0; t < kemarTaps; ++t) {
                const int dst = delaySamples + t;
                if (dst >= brirLen) break;
                const float ipsiTap = kemarRight[safeAz][t] * gain;
                const float contraTap = kemarLeft[safeAz][t] * gain;
                if (sameSide) {
                    brirIpsi[dst] += ipsiTap;
                    brirContra[dst] += contraTap;
                } else {
                    brirIpsi[dst] += contraTap;
                    brirContra[dst] += ipsiTap;
                }
            }
        };

        stampSpeaker(0, 7, true, 1.0f);

        struct ReflectionSpec { float ms; int azIdx; bool sameSide; float gain; };
        const ReflectionSpec refs[] = {
            { 11.5f, 16, true,   0.32f }, // Side wall (+80°)
            { 16.8f, 19, false, -0.25f }, // Opposite side wall (-95°)
            { 23.4f, 25, true,   0.22f }, // Rear corner (+125°)
            { 29.8f, 29, false, -0.18f }, // Opposite rear (-145°)
            { 36.2f, 33, true,   0.15f }, // Back wall (+165°)
            { 40.5f, 35, false, -0.11f }  // Rear diffuse (-175°)
        };
        for (const auto& r : refs) {
            const int d = std::max(1, static_cast<int>(fs * (r.ms * 0.001f) + 0.5f));
            stampSpeaker(d, r.azIdx, r.sameSide, r.gain);
        }

        float brirEnergy = 0.0f;
        for (int t = 0; t < brirLen; ++t) {
            brirEnergy += brirIpsi[t] * brirIpsi[t] + brirContra[t] * brirContra[t];
        }
        const float brirNorm = (brirEnergy > 1e-8f) ? (0.94f / std::sqrt(brirEnergy)) : 1.0f;

        brirMid.assign(brirLen, 0.0f);
        brirSide.assign(brirLen, 0.0f);
        for (int t = 0; t < brirLen; ++t) {
            const float ip = brirIpsi[t] * brirNorm;
            const float ct = brirContra[t] * brirNorm;
            brirMid[t] = ip + ct;
            brirSide[t] = ip - ct;
        }
    }

    void initRoomConvolvers() {
        if (brirMid.empty() || brirSide.empty()) return;
        roomConvM.init(256, brirMid.data(), brirMid.size());
        roomConvS.init(256, brirSide.data(), brirSide.size());
    }

    void initHrtfConvolvers() {
        if (hrtfMid.empty() || hrtfSide.empty()) return;
        hrtfConvM.init(128, hrtfMid.data(), hrtfMid.size());
        hrtfConvS.init(128, hrtfSide.data(), hrtfSide.size());
    }

    void initConvolvers() {
        initRoomConvolvers();
        initHrtfConvolvers();
    }

    void processEstudio(float* left, float* right, int numFrames, float targetInt) {
        const float smoothCoeff = 0.0025f;
        for (int i = 0; i < numFrames; ++i) {
            smoothIntensity += smoothCoeff * (targetInt - smoothIntensity);
            const float amt = smoothIntensity;

            const float inL = left[i];
            const float inR = right[i];
            const float lpL = bassLpL.process(inL);
            const float lpR = bassLpR.process(inR);
            const float lowMono = 0.5f * (lpL + lpR);
            const float hiL = inL - lpL;
            const float hiR = inR - lpR;

            const float mid = 0.5f * (hiL + hiR);
            const float side = 0.5f * (hiL - hiR);
            const float apM = apMid[2].process(apMid[1].process(apMid[0].process(mid)));

            const float sideGain = 1.0f + 0.68f * amt;
            const float shapedSide = sideAir.process(side * sideGain + apM * (0.14f * amt));
            // Loudness-matched attenuation prevents peak boost & saturation into soft limiter
            const float makeup = 1.0f / (1.0f + 0.24f * amt);

            left[i] = (lowMono + mid + shapedSide) * makeup;
            right[i] = (lowMono + mid - shapedSide) * makeup;
        }
    }

    void processRoomBrir(float* left, float* right, int numFrames, float targetInt) {
        processConvolverMode(
                left, right, numFrames, targetInt,
                roomConvM, roomConvS,
                /*addSubtleStereoSpread=*/true,
                /*wetScale=*/0.82f
        );
    }

    void processHrtfKemar(float* left, float* right, int numFrames, float targetInt) {
        processConvolverMode(
                left, right, numFrames, targetInt,
                hrtfConvM, hrtfConvS,
                /*addSubtleStereoSpread=*/false,
                /*wetScale=*/0.80f
        );
    }

    void processConvolverMode(
            float* left,
            float* right,
            int numFrames,
            float targetInt,
            fftconvolver::FFTConvolver& convM,
            fftconvolver::FFTConvolver& convS,
            bool addSubtleStereoSpread,
            float wetScale) {
        const float smoothCoeff = 0.0025f;
        int offset = 0;
        while (offset < numFrames) {
            const int chunk = std::min(kConvChunk, numFrames - offset);
            for (int i = 0; i < chunk; ++i) {
                const float inL = left[offset + i];
                const float inR = right[offset + i];
                const float lpL = bassLpConvL.process(inL);
                const float lpR = bassLpConvR.process(inR);
                lowScratch[i] = 0.5f * (lpL + lpR);
                float hL = inL - lpL;
                float hR = inR - lpR;

                float mid = 0.5f * (hL + hR);
                float side = 0.5f * (hL - hR);
                if (addSubtleStereoSpread) {
                    const float apM = apMid[2].process(apMid[1].process(apMid[0].process(mid)));
                    side = side * 1.10f + apM * 0.12f;
                    hL = mid + side;
                    hR = mid - side;
                }
                hiInL[i] = hL;
                hiInR[i] = hR;
                midIn[i] = mid;
                sideIn[i] = side;
            }

            // Exact symmetric binaural convolution in 2 FFT passes instead of 4
            convM.process(midIn, tmpM, static_cast<size_t>(chunk));
            convS.process(sideIn, tmpS, static_cast<size_t>(chunk));

            for (int i = 0; i < chunk; ++i) {
                smoothIntensity += smoothCoeff * (targetInt - smoothIntensity);
                const float amt = smoothIntensity;

                dryRingL[dryRingIdx] = hiInL[i];
                dryRingR[dryRingIdx] = hiInR[i];
                dryLowRing[dryRingIdx] = lowScratch[i];
                int rd = dryRingIdx - kemarDirectDelay;
                if (rd < 0) rd += kDryRingLen;
                const float dryL = dryRingL[rd];
                const float dryR = dryRingR[rd];
                const float lowAligned = dryLowRing[rd] * (1.0f + 0.08f * amt);
                if (++dryRingIdx >= kDryRingLen) dryRingIdx = 0;

                const float wetL = (tmpM[i] + tmpS[i]) * wetScale;
                const float wetR = (tmpM[i] - tmpS[i]) * wetScale;

                left[offset + i] = lowAligned + dryL * (1.0f - amt) + wetL * amt;
                right[offset + i] = lowAligned + dryR * (1.0f - amt) + wetR * amt;
            }
            offset += chunk;
        }
    }

    void updateOrbitKemarTaps(float azDeg) {
        float a = std::fmod(azDeg + 180.0f, 360.0f);
        if (a < 0.0f) a += 360.0f;
        a -= 180.0f;

        const bool mirrorLeft = (a < 0.0f);
        const float absAz = std::fabs(a);
        const float fIdx = absAz / 5.0f;
        const int i0 = std::max(0, std::min(mit_kemar::kAzimuthCount - 1, static_cast<int>(fIdx)));
        const int i1 = std::max(0, std::min(mit_kemar::kAzimuthCount - 1, i0 + 1));
        const float frac = fIdx - static_cast<float>(i0);
        const float oneMinus = 1.0f - frac;

        // Pre-reverse taps once per update so inner FIR loop runs linearly forward with NEON SIMD
        for (int t = 0; t < kemarTaps; ++t) {
            const float lVal = kemarLeft[i0][t] * oneMinus + kemarLeft[i1][t] * frac;
            const float rVal = kemarRight[i0][t] * oneMinus + kemarRight[i1][t] * frac;
            const int dst = (kemarTaps - 1) - t;
            if (mirrorLeft) {
                orbitTapLRev[dst] = rVal;
                orbitTapRRev[dst] = lVal;
            } else {
                orbitTapLRev[dst] = lVal;
                orbitTapRRev[dst] = rVal;
            }
        }
    }

    void processOrbit8DKemar(float* left, float* right, int numFrames, float fs, float targetInt) {
        const float smoothCoeff = 0.0025f;
        const float orbitInc = kTwoPi * (0.10f + 0.04f * targetInt) / fs;
        const int bufLen = static_cast<int>(haloDelay.size());
        const int taps = kemarTaps;

        for (int i = 0; i < numFrames; ++i) {
            smoothIntensity += smoothCoeff * (targetInt - smoothIntensity);
            const float amt = smoothIntensity;

            orbitPhase += orbitInc;
            if (orbitPhase >= kTwoPi) orbitPhase -= kTwoPi;

            if (orbitUpdateCounter == 0) {
                updateOrbitKemarTaps(orbitPhase * (180.0f / kPi));
                orbitUpdateCounter = 8;
            }
            --orbitUpdateCounter;

            const float inL = left[i];
            const float inR = right[i];
            const float lpL = bassLpL.process(inL);
            const float lpR = bassLpR.process(inR);
            const float lowMono = 0.5f * (lpL + lpR);
            const float hiL = inL - lpL;
            const float hiR = inR - lpR;

            const float orbitSrc = 0.5f * (hiL + hiR);
            // Mirrored double-buffer write gives a contiguous linear window with zero wrap branches
            orbitFirHist[orbitFirIdx] = orbitSrc;
            orbitFirHist[orbitFirIdx + taps] = orbitSrc;
            const float* hist = &orbitFirHist[orbitFirIdx + 1];

            float wetL = 0.0f;
            float wetR = 0.0f;
#if defined(SPATIAL_HAS_NEON)
            int t = 0;
            float32x4_t accL = vdupq_n_f32(0.0f);
            float32x4_t accR = vdupq_n_f32(0.0f);
            const int limit = taps - 3;
            for (; t < limit; t += 4) {
                const float32x4_t x = vld1q_f32(hist + t);
                accL = vmlaq_f32(accL, x, vld1q_f32(orbitTapLRev + t));
                accR = vmlaq_f32(accR, x, vld1q_f32(orbitTapRRev + t));
            }
            wetL = vaddvq_f32(accL);
            wetR = vaddvq_f32(accR);
            for (; t < taps; ++t) {
                wetL += hist[t] * orbitTapLRev[t];
                wetR += hist[t] * orbitTapRRev[t];
            }
#else
            for (int t = 0; t < taps; ++t) {
                const float s = hist[t];
                wetL += s * orbitTapLRev[t];
                wetR += s * orbitTapRRev[t];
            }
#endif
            if (++orbitFirIdx >= taps) orbitFirIdx = 0;

            haloDelay[haloIdx] = haloLp.process(haloHp.process(orbitSrc));
            auto readHalo = [&](int tap) -> float {
                int idx = haloIdx - tap;
                if (idx < 0) idx += bufLen;
                return haloDelay[idx];
            };
            const float haloL = 0.34f * readHalo(haloTaps[0]) - 0.26f * readHalo(haloTaps[2]) + 0.18f * readHalo(haloTaps[4]);
            const float haloR = 0.34f * readHalo(haloTaps[1]) - 0.26f * readHalo(haloTaps[3]) + 0.18f * readHalo(haloTaps[5]);
            if (++haloIdx >= bufLen) haloIdx = 0;

            const float sideKeep = 0.28f * (hiL - hiR);
            const float orbL = wetL * 1.18f + sideKeep + haloL * 0.26f;
            const float orbR = wetR * 1.18f - sideKeep + haloR * 0.26f;

            const float pan = std::sin(orbitPhase) * amt;
            const float bassL = lowMono * (1.0f - std::max(0.0f, pan) * 0.16f);
            const float bassR = lowMono * (1.0f - std::max(0.0f, -pan) * 0.16f);

            left[i] = bassL + hiL * (1.0f - amt) + orbL * amt;
            right[i] = bassR + hiR * (1.0f - amt) + orbR * amt;
        }
    }

    void clearDryRing() {
        std::memset(dryRingL, 0, sizeof(dryRingL));
        std::memset(dryRingR, 0, sizeof(dryRingR));
        std::memset(dryLowRing, 0, sizeof(dryLowRing));
        dryRingIdx = 0;
    }

    void clearBuffers() {
        clearDryRing();
        std::memset(orbitFirHist, 0, sizeof(orbitFirHist));
        orbitFirIdx = 0;
        orbitUpdateCounter = 0;
        std::fill(haloDelay.begin(), haloDelay.end(), 0.0f);
        haloIdx = 0;
    }

    void clearStates() {
        bassLpL.reset();
        bassLpR.reset();
        bassLpConvL.reset();
        bassLpConvR.reset();
        for (int i = 0; i < 3; ++i) apMid[i].reset();
        sideAir.reset();
        haloHp.reset();
        haloLp.reset();
    }
};
