// Streaming Zstandard file decompressor (anti-OOM): fixed 64 KB input + 64 KB output buffers, never more than
// one frame window of RAM, no byte[] crossing JNI. Linked into libvalhalla_jni.so (both ABIs).
#include <android/log.h>
#include <jni.h>
#include <cstdio>
#include <cstdlib>
#include <string>
#include "zstd/zstd.h"

#define ZLOG(...) __android_log_print(ANDROID_LOG_ERROR, "ZstdJNI", __VA_ARGS__)

namespace {
constexpr size_t kChunk = 64 * 1024;

std::string toStdString(JNIEnv* env, jstring value) {
  if (value == nullptr) return {};
  const char* chars = env->GetStringUTFChars(value, nullptr);
  std::string out = chars == nullptr ? std::string{} : std::string(chars);
  if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
  return out;
}
}  // namespace

extern "C" {

/// @return decompressed byte count, or a negative value on error (-1 io, -2 zstd, -3 truncated/oom).
JNIEXPORT jlong JNICALL Java_id_moto_nav_engine_packs_ZstdDecompressor_nativeDecompress(JNIEnv* env, jclass,
                                                                                       jstring src, jstring dst) {
  std::string in_path = toStdString(env, src);
  std::string out_path = toStdString(env, dst);
  FILE* in = fopen(in_path.c_str(), "rb");
  if (in == nullptr) { ZLOG("cannot open %s", in_path.c_str()); return -1; }
  FILE* out = fopen(out_path.c_str(), "wb");
  if (out == nullptr) { ZLOG("cannot create %s", out_path.c_str()); fclose(in); return -1; }
  ZSTD_DStream* ds = ZSTD_createDStream();
  char* ibuf = static_cast<char*>(malloc(kChunk));
  char* obuf = static_cast<char*>(malloc(kChunk));
  long long total = 0;
  jlong result = 0;
  if (ds == nullptr || ibuf == nullptr || obuf == nullptr) {
    result = -3;
  } else {
    ZSTD_initDStream(ds);
    size_t last_hint = 1;
    bool eof = false;
    while (result == 0) {
      size_t read = fread(ibuf, 1, kChunk, in);
      if (read == 0) { eof = true; break; }
      ZSTD_inBuffer input = {ibuf, read, 0};
      while (input.pos < input.size) {
        ZSTD_outBuffer output = {obuf, kChunk, 0};
        last_hint = ZSTD_decompressStream(ds, &output, &input);
        if (ZSTD_isError(last_hint)) {
          ZLOG("zstd error: %s", ZSTD_getErrorName(last_hint));
          result = -2;
          break;
        }
        if (output.pos > 0) {
          if (fwrite(obuf, 1, output.pos, out) != output.pos) { ZLOG("write failed"); result = -1; break; }
          total += static_cast<long long>(output.pos);
        }
      }
    }
    if (result == 0 && (!eof || last_hint != 0)) {
      ZLOG("truncated zstd frame (hint=%zu)", last_hint);
      result = -3;
    }
  }
  if (fclose(out) != 0 && result == 0) result = -1;
  fclose(in);
  free(ibuf);
  free(obuf);
  if (ds != nullptr) ZSTD_freeDStream(ds);
  return result == 0 ? static_cast<jlong>(total) : result;
}

}  // extern "C"
