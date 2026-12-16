#include <jni.h>

#include <mutex>
#include <string>
#include <vector>

#include "parakeet_asr_engine.h"

namespace {

std::mutex gErrorMutex;
std::string gLastError;
double gLastMetrics[3] = {0.0, 0.0, 0.0};

void SetLastError(const std::string& err) {
    std::lock_guard<std::mutex> lock(gErrorMutex);
    gLastError = err;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeInitialize(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jModelDir,
    jstring jNativeLibDir,
    jint threads) {
    const char* modelDir = env->GetStringUTFChars(jModelDir, nullptr);
    const char* nativeLibDir = env->GetStringUTFChars(jNativeLibDir, nullptr);
    std::string mDir = modelDir ? modelDir : "";
    std::string lDir = nativeLibDir ? nativeLibDir : "";
    if (modelDir) env->ReleaseStringUTFChars(jModelDir, modelDir);
    if (nativeLibDir) env->ReleaseStringUTFChars(jNativeLibDir, nativeLibDir);

    auto* engine = new parakeet::ParakeetAsrEngine();
    if (!engine->Initialize(mDir, lDir, threads)) {
        SetLastError(engine->GetLastError());
        delete engine;
        return 0L;
    }
    SetLastError("");
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT jstring JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeGetLastError(
    JNIEnv* env,
    jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(gErrorMutex);
    return env->NewStringUTF(gLastError.c_str());
}

JNIEXPORT jint JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeGetMaxWindowSamples(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle) {
    if (handle == 0L) return 160000;
    auto* engine = reinterpret_cast<parakeet::ParakeetAsrEngine*>(handle);
    return static_cast<jint>(engine->GetMaxWindowSamples());
}

JNIEXPORT jdouble JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeGetModelLoadTimeMs(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle) {
    if (handle == 0L) return 0.0;
    auto* engine = reinterpret_cast<parakeet::ParakeetAsrEngine*>(handle);
    return static_cast<jdouble>(engine->GetModelLoadTimeMs());
}

JNIEXPORT jintArray JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeTranscribeWindow(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jfloatArray jSamples,
    jint numSamples) {
    if (handle == 0L || jSamples == nullptr || numSamples <= 0) {
        return env->NewIntArray(0);
    }
    auto* engine = reinterpret_cast<parakeet::ParakeetAsrEngine*>(handle);
    const jsize arrLen = env->GetArrayLength(jSamples);
    const int n = numSamples < arrLen ? numSamples : arrLen;

    std::vector<float> buf(static_cast<size_t>(n));
    env->GetFloatArrayRegion(jSamples, 0, n, buf.data());

    parakeet::WindowResult res = engine->TranscribeWindow(buf.data(), n);
    if (!res.ok) {
        SetLastError(res.error);
        return nullptr;
    }

    {
        std::lock_guard<std::mutex> lock(gErrorMutex);
        gLastMetrics[0] = res.metrics.melMs;
        gLastMetrics[1] = res.metrics.encMs;
        gLastMetrics[2] = res.metrics.decMs;
        gLastError.clear();
    }

    jintArray out = env->NewIntArray(static_cast<jsize>(res.tokens.size()));
    if (out != nullptr && !res.tokens.empty()) {
        env->SetIntArrayRegion(
            out,
            0,
            static_cast<jsize>(res.tokens.size()),
            reinterpret_cast<const jint*>(res.tokens.data()));
    }
    return out;
}

JNIEXPORT jdoubleArray JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeGetLastMetrics(
    JNIEnv* env,
    jobject /* thiz */) {
    jdoubleArray out = env->NewDoubleArray(3);
    if (out != nullptr) {
        std::lock_guard<std::mutex> lock(gErrorMutex);
        env->SetDoubleArrayRegion(out, 0, 3, gLastMetrics);
    }
    return out;
}

JNIEXPORT void JNICALL
Java_com_parakeetredux_asr_inference_ParakeetEngine_nativeRelease(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle) {
    if (handle == 0L) return;
    auto* engine = reinterpret_cast<parakeet::ParakeetAsrEngine*>(handle);
    engine->Release();
    delete engine;
}

}  // extern "C"
