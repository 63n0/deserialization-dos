---
title: SerialDOS
weight: 10
---

## Summary

SerialDOS is a small serialized object graph whose deserialization makes the runtime compute hash codes along an exponentially large call tree. The payload grows linearly with its depth while the CPU time doubles with every level, so a payload of a few kilobytes keeps a thread busy for longer than any server will wait. Memory use stays flat; the resource exhausted is CPU time.

The technique was published by Wouter Coekaerts in 2015 for Java, and analyzed by Dietrich et al. (ECOOP 2017), whose abstraction this page follows.

## Mechanism

The payload is built from two chains of hash-based sets. At every level `k`, two new sets `t1_k` and `t2_k` are created and each of them is added to *both* sets of the previous level. One of the two, `t1_k`, also receives a marker element (the string `"foo"` in the original), which only serves to make `t1_k` and `t2_k` unequal so that both are kept.

```
root ─► { t1_1, t2_1 }
t1_1 ─► { t1_2, t2_2, "foo" }
t2_1 ─► { t1_2, t2_2 }
t1_2 ─► { t1_3, t2_3, "foo" }
t2_2 ─► { t1_3, t2_3 }
...
```

The hash code of a set is defined from the hash codes of its elements, and is computed by visiting them. Since every set at level `k` contains both sets of level `k+1`, computing the hash code of the root visits every path through the graph. There are `2^n` such paths for a graph of depth `n`, while the graph itself has only about `2n` sets. Dietrich et al. count the invocations in the call tree of the root as `5 × 2^(n−1) − 2`, which is about `3 × 10^30` for the original depth of 100.

Deserialization is what starts this computation. Rebuilding a hash-based set means putting each element into a hash table, which asks for the element's hash code. The serializer has to rebuild the shared references as they were, so the stream stays small: every set is written once, and later occurrences are back-references.

The graph is acyclic and its depth is bounded, so the recursion never becomes deep enough to overflow the stack. The computation simply does not finish.

## Requirements

Dietrich et al. describe the technique as the combination of the following features. All of them must be present.

- **A many-to-many pattern in the object graph.** Objects of the same type have more than one predecessor and more than one successor. Here every set (below the root) is an element of two sets and contains two sets. This needs a serializer that preserves shared references; a serializer that writes every occurrence of an object separately would make the payload grow as fast as the computation.
- **A child-recursive method.** A method whose invocation on an object invokes the same method on the object's successors in the graph. Here it is the hash code of a set, computed from the hash codes of its elements every time it is requested, without caching and without a guard against repeated visits.
- **A trampoline.** Deserialization itself must invoke the child-recursive method on the rebuilt objects. Here it is the rebuilding of a hash-based collection, which hashes its elements.

In addition, the graph must be acyclic, so that the child-recursive method does not recurse without bound and end in a stack overflow instead of running for a long time.

The same paper describes two related techniques built on the same features: *Turtles all the way down* (a cycle instead of a many-to-many pattern, exhausting the stack) and *Pufferfish* (a child-recursive method that also accumulates memory, `toString()`). They are not documented here yet.

## Applicability

**Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. `HashSet` and `AbstractSet.hashCode()` meet the requirements, and `HashSet.readObject` is the trampoline. See [SerialDOS on Java](java.md).

Other runtimes and serializers are not documented yet.

## Impact

The payload exhausts CPU time on the thread that deserializes it. Each level of depth doubles the work and adds a few dozen bytes to the payload, so the attacker chooses the cost: a depth in the twenties already takes seconds, and the original depth of 100 does not finish.

The thread does not fail and does not log anything; it stays busy. Each request that carries the payload occupies one more thread and one more CPU core. Dietrich et al. observed lasting degradation of service on Jenkins/Tomcat and JBoss after a handful of such requests.

## Detection

For a tester, the sign of an affected entry point is a request that does not complete, while the server process uses a full CPU core per pending request and its memory use stays unchanged. A thread dump of the server shows the busy threads deep in hash code computations called from the deserialization of a set.

For a developer, the question is whether untrusted data reaches a deserializer that can rebuild hash-based collections, and what that deserializer allows: which classes it instantiates, how deep and how many references it accepts, and how long a single call may run.

## Mitigation

**Not deserializing untrusted data** with an object-graph serializer removes the problem together with all other deserialization attacks. It is the only measure that does not depend on the details of the payload, but it means changing the protocol or format of an existing interface.

**Restricting the classes** that may be instantiated stops SerialDOS only if the restriction excludes the hash-based collections themselves. The technique uses nothing but standard collections and strings, which an allowlist for ordinary data usually contains. A denylist aimed at known code-execution gadgets does not help.

**Limiting the depth or the number of references** of the graph bounds the work, because the work grows with the depth. The limit has to be low: the cost already reaches seconds at a depth in the twenties, so a limit that stops the attack also rejects legitimate data that is nested about as deeply. Limiting the size of the stream is weaker still: the payload is small, and hash codes are computed while the stream is being read, so part of the work is done before the limit is reached.

**Limiting the time** of a deserialization only helps if the computation can actually be stopped. A child-recursive method of the standard library does not check for interruption, so a timeout in the calling thread leaves the deserializing thread running. Running deserialization in a separate process that can be killed, or instrumenting the recursive methods with checks, are the ways to make a time limit effective. Dietrich et al. propose the latter, by injecting interruption checks into the collection methods.

Runtime-specific details of these measures are on the realization pages listed under [Applicability](#applicability).

## References

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
