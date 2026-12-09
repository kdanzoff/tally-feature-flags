#!/usr/bin/env bash
# Usage: scripts/prepare-release.sh <version>   (e.g. 0.1.0 or the pre-release 1.0.0-rc.1)
# Sets gradle.properties to the release version on a clean develop branch and commits it locally.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <version>" >&2
  exit 2
fi

version="$1"
# X.Y.Z, optionally with a pre-release suffix of alpha/beta/rc (e.g. 1.0.0-rc.1). -SNAPSHOT is rejected.
semver='^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-(alpha|beta|rc)\.[1-9][0-9]*)?$'
if [[ ! "$version" =~ $semver ]]; then
  echo "error: '$version' is not X.Y.Z or X.Y.Z-(alpha|beta|rc).N" >&2
  exit 1
fi

root="$(git rev-parse --show-toplevel)"
cd "$root"

branch="$(git rev-parse --abbrev-ref HEAD)"
if [[ "$branch" != "develop" ]]; then
  echo "error: must be on 'develop' (currently on '$branch')" >&2
  exit 1
fi
if [[ -n "$(git status --porcelain)" ]]; then
  echo "error: working tree is not clean" >&2
  exit 1
fi
if git rev-parse -q --verify "refs/tags/v${version}" >/dev/null; then
  echo "error: tag v${version} already exists" >&2
  exit 1
fi

sed -i.bak -E "s/^version=.*/version=${version}/" gradle.properties
rm -f gradle.properties.bak
git add gradle.properties
git commit -m "chore(release): ${version}"

cat <<EOF

Release ${version} prepared (not pushed).
Next steps:
  1. git push origin develop
  2. Open a PR develop -> main and merge it; the release workflow publishes and tags v${version}.
  3. After the release succeeds: scripts/next-snapshot.sh <next-version>   (e.g. 0.2.0)
EOF
