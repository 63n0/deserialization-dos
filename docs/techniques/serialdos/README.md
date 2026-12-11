---
title: SerialDOS
weight: 10
---

## Summary

SerialDOS is a small serialized object graph whose deserialization makes the runtime compute hash codes along an exponentially large call tree. The payload grows only polynomially with the size of the graph, while the CPU time grows exponentially with its depth, so a payload of a few kilobytes keeps a thread busy for longer than any server will wait. Memory use stays flat; the resource exhausted is CPU time.

The technique was published by Wouter Coekaerts in 2015 for Java, and analyzed by Dietrich et al. (ECOOP 2017), whose abstraction this page follows.

## Mechanism

The payload is a stack of levels of collections. Every level holds `w` collections (the *width*), and every collection of a level contains all `w` collections of the next level. All collections of a level but one also hold a marker element, a short string, whose only purpose is to make the collections of a level unequal, so that a set or a map keeps all of them. The original payload by Coekaerts has width 2, depth 100 and the string `"foo"` as the marker.

The following graph has width 2 and depth 3. Each arrow means "contains"; the dotted arrows lead to the markers.

```mermaid
graph TD
  root((root)) --> a1[level 1, #0] & b1[level 1, #1]
  a1 --> a2[level 2, #0] & b2[level 2, #1]
  b1 --> a2 & b2
  a2 --> a3[level 3, #0] & b3[level 3, #1]
  b2 --> a3 & b3
  b1 -.-> m1([marker])
  b2 -.-> m2([marker])
  b3 -.-> m3([marker])
```

The hash code of a collection is defined from the hash codes of its elements and is computed by visiting them. Because every collection of a level contains every collection of the next level, computing the hash code of the root visits every path from the root to the last level. A graph of depth `n` and width `w` has `w^n` such paths, while the graph itself has only `n × w` collections and about `n × w²` references between them. For width 2, Dietrich et al. count the invocations in the call tree of the root as `5 × 2^(n−1) − 2`, which is about `3 × 10^30` for the original depth of 100.

Deserialization is what starts this computation. Rebuilding a hash-based collection means putting each element into a hash table, which asks for the element's hash code. The serializer rebuilds shared references as they were, so the stream stays small: every collection is written once, and its later occurrences are back-references.

The graph is acyclic and shallow, so the recursion never becomes deep enough to overflow the stack. The computation simply does not finish.

Width and depth trade against each other. The work grows as `w^n`, the payload as `n × w²`. Width 2 gives the smallest payload for a given amount of work, which is why the original uses it. A larger width reaches the same number of paths with far fewer levels: width 16 and depth 7 have as many paths as width 2 and depth 28. This matters for the limits discussed under [Mitigation](#mitigation).

## Requirements

Dietrich et al. describe the technique as the combination of the following features. All of them must be present.

- **A many-to-many pattern in the object graph.** Objects of the same type have more than one predecessor and more than one successor. Here every collection below the root is an element of `w` collections and contains `w` collections. This needs a serializer that preserves shared references; a serializer that writes every occurrence of an object separately would make the payload grow as fast as the computation.
- **A child-recursive method.** A method whose invocation on an object invokes the same method on the object's successors in the graph. Here it is the hash code of a collection, computed from the hash codes of its elements every time it is requested, without caching and without a guard against repeated visits. Any class with such a hash code can serve as a node of the graph: hash-based sets, but also lists, whose hash code is defined from their elements as well.
- **A trampoline.** Deserialization itself must invoke the child-recursive method on the rebuilt objects. Here it is the rebuilding of a hash-based collection, a set or a map, which hashes its elements or keys. Only the root of the graph needs to be a trampoline. When the nodes are hash-based too, each of them also hashes its own elements as it is rebuilt, which adds a constant factor to the work.

The node class and the trampoline class are independent choices. An attacker who faces a class allowlist picks, among the allowed classes, any collection with a content-based hash code as the node and any hash-based collection as the trampoline, and widens the graph if the depth is limited.

In addition, the graph must be acyclic, so that the child-recursive method does not recurse without bound and end in a stack overflow instead of running for a long time.

The same paper describes two related techniques built on the same features: *Turtles all the way down* (a cycle instead of a many-to-many pattern, exhausting the stack) and *Pufferfish* (a child-recursive method that also accumulates memory, `toString()`). They are not documented here yet.

## Applicability

**Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, and the `readObject` methods of its hash-based sets and maps are trampolines. See [SerialDOS on Java](java.md).

Other runtimes and serializers are not documented yet.

## Impact

The payload exhausts CPU time on the thread that deserializes it. The attacker chooses the cost through the width and the depth: with width 2, each level doubles the work and adds a few dozen bytes to the payload, so a depth in the twenties already takes seconds and the original depth of 100 does not finish.

The thread does not fail and does not log anything; it stays busy. Each request that carries the payload occupies one more thread and one more CPU core. Dietrich et al. observed lasting degradation of service on Jenkins/Tomcat and JBoss after a handful of such requests.

## Detection

For a tester, the sign of an affected entry point is a request that does not complete, while the server process uses a full CPU core per pending request and its memory use stays unchanged. A thread dump of the server shows the busy threads deep in hash code computations called from the deserialization of a collection.

For a developer, the question is whether untrusted data reaches a deserializer that can rebuild hash-based collections, and what that deserializer allows: which classes it instantiates, how deep and how many references it accepts, and how long a single call may run.

## Mitigation

**Not deserializing untrusted data** with an object-graph serializer removes the problem together with all other deserialization attacks. It is the only measure that does not depend on the details of the payload, but it means changing the protocol or format of an existing interface.

**Restricting the classes** that may be instantiated stops SerialDOS only if the restriction leaves the attacker without a trampoline (no hash-based set or map at all) or without a node (no collection whose hash code is computed from its contents). An allowlist for ordinary data usually contains both, often several of each, and the attacker can use any of them. A denylist aimed at known code-execution gadgets does not help.

**Limiting the shape of the graph** bounds the work only if both the depth and the number of references are limited, because width trades for depth. A depth limit alone leaves the width free, and the work `w^n` is unbounded for any fixed depth. A reference limit alone leaves the depth free, since width 2 needs only a handful of references per level. With both limits, the attacker picks the width and depth that maximize the work within them, and the limits have to be low: a combination that admits an ordinary object graph ten levels deep with ten thousand objects also admits a payload that does not finish. Limiting the size of the stream is weaker still. The payload is small, and hash codes are computed while the stream is being read, so part of the work is done before the limit is reached.

**Limiting the time** of a deserialization only helps if the computation can actually be stopped. A child-recursive method of a standard library does not check for interruption, so a timeout in the calling thread leaves the deserializing thread running. Running deserialization in a separate process that can be killed stops the work, at the cost of a process per call. Dietrich et al. propose instead to inject interruption checks into the child-recursive methods with AspectJ, so that a timed-out deserialization thread can be interrupted. This stops the work only in the methods that were instrumented, so a node class outside the instrumented set is not stopped, and it modifies the runtime library for the whole application.

Runtime-specific details of these measures are on the realization pages listed under [Applicability](#applicability).

## References

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
