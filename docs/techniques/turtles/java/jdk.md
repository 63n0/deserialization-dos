---
title: Turtles all the way down on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/turtles`

This page describes how to realize Turtles all the way down with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The node classes, the construction of the cycle, the amplification, and the error handling depend only on the runtime and are described in [Turtles all the way down on Java](README.md).

## Realization

With `jdk`, the payload is the cycle of [Turtles all the way down on Java](README.md#building-the-cycle) under a hash-based collection, written with `java.io.ObjectOutputStream`. Nothing else from the class path is needed.

The [requirements](../README.md#requirements) are met as follows:

- **Cycle**: the stream grammar assigns a handle to an object before its contents [[1]](#references), so the elements of a collection can point to that collection before its last element has been read.
- **Child-recursive method**: the `hashCode()` of the [node class](README.md#nodes).
- **Trampoline**: the `readObject` method of a hash-based collection, which puts every element (or key) into a hash table and so calls its `hashCode()`.

### Trampolines

The trampolines are the same as for [SerialDOS with jdk](../../serialdos/java/jdk.md#trampolines). They're the `readObject` methods of the hash-based sets and maps of `java.util` and `java.util.concurrent` and of the classes that hold one of them in a field, for example `HashSet`, `HashMap`, and `ConcurrentHashMap`. In a test on Java 21, all 36 pairs of the following six nodes and six trampolines ended in `StackOverflowError`.

- Nodes: `HashSet`, `LinkedHashSet`, `ArrayList`, `LinkedList`, `Vector`, `CopyOnWriteArrayList`
- Trampolines: `HashSet`, `LinkedHashSet`, `HashMap`, `LinkedHashMap`, `Hashtable`, `ConcurrentHashMap`

The trampoline has to lie outside the cycle of references. `ObjectInputStream` restores references depth-first, and a hash-based collection puts each element into its hash table as soon as it has read the element. When a hash-based collection on the cycle computes the hash code of an element, the collection that was started first on the cycle has no elements yet, so the hash code computation ends. The trampoline computes the hash code of the first collection after all the references on the cycle have been read. In a test on Java 21, a `HashSet` that held an `ArrayList` that held the `HashSet` deserialized without an error, and so did a `HashSet` that held itself. Both deserialized without an error because the cycle passes through the trampoline, which is still empty when its elements are hashed.

### Writing the payload

The graph from [Turtles all the way down on Java](README.md#building-the-cycle) is written with `new ObjectOutputStream(out).writeObject(root)`. The collection that contains itself is written once, and its element is a back-reference to it. With an `ArrayList` under a `HashSet`, the stream has 112 bytes; with a `HashSet` under a `HashSet`, 79 bytes. The original payload of Dietrich et al. is an `ArrayList` as a key of a `HashMap` [[3]](#references). Writing the same graph with `ObjectOutputStream` gave 144 bytes in our measurement.

For a payload that uses amplification (see [Amplification](README.md#amplification)), the first collection of the cycle receives a list of many references to the same `Integer` before the next collection. The `Integer` is written once and then as back-references, so each element adds 5 bytes to the stream. The [trampolines](#trampolines) hash their elements, so the payload amplifies the work of `hashCode()`.

## Reproduction

dsdos generates the payload and tests it in a child process. The following commands generate the smallest payload and test it, the original payload, other classes, and a longer cycle:

```bash
./dsdos java generate java/jdk/turtles --out turtles.bin
./dsdos java test java/jdk/turtles
./dsdos java test java/jdk/turtles --param trampoline=hashmap
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
./dsdos java test java/jdk/turtles --param depth=100
./dsdos java test java/jdk/turtles --param count=100000
```

The parameters of dsdos are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkturtles): `node` and `trampoline` choose the classes described in [Realization](#realization), `depth` is the number of nodes in the cycle, and `count` is the length of the list that the [amplification](#writing-the-payload) puts before it. [`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) deserializes the same payload in the ways an application commonly calls `readObject`.

## Impact

For a payload that is only a cycle, deserializing the payload throws `StackOverflowError` from `readObject` within 51 milliseconds. The time and the memory don't grow with a longer cycle, and the outcome depends on the error handling of the application (see [Handling the error at the stack limit](README.md#handling-the-error-at-the-stack-limit)). For a payload that uses amplification, the time grows roughly in proportion to the length of the list, and with a list of a million elements the error comes after 13.6 s.

### Observed results

All results are from `test` with the default parameters of the wrapper, in a container limited to two CPUs (Intel Xeon) and 2 GiB of memory, with a heap limit of 512 MiB and the default stack size. The peak resident memory of the deserializing process stayed below 45 MiB. Times are measured around `readObject`, without the start of the JVM, and include the creation of the error. References are the number that a serialization filter counts for `maxrefs`.

An `ArrayList` or a `HashSet` cycle under a `HashSet` trampoline, on OpenJDK 21.0.13 (Temurin):

| node | nodes in the cycle | payload (bytes) | internal references | outcome | time (ms) |
|---|---:|---:|---:|---|---:|
| `ArrayList` | 1 | 112 | 5 | `StackOverflowError` | 23 to 32 |
| `ArrayList` | 10 | 265 | 14 | `StackOverflowError` | 24 |
| `ArrayList` | 100 | 1,795 | 104 | `StackOverflowError` | 27 |
| `HashSet` | 1 | 79 | 4 | `StackOverflowError` | 31 |

The other versions gave the same outcome for `ArrayList` and `HashSet` cycles of 1 and 100 nodes, in 14 to 51 ms. They were Java 8u514, 11.0.33, 17.0.21, and 25.0.5. Over all 36 pairs of node and trampoline classes on Java 21, the time was between 23 and 41 ms. The payload was largest with `ConcurrentHashMap` as the trampoline, at 1,054 to 1,172 bytes. Its serialized form contains segments and locks for compatibility [[4]](#references).

With the amplification, an `ArrayList` that refers to itself under a `HashSet` trampoline, on OpenJDK 21.0.13 (Temurin):

| list length | payload (bytes) | outcome | time (ms) |
|---:|---:|---|---:|
| 0 | 112 | `StackOverflowError` | 24 |
| 1,000 | 5,201 | `StackOverflowError` | 44 to 45 |
| 10,000 | 50,201 | `StackOverflowError` | 134 to 139 |
| 100,000 | 500,201 | `StackOverflowError` | 980 to 982 |
| 1,000,000 | 5,000,201 | `StackOverflowError` | 13,638 to 13,675 |

The time grew in proportion to the length of the list once the list dominated it. On the same runtime, hashing a list of a million elements took about 0.9 ms once, so deserialization took about 15,000 times as long as hashing the list once.

## Mitigation

Besides [not deserializing untrusted data](../README.md#not-deserializing-untrusted-data), the following measures apply to `jdk`. A class allowlist stops the technique if it admits no node or no trampoline. A depth limit stops it only at a value that also rejects ordinary data with nested structure. A filter can't reject only the graphs that contain a cycle of references. Limits on the references and arrays bound an amplification with a long list, but not one with a SerialDOS graph, and catching `StackOverflowError` bounds neither. The measures that concern the runtime, above all error handling, are discussed in [Turtles all the way down on Java](README.md#mitigation).

### Restricting the classes

A class allowlist with `ObjectInputFilter` stops the payload only if it admits no pair of a node and a trampoline, as for [SerialDOS with jdk](../../serialdos/java/jdk.md#restricting-the-classes), and the same allowlists can let it through. One class can be both: in a test on Java 21, the allowlist `java.util.HashSet;java.util.Map$Entry;!*` admitted a `HashSet` that contains itself under a `HashSet` root, which ended in `StackOverflowError`.

### Limiting the size of the graph

A value of `maxrefs` that admits ordinary data doesn't stop the payload. Stopping it with `maxdepth` takes a value of 2 or lower. The filter counts the reference back to the first node one level below the collection that holds it, so the smallest payload is nested three levels deep and has four internal references with a `HashSet` node and five with an `ArrayList` node. In tests on Java 21, `maxdepth=3;maxrefs=5` admitted the payloads of depth 1, and `maxrefs=4` admitted the one with a `HashSet` node. `maxdepth=2` rejected every payload of `java/jdk/turtles`, but it also rejects any stream in which a collection inside the root holds another collection, such as a map whose values are lists of numbers.

Each collection added to the cycle makes the nesting one level deeper. The attacker needs no more than one collection, so the cycle is nested three levels deep, and a limit on the depth of the graph of three or more lets the payload through. The smallest payloads have 79 and 112 bytes, so a limit on the size of the stream doesn't stop them either.

The amplification with a long list described in [Writing the payload](#writing-the-payload) is bounded by `maxrefs` and `maxarray`, because each element is a reference and `ArrayList` checks the length of its array with the filter. The tests used a list of 10,000 elements on Java 21:

- `maxrefs=1000` and `maxarray=1000` each rejected the payload within 30 ms.
- `maxrefs=100000` admitted it, and it ended in `StackOverflowError` after 138 ms.

A SerialDOS graph as the amplified subgraph stays under such limits, as [SerialDOS with jdk](../../serialdos/java/jdk.md#limiting-the-size-of-the-graph) shows for the cycle.

### Measures that jdk doesn't offer

One measure of the technique can't be applied with `jdk`.

**[Rejecting references to objects under reconstruction](../README.md#rejecting-references-to-objects-under-reconstruction)** isn't possible with a filter. `ObjectInputStream` always resolves back-references, including those to an object under reconstruction. A filter may be called without a class [[2]](#references), and `ObjectInputStream` calls it that way for each back-reference, as [SerialDOS with jdk](../../serialdos/java/jdk.md#measures-that-jdk-doesnt-offer) describes. It can't tell a back-reference to the first node of a cycle from one to a completed object or to a class descriptor.

### Measures that depend on the runtime

Five measures of the technique concern the classes of the runtime or the application rather than `jdk`, and are discussed in [Turtles all the way down on Java](README.md#mitigation).

**[Guarding child-recursive methods against cycles](README.md#guarding-child-recursive-methods-against-cycles)** makes the application's own classes unusable as nodes. It can't be applied to the standard collections, so nodes made of standard collections are stopped only if the filter restricts the classes.

**[Keying hash tables by identity](README.md#keying-hash-tables-by-identity)** keeps the application's own classes that use `IdentityHashMap` in place of a hash-based collection in a field from serving as trampolines, but not the hash-based collections of `java.util`.

**[Handling the error at the stack limit](README.md#handling-the-error-at-the-stack-limit)** catches `StackOverflowError` around `readObject`. A payload that is only a cycle can then be handled as a failed deserialization without ending a thread. For a payload that uses amplification, most of the work comes before the error, so catching it doesn't limit the load that occurs before the error.

**[Limiting the time](README.md#limiting-the-time)** stops a payload that uses amplification without waiting for the error. A payload that is only a cycle ends with an error within 51 milliseconds, so a time limit doesn't apply to it.

**[Isolating the deserialization](README.md#isolating-the-deserialization)** deserializes in a separate process with a limited heap. If the amplified heap usage of `toString()` causes `OutOfMemoryError`, the error doesn't reach the threads of the application.

## References

1. *Java Object Serialization Specification*, section 6.4, *Grammar for the Stream Format*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
3. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, section 2.2: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
4. `java.util.concurrent.ConcurrentHashMap` source (OpenJDK), methods `writeObject` and `readObject`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/ConcurrentHashMap.java>
