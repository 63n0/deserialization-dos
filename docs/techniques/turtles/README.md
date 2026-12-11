---
title: Turtles all the way down
linkTitle: Turtles
weight: 20
---

## Summary

*Turtles all the way down* is a technique that makes a deserializer rebuild a collection that contains itself, directly or through other collections, and then call a recursive method on it that follows the cycle until it reaches the limit of the stack. The common example of such a method is hash code computation. Unlike [SerialDOS](../serialdos/README.md), it needs no shared references between levels and does no exponential work: it exhausts the stack of the thread, not its CPU time. On Java, a payload of about a hundred bytes ends the deserialization with an error within milliseconds.

Dietrich et al. described the technique for Java as the first of three object-graph attacks, together with SerialDOS and Pufferfish, and analyzed each as a combination of general features [[1]](#references). Their payload is a list that contains itself, used as a key of a hash map. This page follows their abstraction.

## Mechanism

The cost comes from a method that recurses into the contents of an object and has no guard against an object on its own current path. This page uses hash code computation as the example. Where the hash code of a collection is defined from the hash codes of its elements, a collection that contains itself has no finite hash code: computing it requires computing it again [[2]](#references). The following figure shows the smallest such graph, a collection `n` that contains itself, and a cycle of three collections; each arrow means "contains," and `r` is the collection that the deserializer rebuilds last.

![Two graphs: a collection n that contains itself, and three collections n1, n2, and n3 that contain each other in a cycle, each held by a root r](cycle.svg)

Computing the hash code of `n` calls the same computation on `n` again, and each call takes one more frame of the stack. The recursion doesn't end by itself. Where the runtime bounds the stack, the recursion reaches the limit, and the computation ends with an error. A longer cycle changes only the number of collections that the recursion passes through; the depth of the recursion is set by the stack, not by the payload.

A deserializer that triggers such a computation lets a few bytes end the deserialization with that error. Rebuilding a hash-based collection, `r` in the figure, puts each element into a hash table, which asks for the element's hash code. The serializer rebuilds the reference from the last collection of the cycle to the first one as written, so the cycle is complete by the time `r` hashes it.

The work is small and doesn't grow with the payload. The recursion stops at the limit of the stack after a few milliseconds, and a larger payload doesn't make it go deeper. What matters is how the application treats the error, which differs from the errors that the deserializer reports for a malformed stream (see [Impact](#impact)). The cycle can also multiply the cost of a SerialDOS graph, as [Amplification with a cycle](../serialdos/README.md#amplification-with-a-cycle) describes; this page covers the cycle on its own.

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

The payload ends the deserialization with an error at the limit of the stack, after little work and from a few bytes. Whether that denies service depends on how the application handles that error, because it differs from the errors that a deserializer reports for a malformed stream:

- Code that handles only the errors of malformed input lets it pass, and it ends whatever runs the deserialization, such as the handling of a request or a worker thread.
- The error carries a trace of the recursion. Each payload that the application logs adds a large stack trace to the log.
- Each payload costs a few milliseconds of CPU time, and many requests add up.

In the case studies of Dietrich et al. on Jenkins and JBoss, the technique had little effect on the response times of other requests: the threads that handled the payloads ended with a stack overflow, and the servers replaced them [[1]](#references). They note that the replacement of threads and the logging of errors could become measurable under a higher load.

The amount of work per payload doesn't grow with the payload, so unlike SerialDOS, a single request doesn't occupy a thread for long. With a SerialDOS graph inside the cycle, the recursion repeats the work of the graph at every level, and the payload exhausts CPU time (see [Amplification with a cycle](../serialdos/README.md#amplification-with-a-cycle)).

## Detection

Turtles all the way down can be detected from outside, by comparing a payload with a cycle against the same payload without it, and from inside, by reviewing what a deserializer admits and how the application handles the error.

### Black-box testing

A black-box test first confirms that an entry point deserializes, with a well-formed payload of negligible cost, as for [SerialDOS](../serialdos/README.md#confirming-deserialization). It then sends two payloads that differ only in the reference that closes the cycle: a root that holds a collection that holds itself, and a root that holds an empty collection. If the first ends in an error response, or in a closed connection, and the second doesn't, the entry point rebuilds the cycle and hashes it. The response comes back quickly in both cases; the evidence is the difference in the outcome, not the time.

Where the logs or the threads of the server can be observed, they confirm the result: a stack trace that repeats the hash code method of a collection, or a worker thread that is replaced after the request.

### White-box review

A white-box review checks the same classes as for SerialDOS ([Deserializable classes](../serialdos/README.md#deserializable-classes)): a node and a trampoline are enough, and the node needs no shared references. It then checks how the code around the deserializer handles an error at the limit of the stack: which errors it catches, whether an uncaught one ends a thread that isn't replaced, and what the application logs for it.

## Mitigation

The measures below act on the input, the child-recursive method, the cycle, the classes, and the handling of the error. Several of them are the measures of [SerialDOS](../serialdos/README.md#mitigation) and are only summarized here with what differs for a cycle.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes the technique together with the rest of insecure deserialization, as for [SerialDOS](../serialdos/README.md#not-deserializing-untrusted-data). A data interchange format that the application reads into types it specifies can't express a cycle.

### Guarding child-recursive methods against cycles

A child-recursive method that marks the objects on its current path, and treats a marked object as a leaf when it reaches that object again, ends on a cycle. The marker can be a flag in the object, set while its hash code is being computed, or a set of the objects on the current path, kept by identity. Either way the result for a cycle is a convention, such as treating the inner occurrence as empty, and the contract between hashing and equality has to hold for it.

Ruby guards its hash computation this way (see [Applicability](#applicability)). Dietrich et al. also suggest guarding against uncontrolled recursion by querying the stack, where the language offers an API for it [[1]](#references).

The guard stops the recursion only in the methods that have it. A collection library whose collections don't guard their methods leaves every one of them as a node. Reusing hash codes, which stops SerialDOS, doesn't stop this technique (see [Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)).

### Keying hash tables by identity

If the hash tables that a deserializer rebuilds compare their keys by identity, rebuilding them calls no method of the keys, and there is no trampoline. The measure and its cost are the same as for [SerialDOS](../serialdos/README.md#keying-hash-tables-by-identity).

### Rejecting cycles

A serializer that rejects references to an object under reconstruction makes a cycle impossible. Unlike [rejecting shared references](../serialdos/README.md#rejecting-shared-references), this keeps graphs in which several objects refer to the same object, and rejects only the graphs that loop back. Legitimate data with cycles, such as objects that refer to their parent, can then no longer be rebuilt unchanged.

### Restricting the classes

A class allowlist stops the technique if it leaves the attacker without a trampoline or without a node, as for [SerialDOS](../serialdos/README.md#restricting-the-classes). One node class is enough, since a single collection that contains itself forms the cycle.

### Handling the error at the limit of the stack

Catching the error at the call to the deserializer turns the payload into a rejected input. Dietrich et al. deserialize in a worker thread and turn the error that ends it into a security exception for the application [[1]](#references). Where the runtime unwinds the stack and lets the thread continue, the cost of each payload is then the few milliseconds of the recursion, and the application can answer the request as for any other malformed input. The handler has to catch this error explicitly, because handlers for the errors of malformed input don't, and it should log the event without the full trace.

The measure doesn't stop the work before the error. With [a SerialDOS graph inside the cycle](../serialdos/README.md#amplification-with-a-cycle), the error comes only after the work of the graph has been repeated at every level of the recursion, so catching it doesn't bound the CPU time.

### Limiting the size of the graph

Limits on the depth and the number of references don't stop a cycle [[1]](#references): a collection that contains itself adds one level of nesting and one reference, whatever the depth of the recursion it causes, as the [note under SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph) says. The shortest cycle is one collection under the trampoline, so a depth limit stops it only when the limit is lower than these few levels, which also rejects ordinary nested data.

### Limiting the time

A time limit doesn't apply, because the recursion ends at the limit of the stack before any reasonable timeout. It matters only for the amplification with a SerialDOS graph, which [SerialDOS](../serialdos/README.md#limiting-the-time) discusses.

### Limiting the rate of requests

A limit on how often a client may send requests bounds the total work and the number of errors that one client can cause [[3]](#references). Each payload costs little, so the limit concerns the volume of requests and logs rather than the duration of each. Its limits are the same as for [SerialDOS](../serialdos/README.md#limiting-the-rate-of-requests).

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2.2, 2.5, 3, 4, and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.Collection` (Java SE API), on self-referential instances: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
3. OWASP API Security Top 10 2023, *API4:2023 Unrestricted Resource Consumption*: <https://github.com/OWASP/API-Security/blob/master/editions/2023/en/0xa4-unrestricted-resource-consumption.md>
