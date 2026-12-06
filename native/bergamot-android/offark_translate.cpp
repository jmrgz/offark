// OffArk "Traducir" (F22): a tiny JNI bridge to bergamot-translator (MPL-2.0, used unmodified as a
// separate component, see README.md). This file is OffArk's own code (Apache-2.0).
//
// Kotlin side: org.offark.app.translate.BergamotNative (androidMain). One blocking service per process;
// calls are serialised here as well as on the Kotlin side.
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "offark_translate.h"
#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

using marian::bergamot::BlockingService;
using marian::bergamot::ResponseOptions;
using marian::bergamot::TranslationModel;

namespace {
// Both live until the process ends and are never destroyed: tearing the service down from a static
// destructor at exit races with Marian's own static objects (seen as a FORTIFY abort on exit).
std::mutex &lock() {
  static auto *m = new std::mutex();
  return *m;
}

BlockingService &service() {
  static BlockingService *s = [] {
    BlockingService::Config cfg;
    cfg.cacheSize = 0;
    cfg.logger.level = "off";
    return new BlockingService(cfg);
  }();
  return *s;
}

struct Holder {
  std::shared_ptr<TranslationModel> model;
};
}  // namespace

namespace offark {

void *loadModel(const std::string &config) {
  std::lock_guard<std::mutex> g(lock());
  service();
  auto options = marian::bergamot::parseOptionsFromString(config, /*validate=*/false);
  auto h = new Holder();
  h->model = std::make_shared<TranslationModel>(options, /*replicas=*/1);
  return h;
}

std::string translate(void *model, void *second, const std::string &text) {
  std::lock_guard<std::mutex> g(lock());
  std::vector<std::string> in{text};
  std::vector<ResponseOptions> opts(1);
  auto first = static_cast<Holder *>(model)->model;
  auto out = second == nullptr
                 ? service().translateMultiple(first, std::move(in), opts)
                 : service().pivotMultiple(first, static_cast<Holder *>(second)->model, std::move(in), opts);
  return out.empty() ? std::string() : out[0].target.text;
}

void freeModel(void *model) {
  std::lock_guard<std::mutex> g(lock());
  delete static_cast<Holder *>(model);
}

}  // namespace offark

#ifndef OFFARK_NO_JNI
#include <jni.h>

namespace {
// Java strings <-> UTF-8 by hand: GetStringUTFChars gives "modified UTF-8", wrong for emoji.
std::string str(JNIEnv *env, jstring s) {
  if (s == nullptr) return {};
  const jsize len = env->GetStringLength(s);
  const jchar *c = env->GetStringChars(s, nullptr);
  std::string out;
  out.reserve(len);
  for (jsize i = 0; i < len; i++) {
    uint32_t cp = c[i];
    if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len && c[i + 1] >= 0xDC00 && c[i + 1] <= 0xDFFF) {
      cp = 0x10000 + ((cp - 0xD800) << 10) + (c[i + 1] - 0xDC00);
      i++;
    }
    if (cp < 0x80) {
      out += char(cp);
    } else if (cp < 0x800) {
      out += char(0xC0 | (cp >> 6));
      out += char(0x80 | (cp & 0x3F));
    } else if (cp < 0x10000) {
      out += char(0xE0 | (cp >> 12));
      out += char(0x80 | ((cp >> 6) & 0x3F));
      out += char(0x80 | (cp & 0x3F));
    } else {
      out += char(0xF0 | (cp >> 18));
      out += char(0x80 | ((cp >> 12) & 0x3F));
      out += char(0x80 | ((cp >> 6) & 0x3F));
      out += char(0x80 | (cp & 0x3F));
    }
  }
  env->ReleaseStringChars(s, c);
  return out;
}

jstring jstr(JNIEnv *env, const std::string &s) {
  std::vector<jchar> u;
  u.reserve(s.size());
  for (size_t i = 0; i < s.size();) {
    const unsigned char b = s[i];
    uint32_t cp;
    size_t n;
    if (b < 0x80) { cp = b; n = 1; }
    else if ((b >> 5) == 6) { cp = b & 0x1F; n = 2; }
    else if ((b >> 4) == 14) { cp = b & 0x0F; n = 3; }
    else if ((b >> 3) == 30) { cp = b & 0x07; n = 4; }
    else { cp = 0xFFFD; n = 1; }
    if (i + n > s.size()) { cp = 0xFFFD; n = 1; }
    for (size_t k = 1; k < n; k++) cp = (cp << 6) | (static_cast<unsigned char>(s[i + k]) & 0x3F);
    i += n;
    if (cp >= 0x10000) {
      cp -= 0x10000;
      u.push_back(jchar(0xD800 + (cp >> 10)));
      u.push_back(jchar(0xDC00 + (cp & 0x3FF)));
    } else {
      u.push_back(jchar(cp));
    }
  }
  return env->NewString(u.data(), static_cast<jsize>(u.size()));
}

void fail(JNIEnv *env, const char *what) {
  jclass c = env->FindClass("java/lang/IllegalStateException");
  if (c != nullptr) env->ThrowNew(c, what);
}
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_org_offark_app_translate_BergamotNative_load(JNIEnv *env, jclass, jstring config) {
  try {
    return reinterpret_cast<jlong>(offark::loadModel(str(env, config)));
  } catch (const std::exception &e) {
    fail(env, e.what());
  } catch (...) {
    fail(env, "bergamot: cannot load the model");
  }
  return 0;
}

JNIEXPORT jstring JNICALL Java_org_offark_app_translate_BergamotNative_translate(JNIEnv *env, jclass, jlong model,
                                                                                  jlong second, jstring text) {
  if (model == 0) {
    fail(env, "no model");
    return nullptr;
  }
  try {
    return jstr(env, offark::translate(reinterpret_cast<void *>(model), reinterpret_cast<void *>(second), str(env, text)));
  } catch (const std::exception &e) {
    fail(env, e.what());
  } catch (...) {
    fail(env, "bergamot: translation failed");
  }
  return nullptr;
}

JNIEXPORT void JNICALL Java_org_offark_app_translate_BergamotNative_free(JNIEnv *, jclass, jlong model) {
  if (model != 0) offark::freeModel(reinterpret_cast<void *>(model));
}

}  // extern "C"
#endif  // OFFARK_NO_JNI
