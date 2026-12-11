---
title: SerialDOS on Java
---

Identifier: `java/jdk/serialdos`

## Realization

On Java, the payload is the graph described in [SerialDOS](README.md#mechanism), built from collections of the standard library with `String` markers and written with `java.io.ObjectOutputStream`. Nothing else from the class path is needed. In the original by Coekaerts, every collection is a `java.util.HashSet` and the width is 2.

The [requirements](README.md#requirements) are met as follows:

- **Many-to-many pattern**: [`ObjectOutputStream`](../../runtimes/java/jdk.md#how-deserialization-works) writes each collection once and refers back to it afterwards, so a payload of width 2 grows by about 57 bytes per level.
- **Child-recursive method**: the `hashCode()` of the node class. The `Set` and `List` contracts define the hash code from the contents, and the implementations in `java.util` compute it on every call by visiting the elements (see [Hashing and equality](../../runtimes/java/README.md#hashing-and-equality)). `HashSet`, `LinkedHashSet`, `ArrayList`, `LinkedList`, `Vector` and `java.util.concurrent.CopyOnWriteArrayList` all work as nodes.
- **Trampoline**: the `readObject` method of a hash-based collection, which puts every element (or key) into a hash table and so calls its `hashCode()` (see [Callbacks during reconstruction](../../runtimes/java/jdk.md#callbacks-during-reconstruction)). `HashSet`, `LinkedHashSet`, `HashMap`, `LinkedHashMap`, `Hashtable` and `java.util.concurrent.ConcurrentHashMap` all work as the trampoline; with a map, the nodes are its keys.

Every pair of these node and trampoline classes deserializes and recurses on Java 8, 11, 17, 21 and 25. The choice matters for two reasons. First, the classes that a [filter](../../runtimes/java/jdk.md#type-validation) sees differ, so an attacker can pick a pair that a given allowlist admits:

- Every hash-based class except `ConcurrentHashMap` validates an array of `java.util.Map$Entry` in its `readObject`, and the filter checks that array against the pattern by its element type.
- `ArrayList`, `Vector` and `CopyOnWriteArrayList` make the filter check an array of `java.lang.Object`. `LinkedList` does not.
- `ConcurrentHashMap` brings `ConcurrentHashMap$Segment`, an array of it, and the classes of `java.util.concurrent.locks.ReentrantLock`, which its serialized form contains for compatibility.
- `Vector` writes its element array as an object, which doubles the nesting depth and the number of references the filter counts.

Second, the cost differs by a constant factor. When the nodes are hash-based, every nested `readObject` also hashes its own elements as it is rebuilt; when they are lists, only the trampoline at the root does. Counting every `hashCode()` call made while deserializing `HashSet` graphs of width 2 and depth 1 to 16 gave a total that doubles with each level, at about `9 × 2^n` calls for depth `n`. This is a constant factor more than the call tree of the root alone, which Dietrich et al. count as `5 × 2^(n−1) − 2`.

A thread dump taken while the original payload is being deserialized shows the call path, with `AbstractSet.hashCode` repeated once per level:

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

## Reproduction

```bash
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
```

`depth` is the number of levels (default 100), `width` the number of collections per level (default 2), `node` the class of the collections in the levels and `trampoline` the class of the root; `./dsdos java describe java/jdk/serialdos` lists the choices. Other JDK versions can be tested by building the image with another `JDK_VERSION`; see the [Java tool](../../../tools/java/README.md).

## Impact

Deserializing the payload keeps one thread busy computing hash codes. The time grows as `width^depth`, and memory use stays flat. `readObject` neither throws nor returns for any practical size, and nothing is logged.

### Observed results

All results are from `test` on OpenJDK 21.0.13 (Temurin), in a container limited to one CPU (Intel Xeon @ 2.30 GHz) and 1 GiB of memory, with a heap limit of 512 MiB. The peak resident memory of the deserializing process stayed between 39 and 45 MiB in every run.

The original shape, `HashSet` nodes and trampoline with width 2:

| depth | payload (bytes) | outcome | time (ms) |
|---:|---:|---|---:|
| 20 | 1,184 | completed | 134 |
| 22 | 1,298 | completed | 295 |
| 24 | 1,412 | completed | 889 |
| 26 | 1,526 | completed | 3,039 |
| 28 | 1,640 | completed | 11,761 |
| 30 | 1,754 | completed | 46,329 |
| 100 | 5,744 | timeout | > 120,000 |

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

With `HashSet` nodes, the trampolines `LinkedHashSet`, `HashMap`, `LinkedHashMap`, `Hashtable` and `ConcurrentHashMap` took between 888 and 912 ms at depth 24 and between 3,090 and 3,201 ms at depth 26. With `ArrayList` nodes and a `HashMap` trampoline, depth 28 took 1,565 ms and depth 30 took 6,239 ms.

Larger widths, with `HashSet` nodes and trampoline:

| width | depth | payload (bytes) | outcome | time (ms) |
|---:|---:|---:|---|---:|
| 4 | 12 | 1,865 | completed | 473 |
| 4 | 13 | 2,021 | completed | 1,596 |
| 8 | 8 | 3,581 | completed | 405 |
| 8 | 9 | 4,057 | completed | 2,429 |
| 16 | 6 | 8,465 | completed | 379 |
| 16 | 7 | 10,067 | completed | 4,418 |
| 16 | 8 | 11,669 | timeout | > 60,000 |

## Mitigation

**Not using `ObjectInputStream` on untrusted input** is the only measure here that does not depend on the shape of the payload.

### Class allowlists

**A class allowlist with [`ObjectInputFilter`](../../runtimes/java/jdk.md#type-validation)** stops the payload only if it admits no pair of a node and a trampoline. The payload contains nothing but collections, the arrays they validate, and strings, which are not subject to class checks at all. Each of these allowlists lets a payload through:

- `java.util.HashSet;java.util.Map$Entry;!*` admits the original payload.
- `java.util.Hashtable;java.util.LinkedList;java.util.Map$Entry;!*` admits `LinkedList` nodes under a `Hashtable` (679 ms at depth 26).
- `java.util.HashMap;java.util.ArrayList;java.util.Map$Entry;java.lang.Object;!*` admits `ArrayList` nodes under a `HashMap` (497 ms at depth 26).

Leaving out the array element types is not a defense either. Without `java.util.Map$Entry` or `java.lang.Object`, the same allowlists reject the payload, but they also reject every legitimate stream with those collections, so an allowlist that works for its application has to contain them. The allowlist stops SerialDOS when it contains no hash-based set or map at all (`java.util.HashSet;!*` is rejected for the array it lacks, `!java.util.HashSet` for the set), or no collection whose hash code depends on its contents.

### Graph limits

**Limits on depth and references (`maxdepth`, `maxrefs`)** have to be combined, because the attacker trades width for depth (see [Mechanism](README.md#mechanism)). The filter sees a payload of depth `n` as nested `n + 1` levels deep (twice that with `Vector` nodes) and counts about `n × width²` references; for width 2, about five per level.

- `maxdepth` alone does not bound the work. `maxdepth=10` rejected the original payload but admitted width 16 at depth 9, a 13 KB payload that did not finish within 20 seconds.
- `maxrefs` alone does not bound it either. `maxrefs=1000` admitted the original payload of depth 100, which did not finish within 20 seconds.
- Together, they bound the work to what fits under both. `maxdepth=10;maxrefs=100` rejected width 8 at depth 9 within 72 ms and admitted width 3 at depth 8, which completed in 27 ms. `maxdepth=10;maxrefs=1000` admitted width 8 at depth 9 (2,470 ms), and `maxdepth=10;maxrefs=10000` admitted width 16 at depth 9, which did not finish within 20 seconds.

The last combination admits any object graph of up to ten levels and ten thousand objects, which is not unusual for legitimate data, and still admits a payload that does not finish. Limits that make the attack cheap are therefore far lower than the shape of ordinary data, and they have to be chosen per entry point, from the largest legitimate stream it receives.

**A size limit (`maxbytes`)** is weak. The payload is small, and the inner collections are hashed while the rest of the stream is still being read: with `maxbytes=1500`, the original payload of depth 28 was rejected only after about one second of computation.

**An array limit (`maxarray`)** adds nothing against SerialDOS: the arrays that the collections validate are sized from their number of elements, which is the width plus a marker, so they stay short.

**Context-specific filters** (`jdk.serialFilterFactory`, JEP 415) let an application apply different allowlists and limits to different streams, so that limits can be set per entry point as described above. A factory that merges `maxdepth=10;maxrefs=100` into every stream rejected width 8 at depth 9 and admitted depth 8 on Java 17, 21 and 25. Java 11 does not have the factory and ignored the property without a warning, so the same payload completed after 2,261 ms; on Java 8 and 11 a process-wide or per-stream filter is the only option.

### Time limits

**A timeout on the deserializing thread** does not stop the work. `AbstractSet.hashCode()` does not check for interruption: after `Future.get` timed out and `Future.cancel(true)` interrupted the worker, the worker kept running and used a full CPU core for the following five seconds. `Thread.stop()` stopped such a thread on Java 8, 11 and 17, but threw `UnsupportedOperationException` on Java 21 and 25 (see [Stopping a computation](../../runtimes/java/README.md#stopping-a-computation)).

**Running the deserialization in a separate process** that is killed after a time limit stops the work on every Java version, which is what the tool's `test` does. It costs a process start or a pool of worker processes, and the deserialized objects have to be passed back to the application in some other form.

**Injecting interruption checks** (Dietrich et al., *SecureObjectInputStream*) makes a timeout effective inside the process. Deserialization runs in a worker thread created by a dedicated thread factory; after a timeout the worker is interrupted, and an AspectJ aspect woven into the standard library throws an unchecked exception at the start of every `hashCode()` in `java.util` when the current thread is such a worker and has been interrupted. A reproduction on Java 21 wove the aspect `before(): execution(int java.util.*.hashCode())` into the classes of `java.util` with AspectJ 1.9.27, loaded them with `--patch-module java.base=...`, and recognized the workers by a thread name set by their factory. Deserializations interrupted after two seconds gave the following results:

- With the original payload of depth 40 and without weaving, the worker used 2,996 ms of CPU in the three seconds after the interrupt.
- With weaving, it used 0 ms in the same period: the next `hashCode()` threw and the deserialization ended.
- With weaving, but in a thread not created by the factory, it used 2,987 ms. The guard skips threads outside the sandbox, so other code in the application is not affected.
- With weaving and a payload of depth 60, `ArrayList` nodes were stopped (0 ms), while `CopyOnWriteArrayList` nodes were not (2,991 ms). That class is in `java.util.concurrent`, which the pointcut `java.util.*` does not match.

The last case is the main limitation: the measure stops only the child-recursive methods that the pointcut names, and an attacker picks a node class outside it, including classes of third-party libraries on the class path. The pointcut has to be widened to every class with a content-based hash code that the filter admits. The measure also changes the bytecode of `java.base`, which needs `--patch-module` (or a modified runtime image) from Java 9 on and has to be repeated for every JDK update. The overhead was small in this reproduction (deserializing a depth-22 payload took 207 to 213 ms woven against 200 to 211 ms unwoven), while Dietrich et al. measured up to 37% on the DaCapo benchmarks.

## References

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 5.3 to 5.6: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
- `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
- AspectJ: <https://eclipse.dev/aspectj/>
