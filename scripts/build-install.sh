#!/bin/sh
# POSIX counterpart of build-install.ps1. Exit 0 success, 1 failure.
# Removes project-root java_pid*.hprof and stale APKs in the target variant
# output dir before building, then keeps only the newest N APKs per
# product/mode under dist/ (--keep-dist, default 1). dist/v<version>/ bundles
# are not touched.
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$ROOT"

MODE=debug
PRODUCT=core
SERIAL=
DRY_RUN=false
NO_INSTALL=false
KEEP_DIST_APKS=1
while [ "$#" -gt 0 ]; do
  case "$1" in
    --mode) MODE=$2; shift 2 ;;
    --product) PRODUCT=$2; shift 2 ;;
    --serial) SERIAL=$2; shift 2 ;;
    --keep-dist) KEEP_DIST_APKS=$2; shift 2 ;;
    --dry-run) DRY_RUN=true; shift ;;
    --no-install) NO_INSTALL=true; shift ;;
    -h|--help)
      echo 'usage: scripts/build-install.sh [--mode debug|noR8|release] [--product core|comic] [--serial SERIAL] [--keep-dist N] [--dry-run] [--no-install]'
      exit 0 ;;
    *) echo "unknown argument: $1" >&2; exit 1 ;;
  esac
done

case "$MODE" in debug|noR8|release) ;; *) echo 'invalid mode' >&2; exit 1 ;; esac
case "$PRODUCT" in core|comic) ;; *) echo 'invalid product' >&2; exit 1 ;; esac
case "$KEEP_DIST_APKS" in ''|*[!0-9]*) echo 'invalid --keep-dist value' >&2; exit 1 ;; esac
[ "$KEEP_DIST_APKS" -ge 1 ] || { echo '--keep-dist must be at least 1' >&2; exit 1; }
[ -n "${JAVA_HOME:-}" ] || { echo 'JAVA_HOME is required' >&2; exit 1; }
[ -n "${ANDROID_HOME:-}" ] || { echo 'ANDROID_HOME is required' >&2; exit 1; }

if [ "$PRODUCT" = core ]; then PRODUCT_TASK=AppCore; VARIANT=appCore; else PRODUCT_TASK=AppComic; VARIANT=appComic; fi
case "$MODE" in
  debug) BUILD_TASK=Debug; SPLIT=false ;;
  noR8) BUILD_TASK=NoR8; SPLIT=true ;;
  release) BUILD_TASK=Release; SPLIT=true ;;
esac
TASK=":app:assemble${PRODUCT_TASK}${BUILD_TASK}"
OUTPUT_DIR="app/build/outputs/apk/$VARIANT/$MODE"

cleanup_heap_dumps() {
  for f in "$ROOT"/java_pid*.hprof; do
    [ -e "$f" ] || continue
    if [ "$DRY_RUN" = true ]; then
      echo "would remove heap dump: $(basename "$f")"
    else
      rm -f -- "$f"
      echo "removed heap dump: $(basename "$f")"
    fi
  done
}

clear_output_apks() {
  [ -d "$OUTPUT_DIR" ] || return 0
  find "$OUTPUT_DIR" -maxdepth 1 -type f -name '*.apk' -print | while IFS= read -r f; do
    if [ "$DRY_RUN" = true ]; then
      echo "would remove stale build output: $(basename "$f")"
    else
      rm -f -- "$f"
      echo "removed stale build output: $(basename "$f")"
    fi
  done
}

export BUILD_TIME_UTC=$(date -u +%Y-%m-%dT%H:%M:%SZ)
export BUILD_HOST_HASH=$(printf '%s' "$(hostname)|legado-md3-local-plus" | sha256sum | cut -c1-16)
export GIT_BRANCH=$(git rev-parse --abbrev-ref HEAD)

if [ "$DRY_RUN" = true ]; then
  echo "task=$TASK"
  echo "enableAbiSplits=$SPLIT product=$PRODUCT mode=$MODE"
  echo "keepDistApks=$KEEP_DIST_APKS (per product/mode)"
  echo "BUILD_TIME_UTC=$BUILD_TIME_UTC"
  echo "BUILD_HOST_HASH=$BUILD_HOST_HASH"
  cleanup_heap_dumps
  clear_output_apks
  exit 0
fi

if [ ! -d build/ui-forks/maven ]; then
  python3 scripts/prepare-ui-forks.py
fi

cleanup_heap_dumps
clear_output_apks

echo "Building $TASK (enableAbiSplits=$SPLIT)..."
./gradlew "$TASK" "-PenableAbiSplits=$SPLIT" --no-configuration-cache --console=plain

CANDIDATES=$(find "$OUTPUT_DIR" -maxdepth 1 -type f -name "legado-md3-local-plus_*_${PRODUCT}_*_${MODE}.apk" | sort)
[ -n "$CANDIDATES" ] || { echo 'no Local+ APK found' >&2; exit 1; }

SELECTED=
if [ "$MODE" = debug ]; then
  SELECTED=$(printf '%s\n' "$CANDIDATES" | grep '_universal_' | head -n 1 || true)
elif [ "$NO_INSTALL" = false ]; then
  command -v adb >/dev/null 2>&1 || { echo 'adb not found' >&2; exit 1; }
  if [ -z "$SERIAL" ]; then
    READY=$(adb devices | awk 'NR>1 && $2=="device" {print $1}')
    count=$(printf '%s\n' "$READY" | grep -c . || true)
    [ "$count" -eq 1 ] || { echo 'connect one device or use --serial' >&2; exit 1; }
    SERIAL=$READY
  fi
  ABI=$(adb -s "$SERIAL" shell getprop ro.product.cpu.abi | tr -d '\r')
  case "$ABI" in
    arm64-v8a|armeabi-v7a) SELECTED=$(printf '%s\n' "$CANDIDATES" | grep "_${ABI}_" | head -n 1 || true) ;;
  esac
  [ -n "$SELECTED" ] || SELECTED=$(printf '%s\n' "$CANDIDATES" | grep '_universal_' | head -n 1 || true)
else
  SELECTED=$(printf '%s\n' "$CANDIDATES" | grep '_universal_' | head -n 1 || true)
  [ -n "$SELECTED" ] || SELECTED=$(printf '%s\n' "$CANDIDATES" | head -n 1)
fi
[ -n "$SELECTED" ] || { echo 'unable to select APK' >&2; exit 1; }

mkdir -p dist
DIST_APK="dist/$(basename "$SELECTED")"
cp "$SELECTED" "$DIST_APK"

# Keep only the newest N APKs for this product/mode; release bundles under
# dist/v<version>/ are left untouched.
KEEP_FROM=$((KEEP_DIST_APKS + 1))
ls -1t dist/legado-md3-local-plus_*_${PRODUCT}_*_${MODE}.apk 2>/dev/null | tail -n +"$KEEP_FROM" | while IFS= read -r old; do
  rm -f -- "$old"
  echo "removed old dist APK: $(basename "$old")"
done

: > dist/SHA256SUMS.txt
HASH=
for f in dist/legado-md3-local-plus_*_${PRODUCT}_*_${MODE}.apk; do
  [ -e "$f" ] || continue
  f_hash=$(sha256sum "$f" | awk '{print $1}')
  printf '%s  %s\n' "$f_hash" "$(basename "$f")" >> dist/SHA256SUMS.txt
  if [ "$f" = "$DIST_APK" ]; then HASH=$f_hash; fi
done
[ -n "$HASH" ] || { echo 'unable to hash staged APK' >&2; exit 1; }

command -v pwsh >/dev/null 2>&1 || { echo 'pwsh is required for APK identity checks' >&2; exit 1; }
pwsh -NoProfile -File scripts/check-apk-identity.ps1 -ApkPath "$DIST_APK"

if [ "$NO_INSTALL" = false ]; then
  pwsh -NoProfile -File scripts/check-apk-install.ps1 -ApkPath "$DIST_APK" -Serial "$SERIAL"
  adb -s "$SERIAL" install -r "$DIST_APK"
  if [ "$MODE" = debug ]; then PACKAGE=io.legato.localplus.debug; else PACKAGE=io.legato.localplus; fi
  adb -s "$SERIAL" shell dumpsys package "$PACKAGE" | tr -d '\r' | grep -E 'versionCode=|versionName=' | head -n 2
fi

echo "APK: $DIST_APK"
echo "SHA256: $HASH"
