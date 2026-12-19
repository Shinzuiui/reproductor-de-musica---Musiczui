#pragma once
#include <vector>
#include <algorithm>
#include <cmath>

class CombFilter {
    std::vector<float> buffer;
    int bufferSize = 0;
    int bufIdx = 0;
    float filterStore = 0.0f;
    float feedback = 0.5f;
    float damp = 0.5f;

public:
    void setSize(int size) {
        bufferSize = std::max(1, size);
        buffer.assign(bufferSize, 0.0f);
        bufIdx = 0;
        filterStore = 0.0f;
    }
    void setFeedback(float fb) { feedback = fb; }
    void setDamp(float val) { damp = val; }

    void clear() {
        std::fill(buffer.begin(), buffer.end(), 0.0f);
        bufIdx = 0;
        filterStore = 0.0f;
    }

    inline float process(float input) {
        float output = buffer[bufIdx];
        if (!std::isfinite(output)) output = 0.0f;
        filterStore = (output * (1.0f - damp)) + (filterStore * damp);
        if (std::fabs(filterStore) < 1e-20f) filterStore = 0.0f;
        buffer[bufIdx] = input + (filterStore * feedback);
        if (++bufIdx >= bufferSize) bufIdx = 0;
        return output;
    }
};

class AllpassFilter {
    std::vector<float> buffer;
    int bufferSize = 0;
    int bufIdx = 0;
    float feedback = 0.5f;

public:
    void setSize(int size) {
        bufferSize = std::max(1, size);
        buffer.assign(bufferSize, 0.0f);
        bufIdx = 0;
    }
    void setFeedback(float fb) { feedback = fb; }

    void clear() {
        std::fill(buffer.begin(), buffer.end(), 0.0f);
        bufIdx = 0;
    }

    inline float process(float input) {
        float bufOut = buffer[bufIdx];
        if (!std::isfinite(bufOut)) bufOut = 0.0f;
        float output = -input + bufOut;
        buffer[bufIdx] = input + (bufOut * feedback);
        if (++bufIdx >= bufferSize) bufIdx = 0;
        return output;
    }
};

class Freeverb {
    static const int numCombs = 8;
    static const int numAllpasses = 4;
    static constexpr float kPi = 3.14159265358979323846f;

    CombFilter combL[numCombs], combR[numCombs];
    AllpassFilter allpassL[numAllpasses], allpassR[numAllpasses];

    int sampleRate = 44100;
    float roomSize = 0.55f;
    float damp = 0.25f;
    float wet = 0.0f;
    float dry = 1.0f;
    float wet1 = 0.0f;
    float wet2 = 0.0f;
    float lowCutHz = 150.0f;
    float highCutHz = 6500.0f;
    float preDelayMs = 18.0f;
    float width = 0.85f;

    // 1-pole HPF at tank input (cuts sub-bass/kick mud)
    float hpAlpha = 0.0f;
    float hpPrevIn = 0.0f;
    float hpPrevOut = 0.0f;

    // 1-pole LPF on wet tank outputs (controls warmth/brightness)
    float lpAlpha = 0.5f;
    float lpStateL = 0.0f;
    float lpStateR = 0.0f;

    // Circular Pre-Delay buffer (0..80 ms)
    std::vector<float> preDelayBuf;
    int preDelayIdx = 0;
    int preDelaySamples = 0;

public:
    Freeverb() {
        setSampleRate(44100);
    }

    void setSampleRate(int sr) {
        sampleRate = std::max(8000, std::min(sr, 384000));
        const double scale = static_cast<double>(sampleRate) / 44100.0;
        const int combTuningsL[] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        const int combTuningsR[] = {1139, 1211, 1300, 1379, 1445, 1514, 1580, 1640};
        const int allpassTuningsL[] = {556, 441, 341, 225};
        const int allpassTuningsR[] = {579, 464, 364, 248};

        for (int i = 0; i < numCombs; ++i) {
            combL[i].setSize(std::max(1, static_cast<int>(combTuningsL[i] * scale + 0.5)));
            combR[i].setSize(std::max(1, static_cast<int>(combTuningsR[i] * scale + 0.5)));
        }
        for (int i = 0; i < numAllpasses; ++i) {
            allpassL[i].setSize(std::max(1, static_cast<int>(allpassTuningsL[i] * scale + 0.5)));
            allpassR[i].setSize(std::max(1, static_cast<int>(allpassTuningsR[i] * scale + 0.5)));
            allpassL[i].setFeedback(0.5f);
            allpassR[i].setFeedback(0.5f);
        }

        const int maxPreDelay = std::max(1, static_cast<int>(sampleRate * 0.085) + 2);
        preDelayBuf.assign(maxPreDelay, 0.0f);
        preDelayIdx = 0;

        updateParams();
        updateFilters();
    }

    void setRoomSize(float size) {
        roomSize = std::max(0.0f, std::min(size, 0.95f));
        updateParams();
    }

    void setDamp(float val) {
        damp = std::max(0.0f, std::min(val, 1.0f));
        updateParams();
    }

    void setWet(float val) {
        wet = std::max(0.0f, std::min(val, 1.0f));
        dry = 1.0f - (wet * 0.35f);
        updateWetMatrix();
    }

    void setAdvancedParams(
            float newRoomSize,
            float newDamp,
            float newWet,
            float newLowCutHz,
            float newHighCutHz,
            float newPreDelayMs,
            float newWidth) {
        roomSize = std::max(0.0f, std::min(newRoomSize, 0.95f));
        damp = std::max(0.0f, std::min(newDamp, 1.0f));
        wet = std::max(0.0f, std::min(newWet, 1.0f));
        lowCutHz = std::max(20.0f, std::min(newLowCutHz, 500.0f));
        highCutHz = std::max(1500.0f, std::min(newHighCutHz, 16000.0f));
        preDelayMs = std::max(0.0f, std::min(newPreDelayMs, 80.0f));
        width = std::max(0.0f, std::min(newWidth, 1.0f));
        dry = 1.0f - (wet * 0.35f);
        updateParams();
        updateFilters();
        updateWetMatrix();
    }

    void clear() {
        for (int i = 0; i < numCombs; ++i) {
            combL[i].clear();
            combR[i].clear();
        }
        for (int i = 0; i < numAllpasses; ++i) {
            allpassL[i].clear();
            allpassR[i].clear();
        }
        std::fill(preDelayBuf.begin(), preDelayBuf.end(), 0.0f);
        preDelayIdx = 0;
        hpPrevIn = 0.0f;
        hpPrevOut = 0.0f;
        lpStateL = 0.0f;
        lpStateR = 0.0f;
    }

    bool isActive() const { return wet > 0.001f; }

    void process(float* const* channels, int numFrames, int numChannels) {
        if (!isActive() || numChannels < 1) return;

        float* left = channels[0];
        float* right = (numChannels >= 2) ? channels[1] : channels[0];
        const int pdBufSize = static_cast<int>(preDelayBuf.size());

        for (int i = 0; i < numFrames; ++i) {
            const float inL = left[i];
            const float inR = right[i];
            float inputMono = (inL + inR) * 0.014f;

            // High-Pass (Low Cut) at tank input keeps sub-bass & kick clean
            float hpOut = hpAlpha * (hpPrevOut + inputMono - hpPrevIn);
            hpPrevIn = inputMono;
            hpPrevOut = (std::fabs(hpOut) < 1e-20f) ? 0.0f : hpOut;

            // Pre-Delay separates dry vocal from reverberant tail
            float tankIn = hpPrevOut;
            if (pdBufSize > 1 && preDelaySamples > 0) {
                int readIdx = preDelayIdx - preDelaySamples;
                if (readIdx < 0) readIdx += pdBufSize;
                tankIn = preDelayBuf[readIdx];
                preDelayBuf[preDelayIdx] = hpPrevOut;
                if (++preDelayIdx >= pdBufSize) preDelayIdx = 0;
            }

            float outL = 0.0f;
            float outR = 0.0f;

            for (int c = 0; c < numCombs; ++c) {
                outL += combL[c].process(tankIn);
                outR += combR[c].process(tankIn);
            }
            for (int a = 0; a < numAllpasses; ++a) {
                outL = allpassL[a].process(outL);
                outR = allpassR[a].process(outR);
            }

            // Low-Pass (High Cut) shapes tail brightness/warmth
            lpStateL += lpAlpha * (outL - lpStateL);
            lpStateR += lpAlpha * (outR - lpStateR);
            if (std::fabs(lpStateL) < 1e-20f) lpStateL = 0.0f;
            if (std::fabs(lpStateR) < 1e-20f) lpStateR = 0.0f;

            const float wL = lpStateL;
            const float wR = lpStateR;

            if (numChannels >= 2) {
                left[i]  = (inL * dry) + (wL * wet1 + wR * wet2);
                right[i] = (inR * dry) + (wR * wet1 + wL * wet2);
            } else {
                left[i]  = (inL * dry) + ((wL + wR) * 0.5f * wet);
            }
        }
    }

private:
    void updateParams() {
        for (int i = 0; i < numCombs; ++i) {
            combL[i].setFeedback(roomSize);
            combR[i].setFeedback(roomSize);
            combL[i].setDamp(damp);
            combR[i].setDamp(damp);
        }
    }

    void updateWetMatrix() {
        wet1 = wet * (width * 0.5f + 0.5f);
        wet2 = wet * ((1.0f - width) * 0.5f);
    }

    void updateFilters() {
        const float sr = static_cast<float>(sampleRate);
        const float safeLowCut = std::max(20.0f, std::min(lowCutHz, sr * 0.25f));
        const float hpRc = 1.0f / (2.0f * kPi * safeLowCut);
        const float dt = 1.0f / sr;
        hpAlpha = hpRc / (hpRc + dt);

        const float safeHighCut = std::max(500.0f, std::min(highCutHz, sr * 0.45f));
        const float lpRc = 1.0f / (2.0f * kPi * safeHighCut);
        lpAlpha = dt / (lpRc + dt);

        const int maxPd = std::max(0, static_cast<int>(preDelayBuf.size()) - 1);
        preDelaySamples = std::max(0, std::min(static_cast<int>(sr * (preDelayMs * 0.001f) + 0.5f), maxPd));
    }
};
