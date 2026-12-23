#!/usr/bin/env bash
# Which kind of release a tag asks for: for the Release workflow, and run by hand to try a tag
# (bash .github/release-kind.sh v0.8.3-alpha).
#
# myCar comes out in two kinds of release, built from the same commit with the same version code, so
# Android installs either over the other:
#   an experimental one first, for whoever wants to try it: on GitHub a pre-release, never the latest;
#   the normal one after it, for everyone: on GitHub a normal release, the latest.
#
# THE TWO PATTERNS BELOW ARE THE ONE PLACE THAT SAYS HOW THE TWO ARE NAMED (and the two examples in the
# message under them). The app doesn't go by the names: GitHub tells it which releases are
# pre-releases, and a build is told its own kind (-PmyCarExperimental). It only needs an experimental
# release to be named below the normal one it leads to, in the order update/ReleaseOrder.kt keeps: no
# ending > "beta" > "alpha" > any other ending, then the count at the end.
#
#   bash .github/release-kind.sh [tag] [build.gradle.kts]
#       Prints the step's outputs: kind=normal or kind=experimental, and version=<the name to build
#       the app under: the tag without its "v">. Stops the run for a tag written like neither kind, or
#       whose numbers aren't the ones of the version in build.gradle.kts: better no APK than one under
#       a wrong name, since the app tells which version is the newer one by the name.
#   bash .github/release-kind.sh --normal [tag]
#       Only says whether the tag is written as a normal release (exit 0) or not (exit 1). Whatever
#       isn't is a pre-release (.github/release-prerelease.sh).
set -euo pipefail

numbers='[0-9]+(\.[0-9]+)*'
normal="^v(${numbers})(-beta)?\$"                   # v1.0.0 or v0.8.3-beta
experimental="^v(${numbers})-alpha([1-9][0-9]*)?\$"   # v0.8.3-alpha, then v0.8.3-alpha2, v0.8.3-alpha3...
written="v1.0.0 or v0.8.3-beta is a normal release, v0.8.3-alpha (then -alpha2, -alpha3...) an experimental one"

if [ "${1:-}" = "--normal" ]; then
    tag=${2:-${GITHUB_REF_NAME:?no tag}}
    if [[ $tag =~ $normal ]]; then exit 0; else exit 1; fi
fi

tag=${1:-${GITHUB_REF_NAME:?no tag}}
gradle=${2:-app/build.gradle.kts}

if [[ $tag =~ $normal ]]; then
    kind=normal
elif [[ $tag =~ $experimental ]]; then
    kind=experimental
else
    echo "The tag $tag is written like neither kind of release: $written." >&2
    exit 1
fi
tag_numbers=${BASH_REMATCH[1]}

# The version this commit is: the numbers of the name build.gradle.kts gives it ("0.8.3-alpha" is 0.8.3).
ours=$(sed -nE 's/.*versionName = .*\?: "([0-9]+(\.[0-9]+)*)[^"]*".*/\1/p' "$gradle" | head -1)
if [ -z "$ours" ]; then
    echo "No version found in $gradle." >&2
    exit 1
fi
if [ "$tag_numbers" != "$ours" ]; then
    echo "The tag $tag is for version $tag_numbers, but this commit is $ours: the tag is on another commit than meant, or the version in $gradle wasn't raised." >&2
    exit 1
fi

echo "kind=$kind"
echo "version=${tag#v}"
