---
title: Turtles all the way down
linkTitle: Turtles
weight: 20
---

## Summary

*Turtles all the way down* is a technique that makes a deserializer rebuild a collection that contains itself, directly or through other collections, and then call a recursive method on it that follows the cycle until it reaches the limit of the stack. The common example of such a method is hash code computation. On its own, the cycle needs no shared references and does little work: on Java, a payload of about a hundred bytes ends the deserialization with an error within milliseconds.

The cycle is also an amplifier for other payloads. Whatever a collection of the cycle holds before the reference that continues the cycle is processed again at every level of the recursion, so its cost is multiplied by the number of levels that the stack allows, thousands on Java. With a long list, the CPU time grows more than ten thousand times; with a [SerialDOS](../serialdos/README.md) graph, the cost of the graph is multiplied; with a method that accumulates memory, such as string conversion, memory can run out before the stack (see [Amplification](#amplification)).

Dietrich et al. described the technique for Java as the first of three object-graph attacks, together with SerialDOS and Pufferfish, and analyzed each as a combination of general features [[1]](#references). Their payload is a list that contains itself, used as a key of a hash map. This page follows their abstraction. The paper treats the cycle on its own; its use as an amplifier can be derived from the paper and from a later observation on recursion [[4]](#references).

## Mechanism

The cost comes from a method that recurses into the contents of an object and has no guard against an object on its own current path. This page uses hash code computation as the example. Where the hash code of a collection is defined from the hash codes of its elements, a collection that contains itself has no finite hash code: computing it requires computing it again [[2]](#references). The following figure shows the smallest such graph, a collection `n` that contains itself, and a cycle of three collections; each arrow means "contains," and `r` is the collection that the deserializer rebuilds last.

![Two graphs: a collection n that contains itself, and three collections n1, n2, and n3 that contain each other in a cycle, each held by a root r](cycle.svg)

Computing the hash code of `n` calls the same computation on `n` again, and each call takes one more frame of the stack. The recursion doesn't end by itself. Where the runtime bounds the stack, the recursion reaches the limit, and the computation ends with an error. A longer cycle changes only the number of collections that the recursion passes through; the depth of the recursion is set by the stack, not by the payload.

A deserializer that triggers such a computation lets a few bytes end the deserialization with that error. Rebuilding a hash-based collection, `r` in the figure, puts each element into a hash table, which asks for the element's hash code. The serializer rebuilds the reference from the last collection of the cycle to the first one as written, so the cycle is complete by the time `r` hashes it.

On its own, the work is small and doesn't grow with the payload. The recursion stops at the limit of the stack after a few milliseconds, and a longer cycle doesn't make it go deeper. What matters then is how the application treats the error, which differs from the errors that the deserializer reports for a malformed stream (see [Impact](#impact)).

### Amplification

The cycle multiplies the cost of anything that the recursion visits at each level. If a collection of the cycle holds another element before the reference that continues the cycle, each level of the recursion processes that element and then recurses. The recursion still ends at the limit of the stack, but only after it has processed the element once per level. The number of levels is set by the stack, not by the payload.

This can be derived from two published observations. A collection that contains itself recurses until it reaches the limit of the stack [[1]](#references) [[2]](#references). The work that each level of a recursion does adds up before that limit is reached, and an allocation at each level can exhaust memory before the stack [[4]](#references).

The element, called the heavy element here, can be anything whose processing costs more than a frame of the stack:

- **A long collection**: hashing it takes time in proportion to its length, at every level.
- **A SerialDOS graph**: its cost grows exponentially with its depth, and the cycle multiplies it by the number of levels, as [Amplification with a cycle](../serialdos/README.md#amplification-with-a-cycle) describes. Because the graph shares references, it's the smallest heavy element in serialized form.
- **A long string or a large array, under a method that accumulates resources**: a method such as string conversion keeps the partial result of each level until the recursion returns. The memory grows with the number of levels times the size of the element, and can run out before the stack.

Dietrich et al. call methods that accumulate resources *resource-monotonic* and base *Pufferfish* on them [[1]](#references).

An element whose result the method caches doesn't amplify, because the method computes that result only once. The order of the elements matters as for SerialDOS: if the collection visits itself before the element, the recursion reaches the limit of the stack without processing the element.

## Requirements

Dietrich et al. attribute the technique to two features: a child-recursive method and a trampoline. Unlike SerialDOS and Pufferfish, it needs no many-to-many pattern [[1]](#references). The object graph also needs a cycle, which their payload forms with a collection that contains itself, and the method must have no guard against it. This page lists the cycle separately. The technique works only when all three are present.

### Cycle

An object reaches itself by following references. The serializer has to preserve references to objects under reconstruction, because the reference that closes the cycle points to a collection whose elements are still being read. A serializer that writes every occurrence of an object separately can't express a cycle at all.

The cycle has to be complete when the trampoline calls the child-recursive method, so it lies below the trampoline, not through it. A trampoline that is itself part of the cycle hashes its elements while still incomplete, and then the computation ends.

### Child-recursive method

Invoking the method on a collection invokes it on the elements of the collection, as for [SerialDOS](../serialdos/README.md#child-recursive-method). Here the method also doesn't mark the objects on its current path, so it follows the cycle until it reaches the limit of the stack. Any class with such a hash code can serve as a node of the cycle, sets and lists alike.

Unlike SerialDOS, the technique doesn't need a method that visits every path, and remembering the result of a node doesn't stop it: the node on the cycle has no result yet when the recursion comes back to it.

### Trampoline

Deserialization itself must invoke the child-recursive method on the rebuilt cycle, as for [SerialDOS](../serialdos/README.md#trampoline). Here the trampoline is the rebuilding of a hash-based collection that holds one collection of the cycle as an element or a key.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, the `readObject` methods of its hash-based sets and maps are trampolines, and the stack of a thread is fixed. See [Turtles all the way down on Java with jdk](java/jdk.md).
- **Ruby, `Marshal`**: not applicable, because the child-recursive method has a guard. Ruby computes the hash of a collection in a way that detects recursion and returns a constant value [[1]](#references). In a test on Ruby 3.3, `Marshal.load` rebuilt a hash whose key was an array that contained itself without an error.

Other runtimes and serializers aren't documented yet.

## Impact

On its own, the payload ends the deserialization with an error at the limit of the stack, after little work and from a few bytes. Whether that denies service depends on how the application handles that error, because it differs from the errors that a deserializer reports for a malformed stream:

- Code that handles only the errors of malformed input lets it pass, and it ends whatever runs the deserialization, such as the handling of a request or a worker thread.
- The error carries a trace of the recursion. Each payload that the application logs adds a large stack trace to the log.
- Each payload costs a few milliseconds of CPU time, and many requests add up.

In the case studies of Dietrich et al. on Jenkins and JBoss, the technique had little effect on the response times of other requests: the threads that handled the payloads ended with a stack overflow, and the servers replaced them [[1]](#references). They note that the replacement of threads and the logging of errors could become measurable under a higher load.

With a [heavy element](#amplification), the payload costs the element's cost times the number of levels, and the error comes only after that work. A single request can then occupy a thread for seconds, as with SerialDOS, or exhaust the memory of the process, which affects all its threads. On Java, a list whose hash code took about a millisecond kept a thread busy for 14 to 25 seconds before the error (see [Turtles all the way down on Java](java/README.md#amplification)).

## Detection

Turtles all the way down can be detected from outside, by comparing a payload with a cycle against the same payload without it, and from inside, by reviewing what a deserializer admits and how the application handles the error.

### Black-box testing

A black-box test first confirms that an entry point deserializes, with a well-formed payload of negligible cost, as for [SerialDOS](../serialdos/README.md#confirming-deserialization). It then sends two payloads that differ only in the reference that closes the cycle: a root that holds a collection that holds itself, and a root that holds an empty collection. If the first ends in an error response, or in a closed connection, and the second doesn't, the entry point rebuilds the cycle and hashes it. The response comes back quickly in both cases; the evidence is the difference in the outcome, not the time.

Where the logs or the threads of the server can be observed, they confirm the result: a stack trace that repeats the hash code method of a collection, or a worker thread that is replaced after the request.

A third payload tests the amplification: the same cycle with a heavy element before the reference that closes it. If the response time grows with the size of the element, the cycle multiplies it. The element should start small, because the time grows by the number of levels at once.

### White-box review

A white-box review checks the same classes as for SerialDOS ([Deserializable classes](../serialdos/README.md#deserializable-classes)): a node and a trampoline are enough, and the node needs no shared references. It then checks how the code around the deserializer handles an error at the limit of the stack: which errors it catches, whether an uncaught one ends a thread that isn't replaced, and what the application logs for it.

## Mitigation

The measures below act on the input, the child-recursive method, the cycle, the classes, and the handling of the error. Several of them are the measures of [SerialDOS](../serialdos/README.md#mitigation) and are only summarized here with what differs for a cycle.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes the technique together with the rest of insecure deserialization, as for [SerialDOS](../serialdos/README.md#not-deserializing-untrusted-data). A data interchange format that the application reads into types it specifies can't express a cycle.

### Guarding child-recursive methods against cycles

A child-recursive method that marks the objects on its current path, and treats a marked object as a leaf when it reaches that object again, ends on a cycle. The marker can be a flag in the object, set while its hash code is being computed, or a set of the objects on the current path, kept by identity. Either way the result for a cycle is a convention, such as treating the inner occurrence as empty, and the contract between hashing and equality has to hold for it.

Ruby guards its hash computation this way (see [Applicability](#applicability)). The guard also stops the amplification, because the recursion ends after the first level. Dietrich et al. also suggest guarding against uncontrolled recursion by querying the stack, where the language offers an API for it [[1]](#references).

The guard stops the recursion only in the methods that have it. A collection library whose collections don't guard their methods leaves every one of them as a node. Reusing hash codes, which stops SerialDOS, doesn't stop this technique (see [Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)).

### Keying hash tables by identity

If the hash tables that a deserializer rebuilds compare their keys by identity, rebuilding them calls no method of the keys, and there is no trampoline. The measure and its cost are the same as for [SerialDOS](../serialdos/README.md#keying-hash-tables-by-identity).

### Rejecting cycles

A serializer that rejects references to an object under reconstruction makes a cycle impossible. Unlike [rejecting shared references](../serialdos/README.md#rejecting-shared-references), this keeps graphs in which several objects refer to the same object, and rejects only the graphs that loop back. Legitimate data with cycles, such as objects that refer to their parent, can then no longer be rebuilt unchanged.

### Restricting the classes

A class allowlist stops the technique if it leaves the attacker without a trampoline or without a node, as for [SerialDOS](../serialdos/README.md#restricting-the-classes). One node class is enough, since a single collection that contains itself forms the cycle.

### Handling the error at the limit of the stack

Catching the error at the call to the deserializer limits what the cycle on its own does to the application, but not what a payload costs. Dietrich et al. deserialize in a worker thread and turn the error that ends it into a security exception for the application [[1]](#references). Where the runtime unwinds the stack and lets the thread continue, the application can answer the request as for any other malformed input, without losing a thread. The handler has to catch this error explicitly, because handlers for the errors of malformed input don't, and it should log the event without the full trace.

The measure doesn't bound the work before the error. With a [heavy element](#amplification), the error comes only after the element has been processed at every level, so catching it bounds neither the CPU time nor the memory. Trail of Bits note the same for recursion in general: by the time the stack overflows, the resources have already been used, and catching the error isn't enough [[4]](#references). Under a method that accumulates memory, the process can also run out of memory first, and that error can occur in any thread of the process.

Catching the error is a measure against its side effects, such as ended threads and long logs, not against the technique. It needs a measure that stops the cycle or bounds the work as well, such as [rejecting cycles](#rejecting-cycles), [restricting the classes](#restricting-the-classes), or [limiting the time](#limiting-the-time).

### Limiting the size of the graph

Limits on the depth and the number of references don't stop a cycle [[1]](#references): a collection that contains itself adds one level of nesting and one reference, whatever the depth of the recursion it causes, as the [note under SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph) says. The shortest cycle is one collection under the trampoline, so a depth limit stops it only when the limit is lower than these few levels, which also rejects ordinary nested data.

A [heavy element](#amplification) adds to the size of the graph. A long collection adds a reference per element, and a long string or a large array adds to the length of the stream, so limits on these can bound the amplification. A SerialDOS graph adds little, as for [SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph).

### Limiting the time

A time limit doesn't matter for the cycle on its own, which ends at the limit of the stack before any reasonable timeout. It bounds the CPU time of an [amplified](#amplification) payload, whose cost lies before the error, under the same conditions as for [SerialDOS](../serialdos/README.md#limiting-the-time). It doesn't bound memory that a method accumulates faster than the time runs out; a memory limit on a separate process contains that.

### Limiting the rate of requests

A limit on how often a client may send requests bounds the total work and the number of errors that one client can cause [[3]](#references). On its own each payload costs little, so the limit concerns the volume of requests and logs; an amplified payload costs as much as a SerialDOS one. Its limits are the same as for [SerialDOS](../serialdos/README.md#limiting-the-rate-of-requests).

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2.2, 2.5, 3, 4, and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.Collection` (Java SE API), on self-referential instances: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
3. OWASP API Security Top 10 2023, *API4:2023 Unrestricted Resource Consumption*: <https://github.com/OWASP/API-Security/blob/master/editions/2023/en/0xa4-unrestricted-resource-consumption.md>
4. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
