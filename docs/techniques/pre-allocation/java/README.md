---
title: Pre-Allocation on Java
linkTitle: Java
---

This page covers what Pre-Allocation on Java owes to the runtime alone. The serializer page covers when Java serialization allocates an array from a stream and how to limit that allocation:

- [`jdk`](jdk.md) (`java/jdk/pre-allocation`)

## Realization

Java arrays have a length represented as an `int`, and the language's theoretical upper bound is `Integer.MAX_VALUE` [[1]](#references). A request near that value can still fail earlier: the available heap and the virtual machine's implementation limit constrain whether the array can be allocated.

A multi-dimensional Java array is an array whose elements can refer to other arrays. Each inner array is a separate object with its own length and allocation. Total memory therefore depends on the number of arrays, their element types, and their lengths, not just on the outermost length [[1]](#references).

`Integer.MAX_VALUE - 8` is a soft maximum used by OpenJDK array-growth calculations, not a universal HotSpot allocation limit. OpenJDK documents that the actual implementation limit can depend on virtual-machine characteristics such as the array header [[2]](#references). The [jdk page](jdk.md#observed-results) records the behavior measured near `Integer.MAX_VALUE` on one HotSpot build.

## Mitigation

A process memory boundary concerns the Java runtime and applies to every serializer. The measure below contains memory use when an input passes the serializer's array-length check.

### Limiting memory

**Limiting memory** with a bounded child-process heap contains allocations that pass the filter. The `-Xmx` option limits Java heap use, and the process can be discarded after an `OutOfMemoryError`. A heap limit doesn't impose a per-array length bound, so use the serializer's array-length filter as well.

## References

1. Java Language Specification, ["Chapter 10. Arrays"](https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html).
2. OpenJDK, [`jdk.internal.util.ArraysSupport`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java).
