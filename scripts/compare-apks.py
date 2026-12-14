#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Say whether two APKs hold the same files, as f-droid.org's reproducibility check does.

    scripts/compare-apks.py <released.apk> <rebuilt.apk>

The signature is what two builds of one source cannot share (the release is signed, the rebuild is not, and
ECDSA signatures differ from run to run), so the signature files in META-INF are left out. Every other file is
compared by its size and its CRC-32, which is what the zip stores for each. Exit 0 if all are the same, 1 if not,
with what differs, 2 for a file that is not an APK.
"""
import sys
import zipfile

SIGNATURE_SUFFIXES = (".SF", ".RSA", ".DSA", ".EC")


def is_signature(name):
    return name.startswith("META-INF/") and (name.endswith(SIGNATURE_SUFFIXES) or name == "META-INF/MANIFEST.MF")


def entries(path):
    with zipfile.ZipFile(path) as z:
        return {i.filename: (i.file_size, i.CRC) for i in z.infolist() if not is_signature(i.filename)}


def main(argv):
    if len(argv) != 3:
        print(__doc__.strip().split("\n")[0], file=sys.stderr)
        print("usage: compare-apks.py <released.apk> <rebuilt.apk>", file=sys.stderr)
        return 2
    try:
        first, second = entries(argv[1]), entries(argv[2])
    except (OSError, zipfile.BadZipFile) as e:
        print(f"compare-apks: {e}", file=sys.stderr)
        return 2
    only_first = sorted(set(first) - set(second))
    only_second = sorted(set(second) - set(first))
    different = sorted(n for n in first if n in second and first[n] != second[n])
    for n in only_first:
        print(f"only in the released APK: {n}")
    for n in only_second:
        print(f"only in the rebuild: {n}")
    for n in different:
        print(f"DIFFERENT: {n} (released {first[n][0]} bytes, rebuilt {second[n][0]} bytes)")
    if only_first or only_second or different:
        print(f"NOT IDENTICAL: {len(different) + len(only_first) + len(only_second)} of {len(set(first) | set(second))} entries differ")
        return 1
    print(f"IDENTICAL: all {len(first)} entries are the same")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
