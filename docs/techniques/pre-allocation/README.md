---
title: Pre-Allocation
weight: 30
---

## Summary

Pre-Allocation occurs when a deserializer requests memory for an array using a length from the input before reading its elements. A short or incomplete stream can still request a large array and exhaust heap memory [[1]](#references) [[2]](#references) [[3]](#references).

## Mechanism

The stream supplies an element count, and the deserializer allocates the array before it reads the elements. If the stream ends after the count, the allocation still happens; the later read fails only after memory for the array has been requested [[1]](#references) [[2]](#references).

A single array can make the memory request much larger than the bytes needed to reach its length field. If a stream contains several arrays, the deserializer can request a separate allocation for each as it reads the stream and reconstructs the object graph. The stream still needs enough data to reach later arrays, so it may need more bytes than a truncated stream with one array [[1]](#references) [[2]](#references) [[3]](#references) [[4]](#references).

### Nested arrays

Arrays can contain references to other arrays [[5]](#references). Arrays recorded directly in the input differ from backing arrays that collection implementations create from their element counts [[4]](#references). In a nested graph, the outer array is allocated first, followed by inner arrays as the stream reaches their elements. For nested arrays, consider the order in which the deserializer reaches each array and the total memory allocated for arrays at every level [[1]](#references) [[5]](#references).

## Requirements

Pre-Allocation applies when the input determines an array length and the deserializer allocates from that length before consuming or validating the corresponding elements.

## Applicability

- Java with `jdk`: direct arrays in the Java serialization stream are allocated from their declared lengths before their elements are read [[1]](#references) [[2]](#references); see [Pre-Allocation on Java with jdk](java/jdk.md).

## Impact

The deserializer can exhaust the heap with a small stream that requests a large array. A single large array allocation can leave too little heap for the rest of the process, making the application slow or unavailable. If the deserialized graph retains several arrays, their allocations add to the total heap use.

## Detection

Check whether an input path reaches a deserializer that reconstructs arrays from stream-controlled lengths. Review whether a length limit runs before allocation and whether the limit applies to each array in the stream. When testing in a controlled environment, compare the stream size with the requested lengths and observe the deserializer's memory use and failure mode.

## Mitigation

Mitigations can reject input, limit array counts and lengths, limit memory use, and limit request rates.

### Not deserializing untrusted data

Declining untrusted object-serialization streams removes the input path for this technique. If an application must accept such streams, array-length checks need to run before allocation.

### Rejecting oversized arrays

A deserialization filter or a check before allocation can reject an array whose declared length exceeds the application's needs. A per-array limit bounds the declared length of each array. If an operation accepts many arrays, their combined size can still exhaust memory.

### Limiting the object graph and stream

Limits on object references and stream bytes can reduce how many arrays the deserializer reaches and how much data it reads. These limits complement an array-length check; they don't express a per-array allocation bound.

### Limiting memory

Deserializing in a process with a strict memory limit contains the cost of a payload that passes earlier checks. Killing that process after it exceeds its limit protects the caller, but the operation fails and the process must be restarted or replaced.

### Limiting the rate of requests

Rate limits reduce repeated attempts. They don't limit the memory requested by one accepted stream, so they need to be paired with an array-length check and a process memory limit.

## References

1. Java Object Serialization Specification, ["6. Object Serialization Stream Protocol"](https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html).
2. OpenJDK, [`ObjectInputStream.readArray`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java#L2134-L2175).
3. ["Java Deserialization DoS - payloads"](https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html), 2016.
4. OWASP Community, ["Deserialization of untrusted data"](https://community.owasp.org/vulnerabilities/Deserialization_of_untrusted_data).
5. Java Language Specification, ["Chapter 10. Arrays"](https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html).
