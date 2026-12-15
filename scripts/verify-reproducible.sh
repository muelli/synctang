#!/bin/bash
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Build a release again, somewhere else, and compare the result with the release.
#
#   scripts/verify-reproducible.sh <tag>        e.g. v477
#
# f-droid.org builds a tagged commit again, in a directory of its own, and publishes the developer's APK only if its
# rebuild has the same files. This does the same, so that a release which they could not verify is found out here,
# the day it is made and again every week (.github/workflows/verify-reproducible.yml), and not when it is submitted.
#
# What the build needs is what the release build needs, and is not set up here: JDK 21, Go as go.mod says (1.26.0),
# the Android SDK (ANDROID_HOME) and the NDK (ANDROID_NDK_HOME). The release is downloaded from the GitHub release
# (REPOSITORY, default muelli/synctang); WORK is where it is built (default a new directory).
set -euo pipefail

tag=${1:?usage: verify-reproducible.sh <tag>}
if ! [[ "$tag" =~ ^v[0-9]+$ ]]; then
	echo "verify-reproducible: '$tag' is not a release tag (v<versionCode>)" >&2
	exit 2
fi
code=${tag#v}
repository=${REPOSITORY:-muelli/synctang}
here="$(cd "$(dirname "$0")" && pwd)"
work=${WORK:-$(mktemp -d)}
# A directory that is not this checkout's and not the runner's, as a build server has its own.
build=$work/build/com.github.muelli.synctang
mkdir -p "$work"

echo "== the release APK"
curl -fsSL --retry 3 -o "$work/released.apk" "https://github.com/$repository/releases/download/$tag/synctang-$code.apk"
ls -l "$work/released.apk"

echo "== the source of $tag, in $build"
rm -rf "$build"
git clone --quiet "https://github.com/$repository.git" "$build"
git -C "$build" checkout --quiet "$tag"
actual=$(git -C "$build" rev-list --count HEAD)
if [ "$actual" != "$code" ]; then
	echo "verify-reproducible: $tag is on a commit whose version is $actual" >&2
	exit 1
fi

echo "== the build"
sh "$build/scripts/install-gomobile.sh"
gopath=$(go env GOPATH)
export PATH="$gopath/bin:$PATH"
# Maven Central answers 429 to shared runners now and then; a try later is enough.
built=""
for attempt in 1 2 3; do
	if (cd "$build/android" && ./gradlew assembleRelease --stacktrace) 2>&1 | tee "$work/gradle.log"; then
		built=yes
		break
	fi
	echo "the build failed (try $attempt of 3)" >&2
	if [ "$attempt" -lt 3 ]; then sleep $((attempt * 90)); fi
done
if [ -z "$built" ]; then
	# Said in lines the workflow turns into its annotation, since a job log needs a login to read.
	echo "verify-reproducible: the build failed three times; the last error lines of Gradle:" >&2
	grep -E 'What went wrong|Could not|^e: |error:|Execution failed|not found|No such' -A2 "$work/gradle.log" | head -12 | sed 's/^/verify-reproducible: | /' >&2 || true
	exit 1
fi
cp "$build/android/app/build/outputs/apk/release/app-release-unsigned.apk" "$work/rebuilt.apk"

echo "== the comparison"
python3 "$here/compare-apks.py" "$work/released.apk" "$work/rebuilt.apk"

# The entries being the same is not enough: f-droid.org copies the release's signature onto its own build and checks it
# over the whole file, so the zip itself (padding, order, compressed bytes) has to be the same too. This is that check,
# when apksigcopier and apksigner are there (pip install apksigcopier; apksigner is in the Android build-tools).
if command -v apksigcopier > /dev/null && command -v apksigner > /dev/null; then
	echo "== f-droid.org's check (apksigcopier)"
	apksigcopier compare "$work/released.apk" --unsigned "$work/rebuilt.apk"
	echo "the signature of the release verifies on the rebuild"
else
	echo "verify-reproducible: apksigcopier or apksigner is not installed, so f-droid.org's own check was not made" >&2
fi
