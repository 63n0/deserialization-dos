---
title: Pufferfish on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/pufferfish`

This page describes how Pufferfish works with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The condition for node classes and the construction of the graph don't depend on the serializer and are described in [Pufferfish on Java](README.md).

## Realization

The payload for `jdk` is written with `java.io.ObjectOutputStream`. It consists of the graph that [Pufferfish on Java](README.md#how-to-build-the-graph) describes, and a trampoline whose objects refer to the graph. The nodes are collections whose `toString()` is child-recursive [[1]](#references). The trampoline calls the `toString()` of the root object of the graph during deserialization.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**\
  [`ObjectOutputStream`](../../../runtimes/java/jdk.md#how-deserialization-works) writes a shared reference as a back-reference, so the deserialization restores the many-to-many pattern [[2]](#references).
- **Resource-monotonic child-recursive method**\
  The `toString()` method of the [node](README.md#nodes) collections is such a method. It converts each element of the collection recursively.
- **Trampoline**\
  Classes of the standard library can be combined so that the `toString()` method of the root object is called during deserialization. The next section describes the classes.

### Trampolines

The known classes that call the `toString()` of the root object of the graph include the following.

- **`BadAttributeValueExpException`**\
  During deserialization, its `readObject` calls the `toString()` of the object in the field `val`. This works on Java 14 and earlier if no `SecurityManager` is set [[8]](#references). On Java 15 and later, `readObject` doesn't call `toString()` [[6]](#references).
- **`XString`, `XStringForFSB`** (`java.xml`)\
  `equals()` calls the `toString()` method of its argument, but not the `hashCode()` method of the argument [[3]](#references).
- **`UIDefaults$TextAndMnemonicHashMap`**\
  `get()` calls the `toString()` of a key that has no value [[7]](#references).

`BadAttributeValueExpException` forms a trampoline on its own. The others are combined with a class that compares two objects while it's deserialized. The two objects are as follows:

- **With `XString` or `XStringForFSB`**\
  An `XString` or an `XStringForFSB`, and the root object.
- **With `UIDefaults$TextAndMnemonicHashMap`**\
  An instance of this class with one entry, and a map whose only key is the root object. The `equals()` of the map passes its key, the root object, to `get()` of the instance.

The known classes that compare two objects during deserialization include the following.

- **`JComponent`** (through its subclass `JPanel`)\
  The two objects are the keys of two client properties of a `JPanel`. The `ArrayTable` that stores the properties compares fewer than eight keys by linear search, without calling their `hashCode()` [[4]](#references).
- **`HashMap`, `Hashtable`, `ConcurrentHashMap`**\
  The outer map is an instance of one of these classes, and its keys are two inner maps with the same hash code. Deserializing the outer map compares the two inner maps, and with them the two objects.

The order in which the two objects are stored decides whose `equals()` method is called, so the attacker stores them in the order that reaches the `toString()` of the root object.

The outer map compares the two inner maps only if their hash codes are equal, which the following contents ensure. Call the two objects to compare A and B. The two inner maps have the same two keys: different strings with the same hash code, such as `"yy"` and `"zZ"`. The first inner map assigns A to `"yy"` and B to `"zZ"`, and the second assigns B to `"yy"` and A to `"zZ"`. The hash code of a map is the sum of values computed from the key and the value of each entry. In each map, A and B belong to keys with equal hash codes, so the hash codes of the two maps are equal.

Comparing the inner maps compares the values that the two maps assign to the same key. For `"yy"`, for example, the first map holds A and the second holds B, so A is compared with B.

A trampoline that uses `HashMap`, `Hashtable`, `ConcurrentHashMap`, or `UIDefaults$TextAndMnemonicHashMap` calls the `hashCode()` of the root object before its `toString()`. If the `hashCode()` method of the node recurses and the graph is deep, [SerialDOS](../../serialdos/README.md) occurs before the heap runs out. So for a deep graph, combine these classes with a node whose `hashCode()` method doesn't recurse, such as `ArrayDeque` (see [Nodes](README.md#nodes)).

GadgetBuilder, a tool that generates gadget chains, also implements trampolines with these classes [[5]](#references).

### Writing the payload

The payload is written by passing the outermost object of the trampoline to `writeObject()` of an `ObjectOutputStream`. The objects of the trampoline refer to the root object of the graph.

While the payload is generated, the root object has to stay an empty collection whenever the two objects are compared. For example, a `HashMap` compares its keys when a key is added. A `JPanel` compares them when a client property is set and when the panel is serialized. If the graph is already complete at that point, the comparison converts it to a string and the generator runs out of heap. The [implementation of dsdos](../../../../tools/java/src/dsdos/Pufferfish.java) builds the trampoline around an empty collection and adds the nodes of the next level to it afterwards. A `JPanel` keeps the empty collection, because it also compares the objects while it's serialized, and only the stream receives the root object in its place.

## Reproduction

[dsdos](../../../../tools/java/README.md) can generate a payload and deserialize it in a child process. It uses `ArrayDeque` nodes, and a trampoline that combines `JComponent` and `XString`.

The following command writes the payload of a graph of width 2 and depth 40 to a file:

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
```

The following commands generate a payload and deserialize it in a child process with a heap limit of 512 MiB. The graph of width 2 completes at depth 24 and causes an `OutOfMemoryError` at depth 28. The graph of width 8 causes the error at depth 9 (see [Observed results](#observed-results)).

```bash
./dsdos java test java/jdk/pufferfish --param depth=24
./dsdos java test java/jdk/pufferfish --param depth=28
./dsdos java test java/jdk/pufferfish --param width=8 --param depth=9
```

`--param trampoline` changes the classes of the trampoline. The class after `tostring:` calls `toString()`, and the class after `equals:` compares two objects. The following command combines `UIDefaults$TextAndMnemonicHashMap` and `HashMap`:

```bash
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

`--param leaf` adds [one long string](../README.md#amplification-with-long-strings) or one `BitSet` to the graph, and `--param size` sets its size in bytes. A string has one byte per character. With either, the heap runs out at a smaller depth:

```bash
./dsdos java test java/jdk/pufferfish --param leaf=string --param size=10000 --param depth=14
./dsdos java test java/jdk/pufferfish --param leaf=bitset --param size=1024 --param depth=12
```

[dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) lists the available classes and the other options.

## Impact

Converting a wide and deep graph to a string exhausts the heap and causes a `java.lang.OutOfMemoryError`. All threads of the JVM share the heap, so the error can also occur on threads that have nothing to do with the deserialization, and interrupt their work (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)).

Even if the graph doesn't exhaust the heap, the thread that deserializes occupies one CPU core and part of the heap while it builds the string. The length of the string is proportional to $w^d$ for width $w$ and depth $d$, so each level added to the graph multiplies the required heap and the CPU time by about $w$.

### Observed results

Unless another version is named, the results are from OpenJDK 21.0.13.1 (Temurin). `dsdos test` ran in a container limited to two CPUs (Intel Xeon @ 2.70 GHz) and 2 GiB of memory, with a heap limit of 512 MiB and the G1 garbage collector. The depth at which the heap runs out can vary, for example with the garbage collector. Unless stated otherwise, the graph has width 2 and `ArrayDeque` nodes, and the trampoline combines `JComponent` and `XString`. Times are measured around `readObject`. "Peak memory" is the peak resident set size of the deserializing process.

**Depth of the graph**

The following table shows the median of three runs at each depth. The conversion completed up to depth 24, and the heap ran out at depths 26 and 28.

| depth | payload (bytes) | outcome | time (ms) | peak memory (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | completed | 270 | 209 |
| 22 | 3,832 | completed | 623 | 384 |
| 24 | 3,912 | completed | 2,498 | 571 |
| 26 | 3,992 | `OutOfMemoryError` | 4,919 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,330 | 571 |

A graph of width 8 and depth 9, with a payload of 6,390 bytes, caused an `OutOfMemoryError` after 2,090 ms, with a peak memory of 566 MiB.

The peak memory exceeds 512 MiB because it covers the whole process, while `-Xmx` limits only the heap.

**Long strings and `BitSet`**

The longer the string of the object that the bottom level refers to, the shallower the graph that exhausted the heap. The following table shows the smallest depth at which the heap ran out when every node of the bottom level referred to [one long string](../README.md#amplification-with-long-strings) or to one `java.util.BitSet`. In each row, a graph that was one level shallower completed. The times are measured until the `OutOfMemoryError`, and are medians of three runs.

| object that the bottom level refers to | smallest depth | payload (bytes) | time (ms) |
|---|---:|---:|---:|
| none | 25 | 3,952 | 4,278 |
| string of 1,000 characters | 18 | 4,680 | 2,450 |
| string of 10,000 characters | 14 | 13,520 | 1,113 |
| string of 100,000 characters | 11 | 103,406 | 1,319 |
| string of 1,000,000 characters | 8 | 1,003,286 | 1,499 |
| `BitSet` of 1,024 bytes | 12 | 4,530 | 1,549 |
| `BitSet` of 8,192 bytes | 9 | 11,578 | 1,727 |

A `BitSet` can exhaust the heap with both a smaller payload and a shallower graph than a string. For example, the `BitSet` of 1,024 bytes needed depth 12 and a payload of 4,530 bytes. The string of 10,000 characters needed depth 14 and a payload of 13,520 bytes. The `toString()` method of `BitSet` lists the index of every bit that is set [[9]](#references). In these tests all bits were set, so the `BitSet` of 1,024 bytes was converted to a string of 48,042 characters.

**Heap use over time**

The following figure shows the heap use while graphs of depths 22, 24, and 26 were deserialized. In these runs, separate from the measurements at different depths, the JVM option `-Xlog:gc` recorded the heap in use after each garbage collection.

![Heap use from the start to the end of the deserialization. Depths 22 and 24 complete, and depth 26 reaches the limit of 512 MiB and ends with an OutOfMemoryError](heap-usage.svg)

The heap use went up and down, but kept growing with the string. At depth 26, it reached the limit about 4.8 seconds after the JVM started. During that time, more than 256 MiB of heap was in use for a total of about 2.7 seconds.

**Combinations of node and trampoline**

The following table compares the effect of the node's `hashCode()` method with graphs of depth 34. Runs that didn't finish within 60 seconds were stopped.

| node | class that compares two objects | outcome | time (s) | peak memory (MiB) |
|---|---|---|---:|---:|
| `ArrayDeque` | `JComponent` | `OutOfMemoryError` | 5.5 | 572 |
| `ArrayDeque` | `HashMap` | `OutOfMemoryError` | 4.5 | 573 |
| `ArrayList` | `JComponent` | `OutOfMemoryError` | 5.1 | 571 |
| `ArrayList` | `HashMap` | stopped | 60 | 41 |
| `HashSet` | `JComponent` | stopped | 60 | 56 |
| `HashSet` | `HashMap` | stopped | 60 | 51 |

In the three combinations that were stopped, the hash code computation didn't finish within 60 seconds, and the peak memory was 41 to 56 MiB. The hash codes of the `ArrayList` nodes are computed by the trampoline with `HashMap`, and those of the `HashSet` nodes by the rebuilding of the `HashSet`.

**Java versions**

The following table shows the results for a graph of depth 28 with two trampolines on different versions of Java (Temurin). For the trampoline with `BadAttributeValueExpException`, every version deserialized the same payload, generated on Java 11.

| version | `JComponent` and `XString` | `BadAttributeValueExpException` |
|---|---|---|
| 8u514 | `OutOfMemoryError` (2.0 s) | `OutOfMemoryError` (2.0 s) |
| 11.0.33.1 | `OutOfMemoryError` (2.4 s) | `OutOfMemoryError` (2.1 s) |
| 17.0.21.1 | `OutOfMemoryError` (2.1 s) | completed (0.03 s) |
| 21.0.13.1 | `OutOfMemoryError` (5.0 s) | completed (0.04 s) |
| 25.0.5.1 | `OutOfMemoryError` (4.1 s) | completed (0.03 s) |

The trampoline with `BadAttributeValueExpException` didn't work on the tested versions from Java 17 on. The deserialization completes, because the `serialVersionUID` of the class hasn't changed, but the corrected `readObject` doesn't call the `toString()` of the root object, so the heap doesn't run out [[6]](#references).

## Mitigation

This section details the measures that concern the serializer `jdk`.

The most reliable measure is [not deserializing untrusted data](#not-deserializing-untrusted-data). The following table shows how the other measures apply to `jdk`:

| Measure of the technique | Where it applies | With `jdk` |
|---|---|---|
| Limiting the memory use | runtime | set a limit with `-Xmx`, which reduces the effect on other processes |
| Isolating the deserialization in a separate process | runtime | keeps the effect of running out of heap on the worker side |
| Restricting the classes | serializer | reject every node class, or keep a trampoline from being formed |
| Limiting the size of the graph | serializer | limit depth, references, bytes, and arrays; a graph within the limits can still exhaust the heap |
| Avoiding child-recursive methods | application classes | apply to the application's own classes after rejecting every other class that serves as a node |
| Rejecting shared references | serializer | not available |

### Not deserializing untrusted data

To prevent Pufferfish, don't deserialize untrusted data with `ObjectInputStream`. Receive it in a format that doesn't restore objects of arbitrary classes, such as JSON.

### Limiting the memory use

Set a limit on the heap size with the `-Xmx` option (see [Limiting the memory use](README.md#limiting-the-memory-use)). An `OutOfMemoryError` occurs when the heap reaches the limit, but other processes keep their memory. In the [measurements](#observed-results) with a limit of 512 MiB, graphs of depth 25 and 28 caused the error. All threads of the JVM share the heap, so to protect the other threads of the process, isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

When a process separate from the application, called a *worker*, deserializes the data first, the effect of running out of heap stays on the worker side, on any version of Java and regardless of which classes can be deserialized. Set the `-Xmx` option and a timeout for the JVM on the worker side, and deserialize on the application side only the data that the worker side deserialized within the limits (see [Isolating the deserialization in a separate process](README.md#isolating-the-deserialization-in-a-separate-process)).

### Restricting the classes

Set an allowlist of classes with [`ObjectInputFilter`](../../../runtimes/java/jdk.md#type-validation). Pufferfish doesn't work if the allowlist leaves out every class that serves as a node, or if the classes it allows can't form a trampoline.

A class serves as a node if its `toString()` method recursively converts several objects of the same class, referred to directly or through other classes, and concatenates the results. This applies to most collections of `java.util`, including `HashSet`.

The known trampolines listed in [Trampolines](#trampolines) don't work if every one of the following classes, which call the `toString()` of the root object, is rejected:

- `javax.management.BadAttributeValueExpException` (Java 14 and earlier)
- `com.sun.org.apache.xpath.internal.objects.XString`
- `com.sun.org.apache.xpath.internal.objects.XStringForFSB`
- `javax.swing.UIDefaults$TextAndMnemonicHashMap`

A denylist of these classes may not cover every class that can form a trampoline. The attacker may be able to combine other classes of the application or its libraries to call `toString()`. So use an allowlist, and make sure that the classes it allows don't provide both a node and a trampoline.

> **Note:** Rejecting the trampoline classes doesn't prevent [SerialDOS](../../serialdos/java/jdk.md#restricting-the-classes), which uses `hashCode()`.

### Limiting the size of the graph

Limit the depth of the graph with `maxdepth` of the filter, and the number of internal references (objects and back-references) with `maxrefs` (see [Complexity limits](../../../runtimes/java/jdk.md#complexity-limits)). Set both as low as legitimate data allows. The depth that the filter counts also includes, for example, the objects of the trampoline. So the deepest graph that the filter accepts is a few levels shallower than `maxdepth`.

`maxdepth` alone doesn't keep the heap from running out. An attacker can make the graph wider instead of deeper: in the tests with a heap limit of 512 MiB, the heap ran out at depth 25 with width 2, and at depth 9 with width 8. A wider graph exhausts the heap at a smaller depth but needs more references, so also set `maxrefs`.

The `toString()` method of a collection repeats [a long string](../README.md#amplification-with-long-strings) once per path, so an attacker who adds one can exhaust the heap within the limits of `maxdepth` and `maxrefs`. Also limit the number of bytes in the stream with `maxbytes`, which restricts the length of such a string. If `maxbytes` is too high, the filter still accepts a payload with a long string. In the tests, the filter `maxdepth=17;maxrefs=200;maxbytes=16384` accepted a graph of width 2 and depth 14 with a string of 10,000 characters, and the string conversion exhausted a heap of 512 MiB. The filter counts a depth of 17 for this graph, because the count also includes the trampoline, the root object, and the string. With `maxbytes=8192` instead, the filter rejected the payload.

Limit the length of arrays with `maxarray` as well, because a graph with a `BitSet` needs fewer bytes than one with a long string. In the tests, the filter `maxdepth=17;maxrefs=200;maxbytes=8192` accepted a graph of width 2 and depth 12 with a `BitSet` of 1,024 bytes, and the string conversion exhausted a heap of 512 MiB. The stream contains the bits of a `BitSet` as an array of `long` values, here with a length of 128. With `;maxarray=100` added, the filter rejected the payload. `maxarray` doesn't apply to strings, so it doesn't replace `maxbytes`.

`maxbytes` and `maxarray` alone don't prevent Pufferfish. Without a long string or a `BitSet`, a graph of width 2 and depth 25 has a payload of only 3,952 bytes, which the filter `maxbytes=8192;maxarray=100` accepted in a test. The string conversion then exhausted a heap of 512 MiB. So set them together with `maxdepth` and `maxrefs`.

Even with all four limits, an attacker can fit the graph to them. In the tests, the filter `maxdepth=17;maxrefs=200;maxbytes=8192;maxarray=100` accepted a graph of width 2 and depth 13 with a `BitSet` of 800 bytes (a payload of 4,346 bytes), and the string conversion exhausted a heap of 512 MiB. With [a cycle](../README.md#amplification-with-a-cycle), an even smaller graph can sometimes exhaust the heap (see [an example in Java](../../turtles/java/README.md#amplification)). So limiting the size of the graph doesn't reliably prevent Pufferfish. [Restrict the classes](#restricting-the-classes) or [isolate the deserialization in a separate process](#isolating-the-deserialization-in-a-separate-process) as well.

### Avoiding child-recursive methods

Two steps together prevent Pufferfish: rejecting the standard collections and every other library class that can serve as a node, and avoiding child-recursive methods in the application's own classes. For the details, see [Avoiding child-recursive methods](README.md#avoiding-child-recursive-methods) in Pufferfish on Java.

### Measures that jdk doesn't offer

`jdk` has no setting to [reject shared references](../README.md#measures-shared-with-serialdos). `ObjectInputStream` always restores them (see also [SerialDOS on Java with jdk](../../serialdos/java/jdk.md#measures-that-jdk-doesnt-offer)).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK 15): <https://github.com/openjdk/jdk/blob/jdk-15-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
8. `javax.management.BadAttributeValueExpException` source (OpenJDK 14): <https://github.com/openjdk/jdk/blob/jdk-14-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
9. `java.util.BitSet` source (OpenJDK), `toString()`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/BitSet.java>
