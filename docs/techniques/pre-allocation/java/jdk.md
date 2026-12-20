---
title: Pre-Allocation on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/pre-allocation`

`jdk`, the Java built-in serializer (`java.io.ObjectInputStream`), allocates arrays from lengths in the serialization stream. Java array lengths and virtual-machine allocation limits are described in [Pre-Allocation on Java](README.md).

## Realization

The Java serialization stream represents an array with its class descriptor, element count, and element values [[2]](#references). `ObjectInputStream` reads the descriptor and count, allocates the array, and then reads the elements [[1]](#references). If input ends after a large count, the allocation attempt happens before the missing elements cause an end-of-stream failure.

The stream can contain a direct `byte[]` with a large declared length and no element data. It can also contain an `Object[]` whose `byte[]` elements include all their element data. The object array and each child array are allocated as their records are read [[1]](#references) [[2]](#references). The stream containing several arrays includes every child array's contents, so its size grows with the total byte-array lengths.

For nested arrays, the outer array is allocated first, and each inner array is allocated when the stream reaches its element [[1]](#references) [[2]](#references). Deeper graphs combine these allocations across levels, as described under [Nested arrays](../README.md#nested-arrays).

## Reproduction

[dsdos](../../../../tools/java/README.md) generates the single-array stream and tests it in a child JVM. The first command declares a 64 MiB array but gives the stream no element data; the small heap makes the allocation failure observable. The second command deserializes two complete 12 MiB arrays under a 20 MiB heap:

```bash
./dsdos java test java/jdk/pre-allocation --param declared-length=67108864 --memory 32m
./dsdos java test java/jdk/pre-allocation --param count=2 --param declared-length=12582912 --memory 20m
```

`count` is the number of `byte[]` arrays written. With a count of 1, the stream contains the array directly; with a count greater than 1, it contains an `Object[]` root and complete child arrays. The tool limits the total child-array data to 32 MiB. The [Java dsdos Pre-Allocation parameters](../../../../tools/java/README.md#parameters-of-javajdkpre-allocation) are documented separately.

## Impact

A single truncated stream can make `ObjectInputStream` request a large heap allocation before it fails while reading the elements [[1]](#references). Several arrays can use more heap together, but the stream must include their contents so the reader can reach them.

### Observed results

The following results were measured with Eclipse Temurin OpenJDK 21.0.13.1+2 on 64-bit HotSpot in an environment with a 512 MiB memory limit. Each deserialization used the stated `-Xmx` heap limit.

| Stream | Heap limit | Observed result |
|---|---:|---|
| 27-byte stream with `byte[]` length 67,108,864, no elements | 32 MiB | `OutOfMemoryError: Java heap space` |
| Two `byte[]` values, each 12,582,912 bytes, in an `Object[]` | 20 MiB | `OutOfMemoryError: Java heap space` |

With an `ObjectInputFilter` rejecting array lengths above 1,024, the 64 MiB stream was rejected with `InvalidClassException: filter status: REJECTED`. The filter observed the array length before `ObjectInputStream` attempted the allocation.

HotSpot also rejects some array lengths near `Integer.MAX_VALUE` before checking the available heap. Under `-Xmx32m`, allocations of both `byte[]` and `Object[]` produced the following results on the tested build:

| Requested length | Observed result |
|---:|---|
| 2,147,483,647 (`Integer.MAX_VALUE`) | `OutOfMemoryError: Requested array size exceeds VM limit` |
| 2,147,483,646 (`Integer.MAX_VALUE - 1`) | `OutOfMemoryError: Requested array size exceeds VM limit` |
| 2,147,483,645 (`Integer.MAX_VALUE - 2`) | `OutOfMemoryError: Java heap space` |
| 2,147,483,639 (`Integer.MAX_VALUE - 8`) | `OutOfMemoryError: Java heap space` |

The last two requests passed HotSpot's array-size check but couldn't be allocated with a 32 MiB heap. This result doesn't show that either array would fit in a larger heap. OpenJDK's `SOFT_MAX_ARRAY_LENGTH` is `Integer.MAX_VALUE - 8`, but the source describes it as a conservative soft limit for array growth, not the virtual machine's exact size limit [[6]](#references).

## Mitigation

This section covers measures that concern `jdk`. Java-level measures are summarized in [Pre-Allocation on Java](README.md#mitigation). The table lists each measure, where it applies, and how it applies to `jdk`.

| Measure | Where it applies | With `jdk` |
|---|---|---|
| [Not deserializing untrusted data](../README.md#not-deserializing-untrusted-data) | Application | Removes the input path that controls array lengths |
| [Rejecting oversized arrays](../README.md#rejecting-oversized-arrays) | Serializer | `ObjectInputFilter` checks array lengths before allocation |
| [Limiting the object graph and stream](../README.md#limiting-the-object-graph-and-stream) | Serializer | Limits references and bytes; complements a direct array-length limit |
| [Limiting memory](../README.md#limiting-memory) | Application | A separate process with a bounded heap contains allocations that pass the filter |
| [Limiting the rate of requests](../README.md#limiting-the-rate-of-requests) | Application | Reduces repeated attempts; doesn't bound one stream's array lengths |

### Not deserializing untrusted data

Avoiding `ObjectInputStream` for untrusted input prevents stream-controlled array lengths from reaching this serializer. A class allowlist alone isn't a memory limit: an allowed `byte[]` can still have a large length.

### Rejecting oversized arrays

`ObjectInputFilter` can inspect the array class and length before the array is allocated [[1]](#references) [[3]](#references). A filter configured with `maxarray=1048576`, for example, rejects a direct array longer than 1,048,576 elements [[3]](#references) [[4]](#references). The limit needs to match the largest array the entry point needs.

A per-array limit doesn't cap memory used by many accepted arrays. It needs to be combined with limits on internal references and stream bytes; those limits need to reflect the largest legitimate input for the entry point. The `ObjectInputFilter` API was added in Java 9; its pattern filter accepts `maxarray`, `maxrefs`, and `maxbytes` limits. Oracle added serialization filter configuration to JDK 8 update 121 through the `jdk.serialFilter` property [[3]](#references) [[4]](#references) [[5]](#references).

`maxbytes` measures bytes read from the stream, not the requested memory size. It doesn't express a per-array allocation bound and shouldn't replace `maxarray`.

### Limiting the object graph and stream

The pattern options `maxrefs` and `maxbytes` constrain the number of internal references and bytes read [[4]](#references). They can reduce how many arrays a stream reaches, but the deserializer can request memory for a large array after reading its descriptor and length, before it reads element bytes. A direct length check with `maxarray` is needed as well.

### Measures outside `jdk`

**[Limiting memory](README.md#limiting-memory)** bounds the heap of a child JVM with `-Xmx`. The Java-level measure and its limits are described in [Pre-Allocation on Java](README.md#mitigation).

**[Limiting the rate of requests](../README.md#limiting-the-rate-of-requests)** reduces repeated array-allocation attempts. Rate limits don't constrain the memory requested by one accepted stream, so they need to be paired with `maxarray` and a process memory limit.

## References

1. OpenJDK, [`ObjectInputStream.readArray`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java#L2134-L2175).
2. Java Object Serialization Specification, ["6. Object Serialization Stream Protocol"](https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html).
3. Java SE 21 API, [`ObjectInputFilter`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html).
4. Java SE 21 API, [`ObjectInputFilter.Config`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.Config.html).
5. Oracle, ["Java SE Development Kit 8, Update 121 Release Notes: Serialization Filter Configuration"](https://www.oracle.com/java/technologies/javase/8u121-relnotes.html).
6. OpenJDK, [`jdk.internal.util.ArraysSupport`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java).
7. ["Java Deserialization DoS - payloads"](https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html), 2016.
8. [`ois-dos`](https://github.com/topolik/ois-dos), historical Java serialization DoS proof of concept.

## Appendix: Historical ObjectInputStream heap reports

The 2016 blog post and its linked project describe heap-exhaustion reports involving nested `Object[]`, nested `ArrayList` and `HashMap`, and an `ObjectInputStream.readProxyDesc` path [[7]](#references) [[8]](#references). These historical reports use payload shapes different from the direct array streams measured on OpenJDK 21; they don't describe current `jdk` behavior.
