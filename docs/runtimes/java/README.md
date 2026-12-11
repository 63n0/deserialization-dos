---
title: Java
weight: 10
---

Knowledge about the Java runtime and its standard library that deserialization techniques rely on. Serializers are described on their own pages under [Serializers](#serializers).

## Object model

Every Java object lives on the heap and is reached through references. Any number of references can point to the same object, so an object graph can share nodes and contain cycles; identity (`==`) tells whether two references point to the same object. A graph with shared nodes can be far smaller than the tree of all its paths. A stack of $n$ levels in which every node refers to the same two nodes of the next level has $2n$ nodes, but $2^n$ distinct paths from the top.

Operations defined by recursion over an object's contents, such as hash codes, equality and string conversion, follow references, not identities. Unless an implementation remembers what it has visited, it visits a shared node once per path that leads to it.

## Hashing and equality

`Object.hashCode()` and `Object.equals(Object)` form a contract: objects that are equal must have the same hash code [[1]](#references). Hash tables use the hash code to find a bucket and `equals` to tell entries in the bucket apart.

The collection interfaces define both from the contents. The hash code of a `java.util.Set` is the sum of the hash codes of its elements; that of a `java.util.List` is computed from the hash codes of its elements in order; that of a `java.util.Map` is the sum of the hash codes of its entries [[2]](#references) [[3]](#references) [[4]](#references). Each entry combines the hash codes of its key and value.

The implementations in `java.util` compute them on every call by visiting the contents. This holds for `AbstractSet` [[7]](#references), `AbstractList`, `AbstractMap` and the classes that override them, such as `Vector`, `Hashtable` and `CopyOnWriteArrayList`.

They neither cache the result, because a collection can change, nor guard against visiting the same element along different paths. The cost of one call is thus the number of paths through the nested collections, not the number of collections. This is what [SerialDOS](../../techniques/serialdos/README.md) exploits.

Classes that cannot change can cache their hash code. `String` does: it stores the hash code in a field after the first computation, so hashing the same string again is cheap.

Identity has a hash code of its own. `System.identityHashCode` returns the hash code that `Object.hashCode()` would return, even if the class overrides `hashCode()` [[12]](#references), and `==` compares identity. `IdentityHashMap` uses these instead of `hashCode()` and `equals()`, so it calls no method of its keys, and the cost of a key does not depend on what the key contains [[13]](#references).

A collection that contains itself has no finite hash code. Calling `hashCode()` on an `ArrayList` that contains itself recurses until the stack overflows (see [Recursion and stack depth](#recursion-and-stack-depth)).

## String conversion and comparison

`toString()` of the collections in `java.util` (`AbstractCollection.toString()`, `AbstractMap.toString()`) is defined by recursion over the contents as well. It guards only against a collection that contains itself directly, which it prints as `(this Collection)` [[8]](#references); it does not guard against shared elements. Its result is a new string whose length is the sum over all paths, so it consumes memory as well as time. The string of a stack of 20 levels of two lists, each referring to both lists of the next level and holding a one-character marker, has 10,485,750 characters.

Comparison is not recursive by default: `Comparable.compareTo` and `Comparator.compare` are whatever the element classes implement. [Collections](#collections) describes which collections call them.

## Memory allocation

Arrays are allocated in one piece, with their length fixed at allocation, so code that reads a length and then allocates an array of that length reserves the memory before any of the contents arrive. Strings are backed by arrays as well.

When an allocation does not fit in the heap (`-Xmx`), the JVM throws `java.lang.OutOfMemoryError` in the thread whose allocation failed [[14]](#references). While the heap is full, that can be any thread, not only the one that filled it, so threads that serve other requests fail as well.

This `Error` is not an `Exception`, but code can catch it, and once the large objects are unreachable the JVM continues normally.

## Recursion and stack depth

Each thread has a fixed stack (`-Xss`, or the size given to the `Thread` constructor). Plain recursion uses one or more frames per level, and when the stack is exhausted the JVM throws `java.lang.StackOverflowError` in that thread. Like `OutOfMemoryError`, it can be caught and the thread can continue.

How deep a recursion can go depends on the stack size and on the size of the frames, which differs between interpreted and compiled code. With default settings, `hashCode()` of 3,000 nested `ArrayList`s completed and 10,000 overflowed on Java 21 and 25; with `-Xss256k`, 1,000 overflowed. A graph that is shallow but wide never comes close to this limit, so such work does not fail on its own.

## Stopping a computation

Java has no safe way to stop a thread from outside. Cancellation is cooperative: `Thread.interrupt()` sets a flag, and the thread stops only if the code it runs reacts to it. The code must check the flag (`Thread.interrupted()`, `isInterrupted()`) or call a method that throws `InterruptedException`, such as `Object.wait`, `Thread.sleep` or blocking I/O on interruptible channels. A timeout on `Future.get` followed by `Future.cancel(true)` is only an interrupt. Code that computes without blocking and never checks the flag, such as `hashCode()` of the collections, runs on.

`Thread.stop()` forced a thread to stop by throwing `ThreadDeath` into it. It has been deprecated since Java 1.2 because it releases locks in the middle of an update and leaves objects inconsistent [[5]](#references) [[6]](#references). It stopped a thread that was computing a hash code on Java 8, 11 and 17, and threw `UnsupportedOperationException` on Java 21 and 25.

The reliable way to bound the time of a computation is to run it in a separate process and terminate that process.

## Collections

The standard collections differ in which methods of their elements they call when an element is added or when the collection is built. The paragraphs below go from the collections that hash or compare to those that call nothing.

`java.util.HashSet` and `LinkedHashSet` are backed by a `HashMap` [[9]](#references) or `LinkedHashMap` whose keys are the elements. `HashMap`, `LinkedHashMap`, `Hashtable` and `ConcurrentHashMap` store their entries in an array of buckets chosen by the key's hash code. Adding an element or key calls its `hashCode()`, so building such a collection from $k$ elements hashes each of them once, and through it everything each element contains.

`TreeMap.put`, and so `TreeSet.add`, compares the new key with keys already in the tree. `PriorityQueue` compares its elements both when one is added and when built from a collection [[10]](#references). A `TreeMap` or `TreeSet` built from a sorted map or set, as by the constructor `TreeMap(SortedMap)`, takes the order as given and builds the tree without comparing [[11]](#references).

`IdentityHashMap` calls no method of its keys (see [Hashing and equality](#hashing-and-equality)). `ArrayList`, `Vector` and `CopyOnWriteArrayList` store their elements in an array, and `LinkedList` stores them in linked nodes. Adding an element to a list calls no method of the element.

How a serializer rebuilds these collections, and so which of these methods it calls, is described on its page, for example [jdk](jdk.md#collections).

## Serializers

- [`jdk`](jdk.md): `java.io.ObjectInputStream`, the serialization built into the JDK.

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
