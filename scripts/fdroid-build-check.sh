#!/bin/bash
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Runs the f-droid.org build of fdroid/com.github.muelli.synctang.yml the way
# the fdroiddata merge request pipeline does, before anyone opens or updates
# that merge request:
#
#   scripts/fdroid-build-check.sh [recipe.yml]
#
# It runs the script of fdroiddata's own `fdroid build` job (taken from the
# current .gitlab-ci.yml, not copied) in the buildserver image that job uses.
# That builds the recipe's commit, including the Go toolchain, and compares the
# result with the developer-signed APK that `Binaries:` points at, so a signature
# or layout difference fails here rather than in the pipeline. Exit status 0 means
# the pipeline job passes.
#
# Needs podman (or docker), network, about 15 GB of disk and 15 minutes. The
# commit and the release APK named by the recipe must already be published.
# Output (the built APKs, logs) is left in $FDROID_CHECK_OUT.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
recipe=$(realpath "${1:-$here/../fdroid/com.github.muelli.synctang.yml}")
appid=$(basename "$recipe" .yml)
image=${FDROID_BUILDSERVER_IMAGE:-registry.gitlab.com/fdroid/fdroidserver:buildserver-trixie}
out=${FDROID_CHECK_OUT:-$(mktemp -d "${TMPDIR:-/var/tmp}/fdroid-build-check.XXXXXX")}

if command -v podman > /dev/null; then
    engine=podman
elif command -v docker > /dev/null; then
    engine=docker
else
    echo "fdroid-build-check: needs podman or docker" >&2
    exit 2
fi

mkdir -p "$out"
echo "fdroid-build-check: $appid in $image; output in $out"
set +e
"$engine" run --rm --pull=newer \
    -v "$recipe:/recipe.yml:ro" \
    -v "$here/fdroid-build-check-inside.sh:/inside.sh:ro" \
    -v "$out:/out" \
    -e "APPID=$appid" \
    "$image" bash /inside.sh 2>&1 | tee "$out/job.log"
status=${PIPESTATUS[0]}
set -e
if [ "$status" -eq 0 ]; then
    echo "fdroid-build-check: PASSED (what the pipeline's fdroid build job does)"
else
    echo "fdroid-build-check: FAILED with status $status; see $out/job.log" >&2
fi
exit "$status"
