---
title: Turtles all the way down on Java
linkTitle: Java
---

This page covers what Turtles all the way down on Java owes to the runtime alone: the node classes, the construction of the cycle, the amplification, and the countermeasures that don't depend on a serializer, such as handling `StackOverflowError`. The serializer pages cover the trampolines, the payload format, the measurements, and the serializer's own countermeasures:

- [`jdk`](jdk.md) (`java/jdk/turtles`)

## Realization

On Java, the cycle described in [Turtles all the way down](../README.md#mechanism) can be built from one collection of the standard library that contains itself. In the original payload by Dietrich et al., it's an `ArrayList` used as a key of a `HashMap` [[8]](#references).

The [requirements](../README.md#requirements) are met as follows:

- **Cycle**: a Java collection may contain itself. The `List` interface permits it but warns that `equals` and `hashCode` are then no longer well defined [[2]](#references).
- **Child-recursive method**: the `hashCode()` of the node class, which the `Set` and `List` contracts define from the elements (see [Hashing and equality](../../../runtimes/java/README.md#hashing-and-equality)). Per the `Collection` documentation, it may fail for a collection that refers to itself [[1]](#references).
- **Trampoline**: a collection that the serializer rebuilds by putting every element (or key) into a hash table. The pages of each serializer name these collections.

### Nodes

The node classes are the same as for [SerialDOS](../../serialdos/java/README.md#nodes): any collection whose hash code is computed from its elements on every call, such as `HashSet`, `ArrayList`, and `LinkedList`. `AbstractList.hashCode()` and `AbstractSet.hashCode()` visit the elements without marking the collection that is being hashed [[3]](#references) [[4]](#references). A `HashMap` that holds itself as a value recurses in the same way.

`Hashtable` is the exception among the standard collections. Its `hashCode()` marks the table while it computes the hash code, by negating its load factor, and returns 0 when it reaches a marked table [[5]](#references). In a test on Java 21, a `Hashtable` that held itself as a value, under a `HashSet`, deserialized without an error. A `Hashtable` still serves as a trampoline, because rebuilding it hashes its keys.

### Building the cycle

The cycle can be built with the public methods of the collections. The following fragment builds the smallest one, an `ArrayList` that contains itself, under a `HashSet` root, and leaves `root` to be written by a serializer:

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

The root receives `self` while `self` holds nothing, so that building the graph doesn't compute the hash code of the cycle. The original payload is built the same way: the list is added to itself after it has been put into the map, which doesn't hash it again [[8]](#references). A longer cycle of $k$ collections is built the same way: the root receives the first one, each collection receives the next one while that is empty, and the last receives the first. With hash-based nodes, closing the cycle hashes the chain once, which ends, because the cycle is closed only after that.

### Amplification

`AbstractList.hashCode()` and `AbstractSet.hashCode()` visit the elements in the order of iteration [[3]](#references) [[4]](#references), so an element that a list holds before itself is hashed again at every level of the recursion, as [Amplification](../README.md#amplification) describes. The reproduction [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) put a list of a million references to the same `Integer` before the self-reference, under a `HashSet` root. It ran on Java 8, 11, 17, 21, and 25 with one CPU and a heap of 256 MiB:

- Hashing the list of a million elements once took 0.9 to 1.5 ms.
- Deserializing the payload of about 5 MB (5,000,201 bytes) ended in `StackOverflowError` after 14 to 17 s on Java 11 to 25 and after 25 s on Java 8, about ten thousand times as long as hashing the list once.

How much the cycle amplifies depends on the amplified subgraph and on the method:

- **A long list, under `hashCode()`**: amplifies, as in the reproduction. It's large in the stream, so the limits of the serializer can bound it (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).
- **A SerialDOS graph, under `hashCode()`**: a payload of about a kilobyte (870 to 1,003 bytes) takes 4.7 to 16.8 seconds, against 41 to 88 milliseconds for the same graph without the cycle, as [SerialDOS on Java](../../serialdos/java/README.md#amplification-with-a-cycle) describes.
- **A long string, under `hashCode()`**: doesn't amplify, because `String` caches its hash code [[9]](#references). A list that held a string of a million characters and then itself reached the limit of the stack after 1 to 2 ms.
- **A long string, under `toString()`**: amplifies memory, because each level keeps the text it has built until the recursion returns. The heap runs out before the stack.

`AbstractCollection.toString()` writes `(this Collection)` for an element that is the collection itself [[10]](#references). To amplify the heap usage by string conversion, the attacker closes the cycle through another collection, or uses a class without that check. `CopyOnWriteArrayList` is such a class, because it converts its array with `Arrays.toString` [[11]](#references). In the reproduction, a `CopyOnWriteArrayList` that held a string of a million characters and then itself ended in `OutOfMemoryError` after 0.2 to 0.3 s. So did a cycle of two `ArrayList`s with the string in the first one, after 0.1 to 0.2 s.

The measurements under `toString()` call the method directly. A trampoline that converts a rebuilt collection to a string belongs to [Pufferfish](../../serialdos/README.md#child-recursive-method), not of Turtles all the way down; `jdk` has none in the classes covered here (see [`jdk`](jdk.md#trampolines)).

## Mitigation

[Not deserializing untrusted data](../README.md#not-deserializing-untrusted-data) prevents Turtles all the way down whatever the runtime and the serializer, and is the only measure that doesn't depend on the shape of the payload. Where a framework deserializes its input and the application can't avoid it, the measures below apply.

On Java, the cycle on its own ends the deserialization within 51 milliseconds (see [the observations for `jdk`](jdk.md#observed-results)), while an [amplified](#amplification) payload takes 4.7 to 25 seconds in the tests above or exhausts the heap before the error. Catching the error limits the side effects of the former only. The application's own classes can guard their hash codes and use hash tables keyed by identity, but the standard collections can't be changed. A separate process limits the time and the memory, and the other measures depend on the serializer.

### Guarding child-recursive methods against cycles

The application's own classes stop serving as nodes when their hash codes mark the object that is being hashed, as `Hashtable` does, or leave out the fields that hold collections. The recursion then ends at such an object, whatever it contains.

The standard collections other than `Hashtable` don't guard their hash codes and can't be changed [[1]](#references). Nodes made of standard collections are stopped only if the serializer restricts the classes.

### Keying hash tables by identity

`IdentityHashMap` calls no method of its keys when a serializer rebuilds it, and so doesn't serve as a trampoline. As for [SerialDOS on Java](../../serialdos/java/README.md#keying-hash-tables-by-identity), it can't replace the hash-based collections of `java.util` in existing types.

### Handling the error at the limit of the stack

Catching `StackOverflowError` around the call to the deserializer turns the cycle on its own into a rejected input. The error is an `Error`, not an `Exception` [[7]](#references), so it passes through the handlers that applications usually write around `readObject`. Once caught, the thread can continue (see [Recursion and stack depth](../../../runtimes/java/README.md#recursion-and-stack-depth)). A reproduction ([`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md)) deserialized the 112-byte payload of [`java/jdk/turtles`](jdk.md) on Java 8, 11, 17, 21, and 25 with the same outcomes:

- `catch (IOException | ClassNotFoundException e)` and `catch (Exception e)` didn't catch the error, and it left the method.
- In a `ThreadPoolExecutor`, each task passed to `execute()` ended its worker thread, which the pool replaced with a new one. A task passed to `submit()` kept the error in its `Future`, whose `get()` threw `ExecutionException`.
- The error carried 1,024 frames, and `printStackTrace()` wrote about 60,000 characters for each payload.
- With `catch (StackOverflowError e)`, the same thread deserialized 1,000 payloads in a row and then an ordinary stream, at 0.8 to 2.1 ms per payload.

The pool replaces its worker because an error that a task throws ends the worker abruptly [[6]](#references); a thread that isn't part of such a pool stays ended. Each replacement creates a new thread, and each logged trace adds to the log, so an application that lets the error pass pays for every payload in threads or logs. A handler that catches `StackOverflowError` at the call and logs one line avoids both. The *SecureObjectInputStream* of Dietrich et al. does this with a worker thread of the executor framework: the `Future` wraps the error in an `ExecutionException`, which it turns into a security exception [[8]](#references).

The handler doesn't bound the work before the error. In the same reproduction, the handler caught the error of the [amplified](#amplification) payload only after 14 to 25 s of hash code computation. With [a SerialDOS graph](../../serialdos/java/README.md#amplification-with-a-cycle) as the amplified subgraph, a payload of about 1 KB takes 4.7 to 16.8 s (see [Amplification](#amplification)), so an attacker gets work of the same order from a payload thousands of times smaller than the one with the list. Under `toString()`, the heap runs out before the stack. Once the heap is exhausted, threads unrelated to the deserialization also get `OutOfMemoryError` when they request memory. The handler keeps the error from ending threads and filling logs, but doesn't keep the cycle from being used as an amplifier; that needs a filter, [a time limit](#limiting-the-time), or [a memory limit](#limiting-the-memory) as well (see [Handling the error at the limit of the stack](../README.md#handling-the-error-at-the-limit-of-the-stack)).

### Limiting the time

The cycle on its own ends within 51 milliseconds, so a time limit matters only for an [amplified](#amplification) payload. Java offers the same means as for [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time): `hashCode()` doesn't check for interruption, so a timeout that only interrupts the deserializing thread doesn't stop it, and a separate process that is killed after the limit does.

### Limiting the memory

A time limit doesn't bound the heap that `toString()` fills (see [Amplification](#amplification)). Deserializing in a separate process with a heap limit, such as `-Xmx`, keeps the `OutOfMemoryError` inside that process, away from the threads of the application.

### Measures of the serializers

[Rejecting cycles](../README.md#rejecting-cycles), [restricting the classes](../README.md#restricting-the-classes), and [limiting the size of the graph](../README.md#limiting-the-size-of-the-graph) depend on what the serializer offers, and are discussed on each serializer page. With `jdk`, a filter can restrict the classes and limit the size of the graph, but can't reject cycles (see [Mitigation](jdk.md#mitigation) for `jdk`).

## References

1. `java.util.Collection` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
2. `java.util.List` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html>
3. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
4. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
5. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
6. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
7. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
8. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
9. `java.lang.String` source (OpenJDK), field `hash`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/lang/String.java>
10. `java.util.AbstractCollection` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
11. `java.util.concurrent.CopyOnWriteArrayList` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/CopyOnWriteArrayList.java>
