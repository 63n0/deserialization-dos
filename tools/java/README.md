# dsdos for Java

Payload generator for Java, written in Java, compiled for Java 8 and without dependencies. For the command line shared by all runtimes, see [dsdos](../README.md).

## Techniques

dsdos for Java implements the following techniques:

| Identifier | Document | Exhausts |
|---|---|---|
| `java/jdk/serialdos` | [SerialDOS on Java with jdk](../../docs/techniques/serialdos/java/jdk.md) | CPU time |
| `java/jdk/pufferfish` | [Pufferfish on Java with jdk](../../docs/techniques/pufferfish/java/jdk.md) | Memory and CPU time |

## Parameters of `java/jdk/serialdos`

`java/jdk/serialdos` takes the following parameters:

| Parameter | Type | Default | Values | Meaning |
|---|---|---|---|---|
| `depth` | integer | `100` | 1 to 10000 | Number of levels of the graph |
| `width` | integer | `2` | 2 to 64 | Collections per level; each contains every collection of the next level |
| `node` | choice | `hashset` | see below | Class of the collections in the levels |
| `trampoline` | choice | `hashset` | see below | Class of the root, whose `readObject` hashes the first level |
| `cycle` | choice | `none` | `none`, `self` | `self` adds a collection that contains the first level and then itself |
| `marker` | choice | `all` | `all`, `needed` | Which collections get a string that makes them unequal to their siblings |

Choices for `node`:

| Value | Class |
|---|---|
| `hashset` | `java.util.HashSet` |
| `linkedhashset` | `java.util.LinkedHashSet` |
| `arraylist` | `java.util.ArrayList` |
| `linkedlist` | `java.util.LinkedList` |
| `vector` | `java.util.Vector` |
| `copyonwritearraylist` | `java.util.concurrent.CopyOnWriteArrayList` |

Choices for `trampoline` (with a map, the nodes are its keys):

| Value | Class |
|---|---|
| `hashset` | `java.util.HashSet` |
| `linkedhashset` | `java.util.LinkedHashSet` |
| `hashmap` | `java.util.HashMap` |
| `linkedhashmap` | `java.util.LinkedHashMap` |
| `hashtable` | `java.util.Hashtable` |
| `concurrenthashmap` | `java.util.concurrent.ConcurrentHashMap` |

Any `node` works with any `trampoline`, so a payload can be shaped to the classes a filter admits:

```bash
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
```

How the generator builds the graph:

- From the root down, through the public methods of the collections, so that building it never computes the exponential hash codes.
- With `marker=all`, every collection but the first of a level holds a string (`"1"`, `"2"`, ...), because a set or a map keeps one of several equal elements and the collections of a level are equal while they are built.
- With `marker=needed`, only collections whose parent is a set or a map hold the strings. This removes them below list nodes and lowers the number of objects a filter counts.
- With `cycle=self`, the root holds one collection of the `node` class, which receives the first level and then itself, so that a list or a `LinkedHashSet` iterates the graph before itself (see [Amplification with a cycle](../../docs/techniques/serialdos/java/README.md#amplification-with-a-cycle)).

## Parameters of `java/jdk/pufferfish`

`java/jdk/pufferfish` builds the same graph as `java/jdk/serialdos`, but the root reaches the nodes' `toString()` instead of their `hashCode()`, so it takes the following parameters:

| Parameter | Type | Default | Values | Meaning |
|---|---|---|---|---|
| `depth` | integer | `40` | 1 to 10000 | Number of levels of the graph |
| `width` | integer | `2` | 2 to 64 | Collections per level; each contains every collection of the next level |
| `node` | choice | `arraydeque` | see below | Class of the collections in the levels |
| `trampoline` | choice | `jcomponent` | see below | Class of the root, whose deserialization reaches the first level's `toString()` |
| `marker` | choice | `all` | `all`, `needed` | Which collections get a string that makes them unequal to their siblings |

Choices for `node`:

| Value | Class |
|---|---|
| `arraydeque` | `java.util.ArrayDeque` |
| `arraylist` | `java.util.ArrayList` |
| `linkedlist` | `java.util.LinkedList` |
| `vector` | `java.util.Vector` |
| `copyonwritearraylist` | `java.util.concurrent.CopyOnWriteArrayList` |
| `hashset` | `java.util.HashSet` |
| `linkedhashset` | `java.util.LinkedHashSet` |

Choices for `trampoline`:

| Value | Class | Reaches `toString()` through |
|---|---|---|
| `jcomponent` | `javax.swing.JComponent` (a `JPanel`) | `ArrayTable.equals`, without hashing |
| `hashmap` | `java.util.HashMap` | colliding keys compared by `AbstractMap.equals` |
| `hashtable` | `java.util.Hashtable` | colliding keys compared by `AbstractMap.equals` |
| `concurrenthashmap` | `java.util.concurrent.ConcurrentHashMap` | colliding keys compared by `AbstractMap.equals` |
| `badattribute` | `javax.management.BadAttributeValueExpException` | `readObject` calling `val.toString()` directly |
| `uidefaults` | `javax.swing.UIDefaults$TextAndMnemonicHashMap` | `get()` on an absent key, through colliding maps |

The default node is `arraydeque` because its `hashCode()` is the identity hash code of `Object`. The hashing trampolines (`hashmap`, `hashtable`, `concurrenthashmap`, and `uidefaults`) hash the top node before they reach `toString()`, so a node whose `hashCode()` is child-recursive (such as `hashset`) runs [SerialDOS](../../docs/techniques/serialdos/java/jdk.md) first. `arraydeque` avoids that. `jcomponent` and `badattribute` reach `toString()` without hashing at all, so they work with any node:

```bash
./dsdos java test java/jdk/pufferfish --param trampoline=jcomponent --param node=hashset --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=hashmap --param depth=28
```

`badattribute` reaches `toString()` directly, but only on a runtime before the JDK-8019292 fix, where `BadAttributeValueExpException.val` is declared as `Object`: in testing, Java 8 and 11. On Java 17 and later `val` is a `String`, so the tool reports a usage error (exit 2) for this trampoline. Build the image with `JDK_VERSION=8` or `11` to use it.

How the generator builds the graph:

- The same way as `java/jdk/serialdos`, from the root down through the public methods of the collections. The `marker` parameter has the same meaning.
- Each trampoline is a `Pufferfish.Trampoline` that builds its own chain to the top node's `toString()`.
- The equality-based trampolines (`jcomponent`, the maps, `uidefaults`) hold the top node with an object whose comparison stringifies it: an `XString`, or a `UIDefaults$TextAndMnemonicHashMap` that stringifies an absent key.
- `badattribute` sets the top node into the `val` field so that `readObject` stringifies it directly.
- With `trampoline=jcomponent`, the generator writes a placeholder in place of the top node and substitutes it with `ObjectOutputStream.replaceObject`, so that serializing the `JPanel` doesn't convert the graph.

The tool's jar sets `Add-Exports` for the `java.xml` internal package so that it can construct the `XString`, and `Add-Opens` for `java.management` and `java.desktop` so that it can set the `val` field and construct the `TextAndMnemonicHashMap`.

## Build and JDK versions

The image can be built by hand:

```bash
docker build -t dsdos-java tools/java
```

`./dsdos java ...` builds this image on first use. The build argument `JDK_VERSION` selects the JDK that the image runs on, which is also the JDK that `test` deserializes with. Any version with an `eclipse-temurin:<version>-jre` image works.

| `JDK_VERSION` | Notes |
|---|---|
| `21` | Default |
| `8`, `11`, `17`, `25` | Checked in CI and used in the documents' measurements |

```bash
docker build -t dsdos-java:jdk8 --build-arg JDK_VERSION=8 tools/java
DSDOS_IMAGE=dsdos-java:jdk8 ./dsdos java test java/jdk/serialdos --param depth=26
```

## How `test` works on Java

`test` follows the [specification](../SPEC.md) as follows on Java:

| Item | On Java |
|---|---|
| Deserialization | `ObjectInputStream.readObject` in a child JVM |
| `--memory` | The child's maximum heap (`-Xmx`); exceeding it gives `exception` with `java.lang.OutOfMemoryError` |
| `--timeout` | Kills the child JVM; the outcome is `timeout` |
| `elapsed_ms` | Measured inside the child around `readObject`; for `timeout`, from the start of the child |
| `peak_memory_bytes` | Peak resident set size (`VmHWM`) of the child JVM, sampled every 50 ms |

The JVM needs memory beyond the heap, so a container limit for `test` should leave room above `--memory`.

The child inherits `JAVA_TOOL_OPTIONS`, so serialization filters can be applied to it:

```bash
docker run --rm --network none -e 'JAVA_TOOL_OPTIONS=-Djdk.serialFilter=maxdepth=20' \
  dsdos-java test java/jdk/serialdos --param depth=26
```

## Layout

The implementation consists of the following files:

| File | Role |
|---|---|
| `src/dsdos/Main.java` | Command line (`list`, `describe`, `generate`, `test`) |
| `src/dsdos/Child.java` | Deserializes one payload in the child JVM and reports the outcome |
| `src/dsdos/Techniques.java` | The list of techniques |
| `src/dsdos/Technique.java`, `Param.java` | The interface of a technique and its parameters |
| `src/dsdos/Json.java` | JSON output |
| `src/dsdos/SerialDos.java` | `java/jdk/serialdos` |
| `src/dsdos/Pufferfish.java` | `java/jdk/pufferfish` |
| `MANIFEST.MF` | Jar manifest: main class, with `Add-Exports`/`Add-Opens` for the JDK-internal packages |
| `ci.sh` | Checks run in CI |
