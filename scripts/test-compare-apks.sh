#!/bin/bash
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Tests scripts/compare-apks.py: what "the same APK" means for the reproducibility check.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
dir="$(mktemp -d)"
trap 'rm -rf "$dir"' EXIT
failed=0
ok() { printf 'ok   %s\n' "$1"; }
bad() { printf 'FAIL %s\n' "$1"; failed=1; }

# make NAME ENTRY=CONTENT...: an archive with those entries.
make() {
	python3 -I - "$dir/$1.apk" "${@:2}" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as z:
    for item in sys.argv[2:]:
        name, _, content = item.partition("=")
        z.writestr(name, content)
PY
}

make released classes.dex=one lib/x86_64/libgojni.so=native META-INF/APP.SF=signed-1 META-INF/APP.EC=sig-1 META-INF/MANIFEST.MF=digests-1
make signed_differently classes.dex=one lib/x86_64/libgojni.so=native META-INF/APP.SF=signed-2 META-INF/APP.EC=sig-2
make changed_library classes.dex=one lib/x86_64/libgojni.so=other
make extra_file classes.dex=one lib/x86_64/libgojni.so=native assets/more=x
make missing_file classes.dex=one

# expect NAME OUT PATTERN: the output says PATTERN.
expect() {
	if grep -q -- "$3" <<< "$2"; then ok "$1"; else bad "$1 (got: $2)"; fi
}

if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/signed_differently.apk"); then
	ok "other signature files and no manifest are the same APK"
else
	bad "a different signature made a different APK: $out"
fi
expect "it says how many entries it compared" "$out" 'IDENTICAL: all 2 entries'

if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/changed_library.apk"); then
	bad "a changed library went through"
else
	expect "a changed file is named" "$out" 'DIFFERENT: lib/x86_64/libgojni.so'
fi
if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/extra_file.apk"); then
	bad "an extra file went through"
else
	expect "a file only the rebuild has is named" "$out" 'only in the rebuild: assets/more'
fi
if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/missing_file.apk"); then
	bad "a missing file went through"
else
	expect "a file only the release has is named" "$out" 'only in the released APK: lib/x86_64/libgojni.so'
fi
: > "$dir/not-a-zip.apk"
status=0
"$here/compare-apks.py" "$dir/released.apk" "$dir/not-a-zip.apk" > /dev/null 2>&1 || status=$?
if [ "$status" -eq 2 ]; then
	ok "a file that is not an APK is refused with status 2"
else
	bad "status $status for a file that is not an APK"
fi
[ "$failed" -eq 0 ]
