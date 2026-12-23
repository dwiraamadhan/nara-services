#!/usr/bin/env bash
# Downloads the Tier-1 IndoBERT ONNX model (gitignored, ~120 MB, above GitHub's 100 MB file limit)
# from a GitHub Release into models/nara-intent-onnx/ and verifies it against the committed checksum.
#
# Usage: scripts/fetch-model.sh            # default tag
#        NARA_MODEL_TAG=1.0 scripts/fetch-model.sh
set -euo pipefail

REPO="${NARA_MODEL_REPO:-dwiraamadhan/nara-services}"
TAG="${NARA_MODEL_TAG:-1.0}"
ASSET="model.quant.onnx"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIR="$ROOT/models/nara-intent-onnx"
TARGET="$DIR/$ASSET"
SUMFILE="$DIR/model.sha256"

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

if [[ ! -f "$SUMFILE" ]]; then
  echo "Missing $SUMFILE (expected checksum). Pull the latest repo first." >&2
  exit 1
fi
EXPECTED="$(cut -d' ' -f1 "$SUMFILE")"

if [[ -f "$TARGET" && "$(sha256_of "$TARGET")" == "$EXPECTED" ]]; then
  echo "Model already present and verified: $TARGET"
  exit 0
fi

TMP="$(mktemp "$DIR/.download.XXXXXX")"
trap 'rm -f "$TMP"' EXIT

echo "Downloading $ASSET from $REPO release $TAG ..."
if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  gh release download "$TAG" -R "$REPO" -p "$ASSET" -O "$TMP" --clobber
else
  curl -fL --retry 3 -o "$TMP" "https://github.com/$REPO/releases/download/$TAG/$ASSET"
fi

ACTUAL="$(sha256_of "$TMP")"
if [[ "$ACTUAL" != "$EXPECTED" ]]; then
  echo "Checksum mismatch: expected $EXPECTED, got $ACTUAL" >&2
  exit 1
fi

mv "$TMP" "$TARGET"
trap - EXIT
echo "Model verified and installed at $TARGET"
