#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Build the gomobile .aar the Android app links against.
#
# This lives in a script rather than inline in build.gradle.kts so the
# exact same command runs locally, from Gradle and from CI, and so the
# flags have one home. Gradle's buildGoMobile task calls it.
#
# Usage: scripts/gomobile-bind.sh <output.aar> [target]
#   target defaults to every Android ABI; pass for example
#   "android/amd64" to build only what an x86_64 emulator needs, which
#   is several times quicker.
set -eu

out=${1:?usage: gomobile-bind.sh <output.aar> [target]}
target=${2:-android}

repo_root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)

gomobile=${GOMOBILE:-}
if [ -z "$gomobile" ]; then
	if command -v gomobile >/dev/null 2>&1; then
		gomobile=gomobile
	elif [ -x "${HOME}/go/bin/gomobile" ]; then
		gomobile="${HOME}/go/bin/gomobile"
	else
		echo "gomobile not found: run scripts/install-gomobile.sh" >&2
		exit 1
	fi
fi

# gomobile shells out to gobind and finds it on PATH only, so the
# directory gomobile itself came from has to be on PATH too. Otherwise
# it fails with "gobind was not found" even when both are installed
# side by side.
gomobile_dir=$(dirname -- "$(command -v "$gomobile")")
PATH="${gomobile_dir}:${PATH}"
export PATH

mkdir -p "$(dirname -- "$out")"

# gobind builds the app's Go code in a module of its own, with a "replace" that names the directory of this
# repository, and Go writes that directory into the build information of the library. Two checkouts in two places
# then make two different libraries from the same source, and a build that cannot be made again somewhere else
# cannot be checked by anyone else (f-droid.org builds in a directory of its own and compares the result with the
# release). So the bind runs from a path that is the same everywhere, a link to this checkout.
link=${SYNCTANG_BUILD_LINK:-/tmp/synctang-gomobile-src}
rm -f -- "$link"
ln -s -- "$repo_root" "$link"
repo_root=$link
# The shell keeps the path it was given in PWD; the Go tools read it from there, so it is passed on.
PWD=$link
export PWD

# The same goes for the NDK. Go hashes the path of the C compiler into the build ID of the library, so the same NDK
# reached through two different paths (the runner's, f-droid.org's, a developer's) made two different libraries,
# which differed in nothing but the build ID. The NDK is reached through a link at a fixed path too.
ndk=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}
if [ -n "$ndk" ]; then
	ndk_link=${SYNCTANG_NDK_LINK:-/tmp/synctang-ndk}
	rm -f -- "$ndk_link"
	ln -s -- "$(cd -P -- "$ndk" && pwd)" "$ndk_link"
	ANDROID_NDK_HOME=$ndk_link
	export ANDROID_NDK_HOME
fi

# The Go build ID is a hash of everything that went into the build, the environment included, and it is written into
# the library (twice: as a Go note, and in the GNU build ID that is made from the content). Two builds of the same
# source on two machines then differ in those 79 bytes and in no other, which is enough for f-droid.org to refuse
# the release. "-buildid=" leaves it empty; the code of the library is the same either way.
# The segments of the library are aligned to 16 KB, not NDK r27's 4 KB: a phone with 16 KB memory pages (Android 15
# and later offer them, and new devices ship with them) refuses a library whose segments are aligned to less.
# -androidapi 26 matches the app's minSdk. -checklinkname=0 is needed
# because the Syncthing libraries this transitively pulls in use
# //go:linkname against standard library internals, which the linker
# rejects by default from Go 1.23 onwards.
cd "$repo_root"
exec "$gomobile" bind \
	-target="$target" \
	-androidapi 26 \
	-trimpath \
	-ldflags="-s -w -buildid= -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384" \
	-o "$out" \
	github.com/muelli/synctang/mobile
