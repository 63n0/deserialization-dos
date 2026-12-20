---
title: SerialDOS on Java with jdk
linkTitle: jdk
---

Identifier: `java/jdk/serialdos`

This page realizes SerialDOS with `jdk`, the serializer built into Java (`java.io.ObjectInputStream`). The node classes, the construction of the graph, and the cycle depend only on the runtime and are described in [SerialDOS on Java](README.md).

## Realization

With `jdk`, the payload is the graph of [SerialDOS on Java](README.md#building-the-graph) written with `java.io.ObjectOutputStream`. Nothing else from the class path is needed.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**: [`ObjectOutputStream`](../../../runtimes/java/jdk.md#how-deserialization-works) writes each collection once and refers back to it afterwards, so a payload of width 2 grows by 56 bytes per level.
- **Child-recursive method**: the `hashCode()` of the [node class](README.md#nodes).
- **Trampoline**: the `readObject` method of a hash-based collection, which puts every element (or key) into a hash table and so calls its `hashCode()` [[5]](#references).

### Trampolines

With `jdk`, the trampoline is a method that `ObjectInputStream` calls while it rebuilds an object. `ObjectInputStream.readObject` invokes the private `readObject` method of every class in the stream that defines one (see [Reading the state](../../../runtimes/java/jdk.md#reading-the-state)). The hash-based collections of the standard library use it to put their elements or keys back into a hash table, and so chain from `ObjectInputStream.readObject` to the `hashCode()` of each node.

A thread dump taken while the original payload [[1]](#references) is being deserialized shows the call path, with `AbstractSet.hashCode` repeated once per level:

```
java.util.AbstractSet.hashCode(AbstractSet.java:124)
...
java.util.AbstractSet.hashCode(AbstractSet.java:124)
java.util.HashMap.hash(HashMap.java:338)
java.util.HashMap.put(HashMap.java:618)
java.util.HashSet.readObject(HashSet.java:354)
...
java.io.ObjectInputStream.readObject(...)
```

The trampolines are the sets `HashSet` and `LinkedHashSet` and the maps `HashMap`, `LinkedHashMap`, `Hashtable`, `Properties`, and `ConcurrentHashMap`. From Java 9, `ImmutableCollections$SetN` and `ImmutableCollections$MapN` are trampolines too: they are written as `java.util.CollSer`, whose `readResolve` creates them anew from their elements. With a map, the nodes are its keys. A class that holds one of these in a field is a trampoline as well, because `ObjectInputStream` rebuilds the field, and runs its `readObject`, while it reads that class. The [`jdk` page](../../../runtimes/java/jdk.md#collections) lists which collections hash, compare, or test equality during deserialization.

In tests on Java 8, 11, 17, 21, and 25, every pair of the six node classes and the six trampolines in [Observed results](#observed-results) deserialized and recursed. The choice matters mainly for [class allowlists](#restricting-the-classes). It also changes the cost by a constant factor: hash-based nodes hash their own elements while they are rebuilt, and list nodes don't.

### Writing the payload

The graph from [SerialDOS on Java](README.md#building-the-graph) is written with `new ObjectOutputStream(out).writeObject(root)`. The stream doesn't record the buckets of a collection, and `readObject` hashes every element again, so the order of construction doesn't matter.

[The cycle](README.md#amplification-with-a-cycle) of *Turtles all the way down* [[2]](#references) adds one collection, called `self` there, that holds the first level of the graph and then itself. With it, the deserialization ends with `StackOverflowError`, but only after every level of the recursion has hashed the whole graph. In the measurements on Java 21, a graph of width 3 and depth 10 with an `ArrayList` as `self` took 4.7 seconds, while the same graph without `self` took 88 ms (see [Observed results](#observed-results)).

A `HashSet` as `self` iterates in the order of the hash codes, so whether it amplifies depends on the shape. With width 2, depth 12 ended in `StackOverflowError` after 27 ms without the amplification, while depth 14 and 16 were amplified.

## Reproduction

dsdos generates the payload and tests it in a child process. The following commands generate the original payload and test a shallow one, other classes, a wider graph, and a cycle:

```bash
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
./dsdos java test java/jdk/serialdos --param node=arraylist --param cycle=self --param width=3 --param depth=10
```

The parameters of dsdos are described in [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkserialdos): `node`, `trampoline`, `width`, `depth`, `cycle`, and `marker` choose the parts of the graph described in [Realization](#realization). `./dsdos java describe java/jdk/serialdos` lists the choices. Other JDK versions can be tested by building the image with another `JDK_VERSION`.

## Impact

Deserializing the payload occupies a thread, and that thread uses a full CPU core. The CPU time grows as $w^n$ for width $w$ and depth $n$, while the payload grows only linearly with the depth. In the [observed results](#observed-results), the peak resident memory of the deserializing process stayed between 39 and 45 MiB at every depth, because the hash code computation holds no memory after it returns. With width 2, each level doubles the time: depth 30 took 46 seconds, and depth 100, a payload of 5,643 bytes, didn't finish within 120 seconds.

### Observed results

All results are from `test` on OpenJDK 21.0.13 (Temurin), in a container limited to one CPU (Intel Xeon @ 2.30 GHz) and 1 GiB of memory, with a heap limit of 512 MiB. The peak resident memory of the deserializing process stayed between 39 and 45 MiB in every run. Times are measured around `readObject`, without the start of the JVM. To run `test` under the same limits, set `DSDOS_DOCKER_CPUS=1` and `DSDOS_DOCKER_MEMORY=1g` for `./dsdos` and keep the default `--memory 512m`; runs that take longer than the default limit of 30 seconds need `--timeout 120`. References are the number that a serialization filter counts for `maxrefs`: objects and back-references, including those to class descriptors.

The original shape, `HashSet` nodes and trampoline with width 2:

| depth | payload (bytes) | references | outcome | time (ms) |
|---:|---:|---:|---|---:|
| 20 | 1,163 | 100 | completed | 134 |
| 22 | 1,275 | 110 | completed | 295 |
| 24 | 1,387 | 120 | completed | 889 |
| 26 | 1,499 | 130 | completed | 3,039 |
| 28 | 1,611 | 140 | completed | 11,761 |
| 30 | 1,723 | 150 | completed | 46,329 |
| 100 | 5,643 | 500 | timeout | > 120,000 |

Java 8u514, 11.0.33, 17.0.21 and 25.0.5 took between 2.7 and 3.1 seconds at depth 26 under the same conditions.

Other node classes, with a `HashSet` trampoline and width 2:

| node | depth 24 (ms) | depth 26 (ms) |
|---|---:|---:|
| `HashSet` | 872 | 3,176 |
| `LinkedHashSet` | 694 | 2,429 |
| `Vector` | 908 | 3,330 |
| `LinkedList` | 250 | 689 |
| `ArrayList` | 189 | 482 |
| `CopyOnWriteArrayList` | 182 | 463 |

With `HashSet` nodes, each trampoline other than `HashSet` (`LinkedHashSet`, `HashMap`, `LinkedHashMap`, `Hashtable`, or `ConcurrentHashMap`) took between 888 and 912 ms at depth 24. At depth 26 they took between 3,090 and 3,201 ms. With `ArrayList` nodes and a `HashMap` trampoline, depth 28 took 1,565 ms and depth 30 took 6,239 ms.

Larger widths, with `HashSet` nodes and trampoline:

| width | depth | payload (bytes) | references | outcome | time (ms) |
|---:|---:|---:|---:|---|---:|
| 4 | 12 | 1,865 | 218 | completed | 473 |
| 4 | 13 | 2,021 | 237 | completed | 1,596 |
| 8 | 8 | 3,581 | 514 | completed | 405 |
| 8 | 9 | 4,057 | 585 | completed | 2,429 |
| 16 | 6 | 8,465 | 1,388 | completed | 379 |
| 16 | 7 | 10,067 | 1,659 | completed | 4,418 |
| 16 | 8 | 11,669 | 1,930 | timeout | > 60,000 |

With the collection that contains itself ([Amplification with a cycle](README.md#amplification-with-a-cycle)) and a `HashSet` trampoline. Each pair of rows compares the same graph with and without the cycle:

| node | width | depth | cycle | payload (bytes) | outcome | time (ms) |
|---|---:|---:|---|---:|---|---:|
| `ArrayList` | 2 | 16 | none | 848 | completed | 87 |
| `ArrayList` | 2 | 16 | self | 870 | `StackOverflowError` | 6,617 |
| `LinkedHashSet` | 2 | 16 | none | 977 | completed | 41 |
| `LinkedHashSet` | 2 | 16 | self | 1,003 | `StackOverflowError` | 12,526 |
| `HashSet` | 2 | 16 | none | 939 | completed | 88 |
| `HashSet` | 2 | 16 | self | 965 | `StackOverflowError` | 16,753 |
| `ArrayList` | 3 | 10 | none | 950 | completed | 88 |
| `ArrayList` | 3 | 10 | self | 972 | `StackOverflowError` | 4,746 |

The amplification of width 3 and depth 10 was the same on the other versions: with the cycle, Java 8, 11, 17, and 25 took between 4.6 and 6.1 seconds; without it, between 64 and 89 ms.

## Mitigation

With `jdk`, two measures hold against every payload: not deserializing untrusted data, and limiting the time of the deserialization in a separate process. A class allowlist and the graph limits of a filter narrow the payloads that pass, but leave some through. The other measures of the technique either can't be applied with `jdk` or concern only the application's own classes.

### Not deserializing untrusted data

Not using `ObjectInputStream` on untrusted input is the only measure that doesn't depend on the shape of the payload. The other measures below each leave some payload through.

### Restricting the classes

A class allowlist with [`ObjectInputFilter`](../../../runtimes/java/jdk.md#type-validation) [[3]](#references) stops the payload only if it admits no pair of a node and a trampoline. Each of these three allowlists lets a payload through:

```
java.util.HashSet;java.util.Map$Entry;!*
java.util.Hashtable;java.util.LinkedList;java.util.Map$Entry;!*
java.util.HashMap;java.util.ArrayList;java.util.Map$Entry;java.lang.Object;!*
```

The first admits the original payload. The second admits `LinkedList` nodes under a `Hashtable` (679 ms at depth 26). The third admits `ArrayList` nodes under a `HashMap` (497 ms at depth 26).

Besides the collections themselves, an allowlist has to admit the classes that each collection shows the filter, and these differ between collections. An attacker picks a pair whose classes, together with these, the allowlist admits:

- Every hash-based class except `ConcurrentHashMap` has the filter check an array of `java.util.Map$Entry` in its `readObject`, which the filter checks by its element type.
- `ArrayList`, `Vector`, and `CopyOnWriteArrayList` make the filter check an array of `java.lang.Object`. `LinkedList` doesn't.
- `ConcurrentHashMap` shows the filter `ConcurrentHashMap$Segment`, an array of it, and the classes of `ReentrantLock`, which its serialized form contains for compatibility.

Rejecting these array classes doesn't stop the payload. Without `java.util.Map$Entry` or `java.lang.Object`, the preceding allowlists reject the payload, but they also reject every legitimate stream that contains a `HashSet`, a `HashMap`, or an `ArrayList`. In effect, they no longer admit those collections. The allowlist stops SerialDOS only when it admits no hash-based set or map at all, or no collection whose hash code depends on its contents.

### Limiting the size of the graph

JDK Enhancement Proposal (JEP) 290 lets a filter limit the nesting depth (`maxdepth`), the number of references (`maxrefs`), and the size of the stream (`maxbytes`) (see [Complexity limits](../../../runtimes/java/jdk.md#complexity-limits)). Against SerialDOS, `maxdepth` and `maxrefs` bound the work only together, and only when they are lower than ordinary data needs.

To the filter, a payload of depth $n$ is nested $n + 1$ levels deep. A cycle adds one level, and `Vector` nodes double the depth because `Vector` writes its element array as an object. For width 2, the filter counts five references per level (see [Observed results](#observed-results)).

Each limit alone leaves the work unbounded, as these measurements show:

- `maxdepth=10` rejected the original payload but admitted width 16 at depth 9, a 13 KB payload that didn't finish within 20 seconds.
- `maxrefs=1000` admitted the original payload of depth 100, which didn't finish within 20 seconds.

Combined limits bound the work to the largest graph that fits under both, multiplied by the cycle, as these measurements show:

- `maxdepth=10;maxrefs=100` rejected width 8 at depth 9 within 72 ms. Width 3 at depth 8 passed and completed in 29 ms; with a cycle, `ArrayList` nodes of the same shape took 612 ms before `StackOverflowError`.
- `maxdepth=12;maxrefs=200` admitted `ArrayList` nodes of width 4 and depth 10, which completed in 86 ms without a cycle and didn't finish within 60 seconds with one (1,452 bytes).
- `maxdepth=15;maxrefs=500` admitted width 3 at depth 13 with a cycle, which didn't finish within 60 seconds.
- `maxdepth=10;maxrefs=10000` admitted width 16 at depth 9 even without a cycle, which didn't finish within 20 seconds.

Only the first combination kept the cost below one second, and it rejects any stream nested deeper than ten levels or with more than a hundred objects and references. Limits have to be chosen per entry point, from the largest legitimate stream it receives, and checked with a cycle. Catching `StackOverflowError` doesn't bound the work, because the error comes after the work.

A size limit (`maxbytes`) isn't effective. The payload is small, and the inner collections are hashed while the rest of the stream is still being read: with `maxbytes=1500`, the original payload of depth 28 was rejected only after about one second of computation.

An array limit (`maxarray`) has no effect on SerialDOS. The arrays that the collections have checked are sized from their number of elements, so they stay short.

Context-specific filters (`jdk.serialFilterFactory`, JEP 415 [[4]](#references)) make per-entry-point limits practical, because they let an application apply different allowlists and limits to different streams. A factory that merges `maxdepth=10;maxrefs=100` into every stream rejected width 8 at depth 9 and admitted depth 8 on Java 17, 21, and 25. Java 11 has no factory and ignores the property without a warning; there, the same payload completed after 2,261 ms. On Java 8 and 11, a JVM-wide or stream-specific filter is the only option.

The limits bound the work of each stream, not the number of streams. An attacker who stays under them has to send many payloads instead, so the limits are combined with [a limit on the rate of requests](../README.md#limiting-the-rate-of-requests).

### Limiting the time

Deserializing in a separate process that is killed after a time limit bounds the work of every payload by that limit, on every Java version, whatever classes the filter admits. Where the class allowlist and the graph limits can't be made tight enough, this bound is what remains. The measure doesn't depend on `jdk`; [SerialDOS on Java](README.md#limiting-the-time) discusses it together with the in-process alternatives.

Its cost is a process start, or a pool of worker processes, per deserialization, and the objects have to be passed back to the application in another form. A timeout that only interrupts the thread that calls `readObject` doesn't stop the work on any Java version. Like the graph limits, it bounds each payload but not the number of payloads, so the application combines it with [a limit on the rate of requests](../README.md#limiting-the-rate-of-requests).

### Measures that jdk doesn't offer

Two measures of the technique can't be applied with `jdk`.

**[Rejecting shared references](../README.md#rejecting-shared-references)** isn't possible with a filter. `ObjectInputStream` always preserves shared references. The filter is consulted for each back-reference, but without a class, and back-references to class descriptors look the same. In a test on Java 21, a stream of two distinct `HashSet`s with no shared object already produced two such calls, so a filter that rejects back-references rejects almost every stream.

**[Counting the paths](../README.md#counting-the-paths)** isn't possible with a filter either. Each call receives one object, with its class, array length, nesting depth, number of references, and bytes read so far [[3]](#references) (see [Type validation](../../../runtimes/java/jdk.md#type-validation)). Counting the paths would need the whole graph, which only exists after the hash codes have been computed.

### Measures that depend on the runtime

Two measures of the technique concern the classes of the runtime rather than `jdk`, and are discussed in [SerialDOS on Java](README.md#mitigation).

**[Avoiding child-recursive methods](README.md#avoiding-child-recursive-methods)** keeps the application's own classes from serving as nodes. It can't be applied to the standard collections, so it protects only if the filter also rejects them.

**[Keying hash tables by identity](README.md#keying-hash-tables-by-identity)** with `IdentityHashMap` keeps the application's own fields from serving as trampolines, because its deserialization calls no method of its keys. It can't replace `HashSet` or `HashMap` in existing types, so the filter still has to reject those.

## References

1. Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
2. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
3. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
4. JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
5. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
