#!/bin/sh
# Prints the commit titles since the last tag as bullets, ready to paste under "## x.y.z" in CHANGELOG.md.
# Usage: tools/changelog.sh            (since the newest tag)
#        tools/changelog.sh v1.0.0     (since a given tag)
set -e
since="${1:-$(git describe --tags --abbrev=0 2>/dev/null || true)}"
git log ${since:+$since..}HEAD --no-merges --pretty='- %s' | grep -vi '^- Add files via upload'
