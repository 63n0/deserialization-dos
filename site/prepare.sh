#!/bin/sh
# Mirror docs/ into Hugo's content dir, turning README files into section indexes,
# and fetch the pinned Mermaid bundle used to render diagrams.
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
build="$root/site/build"
out="$build/content"
rm -rf "$out"; mkdir -p "$out"
cp -R "$root/docs/." "$out/"
find "$out" -name 'README.md' -execdir mv README.md _index.md \;
find "$out" -name 'README.ja.md' -execdir mv README.ja.md _index.ja.md \;

# Mermaid (MIT), pinned by version and checksum. Not committed: it is a 5.7 MB bundle.
mermaid_version=12.4.1
mermaid_sha256=451500a73f3f24f6c973ba489dd12cdefa393511d14c3425037b5ba022a34dd6
js="$build/static/js/mermaid-$mermaid_version.min.js"
if [ ! -f "$js" ]; then
  tmp=$(mktemp -d)
  curl -fsSL -o "$tmp/mermaid.tgz" "https://registry.npmjs.org/mermaid/-/mermaid-$mermaid_version.tgz"
  echo "$mermaid_sha256  $tmp/mermaid.tgz" | sha256sum -c - >/dev/null
  tar -xzf "$tmp/mermaid.tgz" -C "$tmp" package/dist/mermaid.min.js package/LICENSE
  mkdir -p "$build/static/js"
  cp "$tmp/package/dist/mermaid.min.js" "$js"
  cp "$tmp/package/LICENSE" "$build/static/js/mermaid-$mermaid_version.LICENSE"
  rm -rf "$tmp"
fi
