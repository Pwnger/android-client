#!/bin/sh
# Copies the policy and the terms of the core into the app, in every language the app has them in.
# With --check it only compares.
set -eu
cd "$(dirname "$0")/.."
case "${1:-}" in
    "") do=cp ;;
    --check) do=cmp ;;
    *) echo "usage: $0 [--check]" >&2; exit 2 ;;
esac
for file in app/src/main/res/raw*/privacy.md app/src/main/res/raw*/terms.md; do
    # raw-pt-rBR is pt-BR in the core.
    tag=$(basename "$(dirname "$file")" | sed 's/^raw-\{0,1\}//; s/-r/-/')
    name=$(basename "$file" .md | tr '[:lower:]' '[:upper:]')
    "$do" "core/$name${tag:+.$tag}.md" "$file"
done
