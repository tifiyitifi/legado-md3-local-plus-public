#!/bin/sh
# Self-contained POSIX privacy-gate tests. Exit 0 pass, 1 fixture failure, 2 setup error.
set -eu

SRC_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
TMP_DIR=$(mktemp -d)
trap 'rm -rf "$TMP_DIR" 2>/dev/null || true' EXIT HUP INT TERM
cd "$TMP_DIR"

mkdir -p scripts .localprivacy keystore
cp "$SRC_DIR/privacy-gate.sh" scripts/privacy-gate.sh
printf '%s\n' 'selftest-private-term' > .localprivacy/deny-list.txt
printf '%s\n' '\private-checkout\' >> .localprivacy/deny-list.txt
git init -q
git config user.name 'Privacy Selftest'
git config user.email 'selftest@example.invalid'

run_gate() {
  sh scripts/privacy-gate.sh "$@" >/dev/null 2>&1
}

expect() {
  expected=$1
  name=$2
  shift 2
  if run_gate "$@"; then actual=0; else actual=$?; fi
  if [ "$actual" -ne "$expected" ]; then
    echo "FAIL: $name (expected $expected, got $actual)" >&2
    exit 1
  fi
  echo "PASS: $name"
}

printf '%s\n' 'public code' 'applicationId = "io.legato.localplus"' 'path = "D:\work\sample.apk"' > clean.txt
git add clean.txt
expect 0 'clean staged content' staged

{
  printf 'applicationId = "io.legato.%s"\n' kazusa
  printf 'token = "ghp_%036d"\n' 0
  printf 'path = "D:\\private\\sample.apk"\n'
  printf 'phone = "1%s"\n' '3800000000'
  printf '%s%s\n' '-----BEGIN ' 'PRIVATE KEY-----'
} > bad.txt
git add bad.txt
expect 1 'private staged content' staged

git reset -q
rm -f bad.txt
{
  printf '%s\n' 'storePassword = "android"'
  printf '%s\n' 'keyPassword = "RealSecret123"'
  printf '%s\n' 'applicationId = "io.legato.localplus"'
  printf '%s\n' 'applicationId = "io.legado.kazusa"'
  printf '%s\n' 'BUILD_HOST_HASH = "0123456789abcdef"'
  printf '%s\n' 'BUILD_HOST_HASH = "workstation-name"'
} > mixed.txt
git add mixed.txt
expect 1 'mixed allowed and forbidden values' staged

git reset -q
rm -f mixed.txt
: > release.jks
git add release.jks
expect 1 'release keystore filename' staged

git reset -q
rm -f release.jks
: > keystore/debug.keystore
git add keystore/debug.keystore
expect 0 'debug keystore allowlist' staged

git reset -q
rm -f keystore/debug.keystore
printf '%s\n' 'commit selftest-private-term' > .git/COMMIT_EDITMSG
expect 1 'commit message deny term' message .git/COMMIT_EDITMSG

git add clean.txt
git commit -q -m 'clean baseline'
printf '%s\n' 'selftest-private-term' > pushed.txt
git add pushed.txt
git commit -q --no-verify -m 'bad pushed commit'
expect 1 'pushed range backstop' pushed 'HEAD~1..HEAD'

echo 'privacy-gate POSIX self-test: PASS'
