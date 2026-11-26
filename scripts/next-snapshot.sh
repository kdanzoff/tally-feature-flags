#!/usr/bin/env bash
# Usage: scripts/next-snapshot.sh <next-version>   (e.g. 0.2.0)
# Sets gradle.properties to <next-version>-SNAPSHOT and commits it locally.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <next-version>" >&2
  exit 2
fi

next="$1"
semver='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'
if [[ ! "$next" =~ $semver ]]; then
  echo "error: '$next' is not a plain SemVer version (X.Y.Z)" >&2
  exit 1
fi

root="$(git rev-parse --show-toplevel)"
cd "$root"

if [[ -n "$(git status --porcelain)" ]]; then
  echo "error: working tree is not clean" >&2
  exit 1
fi

sed -i.bak -E "s/^version=.*/version=${next}-SNAPSHOT/" gradle.properties
rm -f gradle.properties.bak
git add gradle.properties
git commit -m "chore(release): start ${next}-SNAPSHOT"

echo "Started ${next}-SNAPSHOT (not pushed). Push develop when ready."
