cmake_minimum_required(VERSION 3.22)
project(valhalla_jni C CXX)

find_program(RYDNEX_CCACHE_PROGRAM ccache)
if(RYDNEX_CCACHE_PROGRAM)
  message(STATUS "valhalla_jni: using ccache (${RYDNEX_CCACHE_PROGRAM})")
  set(CMAKE_C_COMPILER_LAUNCHER "${RYDNEX_CCACHE_PROGRAM}")
  set(CMAKE_CXX_COMPILER_LAUNCHER "${RYDNEX_CCACHE_PROGRAM}")
endif()

# Guardrail B3: Valhalla C++ is ALWAYS built Release (even for debug APKs).
# An -O0 Valhalla .so is >150MB and routes 15-20x slower. Strip symbols at packaging time.
set(CMAKE_BUILD_TYPE Release CACHE STRING "Valhalla native build type" FORCE)

# 32-bit ABIs (armeabi-v7a): 64-bit off_t so >2GB tile packs / mmap offsets work.
add_compile_definitions(_FILE_OFFSET_BITS=64)

set(VALHALLA_SRC "${CMAKE_CURRENT_SOURCE_DIR}/valhalla-src")

# Auto-resolve the cross-compiled dependency prefix (tools/valhalla-android/build_deps.sh);
# RYDNEX_VALHALLA_DEPS only overrides when set.
if(DEFINED ENV{RYDNEX_VALHALLA_DEPS})
  set(RYDNEX_DEPS "$ENV{RYDNEX_VALHALLA_DEPS}")
else()
  get_filename_component(RYDNEX_DEPS
    "${CMAKE_CURRENT_SOURCE_DIR}/../../../../tools/valhalla-android/deps" ABSOLUTE)
endif()

if(ANDROID_ABI STREQUAL "arm64-v8a")
  set(RYDNEX_PROTOBUF "${RYDNEX_DEPS}/protobuf-arm64")
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
  set(RYDNEX_PROTOBUF "${RYDNEX_DEPS}/protobuf-armeabi-v7a")
else()
  message(FATAL_ERROR "valhalla_jni: unsupported ANDROID_ABI='${ANDROID_ABI}' (arm64-v8a, armeabi-v7a only)")
endif()

foreach(req
    "${VALHALLA_SRC}/CMakeLists.txt"
    "${RYDNEX_DEPS}/boost/boost/version.hpp"
    "${RYDNEX_PROTOBUF}/lib/libprotobuf.a"
    "${RYDNEX_DEPS}/protoc-host/bin/protoc")
  if(NOT EXISTS "${req}")
    message(FATAL_ERROR "valhalla_jni: missing '${req}'. Run tools/valhalla-android/build_deps.sh "
                        "and vendor valhalla-src (tag 3.9.3) - no stub .so fallback.")
  endif()
endforeach()

set(BOOST_ROOT "${RYDNEX_DEPS}/boost" CACHE PATH "" FORCE)
set(Boost_NO_SYSTEM_PATHS ON CACHE BOOL "" FORCE)
set(Boost_INCLUDE_DIR "${RYDNEX_DEPS}/boost" CACHE PATH "" FORCE)
set(Boost_NO_BOOST_CMAKE ON CACHE BOOL "" FORCE)
set(Protobuf_ROOT "${RYDNEX_PROTOBUF}" CACHE PATH "" FORCE)
set(Protobuf_PROTOC_EXECUTABLE "${RYDNEX_DEPS}/protoc-host/bin/protoc" CACHE FILEPATH "" FORCE)
list(PREPEND CMAKE_PREFIX_PATH "${RYDNEX_PROTOBUF}")
list(PREPEND CMAKE_FIND_ROOT_PATH "${RYDNEX_PROTOBUF}" "${RYDNEX_DEPS}/boost")
set(ENABLE_LZ4 OFF CACHE BOOL "" FORCE)
# Guardrail B1: mobile runtime only - drop every non-runtime Valhalla module so the
# native dependency surface shrinks to Boost + Protobuf + NDK zlib.
set(ENABLE_DATA_TOOLS OFF CACHE BOOL "" FORCE)
set(ENABLE_SERVICES OFF CACHE BOOL "" FORCE)
set(ENABLE_HTTP OFF CACHE BOOL "" FORCE)
set(ENABLE_TOOLS OFF CACHE BOOL "" FORCE)
set(ENABLE_PYTHON_BINDINGS OFF CACHE BOOL "" FORCE)
set(ENABLE_TESTS OFF CACHE BOOL "" FORCE)
set(ENABLE_BENCHMARKS OFF CACHE BOOL "" FORCE)
set(ENABLE_SINGLE_FILES_TAR OFF CACHE BOOL "" FORCE)
set(ENABLE_GDAL OFF CACHE BOOL "" FORCE)
set(ENABLE_CCACHE OFF CACHE BOOL "" FORCE)
set(ENABLE_COVERAGE OFF CACHE BOOL "" FORCE)
set(ENABLE_SANITIZERS OFF CACHE BOOL "" FORCE)
set(ENABLE_WERROR OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
add_subdirectory("${VALHALLA_SRC}" valhalla-build)

add_library(sqlite_poi STATIC sqlite/sqlite3.c)
target_compile_definitions(sqlite_poi PRIVATE
  SQLITE_ENABLE_FTS5
  SQLITE_ENABLE_RTREE
  SQLITE_OMIT_LOAD_EXTENSION
  SQLITE_THREADSAFE=2
  SQLITE_DEFAULT_MEMSTATUS=0)

# Zstandard (decompress only) for streaming .zst pack installs.
file(GLOB ZSTD_SOURCES "${CMAKE_CURRENT_SOURCE_DIR}/zstd/common/*.c" "${CMAKE_CURRENT_SOURCE_DIR}/zstd/decompress/*.c")
add_library(zstd_dec STATIC ${ZSTD_SOURCES})
target_include_directories(zstd_dec PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/zstd" "${CMAKE_CURRENT_SOURCE_DIR}/zstd/common")
target_compile_definitions(zstd_dec PRIVATE ZSTD_DISABLE_ASM=1 ZSTD_LEGACY_SUPPORT=0 DEBUGLEVEL=0 XXH_NAMESPACE=ZSTD_)
set_target_properties(zstd_dec PROPERTIES POSITION_INDEPENDENT_CODE ON C_VISIBILITY_PRESET hidden)

add_library(valhalla_jni SHARED valhalla_jni.cpp poi_sqlite_jni.cpp zstd_jni.cpp)
target_include_directories(valhalla_jni PRIVATE "${VALHALLA_SRC}" "${VALHALLA_SRC}/valhalla" "${CMAKE_CURRENT_BINARY_DIR}/valhalla-build/src"
  "${VALHALLA_SRC}/third_party/rapidjson/include" "${VALHALLA_SRC}/third_party/date/include"
  "${VALHALLA_SRC}/third_party/unordered_dense/include" "${VALHALLA_SRC}/third_party/microtar/src" "${RYDNEX_PROTOBUF}/include")
target_link_libraries(valhalla_jni PRIVATE valhalla sqlite_poi zstd_dec log)

set_target_properties(valhalla_jni PROPERTIES
  CXX_VISIBILITY_PRESET hidden
  C_VISIBILITY_PRESET hidden
  VISIBILITY_INLINES_HIDDEN ON)
