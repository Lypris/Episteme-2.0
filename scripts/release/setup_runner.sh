#!/usr/bin/env bash
# Prepares a GitHub ubuntu runner for the Android build. Not for a personal machine:
# it deletes the other NDKs and overwrites ~/.gradle/gradle.properties.
set -euo pipefail

: "${GITHUB_ACTIONS:?this script is only for GitHub runners}" "${ANDROID_HOME:?}" "${GITHUB_ENV:?}"
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
gradle_file=$root/app/build.gradle.kts

# First match of a `sed` capture in app/build.gradle.kts, or stop.
value() {
  local found
  found=$(sed -n "s/$1/\1/p" "$gradle_file" | head -n 1)
  [ -n "$found" ] || { echo "error: no $2 in $gradle_file" >&2; exit 1; }
  echo "$found"
}
ndk=$(value '^val androidNdkVersion = "\([0-9.]*\)".*' 'NDK version')
platform=$(value '^ *compileSdk = \([0-9]*\) *$' 'compileSdk')
platform_minor=$(value '^ *compileSdkMinor = \([0-9]*\) *$' 'compileSdkMinor')
cmake=$(value '^ *version = "\([0-9.]*\)" *$' 'CMake version')

# The runner comes with several NDKs of more than 2 GB each, none of them ours.
sudo rm -rf "$ANDROID_HOME"/ndk/*
sdkmanager=$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager
(yes || true) | "$sdkmanager" --licenses >/dev/null
"$sdkmanager" --install "ndk;$ndk" "cmake;$cmake" "platforms;android-$platform.$platform_minor" >/dev/null

# app/build.gradle.kts takes the Rust linker from these variables first, and the runner
# points them at its own NDK.
ndk_home=$ANDROID_HOME/ndk/$ndk
test -x "$ndk_home/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
for name in ANDROID_NDK ANDROID_NDK_HOME ANDROID_NDK_ROOT; do
  echo "$name=$ndk_home" >> "$GITHUB_ENV"
done

# The first cargo call installs the toolchain pinned in rust-toolchain.toml and its targets.
(cd "$root/rust/office-oxide-bridge" && cargo --version && rustc --version)

# The runner has 16 GB; the values of the project are for a smaller machine. The
# file in the user's home wins over the one of the project.
mkdir -p "$HOME/.gradle"
cat > "$HOME/.gradle/gradle.properties" <<'PROPERTIES'
org.gradle.jvmargs=-Xmx5g -XX:MaxMetaspaceSize=1g -XX:+UseG1GC -Dfile.encoding=UTF-8
kotlin.daemon.jvmargs=-Xmx4g
PROPERTIES

df -h /
