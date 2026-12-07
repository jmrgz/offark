#!/usr/bin/env bash
# Builds the local AI engine of "OffArk + IA" (F19): llama.cpp for Android arm64-v8a (Android 9+) plus
# OffArk's JNI bridge, and copies the libraries into the app's "ia" variant only:
#   app/composeApp/src/androidMain/jniLibs/arm64-v8a/
#     liboffark_llm.so                       JNI bridge (org.offark.app.llm.LlamaNative)
#     libllama.so libggml.so libggml-base.so llama.cpp / ggml
#     libggml-cpu-android_*.so               one per CPU family; ggml picks the best one at run time
# With CLI=1 it also builds offark-llm-cli (static arm64 program) for the PC check under qemu (README.md).
#
#   native/llama-android/build.sh [work-dir]          (default: ../llama-build next to the repo)
#   JOBS=2 CLI=1 native/llama-android/build.sh
#
# Needs: git, the Android SDK with NDK 27.3.13750724 and CMake 3.31.6 (the same as native/bergamot-android),
# bash (Git Bash on Windows). ANDROID_HOME, else %LOCALAPPDATA%/Android/Sdk.
# llama.cpp is used exactly as published at the pinned tag (MIT): no patches.
# The end of this script checks that no folder of the build machine is left in the libraries.
set -euo pipefail

LLAMA_REPO=https://github.com/ggml-org/llama.cpp.git
LLAMA_TAG=b12470
LLAMA_COMMIT=dde9de82cbb9b1050ae75c95ab9a9f955340647f   # tag b12470, 17 Nov 2026
NDK_VERSION=27.3.13750724
CMAKE_VERSION=3.31.6
JOBS=${JOBS:-2}
CLI=${CLI:-0}

here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../.." && pwd)"
work="${1:-$repo/../llama-build}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-${LOCALAPPDATA:-$HOME/AppData/Local}/Android/Sdk}}"
sdk="$(cd "$sdk" && pwd)"
ndk="$sdk/ndk/$NDK_VERSION"
cmbin="$sdk/cmake/$CMAKE_VERSION/bin"
[ -d "$ndk" ] || { echo "NDK $NDK_VERSION not found in $sdk (sdkmanager \"ndk;$NDK_VERSION\")"; exit 1; }
[ -d "$cmbin" ] || { echo "CMake $CMAKE_VERSION not found in $sdk (sdkmanager \"cmake;$CMAKE_VERSION\")"; exit 1; }
exe=""; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) exe=".exe";; esac

mkdir -p "$work"
work="$(cd "$work" && pwd)"
src="$work/src"
if [ ! -d "$src/.git" ]; then
  git -c core.autocrlf=false clone --depth 1 --branch "$LLAMA_TAG" "$LLAMA_REPO" "$src"
fi
got="$(git -C "$src" rev-parse HEAD)"
[ "$got" = "$LLAMA_COMMIT" ] || { echo "llama.cpp checkout is $got, expected $LLAMA_COMMIT ($LLAMA_TAG)"; exit 1; }

configure() {  # <build dir> <extra cmake args...>
  local out="$1"; shift
  "$cmbin/cmake$exe" -S "$here" -B "$out" -G Ninja -Wno-dev -Wno-deprecated \
    -DCMAKE_MAKE_PROGRAM="$cmbin/ninja$exe" \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release -DLLAMA_SRC="$src" "$@"
}

strip="$ndk/toolchains/llvm/prebuilt/$(ls "$ndk/toolchains/llvm/prebuilt" | head -1)/bin/llvm-strip$exe"
dest="$repo/app/composeApp/src/androidMain/jniLibs/arm64-v8a"

out="$work/android-arm64"
configure "$out" -DOFFARK_CLI=OFF
"$cmbin/ninja$exe" -C "$out" -j "$JOBS" offark_llm
mkdir -p "$dest"
# Only this engine's libraries: the translator (liboffark_translate.so, native/bergamot-android) lives here too.
rm -f "$dest"/liboffark_llm.so "$dest"/libllama.so "$dest"/libggml*.so
for f in "$out"/bin/*.so; do
  "$strip" --strip-unneeded -o "$dest/$(basename "$f")" "$f"
done
ls -l "$dest"

if [ "$CLI" = 1 ]; then
  cli="$work/android-arm64-cli"
  configure "$cli" -DOFFARK_CLI=ON
  "$cmbin/ninja$exe" -C "$cli" -j "$JOBS" offark-llm-cli
  "$strip" -o "$work/offark-llm-cli" "$cli/bin/offark-llm-cli"
  ls -l "$work/offark-llm-cli"
fi

# No folder of this machine may end up in the published libraries (CMakeLists.txt maps them to neutral
# prefixes). Case-insensitive on a lower-cased copy: `grep -i` aborts on binaries in some Git for Windows builds.
leaks=0
lower="$work/lib.lower"
for so in "$dest"/*.so; do
  LC_ALL=C tr 'A-Z' 'a-z' < "$so" > "$lower"
  for p in "$work" "$sdk" "$repo" "$HOME" "${USERNAME:-${USER:-}}"; do
    [ -n "$p" ] || continue
    for form in "$p" "$(cygpath -m "$p" 2>/dev/null || true)" "$(cygpath -w "$p" 2>/dev/null || true)"; do
      f="$(printf '%s' "$form" | LC_ALL=C tr 'A-Z' 'a-z')"
      if [ ${#f} -ge 4 ] && LC_ALL=C grep -aqF -- "$f" "$lower"; then
        echo "Build path still inside $(basename "$so"): $form"; leaks=1
      fi
    done
  done
done
rm -f "$lower"
[ "$leaks" = 0 ] || exit 1
echo "llama.cpp $LLAMA_TAG ($LLAMA_COMMIT), NDK $NDK_VERSION -> $dest"
