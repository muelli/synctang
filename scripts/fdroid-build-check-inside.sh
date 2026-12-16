#!/bin/bash
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# Runs INSIDE the F-Droid buildserver image; started by fdroid-build-check.sh.
#
# Puts the recipe into a fresh fdroiddata clone as a new-app commit, takes the
# `fdroid build` job of fdroiddata's own .gitlab-ci.yml and runs its script
# unchanged. Nothing of the job is reimplemented here, so the check cannot
# drift from what the merge request pipeline does.
set -Eeuo pipefail

: "${APPID:?}" "${RECIPE:=/recipe.yml}" "${OUT:=/out}"

export CI_PROJECT_DIR=/builds/local/fdroiddata
export CI_PROJECT_PATH=local/fdroiddata
export CI_PROJECT_URL=http://localhost/local/fdroiddata
export CI_DEFAULT_BRANCH=master
export CI_COMMIT_BRANCH="$APPID"
export CI_MERGE_REQUEST_TARGET_BRANCH_NAME=master
export CI_JOB_ID=0
export CI_COMMIT_BEFORE_SHA=0000000000000000000000000000000000000000

mkdir -p "$(dirname "$CI_PROJECT_DIR")" "$OUT"
git clone --quiet --depth 100 https://gitlab.com/fdroid/fdroiddata.git "$CI_PROJECT_DIR"
cd "$CI_PROJECT_DIR"
git checkout --quiet -b "$APPID"
cp "$RECIPE" "metadata/$APPID.yml"
git add "metadata/$APPID.yml"
git -c user.name=check -c user.email=check@localhost commit --quiet -m "New App: $APPID"
CI_COMMIT_SHA=$(git rev-parse HEAD)
export CI_COMMIT_SHA

# The job's variables and script, with YAML anchors resolved. A list that was
# spliced in with an alias comes out nested, so flatten it.
python3 -I - > /tmp/fdroid-build-job.sh <<'PY'
import shlex
import yaml

with open("/builds/local/fdroiddata/.gitlab-ci.yml") as f:
    ci = yaml.safe_load(f)
job = ci["fdroid build"]


def flat(x):
    if isinstance(x, list):
        for i in x:
            yield from flat(i)
    else:
        yield str(x)


print("set -eo pipefail")
for k, v in {**ci.get("variables", {}), **job.get("variables", {})}.items():
    if isinstance(v, str):
        print("export %s=%s" % (k, shlex.quote(v)))
for key in ("before_script", "script"):
    for cmd in flat(job.get(key, [])):
        print("printf '\\n$ %%s\\n' %s" % shlex.quote(cmd.splitlines()[0]))
        print(cmd)
PY

save() {
    # Whatever the job leaves behind, for reading after a failure.
    cp -a "$CI_PROJECT_DIR/tmp" "$OUT/tmp" 2>/dev/null || true
    cp -a /home/vagrant/logs "$OUT/logs" 2>/dev/null || true
    chmod -R a+rwX "$OUT" 2>/dev/null || true
}
trap save EXIT

bash /tmp/fdroid-build-job.sh
echo "fdroid build job: OK"
