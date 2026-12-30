---
title: Java
weight: 10
---

This page collects the knowledge about the Java runtime and its standard library that deserialization techniques rely on. Serializers are described on their own pages under [Serializers](#serializers). Classes named without a package are in `java.lang`, `java.util`, or `java.util.concurrent`.

## Object model

Every Java object lives on the heap and is reached through references. Any number of references can point to the same object, so an object graph can share nodes and contain cycles; identity (`==`) determines whether two references point to the same object. A graph with shared nodes can be smaller than the tree of all its paths. A stack of $d$ levels in which every node refers to the same two nodes of the next level has $2d$ nodes, but $2^d$ distinct paths from the top.

Operations defined by recursion over an object's contents, such as hash codes, equality, and string conversion, follow references without regard to identity. Unless an implementation remembers what it has visited, it visits a shared node once per path that leads to it.

## Hashing and equality

`Object.hashCode()` and `Object.equals(Object)` form a contract: objects that are equal must have the same hash code [[1]](#references). Hash tables use the hash code to find a bucket and `equals` to tell entries in the bucket apart.

The collection interfaces define both from the contents [[2]](#references) [[3]](#references) [[4]](#references):

- The hash code of a `Set` is the sum of the hash codes of its elements.
- The hash code of a `List` is computed from the hash codes of its elements in order.
- The hash code of a `Map` is the sum of the hash codes of its entries, each of which combines the hash codes of its key and value.

The implementations of these interfaces compute them on every call by visiting the contents. This holds for `AbstractSet` [[7]](#references), `AbstractList`, `AbstractMap`, and the classes that override them. Among those classes are `Vector`, `Hashtable`, and `CopyOnWriteArrayList`. Collections that implement none of these interfaces, such as `ArrayDeque`, `PriorityQueue`, and the queues of `java.util.concurrent`, keep the `hashCode()` and `equals()` of `Object` and don't look at their contents [[15]](#references).

These implementations neither cache the result, because a collection can change, nor guard against visiting the same element along different paths. The cost of one call is thus the number of paths through the nested collections, not the number of collections. This is what [SerialDOS](../../techniques/serialdos/README.md) relies on.

Classes that can't change can cache their hash code. `String` does: it stores the hash code in a field after the first computation, so hashing the same string again returns the stored value.

There is also a hash code based on identity. `System.identityHashCode` returns the hash code that `Object.hashCode()` would return, even if the class overrides `hashCode()` [[12]](#references), and `==` compares identity. `IdentityHashMap` uses these instead of `hashCode()` and `equals()`, so it calls no method of its keys, and the cost of a key doesn't depend on what the key contains [[13]](#references).

A collection that contains itself has no finite hash code. Calling `hashCode()` on an `ArrayList` that contains itself recurses until the stack overflows (see [Recursion and stack depth](#recursion-and-stack-depth)).

## String conversion and comparison

The `toString()` of a collection builds its text from the `toString()` of every element. `AbstractCollection.toString()` and `AbstractMap.toString()` define it this way [[16]](#references), and the collections that override it, such as `CopyOnWriteArrayList`, do the same.

The conversion guards only against a collection that contains itself directly, which `AbstractCollection` and `AbstractMap` print as `(this Collection)` or `(this Map)` [[8]](#references). Two collections that contain each other aren't guarded against, and converting either recurses until the stack overflows. Some collections don't guard even against containing themselves: in a test on Java 21, `CopyOnWriteArrayList`, `ConcurrentLinkedQueue`, and the list returned by `Collections.synchronizedList` overflowed the stack.

Nothing guards against shared elements either, so each is converted once per path that leads to it. The result is a new string whose length is the sum over all paths, and the conversion consumes memory as well as time. In a stack of 20 levels of two lists, where each list refers to both lists of the next level and holds a one-character marker, the string has 10,485,750 characters.

Comparison isn't recursive by default: `Comparable.compareTo` and `Comparator.compare` are whatever the element classes implement. [Collections](#collections) describes which collections call them.

## Memory allocation

Arrays are allocated in one piece, with their length fixed at allocation, so code that reads a length and then allocates an array of that length reserves the memory before any of the contents arrive. Strings are backed by arrays as well.

When an allocation doesn't fit in the heap (`-Xmx`), the JVM throws `java.lang.OutOfMemoryError` in the thread whose allocation failed [[14]](#references). While the heap is full, that can be any thread, not only the one that filled it, so threads that serve other requests fail as well.

`OutOfMemoryError` is an `Error`, not an `Exception`, but code can catch it, and once the large objects are unreachable the JVM continues normally.

HotSpot, the JVM of OpenJDK, fails two kinds of array allocation immediately, without filling the heap [[17]](#references):

**An array larger than the heap** fails with `OutOfMemoryError` ("Java heap space"), so other threads aren't affected and the next allocation succeeds. A declared length has the largest effect when the array fits: it then holds most of the heap, or several such arrays exhaust it together.

**A length beyond the VM limit**, such as `Integer.MAX_VALUE`, fails with `OutOfMemoryError` ("Requested array size exceeds VM limit") whatever the size of the heap. The limit lies a few elements below `Integer.MAX_VALUE`.

The options in the following table set the size of the heap or change what happens at an `OutOfMemoryError` [[18]](#references).

| Option | Effect |
|---|---|
| `-Xmx`, `-XX:MaxRAMPercentage` | Sets the maximum heap size, in bytes or as a share of the available memory |
| `-XX:+ExitOnOutOfMemoryError` | Exits the JVM at the first `OutOfMemoryError` |
| `-XX:+CrashOnOutOfMemoryError` | Aborts the JVM at the first `OutOfMemoryError` and writes a crash log |
| `-XX:+HeapDumpOnOutOfMemoryError`, `-XX:HeapDumpPath` | Writes a heap dump at the first `OutOfMemoryError`, to the given path |
| `-XX:OnOutOfMemoryError` | Runs the given commands at the first `OutOfMemoryError` |

On HotSpot, the options that react to an `OutOfMemoryError` apply only to errors that the JVM raises [[20]](#references). These include the errors for an array larger than the heap and for a length beyond the VM limit. With `-XX:+ExitOnOutOfMemoryError`, for example, a single array larger than the heap ends the process. An error that library or application code throws with `throw new OutOfMemoryError(...)` isn't covered.

On OpenJ9 0.20.0 and later, `-XX:+ExitOnOutOfMemoryError` also applies only to errors that the VM raises [[21]](#references).

## Recursion and stack depth

Each thread has a fixed stack (`-Xss`, or the size given to the `Thread` constructor). Plain recursion uses one or more frames per level, and when the stack is exhausted the JVM throws `java.lang.StackOverflowError` in that thread. Like `OutOfMemoryError`, it can be caught and the thread can continue.

How deep a recursion can go depends on the stack size and on the size of the frames, which differs between interpreted and compiled code. In a test on Java 21 and 25 with default settings, `hashCode()` of 3,000 nested `ArrayList`s completed and 10,000 overflowed; with `-Xss256k`, 1,000 overflowed.

The depth of the recursion follows the depth of a graph, not its width. A graph that is shallow but wide stays below this limit, and its processing runs to the end.

## Stopping a computation

Java has no safe way to stop a thread from outside. Cancellation is cooperative: `Thread.interrupt()` sets a flag, and the thread stops only if the code it runs reacts to it. The code must check the flag (`Thread.interrupted()`, `isInterrupted()`) or call a method that throws `InterruptedException`, such as `Object.wait`, `Thread.sleep`, or blocking I/O on interruptible channels. A timeout on `Future.get` followed by `Future.cancel(true)` is only an interrupt. Code that computes without blocking and never checks the flag, such as `hashCode()` of the collections, runs on.

`Thread.stop()` stops a thread by throwing `ThreadDeath` into it. It has been deprecated since Java 1.2 because it releases locks in the middle of an update and leaves objects inconsistent [[5]](#references) [[6]](#references). Up to Java 19, it stops even a thread that computes without checking the flag. From Java 20, it always throws `UnsupportedOperationException` [[5]](#references) [[19]](#references).

To bound the computation time reliably, the computation has to run in a separate process, which is terminated at the limit.

## Collections

The standard collections differ in which methods of their elements they call when an element is added or when the collection is built. The paragraphs below go from the collections that hash or compare to those that call nothing.

`HashSet` and `LinkedHashSet` are backed by a `HashMap` [[9]](#references) or `LinkedHashMap` whose keys are the elements. `HashMap`, `LinkedHashMap`, `Hashtable`, and `ConcurrentHashMap` store their entries in an array of buckets chosen by the key's hash code. Adding an element or key calls its `hashCode()`, so building such a collection from $k$ elements hashes each of them once, and through it everything each element contains.

`TreeMap.put`, and so `TreeSet.add`, compares the new key with keys already in the tree. `PriorityQueue` compares its elements both when one is added and when the queue is built from a collection [[10]](#references). A `TreeMap` or `TreeSet` built from a sorted map or set, as by the constructor `TreeMap(SortedMap)`, takes the order as given and builds the tree without comparing [[11]](#references).

`IdentityHashMap` calls no method of its keys (see [Hashing and equality](#hashing-and-equality)). `ArrayList`, `Vector`, and `CopyOnWriteArrayList` store their elements in an array, and `LinkedList` stores them in linked nodes. Adding an element to a list calls no method of the element.

How a serializer rebuilds these collections, and so which of these methods it calls, is described on its page, for example [jdk](jdk.md#collections).

## Serializers

The table below lists the Java serializers that this repository describes.

| Serializer | Class that deserializes | Description |
|---|---|---|
| [`jdk`](jdk.md) | `java.io.ObjectInputStream` | The serialization built into the JDK |

## References

1. `java.lang.Object.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Object.html#hashCode()>
2. `java.util.Set.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
3. `java.util.List.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html#hashCode()>
4. `java.util.Map.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Map.html#hashCode()>
5. `java.lang.Thread.stop()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Thread.html#stop()>
6. *Java Thread Primitive Deprecation*: <https://docs.oracle.com/en/java/javase/21/core/java-thread-primitive-deprecation.html>
7. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
8. `java.util.AbstractCollection` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
9. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
10. `java.util.PriorityQueue` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/PriorityQueue.java>
11. `java.util.TreeMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/TreeMap.java>
12. `java.lang.System.identityHashCode(Object)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/System.html#identityHashCode(java.lang.Object)>
13. `java.util.IdentityHashMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/IdentityHashMap.html>
14. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
15. `java.util.Collection.equals(Object)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html#equals(java.lang.Object)>
16. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
17. *Understand the OutOfMemoryError Exception* (Java SE Troubleshooting Guide): <https://docs.oracle.com/en/java/javase/21/troubleshoot/troubleshooting-memory-leaks.html>
18. *The java Command* (Java SE Tool Reference): <https://docs.oracle.com/en/java/javase/21/docs/specs/man/java.html>
19. JDK-8289610, *Degrade Thread.stop*: <https://bugs.openjdk.org/browse/JDK-8289610>
20. JDK-8257790, *ExitOnOutOfMemoryError doesn't cover OOMEs from Java libraries*: <https://bugs.openjdk.org/browse/JDK-8257790>
21. *What's new in version 0.20.0* (Eclipse OpenJ9): <https://github.com/eclipse-openj9/openj9-docs/blob/master/docs/version0.20.md>
