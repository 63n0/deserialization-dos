---
title: SerialDOS on Java
---

Identifier: `java/jdk/serialdos`

## Realization

On Java, the sets are `java.util.HashSet` and the marker is a `String`. The payload is the graph described in [SerialDOS](README.md#mechanism), written with `java.io.ObjectOutputStream`; nothing else from the class path is needed.

The [requirements](README.md#requirements) are met as follows:

- **Many-to-many pattern**: every `HashSet` below the root is an element of two sets and contains two sets. [`ObjectOutputStream`](../../runtimes/java/jdk.md#how-deserialization-works) writes each of them once and refers back to it afterwards, so the payload grows by about 57 bytes per level.
- **Child-recursive method**: `HashSet.hashCode()`, inherited from `AbstractSet`, adds up the hash codes of the elements on every call (see [Hashing](../../runtimes/java/README.md#hashing-equality-string-conversion-and-comparison)).
- **Trampoline**: `HashSet.readObject` rebuilds the set by putting every element into a new `HashMap`, which calls `hashCode()` on it (see [Callbacks during reconstruction](../../runtimes/java/jdk.md#callbacks-during-reconstruction)).

A thread dump taken while such a payload is being deserialized shows the call path, with `AbstractSet.hashCode` repeated once per level:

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

Every nested `HashSet.readObject` hashes its own elements as it is rebuilt, not only the root. Counting every `hashCode()` call made while deserializing graphs of depth 1 to 16 gave a total that doubles with each level, at about `9 × 2^n` calls for depth `n`. This is a constant factor more than the call tree of the root alone, which Dietrich et al. count as `5 × 2^(n−1) − 2`.

The behavior is the same on Java 8, 11, 17, 21 and 25.

## Reproduction

```bash
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
```

`depth` is the number of levels of the two chains (default 100). Other JDK versions can be tested by building the image with another `JDK_VERSION`; see the [Java tool](../../../tools/java/README.md).

## Impact

Deserializing the payload keeps one thread busy computing hash codes. The time doubles with each level of depth, and memory use stays flat. `readObject` neither throws nor returns for any practical depth, and nothing is logged.

### Observed results

`test` on OpenJDK 21.0.13 (Temurin), in a container limited to one CPU (Intel Xeon @ 2.30 GHz) and 1 GiB of memory, with a heap limit of 512 MiB:

| depth | payload (bytes) | outcome | time (ms) | peak RSS (MiB) |
|---:|---:|---|---:|---:|
| 20 | 1,184 | completed | 134 | 45 |
| 22 | 1,298 | completed | 295 | 45 |
| 24 | 1,412 | completed | 889 | 45 |
| 26 | 1,526 | completed | 3,039 | 45 |
| 28 | 1,640 | completed | 11,761 | 45 |
| 30 | 1,754 | completed | 46,329 | 45 |
| 100 | 5,744 | timeout | > 120,000 | 45 |

Java 8u514, 11.0.33, 17.0.21 and 25.0.5 took between 2.7 and 3.1 seconds at depth 26 under the same conditions.

## Mitigation

**Not using `ObjectInputStream` on untrusted input** is the only measure here that does not depend on the shape of the payload.

**A class allowlist with [`ObjectInputFilter`](../../runtimes/java/jdk.md#type-validation)** stops the payload if `java.util.HashSet` is not allowed: the filter rejects the first `HashSet` before anything is hashed. If `HashSet` is allowed, the allowlist does not help. The payload contains no other class that the filter checks except the `java.util.Map$Entry` array that `HashSet.readObject` validates, and the string marker is not subject to class checks at all. An allowlist of `java.util.HashSet;java.util.Map$Entry;!*` lets the whole payload through. The same holds for any allowlist that admits a set or map whose hash code is computed from its contents.

**A depth limit (`maxdepth`)** rejects the payload as soon as its nesting exceeds the limit. The filter sees the nesting of a payload of depth `n` as `n + 1`, so `maxdepth=26` rejects depth 26 within milliseconds. The limit only caps the cost, though: depth 25, which `maxdepth=26` still accepts, took 1.6 seconds per payload in the conditions above, and even depth 20 took over a tenth of a second. A limit low enough to make the cost small also rejects legitimate object graphs nested that deeply.

**A reference limit (`maxrefs`)** behaves the same way, since the payload has about five references per level: `maxrefs=100` rejected depth 28 within milliseconds, and `maxrefs=150` let it through.

**A size limit (`maxbytes`)** is weak. The payload is small, and the inner sets are hashed while the rest of the stream is still being read: with `maxbytes=1500`, depth 28 was rejected only after about one second of computation.

**A timeout on the deserializing thread** does not stop the work. `AbstractSet.hashCode()` does not check for interruption: after `Future.get` timed out and `Future.cancel(true)` interrupted the worker, the worker kept running and used a full CPU core for the following five seconds. A time limit is effective only if the deserialization can be terminated, for example by running it in a separate process that is killed, which is what the tool's `test` does.

## References

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
- `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
