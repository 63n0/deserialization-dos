---
title: SerialDOS on Java
---

This page covers what SerialDOS on Java owes to the runtime alone: the classes that serve as nodes, how the graph is built, the cycle, and the countermeasures that do not depend on a serializer. The serializer pages cover the trampolines, the payload format, the measurements and the serializer's own countermeasures:

- [`jdk`](jdk.md) (`java/jdk/serialdos`)

## Realization

On Java, the graph described in [SerialDOS](../README.md#mechanism) can be built from collections of the standard library alone. In the original by Coekaerts [[1]](#references), every collection is a `java.util.HashSet` and the width is 2.

The [requirements](../README.md#requirements) are met as follows:

- **Many-to-many pattern**: a serializer that preserves shared references writes each collection once. Each serializer page describes how the stream refers back to a collection.
- **Child-recursive method**: the `hashCode()` of the node class. The `Set` and `List` contracts define the hash code from the elements [[6]](#references) [[7]](#references), and the implementations in `java.util` compute it on every call by visiting the elements [[3]](#references).
- **Trampoline**: a collection that the serializer rebuilds by putting every element (or key) into a hash table, which calls the element's `hashCode()`. Which collections do so depends on the serializer.

### Nodes

Any collection whose hash code is computed from its elements on every call can serve as a node (see [Hashing and equality](../../../runtimes/java/README.md#hashing-and-equality)). This includes the sets and lists of `java.util`, such as `HashSet`, `ArrayList` and `LinkedList`, and the collections of other libraries that follow the same contracts. These classes are nodes on every serializer that rebuilds them.

### Building the graph

The graph can be built with the public methods of the collections. The following fragment builds the graph of the [mechanism](../README.md#mechanism) from `HashSet`s, with width `width` and depth `depth`, and leaves `root` to be written by a serializer:

```java
Set<Object> root = new HashSet<>();
List<Set<Object>> parents = List.of(root);
for (int level = 0; level < depth; level++) {
    List<Set<Object>> nodes = new ArrayList<>();
    for (int i = 0; i < width; i++) {
        Set<Object> node = new HashSet<>();
        if (i > 0) node.add("marker" + i);  // unequal to its siblings
        nodes.add(node);
    }
    for (Set<Object> parent : parents) parent.addAll(nodes);
    parents = nodes;
}
```

The graph is built from the root down, so that building it does not compute the exponential hash codes. Each set joins its parents while it holds at most its marker, and the levels below are added to it afterwards. The parents then keep it in a bucket chosen by its old hash code, which does not matter: a serialized collection records its elements, not its buckets, and the trampoline hashes every element again.

The markers are needed only under a hash-based collection, which keeps one of several equal elements, and the sets of a level are equal while they are being built. The original payload adds the string `"foo"` to one of its two new sets for the same reason [[1]](#references). Under lists, no marker is needed.

### Amplification with a cycle

The [cycle](../README.md#amplification-with-a-cycle) of *Turtles all the way down* [[2]](#references) puts one more collection, `self`, between the root and the graph. `self` holds the first level of the graph in place of the root, and then itself:

![A collection s, drawn as its slots of references, that holds the first level of a SerialDOS graph and then itself](../cycle.svg)

The following fragment builds it, with an `ArrayList` as `self`:

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);                                    // while self is still empty
List<Collection<Object>> parents = List.of(self);  // self holds the first level
for (int level = 0; level < depth; level++) {
    List<Collection<Object>> nodes = new ArrayList<>();
    for (int i = 0; i < width; i++) {
        Set<Object> node = new HashSet<>();
        if (i > 0) node.add("marker" + i);
        nodes.add(node);
    }
    for (Collection<Object> parent : parents) parent.addAll(nodes);
    parents = nodes;
}
self.add(self);                                    // finally itself
```

Rebuilding the root hashes `self`, every level of the resulting recursion hashes the whole graph, and the computation ends with `java.lang.StackOverflowError` (see [Recursion and stack depth](../../../runtimes/java/README.md#recursion-and-stack-depth)).

`self` must iterate the graph before itself. Lists and `LinkedHashSet` iterate in the order of insertion, so adding `self` last is enough. A hash-based `self` hashes the element it receives, so it has to receive itself right after the first level, while the sets below are still almost empty. With `HashSet`, the order depends on the hash codes, so whether the cycle amplifies the work depends on the width and depth. The measurements are on the serializer pages.

## Mitigation

On Java, a time limit stops the work when a separate process or checks inserted into the hash code methods enforce it. The application's own classes can avoid child-recursive methods and use hash tables keyed by identity, but the standard collections cannot, and the other measures depend on the serializer.

### Avoiding child-recursive methods

The application's own classes stop serving as nodes when their hash codes do not recurse into the objects they hold, for example when fields that hold collections are left out of `hashCode()`. The recursion then ends at such an object, whatever it contains.

The standard collections cannot be changed in this way. The `Set` and `List` contracts define the hash code from the elements [[6]](#references) [[7]](#references), and the implementations in `java.util` recompute it on every call without caching [[3]](#references). The measure protects only if the serializer also rejects the standard collections as nodes.

### Keying hash tables by identity

`IdentityHashMap` compares keys by identity and calls no method of its keys when a serializer rebuilds it. An `IdentityHashMap` field in the application's own classes does not serve as a trampoline.

The measure does not change the existing collections. The hash-based collections of `java.util` compare keys by equality, and an application cannot change how a serializer rebuilds them. `IdentityHashMap` also has different semantics [[4]](#references), so it cannot replace `HashSet` or `HashMap` in existing types, and the standard collections remain trampolines unless the serializer rejects them.

### Limiting the time

A time limit stops the work on every Java version when a separate process enforces it, and inside the process when checks are inserted into the hash code methods. A timeout that only interrupts the deserializing thread does not stop it on any version, and `Thread.stop()`, which could, always throws from Java 20 on. The measurements below deserialized the payload of [`java/jdk/serialdos`](jdk.md) on Java 21, but they depend only on the runtime.

**Cooperative cancellation** is how Java stops a running thread (see [Stopping a computation](../../../runtimes/java/README.md#stopping-a-computation)), and `AbstractSet.hashCode()` does not check for interruption. In the following fragment, `cancel(true)` interrupts the worker after the timeout [[8]](#references):

```java
ExecutorService pool = Executors.newSingleThreadExecutor();
Future<Object> result = pool.submit(() -> new ObjectInputStream(in).readObject());
try {
    result.get(2, TimeUnit.SECONDS);
} catch (TimeoutException e) {
    result.cancel(true);  // interrupts the worker
}
```

In a test with the original payload of depth 40, `cancel(true)` returned `true`, but the worker stayed runnable and used 4.9 seconds of CPU time in the following five seconds.

**Forced termination** with `Thread.stop()` stops such a thread up to Java 19, as tests on Java 8, 11 and 17 confirmed. From Java 20, `Thread.stop()` always throws `UnsupportedOperationException` (see [Stopping a computation](../../../runtimes/java/README.md#stopping-a-computation)).

**A separate process** that is killed after a time limit stops the work on every Java version. It costs a process start or a pool of worker processes, and the deserialized objects have to be passed back to the application in some other form.

**Inserting checks** for interruption, as in *SecureObjectInputStream* [[2]](#references), makes a timeout effective inside the process, but only in the methods that receive the checks. Deserialization runs in a worker thread created by a dedicated thread factory. After a timeout the worker is interrupted. An AspectJ aspect woven into the standard library then throws an unchecked exception at the start of every `hashCode()` in `java.util` when the current thread is such a worker and has been interrupted. Weaving inserts the code of an aspect into existing classes. A reproduction ([`examples/java/aspectj-timeout`](../../../../examples/java/aspectj-timeout/README.md)) wove the aspect `before(): execution(int java.util.*.hashCode())` into the classes of `java.util` with AspectJ 1.9.27 [[5]](#references) and loaded them with `--patch-module java.base=...`. It recognized the workers by a thread name set by their factory. Deserializations interrupted after two seconds gave the following results:

- With the original payload of depth 40 and without weaving, the worker used 2,957 ms of CPU in the three seconds after the interrupt.
- With weaving, it used 0 ms in the same period: the next `hashCode()` threw and the deserialization ended.
- In a thread not created by the factory, weaving made no difference: it used 2,938 ms. The check skips threads other than the workers, so other code in the application is not affected.
- With weaving and a payload of depth 60, `ArrayList` nodes were stopped (0 ms), while `CopyOnWriteArrayList` nodes were not (2,972 ms). That class is in `java.util.concurrent`, which the pointcut `java.util.*` does not match.

The last case is the main limitation. The measure stops only the child-recursive methods that the pointcut names, and an attacker picks a node class outside it, including classes of third-party libraries on the class path. The pointcut has to cover every class with a content-based hash code that the serializer admits. The measure also changes the bytecode of `java.base`, which needs `--patch-module` (or a modified runtime image) from Java 9 on and has to be repeated for every JDK update. The overhead was within the variation between runs in this reproduction (deserializing a depth-22 payload took 171 to 233 ms woven against 177 to 208 ms unwoven), while the paper measured up to 37% on the DaCapo benchmarks [[2]](#references).

### Measures of the serializers

Five measures of the technique concern the serializer and are discussed on each serializer page.

**[Not deserializing untrusted data](../README.md#not-deserializing-untrusted-data)** is the only measure that does not depend on the shape of the payload: [`jdk`](jdk.md#not-deserializing-untrusted-data).

**[Rejecting shared references](../README.md#rejecting-shared-references)** depends on whether the serializer can be configured not to preserve them: [`jdk`](jdk.md#measures-that-jdk-does-not-offer).

**[Counting the paths](../README.md#counting-the-paths)** needs a hook that can inspect the whole graph before the collections are rebuilt: [`jdk`](jdk.md#measures-that-jdk-does-not-offer).

**[Restricting the classes](../README.md#restricting-the-classes)** depends on the serializer's type validation: [`jdk`](jdk.md#restricting-the-classes).

**[Limiting the size of the graph](../README.md#limiting-the-size-of-the-graph)** depends on the serializer's complexity limits: [`jdk`](jdk.md#limiting-the-size-of-the-graph).

## References

1. Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
2. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
3. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
4. `java.util.IdentityHashMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/IdentityHashMap.html>
5. AspectJ: <https://eclipse.dev/aspectj/>
6. `java.util.Set.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
7. `java.util.List.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html#hashCode()>
8. `java.util.concurrent.Future.cancel(boolean)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/Future.html#cancel(boolean)>
