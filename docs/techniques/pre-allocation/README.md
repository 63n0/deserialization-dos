---
title: Pre-Allocation
weight: 30
---

## Summary

Pre-Allocation makes a deserializer reserve an array using a length from the input before reading its elements. A short or incomplete stream can still request a large array and exhaust heap memory [[1]](#references) [[2]](#references) [[3]](#references).

## Mechanism

The stream supplies an element count, and the deserializer allocates the array before it reads the elements. If the stream ends after the count, the allocation still happens; the later read fails only after memory for the array has been requested [[1]](#references) [[2]](#references).

A single array can make the memory request much larger than the bytes needed to reach its length field. If a stream contains several arrays, the deserializer can request a separate allocation for each as it reads the object graph. The stream still needs enough data to reach later arrays, so it may need more bytes than a truncated stream with one array [[1]](#references) [[2]](#references) [[3]](#references) [[4]](#references).

### Nested arrays

Arrays can contain references to other arrays [[5]](#references). The scope here is arrays represented directly in the input; internal arrays that a class creates from its own collection size are a separate case. A nested graph can combine the allocations of several arrays, and each length is handled when the deserializer reaches that array. Deeper or multi-dimensional graphs add cases about traversal order and cumulative memory, so this is an advanced topic, like amplification with a cycle in [Turtles all the way down](../turtles/README.md#amplification).

## Requirements

The input must control an array length, and the deserializer must act on that length before it has consumed or validated all the corresponding elements. The technique is stopped when the deserializer rejects an excessive length before allocation or otherwise limits the total memory available to the operation.

## Applicability

- Java with `jdk`: direct arrays in the Java serialization stream are allocated from their declared lengths before their elements are read; see [Pre-Allocation on Java with jdk](java/jdk.md).

## Impact

The deserializer can exhaust the heap with a stream that is small compared with the requested array. A single request can make an application slow or unavailable when the allocation leaves too little heap for the rest of the process. Several arrays can add to the total while the deserialized graph retains them.

## Detection

Check whether an input path reaches a deserializer that reconstructs arrays from stream-controlled lengths. Review whether a length limit runs before allocation and whether the limit applies to each array in the stream. In a controlled test, compare the stream size with the requested lengths and observe the deserializer's memory use and failure mode.

## Mitigation

Mitigations can reject oversized arrays, limit how many arrays the input can reach, or contain memory use.

### Not deserializing untrusted data

Avoiding native object deserialization for untrusted input removes this attack path. If an application must accept such input, the remaining measures need limits that run before array allocation.

### Rejecting oversized arrays

A deserialization filter or a check before allocation can reject an array whose declared length exceeds the application's needs. A per-array limit stops one oversized array. If an operation accepts many arrays, their combined size can still exhaust memory.

### Limiting the object graph and stream

Limits on object references and stream bytes can reduce how many arrays an input can reach and how much data it can contain. These limits complement an array-length check; they don't express a per-array allocation bound.

### Limiting memory

Deserializing in a process with a strict memory limit contains the cost of a payload that passes earlier checks. Killing that process after it exceeds its limit protects the caller, but the operation fails and the process must be restarted or replaced.

### Limiting the rate of requests

Rate limits reduce repeated attempts. They don't limit the memory requested by one accepted stream, so combine them with an array-length check and a memory boundary.

## References

1. Java Object Serialization Specification, ["6. Object Serialization Stream Protocol"](https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html).
2. OpenJDK, [`ObjectInputStream.readArray`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java#L2134-L2175).
3. ["Java Deserialization DoS - payloads"](https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html), 2016.
4. OWASP Community, ["Deserialization of untrusted data"](https://community.owasp.org/vulnerabilities/Deserialization_of_untrusted_data).
5. Java Language Specification, ["Chapter 10. Arrays"](https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html).
