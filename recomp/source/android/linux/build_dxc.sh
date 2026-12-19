#!/bin/bash
# DirectXShaderCompiler for Android ARM64 (builds/android_dxc/lib/libdxcompiler.so). Linux version of build_dxc.bat.
set -euo pipefail
. "$(dirname "$0")/env.sh"
cd "$FS_ROOT"
H=builds/dxc_host O=builds/android_dxc_build D=tools/dxc-src
# DXC checks its generated headers after formatting them, so it needs the clang-format generation it was written with
# (the NDK's is; a newer one from the system wraps two enums differently and the check fails).
COMMON=(-C $D/cmake/caches/PredefinedParams.cmake -DCMAKE_BUILD_TYPE=Release -DCLANG_FORMAT_EXE="$TC/clang-format"
    -DLLVM_INCLUDE_TESTS=OFF -DHLSL_INCLUDE_TESTS=OFF -DSPIRV_BUILD_TESTS=OFF)
"$CMAKE" -S $D -B $H -G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" "${COMMON[@]}" -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++ -DCMAKE_CXX_FLAGS=-Wno-everything
"$CMAKE" --build $H -j"$JOBS" --target llvm-tblgen clang-tblgen
"$CMAKE" -S $D -B $O "${ANDROID_FLAGS[@]}" "${COMMON[@]}" \
    -DCMAKE_CXX_FLAGS="-Wno-everything -ffile-prefix-map=$FS_ROOT=." -DCMAKE_C_FLAGS="-ffile-prefix-map=$FS_ROOT=." \
    -DLLVM_TABLEGEN="$FS_ROOT/$H/bin/llvm-tblgen" -DCLANG_TABLEGEN="$FS_ROOT/$H/bin/clang-tblgen" \
    -DLLVM_ENABLE_TERMINFO=OFF -DLLVM_ENABLE_ZLIB=OFF \
    -DLLVM_INFERRED_HOST_TRIPLE=aarch64-linux-android -DLLVM_HOST_TRIPLE=aarch64-linux-android -DLLVM_DEFAULT_TARGET_TRIPLE=dxil-ms-dx
"$CMAKE" --build $O -j"$JOBS" --target dxcompiler
install -D $O/lib/libdxcompiler.so builds/android_dxc/lib/libdxcompiler.so
echo "OK: builds/android_dxc/lib/libdxcompiler.so"
