---
title: Pufferfish on Java
linkTitle: Java
---

This page covers what Pufferfish on Java owes to the runtime alone: the classes that serve as nodes through their string conversion, how the graph is built, and the countermeasures that don't depend on a serializer. The serializer pages cover the trampolines, the payload format, the measurements, and the serializer's own countermeasures:

- [`jdk`](jdk.md) (`java/jdk/pufferfish`)

## Realization

On Java, the graph described in [Pufferfish](../README.md#mechanism) is the graph of [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph), and the resource-monotonic method is the `toString()` of the node class. The graph is constructed the same way, and only the node and the trampoline are chosen for string conversion rather than hashing.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**: a serializer that preserves shared references writes each collection once, as in [SerialDOS on Java](../../serialdos/java/README.md#realization).
- **Resource-monotonic child-recursive method**: the `toString()` of the node class, which builds the text from the elements on every call (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)).
- **Trampoline**: a method that `ObjectInputStream` calls while rebuilding an object and that reaches `toString()`, through an equality test, as the [`jdk` page](jdk.md#trampolines) describes.

`AbstractCollection.toString()` and `AbstractMap.toString()` build the text from the `toString()` of every element [[2]](#references), without caching and without a guard against shared elements, so the result repeats the text of a shared node once per path. No standard `readObject` in current Java calls `toString()` on an element directly, so the trampoline reaches it through another method; the [`jdk` page](jdk.md#trampolines) covers the one that did and no longer does.

### Nodes

Any collection whose string conversion is built from its elements on every call can serve as a node (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)). This includes the lists, sets, and deques of `java.util`, such as `ArrayDeque`, `ArrayList`, and `HashSet`. `AbstractCollection.toString()` defines the conversion from the elements, and these classes don't override it to cache or to guard [[2]](#references).

The choice of node interacts with the trampoline. Where the trampoline reaches `toString()` through a hash-based collection (see [Choosing the trampoline](../README.md#choosing-the-trampoline)), rebuilding that collection hashes the top node first. A node whose `hashCode()` is child-recursive, such as `HashSet` or `ArrayList`, then runs the computation of [SerialDOS](../../serialdos/README.md) before the string conversion runs, and the payload exhausts time before memory. `ArrayDeque` avoids this: it keeps the `hashCode()` of `Object`, which doesn't visit its contents [[4]](#references), so hashing the top node is a single identity hash code and the string conversion is reached at once. For the same reason `ArrayDeque` is the default node of dsdos.

### Building the graph

The graph is built from the root down, through the public methods of the collections, exactly as in [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph). The top node is the object whose `toString()` the trampoline reaches, and it takes the place of the root of that construction. The markers that make the collections of a level unequal are needed only below a hash-based node, as there; below the lists and deques used here no marker is needed.

Pufferfish on Java adds no cycle. The [amplification with a cycle](../../serialdos/README.md#amplification-with-a-cycle) of SerialDOS reaches the limit of the stack, which bounds a string conversion the same way it bounds a hash code computation, so it adds nothing to a technique that already exhausts the heap at a shallow depth.

## Mitigation

On Java, the memory is bounded by a heap limit or by a separate process, and the time by a separate process, as [Pufferfish](../README.md#mitigation) describes. The application's own classes can avoid child-recursive string conversions, but the standard collections can't, and the other measures depend on the serializer.

### Limiting the memory

A heap limit (`-Xmx`, see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)) makes the conversion fail with `java.lang.OutOfMemoryError` once the result exceeds the free heap, and the partial result becomes collectable, so the JVM continues [[3]](#references). The options that change what happens at an `OutOfMemoryError`, such as `-XX:+ExitOnOutOfMemoryError`, turn the failure into the end of the process.

The limit doesn't confine the failure to the deserializing thread. While the heap is full, an allocation on another thread throws `OutOfMemoryError` instead, so a request that carries the payload can make an unrelated request fail (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). A separate process with its own heap limits the memory without this effect.

### Limiting the time and memory in a separate process

A separate process that is terminated at a time and memory limit bounds both resources on every Java version. This is the measure that [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes under limiting the time, and the measurements there apply. The memory limit, a child heap or an operating-system limit, also stops the result from filling the heap of the application. Terminating the deserializing thread from inside the JVM doesn't bound the memory: the result can fill the heap before a timeout fires, and `Thread.stop()` throws from Java 20 on (see [Stopping a computation](../../../runtimes/java/README.md#stopping-a-computation)).

### Avoiding child-recursive methods

The application's own classes stop serving as nodes when their `toString()` doesn't recurse into the collections they hold, for example when it leaves those fields out. The standard collections can't be changed in this way. `AbstractCollection.toString()` and `AbstractMap.toString()` build the result from the elements on every call [[2]](#references), so the measure protects only if the serializer also rejects the standard collections as nodes.

### Measures of the serializers

The remaining measures of the technique concern the serializer and are discussed on each serializer page, under the names that [Pufferfish](../README.md#mitigation) and [SerialDOS](../../serialdos/README.md#mitigation) give them.

**[Not deserializing untrusted data](../README.md#measures-shared-with-serialdos)** is the only measure besides a separate process that doesn't depend on the shape of the payload: [`jdk`](jdk.md#not-deserializing-untrusted-data).

**[Restricting the classes](../README.md#measures-shared-with-serialdos)** depends on the serializer's type validation: [`jdk`](jdk.md#restricting-the-classes).

**[Limiting the size of the graph](../README.md#measures-shared-with-serialdos)** depends on the serializer's complexity limits: [`jdk`](jdk.md#limiting-the-size-of-the-graph).

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)** and **[counting the paths](../README.md#measures-shared-with-serialdos)** depend on hooks that `jdk` doesn't offer: [`jdk`](jdk.md#measures-that-jdk-doesnt-offer).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
