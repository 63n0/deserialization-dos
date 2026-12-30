---
title: Pufferfish on Java
linkTitle: Java
---

This page describes the parts of Pufferfish on Java that don't depend on the serializer: the node classes, how the graph is built, and the measures against it. The serializer pages cover the trampolines, the payload format, the measurements, and the serializer's own measures:

- [`jdk`](jdk.md) (`java/jdk/pufferfish`)

## Realization

On Java, [Pufferfish](../README.md#mechanism) can be realized by converting a graph of nested standard collections to a string [[1]](#references). The graph has the same shape as in [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph).

The three [requirements](../README.md#requirements) of Pufferfish are met as follows:

- **Many-to-many pattern**\
  A standard collection accepts any object as an element, so collections of the same class can be nested. When every collection of a level refers to every collection of the next level, they form the many-to-many pattern.
- **Resource-monotonic child-recursive method**\
  The `toString()` method of the standard collections can be used. In nested collections, this method calls itself recursively, and the string it returns grows with every element visited.
- **Trampoline**\
  Classes are combined so that the `toString()` method of the root object is called during deserialization. The available classes depend on the serializer (see [Pufferfish on Java with jdk](jdk.md#trampolines)).

When a graph with the many-to-many pattern is converted to a string, the string of a shared node is repeated once per path. For example, the `toString()` methods of `AbstractCollection` [[2]](#references) and `AbstractMap` [[5]](#references) convert each element, or each key and value, and concatenate the results. They don't check whether an object is shared.

### Nodes

A collection can serve as a node if it converts each element to a string and concatenates the results, and if it can refer to collections of the same class as elements. For example, `ArrayDeque`, `ArrayList`, and `LinkedList` can serve as nodes. These classes inherit the `toString()` method of `AbstractCollection`, which converts each element [[2]](#references).

With a trampoline that computes the hash code of the root object before the string conversion, the node class must have a `hashCode()` method that doesn't recurse. For example, a trampoline that uses `HashMap` calls the `hashCode()` method of the root object before it compares the keys (see [Trampolines](jdk.md#trampolines)). The `hashCode()` methods of `ArrayList` and `LinkedList` call the `hashCode()` method of each element recursively, so [SerialDOS](../../serialdos/README.md) occurs before the string conversion. With a deep enough graph, the hash code computation doesn't finish in a practical time, and `toString()` is never called. Only CPU time is then consumed, and the heap doesn't run out. Such a payload has the effect of SerialDOS, so it neither works as Pufferfish nor shows whether the target is affected by Pufferfish.

`ArrayDeque`, in contrast, can serve as a node even with a trampoline that computes the hash code of the root object first. `ArrayDeque` inherits the `hashCode()` method of `Object`, the base class of every class, without overriding it [[4]](#references). That method doesn't recursively call the `hashCode()` methods of the elements, so SerialDOS doesn't occur, and the `toString()` method of the root object is called.

`HashSet` also converts each element and concatenates the results, but it isn't suitable as a node. It calls the `hashCode()` method of each element when the deserialization rebuilds it, so SerialDOS occurs first with every trampoline.

### How to build the graph

The graph is built from the root object down: the collections of each level are added to every collection of the previous level. [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph) describes the steps.

Converting a graph with a cycle can cause a `StackOverflowError` before the heap runs out, so Pufferfish normally uses a graph without a cycle.

Where the serializer limits the depth of the graph or the number of references, [amplification with a cycle](../README.md#amplification-with-a-cycle) can exhaust the heap with a graph that stays within the limits. But some conversion methods detect a self-reference and don't recurse into it. For example, the `toString()` method of `AbstractCollection` replaces a self-reference with the text `(this Collection)` (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)). Two collections that refer to each other aren't detected by this check, so amplification with a cycle also works with such collections (see [Turtles all the way down on Java](../../turtles/java/README.md#amplification)).

## Mitigation

[Not deserializing untrusted data](../README.md#measures-shared-with-serialdos) prevents Pufferfish, whatever the runtime and the serializer.

Where untrusted data must be deserialized, isolate the deserialization in a separate process, and set a limit on the heap size of that process. If the application side accepts only the data that the isolated process deserialized within the limit, the effect of running out of heap stays inside the isolated process. But if many isolated processes run at the same time, their heaps together can exceed the memory of the machine. So also limit how many run at the same time, for example by [limiting the rate of requests](../README.md#measures-shared-with-serialdos).

The other measures remove one of the conditions that Pufferfish needs, or restrict the graphs that an attacker can build. How effective they are depends on the classes that can be deserialized and on the features of the serializer.

### Limiting the memory use

A limit on the heap size, set with the `-Xmx` option, reduces the effect on other processes when the deserialization runs out of heap. When the heap reaches the limit, a `java.lang.OutOfMemoryError` occurs on a thread whose allocation fails [[3]](#references).

All threads of the JVM share the heap, so an `OutOfMemoryError` can also occur on threads that have nothing to do with the deserialization, and interrupt their work (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). If the `-XX:+ExitOnOutOfMemoryError` option is set, running out of heap also ends the JVM process. The option is off by default, but it's used where restarting the JVM is preferred over handling the error [[6]](#references). To protect the other threads and the process as a whole, isolate the deserialization in a separate process.

Raising the limit on the heap size doesn't prevent Pufferfish. With a graph of width 2, one more level roughly doubles the length of the string, so the attacker can exceed a higher limit with a few more levels.

Even if the heap has room, `toString()` ends with an `OutOfMemoryError` once the string gets too long. `StringBuilder` keeps the string in one array, and the error occurs when the array needs to be longer than the largest `int` value (2,147,483,647) [[7]](#references). On Java 9 and later, this is a byte array, so the conversion allocates an array of about 2 GiB before the error occurs. So this limit doesn't replace a measure. In a test on Java 21, the heap limit was 13 GiB. The string conversion of a graph of width 2 and depth 29 reached the limit on the array length before the heap ran out.

### Isolating the deserialization in a separate process

With a worker process that only deserializes, a graph that exhausts the heap doesn't affect the process on the application side. Set the `-Xmx` option and a timeout for the JVM on the worker side, and have it deserialize the data before the application side does. The application side must deserialize only the data that the worker side deserialized within the limits, and reject all other data. Deserializing the accepted data takes about as much memory on the application side as on the worker side, so the heap on the application side needs room for it. [Mitigation of Pufferfish](../README.md#isolating-the-deserialization-in-a-separate-process) describes how to choose the limits and the room, and [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes how to set the timeout.

### Avoiding child-recursive methods

A class of the application can't serve as a node if its `toString()` method doesn't recursively convert the objects that it refers to. The classes to check are those whose objects can refer to several objects of the same class, directly or through other classes. For example, if a `Person` class refers to other `Person` objects in the fields `father` and `mother`, and its `toString()` method converts both, the class can serve as a node. In this case, leave the two fields out of the conversion, or print only an identifier of each object, such as its name.

This measure is effective if the classes that the application can't change, such as the standard collections, can be excluded from deserialization. The `toString()` methods of the standard collections convert each element recursively, and an application can't change them [[2]](#references) [[5]](#references). Where the standard collections can be deserialized, the attacker can build the graph from them alone, so this measure doesn't work. Use another measure instead, such as [isolating the deserialization in a separate process](#isolating-the-deserialization-in-a-separate-process).

### Serializer-specific measures

The following measures depend on the serializer, so the page of each serializer describes them.

**[Restricting the classes](../README.md#measures-shared-with-serialdos)**\
Restrict the classes that can be deserialized, with the type validation of the serializer (see [`jdk`](jdk.md#restricting-the-classes)).

**[Limiting the size of the graph](../README.md#measures-shared-with-serialdos)**\
Limit the depth of the graph and the number of references, with a feature of the serializer (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)**\
Available if the serializer has a setting that rejects data with shared references. `jdk` doesn't offer one (see [Measures that jdk doesn't offer](jdk.md#measures-that-jdk-doesnt-offer)).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
6. *Java SE 8 Update 92 Release Notes* (Oracle), New JVM Options: <https://www.oracle.com/java/technologies/javase/8u92-relnotes.html>
7. `java.lang.AbstractStringBuilder` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/lang/AbstractStringBuilder.java>
