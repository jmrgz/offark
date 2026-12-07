# OffArk "Respuesta con IA" (F19): llama.cpp (MIT, unmodified, pinned tag in build.sh) + OffArk's JNI bridge
# (Apache-2.0). Built by build.sh, not by Gradle. Two configurations:
#   OFFARK_CLI=OFF (app):  shared libllama/libggml/libggml-base + one libggml-cpu-android_*.so per CPU family
#                          (picked at run time by ggml) + liboffark_llm.so (JNI)
#   OFFARK_CLI=ON  (PC):   static offark-llm-cli for the qemu check (README.md)
cmake_minimum_required(VERSION 3.14)
project(offark_llm C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_SRC "" CACHE PATH "Checkout of ggml-org/llama.cpp at the pinned tag")
option(OFFARK_CLI "Build the static PC check program instead of the app libraries" OFF)
if(NOT EXISTS "${LLAMA_SRC}/CMakeLists.txt")
  message(FATAL_ERROR "Set -DLLAMA_SRC=<llama.cpp checkout> (build.sh does it)")
endif()

# No personal build paths in the libraries: __FILE__ (GGML_ASSERT messages) and debug info get neutral prefixes.
get_filename_component(_llama_src "${LLAMA_SRC}" ABSOLUTE)
set(_maps "${_llama_src}=/llama.cpp" "${CMAKE_BINARY_DIR}=/build" "${CMAKE_SOURCE_DIR}=/offark")
if(ANDROID_NDK)
  list(APPEND _maps "${ANDROID_NDK}=/ndk")
endif()
foreach(_map ${_maps})
  add_compile_options("-ffile-prefix-map=${_map}" "-fdebug-prefix-map=${_map}" "-fmacro-prefix-map=${_map}")
endforeach()

# Only the library: no tools, server, tests, examples, downloads or network code (no curl/OpenSSL).
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_CONNECT OFF CACHE BOOL "" FORCE)
set(LLAMA_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)   # would download KleidiAI at configure time
set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
set(GGML_OPENCL OFF CACHE BOOL "" FORCE)

if(OFFARK_CLI)
  set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
  set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
  set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
else()
  set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
  set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
  set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
  # Android 15+ devices with 16 KB pages
  set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384 -Wl,--gc-sections")
  # The CPU variants (libggml-cpu-android_*.so) are MODULE libraries: they need the same flags (Google Play
  # rejected the first upload, 7 Dec 2026: "does not support 16 KB memory page sizes").
  set(CMAKE_MODULE_LINKER_FLAGS "${CMAKE_MODULE_LINKER_FLAGS} -Wl,-z,max-page-size=16384 -Wl,--gc-sections")
endif()
# Every library in one folder (build.sh copies them from there)
set(CMAKE_RUNTIME_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/bin)
set(CMAKE_LIBRARY_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/bin)
add_compile_options(-ffunction-sections -fdata-sections -Wno-deprecated-declarations)

add_subdirectory(${LLAMA_SRC} llama.cpp EXCLUDE_FROM_ALL)

if(OFFARK_CLI)
  add_executable(offark-llm-cli offark_llm_cli.cpp offark_llm.cpp)
  target_link_libraries(offark-llm-cli PRIVATE llama ggml)
  if(ANDROID)
    # Fully static so it runs under qemu-user on a Linux PC (same trick as native/bergamot-android):
    # the NDK always adds -landroid -llog, which only exist as shared libraries.
    set(STUB_DIR ${CMAKE_CURRENT_BINARY_DIR}/static-stubs)
    file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/static_stub.c [=[
#include <stdarg.h>
#include <stdio.h>
int __android_log_write(int prio, const char *tag, const char *text) { return fprintf(stderr, "%s: %s\n", tag, text); }
int __android_log_vprint(int prio, const char *tag, const char *fmt, va_list ap) { return vfprintf(stderr, fmt, ap); }
]=])
    foreach(lib android log)
      add_library(offark_stub_${lib} STATIC ${CMAKE_CURRENT_BINARY_DIR}/static_stub.c)
      set_target_properties(offark_stub_${lib} PROPERTIES OUTPUT_NAME ${lib} ARCHIVE_OUTPUT_DIRECTORY ${STUB_DIR})
      add_dependencies(offark-llm-cli offark_stub_${lib})
    endforeach()
    target_link_options(offark-llm-cli PRIVATE -static -L${STUB_DIR})
    target_link_libraries(offark-llm-cli PRIVATE log)
  endif()
else()
  add_library(offark_llm SHARED offark_llm.cpp offark_llm_jni.cpp)
  target_link_libraries(offark_llm PRIVATE llama ggml)
  if(ANDROID)
    target_link_libraries(offark_llm PRIVATE log)
  endif()
  # Only the JNI functions are exported. The CPU variants (loaded with dlopen by ggml) are dependencies of
  # ggml, so building offark_llm builds them too. CMake never adds a versioned SONAME on Android.
  set_target_properties(offark_llm PROPERTIES CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN ON)
endif()
