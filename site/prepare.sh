#!/bin/sh
# Mirror docs/ into Hugo's content dir, turning README files into section indexes.
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
out="$root/site/build/content"
rm -rf "$out"; mkdir -p "$out"
cp -R "$root/docs/." "$out/"
find "$out" -name 'README.md' -execdir mv README.md _index.md \;
find "$out" -name 'README.ja.md' -execdir mv README.ja.md _index.ja.md \;

# Let the link render hook check links that leave docs/: the files of the
# repository, and the Markdown outside docs/ for its headings.
repo="$root/site/build/repo"
rm -rf "$repo"; mkdir -p "$repo"
(cd "$root" && { git ls-files --cached --others --exclude-standard 2>/dev/null || find . -type f ! -path './.git/*' ! -path './node_modules/*' | sed 's#^\./##'; }) > "$root/site/build/files.txt"
(cd "$root" && grep -v '^docs/' "$root/site/build/files.txt" | grep '\.md$' | while read -r f; do
  mkdir -p "$repo/$(dirname "$f")" && cp "$f" "$repo/$f"
done)
