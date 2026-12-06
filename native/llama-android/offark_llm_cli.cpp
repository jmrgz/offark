// PC check of OffArk's llama.cpp layer (offark_llm.cpp), built as a static Android arm64 program and run
// under qemu-user (README.md). Same code path as the app: chat template, prompt, streaming, cancel.
//
//   offark-llm-cli model.gguf system.txt user.txt [max_tokens] [threads]
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <sstream>
#include <string>

#include "offark_llm.h"

static std::string read_file(const char * path) {
    std::ifstream f(path, std::ios::binary);
    std::stringstream ss;
    ss << f.rdbuf();
    return ss.str();
}

static bool print_piece(const char * bytes, size_t len, void * user) {
    fwrite(bytes, 1, len, stdout);
    fflush(stdout);
    ++*static_cast<int *>(user);
    return true;
}

int main(int argc, char ** argv) {
    if (argc < 4) {
        fprintf(stderr, "usage: %s model.gguf system.txt user.txt [max_tokens] [threads]\n", argv[0]);
        return 2;
    }
    const int max_tokens = argc > 4 ? atoi(argv[4]) : 200;
    const int threads = argc > 5 ? atoi(argv[5]) : 4;
    fprintf(stderr, "devices: %d\n", offark_llm_init(nullptr));
    std::string err;
    auto t0 = std::chrono::steady_clock::now();
    OffarkLlm * llm = offark_llm_load(argv[1], 2048, threads, err);
    if (llm == nullptr) {
        fprintf(stderr, "load failed: %s\n", err.c_str());
        return 1;
    }
    auto t1 = std::chrono::steady_clock::now();
    const std::string sys = read_file(argv[2]);
    const std::string usr = read_file(argv[3]);
    int pieces = 0;
    const int st = offark_llm_generate(llm, sys.c_str(), usr.c_str(), max_tokens, 0.2f, 0.9f, 42, print_piece, &pieces, err);
    auto t2 = std::chrono::steady_clock::now();
    fprintf(stderr, "\nstatus %d %s| load %.1f s, answer %.1f s, %d pieces\n", st, err.c_str(),
            std::chrono::duration<double>(t1 - t0).count(), std::chrono::duration<double>(t2 - t1).count(), pieces);
    offark_llm_free(llm);
    return st == 0 ? 0 : 1;
}
