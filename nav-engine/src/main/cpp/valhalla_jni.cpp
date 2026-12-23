// JNI bridge to the embedded Valhalla runtime (tyr::actor_t over a local .valhalla.tar).
// Recipe (blueprint Phase 2 / guardrail B): cross-compile libvalhalla with
// ENABLE_DATA_TOOLS/SERVICES/HTTP/TOOLS/TESTS/BENCHMARKS = OFF (see CMakeLists.txt),
// so only Boost + Protobuf + NDK zlib remain. When the valhalla-src tree is absent
// CMake now FATAL_ERRORs when the tree/deps are missing (no silent stub .so).
#include <android/log.h>
#include <jni.h>
#include <mutex>
#include <string>

#if __has_include(<valhalla/tyr/actor.h>)
#include <valhalla/tyr/actor.h>
#include <boost/property_tree/json_parser.hpp>
#include <boost/property_tree/ptree.hpp>
#include <sstream>
#include "valhalla_default_config.h"
#define RYDNEX_HAVE_VALHALLA 1
#endif

#define RLOG(...) __android_log_print(ANDROID_LOG_ERROR, "ValhallaJNI", __VA_ARGS__)

namespace {

std::mutex g_mutex;
#ifdef RYDNEX_HAVE_VALHALLA
std::unique_ptr<valhalla::tyr::actor_t> g_actor;
#endif

#ifdef RYDNEX_HAVE_VALHALLA
// Recursively overlays user keys onto the (full) default Valhalla config.
void overlay(boost::property_tree::ptree& base, const boost::property_tree::ptree& over) {
  using path = boost::property_tree::ptree::path_type;
  for (const auto& kv : over) {
    if (kv.second.empty()) {
      base.put(path(kv.first, '\0'), kv.second.data());
    } else {
      auto child = base.get_child_optional(path(kv.first, '\0'));
      if (!child) child = base.put_child(path(kv.first, '\0'), boost::property_tree::ptree{});
      overlay(*child, kv.second);
    }
  }
}
#endif

std::string toStdString(JNIEnv* env, jstring value) {
  if (value == nullptr) return {};
  const char* chars = env->GetStringUTFChars(value, nullptr);
  std::string out = chars == nullptr ? std::string{} : std::string(chars);
  if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
  return out;
}

}  // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_id_moto_nav_engine_routing_ValhallaEngine_nativeInit(JNIEnv* env, jclass,
                                                          jstring tileExtractTarPath,
                                                          jstring configJson) {
  std::lock_guard<std::mutex> lock(g_mutex);
#ifdef RYDNEX_HAVE_VALHALLA
  try {
    std::string config = toStdString(env, configJson);
    if (config.empty()) {
      std::string tar = toStdString(env, tileExtractTarPath);
      config = "{\"mjolnir\":{\"tile_extract\":\"" + tar + "\",\"traffic_extract\":\"\"}}";
    }
    boost::property_tree::ptree user;
    std::stringstream stream(config);
    boost::property_tree::read_json(stream, user);
    boost::property_tree::ptree ptree;
    std::stringstream defs(kValhallaDefaultConfigJson);
    boost::property_tree::read_json(defs, ptree);
    overlay(ptree, user);
    g_actor = std::make_unique<valhalla::tyr::actor_t>(ptree);
    return JNI_TRUE;
  } catch (const std::exception& e) {
    RLOG("nativeInit failed (config/JSON/tiles): %s", e.what());
    g_actor.reset();
    return JNI_FALSE;
  }
#else
  (void)env; (void)tileExtractTarPath; (void)configJson;
  return JNI_FALSE;
#endif
}

JNIEXPORT jstring JNICALL
Java_id_moto_nav_engine_routing_ValhallaEngine_nativeRoute(JNIEnv* env, jclass, jstring requestJson) {
  std::lock_guard<std::mutex> lock(g_mutex);
#ifdef RYDNEX_HAVE_VALHALLA
  if (!g_actor) return nullptr;
  try {
    std::string response = g_actor->route(toStdString(env, requestJson));
    g_actor->cleanup();  // required between requests: resets worker state/tile cache refs
    return env->NewStringUTF(response.c_str());
  } catch (const std::exception& e) {
    RLOG("route failed: %s", e.what());
    g_actor->cleanup();
    return nullptr;
  }
#else
  (void)env; (void)requestJson;
  return nullptr;
#endif
}

JNIEXPORT jstring JNICALL
Java_id_moto_nav_engine_routing_ValhallaEngine_nativeTraceRoute(JNIEnv* env, jclass, jstring requestJson) {
  std::lock_guard<std::mutex> lock(g_mutex);
#ifdef RYDNEX_HAVE_VALHALLA
  if (!g_actor) return nullptr;
  try {
    std::string response = g_actor->trace_route(toStdString(env, requestJson));
    g_actor->cleanup();  // required between requests: resets worker state/tile cache refs
    return env->NewStringUTF(response.c_str());
  } catch (const std::exception& e) {
    RLOG("trace_route failed: %s", e.what());
    g_actor->cleanup();
    return nullptr;
  }
#else
  (void)env; (void)requestJson;
  return nullptr;
#endif
}

JNIEXPORT void JNICALL
Java_id_moto_nav_engine_routing_ValhallaEngine_nativeClose(JNIEnv* env, jclass) {
  std::lock_guard<std::mutex> lock(g_mutex);
#ifdef RYDNEX_HAVE_VALHALLA
  g_actor.reset();  // releases GraphReader mmap before the pack file is swapped
#else
  (void)env;
#endif
}

}  // extern "C"
