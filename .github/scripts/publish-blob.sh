#!/usr/bin/env bash
# Stores files as unreferenced git blobs and reports their SHAs as annotations,
# so they can be fetched through api.github.com (artifact hosts are not reachable
# from the agent sandbox). Development aid only.
set -euo pipefail
# One annotation for all of them: GitHub keeps only ten notices per step.
report=""
for f in "$@"; do
  [ -f "$f" ] || continue
  base64 -w0 "$f" | jq -Rs '{content: ., encoding: "base64"}' > /tmp/blob.json
  sha=$(gh api "repos/$GITHUB_REPOSITORY/git/blobs" --input /tmp/blob.json --jq .sha)
  report+="$(basename "$f") $sha $(stat -c %s "$f")%0A"
done
[ -z "$report" ] || echo "::notice title=blobs::${report%\%0A}"
