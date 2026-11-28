#!/usr/bin/env bash
# Version and release steps (HANDOFF.md §3 and §9) in one place.
#
#   tools/release.sh bump X [TRAILER]
#       "Save as version X": versionCode + 1 and versionName X in app/build.gradle.kts, a commit
#       "Alarm Clock version X" (TRAILER, e.g. a Co-Authored-By line, is added below it) and an
#       annotated tag vX. Nothing is pushed.
#
#   tools/release.sh publish X NOTES.md
#       A GitHub Release for the tag vX: builds the signed release APK, checks the signature,
#       puts its SHA-256 into the notes ({{SHA256}} in NOTES.md, or a line at the end), asks before
#       pushing main + tags and creating the release, then downloads the APK again and compares.
set -euo pipefail

REPO=henriksten65/alarm-clock
ROOT=$(cd "$(dirname "$0")/.." && pwd)
GRADLE_FILE=$ROOT/app/build.gradle.kts
export JAVA_HOME=${JAVA_HOME:-/mnt/data2/dev/android-studio/jbr}
SDK=${ANDROID_HOME:-$HOME/Android/Sdk}

die() { echo "release.sh: $*" >&2; exit 1; }
clean_tree() { [ -z "$(git -C "$ROOT" status --porcelain --untracked-files=no)" ] || die "uncommitted changes"; }

bump() {
    local version=$1 trailer=${2:-}
    [[ $version =~ ^[0-9]+\.[0-9]+$ ]] || die "version must look like 3.14"
    clean_tree
    git -C "$ROOT" rev-parse -q --verify "refs/tags/v$version" >/dev/null && die "tag v$version exists"
    local code
    code=$(sed -n 's/^ *versionCode = \([0-9]*\)$/\1/p' "$GRADLE_FILE")
    [ -n "$code" ] || die "versionCode not found"
    sed -i "s/^\( *versionCode = \)[0-9]*$/\1$((code + 1))/; s/^\( *versionName = \)\"[^\"]*\"$/\1\"$version\"/" "$GRADLE_FILE"
    git -C "$ROOT" add "$GRADLE_FILE"
    local message="Alarm Clock version $version"
    if [ -n "$trailer" ]; then
        git -C "$ROOT" commit -q -m "$message" -m "$trailer"
    else
        git -C "$ROOT" commit -q -m "$message"
    fi
    git -C "$ROOT" tag -a "v$version" -m "$message"
    echo "versionCode $((code + 1)), versionName $version; committed and tagged v$version (not pushed)"
}

publish() {
    local version=$1 notes=$2
    [ -f "$notes" ] || die "no notes file $notes"
    clean_tree
    git -C "$ROOT" rev-parse -q --verify "refs/tags/v$version" >/dev/null || die "no tag v$version (run bump first)"
    [ "$(git -C "$ROOT" rev-parse HEAD)" = "$(git -C "$ROOT" rev-parse "v$version^{commit}")" ] ||
        die "HEAD isn't v$version: the APK would contain other code than the tag"
    grep -q "versionName = \"$version\"" "$GRADLE_FILE" || die "versionName isn't $version"
    [ -f "$ROOT/keystore.properties" ] || die "keystore.properties missing: the APK would be unsigned"

    (cd "$ROOT" && ./gradlew -q assembleRelease)
    local apk=$ROOT/app/build/outputs/apk/release/AlarmClock-$version-release.apk
    [ -f "$apk" ] || die "$apk not built"
    local apksigner
    apksigner=$(printf '%s\n' "$SDK"/build-tools/*/apksigner | sort -V | tail -1)
    "$apksigner" verify "$apk" || die "APK signature check failed"
    local sha
    sha=$(sha256sum "$apk" | cut -d' ' -f1)

    local final
    final=$(mktemp -d)/notes.md
    if grep -q '{{SHA256}}' "$notes"; then
        sed "s/{{SHA256}}/$sha/" "$notes" > "$final"
    else
        # shellcheck disable=SC2016  # the backticks are Markdown
        { cat "$notes"; printf '\nSHA-256: `%s`\n' "$sha"; } > "$final"
    fi

    echo "APK:     $apk"
    echo "SHA-256: $sha"
    echo "Notes:   $final"
    read -r -p "Push main + tags and create the GitHub Release v$version? [y/N] " answer
    [ "$answer" = y ] || die "stopped; nothing pushed"

    git -C "$ROOT" push --follow-tags origin main
    gh release create "v$version" "$apk" --repo "$REPO" --title "Alarm Clock $version" \
        --notes-file "$final" --verify-tag --latest

    local check
    check=$(mktemp -d)
    gh release download "v$version" --repo "$REPO" --dir "$check" --pattern "*.apk"
    [ "$(sha256sum "$check"/*.apk | cut -d' ' -f1)" = "$sha" ] || die "downloaded APK differs!"
    echo "Released v$version; the downloaded APK matches."
}

case "${1:-}" in
    bump) [ $# -ge 2 ] || die "usage: $0 bump X [TRAILER]"; bump "$2" "${3:-}" ;;
    publish) [ $# -eq 3 ] || die "usage: $0 publish X NOTES.md"; publish "$2" "$3" ;;
    *) sed -n '2,11p' "$0"; exit 1 ;;
esac
