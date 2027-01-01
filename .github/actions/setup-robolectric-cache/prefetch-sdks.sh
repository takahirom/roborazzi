#!/usr/bin/env bash
# Warm the local Maven cache for the RenderThread screenshot tests.

set -euo pipefail
mirror=https://maven-central.storage-download.googleapis.com/maven2
group_path=org/robolectric/android-all-instrumented
manifest=${1:?SDK manifest path is required}
while IFS= read -r version || [ -n "$version" ]; do
  [ -n "$version" ] || continue
  artifact="android-all-instrumented-$version.jar"
  cache_dir="$HOME/.m2/repository/$group_path/$version"
  [ ! -s "$cache_dir/$artifact" ] || continue
  mkdir -p "$cache_dir"
  tmp=$(mktemp -d "$cache_dir/.prefetch.XXXXXX")
  trap 'rm -rf "$tmp"' EXIT
  url="$mirror/$group_path/$version/$artifact"
  curl --fail --silent --show-error --location --retry 3 --retry-all-errors \
    --connect-timeout 15 --max-time 120 --retry-max-time 150 \
    "$url.sha512" -o "$tmp/$artifact.sha512"
  curl --fail --silent --show-error --location --retry 3 --retry-all-errors \
    --connect-timeout 15 --max-time 120 --retry-max-time 150 \
    "$url" -o "$tmp/$artifact"
  (cd "$tmp" && printf '%s  %s\n' "$(cat "$artifact.sha512")" "$artifact" | shasum -a 512 --check --strict)
  mv "$tmp/$artifact" "$cache_dir/$artifact"
  rm -r "$tmp"
  trap - EXIT
done < "$manifest"
