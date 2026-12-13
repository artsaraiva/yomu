#!/usr/bin/env bash
# The mechanical rules from CODING_STANDARDS.md that detekt can't check without type resolution (#380):
# no main-source Kotlin file past 300 lines, and no `!!`. Breaches that predate the check are listed in
# config/code-standards-baseline.txt; fixing one means deleting its line, and the check fails until it is.
# The `!!` match is lexical, so "Wow!!" in a string counts too; baseline it, or use detekt's
# UnsafeCallOnNullableType with type resolution (detektMain per module) if that happens often.
# Hardcoded UI text (#740): Android lint's HardcodedText sees only XML layouts, so a lexical match catches a literal
# handed straight to Text(), a text-like parameter, a notification, a toast or a dialog action in the app's sources.
set -euo pipefail
cd "$(dirname "$0")/.."

LIMIT=300
HARDCODED_TEXT='(\bText\(\s*"|\b(text|label|title|contentDescription|placeholder|message|subtitle|description|summary)\s*=\s*"[^"]*[A-Za-z]|setContent(Title|Text)\(\s*"|makeText\([^,]+,\s*"|DialogAction\(\s*")'
BASELINE=config/code-standards-baseline.txt

found="$(
  find app/src/main core/src/main ml/src/main pipeline/src/main learning/src/main dictionary-builder/src/main -name '*.kt' | sort | while read -r file; do
    if [ "$(wc -l < "$file")" -gt "$LIMIT" ]; then echo "longer-than-$LIMIT $file"; fi
    if grep -qE '[]A-Za-z0-9_)>}`]!!' "$file"; then echo "not-null-assertion $file"; fi
    if [[ "$file" == app/* ]] && grep -E "$HARDCODED_TEXT" "$file" | grep -qvE '^\s*(//|\*)'; then echo "hardcoded-text $file"; fi
  done
)"

found="$(printf '%s\n' "$found" | sed '/^$/d' | sort)"
new="$(comm -13 <(sort "$BASELINE") <(printf '%s\n' "$found") | sed '/^$/d')"
fixed="$(comm -23 <(sort "$BASELINE") <(printf '%s\n' "$found"))"
if [ -n "$new" ]; then printf 'Breaks CODING_STANDARDS.md:\n%s\n' "$new" >&2; fi
if [ -n "$fixed" ]; then printf 'Fixed, so delete from %s:\n%s\n' "$BASELINE" "$fixed" >&2; fi
[ -z "$new" ] && [ -z "$fixed" ]
