// OffArk "Respuesta con IA" (F19): see offark_llm.h. Uses only the public C API of llama.cpp (include/llama.h).
#include "offark_llm.h"

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

#ifdef __ANDROID__
#include <android/log.h>
#endif

struct OffarkLlm {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    std::atomic<bool> cancel{false};
};

// Warnings and errors only (llama.cpp is very chatty at INFO level): logcat on Android, stderr elsewhere.
static void offark_log(enum ggml_log_level level, const char * text, void *) {
    if (level != GGML_LOG_LEVEL_WARN && level != GGML_LOG_LEVEL_ERROR) return;
#ifdef __ANDROID__
    __android_log_write(level == GGML_LOG_LEVEL_ERROR ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, "OffArkLlm", text);
#else
    fputs(text, stderr);
#endif
}

static bool offark_abort(void * data) {
    return static_cast<OffarkLlm *>(data)->cancel.load(std::memory_order_relaxed);
}

int offark_llm_init(const char * backend_dir) {
    static std::atomic<bool> done{false};
    if (!done.exchange(true)) {
        llama_log_set(offark_log, nullptr);
        if (backend_dir != nullptr && backend_dir[0] != '\0') {
            ggml_backend_load_all_from_path(backend_dir);
        }
        llama_backend_init();
    }
    return (int) ggml_backend_dev_count();
}

OffarkLlm * offark_llm_load(const char * path, int n_ctx, int n_threads, std::string & err) {
    if (ggml_backend_dev_count() == 0) {
        err = "no CPU backend";
        return nullptr;
    }
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;    // CPU only: phone GPUs are not used (smaller, predictable)
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;  // weights stay in the page cache (the file), not in the app's heap
    llama_model * model = llama_model_load_from_file(path, mp);
    if (model == nullptr) {
        err = "cannot load model (damaged or unsupported file?)";
        return nullptr;
    }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) (n_ctx > 0 ? n_ctx : 2048);
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_seq_max = 1;
    cp.n_threads = n_threads > 0 ? n_threads : 4;
    cp.n_threads_batch = cp.n_threads;
    cp.no_perf = true;
    llama_context * ctx = llama_init_from_model(model, cp);
    if (ctx == nullptr) {
        llama_model_free(model);
        err = "not enough memory for the context";
        return nullptr;
    }
    auto * llm = new OffarkLlm();
    llm->model = model;
    llm->ctx = ctx;
    llm->vocab = llama_model_get_vocab(model);
    llama_set_abort_callback(ctx, offark_abort, llm);
    return llm;
}

// Model's own chat template; "chatml" when the model has none or llama.cpp does not know it.
static bool format_chat(const llama_model * model, const char * system, const char * user, std::string & out) {
    llama_chat_message msgs[2] = {{"system", system}, {"user", user}};
    const char * tmpl = llama_model_chat_template(model, nullptr);
    for (int attempt = 0; attempt < 2; attempt++) {
        const char * t = attempt == 0 ? tmpl : "chatml";
        if (t == nullptr) continue;
        std::vector<char> buf(2 * (strlen(system) + strlen(user)) + 512);
        int n = llama_chat_apply_template(t, msgs, 2, true, buf.data(), (int32_t) buf.size());
        if (n > (int) buf.size()) {
            buf.resize(n + 1);
            n = llama_chat_apply_template(t, msgs, 2, true, buf.data(), (int32_t) buf.size());
        }
        if (n > 0) {
            out.assign(buf.data(), n);
            return true;
        }
    }
    return false;
}

int offark_llm_generate(OffarkLlm * llm, const char * system, const char * user, int max_tokens,
                        float temperature, float top_p, uint32_t seed, offark_llm_sink sink, void * ud,
                        std::string & err) {
    llm->cancel.store(false);
    std::string prompt;
    if (!format_chat(llm->model, system, user, prompt)) {
        err = "chat template failed";
        return OFFARK_LLM_FAILED;
    }
    const int n_prompt = -llama_tokenize(llm->vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    if (n_prompt <= 0) {
        err = "tokenize failed";
        return OFFARK_LLM_FAILED;
    }
    std::vector<llama_token> tokens(n_prompt);
    if (llama_tokenize(llm->vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n_prompt, true, true) < 0) {
        err = "tokenize failed";
        return OFFARK_LLM_FAILED;
    }
    const int n_ctx = (int) llama_n_ctx(llm->ctx);
    if (n_prompt + 16 > n_ctx) {
        err = "prompt too long: " + std::to_string(n_prompt) + " tokens";
        return OFFARK_LLM_TOO_LONG;
    }
    if (max_tokens <= 0 || n_prompt + max_tokens > n_ctx) max_tokens = n_ctx - n_prompt;

    llama_memory_clear(llama_get_memory(llm->ctx), true);

    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(top_p > 0.0f ? top_p : 0.9f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(seed));
    }
    llama_batch_ext * batch = llama_batch_ext_init(llm->ctx);
    const int n_batch = (int) llama_n_batch(llm->ctx);
    int status = OFFARK_LLM_DONE;

    // Prompt, in chunks of n_batch tokens; logits only for the very last one.
    int pos = 0;
    while (pos < n_prompt && status == OFFARK_LLM_DONE) {
        const int n = std::min(n_batch, n_prompt - pos);
        llama_batch_ext_clear(batch);
        for (int i = 0; i < n; i++) {
            const int idx = llama_batch_ext_add_token(batch, 0, tokens[pos + i]);
            const llama_pos p = pos + i;
            llama_batch_ext_set_pos(batch, idx, &p);
        }
        if (pos + n == n_prompt) llama_batch_ext_set_output_logits(batch, n - 1, true);
        const int r = llama_process(llm->ctx, LLAMA_PROCESS_TYPE_DECODE, batch);
        if (r == 2 || llm->cancel.load()) status = OFFARK_LLM_CANCELLED;
        else if (r != 0) { status = OFFARK_LLM_FAILED; err = "prompt decode failed: " + std::to_string(r); }
        pos += n;
    }

    char piece[256];
    for (int i = 0; i < max_tokens && status == OFFARK_LLM_DONE; i++) {
        const llama_token tok = llama_sampler_sample(smpl, llm->ctx, -1);
        if (llama_vocab_is_eog(llm->vocab, tok)) break;
        const int len = llama_token_to_piece(llm->vocab, tok, piece, sizeof(piece), 0, false);
        if (len > 0 && !sink(piece, (size_t) len, ud)) { status = OFFARK_LLM_CANCELLED; break; }
        if (llm->cancel.load()) { status = OFFARK_LLM_CANCELLED; break; }
        llama_batch_ext_clear(batch);
        const int idx = llama_batch_ext_add_token(batch, 0, tok);
        const llama_pos p = pos++;
        llama_batch_ext_set_pos(batch, idx, &p);
        llama_batch_ext_set_output_logits(batch, idx, true);
        const int r = llama_process(llm->ctx, LLAMA_PROCESS_TYPE_DECODE, batch);
        if (r == 2) status = OFFARK_LLM_CANCELLED;
        else if (r != 0) { status = OFFARK_LLM_FAILED; err = "decode failed: " + std::to_string(r); }
    }
    llama_batch_ext_free(batch);
    llama_sampler_free(smpl);
    return status;
}

void offark_llm_cancel(OffarkLlm * llm) {
    if (llm != nullptr) llm->cancel.store(true);
}

void offark_llm_free(OffarkLlm * llm) {
    if (llm == nullptr) return;
    llama_free(llm->ctx);
    llama_model_free(llm->model);
    delete llm;
}
