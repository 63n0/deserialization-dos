---
title: Pufferfish
weight: 20
---

## Summary

Pufferfish is a denial-of-service technique that exhausts the heap during deserialization. The attacker uses an object graph in which several objects refer to the same object. Because the references are shared, few nodes are enough to make the number of paths from the root object to the bottom grow exponentially with the depth of the graph. When the deserializing thread processes the graph, for example by converting it to a string, the results of the paths accumulate and are held in memory as a whole. As a result, the size of what accumulates also grows exponentially with the depth, until the heap runs out. Traversing the graph also consumes CPU time, but the heap usually runs out first. String conversion is only an example, and the technique isn't limited to it.

Pufferfish uses an object graph of the same shape as [SerialDOS](../serialdos/README.md); the difference is the method that processes the graph. The child-recursive method that SerialDOS uses doesn't use more memory in proportion to the number of paths. The method that Pufferfish uses, in contrast, accumulates a result with every path it visits, so its memory use keeps growing. Dietrich et al. call this property, that the use of a resource grows as the method traverses, *resource-monotonic* [[1]](#references). The following sections follow their abstraction.

## Mechanism

Pufferfish makes a method that accumulates a result for every path process a graph with many paths. String conversion serves as the example here. The graph has the shape of the [SerialDOS](../serialdos/README.md#mechanism) graph, a stack of levels. Each object in the graph is a *node*, and here the nodes are collections. Every level holds $w$ nodes (the *width*), and every node except those of the bottom level refers to all $w$ nodes of the next level. The following graph has width 2 and depth 3.

![Object graph of Pufferfish with width 2 and depth 3](graph.svg)

`r` is the root object, and the subscripts of `n` give the level and the position in the level. Each arrow is a reference.

A method that converts a collection to a string converts each element and concatenates the converted values in order. The elements are collections too, so the method recurses into the next level. It also doesn't reuse an earlier value when several paths lead to the same node. So a call that converts the root object visits every path, and appends the text at the bottom once for every path that leads there. A graph of depth $n$ and width $w$ has $w^n$ paths, so the finished string has at least $w^n$ characters. The graph itself, in contrast, has only $n w$ collections and about $n w^2$ references.

The deserializing thread builds this long string on the heap, intermediate values included. The length of the string grows about $w$ times with each level, and the memory and running time it needs grow at the same rate. But the heap usually reaches its limit with a string that is still short enough for the running time not to matter. For example, for a graph of width 2 whose bottom nodes hold a one-character string, Dietrich et al. give the length of the result as $2^{n+3}-5$ characters [[1]](#references). At depth 100 that is about $10^{31}$ characters. Even at 1 B per character, that makes about $10^{22}$ GB, so the conversion can't complete.

Pufferfish differs from SerialDOS in the resource that the method consumes, not in the shape of the graph. SerialDOS uses a method, such as a hash code computation, whose work is proportional to the number of paths but that doesn't accumulate results of the paths it has visited. Pufferfish uses a method, such as string conversion, that accumulates a result for the paths it visits and so occupies heap in proportion to their number.

Both the width and the depth increase the load, but in different ways. The size of the payload follows the number of references, $n w^2$, so it grows linearly with the depth and quadratically with the width. The size of the result follows $w^n$, so it grows exponentially with the depth and polynomially, with degree $n$, with the width. A larger width also needs fewer levels, but only in inverse proportion to $\log w$, while the references per level grow with $w^2$. So width 2 gives the smallest payload for a result of a given size. But a larger width reaches that size with a shallower graph. This relation is the same as in [SerialDOS](../serialdos/README.md#mechanism).

## Requirements

Pufferfish combines the same three features as [SerialDOS](../serialdos/README.md#requirements), with one difference in the method: a many-to-many pattern in the object graph, a child-recursive method that is *resource-monotonic*, and a trampoline. It works only when every one of them is present.

### Many-to-many pattern

Objects of the same type are each referenced by more than one object and refer to more than one object, as in [SerialDOS](../serialdos/README.md#many-to-many-pattern). This needs a serializer that preserves shared references, and the graph itself must be acyclic. The method follows references, so on a cycle it keeps recursing until it reaches the limit of the stack or of the memory, instead of producing the result of about $w^n$ that Pufferfish relies on.

> **Note:** On a cycle the recursion doesn't simply run until it reaches the limit of the stack. Because the resource-monotonic method accumulates memory at each level, the result built before the recursion reaches that limit can exhaust the memory first. This is the amplification that [Turtles all the way down](../turtles/README.md#amplification) builds on, and it can be derived from the observation that the work and the allocation of each level add up before the limit of the stack is reached [[2]](#references).

### Resource-monotonic child-recursive method

Invoking the method on an object invokes it on the objects that the object refers to, and the memory the program uses grows, by the size of the result, as the method traverses. String conversion is the example: the conversion of a collection is built from the conversions of its elements, without caching and without a guard against repeated visits. The result repeats the text of a shared node once per path that leads to it, so any class whose string conversion is defined from its contents can serve as a node.

This is the feature that separates Pufferfish from SerialDOS. A method that doesn't accumulate the results of the paths, such as a hash code computation, makes [SerialDOS](../serialdos/README.md) instead, which exhausts time alone. One payload can have the features of both. Where the trampoline reaches a resource-monotonic method through a method that isn't, such as a string comparison that first asks for a hash code, the computation that runs first depends on the order in which the trampoline calls them. [Choosing the trampoline](#choosing-the-trampoline) describes the choice.

### Trampoline

Deserialization itself must invoke the resource-monotonic method on the rebuilt objects. A trampoline that converts an element to a string directly, from its own `readObject`, is the simplest, but a runtime need not have one. Where it doesn't, the trampoline reaches the string conversion through another method, such as an equality test that compares one element with the string conversion of another. Only the root of the graph needs to be a trampoline, and the node class and the trampoline class need not be the same.

### Choosing the trampoline

Where the trampoline reaches the string conversion through a method that also visits the graph, the choice of trampoline and node decides whether Pufferfish runs at all. A trampoline that asks for the hash code of a node before converting it to a string runs the hash code computation first. When that hash code is child-recursive too, the computation of [SerialDOS](../serialdos/README.md) exhausts the time before the string conversion exhausts the memory, and the payload acts as SerialDOS. Dietrich et al. note the same interaction: with hashed nodes the long-running SerialDOS scenario takes place before the memory runs out [[1]](#references). Two choices avoid this: a trampoline that reaches the string conversion without hashing, and a node whose hash code isn't child-recursive. The realization pages describe the classes that offer each.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**\
  Applicable. The collections of `java.util` serve as nodes through their `toString()`, and the deserialization of several classes reaches `toString()`, directly or through an equality test. See [Pufferfish on Java with jdk](java/jdk.md).

Other runtimes and serializers aren't documented yet.

## Impact

The payload exhausts the memory of the process and the CPU time of the thread that deserializes it, at a size the attacker chooses. With width 2, each level doubles the size of the result and adds a constant number of references to the payload. The conversion holds the whole result at once, so once the result exceeds the free heap the allocation fails, and on many runtimes the deserialization ends with an out-of-memory error.

Because the heap is shared, the failure isn't confined to the deserializing thread: while the heap is full, an allocation on any thread can fail, so threads that serve other requests fail as well. A payload whose result barely fits in the heap keeps the memory occupied while the conversion runs.

## Detection

Pufferfish is detected like [SerialDOS](../serialdos/README.md#detection), with the memory of the process watched alongside the response time, because the result accumulates on the heap.

### Black-box testing

A black-box test confirms that an entry point deserializes, then sends payloads that differ only in depth and compares their effect, as for [SerialDOS](../serialdos/README.md#black-box-testing). The difference is that a small increase in depth multiplies the memory, so the step between depths is smaller: a payload that completes at one depth can exhaust the heap one or two levels deeper. The test raises the depth in single steps and stops as soon as the process shows memory pressure or fails, rather than driving every payload to completion.

### White-box review

A white-box review starts from the places where untrusted data reaches a deserializer that rebuilds collections, and checks which classes it admits, following [SerialDOS](../serialdos/README.md#white-box-review). For Pufferfish it looks for a node whose string conversion is defined from its contents, and a trampoline that reaches string conversion during deserialization, whether directly or through another method such as an equality test.

## Mitigation

The measures that stop Pufferfish are those of [SerialDOS](../serialdos/README.md#mitigation), applied to string conversion in place of hashing, with one measure that bounds this technique in particular. Of the shared measures, two work regardless of the details of the payload: not deserializing untrusted data, and running the deserialization in a separate process that is terminated at a limit.

### Limiting the memory

A limit on the heap of the process bounds the size of the result that a payload can build, and makes the deserialization fail at the limit instead of taking the whole memory of the machine. The deserializing thread fails with an out-of-memory error once the result exceeds the free heap, and the objects allocated so far become collectable, so the process continues.

The limit doesn't confine the failure to the deserializing thread. While the heap is full, an allocation on another thread can fail first, so a request that carries the payload can make an unrelated request fail. A heap small enough to reject the payload quickly is also small enough to constrain the legitimate work of the application. Running the deserialization in a separate process with its own heap limits the memory without affecting the threads that serve other requests (see [Limiting the time and memory in a separate process](#limiting-the-time-and-memory-in-a-separate-process)).

### Limiting the time and memory in a separate process

Deserializing in a separate process that is terminated at a time and memory limit bounds both resources that Pufferfish consumes, on any runtime, whatever classes the deserializer admits. This is the measure that [limiting the time](../serialdos/README.md#limiting-the-time) describes for SerialDOS, and the only shared measure that bounds the memory as well. A time limit inside the process doesn't, because the result can fill the heap before the limit fires. Its cost is a process per call and a way to pass the result back.

### Measures shared with SerialDOS

The remaining measures are those of [SerialDOS](../serialdos/README.md#mitigation), and each applies to string conversion as it does to hashing, because both are child-recursive methods over the same graph.

**[Not deserializing untrusted data](../serialdos/README.md#not-deserializing-untrusted-data)** removes the problem together with the rest of insecure deserialization, and is the only measure besides a separate process that doesn't depend on the shape of the payload.

**[Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)** stops the technique where it keeps the string conversion from visiting a shared node more than once, for example by leaving the fields that hold collections out of the conversion. The standard collections define their string conversion from their contents, so an application can't apply it to them.

**[Rejecting shared references](../serialdos/README.md#rejecting-shared-references)** makes the many-to-many pattern impossible, so the result grows only as fast as the payload.

**[Counting the paths](../serialdos/README.md#counting-the-paths)** rejects a graph whose number of paths exceeds a threshold, before anything is converted.

**[Restricting the classes](../serialdos/README.md#restricting-the-classes)** stops the technique where it leaves the attacker without a node whose string conversion depends on its contents, or without a trampoline that reaches string conversion.

**[Limiting the size of the graph](../serialdos/README.md#limiting-the-size-of-the-graph)** bounds the result through the depth and the number of references, and the limits that keep the result small are lower than for SerialDOS, because a shallower graph already fills the heap.

**[Limiting the rate of requests](../serialdos/README.md#limiting-the-rate-of-requests)** bounds the total work and memory that one client can cause, and complements the measures that bound each request.

> **Note:** A time limit on its own doesn't bound the memory. A resource-monotonic method can fill the heap before the time limit fires, so a measure that stops SerialDOS by stopping the thread after a timeout leaves Pufferfish to exhaust the memory first. Only a separate process, or a heap limit that makes the allocation fail, bounds the memory.

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
