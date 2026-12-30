// Native SQLite 3 (FTS5 + R*Tree) JNI bridge for offline POI search across *.poi.db packs.
#include <algorithm>
#include <android/log.h>
#include <cmath>
#include <jni.h>
#include <mutex>
#include <string>
#include <vector>
#include "sqlite/sqlite3.h"

#define POILOG(...) __android_log_print(ANDROID_LOG_WARN, "PoiSqliteJNI", __VA_ARGS__)

namespace {

constexpr double kEarthRadiusM = 6371000.0;
constexpr double kDegToRad = 3.14159265358979323846 / 180.0;
constexpr double kRadToDeg = 180.0 / 3.14159265358979323846;

std::once_flag gPoiOnce;
jclass gPoiClass = nullptr;
jmethodID gPoiCtor = nullptr;

bool ensurePoiJni(JNIEnv* env) {
  std::call_once(gPoiOnce, [env]() {
    jclass local = env->FindClass("id/moto/nav/engine/search/PoiResult");
    if (local == nullptr) return;
    jmethodID ctor = env->GetMethodID(
        local, "<init>",
        "(Ljava/lang/String;JDDLjava/lang/String;Ljava/lang/String;Ljava/lang/String;DDZD)V");
    if (ctor != nullptr) {
      gPoiClass = static_cast<jclass>(env->NewGlobalRef(local));
      gPoiCtor = ctor;
    }
    env->DeleteLocalRef(local);
  });
  return gPoiClass != nullptr && gPoiCtor != nullptr;
}

double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
  double dLat = (lat2 - lat1) * kDegToRad;
  double dLon = (lon2 - lon1) * kDegToRad;
  double sLat = std::sin(dLat * 0.5);
  double sLon = std::sin(dLon * 0.5);
  double a = sLat * sLat + std::cos(lat1 * kDegToRad) * std::cos(lat2 * kDegToRad) * sLon * sLon;
  return 2.0 * kEarthRadiusM * std::asin(std::min(1.0, std::sqrt(a)));
}

double bearingDeg(double lat1, double lon1, double lat2, double lon2) {
  double dLon = (lon2 - lon1) * kDegToRad;
  double rLat1 = lat1 * kDegToRad;
  double rLat2 = lat2 * kDegToRad;
  double y = std::sin(dLon) * std::cos(rLat2);
  double x = std::cos(rLat1) * std::sin(rLat2) - std::sin(rLat1) * std::cos(rLat2) * std::cos(dLon);
  double deg = std::fmod(std::atan2(y, x) * kRadToDeg, 360.0);
  return deg < 0.0 ? deg + 360.0 : deg;
}

std::string toStdString(JNIEnv* env, jstring value) {
  if (value == nullptr) return {};
  const char* chars = env->GetStringUTFChars(value, nullptr);
  std::string out = chars == nullptr ? std::string{} : std::string(chars);
  if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
  return out;
}

struct PoiRow {
  std::string osmType;
  jlong osmId;
  double lat;
  double lon;
  std::string name;
  std::string category;
  std::string extra;
  double distM;
  double bearingDeg;
  double score;
};

std::string colText(sqlite3_stmt* stmt, int col) {
  const unsigned char* txt = sqlite3_column_text(stmt, col);
  return txt ? reinterpret_cast<const char*>(txt) : std::string{};
}

jobjectArray marshalRows(JNIEnv* env, const std::vector<PoiRow>& rows, size_t count) {
  if (!ensurePoiJni(env)) return nullptr;
  jsize n = static_cast<jsize>(std::min(count, rows.size()));
  jobjectArray arr = env->NewObjectArray(n, gPoiClass, nullptr);
  for (jsize i = 0; i < n; ++i) {
    const PoiRow& r = rows[i];
    jstring osmType = env->NewStringUTF(r.osmType.c_str());
    jstring name = env->NewStringUTF(r.name.c_str());
    jstring category = env->NewStringUTF(r.category.c_str());
    jstring extra = env->NewStringUTF(r.extra.c_str());
    jobject obj = env->NewObject(gPoiClass, gPoiCtor, osmType, r.osmId, r.lat, r.lon, name,
                                 category, extra, r.distM, r.bearingDeg, JNI_FALSE, r.score);
    env->DeleteLocalRef(osmType);
    env->DeleteLocalRef(name);
    env->DeleteLocalRef(category);
    env->DeleteLocalRef(extra);
    if (obj != nullptr) {
      env->SetObjectArrayElement(arr, i, obj);
      env->DeleteLocalRef(obj);
    }
  }
  return arr;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_id_moto_nav_engine_search_SqlitePoiSearch_nativeOpen(JNIEnv* env, jclass, jstring path, jboolean disableMmap) {
  ensurePoiJni(env);
  std::string p = toStdString(env, path);
  if (p.empty()) return 0;
  sqlite3* db = nullptr;
  int rc = sqlite3_open_v2(p.c_str(), &db, SQLITE_OPEN_READONLY | SQLITE_OPEN_NOMUTEX, nullptr);
  if (rc != SQLITE_OK) {
    POILOG("sqlite3_open_v2(%s) failed: %s", p.c_str(), db ? sqlite3_errmsg(db) : "oom");
    if (db) sqlite3_close_v2(db);
    return 0;
  }
  const char* pragmas = disableMmap
      ? "PRAGMA mmap_size=0; PRAGMA cache_size=-4000; PRAGMA temp_store=MEMORY;"
      : sizeof(void*) == 4
      ? "PRAGMA mmap_size=16777216; PRAGMA cache_size=-2000; PRAGMA temp_store=MEMORY;"
      : "PRAGMA mmap_size=67108864; PRAGMA cache_size=-8000; PRAGMA temp_store=MEMORY;";
  sqlite3_exec(db, pragmas, nullptr, nullptr, nullptr);
  return reinterpret_cast<jlong>(db);
}

JNIEXPORT void JNICALL
Java_id_moto_nav_engine_search_SqlitePoiSearch_nativeClose(JNIEnv*, jclass, jlong handle) {
  if (handle != 0) sqlite3_close_v2(reinterpret_cast<sqlite3*>(handle));
}

JNIEXPORT jobjectArray JNICALL
Java_id_moto_nav_engine_search_SqlitePoiSearch_nativeFtsSearch(JNIEnv* env, jclass, jlong handle,
                                                               jstring ftsQuery, jdouble originLat,
                                                               jdouble originLon, jint limit) {
  if (handle == 0) return nullptr;
  sqlite3* db = reinterpret_cast<sqlite3*>(handle);
  std::string q = toStdString(env, ftsQuery);
  if (q.empty() || limit <= 0) return nullptr;

  const char* sql =
      "SELECT p.osm_type, p.osm_id, p.lat, p.lon, p.name, p.category, p.extra, "
      "bm25(poi_fts, 4.0, 1.5, 1.0) AS rank "
      "FROM poi_fts JOIN poi p ON poi_fts.rowid = p.id "
      "WHERE poi_fts MATCH ?1 ORDER BY rank LIMIT ?2";

  sqlite3_stmt* stmt = nullptr;
  if (sqlite3_prepare_v2(db, sql, -1, &stmt, nullptr) != SQLITE_OK) {
    POILOG("FTS prepare failed: %s", sqlite3_errmsg(db));
    return nullptr;
  }
  sqlite3_bind_text(stmt, 1, q.c_str(), -1, SQLITE_TRANSIENT);
  sqlite3_bind_int(stmt, 2, limit);

  std::vector<PoiRow> rows;
  rows.reserve(static_cast<size_t>(limit));
  while (sqlite3_step(stmt) == SQLITE_ROW) {
    double lat = sqlite3_column_double(stmt, 2);
    double lon = sqlite3_column_double(stmt, 3);
    double distM = haversineMeters(originLat, originLon, lat, lon);
    double bm25Rank = sqlite3_column_double(stmt, 7);
    double score = bm25Rank + std::log1p(distM / 1000.0) * 1.5;
    rows.push_back({colText(stmt, 0), static_cast<jlong>(sqlite3_column_int64(stmt, 1)), lat, lon,
                    colText(stmt, 4), colText(stmt, 5), colText(stmt, 6), distM,
                    bearingDeg(originLat, originLon, lat, lon), score});
  }
  sqlite3_finalize(stmt);
  return marshalRows(env, rows, rows.size());
}

JNIEXPORT jobjectArray JNICALL
Java_id_moto_nav_engine_search_SpatialRTreeQuery_nativeRTreeCategory(
    JNIEnv* env, jclass, jlong handle, jdouble minLat, jdouble maxLat, jdouble minLon,
    jdouble maxLon, jstring category, jdouble originLat, jdouble originLon) {
  if (handle == 0) return nullptr;
  sqlite3* db = reinterpret_cast<sqlite3*>(handle);
  std::string cat = toStdString(env, category);

  const char* sql =
      "SELECT p.osm_type, p.osm_id, p.lat, p.lon, p.name, p.category, p.extra "
      "FROM poi_rtree r JOIN poi p ON r.id = p.id "
      "WHERE r.minLat >= ?1 AND r.maxLat <= ?2 AND r.minLon >= ?3 AND r.maxLon <= ?4 "
      "AND p.category = ?5";

  sqlite3_stmt* stmt = nullptr;
  if (sqlite3_prepare_v2(db, sql, -1, &stmt, nullptr) != SQLITE_OK) {
    POILOG("RTree category prepare failed: %s", sqlite3_errmsg(db));
    return nullptr;
  }
  sqlite3_bind_double(stmt, 1, minLat);
  sqlite3_bind_double(stmt, 2, maxLat);
  sqlite3_bind_double(stmt, 3, minLon);
  sqlite3_bind_double(stmt, 4, maxLon);
  sqlite3_bind_text(stmt, 5, cat.c_str(), -1, SQLITE_TRANSIENT);

  std::vector<PoiRow> rows;
  while (sqlite3_step(stmt) == SQLITE_ROW) {
    double lat = sqlite3_column_double(stmt, 2);
    double lon = sqlite3_column_double(stmt, 3);
    double distM = haversineMeters(originLat, originLon, lat, lon);
    rows.push_back({colText(stmt, 0), static_cast<jlong>(sqlite3_column_int64(stmt, 1)), lat, lon,
                    colText(stmt, 4), colText(stmt, 5), colText(stmt, 6), distM,
                    bearingDeg(originLat, originLon, lat, lon), distM});
  }
  sqlite3_finalize(stmt);

  constexpr size_t kCap = 30;
  if (rows.size() > kCap) {
    std::partial_sort(rows.begin(), rows.begin() + kCap, rows.end(),
                      [](const PoiRow& a, const PoiRow& b) { return a.distM < b.distM; });
    return marshalRows(env, rows, kCap);
  }
  return marshalRows(env, rows, rows.size());
}

JNIEXPORT jobjectArray JNICALL
Java_id_moto_nav_engine_search_SpatialRTreeQuery_nativeRTreeBox(
    JNIEnv* env, jclass, jlong handle, jdouble minLat, jdouble maxLat, jdouble minLon,
    jdouble maxLon, jdouble originLat, jdouble originLon) {
  if (handle == 0) return nullptr;
  sqlite3* db = reinterpret_cast<sqlite3*>(handle);

  const char* sql =
      "SELECT p.osm_type, p.osm_id, p.lat, p.lon, p.name, p.category, p.extra "
      "FROM poi_rtree r JOIN poi p ON r.id = p.id "
      "WHERE r.minLat >= ?1 AND r.maxLat <= ?2 AND r.minLon >= ?3 AND r.maxLon <= ?4";

  sqlite3_stmt* stmt = nullptr;
  if (sqlite3_prepare_v2(db, sql, -1, &stmt, nullptr) != SQLITE_OK) {
    POILOG("RTree box prepare failed: %s", sqlite3_errmsg(db));
    return nullptr;
  }
  sqlite3_bind_double(stmt, 1, minLat);
  sqlite3_bind_double(stmt, 2, maxLat);
  sqlite3_bind_double(stmt, 3, minLon);
  sqlite3_bind_double(stmt, 4, maxLon);

  bool hasBest = false;
  PoiRow best{};
  while (sqlite3_step(stmt) == SQLITE_ROW) {
    double lat = sqlite3_column_double(stmt, 2);
    double lon = sqlite3_column_double(stmt, 3);
    double distM = haversineMeters(originLat, originLon, lat, lon);
    if (!hasBest || distM < best.distM) {
      hasBest = true;
      best = {colText(stmt, 0), static_cast<jlong>(sqlite3_column_int64(stmt, 1)), lat, lon,
              colText(stmt, 4), colText(stmt, 5), colText(stmt, 6), distM,
              bearingDeg(originLat, originLon, lat, lon), distM};
    }
  }
  sqlite3_finalize(stmt);

  if (!hasBest) return nullptr;
  std::vector<PoiRow> single{best};
  return marshalRows(env, single, 1);
}

}  // extern "C"
