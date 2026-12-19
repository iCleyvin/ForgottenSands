# Building the Android app on Linux

Same steps as [BUILDING.md](../../../BUILDING.md) (Android section), without Windows. You need your own copy of the
game. The translated code is generated from your `default.xex`: keep it, and everything under `builds/`, to yourself.

## Layout

The repository is used in place, as `repo/`:

```
<project folder>/
  repo/      <- this repository
  game/      <- default.xex of the Xbox 360 disc (the rest of the game is only needed on the phone)
  tools/     <- XenonRecomp, XenosRecomp, UnleashedRecomp/thirdparty, dxc-src, ffmpeg-src (see BUILDING.md)
  builds/    <- everything that is generated
```

Commits of the tools: `recomp/source/patches/versions.txt`. Apply the five patches of that folder as BUILDING.md says.
Build XenonRecomp and XenosRecomp with the system's clang: `cmake -S tools/XenonRecomp -B tools/XenonRecomp/build -G Ninja
-DCMAKE_BUILD_TYPE=Release -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++`, then `cmake --build`.

Android SDK: `ndk;29.0.14206865`, `cmake;3.31.6`, `build-tools;35.0.1`, `platforms;android-35`, and a JDK 17.
NDK 28 does not work (its C++ library has no `std::atomic_ref`).

## Steps

```sh
export JAVA_HOME=/path/to/jdk
L=repo/recomp/source/android/linux
bash $L/build_dxc.sh                        # once: the shader compiler
bash repo/recomp/source/android/build_ffmpeg.sh   # once: FFmpeg (set the paths at its top)
bash $L/build_game.sh                       # translates default.xex, builds the game code and libmain.so
DEBUGGABLE=1 bash $L/build_apk.sh           # builds/android_apk/ForgottenSands.apk
```

`env.sh` holds the paths; every one can be set from outside. `KEYSTORE`, `KEYSTORE_PASS` and `KEY_ALIAS` choose the
signing key (default: this computer's Android debug key).

## Profile-guided build (optional; 23.7 to 25.7 fps here, together with other changes)

1. Configure `recomp/source/ppc_lib` and `recomp/source` in new build folders with `-DCMAKE_CXX_FLAGS="-fprofile-generate
   -mllvm -vp-counters-per-site=2"`, the second one also with `-DCMAKE_SHARED_LINKER_FLAGS=-fprofile-generate` and
   `-DFS_PPC_LIB=<the first folder>/libForgottenSandsPPC.a`. Package it with `LIBMAIN=<folder>/libmain.so bash $L/build_apk.sh`.
2. In the app's `files/env.txt` put `LLVM_PROFILE_FILE=<app files>/juego.profraw` and `FS_LIVE=<app files>/live.txt`. Play a few
   minutes of varied places, then write `profile` into `live.txt`: the profile is written while the game runs.
3. `llvm-profdata merge`, and configure both again with `-fprofile-use=<file>.profdata -Wno-profile-instr-unprofiled
   -Wno-profile-instr-out-of-date`. With a new profile in the same folders build with `--clean-first`: ninja does not see that
   the profile changed.

The profile comes from your own copy of the game: keep it to yourself.
