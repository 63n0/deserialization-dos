# dsdos for Java

Payload generator for Java, written in Java, compiled for Java 8 and without dependencies. For the command line shared by all runtimes, see [dsdos](../README.md).

## Techniques

dsdos for Java implements the following techniques:

| Identifier | Document | Exhausts |
|---|---|---|
| `java/jdk/serialdos` | [SerialDOS on Java with jdk](../../docs/techniques/serialdos/java/jdk.md) | CPU time |
| `java/jdk/pufferfish` | [Pufferfish on Java with jdk](../../docs/techniques/pufferfish/java/jdk.md) | Memory and CPU time |
| `java/jdk/turtles` | [Turtles all the way down on Java with jdk](../../docs/techniques/turtles/java/jdk.md) | Stack |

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
| `trampoline` | string | `tostring` | chain, see below | Chain of `method:gadget` links that reaches the nodes' `toString()`, primary first |
| `marker` | choice | `all` | `all`, `needed` | Which collections get a string that makes them unequal to their siblings |
| `leaf` | choice | `none` | `none`, `string`, `bitset` | Object in every collection of the last level: a string, or a `BitSet` with all bits set |
| `size` | integer | `10000` | 1 to 100000000 | Size of the leaf in bytes; no effect with `leaf=none` |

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

The `trampoline` is a chain of `method:gadget` links separated by commas, written primary first. The first link is the required `tostring` gadget, whose reached method is the node's `toString()`. Every `tostring` gadget but `badattribute` is reached by one `equals` trigger link. Omit a gadget to use its default, so the loose `tostring` resolves to `tostring:xstring,equals:jcomponent`:

- Required `tostring` link: `tostring` or `tostring:<gadget>` (default gadget `xstring`).
- Optional `equals` trigger link: `equals` or `equals:<gadget>` (default gadget `jcomponent`), and forbidden after `tostring:badattribute`.

The chain must begin with a `tostring` link. A chain that names only a trigger (such as `equals:hashmap`), an unknown gadget, a trigger method other than `equals`, more than one trigger, or a trigger after `badattribute`, is a usage error (exit 2). `./dsdos java describe java/jdk/pufferfish` prints the grammar.

Gadgets for the `tostring` link (the class whose reached method is the node's `toString()`):

| Value | Class | Reaches `toString()` through |
|---|---|---|
| `xstring` | `com.sun.org.apache.xpath.internal.objects.XString` | `XString.equals(node)` returns `str().equals(node.toString())` |
| `xstringforfsb` | `com.sun.org.apache.xpath.internal.objects.XStringForFSB` | same `equals()` (subclass of `XString`) |
| `uidefaults` | `javax.swing.UIDefaults$TextAndMnemonicHashMap` | `get(node)` on an absent key calls `node.toString()`; hashes the node |
| `badattribute` | `javax.management.BadAttributeValueExpException` | `readObject` calling `val.toString()` directly; takes no trigger |

Gadgets for the `equals` trigger link (the class that calls the `tostring` gadget):

| Value | Class | Calls the gadget through |
|---|---|---|
| `jcomponent` | `javax.swing.JComponent` (a `JPanel`) | `ArrayTable.equals`, without hashing |
| `hashmap` | `java.util.HashMap` | two colliding maps compared by `AbstractMap.equals`; hashes the node |
| `hashtable` | `java.util.Hashtable` | two colliding maps compared by `AbstractMap.equals`; hashes the node |
| `concurrenthashmap` | `java.util.concurrent.ConcurrentHashMap` | two colliding maps compared by `AbstractMap.equals`; hashes the node |

The default node is `arraydeque` because its `hashCode()` is the identity hash code of `Object`. A trigger or `tostring` gadget that hashes the node (the maps, and the `uidefaults` gadget) runs [SerialDOS](../../docs/techniques/serialdos/java/jdk.md) first when the node's `hashCode()` is child-recursive (such as `hashset`), so `arraydeque` is used to avoid that. The `jcomponent` trigger with `xstring` or `xstringforfsb`, and `badattribute`, reach `toString()` without hashing. Rebuilding `hashset` nodes still hashes them, whatever the chain:

```bash
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param node=hashset --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

`badattribute` reaches `toString()` directly, but only on a runtime before the JDK-8019292 fix, where `BadAttributeValueExpException.val` is declared as `Object`: in testing, Java 8 and 11. On Java 17 and later `val` is a `String`, so the tool reports a usage error (exit 2) for the `tostring:badattribute` chain. Build the image with `JDK_VERSION=8` or `11` to use it.

How the generator builds the graph:

- The same way as `java/jdk/serialdos`, from the root down through the public methods of the collections. The `marker` parameter has the same meaning.
- A `Pufferfish.Terminal` (the `tostring` gadget) returns the pair of objects to compare, so that the comparison calls the node's `toString()`. `xstring` and `xstringforfsb` pair the object with the node; `uidefaults` pairs a map keyed by the node with a `UIDefaults$TextAndMnemonicHashMap`.
- `badattribute` instead sets the node into the `val` field, so that `readObject` converts it directly, and takes no trigger.
- A `Pufferfish.Trigger` (the `equals` gadget) places that pair where deserialization compares it: `jcomponent` as two client properties, the maps as the values of two colliding maps.
- With the `jcomponent` trigger, the generator writes a placeholder in place of the top node and substitutes it with `ObjectOutputStream.replaceObject`, so that serializing the `JPanel` doesn't convert the graph.

The tool's jar sets `Add-Exports` for the `java.xml` internal package so that it can construct the `XString`. It also sets `Add-Opens` for `java.xml`, `java.management`, and `java.desktop`, so that it can set the `XStringForFSB` string cache and the `val` field and construct the `TextAndMnemonicHashMap`.

## Parameters of `java/jdk/turtles`

`java/jdk/turtles` takes the following parameters:

| Parameter | Type | Default | Values | Meaning |
|---|---|---|---|---|
| `depth` | integer | `1` | 1 to 100 | Number of nodes in the cycle; `1` is a collection that refers to itself |
| `count` | integer | `0` | 0 to 10,000,000 | Length of a list before the next collection of the cycle; each level of the recursion hashes it |
| `node` | choice | `arraylist` | as for `java/jdk/serialdos` | Class of the collections in the cycle |
| `trampoline` | choice | `hashset` | as for `java/jdk/serialdos` | Class of the root, whose `readObject` hashes the first collection of the cycle |

The choices of `node` and `trampoline` are those of [`java/jdk/serialdos`](#parameters-of-javajdkserialdos), and any `node` works with any `trampoline`:

```bash
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
```

How the generator builds the cycle:

- The root receives the first collection while that collection holds nothing, and each collection receives the next one while that is empty, so that building the cycle never hashes it.
- The last collection receives the first one, which closes the cycle.
- With `count`, the first collection receives the list of `count` references to the same `Integer` before the next collection, so that a list node hashes it before it recurses. With `hashset` or `linkedhashset` nodes, the order of the two elements decides whether every level hashes the list.
- `depth` is limited to 100, because `ObjectOutputStream` writes nested collections recursively, and a cycle of 1,000 collections overflowed the stack of the generator.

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
| `src/dsdos/Turtles.java` | `java/jdk/turtles` |
| `MANIFEST.MF` | Jar manifest: main class, with `Add-Exports`/`Add-Opens` for the JDK-internal packages |
| `ci.sh` | Checks run in CI |
