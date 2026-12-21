---
title: Pre-Allocation on Java
linkTitle: Java
---

This page covers the part of Pre-Allocation on Java that the runtime alone decides: how much memory a declared length reserves, which lengths the virtual machine accepts, how containers nest, and the measures that concern the runtime. How a serializer reads the lengths, the payload format, and the serializer's own measures are on the page of each serializer.

- [`jdk`](jdk.md) (`java/jdk/pre-allocation`)

## Realization

On Java, the containers of [Pre-Allocation](../README.md#mechanism) are arrays, and collections whose storage is an array. Java allocates an array in one piece, with its length fixed at allocation (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). So code that reads a length and creates an array of that length reserves the whole array before any element arrives.

The [requirements](../README.md#requirements) are met as follows:

- **Declared length**: the length of an array is an `int`, so a container can declare up to `Integer.MAX_VALUE` elements [[1]](#references).
- **Allocation before the elements**: the serializer page names the code that creates arrays from a length in the stream.
- **Nesting**: an array of `Object` can hold other arrays and collections as its elements [[1]](#references).

### Memory per element

The memory that a declared length reserves is the length times the size of an element, plus a header. An element of `byte[]` takes one byte, and an element of `Object[]` holds a reference. In a test on Java 21 and 25 with a heap of 32 MiB, each `Object[]` of 2,097,152 elements added 8 MiB to the heap in use, 4 bytes per reference (see [Readers that wait for the elements](#readers-that-wait-for-the-elements)).

The storage of a collection follows the size that it declares. An `ArrayList` creates an `Object[]` as long as its size, and a `HashMap` creates a table whose length is the smallest power of two that holds the number of entries at the load factor (see [`jdk`](jdk.md#realization)).

### Lengths near `Integer.MAX_VALUE`

HotSpot, the JVM of OpenJDK, rejects array lengths above an implementation limit a few elements below `Integer.MAX_VALUE`, whatever the size of the heap. Such an allocation fails with `OutOfMemoryError` and the message "Requested array size exceeds VM limit" [[2]](#references). The limit is `Integer.MAX_VALUE` minus the size of the array header in 8-byte words, rounded down to the object alignment [[3]](#references) [[4]](#references). It depends on the layout of the header, not on the element type.

The following table shows the results of allocating arrays of lengths near `Integer.MAX_VALUE` with a heap of 32 MiB on Java 8 to 25. `byte[]`, `int[]`, `long[]`, and `Object[]` gave the same results:

| Options | `MAX_VALUE` and `MAX_VALUE - 1` | `MAX_VALUE - 2` | `MAX_VALUE - 3` and below |
|---|---|---|---|
| Default | VM limit | Java heap space | Java heap space |
| `-XX:-UseCompressedClassPointers` | VM limit | VM limit | Java heap space |
| `-XX:ObjectAlignmentInBytes=16` | VM limit | VM limit | Java heap space |

"VM limit" stands for the message `Requested array size exceeds VM limit`. "Java heap space" stands for the message of an allocation that doesn't fit in the heap. On Java 25, `-XX:+UseCompactObjectHeaders` gave the same results as the default. Under the default options, `MAX_VALUE - 2` was the largest length that passed the implementation limit, and the allocation then failed only because the heap of 32 MiB was too small for it.

So a declared length beyond the limit costs the deserializer no memory, and a payload that is to reserve memory declares a length at or below the limit. The array growth computations of the JDK library stop at `Integer.MAX_VALUE - 8` (`SOFT_MAX_ARRAY_LENGTH`), a value that their source describes as chosen conservatively to be smaller than any implementation limit that is likely to be encountered [[5]](#references). The payloads published in 2016 declare that value (`MAX_ARRAY_SIZE` of `ArrayList` in Java 8), so each `Object[]` of them takes about 8 GB [[6]](#references) [[7]](#references).

### Readers that wait for the elements

The storage that a reader has allocated stays in use as long as the reader waits for the elements. [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) deserialized, in four threads one after another, a payload that declares an `Object[]` of 2,097,152 elements, each from a pipe that stayed open. In a test on Java 8, 21, and 25 with a heap of 32 MiB, the heap in use reached 24 to 25 MiB while the first three readers waited, and the fourth reader failed with `OutOfMemoryError` at once. Once the pipes were closed, the first three readers ended with `EOFException`.

## Mitigation

Whatever the runtime and the serializer, [not deserializing untrusted data](../README.md#not-deserializing-untrusted-data) prevents Pre-Allocation. Where that isn't possible, the measures below apply. This page discusses those that concern Java's classes and memory, and the serializer pages discuss the rest.

### Growing the storage as elements arrive

The deserialization code of a class can create its storage with a bounded initial capacity and let it grow as elements arrive. The capacity of an `ArrayList` grows automatically as elements are added [[9]](#references), so a class that reads its elements into an `ArrayList` reserves memory for the elements that the stream holds, not for the length it declares. `InputStream.readNBytes(int)` reads bytes in the same way: the memory it allocates is proportional to the bytes read, and its documentation states that it can be called with very large lengths [[8]](#references). Guava 24.1.1 fixed CVE-2018-10237 by reading the elements of `AtomicDoubleArray` into a builder that grows instead of an array of the declared length (see [Array lengths](../../../runtimes/java/jdk.md#array-lengths)).

In a test on Java 11 to 25 under a heap of 256 MiB, a class that created an `Object[]` of the length that its stream declared failed with `OutOfMemoryError` for a 52-byte stream that declared 100,000,000 elements. A class that read the same form into an `ArrayList` with a capacity of at most 1,024 ended with `OptionalDataException` at the end of the elements, without the allocation (see [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md)).

The measure applies to the classes that an application writes. The arrays that the serializer itself rebuilds and the collections of the JDK keep allocating from the declared length, so the measure has to be combined with the checks of the serializer (see [`jdk`](jdk.md#checking-declared-lengths-before-allocation)).

### Isolating the deserialization

A separate JVM with a bounded heap (`-Xmx`) holds the memory that a payload reserves, so the application's JVM keeps its heap. The separate JVM can be discarded after an `OutOfMemoryError`, or set to exit at the first one with `-XX:+ExitOnOutOfMemoryError` (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). A heap limit bounds every payload, but it doesn't reject a single container whose length fits; the length check of the serializer is needed to reject the input before allocation.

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
8. `java.io.InputStream.readNBytes(int)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/InputStream.html#readNBytes(int)>
9. `java.util.ArrayList` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/ArrayList.html>
