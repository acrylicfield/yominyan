#!/usr/bin/env bash
# Publishes a release on GitHub. Run `scripts/release.sh --help` for usage.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."

APK=app/build/outputs/apk/release/app-release.apk
UPDATE_MANIFEST=build/update.json # Upside looks for this name
VERSION_FILE=version.properties
GH_USER="${YOMINYAN_GH_USER:-KraXen72}"

usage() {
	cat <<'EOF'
Usage: scripts/release.sh [minor|patch|major|X.Y.Z] [options]

Bumps the version (minor by default), runs the tests and lint, builds the signed APK, commits and
tags, then pushes and publishes a GitHub release with the APK.

Options:
  --yes                  Skip the editor and the confirmation; a CI environment does the same
  -m, --message <notes>  Use these release notes; the editor does not open
  --resume               Finish an interrupted push or upload of the current version, without
                         bumping or rebuilding
EOF
}

die() {
	echo "error: $*" >&2
	exit 1
}

current_version() {
	sed -n 's/^version=//p' "$VERSION_FILE"
}

next_version() {
	local bump="$1" major minor patch
	IFS=. read -r major minor patch <<<"$(current_version)"
	case "$bump" in
	major) echo "$((major + 1)).0.0" ;;
	minor) echo "$major.$((minor + 1)).0" ;;
	patch) echo "$major.$minor.$((patch + 1))" ;;
	*)
		[[ "$bump" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "unknown version '$bump'; use minor, patch, major or X.Y.Z"
		echo "$bump"
		;;
	esac
}

is_ci() {
	case "${CI:-}" in
	"" | 0 | false) return 1 ;;
	esac
}

# lists the commits since the last release
write_notes() {
	local range=HEAD last_tag
	last_tag="$(git describe --tags --match 'v*' --abbrev=0 2>/dev/null || true)"
	[[ -z "$last_tag" ]] || range="$last_tag..HEAD"
	git log --no-merges --reverse --format='- %s' "$range"
}

# asks for a line; at the end of input there is nobody to answer
prompt() {
	local answer
	read -r -p "$1" answer || die "no answer; pass --yes to publish without questions"
	echo "$answer"
}

edit_notes() {
	"${EDITOR:-nano}" "$1"
	prompt "Press Enter when the notes in $1 are ready. " >/dev/null
}

build() {
	[[ -f keystore.properties ]] || die "keystore.properties is missing, so the APK would be unsigned (see README, Releases)"
	./gradlew assembleRelease
}

github_token() {
	gh auth token --user "$GH_USER" || die "gh is not logged in as $GH_USER (gh auth login)"
}

github_repo() {
	git remote get-url origin | sed -E 's#^.*github\.com[:/]##; s#\.git$##'
}

apk_link() {
	local repo="$1" version="$2"
	echo "https://github.com/$repo/releases/download/v$version/yominyan-$version.apk"
}

# prints the top of the notes on GitHub: the download button and what to do when Android blocks the
# install. The image comes from the release's tag, so an old release keeps its button.
download_header() {
	local repo="$1" version="$2"
	cat <<EOF
<a href="$(apk_link "$repo" "$version")"><img src="https://github.com/$repo/raw/v$version/docs/download-apk.svg" alt="Download APK" height="76"></a>

> [!WARNING]
> **Install blocked?** Temporarily turn off Google Play Protect (Play Store › profile icon › Play Protect › ⚙), then turn it back on after installing.
> Also remove any previous device admin app, such as AppBlock.

EOF
}

# fails when the button in the notes does not point at the uploaded APK
check_apk_link() {
	local repo="$1" version="$2" expected actual
	expected="$(apk_link "$repo" "$version")"
	actual="$(gh release view "v$version" --repo "$repo" --json assets --jq '.assets[] | select(.name | endswith(".apk")) | .url')"
	[[ "$actual" == "$expected" ]] ||
		die "the release is published, but its download button is wrong: it opens $expected, and the APK is at ${actual:-no address}"
}

# writes update.json, which tells installed copies of the app about this version
write_update_manifest() {
	local asset="$1" notes="$2" sdk
	sdk="${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null || true)}"
	ANDROID_HOME="$sdk" python3 scripts/upside_manifest.py "$asset" --changelog-file "$notes" -o "$UPDATE_MANIFEST"
}

# pushes the commit and the tag, then creates the GitHub release or completes an existing one
upload() {
	local version="$1" notes="$2" tag="v$1" repo asset github_notes
	repo="$(github_repo)"
	asset="build/yominyan-$version.apk"
	github_notes="build/github-notes-$version.md"
	cp "$APK" "$asset"
	write_update_manifest "$asset" "$notes"
	{
		download_header "$repo" "$version"
		cat "$notes"
	} >"$github_notes"

	git push origin HEAD "$tag"

	GH_TOKEN="$(github_token)"
	export GH_TOKEN
	if gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
		gh release upload "$tag" "$asset" "$UPDATE_MANIFEST" --clobber --repo "$repo"
		gh release edit "$tag" --repo "$repo" --notes-file "$github_notes"
	else
		gh release create "$tag" "$asset" "$UPDATE_MANIFEST" --repo "$repo" --title "Yominyan $version" --notes-file "$github_notes"
	fi
	check_apk_link "$repo" "$version"
	echo "Published https://github.com/$repo/releases/tag/$tag"
}

resume() {
	local version notes
	version="$(current_version)"
	notes="build/release-notes-$version.md"
	git rev-parse -q --verify "refs/tags/v$version" >/dev/null || die "there is no tag v$version to resume"
	[[ "$(git rev-parse HEAD)" == "$(git rev-parse "v$version^{commit}")" ]] || die "check out v$version first; a different commit is checked out"
	[[ -f "$APK" && -f "$notes" ]] || die "$APK or $notes is missing"
	upload "$version" "$notes"
}

publish() {
	local version="$1" message="$2" yes="$3" tag notes
	tag="v$version"
	notes="build/release-notes-$version.md"
	github_token >/dev/null
	[[ -z "$(git status --porcelain)" ]] || die "commit your changes first"
	! git rev-parse -q --verify "refs/tags/$tag" >/dev/null || die "tag $tag already exists; --resume finishes its release"

	mkdir -p build
	if [[ -n "$message" ]]; then
		echo "$message" >"$notes"
	else
		write_notes >"$notes"
		$yes || edit_notes "$notes"
	fi

	./gradlew testDebugUnitTest lintDebug
	# a failed build must not leave the new version behind, or the next run refuses to start
	trap 'git checkout --quiet -- "$VERSION_FILE"' EXIT
	sed -i "s/^version=.*/version=$version/" "$VERSION_FILE"
	build
	git diff --quiet -- "$VERSION_FILE" || git commit -m "Release $version" -- "$VERSION_FILE"
	trap - EXIT
	git tag -a "$tag" -m "Yominyan $version"

	if ! $yes; then
		cat "$notes"
		[[ "$(prompt "Publish Yominyan $version on GitHub? [y/N] ")" == [yY] ]] || die "stopped; --resume publishes $version later"
	fi
	upload "$version" "$notes"
}

main() {
	local bump=minor message="" yes=false resume=false
	is_ci && yes=true
	while [[ $# -gt 0 ]]; do
		case "$1" in
		-h | --help)
			usage
			return
			;;
		--yes) yes=true ;;
		--resume) resume=true ;;
		-m | --message)
			message="${2:?--message needs the notes}"
			shift
			;;
		-*) die "unknown option $1" ;;
		*) bump="$1" ;;
		esac
		shift
	done

	if $resume; then
		resume
	else
		local version
		version="$(next_version "$bump")"
		publish "$version" "$message" "$yes"
	fi
}

main "$@"
