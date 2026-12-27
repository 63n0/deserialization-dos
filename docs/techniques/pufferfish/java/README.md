---
title: Pufferfish on Java
linkTitle: Java
---

This page describes the parts of Pufferfish on Java that don't depend on the serializer: the node classes, how the graph is built, and the countermeasures. The serializer pages cover the trampolines, the payload format, the measurements, and the serializer's own countermeasures:

- [`jdk`](jdk.md) (`java/jdk/pufferfish`)

## Realization

On Java, [Pufferfish](../README.md#mechanism) uses a graph of the same shape as [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph). The resource-monotonic method is the `toString()` of the nodes.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**\
  a serializer that preserves shared references writes each collection once, as in [SerialDOS on Java](../../serialdos/java/README.md#realization).
- **Resource-monotonic child-recursive method**\
  the `toString()` of the node class, which concatenates the converted values of all elements (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)).
- **Trampoline**\
  a gadget chain from the start of the deserialization to the call of the `toString()` of the root object (see [Trampolines](jdk.md#trampolines)).

`AbstractCollection.toString()` and `AbstractMap.toString()` build the text from the `toString()` of every element [[2]](#references), so the result repeats the text of a shared node once per path.

### Nodes

Any collection that concatenates the converted values of all its elements can serve as a node (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)). This includes the lists, sets, and deques of `java.util`, such as `ArrayDeque`, `ArrayList`, and `HashSet`. They inherit `AbstractCollection.toString()`, which converts every element [[2]](#references).

The choice of node depends on the trampoline. Some trampolines call the `hashCode()` of the root object before its `toString()` (see [Trampolines](jdk.md#trampolines) and [Combinations where the effect of SerialDOS comes first](../README.md#combinations-where-the-effect-of-serialdos-comes-first)). The `hashCode()` of a `HashSet` or an `ArrayList` visits every element, so the effect of [SerialDOS](../../serialdos/README.md) comes before the string conversion. With a deep graph, the hash code computation never finishes and `toString()` is never called. An `ArrayDeque` inherits the `hashCode()` of `Object`, which doesn't visit the elements [[4]](#references). So with `ArrayDeque` nodes the hash code computation finishes at once, and `toString()` is called. A `HashSet` calls the `hashCode()` of its elements while it's deserialized, so its hash codes are computed first with every trampoline. `ArrayDeque` is also the default node of dsdos.

### Building the graph

The graph is built from the root object down, through the public methods of the collections, as in [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph). In a graph of sets, each level needs a marker, an extra element that makes the nodes of the level unequal, because a set keeps only one of several equal elements. Lists and deques keep equal elements, so they need no marker.

SerialDOS can also [use a cycle to increase the amount of work](../../serialdos/README.md#amplification-with-a-cycle). Pufferfish doesn't use a cycle, because a `StackOverflowError` can occur before the heap runs out.

## Mitigation

On Java, limit the memory use with a limit on the heap size, and isolate the deserialization in a separate process. [Mitigation of Pufferfish](../README.md#mitigation) describes these measures. The classes of the application can also avoid child-recursive methods. The other measures use features of the serializer.

### Limiting the memory use

The `-Xmx` option sets the limit on the heap size (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). When the memory that the string conversion needs runs out, the JVM throws `java.lang.OutOfMemoryError` [[3]](#references). An `OutOfMemoryError` doesn't end the JVM. With the `-XX:+ExitOnOutOfMemoryError` option, the JVM exits when the error occurs.

The `OutOfMemoryError` can also occur on threads other than the one that deserializes, because all threads of the JVM share one heap (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). To protect the other threads, isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

Start a dedicated JVM for the deserialization, and set the `-Xmx` option and a timeout for it. An `OutOfMemoryError` in the dedicated JVM doesn't affect the main JVM of the application. [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes how to set the timeout.

A timeout inside the JVM doesn't prevent Pufferfish, because the heap can run out before the timeout. Stopping the thread at the timeout isn't possible from Java 20 on either, because `Thread.stop()` always throws `UnsupportedOperationException` (see [Stopping a computation](../../../runtimes/java/README.md#stopping-a-computation)).

### Avoiding child-recursive methods

In the classes of the application, leave the fields that hold collections out of the output of `toString()`. A class whose `toString()` doesn't visit those fields can't serve as a node.

An application can't change the `toString()` of the standard collections. `AbstractCollection.toString()` and `AbstractMap.toString()` convert every element to a string [[2]](#references). Where the standard collections can be deserialized, other measures are needed too.

### Measures of the serializers

The features available for the following measures differ between serializers, so the document of each serializer describes them.

**[Not deserializing untrusted data](../README.md#measures-shared-with-serialdos)**\
[`jdk`](jdk.md#not-deserializing-untrusted-data)

**[Restricting the classes](../README.md#measures-shared-with-serialdos)**\
Use the feature of the serializer that validates types. [`jdk`](jdk.md#restricting-the-classes)

**[Limiting the size of the graph](../README.md#measures-shared-with-serialdos)**\
Use the feature of the serializer that limits the depth and the number of references. [`jdk`](jdk.md#limiting-the-size-of-the-graph)

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)**, **[Counting the paths](../README.md#measures-shared-with-serialdos)**\
Not available in `jdk` (see [Measures that jdk doesn't offer](jdk.md#measures-that-jdk-doesnt-offer)).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
