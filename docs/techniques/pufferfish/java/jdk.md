---
title: Pufferfish on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/pufferfish`

This page realizes Pufferfish with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The node classes and the construction of the graph depend only on the runtime and are described in [Pufferfish on Java](README.md).

## Realization

The payload for `jdk` is a trampoline whose objects refer to the graph of [Pufferfish on Java](README.md#building-the-graph), written with `java.io.ObjectOutputStream`. The nodes are collections whose `toString()` is child-recursive. The trampoline calls the `toString()` of the root object of the graph during deserialization.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**\
  [`ObjectOutputStream`](../../../runtimes/java/jdk.md#how-deserialization-works) writes each collection once and refers back to it afterwards.
- **Resource-monotonic child-recursive method**\
  the `toString()` of the [node class](README.md#nodes).
- **Trampoline**\
  a gadget chain from the start of the deserialization to the call of the node's `toString()`.

### Trampolines

There are two kinds of trampolines. The one that uses `BadAttributeValueExpException` works on Java 11 and earlier, but not on Java 17 and later. The ones that use `equals()` also work on Java 17 and later.

A trampoline that uses `equals()` combines two classes: one that compares two objects while it's deserialized, and one that calls the node's `toString()` when it's compared.

Some of the classes also call the node's `hashCode()` before `toString()`. If that `hashCode()` visits every path, CPU time is consumed for a long time before the heap runs out (see [Combinations where the effect of SerialDOS comes first](../README.md#combinations-where-the-effect-of-serialdos-comes-first)). So combine a trampoline that calls `hashCode()` with a node whose `hashCode()` doesn't visit its elements or fields.

The classes that compare two objects are:

- **`JComponent`** (a `JPanel`)\
  A `JPanel` stores its client properties in an `ArrayTable`, which compares the keys of the two properties while the panel is deserialized. It doesn't call the `hashCode()` of the keys [[4]](#references).
- **`HashMap`, `Hashtable`, `ConcurrentHashMap`**\
  Its keys are two maps with the same hash code, and those maps hold the node as a value. During deserialization, `AbstractMap.equals` compares the keys, and so the node too. Before that, computing the hash codes of the keys calls the node's `hashCode()`.

The classes that call the node's `toString()` when they're compared are:

- **`XString`, `XStringForFSB`** (`java.xml`)\
  Their `equals()` calls the `toString()` of the object that they're compared with, and compares the returned string with their own. It doesn't call the `hashCode()` of the object [[3]](#references).
- **`UIDefaults$TextAndMnemonicHashMap`**\
  When it's compared with a map that holds the node as a key, `AbstractMap.equals` passes the node to its `get()`. It doesn't hold that key, so `get()` calls the key's `hashCode()` and then its `toString()` [[7]](#references).

The default node is an `ArrayDeque`. It inherits `hashCode()` from `Object`, and that method doesn't visit the elements. A `HashSet` does visit them: it calls the `hashCode()` of its elements while it's deserialized, so CPU time is consumed first with every trampoline.

The trampoline that uses `BadAttributeValueExpException` doesn't need `equals()`: `readObject` calls the node's `toString()`. On Java 11 and earlier, it doesn't work if a `SecurityManager` is set. On Java 17 and later, `readObject` doesn't call `toString()` [[6]](#references). Java 12 to 16 weren't tested.

GadgetBuilder, a tool that generates gadget chains, includes these classes too [[5]](#references).

### Writing the payload

The payload is written by passing the first object of the trampoline to `writeObject()` of an `ObjectOutputStream`. The objects of the trampoline refer to the root object of the graph.

But a `JPanel` also compares the two keys when it's serialized. Serializing a `JPanel` that holds the graph would call `toString()` while the payload is generated, and exhaust the heap of the generator. So dsdos serializes a `JPanel` that holds an empty collection, and uses `replaceObject()` of `ObjectOutputStream` to write the root object of the graph in place of the empty collection.

## Reproduction

dsdos generates the payload and tests it in a child process. The first command writes a payload to a file. The next two test the default trampoline and a wider graph. The others test, in order, trampolines that use `HashMap`, `XStringForFSB`, and `UIDefaults$TextAndMnemonicHashMap`:

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

The parameters are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish): `node` chooses the node class, `trampoline` the classes on the way from the deserialization to `toString()`, `width` and `depth` the shape of the graph, and `marker` which nodes get a marker. `./dsdos java describe java/jdk/pufferfish` prints the grammar of `trampoline`. The `tostring:badattribute` trampoline needs a container image of dsdos built with `JDK_VERSION=8` or `11`; on Java 17 and later it's a parameter error. Other JDK versions can be tested by building the image with another `JDK_VERSION`.

## Impact

The thread that deserializes builds, in the heap, a string whose length grows in proportion to $w^n$ for width $w$ and depth $n$. It uses a full CPU core while it builds the string. Once the string needs more memory than the heap has left, the deserialization ends with `java.lang.OutOfMemoryError`. By default, dsdos adds markers even to `ArrayDeque` nodes, which don't need them. For width 2 with the default markers, the string has about $8 \cdot 2^n$ characters. In a test on Java 21, the string of an `ArrayDeque` graph of depth 20 had 8,388,601 characters.

### Observed results

All results are from `test` on OpenJDK 21.0.13 (Temurin), in a container limited to one CPU (Intel Xeon @ 2.30 GHz) and 2 GiB of memory, with the default heap limit of `test`, 512 MiB. Times are measured around `readObject`. "Peak memory" is the peak resident set size of the deserializing process.

The default trampoline, which combines `JComponent` and `XString`, with `ArrayDeque` nodes and width 2:

| depth | payload (bytes) | outcome | time (ms) | peak memory (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | completed | 281 | 176 |
| 22 | 3,832 | completed | 709 | 392 |
| 24 | 3,912 | completed | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

Each level roughly doubles the length of the string. The peak memory rose from 176 MiB at depth 20 to 570 MiB at depth 24, and depth 26 ran out of heap. The peak exceeds 512 MiB because `-Xmx` limits only the heap, not the whole resident memory of the process. The payload grows by about 40 bytes per level.

The classes that compare two objects, each combined with `XString`, `ArrayDeque` nodes and width 2, at depth 28 (all 512 MiB heap):

| comparing class | outcome | time (ms) |
|---|---|---:|
| `JComponent` | `OutOfMemoryError` | 5,240 |
| `HashMap` | `OutOfMemoryError` | 4,842 |
| `Hashtable` | `OutOfMemoryError` | 4,465 |
| `ConcurrentHashMap` | `OutOfMemoryError` | 4,867 |

The classes that call `toString()`, each combined with `JComponent`, with the same graph:

| class | outcome | time (ms) |
|---|---|---:|
| `XString` | `OutOfMemoryError` | 5,240 |
| `XStringForFSB` | `OutOfMemoryError` | 3,999 |
| `UIDefaults$TextAndMnemonicHashMap` | `OutOfMemoryError` | 3,955 |

If the trampoline or the rebuilding of the node calls a `hashCode()` that visits every path, much CPU time is consumed before the string conversion starts. `HashSet` nodes with `HashMap` took 85 seconds to reach `OutOfMemoryError` at depth 30. At depth 34, the hash code computation didn't finish within 120 seconds. With the same `HashMap`, `ArrayDeque` nodes took 4.8 seconds to reach `OutOfMemoryError` at depth 30, because the `hashCode()` of an `ArrayDeque` doesn't visit the elements. `JComponent` doesn't call `hashCode()`, but a `HashSet` calls it while it's deserialized. So `HashSet` nodes with `JComponent` also spent time on hash code computation before they reached `OutOfMemoryError` at depths 28 and 30 on Java 21.

Java 8u462, 11.0.28, 17.0.16, and 25.0.1 also ended in `OutOfMemoryError` at depth 28 with the `ArrayDeque` node, for both a `JComponent` and a `ConcurrentHashMap`. Java 8, 11, and 17 took 2.1 to 2.4 seconds, and Java 25 took 4.6 to 4.7 seconds.

The trampoline that uses `BadAttributeValueExpException` works on Java 11 and earlier. An `ArrayDeque` graph of depth 28 reached `OutOfMemoryError` in 2.4 seconds on Java 8 and in 2.7 seconds on Java 11.

## Mitigation

With `jdk`, not deserializing untrusted data is the most reliable measure. Where untrusted data must be deserialized, isolate the deserialization in a separate process and limit the memory use. Also use an allowlist of classes and limits on the size of the graph.

### Not deserializing untrusted data

To prevent Pufferfish, don't deserialize untrusted data with `ObjectInputStream`. Receive it in a format that doesn't restore objects of arbitrary classes, such as JSON.

### Limiting the memory use

Set a limit on the heap size with the `-Xmx` option (see [Limiting the memory use](README.md#limiting-the-memory-use)). In the measurements with a limit of 512 MiB, deserializing the payloads of depth 26 and 28 caused an `OutOfMemoryError`. But the `OutOfMemoryError` can also occur on threads other than the one that deserializes, so also isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

Start a dedicated JVM for the deserialization, and set the `-Xmx` option and a timeout for it (see [Isolating the deserialization in a separate process](README.md#isolating-the-deserialization-in-a-separate-process)). This is effective whichever classes can be deserialized, on any version of Java. `dsdos test` also deserializes in a dedicated JVM, with the `-Xmx` option and a timeout.

### Restricting the classes

Set an allowlist of classes with [`ObjectInputFilter`](../../../runtimes/java/jdk.md#type-validation). Pufferfish doesn't work if the allowlist leaves out every class that serves as a node, or every class that forms a trampoline.

A class serves as a node if its `toString()` concatenates the converted values of its elements or fields. Most collections of `java.util` do. One of the following forms a trampoline:

- `BadAttributeValueExpException` (except on Java 17 and later)
- A class that compares two objects, combined with a class that calls the node's `toString()` when it's compared (see [Trampolines](#trampolines))

Rejecting only some classes, such as `XString`, doesn't prevent Pufferfish. The attacker may be able to combine other classes of the application or its libraries to call `toString()`.

### Limiting the size of the graph

Limit the depth and the number of references of the graph with `maxdepth` and `maxrefs` of the filter (see [Complexity limits](../../../runtimes/java/jdk.md#complexity-limits)). In the measurements with a heap limit of 512 MiB, a graph of width 2 completed at depth 24 and ran out of heap at depth 26. Set `maxdepth` well below 24, to a value that doesn't reject the nesting of legitimate data. A wider graph exhausts the heap at a smaller depth, so also set `maxrefs`.

`maxbytes` isn't effective against Pufferfish, because deserializing only about 4 KB of data exhausts a heap of 512 MiB.

### Limiting the time

A timeout inside the JVM isn't effective against Pufferfish. Interrupting the thread doesn't stop the string conversion, so it keeps consuming memory. From Java 20 on, `Thread.stop()` can't stop the thread either (see [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time)).

### Measures that jdk doesn't offer

The following two measures can't be used with `jdk`. [SerialDOS in jdk for Java](../../serialdos/java/jdk.md#measures-that-jdk-doesnt-offer) describes the reasons.

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)**\
`ObjectInputStream` always restores shared references. A filter is also called for back references, but it can't distinguish them from back references to class descriptors.

**[Counting the paths](../README.md#measures-shared-with-serialdos)**\
A filter checks one object at a time, so it can't count the paths of the whole graph.

### Measures that depend on the runtime

[Avoiding child-recursive methods](README.md#avoiding-child-recursive-methods) in the classes of the application doesn't depend on the serializer, so [Pufferfish on Java](README.md#mitigation) describes it.

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
