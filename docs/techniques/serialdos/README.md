---
title: SerialDOS
weight: 10
---

## Summary

SerialDOS is a serialized object graph of a few kilobytes that keeps a thread computing hash codes for longer than any server will wait. Its deserialization starts a call tree that grows exponentially with the depth of the graph, while the payload grows only polynomially. The resource exhausted is CPU time; memory use stays flat.

Wouter Coekaerts published the technique for Java in 2015. Dietrich et al. (ECOOP 2017) analyzed it as a combination of general features, and this page follows their abstraction.

## Mechanism

The cost comes from hashing a graph that has few nodes but exponentially many paths. The payload is a stack of levels of collections. Every level holds `w` collections (the *width*), and every collection of a level contains all `w` collections of the next level. The original payload by Coekaerts has width 2 and depth 100. The following graph has width 2 and depth 3; each arrow means "contains".

![Object graph of SerialDOS with width 2 and depth 3](graph.svg)

Hashing the root visits every path from the root to the last level. The hash code of a collection is defined from the hash codes of its elements and is computed by visiting them. Because every collection of a level contains every collection of the next level, a graph of depth `n` and width `w` has `w^n` paths to visit. The graph itself has only `n × w` collections and about `n × w²` references. For width 2, Dietrich et al. count the invocations in the call tree of the root as `5 × 2^(n−1) − 2`, which is about `3 × 10^30` for depth 100.

Deserialization starts this computation, and the stream stays small. Rebuilding a hash-based collection puts each element into a hash table, which asks for the element's hash code. The serializer rebuilds shared references as they were, so every collection is written once and its later occurrences are back-references.

The computation does not fail; it just does not finish. The graph is acyclic and shallow, so the recursion never becomes deep enough to overflow the stack.

Width and depth trade against each other. The work grows as `w^n` and the payload as `n × w²`. Width 2 gives the smallest payload for a given amount of work, which is why the original uses it. A larger width reaches the same number of paths with far fewer levels: width 16 and depth 7 have as many paths as width 2 and depth 28. Limits on the depth alone therefore do not bound the work (see [Mitigation](#mitigation)).

### Amplification with a cycle

A cycle multiplies the cost of a SerialDOS graph by the number of recursion levels that the stack allows. Dietrich et al. describe *Turtles all the way down*, a collection that contains itself: hashing it recurses until the stack overflows. When such a collection also contains a SerialDOS graph, every level of that recursion hashes the whole graph before recursing again.

![A collection that contains itself and a SerialDOS graph](cycle.svg)

The recursion ends with a stack overflow error, but only after every level of it has paid the full cost of the graph. A graph that takes less than a tenth of a second on its own, such as width 3 and depth 10, then takes seconds or longer. The amplification needs only one more object and one back-reference, so it barely changes the depth and the number of references that a filter sees. The collection that contains itself must visit the graph before itself; a collection that keeps the order of its elements guarantees this.

## Requirements

Dietrich et al. describe the technique as the combination of the following features. All of them must be present.

- **A many-to-many pattern in the object graph.** Objects of the same type have more than one predecessor and more than one successor. Here every collection below the root is an element of `w` collections and contains `w` collections. This needs a serializer that preserves shared references. A serializer that writes every occurrence of an object separately would make the payload grow as fast as the computation.
- **A child-recursive method.** Invoking it on an object invokes it on the object's successors in the graph. Here it is the hash code of a collection, computed from the hash codes of its elements every time it is requested, without caching and without a guard against repeated visits. Any class with such a hash code can serve as a node: hash-based sets, but also lists, whose hash code is defined from their elements as well.
- **A trampoline.** Deserialization itself must invoke the child-recursive method on the rebuilt objects. Here it is the rebuilding of a hash-based collection, a set or a map, which hashes its elements or keys. Only the root of the graph needs to be a trampoline. When the nodes are hash-based too, each of them also hashes its own elements as it is rebuilt, which adds a constant factor to the work.

The node class and the trampoline class are independent choices. An attacker who faces a class allowlist picks, among the allowed classes, any collection with a content-based hash code as the node and any hash-based collection as the trampoline. If the depth is limited, the attacker widens the graph.

The graph itself must be acyclic, or the child-recursive method ends in a stack overflow instead of running for a long time. A cycle outside the graph, as in [Amplification with a cycle](#amplification-with-a-cycle), is what multiplies the cost instead.

The same paper describes *Pufferfish*, a child-recursive method that also accumulates memory (`toString()`). It is not documented here yet.

## Applicability

**Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, and the `readObject` methods of its hash-based sets and maps are trampolines. See [SerialDOS on Java](java.md).

Other runtimes and serializers are not documented yet.

## Impact

The payload exhausts CPU time on the thread that deserializes it, at a cost the attacker chooses. With width 2, each level doubles the work and adds a few dozen bytes to the payload: a depth in the twenties already takes seconds, and depth 100 does not finish. A cycle multiplies the cost further.

The thread stays busy without failing or logging anything. Each request that carries the payload occupies one more thread and one more CPU core. Dietrich et al. observed lasting degradation of service on Jenkins/Tomcat and JBoss after a handful of such requests.

## Detection

For a tester, an affected entry point shows as a request that does not complete while the server process uses a full CPU core per pending request and its memory use stays unchanged. A thread dump shows the busy threads deep in hash code computations called from the deserialization of a collection. With a cycle, the request may instead end in a stack overflow error after a long delay.

For a developer, the question is whether untrusted data reaches a deserializer that can rebuild hash-based collections, and what that deserializer allows: which classes it instantiates, how deep and how many references it accepts, and how long a single call may run.

## Mitigation

The measures below act on different features of the technique: the input, the child-recursive method, the trampoline, the shape of the graph, the classes, and the time. Only the first one does not depend on the details of the payload.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes the problem together with all other deserialization attacks. A format that carries only data, read into types the application chooses, has no trampoline and no shared references. The cost is a change of the protocol or format of an existing interface.

### Avoiding child-recursive methods

The technique disappears when hashing a node no longer recomputes the hash codes of everything below it on every call. There are two ways to get there.

- **Caching the hash code** of each node turns the cost from the number of paths into the number of nodes. It is safe only for objects that cannot change after they are built, or when every change invalidates the cache of every collection that contains the changed one, which a collection does not know.
- **Remembering visited nodes during one computation**, keyed by identity, has the same effect without a lasting cache. It changes the cost of every hash code computation, and it needs a hash function that combines the results of shared nodes in a defined way.

Both options are design decisions of the runtime's collection library. Where the library's contracts define the hash code of a collection from its contents and leave it uncached, as Java's do, an application cannot apply them to the standard collections.

### Hash tables keyed by identity

A trampoline needs a collection that hashes its contents while it is rebuilt. If the hash tables that a deserializer rebuilds compared their keys by identity, as Java's `IdentityHashMap` does, rebuilding them would not call any method of the keys and there would be no trampoline. The cost is semantic: two equal but distinct keys stay distinct, and a lookup with an equal key that is not the same object fails. A runtime whose standard sets and maps use equality cannot switch to identity without breaking the programs that use them.

### Validating the shape of the graph

The exponential cost requires collections that are reachable from one hash-based collection along many paths. A deserializer could reject such a shape before it hashes anything: for example, require that the collections below a hash-based collection form a tree without shared elements, or count the paths in the graph and reject it above a threshold. The number of paths can be counted in time proportional to the size of the graph.

This needs the graph before the collections are rebuilt, while deserializers usually rebuild each collection as soon as its elements have been read. It also rejects legitimate data that shares objects between collections. A filter that sees one object at a time, with only its class, the nesting depth and the number of references so far, cannot express this check.

### Restricting the classes

A class restriction stops SerialDOS only if it leaves the attacker without a trampoline (no hash-based set or map at all) or without a node (no collection whose hash code is computed from its contents). An allowlist for ordinary data usually contains both, often several of each, and the attacker can use any of them. A denylist aimed at known code-execution gadgets does not help.

### Limiting the size of the graph

Limits on the shape of the graph bound the work only if both the depth and the number of references are limited, and only if the limits are low.

- A depth limit alone leaves the width free, and the work `w^n` is unbounded for any fixed depth.
- A reference limit alone leaves the depth free, since width 2 needs only a handful of references per level.
- With both limits, the attacker picks the width and depth that maximize the work within them, and [a cycle](#amplification-with-a-cycle) multiplies that work by the number of recursion levels the stack allows.

The limits that keep the amplified cost small are therefore much lower than the shape of ordinary data. A combination that admits a graph ten levels deep with ten thousand objects also admits a payload that does not finish, even without a cycle; with a cycle, a combination of about a dozen levels and a few hundred references is already too generous (see the [Java measurements](java.md#graph-limits)).

Limiting the size of the stream is weaker still. The payload is small, and hash codes are computed while the stream is being read, so part of the work is done before the limit is reached.

### Limiting the time

A time limit helps only if the computation can actually be stopped. A child-recursive method of a standard library does not check for interruption, so a timeout in the calling thread leaves the deserializing thread running.

- **A separate process** that is killed after the limit stops the work, at the cost of a process per call and of passing the result back.
- **Injected interruption checks**, as proposed by Dietrich et al., make a timed-out thread stoppable by adding a check to the child-recursive methods with AspectJ. Only the instrumented methods are stopped, so a node class outside the instrumented set is not, and the runtime library of the whole application is modified.

Runtime-specific details of these measures are on the realization pages listed under [Applicability](#applicability).

## References

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
