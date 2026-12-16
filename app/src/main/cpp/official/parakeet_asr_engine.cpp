// Derived from official litert-community/parakeet-redux redux_asr_runner_b.cc (Apache License 2.0)
// Adapted as an in-process library for Android JNI.

#include "parakeet_asr_engine.h"

#include <android/log.h>
#include <sys/stat.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

#include "litert/c/litert_common.h"
#include "litert/c/litert_compiled_model.h"
#include "litert/c/litert_environment.h"
#include "litert/c/litert_environment_options.h"
#include "litert/c/litert_layout.h"
#include "litert/c/litert_model.h"
#include "litert/c/litert_model_types.h"
#include "litert/c/litert_opaque_options.h"
#include "litert/c/litert_options.h"
#include "litert/c/litert_tensor_buffer.h"
#include "litert/c/litert_tensor_buffer_requirements.h"
#include "litert/c/litert_tensor_buffer_types.h"

#define LOG_TAG "ParakeetNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace parakeet {
namespace {

using Clock = std::chrono::steady_clock;

constexpr int kVocab = 8193;       // 8192 tokens + blank (8192)
constexpr int kBlank = 8192;
constexpr int kEos = 3;
constexpr int kDurations = 5;      // 0..4
constexpr int kMaxSymbols = 10;
constexpr int kT30 = 375;
constexpr int kMinWindowSamples = 320;

double Ms(Clock::time_point a, Clock::time_point b) {
    return std::chrono::duration<double, std::milli>(b - a).count();
}

bool FileExists(const std::string& path) {
    struct stat st {};
    return ::stat(path.c_str(), &st) == 0 && S_ISREG(st.st_mode);
}

void DeleteCStringPayload(void* p) {
    delete[] static_cast<char*>(p);
}

bool AddToml(LiteRtOptions options, const char* identifier, const std::string& toml, std::string& err) {
    char* payload = new char[toml.size() + 1];
    std::memcpy(payload, toml.data(), toml.size());
    payload[toml.size()] = '\0';
    LiteRtOpaqueOptions opaque = nullptr;
    LiteRtStatus st = LiteRtCreateOpaqueOptions(identifier, payload, DeleteCStringPayload, &opaque);
    if (st != kLiteRtStatusOk) {
        delete[] payload;
        err = std::string("LiteRtCreateOpaqueOptions failed: ") + LiteRtGetStatusString(st);
        return false;
    }
    st = LiteRtAddOpaqueOptions(options, opaque);
    if (st != kLiteRtStatusOk) {
        err = std::string("LiteRtAddOpaqueOptions failed: ") + LiteRtGetStatusString(st);
        return false;
    }
    return true;
}

struct Sig {
    LiteRtParamIndex index = 0;
    std::string key;
    std::vector<std::string> in_names;
    std::vector<std::string> out_names;
    std::vector<LiteRtRankedTensorType> in_types;
    std::vector<LiteRtRankedTensorType> out_types;
    std::vector<size_t> in_elems;
    std::vector<size_t> out_elems;
    std::vector<LiteRtTensorBuffer> ins;
    std::vector<LiteRtTensorBuffer> outs;

    int In(const std::vector<std::string>& names) const {
        for (const auto& n : names) {
            for (size_t i = 0; i < in_names.size(); ++i) {
                if (in_names[i] == n) return static_cast<int>(i);
            }
        }
        return -1;
    }

    int Out(const std::vector<std::string>& names) const {
        for (const auto& n : names) {
            for (size_t i = 0; i < out_names.size(); ++i) {
                if (out_names[i] == n) return static_cast<int>(i);
            }
        }
        return -1;
    }
};

struct ModelHolder {
    std::string path;
    std::string role;
    LiteRtModel model = nullptr;
    LiteRtOptions opts = nullptr;
    LiteRtCompiledModel cm = nullptr;
    std::vector<Sig> sigs;

    Sig* FindSig(const std::string& key) {
        for (auto& s : sigs) {
            if (s.key == key) return &s;
        }
        if (key.empty() && sigs.size() == 1) return &sigs[0];
        return nullptr;
    }
};

int Pick(const Sig& s, bool input, const std::vector<std::string>& names, size_t elems) {
    int i = input ? s.In(names) : s.Out(names);
    if (i < 0) {
        const auto& e = input ? s.in_elems : s.out_elems;
        int hit = -1;
        int n = 0;
        for (size_t k = 0; k < e.size(); ++k) {
            if (e[k] == elems) {
                hit = static_cast<int>(k);
                ++n;
            }
        }
        if (n == 1) i = hit;
    }
    if (i < 0 || (input ? s.in_elems[i] : s.out_elems[i]) != elems) {
        return -1;
    }
    return i;
}

bool WriteBuffer(LiteRtTensorBuffer b, const void* src, size_t bytes, std::string& err) {
    void* h = nullptr;
    LiteRtStatus st = LiteRtLockTensorBuffer(b, &h, kLiteRtTensorBufferLockModeWrite);
    if (st != kLiteRtStatusOk) {
        err = std::string("LiteRtLockTensorBuffer(write) failed: ") + LiteRtGetStatusString(st);
        return false;
    }
    std::memcpy(h, src, bytes);
    st = LiteRtUnlockTensorBuffer(b);
    if (st != kLiteRtStatusOk) {
        err = std::string("LiteRtUnlockTensorBuffer(write) failed: ") + LiteRtGetStatusString(st);
        return false;
    }
    return true;
}

bool ReadBuffer(LiteRtTensorBuffer b, void* dst, size_t bytes, std::string& err) {
    void* h = nullptr;
    LiteRtStatus st = LiteRtLockTensorBuffer(b, &h, kLiteRtTensorBufferLockModeRead);
    if (st != kLiteRtStatusOk) {
        err = std::string("LiteRtLockTensorBuffer(read) failed: ") + LiteRtGetStatusString(st);
        return false;
    }
    std::memcpy(dst, h, bytes);
    st = LiteRtUnlockTensorBuffer(b);
    if (st != kLiteRtStatusOk) {
        err = std::string("LiteRtUnlockTensorBuffer(read) failed: ") + LiteRtGetStatusString(st);
        return false;
    }
    return true;
}

bool RunModel(ModelHolder& m, Sig& s, std::string& err) {
    LiteRtStatus st = LiteRtRunCompiledModel(
        m.cm, s.index, s.ins.size(), s.ins.data(), s.outs.size(), s.outs.data());
    if (st != kLiteRtStatusOk) {
        err = std::string("LiteRtRunCompiledModel(") + m.role + ") failed: " + LiteRtGetStatusString(st);
        return false;
    }
    return true;
}

struct Bucket {
    int secs = 10;
    ModelHolder* enc = nullptr;
    ModelHolder* mel = nullptr;
    Sig* se = nullptr;
    Sig* sm = nullptr;
    int mi_audio = -1;
    int mi_valid = -1;
    int mo_feat = -1;
    int mo_melmask = -1;
    int mo_framemask = -1;
    int ei_feat = -1;
    int ei_melmask = -1;
    int eo_enc = -1;
    size_t A = 0;
    size_t T = 0;
    size_t Tm = 0;
    std::vector<float> audio_win;
    std::vector<float> feat;
    std::vector<float> melmask;
    std::vector<float> framemask;
    std::vector<float> encv;
};

}  // namespace

struct ParakeetAsrEngine::Impl {
    LiteRtEnvironment env = nullptr;
    std::vector<std::unique_ptr<ModelHolder>> models;
    std::vector<Bucket> buckets;
    std::vector<size_t> bySize;

    ModelHolder* dec = nullptr;
    Sig* sp = nullptr;
    Sig* sj = nullptr;
    int pi_tok = -1, pi_h = -1, pi_c = -1;
    int po_dec = -1, po_h = -1, po_c = -1;
    int ji_enc = -1, ji_dec = -1, jo_log = -1;

    std::vector<float> dec_out;
    std::vector<float> h;
    std::vector<float> c;
    std::vector<float> logits;

    void Destroy() {
        for (auto& m : models) {
            if (!m) continue;
            for (auto& s : m->sigs) {
                for (auto b : s.outs) {
                    if (b) LiteRtDestroyTensorBuffer(b);
                }
                for (auto b : s.ins) {
                    if (b) LiteRtDestroyTensorBuffer(b);
                }
            }
            if (m->cm) LiteRtDestroyCompiledModel(m->cm);
            if (m->opts) LiteRtDestroyOptions(m->opts);
            if (m->model) LiteRtDestroyModel(m->model);
        }
        models.clear();
        buckets.clear();
        bySize.clear();
        dec = nullptr;
        sp = nullptr;
        sj = nullptr;
        if (env) {
            LiteRtDestroyEnvironment(env);
            env = nullptr;
        }
    }
};

ParakeetAsrEngine::~ParakeetAsrEngine() {
    Release();
}

void ParakeetAsrEngine::Release() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (impl_) {
        impl_->Destroy();
        delete impl_;
        impl_ = nullptr;
    }
    initialized_ = false;
}

bool ParakeetAsrEngine::Initialize(
    const std::string& modelDir,
    const std::string& nativeLibDir,
    int threads) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (impl_) {
        impl_->Destroy();
        delete impl_;
        impl_ = nullptr;
    }
    initialized_ = false;
    lastError_.clear();

    const auto tStart = Clock::now();
    const std::string decPath = modelDir + "/parakeet_redux_decoder_i8.tflite";
    const std::string enc10Path = modelDir + "/parakeet_redux_encoder_10s_i4.tflite";
    const std::string mel10Path = modelDir + "/parakeet_redux_mel_10s.tflite";
    const std::string enc20Path = modelDir + "/parakeet_redux_encoder_20s_i4.tflite";
    const std::string mel20Path = modelDir + "/parakeet_redux_mel_20s.tflite";
    const std::string enc30Path = modelDir + "/parakeet_redux_encoder_30s_i4.tflite";
    const std::string mel30Path = modelDir + "/parakeet_redux_mel_30s.tflite";

    if (!FileExists(decPath) || !FileExists(enc10Path) || !FileExists(mel10Path)) {
        lastError_ = "Missing required 10s CPU model files in " + modelDir;
        LOGE("%s", lastError_.c_str());
        return false;
    }

    auto impl = std::make_unique<Impl>();
    std::vector<LiteRtEnvOption> envOpts;
    if (!nativeLibDir.empty()) {
        LiteRtEnvOption o{};
        o.tag = kLiteRtEnvOptionTagRuntimeLibraryDir;
        o.value.type = kLiteRtAnyTypeString;
        o.value.str_value = nativeLibDir.c_str();
        envOpts.push_back(o);
    }

    LiteRtStatus st = LiteRtCreateEnvironment(
        static_cast<int>(envOpts.size()),
        envOpts.empty() ? nullptr : envOpts.data(),
        &impl->env);
    if (st != kLiteRtStatusOk) {
        lastError_ = std::string("LiteRtCreateEnvironment failed: ") + LiteRtGetStatusString(st);
        LOGE("%s", lastError_.c_str());
        return false;
    }

    const int encThreads = std::max(1, threads);
    const int melThreads = std::min(2, encThreads);
    const int decThreads = 1;

    auto loadModel = [&](const std::string& path, const std::string& role, int numThreads) -> ModelHolder* {
        auto m = std::make_unique<ModelHolder>();
        m->path = path;
        m->role = role;
        LiteRtStatus lst = LiteRtCreateModelFromFile(impl->env, path.c_str(), &m->model);
        if (lst != kLiteRtStatusOk) {
            lastError_ = "LiteRtCreateModelFromFile(" + role + ") failed: " + LiteRtGetStatusString(lst);
            return nullptr;
        }
        LiteRtParamIndex nSig = 0;
        lst = LiteRtGetNumModelSignatures(m->model, &nSig);
        if (lst != kLiteRtStatusOk) {
            lastError_ = "LiteRtGetNumModelSignatures failed";
            return nullptr;
        }
        for (LiteRtParamIndex si = 0; si < nSig; ++si) {
            Sig s;
            s.index = si;
            LiteRtSignature sig = nullptr;
            if (LiteRtGetModelSignature(m->model, si, &sig) != kLiteRtStatusOk) {
                lastError_ = "LiteRtGetModelSignature failed";
                return nullptr;
            }
            const char* key = nullptr;
            LiteRtGetSignatureKey(sig, &key);
            s.key = key ? key : "";
            LiteRtParamIndex nIn = 0, nOut = 0;
            LiteRtGetNumSignatureInputs(sig, &nIn);
            LiteRtGetNumSignatureOutputs(sig, &nOut);
            s.in_types.resize(nIn);
            s.out_types.resize(nOut);
            s.in_elems.assign(nIn, 0);
            s.out_elems.assign(nOut, 0);
            for (LiteRtParamIndex i = 0; i < nIn; ++i) {
                LiteRtTensor t = nullptr;
                LiteRtGetSignatureInputTensorByIndex(sig, i, &t);
                LiteRtGetRankedTensorType(t, &s.in_types[i]);
                LiteRtGetNumLayoutElements(&s.in_types[i].layout, &s.in_elems[i]);
                const char* nm = nullptr;
                LiteRtGetSignatureInputName(sig, i, &nm);
                s.in_names.emplace_back(nm ? nm : "");
            }
            for (LiteRtParamIndex o = 0; o < nOut; ++o) {
                LiteRtTensor t = nullptr;
                LiteRtGetSignatureOutputTensorByIndex(sig, o, &t);
                LiteRtGetRankedTensorType(t, &s.out_types[o]);
                LiteRtGetNumLayoutElements(&s.out_types[o].layout, &s.out_elems[o]);
                const char* nm = nullptr;
                LiteRtGetSignatureOutputName(sig, o, &nm);
                s.out_names.emplace_back(nm ? nm : "");
            }
            m->sigs.push_back(std::move(s));
        }

        if (LiteRtCreateOptions(&m->opts) != kLiteRtStatusOk ||
            LiteRtSetOptionsHardwareAccelerators(m->opts, kLiteRtHwAcceleratorCpu) != kLiteRtStatusOk) {
            lastError_ = "Failed to configure CPU options for " + role;
            return nullptr;
        }
        if (!AddToml(m->opts, "runtime_options_string", "enable_profiling = false\nerror_reporter_mode = 1\n", lastError_) ||
            !AddToml(m->opts, "xnnpack", "num_threads = " + std::to_string(numThreads) + "\n", lastError_)) {
            return nullptr;
        }
        if (LiteRtCreateCompiledModel(impl->env, m->model, m->opts, &m->cm) != kLiteRtStatusOk) {
            lastError_ = "LiteRtCreateCompiledModel(" + role + ") failed";
            return nullptr;
        }
        for (auto& s : m->sigs) {
            s.ins.assign(s.in_types.size(), nullptr);
            s.outs.assign(s.out_types.size(), nullptr);
            for (size_t i = 0; i < s.ins.size(); ++i) {
                LiteRtTensorBufferRequirements r = nullptr;
                if (LiteRtGetCompiledModelInputBufferRequirements(m->cm, s.index, i, &r) != kLiteRtStatusOk ||
                    LiteRtCreateManagedTensorBufferFromRequirements(impl->env, &s.in_types[i], r, &s.ins[i]) != kLiteRtStatusOk) {
                    lastError_ = "Input buffer allocation failed for " + role;
                    return nullptr;
                }
            }
            for (size_t o = 0; o < s.outs.size(); ++o) {
                LiteRtTensorBufferRequirements r = nullptr;
                if (LiteRtGetCompiledModelOutputBufferRequirements(m->cm, s.index, o, &r) != kLiteRtStatusOk ||
                    LiteRtCreateManagedTensorBufferFromRequirements(impl->env, &s.out_types[o], r, &s.outs[o]) != kLiteRtStatusOk) {
                    lastError_ = "Output buffer allocation failed for " + role;
                    return nullptr;
                }
            }
        }
        ModelHolder* raw = m.get();
        impl->models.push_back(std::move(m));
        return raw;
    };

    ModelHolder* dec = loadModel(decPath, "dec", decThreads);
    if (!dec) {
        impl->Destroy();
        return false;
    }
    impl->dec = dec;
    impl->sp = dec->FindSig("predict");
    impl->sj = dec->FindSig("joint");
    if (!impl->sp || !impl->sj) {
        lastError_ = "Decoder missing predict or joint signature";
        impl->Destroy();
        return false;
    }
    impl->pi_tok = Pick(*impl->sp, true, {"token", "args_0"}, 1);
    impl->pi_h = Pick(*impl->sp, true, {"h", "args_1"}, 1280);
    impl->pi_c = Pick(*impl->sp, true, {"c", "args_2"}, 1280);
    impl->po_dec = Pick(*impl->sp, false, {"dec_out", "output_0"}, 640);
    impl->po_h = Pick(*impl->sp, false, {"h_out", "h1", "new_h", "output_1"}, 1280);
    impl->po_c = Pick(*impl->sp, false, {"c_out", "c1", "new_c", "output_2"}, 1280);
    impl->ji_enc = Pick(*impl->sj, true, {"enc_frame", "args_0"}, 640);
    impl->ji_dec = Pick(*impl->sj, true, {"dec_out", "args_1"}, 640);
    impl->jo_log = Pick(*impl->sj, false, {"logits", "output_0"}, kVocab + kDurations);
    if (impl->pi_tok < 0 || impl->pi_h < 0 || impl->pi_c < 0 ||
        impl->po_dec < 0 || impl->po_h < 0 || impl->po_c < 0 ||
        impl->ji_enc < 0 || impl->ji_dec < 0 || impl->jo_log < 0) {
        lastError_ = "Failed to bind decoder tensors";
        impl->Destroy();
        return false;
    }

    auto addBucket = [&](const std::string& encP, const std::string& melP, int secs) -> bool {
        ModelHolder* enc = loadModel(encP, "enc" + std::to_string(secs), encThreads);
        if (!enc) return false;
        ModelHolder* mel = loadModel(melP, "mel" + std::to_string(secs), melThreads);
        if (!mel) return false;

        Bucket b;
        b.secs = secs;
        b.enc = enc;
        b.mel = mel;
        b.se = enc->FindSig("");
        b.sm = mel->FindSig("");
        if (!b.se || !b.sm) {
            lastError_ = "Bucket missing default signature";
            return false;
        }
        b.mi_audio = b.sm->In({"audio", "args_0"});
        if (b.mi_audio < 0) {
            for (size_t i = 0; i < b.sm->in_elems.size(); ++i) {
                if (b.sm->in_types[i].element_type == kLiteRtElementTypeFloat32 &&
                    (b.mi_audio < 0 || b.sm->in_elems[i] > b.sm->in_elems[b.mi_audio])) {
                    b.mi_audio = static_cast<int>(i);
                }
            }
        }
        if (b.mi_audio < 0 || b.se->out_elems.empty()) {
            lastError_ = "Bucket missing audio or encoder output tensor";
            return false;
        }
        b.A = b.sm->in_elems[b.mi_audio];
        b.T = b.se->out_elems[0] / 640;
        b.Tm = 8 * b.T;
        b.mi_valid = Pick(*b.sm, true, {"n_valid", "valid", "num_samples", "args_1"}, 1);
        b.mo_feat = Pick(*b.sm, false, {"features"}, 128 * b.Tm);
        b.mo_melmask = Pick(*b.sm, false, {"mel_mask"}, b.Tm);
        b.mo_framemask = Pick(*b.sm, false, {"frame_mask"}, b.T);
        b.ei_feat = Pick(*b.se, true, {"features", "args_0"}, 128 * b.Tm);
        b.ei_melmask = Pick(*b.se, true, {"mel_mask", "args_1"}, b.Tm);
        b.eo_enc = Pick(*b.se, false, {"enc", "output_0"}, b.T * 640);
        if (b.mi_valid < 0 || b.mo_feat < 0 || b.mo_melmask < 0 || b.mo_framemask < 0 ||
            b.ei_feat < 0 || b.ei_melmask < 0 || b.eo_enc < 0) {
            lastError_ = "Failed to bind mel/encoder tensors for bucket " + std::to_string(secs) + "s";
            return false;
        }
        b.audio_win.assign(b.A, 0.0f);
        b.feat.assign(128 * b.Tm, 0.0f);
        b.melmask.assign(b.Tm, 0.0f);
        b.framemask.assign(b.T, 0.0f);
        b.encv.assign(b.T * 640, 0.0f);
        impl->buckets.push_back(std::move(b));
        return true;
    };

    if (!addBucket(enc10Path, mel10Path, 10)) {
        impl->Destroy();
        return false;
    }
    if (FileExists(enc20Path) && FileExists(mel20Path)) {
        if (!addBucket(enc20Path, mel20Path, 20)) {
            impl->Destroy();
            return false;
        }
    }
    if (FileExists(enc30Path) && FileExists(mel30Path)) {
        if (!addBucket(enc30Path, mel30Path, 30)) {
            impl->Destroy();
            return false;
        }
    }

    impl->bySize.resize(impl->buckets.size());
    for (size_t i = 0; i < impl->buckets.size(); ++i) impl->bySize[i] = i;
    std::sort(impl->bySize.begin(), impl->bySize.end(), [&](size_t a, size_t b) {
        return impl->buckets[a].A < impl->buckets[b].A;
    });

    const Bucket& largest = impl->buckets[impl->bySize.back()];
    maxWindowSamples_ = largest.secs == 30 ? 479840 : static_cast<int>(largest.A);

    impl->dec_out.assign(640, 0.0f);
    impl->h.assign(1280, 0.0f);
    impl->c.assign(1280, 0.0f);
    impl->logits.assign(kVocab + kDurations, 0.0f);

    impl_ = impl.release();
    initialized_ = true;
    modelLoadTimeMs_ = Ms(tStart, Clock::now());
    LOGI("Initialized Parakeet Redux: buckets=%zu maxWindow=%d loadMs=%.1f",
         impl_->buckets.size(), maxWindowSamples_, modelLoadTimeMs_);
    return true;
}

WindowResult ParakeetAsrEngine::TranscribeWindow(const float* samples, int numSamples) {
    std::lock_guard<std::mutex> lock(mutex_);
    WindowResult res;
    if (!initialized_ || !impl_) {
        res.error = "Engine not initialized";
        return res;
    }
    if (numSamples < kMinWindowSamples) {
        res.ok = true;
        return res;
    }

    size_t bucketIdx = impl_->bySize.back();
    for (size_t idx : impl_->bySize) {
        if (static_cast<int>(impl_->buckets[idx].A) >= numSamples) {
            bucketIdx = idx;
            break;
        }
    }
    Bucket& b = impl_->buckets[bucketIdx];
    const int n = std::min(numSamples, static_cast<int>(b.A));

    // 1. Mel frontend
    auto t0 = Clock::now();
    std::fill(b.audio_win.begin(), b.audio_win.end(), 0.0f);
    std::memcpy(b.audio_win.data(), samples, static_cast<size_t>(n) * sizeof(float));
    int32_t nv = static_cast<int32_t>(n);
    if (!WriteBuffer(b.sm->ins[b.mi_audio], b.audio_win.data(), b.A * sizeof(float), res.error) ||
        !WriteBuffer(b.sm->ins[b.mi_valid], &nv, sizeof(int32_t), res.error) ||
        !RunModel(*b.mel, *b.sm, res.error) ||
        !ReadBuffer(b.sm->outs[b.mo_feat], b.feat.data(), b.feat.size() * sizeof(float), res.error) ||
        !ReadBuffer(b.sm->outs[b.mo_melmask], b.melmask.data(), b.melmask.size() * sizeof(float), res.error) ||
        !ReadBuffer(b.sm->outs[b.mo_framemask], b.framemask.data(), b.framemask.size() * sizeof(float), res.error)) {
        return res;
    }
    res.metrics.melMs = Ms(t0, Clock::now());

    int encValid = 0;
    for (float v : b.framemask) {
        if (v > 0.5f) ++encValid;
    }
    if (encValid <= 0) {
        res.ok = true;
        return res;
    }

    // 2. Encoder
    t0 = Clock::now();
    if (!WriteBuffer(b.se->ins[b.ei_feat], b.feat.data(), b.feat.size() * sizeof(float), res.error) ||
        !WriteBuffer(b.se->ins[b.ei_melmask], b.melmask.data(), b.melmask.size() * sizeof(float), res.error) ||
        !RunModel(*b.enc, *b.se, res.error) ||
        !ReadBuffer(b.se->outs[b.eo_enc], b.encv.data(), b.encv.size() * sizeof(float), res.error)) {
        return res;
    }
    res.metrics.encMs = Ms(t0, Clock::now());

    // 3. Greedy TDT decoding loop
    t0 = Clock::now();
    std::fill(impl_->h.begin(), impl_->h.end(), 0.0f);
    std::fill(impl_->c.begin(), impl_->c.end(), 0.0f);

    auto runPredict = [&](int32_t tok) -> bool {
        return WriteBuffer(impl_->sp->ins[impl_->pi_tok], &tok, sizeof(int32_t), res.error) &&
               WriteBuffer(impl_->sp->ins[impl_->pi_h], impl_->h.data(), 1280 * sizeof(float), res.error) &&
               WriteBuffer(impl_->sp->ins[impl_->pi_c], impl_->c.data(), 1280 * sizeof(float), res.error) &&
               RunModel(*impl_->dec, *impl_->sp, res.error) &&
               ReadBuffer(impl_->sp->outs[impl_->po_dec], impl_->dec_out.data(), 640 * sizeof(float), res.error) &&
               ReadBuffer(impl_->sp->outs[impl_->po_h], impl_->h.data(), 1280 * sizeof(float), res.error) &&
               ReadBuffer(impl_->sp->outs[impl_->po_c], impl_->c.data(), 1280 * sizeof(float), res.error);
    };

    if (!runPredict(kBlank)) {
        return res;
    }

    auto argmax = [&](int lo, int count) -> int {
        int bi = 0;
        for (int i = 1; i < count; ++i) {
            float v = impl_->logits[lo + i];
            float m = impl_->logits[lo + bi];
            if (std::isnan(m)) break;
            if (std::isnan(v) || v > m) bi = i;
        }
        return bi;
    };

    int t = 0;
    int steps = 0;
    int onFrame = 0;
    const int maxSteps = 10 * kT30;
    while (t < encValid && steps < maxSteps) {
        ++steps;
        const int tt = std::min(t, static_cast<int>(b.T) - 1);
        if (!WriteBuffer(impl_->sj->ins[impl_->ji_enc], b.encv.data() + static_cast<size_t>(tt) * 640, 640 * sizeof(float), res.error) ||
            !WriteBuffer(impl_->sj->ins[impl_->ji_dec], impl_->dec_out.data(), 640 * sizeof(float), res.error) ||
            !RunModel(*impl_->dec, *impl_->sj, res.error) ||
            !ReadBuffer(impl_->sj->outs[impl_->jo_log], impl_->logits.data(), impl_->logits.size() * sizeof(float), res.error)) {
            return res;
        }

        const int tok = argmax(0, kVocab);
        int d = argmax(kVocab, kDurations);
        if (tok == kBlank && d == 0) d = 1;
        if (tok != kBlank) {
            res.tokens.push_back(tok);
            if (tok == kEos) break;
            if (!runPredict(tok)) return res;
        }
        if (d == 0) {
            onFrame += (tok != kBlank) ? 1 : 0;
            if (onFrame >= kMaxSymbols) d = 1;
        }
        if (d > 0) onFrame = 0;
        t += d;
    }
    res.metrics.decMs = Ms(t0, Clock::now());
    res.ok = true;
    return res;
}

}  // namespace parakeet
