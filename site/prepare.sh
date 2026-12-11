#!/bin/sh
# Mirror docs/ into Hugo's content dir, turning README files into section indexes.
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
out="$root/site/build/content"
rm -rf "$out"; mkdir -p "$out"
cp -R "$root/docs/." "$out/"
find "$out" -name 'README.md' -execdir mv README.md _index.md \;
find "$out" -name 'README.ja.md' -execdir mv README.ja.md _index.ja.md \;
