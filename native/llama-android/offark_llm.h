// OffArk "Respuesta con IA" (F19): a tiny C++ layer over llama.cpp (MIT) shared by the JNI bridge
// (offark_llm_jni.cpp, Android) and the PC check program (offark_llm_cli.cpp, run under qemu).
// One model and one context per handle; generation is single-sequence, greedy-ish sampling, no network.
#pragma once

#include <cstddef>
#include <cstdint>
#include <string>

struct OffarkLlm;

// Result of offark_llm_generate.
enum OffarkLlmStatus {
    OFFARK_LLM_DONE = 0,       // end of answer (end-of-generation token or max_tokens)
    OFFARK_LLM_CANCELLED = 1,  // offark_llm_cancel() or the callback asked to stop
    OFFARK_LLM_TOO_LONG = 2,   // the prompt does not fit in the context
    OFFARK_LLM_FAILED = 3,     // decoding failed (out of memory, ...)
};

// Loads the CPU backends found in backend_dir (Android: the app's native library folder, where the
// libggml-cpu-*.so variants live; null or "" = built-in backends only). Returns the number of devices.
int offark_llm_init(const char * backend_dir);

// Loads a GGUF model (memory-mapped) and creates a context of n_ctx tokens. Null on failure, with err set.
OffarkLlm * offark_llm_load(const char * path, int n_ctx, int n_threads, std::string & err);

// Called with each piece of the answer (raw UTF-8 bytes, may end in the middle of a character).
// Return false to stop.
typedef bool (*offark_llm_sink)(const char * bytes, size_t len, void * user);

// Formats system + user with the model's chat template and streams the answer to sink.
int offark_llm_generate(OffarkLlm * llm, const char * system, const char * user, int max_tokens,
                        float temperature, float top_p, uint32_t seed, offark_llm_sink sink, void * sink_data,
                        std::string & err);

// Thread-safe: makes a running offark_llm_generate return OFFARK_LLM_CANCELLED as soon as possible.
void offark_llm_cancel(OffarkLlm * llm);

void offark_llm_free(OffarkLlm * llm);
