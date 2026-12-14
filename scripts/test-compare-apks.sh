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

out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/signed_differently.apk") && ok "other signature files and no manifest are the same APK" || bad "a different signature made a different APK: $out"
grep -q 'IDENTICAL: all 2 entries' <<< "$out" && ok "it says how many entries it compared" || bad "no count: $out"

if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/changed_library.apk"); then bad "a changed library went through"; else
	grep -q 'DIFFERENT: lib/x86_64/libgojni.so' <<< "$out" && ok "a changed file is named" || bad "the changed file is not named: $out"
fi
if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/extra_file.apk"); then bad "an extra file went through"; else
	grep -q 'only in the rebuild: assets/more' <<< "$out" && ok "a file only the rebuild has is named" || bad "extra file not named: $out"
fi
if out=$("$here/compare-apks.py" "$dir/released.apk" "$dir/missing_file.apk"); then bad "a missing file went through"; else
	grep -q 'only in the released APK: lib/x86_64/libgojni.so' <<< "$out" && ok "a file only the release has is named" || bad "missing file not named: $out"
fi
: > "$dir/not-a-zip.apk"
"$here/compare-apks.py" "$dir/released.apk" "$dir/not-a-zip.apk" > /dev/null 2>&1 && bad "a file that is not an APK went through" || {
	status=$?
	[ "$status" -eq 2 ] && ok "a file that is not an APK is refused with status 2" || bad "status $status for a file that is not an APK"
}
[ "$failed" -eq 0 ]
