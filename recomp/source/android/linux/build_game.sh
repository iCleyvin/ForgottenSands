#!/bin/bash
# Translates default.xex (game/default.xex, your own copy) and builds it with the runtime as builds/android_runtime/libmain.so.
#   build_game.sh            translate if it was not done, build the game library and the runtime
#   build_game.sh --translate   translate again
set -euo pipefail
. "$(dirname "$0")/env.sh"
cd "$FS_ROOT"
if [ ! -f builds/ppc_arm/ppc_func_mapping.cpp ] || [ "${1:-}" = --translate ]; then
    mkdir -p builds/ppc_arm
    # The ARM translation is the same one: the memory barriers are macros (PPC_FENCE_*), only the output folder changes.
    sed -e 's|"../../|"../../../../|' -e 's|builds/ppc"|builds/ppc_arm"|' "$SRC/config/FS.toml" > "$SRC/config/FS_arm.toml"
    (cd "$SRC/config" && "$FS_ROOT/tools/XenonRecomp/build/XenonRecomp/XenonRecomp" FS_arm.toml "$FS_ROOT/tools/XenonRecomp/XenonUtils/ppc_context.h")
    rm "$SRC/config/FS_arm.toml"
fi
# The console's registers become local variables inside each function (local_registers.py): about 10 % less work for the CPU.
if [ ! -f builds/ppc_local/ppc_func_mapping.cpp ] || [ builds/ppc_arm/ppc_func_mapping.cpp -nt builds/ppc_local/ppc_func_mapping.cpp ]; then
    python3 "$SRC/ppc_lib/local_registers.py" builds/ppc_arm builds/ppc_local
fi
"$CMAKE" -S "$SRC/ppc_lib" -B builds/android_ppc "${ANDROID_FLAGS[@]}" -DFS_ROOT="$FS_ROOT" -DFS_PPC_DIR="$FS_ROOT/builds/ppc_local" -DCMAKE_BUILD_TYPE=Release
"$CMAKE" --build builds/android_ppc -j"$JOBS"
"$CMAKE" -S "$SRC" -B builds/android_runtime "${ANDROID_FLAGS[@]}" -DFS_ROOT="$FS_ROOT" -DCMAKE_BUILD_TYPE=RelWithDebInfo
"$CMAKE" --build builds/android_runtime -j"$JOBS" --target ForgottenSandsRecomp
echo "OK: builds/android_runtime/libmain.so"
