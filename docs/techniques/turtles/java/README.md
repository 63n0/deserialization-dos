---
title: Turtles all the way down on Java
linkTitle: Java
---

This page covers the part of Turtles all the way down on Java that the runtime alone decides. It describes the classes that serve as nodes, how the cycle of references is built, the amplification, and the measures that don't depend on a serializer, such as error handling. The trampolines, the payload format, and the serializer's own measures are on the page of each serializer.

- [`jdk`](jdk.md) (`java/jdk/turtles`)

## Realization

On Java, the attacker can build the cycle of references of [Turtles all the way down](../README.md#mechanism) with a collection of the standard library. In the payload of the paper by Dietrich et al., an `ArrayList` used as a key of a `HashMap` refers to itself [[8]](#references).

The [requirements](../README.md#requirements) are met as follows:

- **Cycle**: a Java collection can refer to itself as an element. The API documentation of `List` permits a list to refer to itself as an element [[2]](#references).
- **Child-recursive method**: the `hashCode()` of the node class. The `Set` and `List` contracts define `hashCode()` from the elements (see [Hashing and equality](../../../runtimes/java/README.md#hashing-and-equality)). Per the API documentation of `Collection`, `hashCode()` can fail for a collection that refers to itself [[1]](#references).
- **Trampoline**: a collection that the serializer rebuilds by putting every element (or key) into a hash table. The page of each serializer names these collections.

### Nodes

A collection that computes its hash code from its elements each time `hashCode()` is called serves as a node. Examples are `HashSet`, `ArrayList`, and `LinkedList`. `AbstractList.hashCode()` and `AbstractSet.hashCode()` visit the elements without recording which collection is being hashed [[3]](#references) [[4]](#references). Where a `HashMap` refers to itself as a value, the `hashCode()` of the `HashMap` recurses in the same way.

`Hashtable` is the exception among the standard collections. During its hash code computation, the `hashCode()` of `Hashtable` records that the computation is in progress, by negating its load factor. When it reaches a table with that record again, `hashCode()` returns 0 [[5]](#references). In a test on Java 21, a `Hashtable` that referred to itself as a value, under a `HashSet`, deserialized without an error. `Hashtable` still serves as a trampoline, because rebuilding it computes the hash codes of its keys.

### Building the cycle

The cycle of references can be built with the public methods of the collections. The following code makes the smallest cycle, an `ArrayList` that refers to itself, puts it under a `HashSet` at the root, and leaves `root` ready to be written by a serializer.

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

`HashSet` computes the hash code of an element when the element is added. `self` is added to the root while it's still empty, so the hash code computation of `self` while building the graph doesn't start recursive calls. The paper also adds the list to itself after putting it into the map [[8]](#references).

A cycle of several nodes is also built by adding each node while it's empty. The `HashSet` receives the first node, each node receives the next node, The reference that closes the cycle, from the last node to the first node, is added last. Hash-based nodes compute the hash code of the element they receive, but at that point the last node doesn't refer to the first node yet, so the hash code computation ends.

### Amplification

`AbstractList.hashCode()` and `AbstractSet.hashCode()` visit the elements in the order that the iterator returns them [[3]](#references) [[4]](#references). So, as [Amplification](../README.md#amplification) describes, the elements that a list refers to before the reference to itself are hashed again at every recursive call.

[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) tested a list of a million elements as the amplified subgraph. The list on the cycle refers, before the reference to itself, to a list of a million references to the same `Integer`. The root is a `HashSet`, the environment has one CPU and a heap of 256 MiB, and the versions are Java 8 to 25. The times are as follows; deserialization took about 9,000 to 28,000 times as long as hashing the list once:

- Hashing the list once (processing without the cycle): 0.9 to 1.5 ms
- Deserializing the payload with the cycle (about 5 MB): 14 to 25 s

How much the cycle amplifies depends on the amplified subgraph and on the method:

- **A list with many elements (`hashCode()`)**: amplified, as the measurement with [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) shows. The serialized list makes the stream large, so the limits of the serializer can bound it (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).
- **A SerialDOS graph (`hashCode()`)**: a payload of about 1 KB (870 to 1,003 bytes) takes 4.7 to 16.8 s. The same graph without the cycle ends in 41 to 88 ms (see [SerialDOS on Java](../../serialdos/java/README.md#amplification-with-a-cycle)).
- **A long string (`toString()`)**: the heap usage is amplified. Each recursive call keeps the string it has built until the recursive call ends. In the reproduction with [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md), the heap ran out before the stack limit was reached.

Many implementations of `toString()` treat an element that refers to the collection itself specially. For example, `AbstractCollection.toString()` writes `(this Collection)` for such an element [[9]](#references). `CopyOnWriteArrayList` doesn't check for such an element [[10]](#references). With `CopyOnWriteArrayList` or with a cycle through another collection, a long string referred to before the reference to the collection itself makes `toString()` keep that string while it recurses, and the heap runs out. In the reproduction, both ended in `OutOfMemoryError` after 0.1 to 0.3 s.

The measurements of `toString()` call `toString()` directly. A class that calls `toString()` during deserialization serves as a trampoline for `toString()`.

## Mitigation

[Not deserializing untrusted data](../README.md#not-deserializing-untrusted-data) prevents Turtles all the way down whatever the runtime and the serializer, and is the only measure that doesn't depend on the shape of the payload. Where the application can't avoid deserialization, for example because a framework deserializes the input, the following measures apply.

On Java too, a payload that is only a cycle ends with an error right after the recursive calls up to the stack limit. A payload that uses amplification takes a long time before the error or exhausts the heap. Measured with `jdk`, payloads that were only a cycle ended within 51 milliseconds (see [the observed results for `jdk`](jdk.md#observed-results)), and payloads that used amplification took 4.7 s or longer before the error (see [Amplification](#amplification)). Catching the error limits only the side effects of a payload that is only a cycle. The hash code computation of the application's own classes can be written to detect cycles. The application can't change the implementations of the standard collections. A separate process can limit the time and the memory, and the other measures depend on the serializer.

### Guarding child-recursive methods against cycles

The application's own classes can no longer be used as nodes if they record that their hash code computation is in progress, as `Hashtable` does, or leave the fields that refer to collections out of the hash code computation. The recursive calls end when they reach an object with that record again, so the hash code computation doesn't keep following the cycle of references. Recording only the objects whose hash code computation is in progress doesn't stop SerialDOS, though. For example, consider a class with two fields of the same class, both used in the hash code computation. If the two fields refer to the same object, the class with the two fields serves as a node of SerialDOS.

The hash code computations of many standard collections, such as `HashSet` and `ArrayList`, don't detect cycles [[3]](#references) [[4]](#references), and the application can't change their implementations. Many standard classes can be used as nodes, so the serializer has to reject those classes.

### Keying hash tables by identity

The `readObject` of `IdentityHashMap` calls no method of its keys, so `IdentityHashMap` doesn't serve as a trampoline. As for [SerialDOS on Java](../../serialdos/java/README.md#keying-hash-tables-by-identity), though, the hash-based collections of `java.util` in the fields of existing types can't be replaced.

### Handling the error at the stack limit

Catching `StackOverflowError` where the serializer is called lets the application handle a payload that is only a cycle as an error, as for any other malformed input. `StackOverflowError` is a subclass of `Error`, not of `Exception` [[7]](#references). Many applications catch `Exception`, so `StackOverflowError` can escape the handler. If `StackOverflowError` is caught, the thread doesn't end (see [Recursion and stack depth](../../../runtimes/java/README.md#recursion-and-stack-depth)).

In an application that doesn't catch `StackOverflowError`, each payload ends a thread and records a stack trace in the log. [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) deserialized the 112-byte payload of [`java/jdk/turtles`](jdk.md) on Java 8 to 25. A task run with `execute()` of `ThreadPoolExecutor` ended its worker thread, and `ThreadPoolExecutor` created a new thread. `printStackTrace()` wrote a stack trace of about 60,000 characters for each payload. Where `StackOverflowError` was caught, the same thread deserialized 1,000 payloads in a row.

`ThreadPoolExecutor` replaces a worker because an error that a task throws ends the worker abruptly [[6]](#references). A thread that doesn't belong to a thread pool stays ended. A handler that catches `StackOverflowError` where the serializer is called and logs one line avoids both the ended threads and the growing logs. The *SecureObjectInputStream* of Dietrich et al. deserializes in a worker thread of the executor framework and catches `StackOverflowError`. The `Future` wraps `StackOverflowError` in an `ExecutionException`. SecureObjectInputStream converts the `ExecutionException` into a security exception [[8]](#references).

Catching `StackOverflowError` doesn't limit the load that occurs before the error. In the test, the error of a payload that used amplification could be caught only after 14 to 25 s of hash code computation. With [a SerialDOS graph](../../serialdos/java/README.md#amplification-with-a-cycle) as the amplified subgraph, a payload of about 1 KB takes 4.7 to 16.8 s (see [Amplification](#amplification)). The attacker gets work of the same order from a payload a thousandth of the size of the one with a list with many elements, or smaller. Under `toString()`, the heap runs out before the stack limit is reached. Once the heap is exhausted, threads unrelated to the deserialization also get `OutOfMemoryError` when they request new memory. The handler keeps the error from ending threads and growing the logs, but doesn't keep the attacker from using the cycle of references for amplification. Bounding the load of amplification needs [restricting the classes](../README.md#restricting-the-classes) or [a time limit](#limiting-the-time), and keeping an exhausted heap away from the application needs [isolated deserialization](#isolating-the-deserialization) (see [Handling the error at the stack limit](../README.md#handling-the-error-at-the-stack-limit)).

### Limiting the time

On Java too, a payload that uses amplification can be limited in time in the same way as for [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time). `hashCode()` doesn't check for interruption, so a timeout that only interrupts the deserializing thread doesn't stop it. If the deserialization runs in a separate process that is ended after the time limit, the hash code computation stops too.

### Isolating the deserialization

A time limit doesn't bound the amplified heap usage of `toString()` (see [Amplification](#amplification)). If the deserialization runs in a separate process whose heap is limited, for example with `-Xmx`, `OutOfMemoryError` occurs only inside that process and doesn't reach the threads of the application.

### Measures of the serializers

Three measures depend on the features of the serializer: [rejecting references to objects under reconstruction](../README.md#rejecting-references-to-objects-under-reconstruction), [restricting the classes](../README.md#restricting-the-classes), and [limiting the size of the graph](../README.md#limiting-the-size-of-the-graph). The page of each serializer discusses them. The filter of `jdk` can restrict the classes and limit the size of the graph, but can't reject the cycle of references (see [Mitigation](jdk.md#mitigation) for `jdk`).

## References

1. `java.util.Collection` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
2. `java.util.List` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html>
3. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
4. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
5. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
6. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
7. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
8. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
9. `java.util.AbstractCollection` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
10. `java.util.concurrent.CopyOnWriteArrayList` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/CopyOnWriteArrayList.java>
