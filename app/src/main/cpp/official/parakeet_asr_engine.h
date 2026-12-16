#pragma once

#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

namespace parakeet {

struct WindowMetrics {
    double melMs = 0.0;
    double encMs = 0.0;
    double decMs = 0.0;
};

struct WindowResult {
    std::vector<int32_t> tokens;
    WindowMetrics metrics;
    bool ok = false;
    std::string error;
};

class ParakeetAsrEngine {
public:
    ParakeetAsrEngine() = default;
    ~ParakeetAsrEngine();

    ParakeetAsrEngine(const ParakeetAsrEngine&) = delete;
    ParakeetAsrEngine& operator=(const ParakeetAsrEngine&) = delete;

    bool Initialize(const std::string& modelDir, const std::string& nativeLibDir, int threads);
    WindowResult TranscribeWindow(const float* samples, int numSamples);
    void Release();

    bool IsInitialized() const { return initialized_; }
    int GetMaxWindowSamples() const { return maxWindowSamples_; }
    double GetModelLoadTimeMs() const { return modelLoadTimeMs_; }
    std::string GetLastError() const { return lastError_; }

private:
    struct Impl;
    Impl* impl_ = nullptr;
    bool initialized_ = false;
    int maxWindowSamples_ = 160000;
    double modelLoadTimeMs_ = 0.0;
    std::string lastError_;
    mutable std::mutex mutex_;
};

}  // namespace parakeet
