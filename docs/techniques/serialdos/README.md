---
title: SerialDOS
weight: 10
---

## Summary

SerialDOS is a payload that makes a deserializer call, on a rebuilt graph of shared references, a method that recurses along every path without accumulating memory, such as a hash code computation. The number of paths, and with it the CPU time, grows exponentially with the depth of the graph, while the graph itself grows only polynomially. On Java, a payload of a few kilobytes keeps a thread busy for longer than any server will wait.

Wouter Coekaerts published the technique for Java in 2015 [[1]](#references). Dietrich et al. analyzed it as a combination of general features [[2]](#references), and this page follows their abstraction. It also follows their distinction from *Pufferfish*: a method that accumulates memory along the paths makes a different technique (see [Requirements](#requirements)).

## Mechanism

The cost comes from hashing a graph that has few nodes but exponentially many paths. The payload is a stack of levels of collections. Every level holds $w$ collections (the *width*), and every collection of a level contains all $w$ collections of the next level. The original payload by Coekaerts has width 2 and depth 100 [[1]](#references). The following graph has width 2 and depth 3; each arrow means "contains".

![Object graph of SerialDOS with width 2 and depth 3](graph.svg)

Hashing the root visits every path from the root to the last level. The hash code of a collection is defined from the hash codes of its elements and is computed by visiting them. Every collection of a level contains every collection of the next level, so a graph of depth $n$ and width $w$ has $w^n$ paths to visit. The graph itself has only $n w$ collections and about $n w^2$ references. For width 2, the call tree of the root has $5 \cdot 2^{n-1} - 2$ invocations [[2]](#references), about $3 \cdot 10^{30}$ for depth 100.

Deserialization starts this computation, and the stream stays small. Rebuilding a hash-based collection puts each element into a hash table, which asks for the element's hash code. The serializer rebuilds shared references as they were, so every collection is written once and its later occurrences are back-references.

The computation does not fail; it does not finish either. The graph is acyclic and shallow, so the recursion never becomes deep enough to overflow the stack.

Width and depth trade against each other. The work grows as $w^n$ and the payload as $n w^2$. Width 2 gives the smallest payload for a given amount of work, which is why the original uses it. A larger width reaches the same number of paths with far fewer levels: width 16 and depth 7 have as many paths as width 2 and depth 28. Limits on the depth alone do not bound the work (see [Mitigation](#mitigation)).

### Amplification with a cycle

A cycle multiplies the cost of a SerialDOS graph by the number of recursion levels that the stack allows. A collection that contains itself (*Turtles all the way down* [[2]](#references)) recurses until the stack overflows when hashed. When that collection also contains a SerialDOS graph and visits it first, every level of the recursion hashes the whole graph before recursing again.

![A collection s, drawn as its slots of references, that holds the first level of a SerialDOS graph and then itself](cycle.svg)

The order of the elements decides whether the amplification happens. In the figure, `s` is drawn as its slots of references: the first two refer to the first level of the graph and the last one to `s` itself. If `s` visits the graph first, each level of the recursion pays the full cost of the graph before it recurses. If `s` visits itself first, the recursion reaches the end of the stack before it hashes any of the graph, and the cost stays small. A collection that keeps the order of its elements makes the order predictable.

The recursion ends with `StackOverflowError`, but only after every level of it has paid the full cost of the graph. On Java, a graph that takes less than a tenth of a second on its own, such as width 3 and depth 10, then takes seconds. The amplification needs only one more object and one back-reference, so it barely changes the depth and the number of references that a filter sees.

## Requirements

The technique combines three features [[2]](#references): a many-to-many pattern in the object graph, a child-recursive method that does not accumulate resources, and a trampoline. It works only when every one of them is present.

### Many-to-many pattern

Objects of the same type have more than one predecessor and more than one successor. Here every collection below the root is an element of $w$ collections and contains $w$ collections. This needs a serializer that preserves shared references. A serializer that writes every occurrence of an object separately would make the payload grow as fast as the computation.

The graph itself must be acyclic, or the child-recursive method ends in `StackOverflowError` instead of running for a long time. A cycle outside the graph, as in [Amplification with a cycle](#amplification-with-a-cycle), multiplies the cost instead.

### Child-recursive method without accumulation

Invoking a child-recursive method on an object invokes it on the object's successors in the graph. Here the program also holds no more memory after the method returns than before. The method computes the hash code of a collection from the hash codes of its elements every time the hash code is requested, without caching and without a guard against repeated visits. Any class with such a hash code can serve as a node: hash-based sets, but also lists, whose hash code depends on their elements as well.

A child-recursive method that does accumulate resources, called *resource-monotonic* in the paper, makes a different technique. *Pufferfish* uses string conversion, whose result grows with every path, and exhausts memory as well as time [[2]](#references). This repository counts a payload as SerialDOS only when its method is not resource-monotonic, and does not document Pufferfish yet. The two can meet in one payload: the paper notes that if the collections of a Pufferfish payload were hash sets, their hash codes would be computed, as in SerialDOS, before the string conversion.

### Trampoline

Deserialization itself must invoke the child-recursive method on the rebuilt objects. Here the trampoline is the rebuilding of a hash-based collection, a set or a map, which hashes its elements or keys. Only the root of the graph needs to be a trampoline. When the nodes are hash-based too, each of them also hashes its own elements during its own rebuilding, which adds a constant factor to the work.

### Choosing the classes

The node class and the trampoline class are independent choices. An attacker who faces a class allowlist picks, among the allowed classes, any collection with a content-based hash code as the node and any hash-based collection as the trampoline. If the depth is limited, the attacker widens the graph.

## Applicability

**Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, and the `readObject` methods of its hash-based sets and maps are trampolines. See [SerialDOS on Java](java.md).

Other runtimes and serializers are not documented yet.

## Impact

The payload exhausts CPU time on the thread that deserializes it, at a cost the attacker chooses. With width 2, each level doubles the work and adds a constant number of references to the payload. On Java, a depth in the twenties already takes seconds, and depth 100 does not finish. A cycle multiplies the cost further.

The thread stays busy without failing or logging anything. Each request that carries the payload occupies one more thread and one more CPU core.

## Detection

### Black-box testing

A black-box test first confirms that an entry point deserializes, then sends payloads that differ only in depth and compares their response times. The evidence is the difference between response times, not a single response time: the network, the load of the server and fixed overheads make one measurement ambiguous. The payload keeps a thread busy after the response has timed out, so the test raises the cost in small steps and stops as soon as the growth is clear.

#### Confirming deserialization

Find an entry point that deserializes untrusted data, and confirm it with a well-formed payload of negligible cost, such as a SerialDOS graph a few levels deep.

#### Confirming exponential growth

On an affected entry point, the time grows exponentially with the depth: with width 2, each extra level doubles it. Compare each depth with the previous one rather than looking at a single response time. The part of the response time that does not depend on the depth, such as the network, then drops out, and the added time doubles with each level.

Start from a depth whose cost is lost in the noise of the response time (on Java, about 15), and measure several responses per depth. Add one or two levels at a time and compare each depth with the previous one. The differences become visible once the cost exceeds the noise, on Java around depth 20. Stop when the differences have doubled, or quadrupled for steps of two levels, over a few consecutive steps, and the last depth adds a clear, repeatable delay over the first. Deeper payloads only occupy the target longer.

A delay that does not grow with the depth, or grows only linearly, has another cause, such as the size of the request.

#### Adapting to the countermeasures

A payload that is rejected quickly, or whose delay stops growing, meets a countermeasure. Vary the parts that the countermeasure sees:

- The node and trampoline classes against a class allowlist.
- A larger width and a smaller depth against a depth limit.
- Fewer objects per level against a reference limit.
- [A cycle](#amplification-with-a-cycle) against limits that still leave a few levels.

[dsdos](../../../tools/README.md) exposes these choices as parameters.

#### Observing the server

Where the server can be observed, it confirms the result. While a payload is being processed, the process uses a full CPU core per pending request and its memory use stays unchanged. A thread dump shows threads deep in hash code computations called from the deserialization of a collection. With a cycle, the request may instead end in `StackOverflowError` after a long delay.

### White-box review

A white-box review starts from the places where untrusted data reaches a deserializer that can rebuild hash-based collections, and checks, in order, which classes it admits, which limits it applies and whether its time limit stops the work.

#### Classes

The deserializer is affected if it admits a trampoline and a node. Starting from the standard library, look for a hash-based set or map, and for a collection whose hash code is computed from its contents and that can hold shared references. Then look at third-party and application classes: a data class whose hash code is computed from fields that hold collections or other data classes is a node, and a class that puts its contents into a hash table during rebuilding is a trampoline. On Java, the [allowlists on the Java page](java.md#class-allowlists) show how small an admitting allowlist can be.

#### Limits

Check which limits apply to the entry point: depth, number of objects and references, and size. Then check whether they hold against the variations above: a wider graph against a depth limit, fewer objects per level against a reference limit, and a cycle against both. Running `dsdos test` with the same limits shows what passes.

#### Time limits

If the entry point relies on a timeout, check that the deserializing thread actually stops. Run a payload that exceeds the timeout and watch the CPU use of the process after the timeout has fired: a thread that keeps a core busy has not been stopped (see [Limiting the time](#limiting-the-time)).

## Mitigation

The measures below act on different features of the technique: the input, the child-recursive method, the trampoline, the shape of the graph, the classes, and the time. Only the first one does not depend on the details of the payload. Where a measure stops SerialDOS but not a related technique, a note says so.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes the problem together with all other deserialization attacks. A format that carries only data, read into types the application chooses, has no trampoline and no shared references. The cost is a change of the protocol or format of an existing interface.

### Avoiding child-recursive methods

The technique disappears when hashing a node no longer recomputes the hash codes of everything below it on every call. There are two ways to get there.

- **Caching the hash code** of each node turns the cost from the number of paths into the number of nodes. This is safe only for objects that cannot change after they are built, or when every change invalidates the cache of every collection that contains the changed one, which a collection does not know.
- **Remembering visited nodes during one computation**, keyed by identity, has the same effect without a lasting cache. It changes the cost of every hash code computation, and it needs a hash function that combines the results of shared nodes in a defined way.

Both options are design decisions of the runtime's collection library. An application cannot apply them to standard collections whose contracts define an uncached hash code from the contents.

> **Note:** Both options address hashing only. Other child-recursive methods, such as string conversion in Pufferfish, keep their exponential cost unless they change as well. A collection that contains itself still has no finite hash code, so a cycle (Turtles all the way down) still recurses until the stack overflows.

### Hash tables keyed by identity

A trampoline needs a collection that hashes its contents during rebuilding. If the hash tables that a deserializer rebuilds compared their keys by identity, rebuilding them would not call any method of the keys, and there would be no trampoline. The cost is semantic: two equal but distinct keys stay distinct, and a lookup fails when its key is equal but not the same object. A runtime whose standard sets and maps use equality cannot switch to identity without breaking the programs that use them.

> **Note:** This removes hashing as a trampoline, not the others. Collections that sort their elements while they are rebuilt call comparison methods, and other callbacks during deserialization can call string conversion, which Pufferfish uses.

### Validating the shape of the graph

The exponential cost requires collections that are reachable from one hash-based collection along many paths. A deserializer could reject such a shape before it hashes anything: for example, require that the collections below a hash-based collection form a tree without shared elements, or count the paths in the graph and reject it above a threshold. The number of paths can be counted in time proportional to the size of the graph.

This needs the graph before the collections are rebuilt, while deserializers usually rebuild each collection as soon as its elements have been read. It also rejects legitimate data that shares objects between collections. A filter that sees one object at a time, with only its class, the nesting depth and the number of references so far, cannot express this check.

> **Note:** A cycle makes the number of paths infinite, and a count that assumes an acyclic graph does not notice it. The check must reject cycles below a hash-based collection explicitly, or a collection that contains itself (Turtles all the way down) still passes.

### Restricting the classes

A class restriction stops SerialDOS only if it leaves the attacker without a trampoline (no hash-based set or map at all) or without a node (no collection whose hash code depends on its contents). An allowlist for ordinary data usually contains both, often several of each, and the attacker can use any of them. A denylist aimed at known code-execution gadgets does not help.

### Limiting the size of the graph

Limits on the shape of the graph bound the work only if both the depth and the number of references are limited, and only if the limits are low.

- A depth limit alone leaves the width free, and the work $w^n$ is unbounded for any fixed depth.
- A reference limit alone leaves the depth free, since width 2 needs only a handful of references per level.
- With both limits, the attacker picks the width and depth that maximize the work within them, and [a cycle](#amplification-with-a-cycle) multiplies that work by the number of recursion levels the stack allows.

The limits that keep the amplified cost small are much lower than the shape of ordinary data. On Java, a combination that admits a graph ten levels deep with ten thousand objects also admits a payload that does not finish, even without a cycle. With a cycle, a combination of about a dozen levels and a few hundred references is already too generous (see the [Java measurements](java.md#graph-limits)).

Limiting the size of the stream is weaker still. The payload is small, and hash codes are computed while the stream is being read, so part of the work is done before the limit is reached.

> **Note:** Depth and reference limits do not stop a cycle on its own. A collection that contains itself adds one level of nesting and a single back-reference, whatever the depth of the recursion it causes. On a runtime whose recursion is not bounded by a fixed stack, Turtles all the way down then recurses without end, and no limit on the stream prevents it.

### Limiting the time

A time limit helps only if the runtime can stop the computation. The cancellation model of the runtime decides this.

- **Cooperative cancellation** stops a computation only at points where the running code checks for a request to stop. A child-recursive method of a standard library usually has no such point, so a timeout leaves the deserializing thread running.
- **Forced termination** of a thread or task, where the runtime offers it, stops the computation at any point. It can leave shared state, such as locks and partly updated objects, inconsistent.
- **A separate process** that is killed after the limit stops the work on any runtime, at the cost of a process per call and of passing the result back.

Instrumenting the child-recursive methods with checks makes them stoppable under cooperative cancellation, as shown for Java with AspectJ [[2]](#references). Only the instrumented methods are stopped, so a node class outside the instrumented set is not, and the runtime library of the whole application is modified.

> **Note:** A time limit does not bound memory. A child-recursive method that accumulates memory, as in Pufferfish, can exhaust the memory of the process before the time limit is reached; only a separate process also isolates that.

Runtime-specific details of these measures are on the realization pages listed under [Applicability](#applicability).

## References

1. Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
2. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
