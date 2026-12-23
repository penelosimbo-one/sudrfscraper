#!/usr/bin/env bash
# Look for what must never reach a public repository, in every commit of a range:
#
#   scripts/check_contents.sh origin/master..HEAD
#
# Secrets (gitleaks), scraped cases, and binaries. Every commit is read, not only the final
# state: what was added and then removed stays in the history. Names of people cannot be
# recognised reliably, so this catches result files and links to real case cards only.
#
# Exit: 0 clean, 1 something was found, 2 could not check.
set -uo pipefail
cd "$(git rev-parse --show-toplevel)" || exit 2
range="${1:?usage: check_contents.sh <base>..<head>}"

# gitleaks says "no leaks" about a range git cannot read, so resolve it first.
count="$(git rev-list --count "$range")" || { echo "Cannot read the range $range"; exit 2; }
echo "$count commit(s) in $range"
[ "$count" -eq 0 ] && exit 0
bad=0
report() { echo "FOUND: $1"; printf '%s\n' "$2" | sort -u | sed 's/^/    /'; bad=1; }

files="$(git log --remerge-diff --format= --name-only --diff-filter=ACMR "$range")" || exit 2
hits="$(printf '%s\n' "$files" | grep -iE '\.(csv|tsv|jsonl?|xlsx?|log|sql|db|sqlite)$|_(logs|summary|meta)\.|\.env$' \
  | grep -vE '^src/main/resources/config/config_sudrf(_base)?\.json$|^src/test/resources/')"
[ -n "$hits" ] && report "files that look like scraped results, logs or settings" "$hits"

# A binary cannot be reviewed; geckodriver and the Maven wrapper would run on users' machines.
stats="$(git log --remerge-diff --format= --numstat --diff-filter=ACMR "$range")" || exit 2
hits="$(printf '%s\n' "$stats" | awk -F'\t' '$1 == "-" && $2 == "-" {print $3}' | grep -vE '\.(png|ico|jpg|gif)$')"
[ -n "$hits" ] && report "binary files" "$hits"

# A card's link holds the case's own UUID. Only the count is printed: the log is public too.
patch="$(git log --remerge-diff --format= -p "$range")" || exit 2
n="$(printf '%s\n' "$patch" | grep -aE '^\+' | grep -acE 'case_uid=[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-')"
[ "$n" -gt 0 ] && report "links to real case cards" "$n line(s) with case_uid="

# Our own rules file, so that a pull request cannot switch the scan off with a config of its own.
command -v gitleaks >/dev/null || { echo "gitleaks is not installed"; exit 2; }
rules="$(mktemp)"; trap 'rm -f "$rules"' EXIT
printf '[extend]\nuseDefault = true\n' > "$rules"
gitleaks git --no-banner --no-color --redact --verbose --ignore-gitleaks-allow --exit-code 1 \
  --config "$rules" --gitleaks-ignore-path /dev/null --log-opts="--remerge-diff $range" .
case $? in 0) ;; 1) bad=1 ;; *) exit 2 ;; esac

[ "$bad" -eq 0 ] && echo "Clean"
exit "$bad"
