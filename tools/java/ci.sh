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

"$dsdos" java list --json | check "list --json" 'any(t["id"] == "java/jdk/serialdos" for t in d["techniques"])'
"$dsdos" java list --json | python3 -c '
import json, sys
for t in json.load(sys.stdin)["techniques"]:
    print(t["id"])' | while read -r id; do
  "$dsdos" java describe "$id" --json | check "describe $id" 'd["id"] == "'"$id"'" and isinstance(d["params"], list)'
  "$dsdos" java describe "$id" --json | check "describe $id parameter types" 'all(p["type"] in ("integer", "choice", "string") and (p["type"] != "choice" or p["default"] in p["choices"]) for p in d["params"])'
  case "$id" in
    */turtles) expected='d["outcome"] == "exception" and "StackOverflowError" in d["exception"]' ;;
    *) expected='d["outcome"] == "completed"' ;;
  esac
  "$dsdos" java test "$id" --param depth=8 --timeout 30 | check "test $id (small)" "$expected"
done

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
# The loose trampoline (just the tostring method) works with every node.
for node in arraydeque arraylist linkedlist vector copyonwritearraylist hashset linkedhashset; do
  "$dsdos" java test java/jdk/pufferfish --param node=$node --param trampoline=tostring --param width=3 --param depth=4 --timeout 30 \
    | check "test pufferfish node=$node trampoline=tostring" 'd["outcome"] == "completed"'
done
# Every tostring gadget works under every equals trigger (the detailed chain, both axes covered).
for terminal in xstring xstringforfsb uidefaults; do
  for trigger in jcomponent hashmap hashtable concurrenthashmap; do
    "$dsdos" java test java/jdk/pufferfish --param trampoline=tostring:$terminal,equals:$trigger --param node=arraydeque --param width=3 --param depth=4 --timeout 30 \
      | check "test pufferfish trampoline=tostring:$terminal,equals:$trigger" 'd["outcome"] == "completed"'
  done
done
"$dsdos" java test java/jdk/pufferfish --param node=arraydeque --param marker=needed --param width=3 --param depth=4 --timeout 30 \
  | check "test pufferfish marker=needed" 'd["outcome"] == "completed"'
"$dsdos" java test java/jdk/pufferfish --param leaf=string --param depth=4 --timeout 30 \
  | check "test pufferfish leaf=string" 'd["outcome"] == "completed"'
"$dsdos" java test java/jdk/pufferfish --param leaf=string --param size=1000000 --param depth=10 --memory 256m --timeout 60 \
  | check "test pufferfish leaf=string exhausts memory" 'd["outcome"] in ("exception", "oom-killed") and (d["exception"] is None or "OutOfMemoryError" in d["exception"])'
"$dsdos" java test java/jdk/pufferfish --param leaf=bitset --param size=8192 --param depth=12 --memory 256m --timeout 60 \
  | check "test pufferfish leaf=bitset exhausts memory" 'd["outcome"] in ("exception", "oom-killed") and (d["exception"] is None or "OutOfMemoryError" in d["exception"])'
for terminal in xstring xstringforfsb uidefaults; do
  "$dsdos" java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:$terminal,equals:jcomponent --param depth=30 --memory 256m --timeout 60 \
    | check "test pufferfish tostring:$terminal exhausts memory" 'd["outcome"] in ("exception", "oom-killed") and (d["exception"] is None or "OutOfMemoryError" in d["exception"])'
done
"$dsdos" java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28 --memory 256m --timeout 60 \
  | check "test pufferfish equals:hashmap exhausts memory" 'd["outcome"] in ("exception", "oom-killed") and (d["exception"] is None or "OutOfMemoryError" in d["exception"])'
# badattribute reaches toString() directly, so it exhausts memory on a runtime before the
# JDK-8019292 fix (Java 8, 11) and is a usage error afterwards.
jdk_major=$("$dsdos" java test java/jdk/pufferfish --param depth=4 --timeout 30 \
  | python3 -c 'import json,sys; v=json.load(sys.stdin)["runtime"]["version"]; print(v.split(".")[1] if v.startswith("1.") else v.split(".")[0])')
if [ "$jdk_major" -le 11 ]; then
  "$dsdos" java test java/jdk/pufferfish --param trampoline=tostring:badattribute --param node=hashset --param depth=28 --memory 256m --timeout 60 \
    | check "test pufferfish tostring:badattribute exhausts memory (JDK $jdk_major)" 'd["outcome"] in ("exception", "oom-killed") and (d["exception"] is None or "OutOfMemoryError" in d["exception"])'
else
  ( set +e; "$dsdos" java generate java/jdk/pufferfish --param trampoline=tostring:badattribute --out - >/dev/null 2>&1; [ $? -eq 2 ] ) \
    && echo "ok: tostring:badattribute is a usage error on JDK $jdk_major" || { echo "FAIL: badattribute should exit 2 on JDK $jdk_major" >&2; exit 1; }
fi
"$dsdos" java generate java/jdk/pufferfish --param depth=10 --out pf.bin
"$dsdos" java test java/jdk/pufferfish --in pf.bin | check "test pufferfish --in" 'd["outcome"] == "completed" and d["payload_bytes"] == '"$(wc -c < pf.bin)"
"$dsdos" java test java/jdk/serialdos --param depth=60 --timeout 3 | check "test timeout" 'd["outcome"] == "timeout"'
"$dsdos" java generate java/jdk/serialdos --param depth=10 --out p.bin
"$dsdos" java test java/jdk/serialdos --in p.bin | check "test --in" 'd["outcome"] == "completed" and d["payload_bytes"] == '"$(wc -c < p.bin)"
"$dsdos" java generate java/jdk/serialdos --param depth=10 --out - --encoding base64 | base64 -d | cmp - p.bin && echo "ok: base64 encoding"

set +e
"$dsdos" java describe java/jdk/no-such-technique >/dev/null 2>&1; [ $? -eq 3 ] && echo "ok: unknown technique exits 3" || { echo "FAIL: unknown technique" >&2; exit 1; }
"$dsdos" java generate java/jdk/serialdos --param depth=x --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: bad parameter exits 2" || { echo "FAIL: bad parameter" >&2; exit 1; }
"$dsdos" java generate java/jdk/serialdos --param node=treeset --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: bad choice exits 2" || { echo "FAIL: bad choice" >&2; exit 1; }
"$dsdos" java generate java/jdk/serialdos --param width=1 --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: out-of-range parameter exits 2" || { echo "FAIL: out-of-range parameter" >&2; exit 1; }
# The trampoline chain must begin with a tostring link, and the links must be well-formed.
"$dsdos" java generate java/jdk/pufferfish --param trampoline=equals:hashmap --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: trampoline without a tostring link exits 2" || { echo "FAIL: trampoline needs a tostring link" >&2; exit 1; }
"$dsdos" java generate java/jdk/pufferfish --param trampoline=tostring:badattribute,equals:hashmap --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: badattribute with a trigger exits 2" || { echo "FAIL: badattribute takes no trigger" >&2; exit 1; }
"$dsdos" java generate java/jdk/pufferfish --param trampoline=tostring:nosuch --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: unknown tostring gadget exits 2" || { echo "FAIL: unknown tostring gadget" >&2; exit 1; }
"$dsdos" java generate java/jdk/pufferfish --param trampoline=tostring:xstring,compareto:treemap --out - >/dev/null 2>&1; [ $? -eq 2 ] && echo "ok: non-equals trigger method exits 2" || { echo "FAIL: trigger method must be equals" >&2; exit 1; }
