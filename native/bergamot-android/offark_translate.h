// OffArk's own code (Apache-2.0). C++ entry points shared by the JNI bridge and the test program.
#pragma once
#include <string>

namespace offark {
/** Loads one direction from a bergamot YAML config (models, vocabs, shortlist...). Throws on error. */
void *loadModel(const std::string &config);
/** Translates [text] with [model], or with [model] then [second] (pivot through English) when second != null. */
std::string translate(void *model, void *second, const std::string &text);
void freeModel(void *model);
}  // namespace offark
