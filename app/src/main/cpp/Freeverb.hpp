#pragma once
#include <vector>
#include <algorithm>

class CombFilter {
    std::vector<float> buffer;
    int bufferSize = 0;
    int bufIdx = 0;
    float filterStore = 0.0f;
    float feedback = 0.5f;
    float damp = 0.5f;

public:
    void setSize(int size) {
        bufferSize = size;
        buffer.assign(size, 0.0f);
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
        filterStore = (output * (1.0f - damp)) + (filterStore * damp);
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
        bufferSize = size;
        buffer.assign(size, 0.0f);
        bufIdx = 0;
    }
    void setFeedback(float fb) { feedback = fb; }

    void clear() {
        std::fill(buffer.begin(), buffer.end(), 0.0f);
        bufIdx = 0;
    }

    inline float process(float input) {
        float bufOut = buffer[bufIdx];
        float output = -input + bufOut;
        buffer[bufIdx] = input + (bufOut * feedback);
        if (++bufIdx >= bufferSize) bufIdx = 0;
        return output;
    }
};

class Freeverb {
    static const int numCombs = 8;
    static const int numAllpasses = 4;

    CombFilter combL[numCombs], combR[numCombs];
    AllpassFilter allpassL[numAllpasses], allpassR[numAllpasses];

    float roomSize = 0.5f;
    float damp = 0.2f;
    float wet = 0.0f;
    float dry = 1.0f;

public:
    Freeverb() {
        setSampleRate(44100);
    }

    void setSampleRate(int sampleRate) {
        const int clampedRate = std::max(8000, std::min(sampleRate, 384000));
        const double scale = static_cast<double>(clampedRate) / 44100.0;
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
        updateParams();
    }

    void setRoomSize(float size) {
        roomSize = std::max(0.0f, std::min(size, 0.98f));
        updateParams();
    }

    void setDamp(float val) {
        damp = std::max(0.0f, std::min(val, 1.0f));
        updateParams();
    }

    void setWet(float val) {
        wet = std::max(0.0f, std::min(val, 1.0f));
        dry = 1.0f - (wet * 0.5f);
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
    }

    bool isActive() const { return wet > 0.001f; }

    void process(float* const* channels, int numFrames, int numChannels) {
        if (!isActive() || numChannels < 1) return;

        float* left = channels[0];
        float* right = (numChannels >= 2) ? channels[1] : channels[0];

        for (int i = 0; i < numFrames; ++i) {
            float inL = left[i];
            float inR = right[i];
            float inputMono = (inL + inR) * 0.015f;

            float outL = 0.0f;
            float outR = 0.0f;

            for (int c = 0; c < numCombs; ++c) {
                outL += combL[c].process(inputMono);
                outR += combR[c].process(inputMono);
            }
            for (int a = 0; a < numAllpasses; ++a) {
                outL = allpassL[a].process(outL);
                outR = allpassR[a].process(outR);
            }

            if (numChannels >= 2) {
                left[i]  = (inL * dry) + (outL * wet);
                right[i] = (inR * dry) + (outR * wet);
            } else {
                // Mezcla ambos tanques de eco en el único canal disponible (Mono)
                left[i]  = (inL * dry) + ((outL + outR) * 0.5f * wet);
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
};