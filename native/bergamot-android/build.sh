#!/usr/bin/env bash
# Builds liboffark_translate.so (arm64-v8a) for "Traducir" (F22) and copies it into the app:
#   app/composeApp/src/androidMain/jniLibs/arm64-v8a/liboffark_translate.so
# Also builds offark-translate-cli (static arm64 program) for the PC check under qemu (README.md).
#
#   native/bergamot-android/build.sh [work-dir]        (default: ../bergamot-build next to the repo)
#
# Needs: git, the Android SDK with NDK 27.3.13750724 and CMake 3.31.6 (sdkmanager "ndk;27.3.13750724"
# "cmake;3.31.6"), bash (Git Bash on Windows). ANDROID_HOME, else %LOCALAPPDATA%/Android/Sdk.
# Uses at most 4 parallel compile jobs (JOBS=2 to go slower): the full build takes ~40 min on a laptop.
# bergamot-translator and its submodules are used exactly as published (MPL-2.0 and others, see README.md).
# Reproducible-ish: CMakeLists.txt maps the checkout, build and NDK folders to neutral prefixes
# (-ffile-prefix-map/-fdebug-prefix-map/-fmacro-prefix-map) and replaces Marian's embedded build info, and
# the end of this script checks that no folder of the build machine is left in the .so.
set -euo pipefail

BERGAMOT_REPO=https://github.com/browsermt/bergamot-translator.git
BERGAMOT_COMMIT=9271618ebbdc5d21ac4dc4df9e72beb7ce644774   # v0.4.5+9271618, 12 May 2024 (main)
NDK_VERSION=27.3.13750724
CMAKE_VERSION=3.31.6
JOBS=${JOBS:-4}

here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../.." && pwd)"
work="${1:-$repo/../bergamot-build}"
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
  git -c core.autocrlf=false clone "$BERGAMOT_REPO" "$src"
fi
git -C "$src" -c core.autocrlf=false checkout -q "$BERGAMOT_COMMIT"
git -C "$src" -c core.autocrlf=false submodule update --init --recursive -q

# pcre2 (for the sentence splitter) is an ExternalProject configured with a bare `cmake`: on Windows it
# would pick Visual Studio. These make it use the same Ninja + NDK toolchain.
export PATH="$cmbin:$PATH"
export CMAKE_GENERATOR=Ninja
export CMAKE_MAKE_PROGRAM="$cmbin/ninja$exe"

out="$work/android-arm64"
"$cmbin/cmake$exe" -S "$here" -B "$out" -G Ninja -Wno-dev -Wno-deprecated \
  -DCMAKE_MAKE_PROGRAM="$cmbin/ninja$exe" \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release \
  -DBERGAMOT_SRC="$src" \
  -DGIT_SUBMODULE=OFF -DBUILD_ARCH=armv8-a -DUSE_WASM_COMPATIBLE_SOURCE=OFF -DCOMPILE_CUDA=OFF -DUSE_MKL=OFF \
  -DUSE_DOXYGEN=OFF -DUSE_FBGEMM=OFF -DUSE_NCCL=OFF -DCOMPILE_LIBRARY_ONLY=ON -DSSPLIT_USE_INTERNAL_PCRE2=ON \
  -DUSE_STATIC_LIBS=ON -DCOMPILE_TESTS=OFF -DCOMPILE_UNIT_TESTS=OFF \
  -DCMAKE_C_FLAGS="-ffunction-sections -fdata-sections" -DCMAKE_CXX_FLAGS="-ffunction-sections -fdata-sections"
"$cmbin/ninja$exe" -C "$out" -j "$JOBS" offark_translate offark-translate-cli

strip="$ndk/toolchains/llvm/prebuilt/$(ls "$ndk/toolchains/llvm/prebuilt" | head -1)/bin/llvm-strip$exe"
dest="$repo/app/composeApp/src/androidMain/jniLibs/arm64-v8a"
mkdir -p "$dest"
"$strip" --strip-unneeded -o "$dest/liboffark_translate.so" "$out/liboffark_translate.so"
"$strip" -o "$work/offark-translate-cli" "$out/offark-translate-cli"
ls -l "$dest/liboffark_translate.so" "$work/offark-translate-cli"

# No folder of this machine may end up in the published library (CMakeLists.txt maps them to neutral
# prefixes and blanks Marian's embedded CMake cache). Fail loudly if one slipped through.
leaks=0
# Case-insensitive on a lower-cased copy: `grep -i` aborts on binaries in some Git for Windows builds.
lower="$work/liboffark_translate.lower"
LC_ALL=C tr 'A-Z' 'a-z' < "$dest/liboffark_translate.so" > "$lower"
for p in "$work" "$sdk" "$repo" "$HOME" "${USERNAME:-${USER:-}}"; do
  [ -n "$p" ] || continue
  for form in "$p" "$(cygpath -m "$p" 2>/dev/null || true)" "$(cygpath -w "$p" 2>/dev/null || true)"; do
    f="$(printf '%s' "$form" | LC_ALL=C tr 'A-Z' 'a-z')"
    if [ ${#f} -ge 4 ] && LC_ALL=C grep -aqF -- "$f" "$lower"; then
      echo "Build path still inside liboffark_translate.so: $form"; leaks=1
    fi
  done
done
rm -f "$lower"
[ "$leaks" = 0 ] || exit 1
echo "bergamot-translator $BERGAMOT_COMMIT, NDK $NDK_VERSION -> $dest/liboffark_translate.so"
