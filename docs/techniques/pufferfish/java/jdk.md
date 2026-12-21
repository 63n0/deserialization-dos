---
title: Pufferfish on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/pufferfish`

This page realizes Pufferfish with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The node classes and the construction of the graph depend only on the runtime and are described in [Pufferfish on Java](README.md).

## Realization

With `jdk`, the payload is the graph of [Pufferfish on Java](README.md#building-the-graph) written with `java.io.ObjectOutputStream`. The node is a collection whose `toString()` is child-recursive, and the root is a trampoline that reaches that `toString()` while `ObjectInputStream` rebuilds it.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**: [`ObjectOutputStream`](../../../runtimes/java/jdk.md#how-deserialization-works) writes each collection once and refers back to it afterwards.
- **Resource-monotonic child-recursive method**: the `toString()` of the [node class](README.md#nodes).
- **Trampoline**: a method that `ObjectInputStream` calls while rebuilding an object and that reaches the node's `toString()`, directly or through an equality test.

### Trampolines

A payload reaches the top node's `toString()` through a chain of classes. One class reaches `toString()` on the node; unless it reaches it on its own, a second class, whose deserialization compares two objects, calls the first. `BadAttributeValueExpException` reaches the node's `toString()` directly from its own `readObject`; the other classes reach it through an equality test that a comparing class triggers. Which classes the payload combines decides whether the computation of [SerialDOS](../../serialdos/README.md) runs first (see [Choosing the trampoline](../README.md#choosing-the-trampoline)). A `JComponent` and `BadAttributeValueExpException` never hash the node, while a colliding pair of maps hashes it, as does a lookup in `UIDefaults$TextAndMnemonicHashMap`. dsdos builds these chains of classes; [Reproduction](#reproduction) gives its commands. The classes follow the GadgetBuilder catalog of toString and equality trampolines [[5]](#references).

The following classes reach the node's `toString()`: three compare it against another object, and `BadAttributeValueExpException` converts it directly.

**`BadAttributeValueExpException`** converts the node directly, with no comparing class. Its `readObject` calls `val.toString()` on a non-string `val` when no security manager is set, which reaches the top node's `toString()` without an equality test and without hashing the node, so any node works. JDK-8019292 replaced that call with a string built from the identity hash code, so it reaches `toString()` only before the change: in tests on Java 8 and 11, but not on Java 17 and later, where `val` is declared as a `String` [[6]](#references). dsdos builds the payload only where the runtime still declares `val` as `Object`, and reports a usage error otherwise.

**`XString`** of the `java.xml` module (`com.sun.org.apache.xpath.internal.objects.XString`) compares with `XString.equals(Object)`, which returns `str().equals(obj.toString())` and so calls the other object's `toString()` [[3]](#references).

**`XStringForFSB`**, a subclass of `XString` in the same package, has the same `equals()` [[3]](#references). It has no constructor that takes a string, so dsdos allocates it without a constructor and sets its string-cache field directly.

**`UIDefaults$TextAndMnemonicHashMap`** is a map whose `get(Object)` calls `key.toString()` on a key it doesn't hold [[7]](#references). The payload makes the top node a key in a plain `HashMap` and compares that map with this one, so the lookup reaches the node's `toString()`. The lookup hashes the node, and an `ArrayDeque` node avoids SerialDOS as under a colliding pair of maps.

The classes that compare two objects call one of the preceding classes during deserialization by comparing a pair of objects with `equals()`. A comparing class is needed for every class but `BadAttributeValueExpException`.

**`JComponent`** stores its client properties in a `javax.swing.ArrayTable`. Its `writeObject` and `readObject` put each key-value pair into the table, and `ArrayTable`, while it holds fewer than eight keys, compares a new key with the keys already present by `equals()` alone, without hashing them [[4]](#references). A `JPanel` thus compares its two client properties with `equals()` during deserialization, and the table computes no hash code. Any node works, except that `UIDefaults$TextAndMnemonicHashMap` hashes the node in its own lookup.

**`HashMap`, `Hashtable`, and `ConcurrentHashMap`** each hold two inner `HashMap` instances whose hash codes collide, so that rebuilding the outer map compares them with `AbstractMap.equals`. Rebuilding the outer map first hashes the two inner maps, and their hash codes include the hash code of the top node, so a node whose `hashCode()` is child-recursive runs SerialDOS first. With an `ArrayDeque` node, whose `hashCode()` is the identity hash code of `Object`, hashing the top node is a single identity hash code and only the string conversion visits the graph.

### Writing the payload

The graph from [Pufferfish on Java](README.md#building-the-graph) is written with `new ObjectOutputStream(out).writeObject(root)`, where `root` is the head of the chain. Where a `JComponent` triggers the comparison, the payload is written so that the serialization of the panel itself doesn't convert the graph. `ArrayTable.writeArrayTable` looks up each value with `get()`, which calls the same `equals()`, so the generator writes a placeholder in place of the top node and substitutes the top node through `ObjectOutputStream.replaceObject`. The written stream holds the full graph; only the writing avoids the conversion.

## Reproduction

dsdos generates the payload and tests it in a child process. The following commands generate a payload and test the loose default chain, a wider graph, the hash-based trigger with the `ArrayDeque` node that bypasses SerialDOS, and the `xstringforfsb` and `uidefaults` gadgets:

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

The parameters are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish): `node`, `trampoline`, `width`, `depth`, and `marker` choose the parts of the graph. `./dsdos java describe java/jdk/pufferfish` prints the grammar of the chain. The `tostring:badattribute` chain needs an image built with `JDK_VERSION=8` or `11`; on a later version it's a usage error. Other JDK versions can be tested by building the image with another `JDK_VERSION`.

## Impact

Deserializing the payload builds a string whose size grows as $w^n$ for width $w$ and depth $n$, and holds it in the heap at once. The thread uses a full CPU core while it builds the string, and once the string exceeds the free heap the deserialization ends with `java.lang.OutOfMemoryError`. For width 2, the result is about $8 \cdot 2^n$ characters: in a test on Java 21, the string of an `ArrayDeque` graph of depth 20 had 8,388,601 characters.

### Observed results

All results are from `test` on OpenJDK 21.0.13 (Temurin), in a container limited to one CPU (Intel Xeon @ 2.30 GHz) and 2 GiB of memory, with the default heap limit of `test`, 512 MiB. Times are measured around `readObject`. "Peak memory" is the peak resident set size of the deserializing process.

The default chain, a `JComponent` reaching an `XString`, with `ArrayDeque` nodes and width 2:

| depth | payload (bytes) | outcome | time (ms) | peak memory (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | completed | 281 | 176 |
| 22 | 3,832 | completed | 709 | 392 |
| 24 | 3,912 | completed | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

Each level doubles the result, so the memory doubles with it until the allocation fails: depth 24 completed with a peak of 570 MiB, and depth 26 ran out of heap. The 512 MiB limit is on the heap (`-Xmx`), not on the resident set, which reaches 570 MiB at depth 24; a process capped at 512 MiB of total memory is terminated one level earlier. The payload grows by about 80 bytes per level.

The comparing classes, each reaching an `XString`, with `ArrayDeque` nodes and width 2, at depth 28 (all 512 MiB heap):

| comparing class | outcome | time (ms) |
|---|---|---:|
| `JComponent` | `OutOfMemoryError` | 5,240 |
| `HashMap` | `OutOfMemoryError` | 4,842 |
| `Hashtable` | `OutOfMemoryError` | 4,465 |
| `ConcurrentHashMap` | `OutOfMemoryError` | 4,867 |

The three classes that reach `toString()` by comparison, each triggered by a `JComponent`, with the same graph:

| class | outcome | time (ms) |
|---|---|---:|
| `XString` | `OutOfMemoryError` | 5,240 |
| `XStringForFSB` | `OutOfMemoryError` | 3,999 |
| `UIDefaults$TextAndMnemonicHashMap` | `OutOfMemoryError` | 3,955 |

With a node whose `hashCode()` is child-recursive, a colliding pair of maps runs [SerialDOS](../../serialdos/java/jdk.md) first. With `HashSet` nodes and a `HashMap`, depth 30 spent the time hashing: it reached `OutOfMemoryError` after 85 seconds, and depth 34 didn't finish hashing within 120 seconds. With `ArrayDeque` nodes, the same `HashMap` reached `OutOfMemoryError` in 4.8 seconds at depth 30, because the top node's hash code is a single identity hash code. A `JComponent` computes no hash code, so `HashSet` nodes exhaust the heap there as well, after converting the graph.

Java 8u462, 11.0.28, 17.0.16, and 25.0.1 also ended in `OutOfMemoryError` at depth 28 with the `ArrayDeque` node, for both a `JComponent` and a `ConcurrentHashMap`. Java 8, 11, and 17 took 2.1 to 2.4 seconds, and Java 25 took 4.6 to 4.7 seconds.

`BadAttributeValueExpException` reaches `toString()` directly, so it exhausts the heap with any node. The same depth-28 `ArrayDeque` graph reached `OutOfMemoryError` in 2.4 seconds on Java 8 and 2.7 seconds on Java 11. On Java 17 and later, where `BadAttributeValueExpException.val` is a `String`, dsdos reports a usage error for that chain instead.

## Mitigation

With `jdk`, two measures bound the memory against every payload: a heap limit, which makes the allocation fail, and a separate process, which also bounds the time and isolates the heap of the application. A class allowlist and the graph limits of a filter narrow the payloads that pass. The remaining measures are those of [SerialDOS](../../serialdos/java/jdk.md#mitigation) applied to string conversion.

### Not deserializing untrusted data

Not using `ObjectInputStream` on untrusted input is the only measure, besides a separate process, that doesn't depend on the shape of the payload. The other measures below each leave some payload through.

### Limiting the memory

A heap limit (`-Xmx`) makes the string conversion fail with `OutOfMemoryError` once the result exceeds the free heap, and the partial result becomes collectable, so the JVM continues (see [Limiting the memory](README.md#limiting-the-memory)). In the measurements, a 512 MiB heap stopped every payload, at the cost of failing the request that carried it. The failure isn't confined to the deserializing thread, so a separate process with its own heap is what isolates the application.

### Limiting the time and memory in a separate process

Deserializing in a separate process that is terminated at a time and memory limit bounds both resources of every payload, on every Java version, whatever classes the filter admits. This is the measure that [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes, with a memory limit added. `dsdos test` does this: it deserializes in a child JVM with its own `-Xmx` and a wall-clock timeout, which is why the measured payloads fail with `OutOfMemoryError` instead of taking the memory of the tool.

### Restricting the classes

A class allowlist with [`ObjectInputFilter`](../../../runtimes/java/jdk.md#type-validation) stops the payload only if it admits no pair of a node and a trampoline, as for [SerialDOS](../../serialdos/java/jdk.md#restricting-the-classes). For Pufferfish the trampoline classes are those of one of the preceding chains:

- `javax.management.BadAttributeValueExpException` on its own;
- A string-converting class (`com.sun.org.apache.xpath.internal.objects.XString`, `XStringForFSB`, or `javax.swing.UIDefaults$TextAndMnemonicHashMap`) with a comparing class (`javax.swing.JComponent` through `javax.swing.ArrayTable`, or a hash-based map).

An allowlist that admits one such chain and a node with a content-based `toString()` admits the payload. Blocking one chain, for example by not admitting `XString`, doesn't stop the technique, because another chain to `toString()`, through a different class from the application or a library on the class path, can replace it. As with SerialDOS, the allowlist stops the technique only when it admits no node whose string conversion depends on its contents, or no trampoline that reaches string conversion.

### Limiting the size of the graph

The filter limits `maxdepth`, `maxrefs`, and `maxbytes` (see [Complexity limits](../../../runtimes/java/jdk.md#complexity-limits)). Against Pufferfish the limits bound the result through the depth and the number of references. The limits that keep the result within the heap are lower than for [SerialDOS](../../serialdos/java/jdk.md#limiting-the-size-of-the-graph), because the heap fills at a shallower depth than the one that keeps the CPU busy. In the measurements a depth in the twenties already exhausted a 512 MiB heap, so a `maxdepth` low enough to bound the memory rejects any stream nested more than about twenty levels deep. A size limit (`maxbytes`) isn't effective, because the payload is a few kilobytes while the result is hundreds of megabytes.

### Limiting the time

A time limit that only interrupts the deserializing thread doesn't bound the memory. The result can fill the heap before the limit fires, and the thread can't be stopped from outside in any case (see [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time)). Only a separate process bounds both the time and the memory.

### Measures that jdk doesn't offer

Two measures of the technique can't be applied with `jdk`, for the reasons given for [SerialDOS](../../serialdos/java/jdk.md#measures-that-jdk-doesnt-offer).

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)** isn't possible with a filter: `ObjectInputStream` always preserves shared references.

**[Counting the paths](../README.md#measures-shared-with-serialdos)** isn't possible either: the filter receives one object at a time, not the whole graph.

### Measures that depend on the runtime

Two measures concern the classes of the runtime rather than `jdk`, and are discussed in [Pufferfish on Java](README.md#mitigation).

**[Avoiding child-recursive methods](README.md#avoiding-child-recursive-methods)** keeps the application's own classes from serving as nodes, by leaving the collections they hold out of `toString()`. It can't be applied to the standard collections.

**[Limiting the memory](README.md#limiting-the-memory)** and the separate process concern the runtime and are summarized in the preceding subsections.

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
