#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Install gomobile and gobind at the version go.mod names for golang.org/x/mobile.
#
# The .aar the Android app links is made by gomobile, so which gomobile it is decides what is in the
# app. "@latest" built a different one whenever x/mobile changed, which is a build that cannot be
# reproduced later (F-Droid builds a tag again and compares the result with the release). Every
# workflow, the F-Droid recipe and a person building by hand install it with this script, so the
# version has one home: the go.mod line.
#
# Usage: scripts/install-gomobile.sh      (installs into GOBIN, or GOPATH/bin)
set -eu

repo_root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
cd "$repo_root"

version=$(go list -m -f '{{.Version}}' golang.org/x/mobile)
if [ -z "$version" ]; then
	echo "install-gomobile: go.mod has no golang.org/x/mobile" >&2
	exit 1
fi
echo "installing gomobile and gobind $version"
go install "golang.org/x/mobile/cmd/gomobile@$version" "golang.org/x/mobile/cmd/gobind@$version"
