---
title: Pre-Allocation on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/pre-allocation`

This page describes how to realize Pre-Allocation with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The memory per element, the lengths that HotSpot accepts, and the measures that concern the runtime are described in [Pre-Allocation on Java](README.md).

## Realization

With `jdk`, the containers are arrays in the stream and collections whose `readObject` creates an array from a size in the stream. No class outside the JDK is needed.

The [requirements](../README.md#requirements) are met as follows:

- **Declared length**: the stream records the length of an array, the size of an `ArrayList`, and the number of entries of a `HashMap`.
- **Allocation before the elements**: `ObjectInputStream` and the `readObject` of these collections create the array from the length before they read the elements. See [Containers](#containers).
- **Nesting**: an element of an `Object[]`, an `ArrayList`, or a `HashMap` is read as an object, which can be another container.

### Containers

The stream represents an array by its class descriptor, the number of elements, and the values of the elements [[1]](#references). `ObjectInputStream.readArray` reads the class descriptor and the length, asks the serialization filter about the array, creates the array with `Array.newInstance`, and only then reads the elements [[2]](#references). The array can be of any type, such as `byte[]` or `Object[]`.

The `readObject` of some collections reads a size and creates an array for it before the elements [[3]](#references) [[4]](#references):

- **`ArrayList`**: reads the field `size`, then creates an `Object[]` of that length.
- **`HashMap`**: reads the number of entries, then creates a table whose length is the smallest power of two not below the number of entries divided by the load factor, at most $2^{30}$.

Both ask `ObjectInputStream` to check the length of that array with the serialization filter before they create it [[3]](#references) [[4]](#references). Other classes of the JDK do the same, and [Array lengths](../../../runtimes/java/jdk.md#array-lengths) lists them.

### Writing the payload

A payload with one container declares a large length, and the stream ends after the length. For example, the stream with a `byte[]` that declares 67,108,864 elements has 27 B, and the same declaration with an `Object[]` has 44 B. `ObjectOutputStream` writes the length of the array that it's given. A stream that declares more elements than it holds is thus written byte by byte from the grammar of the stream, or made by changing the length in a stream that `ObjectOutputStream` wrote [[1]](#references) [[6]](#references).

A payload with several containers holds them under a root `Object[]`. Every container but the last holds all its elements, which can be `null` and take 1 B each in the stream. A payload with four `Object[]` of 2,097,152 elements under a root thus has 6,291,540 B.

In a nested payload, the first element of each container is the next container, and the stream ends after the length of the last one, as in the payloads published in 2016 [[5]](#references) [[6]](#references). Each level adds the description of one container: 10 B for an `Object[]`, whose class descriptor is written once and then referred to by a back-reference. A nested payload of four `Object[]` that each declare 2,097,152 elements has 74 B.

## Reproduction

[dsdos](../../../../tools/java/README.md) generates the payloads and tests them in a child process. The first command generates a payload with one `Object[]` that declares 2,097,152 elements. Under a heap of 64 MiB, the next two commands test a single `byte[]` that declares 67,108,864 elements and a single `ArrayList` that declares 16,777,216 elements. Under a heap of 32 MiB, the last two test four `Object[]` under a root and four nested `Object[]`:

```bash
./dsdos java generate java/jdk/pre-allocation --param declared-length=2097152 --out pre-allocation.bin
./dsdos java test java/jdk/pre-allocation --param node=byte-array --param declared-length=67108864 --memory 64m
./dsdos java test java/jdk/pre-allocation --param node=arraylist --param declared-length=16777216 --memory 64m
./dsdos java test java/jdk/pre-allocation --param declared-length=2097152 --param count=4 --memory 32m
./dsdos java test java/jdk/pre-allocation --param declared-length=2097152 --param depth=4 --memory 32m
```

The parameters are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpre-allocation). `node` selects the class of the containers: `byte-array`, `object-array`, `arraylist`, or `hashmap`. `declared-length` is the length that each container declares, `count` is the number of containers under the root, and `depth` is the number of nested containers (see [Writing the payload](#writing-the-payload)).

## Impact

A single container makes `ObjectInputStream` reserve the memory of the declared length before it fails for lack of elements. Where the array doesn't fit in the heap, the allocation fails at once with `OutOfMemoryError`; because nothing was reserved, later allocations by the application succeed (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). Where the array fits, it stays in use while the reader waits for the elements (see [Readers that wait for the elements](README.md#readers-that-wait-for-the-elements)). Several or nested containers keep every container read before in use, so they can exhaust a heap in which each container alone would fit.

### Observed results

The following results were measured on Java 8, 11, 17, 21, and 25 with a heap of 32 MiB, on Eclipse Temurin (64-bit HotSpot). Each `Object[]` declared 2,097,152 elements, which take 8 MiB:

| Payload | Stream | Result |
|---|---:|---|
| One `Object[]` | 44 B | `EOFException` |
| Three nested `Object[]` | 64 B | `EOFException` |
| Four nested `Object[]` | 74 B | `OutOfMemoryError` |
| Three `Object[]` under a root | 4,194,378 B | `EOFException` |
| Four `Object[]` under a root | 6,291,540 B | `OutOfMemoryError` |

Every Java version gave the same results. Up to three containers fit in the heap together, and the fourth didn't. With four containers, the nested payload had 74 B, while the payload of four containers under a root had 6,291,540 B, because it held the elements of the first three.

Without a filter, a single container of a larger length was enough to make the allocation fail for lack of heap. In a test on Java 21 with a heap of 64 MiB, deserializing a `byte[]` that declared 67,108,864 elements (27 B) ended with `OutOfMemoryError`. So did deserializing an `Object[]` (44 B) or an `ArrayList` (57 B) of 16,777,216 elements, and a `HashMap` of 12,582,912 entries (81 B).

## Mitigation

This section details the measures that concern the serializer `jdk`.

Besides [not deserializing untrusted data](../README.md#not-deserializing-untrusted-data), the measures for `jdk` are as follows:

| Measure of the technique | Where it applies | With `jdk` |
|---|---|---|
| Checking declared lengths before allocation | serializer | `maxarray`; covers the arrays in the stream and the JDK classes that ask for a check |
| Limiting the size of the graph and the input | serializer | `maxdepth` bounds nesting, `maxbytes` bounds several containers |
| Restricting the classes | serializer | rejects classes that allocate without a check; arrays remain |
| Isolating the deserialization | runtime | keeps an exhausted heap away from the application |
| Growing the storage as elements arrive | application classes | applies to the application's own classes |

### Checking declared lengths before allocation

A serialization filter with `maxarray` rejects an array whose length exceeds the limit before `ObjectInputStream` creates it [[2]](#references) [[7]](#references) [[8]](#references). The filter is asked about every array in the stream with its length. It's also asked about the arrays that `ArrayList`, `HashMap`, and the other classes listed under [Array lengths](../../../runtimes/java/jdk.md#array-lengths) ask it to check. In a test on Java 8 to 25, `maxarray=1024` set with `jdk.serialFilter` rejected a container of each class in [Containers](#containers) that declared 67,108,864 elements. The deserialization failed with `InvalidClassException` before the allocation.

A class outside the JDK can't ask for the check, because the method that the JDK classes use isn't public. `maxarray` thus doesn't cover an array that such a class creates in `readObject` from a length that it reads. Guava up to 24.1 created the array of `AtomicDoubleArray` in that way [[9]](#references). In the test under [Array lengths](../../../runtimes/java/jdk.md#array-lengths), a stream that declared 100,000,000 elements exhausted the heap despite `maxarray`.

**A serialization proxy** brings the storage of such a class under `maxarray`. The class writes, through `writeReplace`, a proxy object whose field holds the elements as an `Object[]`, and the proxy rebuilds an instance of the class through `readResolve` [[10]](#references) [[11]](#references). The array is then a field in the stream, and the filter checks its length before `ObjectInputStream` creates it. The class itself has to refuse to be read without the proxy, for example with a `readObject` that throws `InvalidObjectException`. Otherwise an attacker can name the class directly in a stream and bypass the proxy.

In a test on Java 11 to 25 under `maxarray=1000`, a proxy stream that declared an `Object[]` of 100,000,000 elements (115 B) was rejected with `InvalidClassException`. A class that created its array in `readObject` from the same declared length (52 B) ended with `OutOfMemoryError`. A stream that named the proxied class directly (43 B) ended with the `InvalidObjectException` of its `readObject` (see [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md)).

`maxarray` limits each array on its own. Several or nested arrays below the limit add up, so [limiting the size of the graph and the input](#limiting-the-size-of-the-graph-and-the-input) is needed with it.

### Limiting the size of the graph and the input

`maxdepth` limits the depth of the graph, and so the number of levels of a nested payload. `maxbytes` limits the bytes read from the stream, and so the number of complete containers that a payload holds before the last one [[8]](#references). In a test on Java 8 to 25, `maxdepth=3` rejected the payload of four nested `Object[]`. Under `maxdepth=4` or `maxbytes=4194304`, the same payload passed the filter, and the deserialization ended with `OutOfMemoryError`. `maxbytes=4194304` rejected the payload of four `Object[]` under a root.

Neither limit bounds the length that one container declares, because a single container has a depth of 1 and a stream of 27 to 81 B in the tests preceding. The limits complement `maxarray`. A strict `maxdepth` also rejects ordinary data with nested structure.

### Restricting the classes

A class allowlist in a filter rejects the classes whose `readObject` creates storage without asking the filter, such as a class of a library that the application doesn't deserialize. Arrays and collections such as `ArrayList` and `HashMap` usually have to stay in the allowlist, and accepting them doesn't bound their lengths [[5]](#references) [[12]](#references). An allowlist thus has to be combined with `maxarray`.

### Measures that depend on the runtime

**[Isolating the deserialization](README.md#isolating-the-deserialization)** runs the deserialization in a separate JVM with a bounded heap, so that an `OutOfMemoryError` stays in that JVM whatever the shape of the payload.

### Measures that depend on the application's classes

**[Growing the storage as elements arrive](README.md#growing-the-storage-as-elements-arrive)** keeps the application's own classes from reserving the declared length. The arrays in the stream and the collections of the JDK still reserve the declared length, so [checking declared lengths before allocation](#checking-declared-lengths-before-allocation) is still needed.

## Appendix: proxy class descriptors

The 2016 post also published a 9-byte stream that made `ObjectInputStream` create an array for the interfaces of a proxy class descriptor, from a count in the stream [[5]](#references) [[13]](#references). The stream declares `Integer.MAX_VALUE - 8` interfaces. OpenJDK 8 to 25 reject a count above 65,535 before they create the array [[2]](#references). In a test on Java 8 to 25, the stream ended with `InvalidObjectException` ("interface limit exceeded").

## References

1. *Java Object Serialization Specification*, chapter 6, *Object Serialization Stream Protocol*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputStream` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java>
3. `java.util.ArrayList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayList.java>
4. `java.util.HashMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashMap.java>
5. Topolik @ Work, *Java Deserialization DoS - payloads*, 2016: <https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html>
6. Tomas Polesovsky, `ois-dos`, `OISHeapOverflowAttack.java`: <https://github.com/topolik/ois-dos/blob/master/src/main/java/cz/topolik/oisdos/OISHeapOverflowAttack.java>
7. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
8. `java.io.ObjectInputFilter.Config` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.Config.html>
9. Guava, *CVE-2018-10237*: <https://github.com/google/guava/wiki/CVE-2018-10237>
10. *Java Object Serialization Specification*, section 2.5, *The writeReplace Method*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/output.html>
11. *Java Object Serialization Specification*, section 3.7, *The readResolve Method*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/input.html>
12. OWASP Foundation, *Deserialization of untrusted data*: <https://community.owasp.org/vulnerabilities/Deserialization_of_untrusted_data>
13. `ois-dos`, `README.md`: <https://github.com/topolik/ois-dos/blob/master/README.md>
