<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->

# Releasing

How the packages and the F-Droid repository are built, signed and published.
None of it is needed to install or use synctang.

## Cutting a release

A release is a commit with a `v<versionCode>` tag on it. The version code is the number of
commits up to and including that commit, so the release notes have to be named for a count
that includes the commit that adds them. The tag path has run once, for `v389`: `ci` (with `e2e` and
`release-debs`) and `publish-fdroid` ran on the tag, and the release has the packages, their SBOMs,
`SHA256SUMS` and a cosign bundle for each file. `release-debs` creates an ordinary release; mark it a
pre-release on GitHub afterwards if it should be one. The page of `v389` has the one-paragraph text
from before `scripts/release-notes.sh`; the next tag gets the page that script makes.

1. Everything is on `main` and green: `ci`, `emulator`, `e2e` and `publish-fdroid`.
2. Work out the version the release commit will have, one more than now:

       N=$(( $(git rev-list --count HEAD) + 1 ))

3. Write `fastlane/metadata/android/en-US/changelogs/$N.txt`: what a person using the
   app will notice, in plain words, and short (the Fastlane format allows 500 characters).
   Commit it with nothing else, so that the count is `$N` after the commit, and check it:
   `git rev-list --count HEAD` must print `$N`.
4. Push to `main` and wait for `publish-fdroid` and `ci`; then tag that commit and push the
   tag:

       git tag v$N && git push origin v$N

5. The tag runs `ci` again, which now includes `e2e` on the very packages `build-deb` made,
   and then `release-debs`, which makes a GitHub release with the packages, their SBOMs, a
   `SHA256SUMS` file and a cosign bundle for each. It also runs `publish-fdroid`, which
   publishes the release APK. `release-debs` needs `e2e`, so a release is only ever made of
   packages that unlocked a VM.
   The text on the release page is made by `scripts/release-notes.sh` from the release note of step 3
   and from the files that are attached (install commands, how to verify, a table of the files); a tag
   with no release note for it stops the job. `./scripts/test-release-notes.sh` tests it.
   The signed APK is attached afterwards: `publish-fdroid` keeps it as the artifact `synctang-apk-signed`, and
   when `ci` has finished on the tag, the `release-apk` workflow uploads it to the release as `synctang-N.apk`
   with a `.sha256` file. That is the address the f-droid.org recipe's `Binaries:` line names. If it did not
   attach (the publish run failed or was run again later), run the `release-apk` workflow by hand with the tag.
6. Check what was published: the release has the `.deb` files, their SBOMs, `SHA256SUMS` and a
   `.sigstore.json` for each, and nothing else (the release job refuses anything else), and a few minutes after
   the release the APK `synctang-N.apk` and its `.sha256`; one file with
   `cosign verify-blob` and one with `gh attestation verify` (see below and
   `Publishing the Debian packages`); the F-Droid index lists version `$N` without the
   `-rc` in its file name or version name, and suggests it (`suggestedVersionCode` in `index-v2.json`);
   and install it on a phone.
7. Say what changed, and that there is no compatibility promise: a phone may need to be paired
   again after an upgrade.

## Publishing the F-Droid repository

Publishing is automatic: a push to `main` publishes a release-candidate
build, and a `v<versionCode>` tag publishes a release. Both need the two
signing secrets described below.

A push to `main` publishes a release candidate, `synctang-N-rc.apk`, whose version name is
`N-rc`. A tag publishes the release, `synctang-N.apk` with the version name `N`, and replaces the
candidate that was published for the same commit. F-Droid is told to suggest the last tagged
release (`CurrentVersionCode`, from `git describe --tags`), so a client only updates to releases;
the candidates after it are listed under its versions and not suggested. Until the first tag there
is nothing to suggest, so everything is offered. The workflow runs one at a time, because each run
rebuilds the whole site from the live one and two at once would deploy over each other.

The repository is generated in CI and deployed to GitHub Pages as an
artifact (`configure-pages`, `upload-pages-artifact`, `deploy-pages`),
so no APK is ever committed to this repository. Earlier APKs are carried
forward by reading the live `index-v2.json`. Before the upload, the
workflow removes the fdroidserver keystore and `config.yml` from the
site directory and refuses to publish if anything that looks like private
key material is still there.

The version code is the commit count, so the changelog file under
`fastlane/metadata/android/en-US/changelogs/` has to be named
after the code that will actually be published; it drifts by one with
every push, which is why release notes are best finalised in the commit
that is tagged.

### Setting up publishing (once)

1. Generate two seeds and store them as repository secrets
   `APP_SIGNING_SEED` and `FDROID_SIGNING_SEED`:

       openssl rand -base64 48

   Back them up somewhere durable. The seeds *are* the signing keys: lose
   them and the app cannot be updated, only reinstalled from scratch.
2. Run the `bootstrap-signing` workflow once. It derives both identities
   inside CI, so the seeds never leave the secret store, and pushes the
   two public certificates to a `signing-bootstrap` branch (it also tries
   to open a pull request, which a repository setting may refuse; the
   branch is pushed either way).
3. Merge that branch into `main`, so the certificates land under
   `signing/`, and delete it. The certificates are public material; the
   signature does not reproduce byte for byte across runs (ECDSA is
   randomised), so the committed certificate is what an installed app
   is checked against.
4. Push to `main`. `publish-fdroid` builds, signs, generates the
   repository and deploys it. Fill in `AllowedAPKSigningKeys` and the
   version fields in `fdroid/com.github.muelli.synctang.yml` before
   submitting to f-droid.org; that file is for the f-droid.org catalogue
   and is not read by the self-hosted repository.

5. In the repository's settings, under Environments, `github-pages`, allow deployments from
   tags as well as from `main`: "Deployment branches and tags", add the tag rule `v*`. Without it
   the publish run of a tag fails with `Tag "v..." is not allowed to deploy to github-pages due to
   environment protection rules`, and the release is never published to F-Droid; the first release
   hit exactly this, while its GitHub release and packages were made.

Until the secrets exist the publish workflow skips itself with a warning
rather than failing, so it is harmless to merge before step 1.

### Checking that a release rebuilds the same

f-droid.org builds a tagged commit again, in a directory of its own, and publishes our APK only if the rebuild has
the same files as the release. Two things used to make a rebuild differ: the directory of the source and the path
of the NDK, which Go writes into the native library (`scripts/gomobile-bind.sh` now reaches both through links at
fixed paths), and the JDK (the release is built with 21, as f-droid.org does).

`scripts/verify-reproducible.sh vN` does what f-droid.org does: it downloads the release APK, builds the tag in a
new directory and compares the two with `scripts/compare-apks.py`, which leaves out the signature and compares every
other file by size and CRC. The `verify-reproducible` workflow runs it for the latest release once the APK has been
attached, and every Monday, so that a runner image, an NDK, a Go release or a dependency that changed under a build is
found within a week. Run by hand: "Run workflow" with a tag, or the script, with JDK 21, Go 1.26.0, the Android SDK
and the NDK set up. A release made before these fixes (v475 and earlier) does not rebuild the same; the first that does
is the one the f-droid.org recipe names.

### Checking the f-droid.org build before the merge request

`scripts/fdroid-build-check.sh` runs what the fdroiddata merge request pipeline runs for the recipe
`fdroid/com.github.muelli.synctang.yml`: the script of that pipeline's own `fdroid build` job (read from fdroiddata's
current `.gitlab-ci.yml`, not copied) in the buildserver image it uses, under podman or docker. It builds the recipe's
commit, Go toolchain included, and compares the result with the APK on the GitHub release, so a recipe step that the
buildserver cannot run, or a signature that does not copy onto its build, fails on this machine instead of in the
pipeline. It needs the network, about 15 GB of disk and a quarter of an hour. Run it after every change to the recipe
and after each release, once the tag and the release APK exist, with `commit`, `versionName`, `versionCode`,
`CurrentVersion` and `CurrentVersionCode` of the recipe set to that release; only then push the metadata to the fork of
fdroiddata. The merge request's other jobs (`lint`, `rewritemeta`, schema validation, `checkupdates`) are quick; the
checklist of what they reject is in the fdroid-app skill's `submission-preflight.md`.

### Verifying a release

The published APK and the repository index (`entry.jar`) are recorded as
build-provenance attestations in the public Sigstore transparency log.
Download either file and run:

    gh attestation verify <file> --repo muelli/synctang

Attesting the index is what makes a split-view repository, serving a
different index to different people, detectable. The APK's signing
certificate is committed as `signing/app-cert.pem`.

## Publishing the Debian packages

A `v<versionCode>` tag, the same tag that publishes the app, makes the `ci`
workflow run on the tag, and its `release-debs` job attaches what `build-deb`
built to a GitHub release: the `.deb` files for amd64 and arm64, the SBOMs, and
a `SHA256SUMS` file over both, and beside each of those a cosign bundle,
`<file>.sigstore.json`, made by keyless signing with the workflow's identity and
recorded in the Sigstore transparency log. Nothing is rebuilt for the release,
so the files are the ones that passed the reproducibility check and carry the
attestations described below. The job refuses a tag that is not `v` followed by
the commit count, because that count is the version inside the packages. To
check a file with cosign alone, no GitHub account or CLI:

    cosign verify-blob --bundle <file>.sigstore.json \
      --certificate-identity-regexp '^https://github.com/muelli/synctang/\.github/workflows/ci\.yml@refs/tags/v[0-9]+$' \
      --certificate-oidc-issuer https://token.actions.githubusercontent.com <file>

The identity is the workflow that ran on a release tag, so a file signed by
anything else, or from a branch, does not verify. The job waits for the end-to-end test (`docs/e2e-test.md`), which unlocks a VM from
a laptop and a headless phone using these very packages, so a release is not made of
packages that failed to. A push to `main`
keeps its packages only as the `synctang-debs` workflow artifact, for seven
days. The job has not run yet, nor has the cosign signing or the
verification command above: they are written against the documentation and have
been read, not executed.

## Debian package reproducibility

Building the Debian packages (`just deb`) from the same git commit
produces byte-identical `.deb` files, verified rather than assumed: `just
deb-repro` builds twice, deliberately varying umask, `TZ` and `LC_ALL`
between the two builds, and compares the results with `sha256sum`. The
`build-deb` CI job runs this same check on every push and pull request.

This holds for a given commit under: the exact Go toolchain patch version,
which `go.mod`'s own `go` directive decides rather than anything in CI (by
default Go downloads and uses whatever version `go.mod` asks for, whatever
is installed, so `GOTOOLCHAIN=local` in the `build-deb` job turns a
mismatch into a build failure instead of a silent substitution), and the
same `debhelper`/`dpkg` versions doing the packaging. A different Go patch
release is not verified to produce the same binary. It has not been checked
across different machines, architectures or Debian/Ubuntu releases;
"reproducible" here means "the same commit, rebuilt on hosts with matching
toolchain and packaging tool versions, matches", not "reproducible by
anyone, on anything, forever."

## Software bills of materials

CI generates a CycloneDX 1.6 SBOM for every compiled artefact, uploads
them as build artifacts, and (on a push to `main`) records them as
signed attestations against the artefact they describe, alongside the
build-provenance attestation that was already there. `gh attestation
verify` will show both.

| Artefact | SBOM | Where the list comes from |
|---|---|---|
| `synctang-unlocker_*.deb` | `synctang-unlocker.cdx.json` | Go build info in the shipped binary |
| `synctang-keyholder_*.deb` | `synctang-keyholder.cdx.json` | Go build info in the shipped binary |
| the APK | `app-go.cdx.json` | Go build info in the `libgojni.so` gomobile built |
| the APK | `app-jvm.cdx.json` | Gradle's resolved runtime classpath |

`scripts/generate-sbom.sh <artefact> <output.cdx.json>` does the Go
side and runs locally too; it accepts a `.deb`, an `.apk`, or a plain
executable. The APK needs two documents because its dependencies come
from two ecosystems and no single tool sees both: syft pointed at an
APK reports exactly one component, the APK itself, since nothing can
recover Maven coordinates from dex bytecode. Keeping them as two
documents rather than merging them is deliberate, so it stays visible
which evidence came from where.

Everything is read out of the built artefact rather than from `go.mod`
or `build.gradle.kts`, so an SBOM describes what was actually linked
rather than what was declared. That distinction is not academic here:
`THIRD_PARTY.md` records modules that are linked in only transitively
(Syncthing's libraries pull in prometheus and gopsutil, for instance). A
manifest-derived SBOM could disagree with that.

### Why the binary, and not the source

Reading a binary trusts one tool's parse of one file, so `build-deb`
also asks the compiler the same question independently
(`scripts/verify-sbom-against-source.py`) and requires the two answers
to agree exactly. A misparse, a binary stripped of its build info, or
an SBOM generated against the wrong artefact would otherwise be a
confidently wrong document rather than a visible failure. Measured on
`cmd/synctang-unlocker`: 26 third-party modules from the binary, the same 26
from `go list -deps` `[V]` (2026-10-22, after `syncthing-socket`'s root
package stopped being imported; it was 65 before).

Where the two disagree, the binary has so far been the more accurate,
which is why it is the one published:

- **It resolves replaced modules.** A module whose `go.mod` declares a
  different path from the one it is fetched under is named by source
  analysis under its declared path and by the binary under the real one.
  `syncthing-socket` was such a case until its module path was fixed
  (release v164); no module in this repository's graph is replaced
  today, so the check is kept for when one reappears.
- **It includes the standard library and toolchain**, as
  `stdlib@go1.26.0`, so a Go release CVE is in scope. `go list -deps`
  does not report the standard library as a module.
- **It sees generated code.** The APK's Go half contains `gobind` and
  `golang.org/x/mobile`, which `go list -deps ./mobile` does not report,
  because gomobile synthesises the binding layer at build time and it
  exists in no source tree here. A source-derived SBOM of the app would
  silently omit both. This is also why the cross-check covers the two
  Go binaries and not the APK: there, source and binary are *supposed*
  to differ.

The one thing a binary genuinely cannot supply is licence text, since it
carries no `LICENSE` files. Syft is therefore pointed at the local
module cache, reading each module's licence from the source it was built
from, which takes the SBOM of `cmd/synctang-unlocker` from 1 component in 29
carrying a licence to 27 `[V]` (2026-10-22). Of the two without, one is
this repo's own module and the other is the scanned file itself.

The dracut package has no SBOM: it ships shell scripts and a systemd
unit, with nothing compiled in it.

Released APKs get theirs published next to the app itself, linked from
the F-Droid repository's landing page and reachable at
`sbom-go.cdx.json` and `sbom-jvm.cdx.json` (with per-version copies
named after the versionCode). Only the release being published gets
them, because no tool can recover a Maven dependency graph from an APK
that was built months ago, and a per-version file covering only half
the app would be worse than an honest single pair.
