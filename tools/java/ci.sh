#!/bin/sh
# Checks the Java tool through the "$dsdos" wrapper. Used by .github/workflows/tools.yml.
# Set DSDOS_IMAGE to check an image other than dsdos-java.
set -eu
dsdos="$(cd "$(dirname "$0")/../.." && pwd)/dsdos"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"

check() { # check <description> <python expression on d>
  python3 -c "import json,sys; d=json.load(sys.stdin); assert $2, d" || { echo "FAIL: $1" >&2; exit 1; }
  echo "ok: $1"
}

"$dsdos" java list --json | check "list --json" 'any(t["id"] == "java/jdk/serialdos" for t in d["techniques"]) and any(t["id"] == "java/jdk/pre-allocation" for t in d["techniques"])'
"$dsdos" java list --json | python3 -c '
import json, sys
for t in json.load(sys.stdin)["techniques"]:
    print(t["id"])' | while read -r id; do
  "$dsdos" java describe "$id" --json | check "describe $id" 'd["id"] == "'"$id"'" and isinstance(d["params"], list)'
  "$dsdos" java describe "$id" --json | check "describe $id parameter types" 'all(p["type"] in ("integer", "choice") and (p["type"] != "choice" or p["default"] in p["choices"]) for p in d["params"])'
  case "$id" in
    */turtles) expected='d["outcome"] == "exception" and "StackOverflowError" in d["exception"]' ;;
    */pre-allocation)
      "$dsdos" java test "$id" --timeout 30 | check "test $id (small)" 'd["outcome"] == "completed"'
      continue
      ;;
    *) expected='d["outcome"] == "completed"' ;;
  esac
  "$dsdos" java test "$id" --param depth=8 --timeout 30 | check "test $id (small)" "$expected"
done

for node in byte-array object-array arraylist hashmap; do
  "$dsdos" java test java/jdk/pre-allocation --param node=$node --param declared-length=1024 --timeout 30 \
    | check "test pre-allocation $node truncated" 'd["outcome"] == "exception" and "EOFException" in d["exception"]'
  "$dsdos" java test java/jdk/pre-allocation --param node=$node --param declared-length=67108864 --memory 32m --timeout 30 \
    | check "test pre-allocation $node large" 'd["outcome"] == "exception" and "OutOfMemoryError" in d["exception"]'
done
"$dsdos" java test java/jdk/pre-allocation --param declared-length=2097152 --param depth=4 --memory 32m --timeout 30 \
  | check "test pre-allocation nested" 'd["outcome"] == "exception" and "OutOfMemoryError" in d["exception"] and d["payload_bytes"] < 100'
"$dsdos" java test java/jdk/pre-allocation --param declared-length=2097152 --param count=4 --memory 32m --timeout 30 \
  | check "test pre-allocation several" 'd["outcome"] == "exception" and "OutOfMemoryError" in d["exception"]'
"$dsdos" java test java/jdk/pre-allocation --param node=arraylist --param declared-length=4 --param depth=3 --timeout 30 \
  | check "test pre-allocation nested small" 'd["outcome"] == "exception" and "EOFException" in d["exception"]'

for node in hashset linkedhashset arraylist linkedlist vector copyonwritearraylist; do
  for trampoline in hashset linkedhashset hashmap linkedhashmap hashtable concurrenthashmap; do
    "$dsdos" java test java/jdk/serialdos --param node=$node --param trampoline=$trampoline --param width=3 --param depth=4 --timeout 30 \
      | check "test node=$node trampoline=$trampoline" 'd["outcome"] == "completed"'
  done
done
"$dsdos" java test java/jdk/serialdos --param node=arraylist --param cycle=self --param depth=4 --timeout 30 \
  | check "test cycle=self ends in a stack overflow" 'd["outcome"] == "exception" and "StackOverflowError" in d["exception"]'
for node in hashset linkedhashset arraylist linkedlist vector copyonwritearraylist; do
  "$dsdos" java test java/jdk/serialdos --param node=$node --param marker=needed --param width=3 --param depth=4 --timeout 30 \
    | check "test node=$node marker=needed" 'd["outcome"] == "completed"'
done
"$dsdos" java test java/jdk/serialdos --param node=arraylist --param marker=needed --param cycle=self --param depth=4 --timeout 30 \
  | check "test marker=needed cycle=self ends in a stack overflow" 'd["outcome"] == "exception" and "StackOverflowError" in d["exception"]'
for node in hashset linkedhashset arraylist linkedlist vector copyonwritearraylist; do
  for trampoline in hashset linkedhashset hashmap linkedhashmap hashtable concurrenthashmap; do
    "$dsdos" java test java/jdk/turtles --param node=$node --param trampoline=$trampoline --timeout 30 \
      | check "test turtles node=$node trampoline=$trampoline ends in a stack overflow" 'd["outcome"] == "exception" and "StackOverflowError" in d["exception"]'
  done
done
"$dsdos" java test java/jdk/turtles --param depth=100 --timeout 30 \
  | check "test turtles depth=100 ends in a stack overflow" 'd["outcome"] == "exception" and "StackOverflowError" in d["exception"]'
"$dsdos" java test java/jdk/turtles --param count=10000 --timeout 30 \
  | check "test turtles count=10000 ends in a stack overflow" 'd["outcome"] == "exception" and "StackOverflowError" in d["exception"] and d["payload_bytes"] > 50000'
size() { "$dsdos" java generate java/jdk/serialdos "$@" --out - | wc -c; }
[ "$(size --param node=hashset --param marker=needed)" -eq "$(size --param node=hashset)" ] \
  && echo "ok: marker=needed keeps every marker under sets" || { echo "FAIL: marker=needed with hashset" >&2; exit 1; }
[ "$(size --param node=arraylist --param marker=needed)" -lt "$(size --param node=arraylist)" ] \
  && echo "ok: marker=needed drops markers under lists" || { echo "FAIL: marker=needed with arraylist" >&2; exit 1; }
"$dsdos" java test java/jdk/serialdos --param depth=60 --timeout 3 | check "test timeout" 'd["outcome"] == "timeout"'
"$dsdos" java generate java/jdk/serialdos --param depth=10 --out p.bin
"$dsdos" java test java/jdk/serialdos --in p.bin | check "test --in" 'd["outcome"] == "completed" and d["payload_bytes"] == '"$(wc -c < p.bin)"
"$dsdos" java generate java/jdk/serialdos --param depth=10 --out - --encoding base64 | base64 -d | cmp - p.bin && echo "ok: base64 encoding"

set +e
"$dsdos" java describe java/jdk/no-such-technique >/dev/null 2>&1; [ $? -eq 3 ] && echo "ok: unknown technique exits 3" || { echo "FAIL: unknown technique" >&2; exit 1; }
"$dsdos" java generate java/jdk/serialdos --param depth=x --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: bad parameter exits 2" || { echo "FAIL: bad parameter" >&2; exit 1; }
"$dsdos" java generate java/jdk/serialdos --param node=treeset --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: bad choice exits 2" || { echo "FAIL: bad choice" >&2; exit 1; }
"$dsdos" java generate java/jdk/serialdos --param width=1 --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: out-of-range parameter exits 2" || { echo "FAIL: out-of-range parameter" >&2; exit 1; }
"$dsdos" java generate java/jdk/pre-allocation --param count=2 --param declared-length=2147483647 --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: complete containers limit exits 2" || { echo "FAIL: complete containers limit" >&2; exit 1; }
"$dsdos" java generate java/jdk/pre-allocation --param node=byte-array --param depth=2 --param declared-length=1 --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: nested byte-array exits 2" || { echo "FAIL: nested byte-array" >&2; exit 1; }
