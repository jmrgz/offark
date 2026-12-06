// OffArk "Respuesta con IA" (F19): JNI bridge to offark_llm.cpp (llama.cpp, MIT). OffArk's own code (Apache-2.0).
//
// Kotlin side: org.offark.app.llm.LlamaNative (androidMain). The Kotlin code calls load/generate/free from
// one thread only; cancel() may come from any thread (it only sets a flag).
#include <jni.h>

#include <string>

#include "offark_llm.h"

namespace {
std::string str(JNIEnv * env, jstring s) {
    if (s == nullptr) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out(c != nullptr ? c : "");
    if (c != nullptr) env->ReleaseStringUTFChars(s, c);
    return out;
}

// Java strings come as modified UTF-8 from GetStringUTFChars; prompts are built in Kotlin, so take the
// UTF-16 chars and encode them as real UTF-8 (emoji and other characters outside the BMP included).
std::string utf8(JNIEnv * env, jstring s) {
    if (s == nullptr) return {};
    const jsize n = env->GetStringLength(s);
    const jchar * c = env->GetStringChars(s, nullptr);
    std::string out;
    out.reserve((size_t) n * 2);
    for (jsize i = 0; i < n; i++) {
        uint32_t cp = c[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < n && c[i + 1] >= 0xDC00 && c[i + 1] <= 0xDFFF) {
            cp = 0x10000 + ((cp - 0xD800) << 10) + (c[i + 1] - 0xDC00);
            i++;
        } else if (cp >= 0xD800 && cp <= 0xDFFF) {
            cp = 0xFFFD;
        }
        if (cp < 0x80) out += (char) cp;
        else if (cp < 0x800) { out += (char) (0xC0 | (cp >> 6)); out += (char) (0x80 | (cp & 0x3F)); }
        else if (cp < 0x10000) {
            out += (char) (0xE0 | (cp >> 12)); out += (char) (0x80 | ((cp >> 6) & 0x3F)); out += (char) (0x80 | (cp & 0x3F));
        } else {
            out += (char) (0xF0 | (cp >> 18)); out += (char) (0x80 | ((cp >> 12) & 0x3F));
            out += (char) (0x80 | ((cp >> 6) & 0x3F)); out += (char) (0x80 | (cp & 0x3F));
        }
    }
    env->ReleaseStringChars(s, c);
    return out;
}

thread_local std::string last_error;

struct Sink {
    JNIEnv * env;
    jobject callback;
    jmethodID method;
};

bool on_piece(const char * bytes, size_t len, void * user) {
    auto * s = static_cast<Sink *>(user);
    jbyteArray arr = s->env->NewByteArray((jsize) len);
    if (arr == nullptr) return false;
    s->env->SetByteArrayRegion(arr, 0, (jsize) len, reinterpret_cast<const jbyte *>(bytes));
    const jboolean go = s->env->CallBooleanMethod(s->callback, s->method, arr);
    s->env->DeleteLocalRef(arr);
    if (s->env->ExceptionCheck()) return false;  // the exception is rethrown in Kotlin when generate() returns
    return go == JNI_TRUE;
}
}  // namespace

extern "C" {

JNIEXPORT jint JNICALL Java_org_offark_app_llm_LlamaNative_init(JNIEnv * env, jclass, jstring backendDir) {
    const std::string dir = str(env, backendDir);
    return offark_llm_init(dir.c_str());
}

JNIEXPORT jlong JNICALL Java_org_offark_app_llm_LlamaNative_load(JNIEnv * env, jclass, jstring path, jint nCtx, jint nThreads) {
    const std::string p = str(env, path);
    OffarkLlm * llm = offark_llm_load(p.c_str(), nCtx, nThreads, last_error);
    return reinterpret_cast<jlong>(llm);
}

JNIEXPORT jint JNICALL Java_org_offark_app_llm_LlamaNative_generate(
        JNIEnv * env, jclass, jlong handle, jstring system, jstring user, jint maxTokens, jfloat temperature,
        jfloat topP, jint seed, jobject callback) {
    auto * llm = reinterpret_cast<OffarkLlm *>(handle);
    if (llm == nullptr || callback == nullptr) return OFFARK_LLM_FAILED;
    jclass cls = env->GetObjectClass(callback);
    jmethodID m = env->GetMethodID(cls, "onPiece", "([B)Z");
    env->DeleteLocalRef(cls);
    if (m == nullptr) return OFFARK_LLM_FAILED;
    Sink sink{env, callback, m};
    const std::string sys = utf8(env, system);
    const std::string usr = utf8(env, user);
    last_error.clear();
    return offark_llm_generate(llm, sys.c_str(), usr.c_str(), maxTokens, temperature, topP, (uint32_t) seed,
                               on_piece, &sink, last_error);
}

JNIEXPORT void JNICALL Java_org_offark_app_llm_LlamaNative_cancel(JNIEnv *, jclass, jlong handle) {
    offark_llm_cancel(reinterpret_cast<OffarkLlm *>(handle));
}

JNIEXPORT void JNICALL Java_org_offark_app_llm_LlamaNative_free(JNIEnv *, jclass, jlong handle) {
    offark_llm_free(reinterpret_cast<OffarkLlm *>(handle));
}

JNIEXPORT jstring JNICALL Java_org_offark_app_llm_LlamaNative_lastError(JNIEnv * env, jclass) {
    return env->NewStringUTF(last_error.c_str());
}

}  // extern "C"
