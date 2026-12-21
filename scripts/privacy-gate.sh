#!/bin/sh
# Local+ privacy gate (POSIX). Exit 0 clean, 1 violation, 2 checker failure.
set -u

ROOT=$(git rev-parse --show-toplevel 2>/dev/null) || {
  echo "privacy-gate: not a git work tree" >&2
  exit 2
}
cd "$ROOT" || exit 2

STRICT=${PRIVACY_GATE_STRICT:-0}
if [ "${1:-}" = "--strict" ]; then
  STRICT=1
  shift
fi
MODE=${1:-staged}
RANGE=${2:-}
DENY_FILE="$ROOT/.localprivacy/deny-list.txt"
ALLOW_FILES=${ALLOW_FILES:-"scripts/privacy-gate-allow-list.txt .localprivacy/allow-list.txt"}
FAIL=0
WARN=0
SELFTEST_MODE=0
TMP=$(mktemp)
TMP_DIFF=$(mktemp)
TMP_ADDED=$(mktemp)
TMP_NAMES=$(mktemp)
TMP_FILES=$(mktemp)
TMP_DENY=$(mktemp)
TMP_ALLOW=$(mktemp)
CURRENT_PATH=line
PATH_LEVEL=fail
NAME_LEVEL=fail
if [ "$MODE" = all ] && [ "$STRICT" -eq 0 ]; then
  PATH_LEVEL=warn
  NAME_LEVEL=warn
fi
trap 'rm -f "$TMP" "$TMP_DIFF" "$TMP_ADDED" "$TMP_NAMES" "$TMP_FILES" "$TMP_DENY" "$TMP_ALLOW" 2>/dev/null || true' EXIT HUP INT TERM

PRIVATE_KEY_RE='-{5}BEGIN (RSA |EC |OPENSSH |DSA )?PRIVATE KEY-{5}'
TOKEN_RE='(gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|(AKIA|ASIA)[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{30,}|xox[baprs]-[A-Za-z0-9-]{10,}|glpat-[A-Za-z0-9_-]{20,}|sk-[A-Za-z0-9_-]{16,}|eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})'
CRED_RE='[A-Za-z][A-Za-z0-9+.-]*://[^/[:space:]:@]+:[^/[:space:]@]+@'
PHONE_RE='(^|[^0-9])1[3-9][0-9]{9}([^0-9]|$)'
ADB_RE='^[A-Za-z0-9]{8,20}[[:space:]]+device[[:space:]]*$'
SIGN_RE='(storePassword|keyPassword)[[:space:]]*=[[:space:]]*["'"'"'][^"'"'"']{4,}["'"'"']'
APPID_RE='applicationId[[:space:]]*=[[:space:]]*["'"'"'][^"'"'"']+["'"'"']'
SUFFIX_RE='applicationIdSuffix[[:space:]]*=[[:space:]]*["'"'"'][^"'"'"']+["'"'"']'
HOST_RE='BUILD_HOST_HASH[[:space:]]*=[[:space:]]*["'"'"'][^"'"'"']+["'"'"']'
PATH_RE='(^|[^A-Za-z0-9_])[A-Za-z]:[\\/][^[:space:]"'"'"'`<>|]*'
UNC_RE='\\\\[A-Za-z0-9._$-]{2,}[\\/][A-Za-z0-9._$-]+'
HOME_RE='(^|[[:space:]"'"'"'`(])/(home|Users)/'
TILDE_RE='(^|[[:space:]"'"'"'`(])~/'
DATA_RE='(^|/)(\.localprivacy|\.ai_tmp|\.opencode|\.commandcode|\.workbuddy|\.debug-runs|userdata|dist|build|release)(/|$)|(^|/)(local\.properties|release\.properties|portable\.flag)$|\.(sqlite|db|wal|shm|journal)$'
CAMERA_RE='(^|[/\\])(IMG|DSC|DSCN|PXL|VID|MVIMG|Screenshot|mmexport)[_-]?[0-9]{3,}'
TEXT_FILE_RE='\.(md|txt|json|ya?ml|ps1|psm1|sh|bat|cmd|py|gradle|kts|properties|xml|java|kt|toml|csv|html|css)$'
GENERATED_RE='(^|/)(build|dist|\.gradle|\.kotlin|generated)/|(^|/)baseline-prof\.txt$|(^|/)lint-baseline\.xml$|(^|/)package-lock\.json$|^app/src/main/assets/web/|^modules/web/'
SELF_EXCLUDES=":(exclude)scripts/privacy-gate.ps1 :(exclude)scripts/privacy-gate.sh :(exclude)scripts/privacy-gate-selftest.ps1 :(exclude)scripts/privacy-gate-selftest.sh :(exclude)scripts/privacy-gate-allow-list.txt :(exclude).gitleaks.toml"

report() {
  level=$1
  origin=$2
  rule=$3
  if [ "$level" = warn ]; then
    WARN=$((WARN + 1))
  else
    FAIL=$((FAIL + 1))
  fi
  [ "$SELFTEST_MODE" -eq 1 ] && return 0
  if [ "$level" = warn ]; then
    echo "WARN: $origin : $rule" >&2
  else
    echo "FAIL: $origin : $rule" >&2
  fi
}

apply_allowlist() {
  text=$1
  for file in $ALLOW_FILES; do
    [ -f "$file" ] || continue
    while IFS= read -r entry || [ -n "$entry" ]; do
      case "$entry" in ''|\#*) continue ;; esac
      glob=${entry%%|*}
      literal=${entry#*|}
      [ "$glob" = "$entry" ] && continue
      case "$CURRENT_PATH" in
        $glob)
          text=$(printf '%s' "$text" | awk -v lit="$literal" '{
            while ((i = index($0, lit)) > 0) {
              $0 = substr($0, 1, i - 1) substr($0, i + length(lit))
            }
            print
          }')
          ;;
      esac
    done < "$file"
  done
  printf '%s' "$text"
}

is_prose_path() {
  case "$CURRENT_PATH" in
    CHANGELOG.md|AGENTS*.md|README*.md|docs/*|*.md|*.txt) return 0 ;;
    *) return 1 ;;
  esac
}

text_rules() {
  text=$1
  severity=${2:-fail}
  path_level=${3:-$PATH_LEVEL}
  text=$(apply_allowlist "$text")
  printf '%s\n' "$text" > "$TMP"

  for prefix in "${HOME:-}" "${USERPROFILE:-}" "$ROOT"; do
    [ -n "$prefix" ] || continue
    case "$prefix" in
      /u|/user|/me|*%USERNAME%*) continue ;;
    esac
    if grep -Fqi -- "$prefix" "$TMP"; then report "$path_level" "${TEXT_ORIGIN:-line}" 'local machine path'; fi
  done

  if grep -Eiq -- "$TOKEN_RE" "$TMP"; then report "$severity" "${TEXT_ORIGIN:-line}" 'token/secret'; fi
  if grep -Eiq -- "$PRIVATE_KEY_RE" "$TMP"; then report "$severity" "${TEXT_ORIGIN:-line}" 'private key'; fi
  if grep -Eiq -- "$CRED_RE" "$TMP"; then report "$severity" "${TEXT_ORIGIN:-line}" 'credential URL'; fi
  if grep -Eiq -- "$PHONE_RE" "$TMP"; then report "$severity" "${TEXT_ORIGIN:-line}" 'phone number'; fi
  if grep -Eiq -- "$ADB_RE" "$TMP"; then report "$severity" "${TEXT_ORIGIN:-line}" 'adb device serial'; fi

  if grep -Eiq -- "$PATH_RE" "$TMP"; then
    paths=$(grep -Eio -- "$PATH_RE" "$TMP" | sed -E 's/^[^A-Za-z]*([A-Za-z]:[\\/].*)$/\1/' || true)
    bad=0
    oldifs=$IFS
    IFS='
'
    for p in $paths; do
      case "$p" in
        [Cc]:\\work\\*|[Cc]:\\tmp\\*|[Cc]:\\temp\\*|[Dd]:\\work\\*|[Dd]:\\tmp\\*|[Dd]:\\videos\\*|[Ee]:\\work\\*|[Ee]:\\vault\\*) ;;
        *) bad=1 ;;
      esac
    done
    IFS=$oldifs
    [ "$bad" -eq 0 ] || report "$path_level" "${TEXT_ORIGIN:-line}" 'local drive path'
  fi
  if grep -Eiq -- "$UNC_RE" "$TMP"; then report "$path_level" "${TEXT_ORIGIN:-line}" 'UNC path'; fi
  if grep -Eiq -- "$HOME_RE" "$TMP"; then report "$path_level" "${TEXT_ORIGIN:-line}" 'home path'; fi
  if grep -Eiq -- "$TILDE_RE" "$TMP"; then report "$path_level" "${TEXT_ORIGIN:-line}" 'home path tilde'; fi

  if grep -Eiq -- "$SIGN_RE" "$TMP"; then
    bad=0
    values=$(grep -Eio -- "$SIGN_RE" "$TMP" |
      sed -E "s/.*=[[:space:]]*[\"']([^\"']*)[\"']/\1/" || true)
    [ -n "$values" ] || bad=1
    oldifs=$IFS
    IFS='
'
    for value in $values; do
      [ "$value" = android ] || bad=1
    done
    IFS=$oldifs
    [ "$bad" -eq 0 ] || report "$severity" "${TEXT_ORIGIN:-line}" 'signing password'
  fi
  if grep -Eiq -- "$APPID_RE" "$TMP"; then
    bad=0
    values=$(grep -Eio -- "$APPID_RE" "$TMP" |
      sed -E "s/.*=[[:space:]]*[\"']([^\"']*)[\"']/\1/" || true)
    [ -n "$values" ] || bad=1
    oldifs=$IFS
    IFS='
'
    for value in $values; do
      [ "$value" = io.legato.localplus ] || bad=1
    done
    IFS=$oldifs
    [ "$bad" -eq 0 ] || report "$severity" "${TEXT_ORIGIN:-line}" 'unexpected applicationId'
  fi
  if grep -Eiq -- "$SUFFIX_RE" "$TMP"; then
    bad=0
    values=$(grep -Eio -- "$SUFFIX_RE" "$TMP" |
      sed -E "s/.*=[[:space:]]*[\"']([^\"']*)[\"']/\1/" || true)
    [ -n "$values" ] || bad=1
    oldifs=$IFS
    IFS='
'
    for value in $values; do
      [ "$value" = .debug ] || bad=1
    done
    IFS=$oldifs
    [ "$bad" -eq 0 ] || report "$severity" "${TEXT_ORIGIN:-line}" 'unexpected applicationIdSuffix'
  fi
  if grep -Eiq -- "$HOST_RE" "$TMP"; then
    bad=0
    values=$(grep -Eio -- "$HOST_RE" "$TMP" |
      sed -E "s/.*=[[:space:]]*[\"']([^\"']*)[\"']/\1/" || true)
    [ -n "$values" ] || bad=1
    oldifs=$IFS
    IFS='
'
    for value in $values; do
      printf '%s' "$value" | grep -Eq '^(unset|local|ci-[A-Za-z0-9._-]+|[0-9a-f]{8,64})$' || bad=1
    done
    IFS=$oldifs
    [ "$bad" -eq 0 ] || report "$severity" "${TEXT_ORIGIN:-line}" 'raw build host value'
  fi

  if [ -f "$DENY_FILE" ]; then
    while IFS= read -r term || [ -n "$term" ]; do
      term=$(printf '%s' "$term" | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')
      [ ${#term} -ge 3 ] || continue
      case "$term" in \#*) continue ;; esac
      case "$term" in
        \\*\\|/*/)
          segment=$(printf '%s' "$term" | sed 's#^[\\/]##;s#[\\/]$##')
          if printf '%s' "$text" | awk -v seg="$segment" '
            BEGIN { seg = tolower(seg) }
            {
              line = tolower($0)
              if (index(line, "\\" seg "\\") || index(line, "/" seg "/") || index(line, "\"" seg "\"")) { found = 1 }
            }
            END { exit(found ? 0 : 1) }
          '; then
            report "$severity" "${TEXT_ORIGIN:-line}" 'local deny path term'
          fi
          ;;
        *)
          if grep -Fqi -- "$term" "$TMP"; then report "$severity" "${TEXT_ORIGIN:-line}" 'local deny term'; fi
          ;;
      esac
    done < "$DENY_FILE"
  fi

  if is_prose_path; then
    if grep -Eiq -- "$CAMERA_RE" "$TMP"; then report "$path_level" "${TEXT_ORIGIN:-line}" 'camera filename'; fi
  fi
}

check_name() {
  name=$1
  origin=$2
  CURRENT_PATH=$name
  TEXT_ORIGIN="$origin : filename"
  text_rules "$name" "$NAME_LEVEL" "$NAME_LEVEL"
  if printf '%s' "$name" | grep -Eiq -- "$DATA_RE"; then report "$NAME_LEVEL" "$origin : filename" 'local data file'; fi
  if printf '%s' "$name" | grep -Eiq -- "$CAMERA_RE"; then report "$NAME_LEVEL" "$origin : filename" 'camera filename'; fi
  if printf '%s' "$name" | LC_ALL=C grep -Eq '[^ -~]'; then
    case "$name" in
      *.txt|*.epub|*.mobi|*.azw3|*.pdf|*.cbz|*.cbr|*.mp4|*.mkv|*.avi|*.jpg|*.jpeg|*.png|*.webp)
        report "$NAME_LEVEL" "$origin : filename" 'localized filename' ;;
    esac
  fi
  case "$name" in
    *.jks|*.keystore|*.p12|*.pfx)
      normalized=$(printf '%s' "$name" | tr '\\' '/')
      [ "$normalized" = keystore/debug.keystore ] || report "$NAME_LEVEL" "$origin : filename" 'release/signing keystore'
      ;;
  esac
  CURRENT_PATH=line
  TEXT_ORIGIN=line
}

check_added_diff() {
  diff=$1
  origin=$2
  printf '%s\n' "$diff" > "$TMP_DIFF"
  CURRENT_PATH=line
  while IFS= read -r line || [ -n "$line" ]; do
    case "$line" in
      '+++ b/'*) CURRENT_PATH=${line#+++ b/}; continue ;;
      '+++'*|'---'*) continue ;;
      +*) ;;
      *) continue ;;
    esac
    body=${line#+}
    TEXT_ORIGIN=$origin
    text_rules "$body" fail fail
  done < "$TMP_DIFF"
  CURRENT_PATH=line
  TEXT_ORIGIN=line
}

check_names() {
  origin=$1
  while IFS= read -r name; do
    [ -z "$name" ] && continue
    case "$name" in ' '*) continue ;; esac
    check_name "$name" "$origin"
  done < "$TMP_NAMES"
}

expect_clean() {
  before_case=$FAIL
  text_rules "$1" fail fail
  [ "$FAIL" -eq "$before_case" ] || { SELFTEST_MODE=0; echo "privacy-gate: SELF-TEST FAILED (expected clean): $1" >&2; exit 2; }
}

expect_bad() {
  before_case=$FAIL
  text_rules "$1" fail fail
  [ "$FAIL" -gt "$before_case" ] || { SELFTEST_MODE=0; echo "privacy-gate: SELF-TEST FAILED (expected hit): $1" >&2; exit 2; }
}

selftest() {
  before=$FAIL
  saved_deny=$DENY_FILE
  saved_allow=$ALLOW_FILES
  SELFTEST_MODE=1
  CURRENT_PATH=README.md
  printf 'selftest-private-term\ntifiyitifi\n\\private-checkout\\\n' > "$TMP_DENY"
  printf 'README.md|https://github.com/tifiyitifi/legado-md3-local-plus-public\n' > "$TMP_ALLOW"
  DENY_FILE=$TMP_DENY
  ALLOW_FILES=$TMP_ALLOW

  expect_clean 'plain public code'
  expect_clean 'D:\work\sample.apk'
  expect_clean "$(printf '\\\\r\\n')"
  expect_clean 'applicationId = "io.legato.localplus"'
  expect_clean 'BUILD_HOST_HASH = "0123456789abcdef"'
  expect_bad "$(printf 'D:\\private\\x')"
  expect_bad "$(printf '\\\\server\\share\\x')"
  expect_bad "$(printf 'ghp_%036d' 0)"
  expect_bad "$(printf '%s%s' '-----BEGIN ' 'PRIVATE KEY-----')"
  expect_bad "$(printf 'http://%s@host/x' 'user:pass')"
  expect_bad "$(printf '1%s' '3800000000')"
  expect_bad 'applicationId = "io.legado.kazusa"'
  expect_bad 'BUILD_HOST_HASH = "workstation-name"'
  expect_bad 'IMG_20240101_120000.jpg'
  expect_bad "$(printf '%s\\%s\\x' 'path = "' 'private-checkout')"

  printf 'path = "\\\\private-checkout\\\\x"\n' > "$TMP"
  if grep -Eiq '(^|[\\/\"'"'"'])private-checkout([\\/\"'"'"']|$)' "$TMP"; then :; else
    SELFTEST_MODE=0; echo 'privacy-gate: SELF-TEST FAILED (path segment)' >&2; exit 2
  fi
  printf 'workFolder = "safe"\n' > "$TMP"
  if grep -Eiq '(^|[\\/\"'"'"'])private-checkout([\\/\"'"'"']|$)' "$TMP"; then
    SELFTEST_MODE=0; echo 'privacy-gate: SELF-TEST FAILED (path segment false positive)' >&2; exit 2
  fi

  CURRENT_PATH=README.md
  expect_clean 'https://github.com/tifiyitifi/legado-md3-local-plus-public/releases'
  CURRENT_PATH=other.md
  expect_bad 'https://github.com/tifiyitifi/legado-md3-local-plus-public/releases'

  CURRENT_PATH=line
  DENY_FILE=$saved_deny
  ALLOW_FILES=$saved_allow
  FAIL=$before
  SELFTEST_MODE=0
}

selftest

case "$MODE" in
  staged)
    diff=$(git -c core.quotepath=false diff --cached --unified=0 -- . $SELF_EXCLUDES)
    names=$(git -c core.quotepath=false diff --cached --name-only --diff-filter=ACMR -- . $SELF_EXCLUDES)
    if [ -z "$diff" ] && [ -z "$names" ]; then
      diff=$(git -c core.quotepath=false diff --unified=0 -- . $SELF_EXCLUDES)
      names=$(git -c core.quotepath=false diff --name-only --diff-filter=ACMR -- . $SELF_EXCLUDES)
    fi
    check_added_diff "$diff" staged
    printf '%s\n' "$names" > "$TMP_NAMES"
    check_names staged
    ;;
  message)
    file=${2:-}
    [ -f "$file" ] || file=$(git rev-parse --git-path COMMIT_EDITMSG)
    [ -f "$file" ] && { CURRENT_PATH=message; TEXT_ORIGIN=message; text_rules "$(cat "$file")" fail fail; CURRENT_PATH=line; TEXT_ORIGIN=line; }
    ;;
  pushed|range)
    r=$RANGE
    if [ -z "$r" ]; then
      base=$(git merge-base HEAD upstream/main 2>/dev/null || true)
      [ -n "$base" ] || base=$(git merge-base HEAD origin/main 2>/dev/null || true)
      [ -n "$base" ] || base=$(git rev-list --max-parents=0 HEAD | tail -n 1)
      r="$base..HEAD"
    fi
    check_added_diff "$(git -c core.quotepath=false log -p -U0 --format= --root "$r" -- . $SELF_EXCLUDES)" "pushed:$r"
    git -c core.quotepath=false log --name-only --format= --diff-filter=ACMR "$r" -- . $SELF_EXCLUDES > "$TMP_NAMES"
    check_names "pushed:$r"
    CURRENT_PATH=message
    TEXT_ORIGIN="pushed-message:$r"
    text_rules "$(git log "$r" --format=%B)" fail fail
    CURRENT_PATH=line
    TEXT_ORIGIN=line
    git -c core.quotepath=false log --numstat --format= "$r" | while IFS= read -r line; do
      case "$line" in
        -*)
          file=$(printf '%s\n' "$line" | cut -f3)
          [ "$SELFTEST_MODE" -eq 0 ] && echo "WARN: binary file not scanned: $file" >&2
          ;;
      esac
    done
    ;;
  all)
    git -c core.quotepath=false ls-files > "$TMP_FILES"
    while IFS= read -r file; do
      case "$file" in
        scripts/privacy-gate.ps1|scripts/privacy-gate.sh|scripts/privacy-gate-selftest.ps1|scripts/privacy-gate-selftest.sh|scripts/privacy-gate-allow-list.txt|.gitleaks.toml) continue ;;
      esac
      check_name "$file" "$file"
      printf '%s' "$file" | grep -Eiq -- "$TEXT_FILE_RE" || continue
      printf '%s' "$file" | grep -Eiq -- "$GENERATED_RE" && continue
      [ -f "$file" ] || continue
      CURRENT_PATH=$file
      TEXT_ORIGIN=$file
      text_rules "$(cat "$file")" "$PATH_LEVEL" "$PATH_LEVEL"
      CURRENT_PATH=line
      TEXT_ORIGIN=line
    done < "$TMP_FILES"
    ;;
  *)
    echo "usage: $0 [--strict] staged|message <file>|pushed|range <a..b>|all" >&2
    exit 2
    ;;
esac

if [ "$FAIL" -ne 0 ]; then
  echo "privacy-gate: FAIL ($FAIL)" >&2
  exit 1
fi
echo 'privacy-gate: clean'
exit 0
