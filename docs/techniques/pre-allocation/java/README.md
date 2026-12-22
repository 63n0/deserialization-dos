---
title: Pre-Allocation on Java
linkTitle: Java
---

This page covers the part of Pre-Allocation on Java that the runtime alone decides. It describes how much memory a declared length reserves, which lengths HotSpot accepts, how long a reader that waits for the elements keeps its storage, and the measures that concern the runtime. How a serializer reads the lengths, the payload format, and the serializer's own measures are on the page of each serializer.

- [`jdk`](jdk.md) (`java/jdk/pre-allocation`)

## Realization

On Java, the containers of [Pre-Allocation](../README.md#mechanism) are arrays, and collections whose storage is an array. Java allocates an array in one piece, with its length fixed at allocation (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). So code that reads a length and creates an array of that length reserves the whole array before any element arrives.

The [requirements](../README.md#requirements) are met as follows:

- **Declared length**: the length of an array is an `int`, so a container can declare up to `Integer.MAX_VALUE` elements [[1]](#references).
- **Allocation before the elements**: the serializer page names the code that creates arrays from a length in the stream.
- **Nesting**: an array of `Object` can hold other arrays and collections as its elements [[1]](#references).

### Memory per element

The memory that a declared length reserves is proportional to both the length and the size of an element, plus the size of a header. An element of `byte[]` takes 1 B, and an element of `Object[]` holds a reference. In a test on Java 21 and 25 with a heap of 32 MiB, each `Object[]` of 2,097,152 elements added 8 MiB to the heap in use, so each reference took 4 B (see the results of [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md#results); the increments on Java 8 were 6 to 10 MiB).

The storage of a collection follows the size that it declares. An `ArrayList` creates an `Object[]` as long as its size, and a `HashMap` creates a table whose length is the smallest power of two that holds the number of entries at the load factor (see [`jdk`](jdk.md#realization)).

### Lengths near `Integer.MAX_VALUE`

HotSpot, the JVM of OpenJDK, rejects array lengths above an implementation limit that is `Integer.MAX_VALUE` minus the size of the array header, whatever the size of the heap. Such an allocation fails with `OutOfMemoryError` and the message "Requested array size exceeds VM limit" [[2]](#references). The limit is `Integer.MAX_VALUE` minus the size of the array header in 8-byte words, rounded down to the object alignment [[3]](#references) [[4]](#references). It depends on the layout of the header, not on the element type.

The following table shows the results of allocating arrays of lengths near `Integer.MAX_VALUE` with a heap of 32 MiB on Java 8 to 25. `byte[]`, `int[]`, `long[]`, and `Object[]` gave the same results:

| Options | `MAX_VALUE` and `MAX_VALUE - 1` | `MAX_VALUE - 2` | `MAX_VALUE - 3` and below |
|---|---|---|---|
| Default | VM limit | Java heap space | Java heap space |
| `-XX:-UseCompressedClassPointers` | VM limit | VM limit | Java heap space |
| `-XX:ObjectAlignmentInBytes=16` | VM limit | VM limit | Java heap space |

"VM limit" stands for the message `Requested array size exceeds VM limit`. "Java heap space" stands for the message of an allocation that doesn't fit in the heap. On Java 25, `-XX:+UseCompactObjectHeaders` gave the same results as the default. Under the default options, `MAX_VALUE - 2` was the largest length that passed the implementation limit, and the allocation then failed only because the heap of 32 MiB was too small for it.

So a declared length beyond the limit costs the deserializer no memory, and a payload has to declare a length at or below the limit to reserve memory. The array growth computations of the JDK library stop at `Integer.MAX_VALUE - 8` (`SOFT_MAX_ARRAY_LENGTH`), a value that their source describes as chosen conservatively to be smaller than any implementation limit that is likely to be encountered [[5]](#references). The payloads published in 2016 declare that value, which equals `MAX_ARRAY_SIZE` of `ArrayList` in Java 8. With 4-byte references, an `Object[]` of that length takes about 8 GiB. One of these payloads nests eight such `Object[]` in 114 B, and its author describes it as consuming 64 GB of heap [[6]](#references) [[7]](#references).

### Readers that wait for the elements

The storage that a reader has allocated stays in use as long as the reader waits for the elements. In [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md), four threads started one after another. Each thread deserialized the same payload, which declares an `Object[]` of 2,097,152 elements, from its own pipe that stayed open. In a test on Java 8, 21, and 25 with a heap of 32 MiB, the heap in use reached 24 to 25 MiB while the first three readers waited, and the fourth reader failed with `OutOfMemoryError` at once. Once the pipes were closed, the first three readers ended with `EOFException`.

## Mitigation

Whatever the runtime and the serializer, [not deserializing untrusted data](../README.md#not-deserializing-untrusted-data) prevents Pre-Allocation. Where that isn't possible, the application needs to combine the measures below. This page discusses those that concern Java's classes and memory, and the serializer pages discuss the rest.

### Growing the storage as elements arrive

The deserialization code of a class can create its storage with a bounded initial capacity and let it grow as elements arrive. The capacity of an `ArrayList` grows automatically as elements are added [[8]](#references). So a class that reads its elements into an `ArrayList`, without taking its initial capacity from the stream, reserves memory for the elements that the stream holds, not for the length it declares. `InputStream.readNBytes(int)` reads bytes in the same way: the memory it allocates is proportional to the bytes read, and its documentation states that it can be called with very large lengths [[9]](#references). Guava 24.1.1 fixed CVE-2018-10237 by reading the elements of `AtomicDoubleArray` into a builder that grows instead of an array of the declared length (see [Array lengths](../../../runtimes/java/jdk.md#array-lengths)).

In a test on Java 11 to 25 under a heap of 256 MiB, a class that created an `Object[]` of the length that its stream declared failed with `OutOfMemoryError` for a 52 B stream that declared 100,000,000 elements. A class that read the same stream format into an `ArrayList` with an initial capacity of at most 1,024 ended with `OptionalDataException` when the elements ran out, without allocating storage for the declared length (see [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md)).

The measure applies to the classes that an application writes. The arrays that the serializer itself rebuilds and the collections of the JDK keep allocating from the declared length, so the measure has to be combined with the checks of the serializer (see [`jdk`](jdk.md#checking-declared-lengths-before-allocation)).

### Isolating the deserialization

A separate JVM with a bounded heap (`-Xmx`) holds the memory that a payload reserves, so the heap of the application's JVM isn't affected. The separate JVM can be discarded after an `OutOfMemoryError`, or set to exit at the first one with `-XX:+ExitOnOutOfMemoryError` (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). A heap limit bounds every payload, but a container whose storage fits in the heap is still allocated, and held while the reader waits. Rejecting such input before the allocation needs the length check of the serializer.

### Measures of the serializers

**[Checking declared lengths before allocation](jdk.md#checking-declared-lengths-before-allocation)**, **[limiting the size of the graph and the input](jdk.md#limiting-the-size-of-the-graph-and-the-input)**, and **[restricting the classes](jdk.md#restricting-the-classes)** are discussed on the serializer page, because they depend on how the serializer reads the stream.

## References

1. *The Java Language Specification*, Java SE 21, chapter 10, *Arrays*: <https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html>
2. *Understand the OutOfMemoryError Exception* (Java SE Troubleshooting Guide): <https://docs.oracle.com/en/java/javase/21/troubleshoot/troubleshooting-memory-leaks.html>
3. HotSpot, `arrayOop.hpp` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/hotspot/share/oops/arrayOop.hpp>
4. HotSpot, `klass.cpp` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/hotspot/share/oops/klass.cpp>
5. `jdk.internal.util.ArraysSupport` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java>
6. Topolik @ Work, *Java Deserialization DoS - payloads*, 2016: <https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html>
7. Tomas Polesovsky, `ois-dos`, `OISHeapOverflowAttack.java`: <https://github.com/topolik/ois-dos/blob/master/src/main/java/cz/topolik/oisdos/OISHeapOverflowAttack.java>
8. `java.util.ArrayList` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/ArrayList.html>
9. `java.io.InputStream.readNBytes(int)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/InputStream.html#readNBytes(int)>
