---
title: Pufferfish on Java
linkTitle: Java
---

This page describes the parts of Pufferfish on Java that don't depend on the serializer: the node classes, how the graph is built, and the measures against it. The serializer pages cover the trampolines, the payload format, the measurements, and the serializer's own measures:

- [`jdk`](jdk.md) (`java/jdk/pufferfish`)

## Realization

On Java, [Pufferfish](../README.md#mechanism) uses a graph of the same shape as [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph). The resource-monotonic method is the `toString()` of the nodes [[1]](#references).

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**\
  a serializer that preserves shared references, and so writes each collection only once, as in [SerialDOS on Java](../../serialdos/java/README.md#realization).
- **Resource-monotonic child-recursive method**\
  the `toString()` of the node class, which concatenates the converted values of all elements (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)).
- **Trampoline**\
  a gadget chain from the start of the deserialization to the call of the `toString()` of the root object (see [Trampolines](jdk.md#trampolines)).

`AbstractCollection.toString()` [[2]](#references) and `AbstractMap.toString()` [[5]](#references) build the text from the `toString()` of every element, or of every key and value, so the result repeats the text of a shared node once per path.

### Nodes

A collection can serve as a node if it concatenates the converted values of all its elements, and if other collections can be its elements (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)). Examples are `ArrayDeque`, `ArrayList`, `LinkedList`, and `HashSet`. They inherit `AbstractCollection.toString()`, which converts every element [[2]](#references).

The choice of node depends on the trampoline. Some trampolines call the `hashCode()` of the root object before its `toString()` (see [Trampolines](jdk.md#trampolines) and [the trampoline requirement of Pufferfish](../README.md#trampoline)). The `hashCode()` of a `HashSet` or an `ArrayList` visits every element, so the effect of [SerialDOS](../../serialdos/README.md) comes before the string conversion. With a deep enough graph, the hash code computation doesn't finish in a practical time, so `toString()` isn't called. An `ArrayDeque` inherits the `hashCode()` of `Object`, which doesn't visit the elements [[4]](#references). So with `ArrayDeque` nodes the hash code computation finishes at once, and `toString()` is called. A `HashSet` calls the `hashCode()` of its elements while it's deserialized, so with `HashSet` nodes, the hash codes are computed before the string conversion with every trampoline.

### Building the graph

The graph is built from the root object down, through the public methods of the collections, as in [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph). In a graph of sets, the nodes of a level need *markers*, extra elements that make them unequal, because a set keeps only one of several equal elements. Lists and deques keep equal elements, so they need no markers.

The graph normally has no cycle, because on a cycle a `StackOverflowError` can occur before the heap runs out. To bypass a limit on the size of the graph, the attacker adds a collection that refers to itself, which forms [a cycle](../README.md#amplification-with-a-cycle). But `AbstractCollection.toString()` doesn't convert an element that is the collection itself. If the added collection inherits that method, the cycle needs two collections that refer to each other. For the details, see [Turtles all the way down on Java](../../turtles/java/README.md#amplification).

## Mitigation

[Not deserializing untrusted data](../README.md#measures-shared-with-serialdos) prevents Pufferfish whatever the runtime and the serializer. Where untrusted data must be deserialized, set a limit on the heap size, and isolate the deserialization in a separate process. The classes of the application can also avoid child-recursive methods. The other measures depend on the serializer, except for [limiting the rate of requests](../README.md#measures-shared-with-serialdos).

### Limiting the memory use

A limit on the heap size, set with the `-Xmx` option, reduces the effect on other processes when the deserialization runs out of heap (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). When the string conversion needs more memory than the heap has left, the JVM throws `java.lang.OutOfMemoryError` [[3]](#references). When the heap runs out, the error by itself doesn't end the JVM, unless the `-XX:+ExitOnOutOfMemoryError` option is set. Even with a large heap, the error occurs once the string needs an array longer than the limit of about $2^{31}$ elements.

The `OutOfMemoryError` can also occur on threads other than the one that deserializes, because all threads of the JVM share one heap (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). To protect the other threads, isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

Start a dedicated JVM for the deserialization with the `-Xmx` option, and end its process when a timeout expires. The main JVM of the application deserializes only the data that the dedicated JVM finished deserializing within the limits (see [Mitigation of Pufferfish](../README.md#isolating-the-deserialization-in-a-separate-process)). An `OutOfMemoryError` in the dedicated JVM doesn't affect the main JVM of the application. [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes how to set the timeout.

A timeout inside the JVM that deserializes doesn't prevent Pufferfish, because the heap can run out before the timeout. Interrupting the thread at the timeout doesn't stop the string conversion, and on Java 20 and later, `Thread.stop()` doesn't work either (see [Stopping a computation](../../../runtimes/java/README.md#stopping-a-computation)).

### Avoiding child-recursive methods

In the classes of the application, leave the fields that can refer to a node, such as collections and fields of type `Object`, out of the output of `toString()`. A class whose `toString()` doesn't visit those fields can't serve as a node.

An application can't change the `toString()` of the standard collections. `AbstractCollection.toString()` [[2]](#references) and `AbstractMap.toString()` [[5]](#references) convert every element, or every key and value, to a string. Where the standard collections can be deserialized, other measures are needed too.

### Serializer-specific measures

The following measures depend on the serializer, so the page of each serializer describes them.

**[Restricting the classes](../README.md#measures-shared-with-serialdos)**\
Use the feature of the serializer that validates types (see [`jdk`](jdk.md#restricting-the-classes)).

**[Limiting the size of the graph](../README.md#measures-shared-with-serialdos)**\
Use the feature of the serializer that limits the depth and the number of references (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)**\
Not available in `jdk` (see [Measures that jdk doesn't offer](jdk.md#measures-that-jdk-doesnt-offer)).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
