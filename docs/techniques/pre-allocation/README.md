---
title: Pre-Allocation
linkTitle: Pre-Allocation
weight: 30
---

## Summary

*Pre-Allocation* is a technique that makes a deserializer reserve memory for a container, such as an array or the storage of a collection, from a length that the input declares, before the deserializer reads the elements that the length promises. The input can declare a length far beyond the elements it holds. A payload of some tens of bytes can then make the deserializer reserve memory in proportion to the declared length and exhaust the heap of the process [[1]](#references) [[2]](#references).

The weakness behind the technique is the allocation of memory from an untrusted size value that isn't checked against expected limits [[3]](#references). The payloads for Java deserialization published in 2016 declare lengths near the largest array length and hold almost no elements [[2]](#references) [[4]](#references).

## Mechanism

A serializer that rebuilds a container reads its length first, so that it knows how many elements follow. Where the deserializer allocates the storage of the container from that length at once, the memory is reserved before any element is read. The input decides the length, and nothing in the format makes the length match the number of elements that follow [[1]](#references) [[2]](#references).

The input doesn't need to hold the elements. Where the input ends after the length, the deserializer reserves the storage, tries to read the first element, and ends with an error because the input ended. By the time of the error, the storage has already been reserved. Where the input doesn't end but stops arriving, as on a connection that stays open, the deserializer waits for the first element and keeps the storage in use while it waits. The memory reserved grows with the declared length times the size of an element, while the input stays as small as the length and the description of the container.

The containers include arrays recorded in the input and collections whose deserialization creates their storage from a count that they read, such as the size of a list or the number of entries of a hash table [[1]](#references) [[2]](#references). The sections below cover how the attacker makes several such allocations: one after another, and nested.

### Several containers

Where the input holds several containers, the deserializer reaches each container only after it has read the elements of the containers before it. So every container but the last must hold all the elements it declares, and the input grows with the total of their lengths. Only the last container can declare more elements than the input holds.

The left half of the following figure shows a root `r` that refers to three containers `c₁`, `c₂`, and `c₃`. The numbers on the arrows give the order in which the deserializer reaches them.

![A root r that refers to three containers c1, c2, and c3 in turn, and a chain in which n1 refers to n2 and n2 refers to n3](shapes.svg)

Where the root keeps the containers it has read, the memory of `c₁` and `c₂` is still in use when the deserializer reserves the storage of `c₃`. The memory adds up across the containers. A payload with several containers is as large as the elements of every container but the last. So several containers make the input larger, unlike a single container.

### Nesting

Where a container can refer to another container, the first element of a container can be the next container, as `n₁`, `n₂`, and `n₃` in the right half of the figure show. The deserializer reserves the storage of `n₁`, reads its first element, and so reaches `n₂` before it has read anything else of `n₁`. The deserializer follows the chain depth-first, and the storage of every container on the path from `n₁` is in use while it reserves the next one [[2]](#references) [[4]](#references).

No container on the chain needs more than its first element. Each one declares a large length, and the input ends after the length of the last container. The memory reserved is the sum of the storage of the containers on the chain, while the input grows by only the description of one container per level. One of the payloads published for Java nests eight object arrays, each declaring a length near the largest array length, in 114 bytes, and is described as consuming 64 GB of heap [[2]](#references).

The number of levels thus multiplies the memory of a single container without making the input larger in proportion to the memory. A chain of containers needs a container that holds references, so that one container can be an element of another.

## Requirements

Pre-Allocation needs a container whose length the input declares, and a deserializer that reserves the storage of the container from that length before it reads the elements. If the deserializer reserves storage only as elements arrive, the declared length doesn't decide the memory.

The containers can be arrays that the serializer itself rebuilds, or classes whose deserialization code creates their storage from a count read from the input. For nesting, the container must also be able to hold another container as an element, and the deserializer must read an element before the rest of its container.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. `ObjectInputStream` creates an array from the length in the stream before it reads the elements, and so do the `readObject` methods of collections such as `ArrayList` and `HashMap`. See [Pre-Allocation on Java with jdk](java/jdk.md).

Other runtimes and serializers aren't documented yet.

## Impact

One payload can reserve as much of the heap as one container of the largest declared length takes, and a nested payload can reserve the sum along its chain. Where an allocation exceeds the free heap, the deserializer fails without the memory. Where it fits, the memory stays in use until the deserializer ends with the error for the missing elements. On some runtimes, while the heap is nearly full, other threads that request memory can fail too (see [Memory allocation](../../runtimes/java/README.md#memory-allocation) for Java).

How long the memory stays in use depends on when the deserializer ends. If the input ends right after the length, the memory is in use only for a short time. If the input stops arriving instead, the deserializer keeps the memory while it waits for the elements, and payloads that arrive meanwhile add their allocations to it. In a test on Java, three readers that waited for the elements of a payload declaring an array of 8 MiB kept 24 to 25 MiB of a 32 MiB heap in use, and a fourth reader failed for lack of memory (see [Java](java/README.md#readers-that-wait-for-the-elements)).

## Detection

Pre-Allocation can be detected from outside the application (black box) and from inside (white box). From outside, payloads that differ only in the declared length are compared. From inside, the review covers the code that turns a length from the input into an allocation.

### Black-box testing

A black-box test takes the following steps:

1. Confirm that deserialization happens at an entry point, with a well-formed payload of negligible cost (see [Confirming deserialization](../serialdos/README.md#confirming-deserialization)).
2. Send two payloads of the same size that differ only in the declared length of one container: one declares a small length, and the other a length whose storage takes a large part of the expected heap.
3. Compare the two responses.

If only the payload with the large declared length ends in a different error, such as a failure for lack of memory instead of an error for the missing elements, the deserializer likely reserves the storage before it reads the elements. If the responses don't differ, that doesn't prove the opposite, because the application can report both errors the same way. The first test uses a length whose storage the heap can hold, so as not to exhaust the memory of the target.

Where the memory of the server can be observed, a peak of heap usage that grows with the declared length confirms the result. A nested payload is tested the same way, by comparing payloads that differ only in the number of levels.

### White-box review

A white-box review looks for code that reads a length or a count from the input and allocates storage from it. It covers the serializer itself and the deserialization code of every class that the serializer admits. For each place, the review checks whether a limit is checked before the allocation, and whether the limit also covers the allocations of the application's own classes.

## Mitigation

The measures below act on the input, on the allocation from the declared length, on the size of the graph and the input, on the classes, on the memory of the process, and on the requests.

### Not deserializing untrusted data

If untrusted data isn't deserialized with an object-graph serializer, the input can't declare the length of a container that the deserializer creates. The other problems of insecure deserialization go away at the same time (see also [SerialDOS](../serialdos/README.md#not-deserializing-untrusted-data)).

### Growing the storage as elements arrive

A deserializer, or the deserialization code of a class, can reserve storage in steps as the elements arrive, instead of reserving the declared length at once. It starts with a bounded capacity and grows the storage while it reads elements. The memory then grows with the elements that the input holds, and a payload that declares a large length but holds few elements reserves little. Guava, for example, fixed a vulnerability of this kind by removing the eager allocation from a class [[5]](#references).

The measure bounds the memory by the size of the input, not by a fixed limit. An input that holds all the elements it declares still makes the deserializer reserve memory for them, so the measure has to be combined with [limiting the size of the graph and the input](#limiting-the-size-of-the-graph-and-the-input). Growing the storage in steps copies the elements each time it grows, which costs time in proportion to the elements.

### Checking declared lengths before allocation

A deserializer can compare each declared length with a limit before it reserves the storage, and reject the input when the length exceeds the limit [[3]](#references) [[6]](#references). The check stops a single container of a large declared length and every level of a chain whose containers exceed the limit. The limit has to fit the largest container that legitimate data needs.

The check bounds each container separately. Several containers, or a chain of containers, each below the limit, still add up, so the check has to be combined with limits on the number of containers or on the depth. The check covers only the allocations that pass through it. Where a class creates its storage in its own deserialization code, the check covers that storage only if the class asks for it (see [`jdk`](java/jdk.md#checking-declared-lengths-before-allocation) for Java).

### Limiting the size of the graph and the input

Limits on the depth of the graph, the number of objects, and the length of the input bound how many containers a payload reaches. A depth limit bounds the number of levels of a nested payload, whose input is small. A limit on the length of the input bounds the payloads with several containers, because every container but the last must hold its elements.

These limits don't bound the length that one container declares. A single container of a large declared length is small in every measure of the graph and the input, so the limits have to be combined with [checking declared lengths before allocation](#checking-declared-lengths-before-allocation).

### Restricting the classes

An allowlist of classes removes the classes whose deserialization code creates storage from a declared length, where the application doesn't need them. Arrays and the common collections are usually needed, though, and an allowlist that admits them doesn't bound their lengths [[1]](#references) [[2]](#references). A class allowlist is thus a measure against the classes that can't be checked otherwise, not against declared lengths.

### Isolating the deserialization

If the deserialization runs in a separate process with a memory limit, a payload can exhaust the heap of that process but not of the application's process [[3]](#references). The limit bounds every payload, whatever its shape. The separate process has to be replaced or restarted where the runtime doesn't recover once its heap is exhausted, and the request that it served fails.

### Limiting the rate of requests

A limit on how often a client may send requests, or on how many connections it may keep open, bounds how many payloads hold memory at the same time. A payload whose input stops arriving holds its memory as long as the deserializer waits, so a limit on the time to read the input complements the measure. The limits of the measure are the same as for SerialDOS (see [Limiting the rate of requests](../serialdos/README.md#limiting-the-rate-of-requests)).

## References

1. OWASP Foundation, *Deserialization of untrusted data*: <https://community.owasp.org/vulnerabilities/Deserialization_of_untrusted_data>
2. Topolik @ Work, *Java Deserialization DoS - payloads*, 2016: <https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html>
3. MITRE, *CWE-789: Memory Allocation with Excessive Size Value*: <https://cwe.mitre.org/data/definitions/789.html>
4. Tomas Polesovsky, `ois-dos`: <https://github.com/topolik/ois-dos>
5. Guava, *CVE-2018-10237*: <https://github.com/google/guava/wiki/CVE-2018-10237>
6. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
