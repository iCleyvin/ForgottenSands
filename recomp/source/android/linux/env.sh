# Paths of the Linux build (everything can be overridden from the environment). Layout: see recomp/BUILDING.md.
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
export FS_ROOT=${FS_ROOT:-$(cd "$HERE/../../../../.." && pwd)}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
export NDK=${NDK:-$ANDROID_HOME/ndk/29.0.14206865}
export TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
export CMAKE=${CMAKE:-$ANDROID_HOME/cmake/3.31.6/bin/cmake}
export NINJA=${NINJA:-$ANDROID_HOME/cmake/3.31.6/bin/ninja}
export BUILD_TOOLS=${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.1}
export PLATFORM_JAR=${PLATFORM_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}
export JAVA_HOME=${JAVA_HOME:?set JAVA_HOME to a JDK 17 or newer}
export JOBS=${JOBS:-$(($(nproc) * 3 / 5))}
export SRC=$FS_ROOT/repo/recomp/source
ANDROID_FLAGS=(-G Ninja -DCMAKE_MAKE_PROGRAM="$NINJA" -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake"
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-30 -DANDROID_STL=c++_shared)
