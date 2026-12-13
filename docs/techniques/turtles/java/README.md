---
title: Turtles all the way down on Java
linkTitle: Java
---

This page covers the part of Turtles all the way down on Java that the runtime alone decides. It describes the classes that serve as nodes, how the cycle of references is built, the amplification, and the measures that don't depend on a serializer, such as error handling. The trampolines, the payload format, and the serializer's own measures are on the page of each serializer.

- [`jdk`](jdk.md) (`java/jdk/turtles`)

## Realization

On Java, the attacker can build the cycle of references of [Turtles all the way down](../README.md#mechanism) with a collection of the standard library. In the payload of the paper by Dietrich et al., an `ArrayList` used as a key of a `HashMap` refers to itself [[1]](#references).

The [requirements](../README.md#requirements) are met as follows:

- **Cycle**: a Java collection can refer to itself as an element.
- **Child-recursive method**: `hashCode()` or `toString()` of the [node](#nodes) classes described below.
- **Trampoline**: a class that calls `hashCode()` or `toString()` during deserialization. The page of each serializer names these classes.

### Nodes

A collection that computes its hash code from its elements each time `hashCode()` is called serves as a node. Examples are `HashSet`, `ArrayList`, and `LinkedList`. `AbstractList.hashCode()` and `AbstractSet.hashCode()` visit the elements without recording which collection is being hashed [[2]](#references) [[3]](#references). Where a `HashMap` refers to itself as a value, the `hashCode()` of the `HashMap` recurses in the same way.

`Hashtable` is the exception among the standard collections. During its hash code computation, the `hashCode()` of `Hashtable` records that the computation is in progress, by negating its load factor. When it reaches a table with that record again, `hashCode()` returns 0 [[4]](#references). In a test on Java 21, a `Hashtable` that referred to itself as a value, under a `HashSet`, deserialized without an error. `Hashtable` still serves as a trampoline, because rebuilding it computes the hash codes of its keys.

### Building the cycle

The cycle of references can be built with the public methods of the collections. The following code makes the smallest cycle, an `ArrayList` that refers to itself, puts it under a `HashSet` at the root, and leaves `root` ready to be written by a serializer.

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

`HashSet` computes the hash code of an element when the element is added. `self` is added to the root while it's still empty, so the hash code computation of `self` while building the graph doesn't start recursive calls. The paper also adds the list to itself after putting it into the map [[1]](#references).

### Amplification

`AbstractList.hashCode()` and `AbstractSet.hashCode()` visit the elements in the order that the iterator returns them [[2]](#references) [[3]](#references). So, as [Amplification](../README.md#amplification) describes, the elements that a list refers to before the reference to itself are hashed again at every recursive call.

[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) tested a list of a million elements as the amplified subgraph. The list on the cycle refers, before the reference to itself, to a list of a million references to the same `Integer`. The root is a `HashSet`, the environment has one CPU and a heap of 256 MiB, and the versions are Java 8 to 25. The deserialization took the following times, about 9,000 to 28,000 times as long as hashing the list once:

- Hashing the list once (processing without the cycle): 0.9 to 1.5 ms
- Deserializing the payload with the cycle (about 5 MB): 14 to 25 s

How much the cycle amplifies depends on the amplified subgraph and on the method:

- **A list with many elements (`hashCode()`)**: amplified, as the [measurement above](#amplification) shows. The serialized list makes the stream large, so the limits of the serializer can bound it (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).
- **A SerialDOS graph (`hashCode()`)**: a payload of about 1 KB (870 to 1,003 bytes) takes 4.7 to 16.8 s. The same graph without the cycle ends in 41 to 88 ms (see [SerialDOS on Java](../../serialdos/java/README.md#amplification-with-a-cycle)).
- **A long string (`toString()`)**: the heap usage is amplified. The string under construction isn't freed until the recursive call ends. In the reproduction with [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md), the heap ran out before the stack limit was reached.

Most implementations of `toString()` treat an element that refers to the collection itself specially. For example, `AbstractCollection.toString()` writes `(this Collection)` for such an element [[5]](#references). `CopyOnWriteArrayList` and a few others are exceptions and don't check for such an element [[6]](#references). With `CopyOnWriteArrayList` or with a cycle through another collection, a long string referred to before the reference to the collection itself makes `toString()` keep that string while it recurses, and the heap runs out. In the reproduction, both ended in `OutOfMemoryError` after 0.1 to 0.3 s.

The measurements of `toString()` call `toString()` directly. A class that calls `toString()` during deserialization serves as a trampoline for `toString()`.

## Mitigation

[Not deserializing untrusted data](../README.md#not-deserializing-untrusted-data) prevents Turtles all the way down whatever the runtime and the serializer, and is the only measure that doesn't depend on the shape of the payload. Where the application can't avoid deserialization, for example because a framework deserializes the input, it combines the measures in the following subsections. The application's own classes can be written to detect cycles, but the implementations of the standard collections can't be changed. A separate process can limit the time and the memory, and the other measures depend on the serializer.

### Guarding child-recursive methods against cycles

The application's own classes can be written so that they can't be used as nodes. Their recursive methods, such as `hashCode()` or `toString()`, record that their processing is in progress, or leave the fields that refer to collections out of that processing. The recursive calls end when they reach an object with that record again, so the method doesn't keep following the cycle of references.

> **Note:** Recording only the objects in progress doesn't stop SerialDOS (see [SerialDOS on Java](../../serialdos/java/README.md)).

For the standard collections, the hash code computations of many of them, such as `HashSet` and `ArrayList`, don't detect cycles [[2]](#references) [[3]](#references), and the application can't change their implementations. Many standard classes can be used as nodes, so the serializer has to reject those classes.

### Keying hash tables by identity

The `readObject` of `IdentityHashMap` calls no method of its keys, so `IdentityHashMap` doesn't serve as a trampoline. `IdentityHashMap` compares keys by identity instead of equality, though, and so intentionally violates the general contract of `Map` [[7]](#references). So a `HashMap` or another hash-based collection in a field of an existing type can't be replaced with an `IdentityHashMap` without changing its behavior (see also [SerialDOS on Java](../../serialdos/java/README.md#keying-hash-tables-by-identity)). The standard hash-based collections remain trampolines, so the serializer has to restrict the classes as well.

### Handling the error at the stack limit

For a payload that is only a cycle, catching `StackOverflowError` where the serializer is called lets the application handle the payload as an error, as it does when it receives malformed input. If `StackOverflowError` is caught, the thread doesn't end (see [Recursion and stack depth](../../../runtimes/java/README.md#recursion-and-stack-depth)). `StackOverflowError` is a subclass of `Error`, not of `Exception`, though [[8]](#references). In an application that catches only `Exception`, `StackOverflowError` escapes the handler.

In an application that doesn't catch `StackOverflowError`, each payload ends a thread and records a stack trace in the log. In a test with [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md), `ThreadPoolExecutor` replaced the worker thread with a new thread. `printStackTrace()` wrote about 60,000 characters for each payload. `ThreadPoolExecutor` replaces a worker because an error that a task throws ends the worker abruptly [[9]](#references). The *SecureObjectInputStream* of Dietrich et al. deserializes in a worker thread of the executor framework. The `Future` wraps `StackOverflowError` in an `ExecutionException`. *SecureObjectInputStream* converts the `ExecutionException` into a security exception [[1]](#references).

For a payload that uses amplification, catching `StackOverflowError` doesn't limit the load that occurs before the error. In a test on Java 8 to 25, the error could be caught only after 14 to 25 s of hash code computation (see [Amplification](#amplification)). Where `toString()` is called recursively, the heap runs out before the stack limit is reached, and threads unrelated to the deserialization also get `OutOfMemoryError`. Other measures make up for what catching the error can't prevent. [Restricting the classes](../README.md#restricting-the-classes) so that every trampoline class is rejected prevents both the load of amplification and the exhaustion of the heap. Where the classes can't be restricted, [a time limit](#limiting-the-time) bounds the load of amplification, and [isolated deserialization](#isolating-the-deserialization) keeps an exhausted heap away from the application.

### Limiting the time

For a payload that uses amplification, the application can limit the time that deserialization takes, in the same way as for [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time). `hashCode()` doesn't check the interrupt flag of the thread, so a timeout that only interrupts the deserializing thread doesn't stop it. If the deserialization runs in a separate process that is ended after the time limit, the hash code computation stops too.

### Isolating the deserialization

A time limit doesn't bound the amplified heap usage of `toString()` (see [Amplification](#amplification)). If the deserialization runs in a separate process whose heap is limited, for example with `-Xmx`, `OutOfMemoryError` occurs only inside that process and doesn't reach the process of the application.

### Measures of the serializers

Three measures depend on the features of the serializer: [rejecting references to objects under reconstruction](../README.md#rejecting-references-to-objects-under-reconstruction), [restricting the classes](../README.md#restricting-the-classes), and [limiting the size of the graph](../README.md#limiting-the-size-of-the-graph). The page of each serializer discusses them. The filter of `jdk` can restrict the classes and limit the size of the graph, but can't reject only the graphs that contain a cycle of references (see [Mitigation](jdk.md#mitigation) for `jdk`).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
3. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
4. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
5. `java.util.AbstractCollection` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
6. `java.util.concurrent.CopyOnWriteArrayList` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/CopyOnWriteArrayList.java>
7. `java.util.IdentityHashMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/IdentityHashMap.html>
8. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
9. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
