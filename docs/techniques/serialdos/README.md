---
title: SerialDOS
weight: 10
---

## Summary

SerialDOS is a technique that makes a deserializer rebuild an object graph with shared references and then traverse every path of that graph with a recursive method, such as a hash code computation. The number of paths, and with it the CPU time, grows exponentially with the depth of the graph, while the graph itself grows only polynomially. Attacks whose method also accumulates memory along the paths are classified separately, as [Pufferfish](../pufferfish/README.md) (see [Requirements](#requirements)). On Java, a payload of a few kilobytes keeps a thread busy for longer than any server waits.

Wouter Coekaerts published the technique for Java in 2015 [[1]](#references). Dietrich et al. analyzed it as a combination of general features and drew the distinction from Pufferfish [[2]](#references). This page follows their abstraction.

## Mechanism

The cost comes from processing a graph that has few nodes but exponentially many paths with a method that visits every path. This page uses hash code computation as the example. The payload is a stack of levels of collections. Every level holds $w$ collections (the *width*), and every collection of a level contains all $w$ collections of the next level. The original payload by Coekaerts has width 2 and depth 100 [[1]](#references). The following graph has width 2 and depth 3; each arrow means "contains."

![Object graph of SerialDOS with width 2 and depth 3](graph.svg)

Where the hash code of a collection is defined from the hash codes of its elements and computed by visiting them, hashing the root visits every path from the root to the last level. Every collection of a level contains every collection of the next level, so a graph of depth $n$ and width $w$ has $w^n$ paths to visit. The graph itself has only $n w$ collections and about $n w^2$ references. For width 2, the call tree of the root has $5 \cdot 2^{n-1} - 2$ invocations [[2]](#references), about $3 \cdot 10^{30}$ for depth 100.

A deserializer that triggers such a computation lets a small stream deny service. Rebuilding a hash-based collection puts each element into a hash table, which asks for the element's hash code. The serializer rebuilds shared references as they were, so every collection is written once and its later occurrences are back-references.

Unlike [*Turtles all the way down*](../turtles/README.md) [[2]](#references), this technique needs no cycle. In a cyclic graph, such as a collection that contains itself, the recursion eventually reaches the limit of the stack, and on many runtimes it then ends with an error. The SerialDOS graph is acyclic, and the recursion goes no deeper than the graph, so the computation doesn't fail and keeps running.

The width and the depth determine the load, and they trade against each other. The work grows as $w^n$ and the payload as $n w^2$. Width 2 gives the smallest payload for a given amount of work, which is why the original uses it. A larger width reaches the same number of paths with fewer levels: width 16 and depth 7 have as many paths as width 2 and depth 28. Limits on the depth alone don't bound the work (see [Mitigation](#mitigation)).

### Amplification with a cycle

Where the depth is limited, a cycle amplifies the cost. It multiplies the cost of a SerialDOS graph by the number of recursion levels that the stack allows. A collection that contains itself recurses until it reaches the limit of the stack when hashed. When that collection also contains a SerialDOS graph and visits it first, every level of the recursion hashes the whole graph before recursing again.

The amplification can be derived from two published observations: a collection that contains itself recurses until it reaches the limit of the stack [[2]](#references), and the work that each level of a recursion does adds up before that limit is reached [[7]](#references). The cycle amplifies other work that each level visits in the same way, as [Turtles all the way down](../turtles/README.md#amplification) describes.

![A collection s, drawn as its slots of references, that holds the first level of a SerialDOS graph and then itself](cycle.svg)

The order of the elements needs care, because in the wrong order the amplification doesn't happen. In the figure, `s` is drawn as its slots of references: the first two refer to the first level of the graph and the last one to `s` itself. If `s` visits the graph first, each level of the recursion pays the full cost of the graph before it recurses. If `s` visits itself first, the recursion reaches the end of the stack before it hashes any of the graph, and the cost stays small. A collection that keeps the order of its elements makes the order predictable.

The recursion ends at the limit of the stack, but only after every level of it has paid the full cost of the graph. On Java, a graph that takes less than a tenth of a second on its own, such as width 3 and depth 10, then takes seconds. The amplification needs only one more object and one back-reference, so it barely changes the depth and the number of references that a filter receives.

## Requirements

The technique combines three features [[2]](#references): a many-to-many pattern in the object graph, a child-recursive method (one that doesn't accumulate resources), and a trampoline. It works only when every one of them is present.

### Many-to-many pattern

Objects of the same type are each referenced by more than one object and refer to more than one object. Here every collection below the root is an element of $w$ collections and contains $w$ collections. This needs a serializer that preserves shared references. A serializer that writes every occurrence of an object separately would make the payload grow as fast as the computation.

The graph itself must be acyclic, or the child-recursive method reaches the limit of the stack instead of running for a long time. A cycle outside the graph, as in [Amplification with a cycle](#amplification-with-a-cycle), multiplies the cost instead.

### Child-recursive method

Invoking a child-recursive method on an object invokes it on the objects that the object refers to. Here the program also holds no more memory after the method returns than before. The method computes the hash code of a collection from the hash codes of its elements every time the hash code is requested, without caching and without a guard against repeated visits. Any class with such a hash code can serve as a node: hash-based sets, but also lists, whose hash code depends on their elements as well.

A child-recursive method that does accumulate resources, called *resource-monotonic* in the paper, makes a different technique. [Pufferfish](../pufferfish/README.md) uses string conversion, whose result grows with every path, and exhausts memory as well as time [[2]](#references). This repository counts a payload as SerialDOS only when its method isn't resource-monotonic. One payload can have the features of both: if its trampoline asks for the hash codes of the nodes before converting them to strings, and their hash codes are child-recursive too, the computation of SerialDOS runs first.

### Trampoline

Deserialization itself must invoke the child-recursive method on the rebuilt objects. Here the trampoline is the rebuilding of a hash-based collection (a set or a map), which hashes its elements or keys. Only the root of the graph needs to be a trampoline, and the node class and the trampoline class need not be the same (see [Choosing the classes](#choosing-the-classes)). Only when the nodes are hash-based collections too does each of them hash its own elements during its own rebuilding, which adds a constant factor to the work.

### Choosing the classes

The node class and the trampoline class need not be the same. The original payload uses one hash-based set for both [[1]](#references), and a single class is practical where an allowlist admits few classes. The two are still independent choices. An attacker who faces a class allowlist picks, among the allowed classes, any collection with a content-based hash code as the node and any hash-based collection as the trampoline. If the depth is limited, the attacker widens the graph.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, and the `readObject` methods of its hash-based sets and maps are trampolines. See [SerialDOS on Java with jdk](java/jdk.md).

Other runtimes and serializers aren't documented yet.

## Impact

The payload exhausts CPU time on the thread that deserializes it, at a cost the attacker chooses. With width 2, each level doubles the work and adds a constant number of references to the payload. On Java, a depth in the twenties already takes seconds, and depth 100 doesn't finish. A cycle multiplies the cost further.

The thread stays busy without failing or logging anything. Each request that carries the payload occupies one more thread and one more CPU core.

## Detection

SerialDOS can be detected from outside, by comparing the response times of payloads that differ only in depth, and from inside, by reviewing what a deserializer admits and how it limits the work.

### Black-box testing

A black-box test first confirms that an entry point deserializes, then sends payloads that differ only in depth and compares their response times. The evidence is the difference between response times, not a single response time: the network, the load of the server, and fixed overheads make one measurement ambiguous. The payload keeps a thread busy after the response has timed out, so the test raises the cost in small steps and stops as soon as the growth is clear.

#### Confirming deserialization

Find an entry point that deserializes untrusted data, and confirm it with a well-formed payload of negligible cost, such as a SerialDOS graph a few levels deep.

#### Confirming exponential growth

On an affected entry point, the time grows exponentially with the depth: with width 2, each extra level doubles it. Compare each depth with the previous one rather than looking at a single response time. The comparison cancels the part of the response time that doesn't depend on the depth, such as the network, and shows that the added time doubles with each level.

Start from a depth that is safe for the target (on Java, about 15), and measure several responses per depth. Add one or two levels at a time and compare each depth with the previous one. The differences become visible once the cost exceeds the noise of the response time, on Java around depth 20. Stop when the differences have doubled, or quadrupled for steps of two levels, over a few consecutive steps, and the last depth adds a clear, repeatable delay over the first. Deeper payloads only occupy the target longer.

A delay that doesn't grow with the depth, or grows only linearly, has another cause, such as the size of the request.

#### Adapting to the countermeasures

If a payload is rejected quickly, or its delay stops growing with the depth, assume that a countermeasure is in place and try several payloads that get around it:

- To get around a class allowlist, other node and trampoline classes
- To get around a depth limit, a larger width and a smaller depth
- To get around a reference limit, fewer objects per level
- Where the limits leave too few levels for a clear delay, [a cycle](#amplification-with-a-cycle)

[dsdos](../../../tools/README.md) exposes these choices as parameters.

#### Confirming on the server

Where the CPU use or the threads of the server can be observed, they confirm the result independently of the response time. This also works when the response time doesn't show the delay, for example when the deserialization runs in asynchronous processing after the response. While a payload is being processed, the process uses a full CPU core per pending request and its memory use stays unchanged. A thread dump shows threads deep in hash code computations called from the deserialization of a collection. With a cycle, the request may instead end in an error at the limit of the stack after a long delay.

### White-box review

A white-box review starts from the places where untrusted data reaches a deserializer that can rebuild hash-based collections, and checks, in order, which classes it admits, which limits it applies, and whether its time limit stops the work.

#### Deserializable classes

The deserializer is affected if it admits a trampoline and a node. Starting from the standard library, look for a hash-based set or map, and for a collection whose hash code is computed from its contents and that can hold shared references. Then look at third-party and application classes: a data class whose hash code is computed from fields that hold collections or other data classes is a node, and a class that puts its contents into a hash table during rebuilding is a trampoline. For Java, the [allowlists on the Java page](java/jdk.md#restricting-the-classes) show that an allowlist of three or four classes can admit both.

Some serializers also check the elements of a collection against the element type that the application declares, as the remote procedure call (RPC) mechanism of Google Web Toolkit (GWT) does [[3]](#references) [[4]](#references). Where the declared element type is narrow enough, such as `Set<String>`, collections can't be nested, and no node can be built.

#### Graph size limits

Check which limits apply to the entry point: depth, number of objects and references, and size. Then check whether they hold against the variations under [Adapting to the countermeasures](#adapting-to-the-countermeasures): a wider graph against a depth limit, fewer objects per level against a reference limit, and a cycle against both. Running `dsdos test` with the same limits shows what passes.

#### Timeouts

If the entry point relies on a timeout, check that the deserializing thread actually stops. Run a payload that exceeds the timeout and watch the CPU use of the process after the timeout has fired. If the process keeps a CPU core busy, the thread hasn't been stopped (see [Limiting the time](#limiting-the-time)).

## Mitigation

The measures below act on different features of the technique: the input, the child-recursive method, the trampoline, the shared references, and the classes, then the size and duration of the work and the rate of requests. Of these, two work regardless of the details of the payload: not deserializing untrusted data, and limiting the time where the computation actually stops at the limit, as it does in a separate process. Where a measure stops SerialDOS but not a related technique, a note says so.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes the problem together with the rest of insecure deserialization. An application that reads a data interchange format such as JSON directly into types it specifies receives no shared references, and the data can't bind to classes that would serve as a trampoline or a node. This makes the interface less flexible, and depending on the implementation it can require extensive changes.

### Avoiding child-recursive methods

If a child-recursive method no longer visits a shared node more than once, its cost follows the number of nodes instead of the number of paths, and the technique no longer works. The options below use hash code computation as the example; they apply to other child-recursive methods in the same way.

**Reusing hash codes** means remembering the hash code of each node once it has been computed, and using the remembered value when the same node is reached again. The cost then follows the number of nodes. The two ways to do this differ in how long the value is remembered.

A cache in the object itself keeps the value across computations, so it works only for immutable objects. For a mutable collection, a cached hash code goes stale when the elements change. Two equal collections can then have different hash codes, and lookups in hash tables that contain them fail.

A record kept during one computation is discarded when the outermost call returns, so it works for mutable collections as well. The record is keyed by identity (whether two references point to the same object) rather than by equality. It adds memory and time to every hash code computation.

**Excluding the fields that hold collections** from the hash code works for the application's own data classes. Equal objects still have equal hash codes, so the contract holds.

Reusing hash codes changes the collection library itself. Where the standard collections define their hash code from their contents and don't cache it, as on Java, an application can't apply hash code reuse to those collections.

> **Note:** Each option affects only the method it is applied to. Applied to hashing alone, it leaves other child-recursive methods that visit the same graph, such as the string conversion of Pufferfish, at exponential cost. Reusing hash codes also can't handle a collection that contains itself: the node being computed has no value yet, so a cycle (Turtles all the way down) still recurses until it reaches the limit of the stack.

### Keying hash tables by identity

If the hash tables that a deserializer rebuilds compare their keys by identity, rebuilding them calls no method of the keys, and there is no trampoline. The `Map` and `Set` of JavaScript, for example, compare object keys by identity [[5]](#references). The cost is semantic: two equal but distinct keys stay distinct, and a lookup fails when its key is equal but not the same object. A runtime whose standard sets and maps use equality can't switch to identity without changing the behavior of the programs that use them.

> **Note:** This removes only the trampoline that computes hash codes. Other calls of a child-recursive method during deserialization, such as the string conversion that Pufferfish uses, remain.

### Rejecting shared references

A serializer that rejects shared references, or doesn't preserve them, makes the many-to-many pattern impossible. Without shared references the graph is a tree, every path leads to its own copy of a node, and the payload grows as fast as the work. A limit on the size of the stream then bounds the work. The cost is that legitimate data that shares objects between collections, or contains cycles, can no longer be rebuilt unchanged.

### Counting the paths

Where shared references are needed, a deserializer could count the paths of the graph before it hashes anything, and reject a crafted object graph whose count exceeds a threshold. The number of paths in an acyclic graph can be counted in time proportional to the size of the graph.

This needs the whole graph before any collection is rebuilt, while deserializers usually rebuild each collection as soon as its elements have been read. A filter that receives one object at a time, with only its class, the nesting depth, and the number of references so far, can't express this check.

> **Note:** A cycle makes the number of paths infinite, and a count that assumes an acyclic graph doesn't notice it. The check must reject cycles below a hash-based collection explicitly, or a collection that contains itself (Turtles all the way down) still passes.

### Restricting the classes

A class allowlist stops SerialDOS if it leaves the attacker without a trampoline (no hash-based set or map at all) or without a node (no collection whose hash code depends on its contents). An allowlist for ordinary data usually contains both, often several of each, and the attacker can use any of them. A denylist doesn't stop it: it targets known code-execution gadgets and isn't designed to reject the collections that serve as trampolines and nodes.

### Limiting the size of the graph

Limits on the depth and the number of references bound the size of the graph that a payload can build. They bound the work only if both are limited and the limits are low, because each limit alone leaves a way around it:

- A depth limit alone leaves the width free, and the work $w^n$ is unbounded at any fixed depth.
- A reference limit alone leaves the depth free, and width 2 needs only a handful of references per level.

Even with both limits, [a cycle](#amplification-with-a-cycle) multiplies the work by the number of recursion levels the stack allows. The limits that keep the amplified cost small are thus much lower than ordinary data needs. On Java, a combination that admits a graph ten levels deep with ten thousand objects also admits a payload that doesn't finish, even without a cycle. With a cycle, a combination of about a dozen levels and a few hundred references is already too generous (see the [Java measurements](java/jdk.md#limiting-the-size-of-the-graph)).

A limit on the size of the stream isn't effective against this technique, because the payload is small.

> **Note:** Depth and reference limits aren't effective against a cycle on its own (Turtles all the way down). A collection that contains itself adds one level of nesting and a single back-reference, whatever the depth of the recursion it causes. On a runtime whose recursion isn't bounded by a fixed stack, it then recurses without end, and no limit on the stream prevents it.

### Limiting the time

A time limit on deserialization bounds how long a payload occupies a thread, if the computation actually stops at the limit. Whether it stops depends on the cancellation model of the runtime.

**Cooperative cancellation** often leaves the computation running after a timeout. Under it, the running code itself checks for a request to stop and ends its work when it finds one. If the child-recursive method has no such check, the deserializing thread keeps running after the timeout.

**Forced termination** of a thread or task, where the runtime offers it, stops the computation at any point. It can leave shared state, such as locks and partly updated objects, inconsistent.

**A separate process** that is killed after the limit stops the work on any runtime. It costs a process per call and a way to pass the result back.

**Inserting a check** for a request to stop into the child-recursive methods makes them stoppable under cooperative cancellation, as shown for Java with AspectJ [[2]](#references). Only the methods that receive the check are stopped, so a node class without the check keeps running, and the runtime library of the whole application is modified.

> **Note:** A time limit doesn't bound memory. A child-recursive method that accumulates memory, as in Pufferfish, can exhaust the memory of the process before the time limit is reached; only a separate process isolates memory as well.

The measures available differ between runtimes. Their details are on the realization pages listed under [Applicability](#applicability).

### Limiting the rate of requests

A limit on how often and how many at a time a client may send requests to an entry point bounds the total work that one client can cause [[6]](#references). It complements [limiting the size of the graph](#limiting-the-size-of-the-graph) or [limiting the time](#limiting-the-time). When those bound the work of each request, a single small payload no longer causes unbounded work, and the attacker has to send many requests instead. The rate limit restricts those requests.

A rate limit alone doesn't stop the technique. Without a bound on the work of each request, a few requests within any rate occupy every thread. The limit also has to be set per client, low enough for the bounded work of each request. Even then, requests spread over many clients evade a limit per client. Where many legitimate users appear as one client, for example behind a proxy, a tight limit also blocks them.

## References

1. Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
2. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
3. GWT, `ServerSerializationStreamReader.java` (GWT RPC): <https://github.com/gwtproject/gwt/blob/main/user/src/com/google/gwt/user/server/rpc/impl/ServerSerializationStreamReader.java>
4. GWT, `Collection_ServerCustomFieldSerializerBase.java` (GWT RPC): <https://github.com/gwtproject/gwt/blob/main/user/src/com/google/gwt/user/server/rpc/core/java/util/Collection_ServerCustomFieldSerializerBase.java>
5. MDN Web Docs, *Map*, section "Key equality": <https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Map#key_equality>
6. OWASP API Security Top 10 2023, *API4:2023 Unrestricted Resource Consumption*: <https://github.com/OWASP/API-Security/blob/master/editions/2023/en/0xa4-unrestricted-resource-consumption.md>
7. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
