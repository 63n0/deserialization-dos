---
title: Turtles all the way down
linkTitle: Turtles all the way down
weight: 20
---

## Summary

*Turtles all the way down* is a technique that makes a deserializer rebuild a collection that refers to itself, directly or through other collections, and then call a recursive method on it during deserialization. The common example of such a method is hash code computation. A hash code computation that follows a cycle of references doesn't end: it calls itself recursively until it reaches the limit of the stack.

The attacker makes the collection on the cycle hold another element, the heavy element, before its reference to itself. The hash code computation processes the heavy element again at every recursive call, so the work is the cost of the heavy element times the depth of recursion that the stack limit allows. On Java, that depth reaches thousands. With a list of a million elements as the heavy element, the CPU time is more than ten thousand times that of processing the list once. With a [SerialDOS](../serialdos/README.md) graph, the work of SerialDOS is multiplied by the depth of recursion. With a method that keeps its partial result while it recurses, such as string conversion, the heap can run out before the stack (see [Amplification](#amplification)).

Without a heavy element, the hash code computation ends with an error at the stack limit, and the work is small. On Java, a payload of about a hundred bytes ends the deserialization with an error within milliseconds.

Dietrich et al. described Turtles all the way down as the first of three object-graph attacks on Java; the other two are SerialDOS and Pufferfish. They analyzed each attack as a combination of general features [[1]](#references). The paper's payload is a list that holds itself, used as a key of a map. This page follows the paper's abstraction.

## Mechanism

The cost comes from a method that recurses into the objects that an object refers to, and doesn't recognize an object whose recursive processing is still in progress. This page uses hash code computation as the example. Where the hash code of a collection is computed from the hash codes of its elements, computing the hash code of a collection that refers to itself needs the hash code of that same collection, which is still being computed [[2]](#references).

The following figure shows a collection `s` that refers to itself, and a collection `n₁` that refers to itself through `n₂` and `n₃`. Each arrow means "refers to," and its number gives the order in which deserialization restores the references. A dashed arrow is a back-reference to an object that deserialization has already started to read. `r₁` and `r₂` are hash-based collections, which deserialization completes last.

![A graph in which r1 refers to s and s refers to itself, and a graph in which r2, n1, n2, and n3 refer to each other in turn and n3 refers to n1. The numbers on the arrows give the order in which references are restored](cycle.svg)

The hash code computation of `s` calls the hash code computation of itself as an element, and each call adds a frame to the stack. The recursive calls don't end by themselves. On a runtime with a stack limit, they reach the limit, and the hash code computation ends with an error. One collection is enough to form the cycle, and while the object graph stays shallow, the recursive calls go on until they reach the stack limit. How deep the recursion goes before the limit, and what happens at the limit, depend on the runtime.

A serializer that calls a hash code computation during deserialization lets a few bytes start these recursive calls. When it rebuilds a hash-based collection such as `r₂`, the serializer computes the hash code of each element to put the element into a hash table. Deserialization restores references depth-first, so `r₂` calls the hash code computation of its element `n₁` only after every reference below `n₁` has been restored. By then, the back-reference numbered 4 in the figure, which closes the cycle, has been restored as well.

### Amplification

A collection that refers to itself amplifies the work on its other elements. The hash code computation visits the elements depth-first, so each recursive call processes the elements stored before the reference to itself and then recurses. The recursive calls still end at the stack limit, but by then they have processed the earlier elements as many times as the depth of recursion. The number of times is set by the stack limit, not by the payload.

The paper doesn't discuss the amplification, but it can be derived from two published observations. The hash code computation of a collection that refers to itself recurses until it reaches the stack limit [[1]](#references) [[2]](#references). According to Trail of Bits, the work that each level of a recursion does adds up before the stack limit is reached, and if each level allocates memory, the heap can run out before the stack [[4]](#references).

This page calls an element stored before the reference to itself the heavy element. Any element whose processing costs more than a frame of the stack can be a heavy element:

- **A collection with many elements**: its hash code computation takes time in proportion to the number of elements, and every recursive call repeats it.
- **A SerialDOS graph**: its work grows exponentially with its depth, and the reference to itself multiplies the work by the depth of recursion, as [Amplification with a cycle](../serialdos/README.md#amplification-with-a-cycle) describes. Because the graph shares references, it's the smallest heavy element in serialized form.
- **A long string or a large array, under string conversion**: a method such as string conversion keeps the partial string of each recursive call until that call returns. The heap usage grows with the depth of recursion times the size of the element, and the heap can run out before the stack limit.

Dietrich et al. call a method that recurses without releasing the resources it acquires *resource-monotonic*, and base *Pufferfish* on it [[1]](#references).

An element whose result the method caches isn't amplified, because the method computes that result only once. The order of the elements also decides the amplification, as for SerialDOS: if the collection visits itself before the heavy element, the recursive calls reach the stack limit without processing the heavy element.

## Requirements

Dietrich et al. attribute Turtles all the way down to two features: a child-recursive method and a trampoline. Unlike SerialDOS and Pufferfish, it needs no many-to-many pattern [[1]](#references). The object graph also needs a cycle of references, which the paper's payload forms with a collection that refers to itself, and the method must not recognize the cycle. This page lists the cycle separately. The technique works only when all three are present.

### Cycle

An object reaches itself by following references. The reference that closes the cycle points to a collection whose elements are still being read, so the serializer has to restore references to objects under reconstruction. A serializer that writes every occurrence of an object separately can't express a cycle.

The reference that closes the cycle has to be restored before the trampoline calls the child-recursive method, so the trampoline lies outside the cycle, not on it. A trampoline on the cycle calls the hash code computation of its elements before they are complete, and the computation then ends normally.

### Child-recursive method

Invoking the method on a collection invokes it on the elements of the collection, as for [SerialDOS](../serialdos/README.md#child-recursive-method). In Turtles all the way down, the method also doesn't recognize objects whose recursive processing is in progress, so it follows the cycle until it reaches the stack limit. Any class whose hash code is computed from its elements can serve as a node on the cycle, sets and lists alike.

Unlike SerialDOS, the technique doesn't need a method that visits every path. Remembering the result of a node doesn't stop the recursive calls either: when a recursive call comes back to a node on the cycle, the node has no result yet.

### Trampoline

The deserialization itself must invoke the child-recursive method on the rebuilt collections, as for [SerialDOS](../serialdos/README.md#trampoline). The trampoline of Turtles all the way down is the rebuilding of a hash-based collection that refers to one collection on the cycle as an element or a key.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, the `readObject` methods of its hash-based sets and maps are trampolines, and the stack of a thread is fixed. See [Turtles all the way down on Java with jdk](java/jdk.md).
- **Ruby, `Marshal`**: not applicable, because the child-recursive method recognizes the cycle. The hash computation of Ruby detects its recursive calls and returns a constant value [[1]](#references). In a test on Ruby 3.3, `Marshal.load` rebuilt a hash whose key was an array that held itself without an error.

Other runtimes and serializers aren't documented yet.

## Impact

With a heavy element, the work of a payload is the cost of the heavy element times the depth of recursion, and the error comes only after that work. A single request can then occupy a thread for seconds, as with SerialDOS, or exhaust the heap of the process, which affects all its threads. In a test on Java, a list whose hash code computation took about a millisecond kept a thread busy for 14 to 25 seconds before the error; [Turtles all the way down on Java](java/README.md#amplification) has the details.

Without a heavy element, the payload ends the deserialization with an error at the stack limit, after little work and from a few bytes. Whether that denies service depends on how the application handles the error. The error at the stack limit is of another kind than the errors that a deserializer reports for a malformed stream, which has these consequences:

- Code that catches only the errors of malformed input doesn't catch the error at the stack limit. Whatever runs the deserialization, such as the handling of a request or a worker thread, ends.
- The error at the stack limit carries a stack trace of the recursive calls. If the application logs the error for each payload, a large stack trace is added to the log each time.
- On Java, each payload costs a few milliseconds of CPU time, and many requests add up.

In the case studies of Dietrich et al. on Jenkins and JBoss, payloads without a heavy element had little effect on the response times of other requests. The threads that handled the payloads ended with a stack overflow, and the servers replaced them with new threads [[1]](#references). Dietrich et al. also note that the replacement of threads and the logging of errors could become measurable under a higher load.

## Detection

Turtles all the way down can be detected from outside, by comparing a payload with a cycle of references against one without it. It can be detected from inside, by reviewing the classes that a deserializer admits and how the application handles the error.

### Black-box testing

A black-box test first confirms that an entry point deserializes, with a well-formed payload of negligible cost, as for [SerialDOS](../serialdos/README.md#confirming-deserialization). It then sends two payloads that differ only in the reference that closes the cycle: a root that refers to a collection that refers to itself, and a root that refers to an empty collection. If only the first ends in an error response or a closed connection, the entry point rebuilds the cycle and calls a hash code computation on it. Both responses come back quickly, so the evidence is the difference in the outcome, not the time.

Where the logs or the threads of the server can be observed, they confirm the result: a stack trace that repeats the hash code method of a collection, or a worker thread that is replaced after the request, shows that the cycle was rebuilt.

A third payload tests the amplification: the same cycle with a heavy element before the reference that closes it. If the response time grows with the size of the heavy element, the reference to itself multiplies the work on the heavy element by the depth of recursion. The added time is the processing time of the heavy element times the depth of recursion, so the first test uses a small heavy element.

### White-box review

A white-box review checks the same classes as for SerialDOS ([Deserializable classes](../serialdos/README.md#deserializable-classes)): a node and a trampoline are enough, and the node needs no shared references. It then checks how the code around the deserializer handles an error at the stack limit: which errors it catches, whether an uncaught error ends a thread that isn't replaced, and what the application logs for the error.

## Mitigation

The measures below act on the input, the child-recursive method, the cycle of references, the classes, the time, and the handling of the error. Several of them are the measures of [SerialDOS](../serialdos/README.md#mitigation) and are only summarized here with what differs for a cycle.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes Turtles all the way down together with the rest of insecure deserialization, as for [SerialDOS](../serialdos/README.md#not-deserializing-untrusted-data). A data interchange format that the application reads into types it specifies can't express a cycle of references.

### Guarding child-recursive methods against cycles

If a child-recursive method marks the objects whose recursive processing is in progress, and treats a marked object as a leaf, the method ends even on a cycle of references. The mark can be a flag in the object, set only during its hash code computation, or a set that holds the objects in progress by identity. Either way, the result for a cycle is a convention, such as treating the inner occurrence as empty, and the contract between hashing and equality has to hold under that convention.

Ruby guards its hash computation with such a mark (see [Applicability](#applicability)). The recursive calls end after the first level, so the mark also stops the amplification. Dietrich et al. also suggest stopping uncontrolled recursive calls by querying the depth of the stack, where the language offers an API for it [[1]](#references).

The mark stops the recursive calls only in the methods that set it. A collection library whose collections don't guard their methods leaves every one of them as a node. Reusing hash codes, which stops SerialDOS, doesn't stop Turtles all the way down (see [Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)).

### Keying hash tables by identity

If the hash tables that a deserializer rebuilds compare their keys by identity, rebuilding them calls no method of the keys, and there is no trampoline. The measure and its cost are the same as for [SerialDOS](../serialdos/README.md#keying-hash-tables-by-identity).

### Rejecting cycles

A serializer that rejects references to an object under reconstruction makes a cycle of references impossible. Unlike [rejecting shared references](../serialdos/README.md#rejecting-shared-references), the measure accepts graphs in which several objects refer to the same object, and rejects only the graphs that lead back to an object. Legitimate data with cycles of references, such as objects that refer to their parent, can then no longer be rebuilt unchanged.

### Restricting the classes

A class allowlist stops Turtles all the way down if it leaves the attacker without a trampoline or without a node, as for [SerialDOS](../serialdos/README.md#restricting-the-classes). One collection that refers to itself forms a cycle, so one node class is enough.

### Handling the error at the limit of the stack

Catching the error at the call to the deserializer limits what a payload without a heavy element does to the application, but not the work of a payload. Dietrich et al. deserialize in a worker thread and turn the error that ends the worker thread into a security exception for the application [[1]](#references). Where the runtime unwinds the stack and lets the thread continue, the application can answer the request as for any other malformed input, without losing a thread. Handlers for the errors of malformed input don't catch the error at the stack limit, so the handler has to catch it explicitly, and it should log the event without the full trace.

Catching the error doesn't bound the work before the error. With a [heavy element](#amplification), the error comes only after the heavy element has been processed at every recursive call, so catching it bounds neither the CPU time nor the heap usage. Trail of Bits note the same for recursion in general: by the time the stack overflows, the resources have already been used, and catching the error isn't enough [[4]](#references). Under a method that keeps its partial results, the heap can also run out before the stack limit, and the error for an exhausted heap can occur in any thread of the process.

Catching the error is a measure against its side effects, such as ended threads and long logs, not against the work of Turtles all the way down. It has to be combined with a measure that stops the cycle of references or bounds the work, such as [rejecting cycles](#rejecting-cycles), [restricting the classes](#restricting-the-classes), or [limiting the time](#limiting-the-time).

### Limiting the size of the graph

Limits on the depth and the number of references don't stop a cycle of references [[1]](#references). As the [note under SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph) says, a collection that refers to itself adds one level of nesting and one reference to the object graph, whatever the depth of the recursive calls it causes. One collection under the trampoline is enough to form a cycle, so a depth limit stops it only when the limit is lower than these few levels, which also rejects ordinary nested data.

A [heavy element](#amplification) makes the object graph larger. A collection with many elements adds a reference per element, and a long string or a large array adds to the length of the stream, so limits on the references or on the length of the stream can bound the amplification. A SerialDOS graph makes the object graph barely larger, as for [SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph).

### Limiting the time

On a runtime with a fixed stack size, the recursive calls without a heavy element end at the stack limit before any reasonable timeout, so a time limit doesn't matter. For an [amplified](#amplification) payload, the work lies before the error, and a time limit bounds its CPU time under the same conditions as for [SerialDOS](../serialdos/README.md#limiting-the-time). A time limit doesn't bound heap that is allocated faster than the time runs out; deserializing in a separate process with a memory limit does.

### Limiting the rate of requests

A limit on how often a client may send requests bounds the total work and the number of errors that one client can cause [[3]](#references). Without a heavy element, each payload costs little, so the limit concerns the volume of requests and logs; an amplified payload costs as much as a SerialDOS one. The limits of the measure are the same as for [SerialDOS](../serialdos/README.md#limiting-the-rate-of-requests).

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2.2, 2.5, 3, 4, and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.Collection` (Java SE API), on self-referential instances: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
3. OWASP API Security Top 10 2023, *API4:2023 Unrestricted Resource Consumption*: <https://github.com/OWASP/API-Security/blob/master/editions/2023/en/0xa4-unrestricted-resource-consumption.md>
4. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
