# OffArk "Traducir" (F22): liboffark_translate.so = bergamot-translator (MPL-2.0, unmodified, from the
# pinned upstream commit, see build.sh) + OffArk's JNI bridge (Apache-2.0). Built by build.sh, not by Gradle.
cmake_minimum_required(VERSION 3.13)
project(offark_translate CXX C)

set(BERGAMOT_SRC "" CACHE PATH "Checkout of browsermt/bergamot-translator with its submodules")
if(NOT EXISTS "${BERGAMOT_SRC}/CMakeLists.txt")
  message(FATAL_ERROR "Set -DBERGAMOT_SRC=<bergamot-translator checkout> (build.sh does it)")
endif()
# No personal build paths in the .so: __FILE__ (asserts, error messages) and debug info get neutral
# prefixes instead of this machine's checkout, build and NDK folders. add_compile_options reaches every
# subproject, also the ones (Marian) that overwrite CMAKE_CXX_FLAGS.
get_filename_component(_bergamot_src "${BERGAMOT_SRC}" ABSOLUTE)
set(_maps "${_bergamot_src}=/bergamot" "${CMAKE_BINARY_DIR}=/build" "${CMAKE_SOURCE_DIR}=/offark")
if(ANDROID_NDK)
  list(APPEND _maps "${ANDROID_NDK}=/ndk")
endif()
foreach(_map ${_maps})
  add_compile_options("-ffile-prefix-map=${_map}" "-fdebug-prefix-map=${_map}" "-fmacro-prefix-map=${_map}")
endforeach()

add_subdirectory(${BERGAMOT_SRC} bergamot EXCLUDE_FROM_ALL)

# Marian embeds the whole CMake cache (with this machine's folders) in build_info.cpp for "--build-info".
# OffArk never shows it: replace the generated file with a fixed text (copied only when it changes).
get_target_property(_marian_bin marian BINARY_DIR)
file(WRITE ${CMAKE_BINARY_DIR}/offark_build_info.cpp [=[
#include "common/build_info.h"
// Replaced by OffArk's native/bergamot-android/CMakeLists.txt: no build machine details in the library.
std::string marian::cmakeBuildOptions() { return "OffArk build of bergamot-translator (see build.sh)\n"; }
std::string marian::cmakeBuildOptionsAdvanced() { return marian::cmakeBuildOptions(); }
]=])
configure_file(${CMAKE_BINARY_DIR}/offark_build_info.cpp ${_marian_bin}/common/build_info.cpp COPYONLY)

add_library(offark_translate SHARED offark_translate.cpp)
target_link_libraries(offark_translate PRIVATE bergamot-translator)
# Only the three JNI functions are exported; the rest is hidden so the linker can drop what is unused.
set_target_properties(offark_translate PROPERTIES CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN ON)
target_link_options(offark_translate PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
if(ANDROID)
  target_link_libraries(offark_translate PRIVATE log)
endif()

# PC check of the very same Android code under qemu-user (README.md): a static program, no JNI.
add_executable(offark-translate-cli EXCLUDE_FROM_ALL offark_translate_cli.cpp offark_translate.cpp)
target_compile_definitions(offark-translate-cli PRIVATE OFFARK_NO_JNI=1)
target_link_libraries(offark-translate-cli PRIVATE bergamot-translator)
if(ANDROID)
  # Fully static so it runs under qemu-user on a Linux PC. The NDK always adds -landroid -llog, which only
  # exist as shared libraries: empty static stand-ins satisfy the linker (liblog writes to stderr instead).
  set(STUB_DIR ${CMAKE_CURRENT_BINARY_DIR}/static-stubs)
  # liblog: cpuinfo's logger writes warnings to logcat; on the PC they go to stderr instead.
  file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/static_stub.c [=[
#include <stdarg.h>
#include <stdio.h>
int __android_log_write(int prio, const char *tag, const char *text) { return fprintf(stderr, "%s: %s\n", tag, text); }
int __android_log_vprint(int prio, const char *tag, const char *fmt, va_list ap) { return vfprintf(stderr, fmt, ap); }
]=])
  foreach(lib android log)
    add_library(offark_stub_${lib} STATIC EXCLUDE_FROM_ALL ${CMAKE_CURRENT_BINARY_DIR}/static_stub.c)
    set_target_properties(offark_stub_${lib} PROPERTIES OUTPUT_NAME ${lib} ARCHIVE_OUTPUT_DIRECTORY ${STUB_DIR})
    add_dependencies(offark-translate-cli offark_stub_${lib})
  endforeach()
  target_link_options(offark-translate-cli PRIVATE -static -L${STUB_DIR})
endif()
