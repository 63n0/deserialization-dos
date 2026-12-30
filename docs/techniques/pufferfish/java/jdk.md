---
title: Pufferfish on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/pufferfish`

This page describes how Pufferfish works with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The node classes and the construction of the graph depend only on the runtime and are described in [Pufferfish on Java](README.md).

## Realization

The payload for `jdk` is written with `java.io.ObjectOutputStream`. It consists of the graph that [Pufferfish on Java](README.md#how-to-build-the-graph) describes, and a trampoline whose objects refer to the graph. The nodes are collections whose `toString()` is child-recursive [[1]](#references). The trampoline calls the `toString()` of the root object of the graph during deserialization.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**\
  [`ObjectOutputStream`](../../../runtimes/java/jdk.md#how-deserialization-works) writes a shared reference as a back-reference, so the deserialization restores the many-to-many pattern [[2]](#references).
- **Resource-monotonic child-recursive method**\
  The `toString()` method of the [node](README.md#nodes) collections can be used. It converts each element of the collection recursively.
- **Trampoline**\
  Classes of the standard library can be combined so that the `toString()` method of the root object is called during deserialization. The next section describes the classes.

### Trampolines

This page covers two kinds of trampolines. The one that uses `BadAttributeValueExpException` works on Java 14 and earlier, but not on Java 15 and later. The ones that use `equals()` also work on Java 15 and later.

A trampoline that uses `equals()` combines two classes: one that compares two objects while it's deserialized, and one that calls the `toString()` of the root object of the graph during the comparison. For example, when a `JComponent` compares an `XString` with the root object, the `equals()` of the `XString` calls the `toString()` of the root object.

`HashMap`, `Hashtable`, `ConcurrentHashMap`, and `UIDefaults$TextAndMnemonicHashMap` call the `hashCode()` of the root object before its `toString()`. If the `hashCode()` method of the node recurses, [SerialDOS](../../serialdos/README.md) occurs before the heap runs out. So combine these classes with a node whose `hashCode()` method doesn't recurse (see [Nodes](README.md#nodes)).

Each of the following classes compares two objects during deserialization, for example an `XString` and the root object.

- **`JComponent`** (through its subclass `JPanel`)\
  The two objects are the keys of two client properties of a `JPanel`. The `ArrayTable` that stores the properties compares the keys during deserialization, without calling their `hashCode()` [[4]](#references).
- **`HashMap`, `Hashtable`, `ConcurrentHashMap`**\
  The outer map is an instance of one of these classes, and its keys are two inner maps with the same hash code. Deserializing the outer map compares the two inner maps, and with them the two objects.

The outer map compares the two inner maps only if their hash codes are equal, which the following contents ensure. Call the two objects to compare A and B. The two inner maps have the same two keys: different strings with the same hash code, such as `"yy"` and `"zZ"`. The first inner map assigns A to `"yy"` and B to `"zZ"`, and the second assigns B to `"yy"` and A to `"zZ"`. The hash code of a map is the sum of values computed from the key and the value of each entry. In each map, A and B belong to keys with equal hash codes, so the hash codes of the two maps are equal.

Comparing the inner maps compares the values that the two maps assign to the same key. For `"yy"`, for example, the first map holds A and the second holds B, so A is compared with B. The outer map computes the hash codes of the inner maps before it compares them, so the `hashCode()` of both objects is called first.

Each of the following classes calls the `toString()` of the root object during the comparison. The two objects to choose depend on the class. The order in which they are stored decides whose `equals()` method is called, so the attacker stores them in the order that reaches the `toString()` of the root object.

- **`XString`, `XStringForFSB`** (`java.xml`)\
  The two objects are the root object and an `XString`. The `equals()` of the `XString` calls the `toString()` of the root object, but not the `hashCode()` of the root object [[3]](#references).
- **`UIDefaults$TextAndMnemonicHashMap`**\
  The two objects are an instance of this class with one entry, and a map whose only key is the root object [[7]](#references).

With `UIDefaults$TextAndMnemonicHashMap`, the `equals()` of the map passes its only key, the root object, to the `get()` of the instance. `get()` calls the `hashCode()` of the root object to look it up. The instance doesn't hold that key, so `get()` then calls the `toString()` of the root object.

An `ArrayDeque` works as a node with every trampoline on this page. With `HashSet` nodes, in contrast, the hash codes are computed before the string conversion with every trampoline, and SerialDOS occurs if the graph is deep enough (see [Nodes](README.md#nodes) for the reason).

The trampoline that uses `BadAttributeValueExpException` doesn't need `equals()`, because its `readObject` calls the `toString()` of the root object. It doesn't work if a `SecurityManager` is set [[8]](#references). On Java 15 and later, `readObject` doesn't call `toString()` [[6]](#references).

GadgetBuilder, a tool that generates gadget chains, also implements trampolines with these classes [[5]](#references).

### Writing the payload

The payload is written by passing the outermost object of the trampoline to `writeObject()` of an `ObjectOutputStream`. The objects of the trampoline refer to the root object of the graph.

The generator must not convert the graph to a string itself while it generates the payload. The `put()` method of a map compares the keys that are added, so the trampoline is built while the root object is still empty, and the rest of the graph is added afterwards. A `JPanel` also compares its two keys when it's serialized, so it refers to an empty collection in place of the graph. During the serialization, a subclass of `ObjectOutputStream` that overrides `replaceObject()` writes the root object in place of the empty collection.

## Reproduction

[dsdos](../../../../tools/java/README.md) generates the payload and tests it in a child process. By default, the nodes are `ArrayDeque`, the width is 2, and the heap limit is 512 MiB. A graph of width 2 completes at depth 24, and causes an `OutOfMemoryError` at depth 28 (see [Observed results](#observed-results)). The first command writes a payload to a file. The next two set `trampoline=tostring` without naming classes, which selects the default combination of `JComponent` and `XString`. The second of these two uses a graph of width 8, which causes an `OutOfMemoryError` at depth 9. The others test, in order, trampolines that use `HashMap`, `XStringForFSB`, and `UIDefaults$TextAndMnemonicHashMap`:

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

The parameters are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish): `node` chooses the node class, `trampoline` chooses the classes that form the trampoline, `width` and `depth` set the shape of the graph, and `marker` chooses which nodes get a marker (see [Impact](#impact)). `./dsdos java describe java/jdk/pufferfish` prints the grammar of `trampoline`. The `tostring:badattribute` trampoline needs a container image of dsdos built with `JDK_VERSION=8` or `11`; on Java 17 and later, dsdos rejects the value with a parameter error. Other JDK versions can be tested by building the image with another `JDK_VERSION`.

## Impact

The thread that deserializes builds a string on the heap whose length grows in proportion to $w^d$ for width $w$ and depth $d$. It uses a full CPU core while it builds the string. Once the string needs more memory than the heap has left, the deserialization ends with `java.lang.OutOfMemoryError`.

In the graphs of the tests, every node except the first one in each level also refers to a *marker*, a one-character string. Only [graphs of sets](../../serialdos/java/README.md#building-the-graph) need markers, because a set keeps only one of several equal elements. But [dsdos](../../../../tools/java/README.md) adds them for every node class by default, so the `ArrayDeque` graphs of the tests have them too. With these markers and width 2, the string has about $8 \cdot 2^d$ characters. In a test on Java 21, the string of an `ArrayDeque` graph of depth 20 had 8,388,601 characters.

### Observed results

Unless another version is named, the results are from OpenJDK 21.0.13 (Temurin). `dsdos test` ran in a container limited to one CPU (Intel Xeon @ 2.30 GHz) and 2 GiB of memory, with a heap limit of 512 MiB. Times are measured around `readObject`. "Peak memory" is the peak resident set size of the deserializing process.

The trampoline that combines `JComponent` and `XString`, with `ArrayDeque` nodes and width 2:

| depth | payload (bytes) | outcome | time (ms) | peak memory (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | completed | 281 | 176 |
| 22 | 3,832 | completed | 709 | 392 |
| 24 | 3,912 | completed | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

Each level roughly doubles the length of the string. The peak memory rose from 176 MiB at depth 20 to 570 MiB at depth 24, and depth 26 ran out of heap. The peak exceeds 512 MiB because `-Xmx` limits only the heap, not the whole resident memory of the process. The payload grows by about 40 bytes per level.

The classes that compare two objects, each combined with `XString`, `ArrayDeque` nodes, and a width of 2, at depth 28:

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

If the trampoline or the rebuilding of the node calls a `hashCode()` that visits every path, a lot of CPU time is consumed before the string conversion starts. With the `HashMap` trampoline, a graph of `HashSet` nodes took 85 seconds to reach `OutOfMemoryError` at depth 30. At depth 34, the hash code computation didn't finish within 120 seconds. With the same trampoline, a graph of `ArrayDeque` nodes took 4.8 seconds to reach `OutOfMemoryError` at depth 30, because the `hashCode()` of an `ArrayDeque` doesn't visit the elements. `JComponent` doesn't call `hashCode()`, but deserializing a `HashSet` does. With `HashSet` nodes and `JComponent`, the hash codes were also computed before the `OutOfMemoryError` at depths 28 and 30.

On Java 8u462, 11.0.28, 17.0.16, and 25.0.1, a graph of `ArrayDeque` nodes at depth 28 also caused an `OutOfMemoryError`. This was the result both with the `JComponent` trampoline and with the `ConcurrentHashMap` trampoline. With either one, the error occurred after 2.1 to 2.4 seconds on Java 8, 11, and 17, and after 4.6 to 4.7 seconds on Java 25.

The trampoline that uses `BadAttributeValueExpException` works on Java 8 and 11. An `ArrayDeque` graph of depth 28 reached `OutOfMemoryError` in 2.4 seconds on Java 8 and in 2.7 seconds on Java 11.

## Mitigation

This section details the measures that concern the serializer `jdk`.

The most reliable measure is [not deserializing untrusted data](#not-deserializing-untrusted-data). The following table shows how the other measures apply to `jdk`:

| Measure of the technique | Where it applies | With `jdk` |
|---|---|---|
| Limiting the memory use | runtime | set a limit with `-Xmx`, which reduces the effect on other processes |
| Isolating the deserialization in a separate process | runtime | keeps the effect of running out of heap on the worker side |
| Restricting the classes | serializer | reject every node class, or keep a trampoline from being formed |
| Limiting the size of the graph | serializer | limit the depth and the number of references; doesn't reliably prevent Pufferfish that uses a cycle |
| Rejecting shared references | serializer | not available |
| Avoiding child-recursive methods | application classes | works only for the application's own classes |

### Not deserializing untrusted data

To prevent Pufferfish, don't deserialize untrusted data with `ObjectInputStream`. Receive it in a format that doesn't restore objects of arbitrary classes, such as JSON.

### Limiting the memory use

Set a limit on the heap size with the `-Xmx` option (see [Limiting the memory use](README.md#limiting-the-memory-use)). An `OutOfMemoryError` occurs when the heap reaches the limit, but the effect on other processes is reduced. In the measurements with a limit of 512 MiB, graphs of depth 26 and 28 caused the error. All threads of the JVM share the heap, so to protect the other threads of the process, isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

With a worker process that only deserializes, a graph that exhausts the heap affects only the worker side, on any version of Java and regardless of which classes can be deserialized. Set the `-Xmx` option and a timeout for the JVM on the worker side, and deserialize on the application side only the data that the worker side deserialized within the limits (see [Isolating the deserialization in a separate process](README.md#isolating-the-deserialization-in-a-separate-process)).

### Restricting the classes

Set an allowlist of classes with [`ObjectInputFilter`](../../../runtimes/java/jdk.md#type-validation). Pufferfish doesn't work if the allowlist leaves out every class that serves as a node, or if the classes it allows can't form a trampoline.

A class serves as a node if its `toString()` method recursively converts several objects of the same class, referred to directly or through other classes, and concatenates the results. This applies to most collections of `java.util`. Either of the following forms a trampoline covered on this page:

- `BadAttributeValueExpException` (Java 14 and earlier)
- A class that compares two objects, combined with a class that calls the `toString()` of the root object during the comparison (see [Trampolines](#trampolines))

The second trampoline doesn't work if every class that compares objects is rejected, or every class that calls the `toString()` of the root object during the comparison. On Java 14 and earlier, `BadAttributeValueExpException` must be rejected too.

But a denylist may not cover every class that can form a trampoline. The attacker may be able to combine other classes of the application or its libraries to call `toString()`. So use an allowlist, and make sure that the classes it allows don't provide both a node and a trampoline.

### Limiting the size of the graph

Limit the depth of the graph with `maxdepth` of the filter, and the number of internal references (objects and back-references) with `maxrefs` (see [Complexity limits](../../../runtimes/java/jdk.md#complexity-limits)). Set both as low as legitimate data allows. The depth that the filter counts also includes the objects of the trampoline. So the deepest graph that the filter accepts is a few levels shallower than `maxdepth`.

`maxdepth` alone doesn't keep the heap from running out. An attacker can make the graph wider instead of deeper: in the tests with a heap limit of 512 MiB, a graph of width 2 ran out of heap at depth 26, and a graph of width 8 at depth 9. A wider graph exhausts the heap at a smaller depth but needs more references, so also set `maxrefs`.

But a graph with [a cycle](../README.md#amplification-with-a-cycle) can exhaust the heap even within these limits, so `maxdepth` and `maxrefs` alone don't reliably prevent Pufferfish. [Isolate the deserialization in a separate process](#isolating-the-deserialization-in-a-separate-process).

`maxbytes`, which limits the number of bytes in the stream, doesn't prevent Pufferfish. A payload of about 4 KB exhausts a heap of 512 MiB, so a limit that accepts most legitimate data also accepts the payload.

### Measures that jdk doesn't offer

[Rejecting shared references](../README.md#measures-shared-with-serialdos) isn't possible with `jdk` (see also [SerialDOS on Java with jdk](../../serialdos/java/jdk.md#measures-that-jdk-doesnt-offer)). `ObjectInputStream` always restores shared references. A filter is also called for back-references, but it can't tell whether a back-reference points to an object or to a class descriptor. Legitimate data also contains back-references to class descriptors, so a filter that rejects every back-reference would reject legitimate data too.

### Avoiding child-recursive methods

This measure works only if every class outside the application that can serve as a node, such as the standard collections, is excluded from deserialization. Avoiding child-recursive methods in the application's own classes then prevents Pufferfish. For the details, see [Avoiding child-recursive methods](README.md#avoiding-child-recursive-methods) in Pufferfish on Java.

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK 15): <https://github.com/openjdk/jdk/blob/jdk-15-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
8. `javax.management.BadAttributeValueExpException` source (OpenJDK 14): <https://github.com/openjdk/jdk/blob/jdk-14-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
