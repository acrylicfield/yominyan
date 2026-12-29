#!/usr/bin/env bash
# Moves the Yomitan submodule to a release and rebuilds and tests the web bundle with it.
# Usage: scripts/sync-yomitan.sh [tag-or-commit]   (default: the latest release tag)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
YOMITAN="$ROOT/third_party/yomitan"

git -C "$YOMITAN" fetch --tags --quiet origin
version="${1:-$(git -C "$YOMITAN" tag --sort=-creatordate | head -n 1)}"
git -C "$YOMITAN" checkout --quiet --detach "$version"

cd "$ROOT/web"
pnpm install --frozen-lockfile
pnpm build
pnpm test

echo "Yomitan is at $version ($(git -C "$YOMITAN" rev-parse --short HEAD))."
echo "Try a lookup in the app, then commit third_party/yomitan."
