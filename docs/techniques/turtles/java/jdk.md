---
title: Turtles all the way down on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/turtles`

This page describes how to realize Turtles all the way down with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The node classes, the construction of the cycle, the amplification, and the error handling depend only on the runtime and are described in [Turtles all the way down on Java](README.md).

## Realization

With `jdk`, the payload is the cycle of [Turtles all the way down on Java](README.md#building-the-cycle) under a hash-based collection, written with `java.io.ObjectOutputStream`. Nothing else from the class path is needed.

The [requirements](../README.md#requirements) are met as follows:

- **Cycle**: the elements of a collection can point to the collection under reconstruction with a back-reference.
- **Child-recursive method**: the `hashCode()` or `toString()` of the [node class](README.md#nodes).
- **Trampoline**: a `readObject` method that calls `hashCode()` or `toString()` on an object it reads. See [Trampolines](#trampolines).

The stream grammar has `ObjectInputStream` assign a handle to an object before it reads the elements or fields of the object [[1]](#references). So an element can point to the collection under reconstruction with a back-reference.

### Trampolines

The trampolines are the same as for [SerialDOS with jdk](../../serialdos/java/jdk.md#trampolines). The `readObject` methods of classes such as `HashSet`, `HashMap`, and `ConcurrentHashMap` can serve as trampolines. A class that holds a hash-based set or map in a field can serve as a trampoline too. These put the elements (or keys) into a hash table and so call their `hashCode()`.

There are trampolines for `toString()` too. For example, combining `XString` with an `ArrayDeque` node lets the `readObject` of a hash-based collection call `toString()` of the node [[3]](#references).

The trampoline normally lies outside the cycle (see [Cycle](../README.md#cycle)).

### Writing the payload

The graph from [Turtles all the way down on Java](README.md#building-the-cycle) is written with the following code:

```java
ObjectOutputStream out = new ObjectOutputStream(stream);
out.writeObject(root);
```

The collection that contains itself is written once, and its element is a back-reference to it. For example, the stream with an `ArrayList` that contains itself under a `HashSet` has 112 bytes.

For a payload that uses amplification (see [Amplification](README.md#amplification)), the first collection on the cycle refers to the amplified subgraph before the next collection on the path (the collection itself if the cycle has one collection). In [dsdos](../../../../tools/java/README.md), the amplified subgraph is a list of many references to the same `Integer`. The `Integer` is written once and then as back-references, so each element adds 5 bytes to the stream. The trampolines of [dsdos](../../../../tools/java/README.md) are hash-based collections that hash their elements, so the payload amplifies the work of `hashCode()`.

## Reproduction

[dsdos](../../../../tools/java/README.md) generates the payloads and tests them in a child process. The first command generates a payload that is only a cycle of one node. The other commands test, in order, the following payloads: a payload that is only a cycle of one node; the payload of the paper; another node and trampoline; a payload with 100 nodes on the cycle; and a payload that uses amplification.

```bash
./dsdos java generate java/jdk/turtles --out turtles.bin
./dsdos java test java/jdk/turtles
./dsdos java test java/jdk/turtles --param trampoline=hashmap
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
./dsdos java test java/jdk/turtles --param depth=100
./dsdos java test java/jdk/turtles --param count=100000
```

The parameters are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkturtles). `node` and `trampoline` select the classes. `depth` is the number of nodes on the cycle, and `count` is the number of elements of the list used as the amplified subgraph (see [Writing the payload](#writing-the-payload)). [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) deserializes a payload that is only a cycle of one node. It calls `readObject` in the ways that applications commonly use, such as try–catch and thread pools.

## Impact

In the tests, `readObject` threw `StackOverflowError` within 51 milliseconds for a payload that is only a cycle. Whether that leads to a denial of service depends on the error handling of the application (see [Handling the error at the stack limit](README.md#handling-the-error-at-the-stack-limit)). For a payload that uses amplification, the time grows roughly in proportion to the length of the list, and with a list of a million elements the error comes after 13.6 s.

### Observed results

All results were measured in a container limited to 2 GiB of memory, with a heap limit of 512 MiB and the default stack size. Times are measured around the call to `readObject`, so they exclude the start of the JVM and include building the error.

Payloads that were only a cycle ended in `StackOverflowError` on every version tested, after 14 to 51 ms. The versions tested were Java 8u514, 11.0.33, 17.0.21, 21.0.13, and 25.0.5 (Temurin).

The following are the results for payloads that use amplification, on OpenJDK 21.0.13 (Temurin), with an `ArrayList` that contains itself under a `HashSet` trampoline:

| Elements of the list | Payload (bytes) | Outcome | Time (ms) |
|---:|---:|---|---:|
| 0 | 112 | `StackOverflowError` | 24 |
| 1,000 | 5,201 | `StackOverflowError` | 44 to 45 |
| 10,000 | 50,201 | `StackOverflowError` | 134 to 139 |
| 100,000 | 500,201 | `StackOverflowError` | 980 to 982 |
| 1,000,000 | 5,000,201 | `StackOverflowError` | 13,638 to 13,675 |

Once the hash code computation of the list dominated the time, the time grew in proportion to the length of the list. On the same runtime, hashing a list of a million elements once took about 0.9 ms. The deserialization took about 15,000 times as long as hashing the list once. With a SerialDOS graph as the amplified subgraph, a payload of about 1 KB (870 to 1,003 bytes) took 4.7 to 16.8 s to reach `StackOverflowError`, while the same graph without the cycle finished in 41 to 88 ms (see [SerialDOS with jdk](../../serialdos/java/jdk.md#observed-results)).

## Mitigation

This section details the measures that concern the serializer `jdk`. The measures that concern the runtime or the application are detailed in [Turtles all the way down on Java](README.md#mitigation).

Besides [not deserializing untrusted data](../README.md#not-deserializing-untrusted-data), the measures for `jdk` are as follows:

| Measure of the technique | Where it applies | With `jdk` |
|---|---|---|
| Restricting the classes | serializer | reject every trampoline class or every node class |
| Limiting the size of the graph | serializer | impractical against a payload that is only a cycle; has some effect against amplification |
| Rejecting references to objects under reconstruction | serializer | not available |
| Guarding child-recursive methods against cycles | application classes | works only for the application's own classes |
| Keying hash tables by identity | application classes | works only for the application's own classes |
| Handling the error at the stack limit | application | keeps a payload that is only a cycle from ending threads; doesn't work against amplification |
| Limiting the time | runtime | bounds the load of amplification; the limit needs a separate process |
| Isolating the deserialization | runtime | keeps an exhausted heap away from the application |

### Restricting the classes

If `ObjectInputFilter` rejects either every trampoline class or every node class, the deserialization fails with an exception before any child-recursive method is called (see also [SerialDOS with jdk](../../serialdos/java/jdk.md#restricting-the-classes)). The conditions on the child-recursive method differ between SerialDOS and Turtles all the way down. A filter chosen to reject only the nodes of SerialDOS doesn't necessarily reject the nodes of Turtles all the way down. Some classes, such as `HashSet`, serve as both a node and a trampoline. So a filter that accepts `HashSet` can't reject a payload made only of `HashSet` instances, even if it rejects every other class.

### Limiting the size of the graph

A payload of the same shape as in the paper, an `ArrayList` that refers to itself under a `HashSet`, has a depth of 3 as the filter counts it. So a filter with a `maxdepth` of 3 or more doesn't stop a payload that is only a cycle. Even `maxdepth=2` doesn't stop every such payload. In a test on Java 21, a `HashSet` stream that lists the back-reference to the set itself twice had a depth of 2 and ended in `StackOverflowError` under `maxdepth=2` (see [`examples/java/filter-depth`](../../../../examples/java/filter-depth/README.md)). Only `maxdepth=1`, which rejects every collection that has elements, stopped all the payloads. A strict `maxdepth` rejects ordinary data with nested structure too.

For a payload that uses amplification, limits on the references and arrays have some effect. A list with many elements, described in [Writing the payload](#writing-the-payload), is stopped by `maxrefs` and `maxarray`, because each element is a reference and the `readObject` of `ArrayList` has the filter check the length of its array. A payload with a SerialDOS graph as the amplified subgraph stays under the limits on the references and arrays. A strict limit on the depth of the graph can stop it in some cases, though (see [SerialDOS with jdk](../../serialdos/java/jdk.md#limiting-the-size-of-the-graph)). If the application can catch the `StackOverflowError` of a payload that is only a cycle, the limits need only stop amplification, so they can be larger than limits that also stop a payload that is only a cycle. They still stay small, though. In the measurements of SerialDOS with jdk, only `maxdepth=10;maxrefs=100` kept the cost under one second.

### Measures that jdk doesn't offer

One measure of the technique can't be applied with `jdk`.

**[Rejecting references to objects under reconstruction](../README.md#rejecting-references-to-objects-under-reconstruction)** isn't possible with a filter. `ObjectInputStream` always resolves back-references, including those to an object under reconstruction. A filter may be called without a class [[2]](#references), and `ObjectInputStream` calls it that way for each back-reference, as [SerialDOS with jdk](../../serialdos/java/jdk.md#measures-that-jdk-doesnt-offer) describes. It can't tell a back-reference to the first node of a cycle from one to a completed object or to a class descriptor.

### Measures that depend on the runtime

Five measures of the technique concern the classes of the runtime or the application rather than `jdk`, and are discussed in [Turtles all the way down on Java](README.md#mitigation).

**[Guarding child-recursive methods against cycles](README.md#guarding-child-recursive-methods-against-cycles)** makes the application's own classes unusable as nodes. The collections of the standard library can still be used as nodes, though, so they have to be rejected by [restricting the classes](#restricting-the-classes).

**[Keying hash tables by identity](README.md#keying-hash-tables-by-identity)** keeps those of the application's own classes that use `IdentityHashMap` in their fields from serving as trampolines. Standard collections such as `HashSet` and `HashMap` remain trampolines, though, so [restricting the classes](#restricting-the-classes) is still needed.

**[Handling the error at the stack limit](README.md#handling-the-error-at-the-stack-limit)** catches `StackOverflowError` where `readObject` is called. For a payload that is only a cycle, the error can then be handled as a failed deserialization without ending a thread. For a payload that uses amplification, most of the work comes before the error, so catching it doesn't limit the load that occurs before the error.

**[Limiting the time](README.md#limiting-the-time)** stops a payload that uses amplification without waiting for the error. For a payload that is only a cycle, `readObject` threw `StackOverflowError` within 51 milliseconds in the tests, so such a payload needs no time limit.

**[Isolating the deserialization](README.md#isolating-the-deserialization)** deserializes in a separate process with a limited heap. If the amplified heap usage of `toString()` causes `OutOfMemoryError`, the error doesn't reach the process of the application.

## References

1. *Java Object Serialization Specification*, section 6.4, *Grammar for the Stream Format*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
