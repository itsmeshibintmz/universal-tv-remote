#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
repo=itsmeshibintmz/universal-tv-remote
version=$(awk '/versionName =/ {gsub(/"/,"",$3);print $3}' build.gradle.kts)
code=$(awk '/versionCode =/ {print $3}' build.gradle.kts)
tag="v$version"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$code" =~ ^[1-9][0-9]*$ ]]
notes="releases/$tag.md"
test -s "$notes"
keys="${REMOTE_KEYS:-$HOME/.android/universal-tv-remote}"
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
test -r "$keys/password" && test -r "$keys/release.p12" || { echo "Missing signing files" >&2; exit 1; }
if [[ "${1:-}" == --publish ]]; then
    [[ -z "$(git status --porcelain)" ]] || { echo "Commit pending changes first"; exit 1; }
    git fetch origin main --tags
    [[ "$(git rev-parse HEAD)" == "$(git rev-parse origin/main)" ]] || exit 1
    previous=$(git tag --sort=-version:refname -l 'v*' | head -1)
    if [[ -n "$previous" ]]; then
        old=$(git show "$previous:build.gradle.kts" | awk '/versionCode =/ {print $3}')
        (( code > old )) || { echo "Increase versionCode"; exit 1; }
        [[ "$(printf '%s\n' "$previous" "$tag" | sort -V | tail -1)" == "$tag" && "$tag" != "$previous" ]] || exit 1
    fi
fi
./gradlew testDebugUnitTest assembleRelease
mkdir -p build/distribution
apk=Universal-TV-Remote.apk
"$tools/apksigner" sign --ks "$keys/release.p12" --ks-pass "file:$keys/password" \
    --out "build/distribution/$apk" build/outputs/apk/release/UniversalTVRemote-release-unsigned.apk
(
    cd build/distribution
    "$tools/apksigner" verify --verbose "$apk"
    shasum -a 256 "$apk" > SHA256SUMS
)
if [[ "${1:-}" == --publish ]]; then
    gh release create "$tag" "build/distribution/$apk" build/distribution/SHA256SUMS \
        --repo "$repo" --target "$(git rev-parse HEAD)" --title "$tag - $(head -1 "$notes")" \
        --notes-file "$notes"
fi
