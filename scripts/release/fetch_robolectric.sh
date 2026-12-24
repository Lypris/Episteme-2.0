#!/usr/bin/env bash
# Puts the Android jars of Robolectric where it looks for them. Robolectric downloads
# them itself in the middle of the tests, without trying again when Maven Central
# answers 429 (too many requests), which is common from the shared GitHub runners.
# A version that is missing here is still downloaded by Robolectric.
set -euo pipefail

repository=${1:-$HOME/.m2/repository}
# API 34 and 35 of Robolectric 4.16.1, the levels named in the tests.
for version in 14-robolectric-10818077-i7 15-robolectric-13954326-i7; do
  path=org/robolectric/android-all-instrumented/$version
  name=android-all-instrumented-$version.jar
  target=$repository/$path/$name
  if [ -f "$target" ]; then
    echo "already there: $name"
    continue
  fi
  mkdir -p "$(dirname "$target")"
  url=https://repo1.maven.org/maven2/$path/$name
  get() { curl --fail --silent --show-error --location --retry 8 --retry-all-errors --retry-max-time 900 "$@"; }
  expected=$(get "$url.sha512")
  get --output "$target.part" "$url"
  echo "${expected%% *}  $target.part" | sha512sum --check --quiet
  mv "$target.part" "$target"
  echo "downloaded: $name"
done
