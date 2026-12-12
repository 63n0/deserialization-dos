---
title: Turtles all the way down
linkTitle: Turtles all the way down
weight: 20
---

## Summary

*Turtles all the way down* is a technique that makes a deserializer rebuild an object that refers to itself, and then call a recursive method on it during deserialization. This page calls an object a *node* if it has a method that calls the same method on the objects it refers to; the common example of a node is a collection. A node can refer to itself directly or through other nodes. The common example of such a method is hash code computation. A hash code computation that follows a cycle of references has no condition to end on: it calls itself recursively until it reaches the stack limit of the runtime. The attacker uses the recursive calls to multiply the work on other objects by the depth of recursion before the stack limit.

The attacker makes a node on the cycle refer to a part of the object graph that takes time or memory to process, and puts that reference before the reference to the next node on the cycle (the node itself if the cycle has one node). This page calls that part the *amplified subgraph*. The amplified subgraph can be part of the graph, such as a list with many elements, or a single object, such as a long string. The hash code computation processes the amplified subgraph again at every recursive call, so the work is the cost of the amplified subgraph times the depth of recursion that the stack limit allows. On some runtimes, the depth of recursion up to the stack limit reaches about ten thousand. Measured on Java with a list of a million elements as the amplified subgraph, the deserialization time was about ten thousand times that of processing the list once (see [Java](java/README.md#amplification)).

Even without an amplified subgraph, the payload can deny service, depending on how the application handles the error. On a runtime with a stack limit, the hash code computation ends with an error at the stack limit after little work. A payload as small as about 100 bytes ends the deserialization with an error. Measured on Java, the smallest payloads, of 79 and 112 bytes, made `readObject` throw `StackOverflowError` within 51 milliseconds (see [Impact](#impact)).

Dietrich et al. described Turtles all the way down as the first of three attacks that craft object graphs for Java deserialization; the other two are SerialDOS and Pufferfish. They analyzed each attack as a combination of runtime-independent features, such as a child-recursive method and a trampoline [[1]](#references). The paper's payload is a list that refers to itself, used as a key of a `HashMap`. This page follows that analysis and describes the technique independently of a runtime.

## Mechanism

The cost comes from a method that calls itself on the objects that an object refers to, and doesn't detect that it has reached an object whose processing hasn't finished. This page uses hash code computation as the example. Where the hash code of a node is computed from the hash codes of the objects it refers to, computing the hash code of a node that refers to itself needs the hash code of that same node, which is still being computed. The API documentation of Java's `Collection` also says that hash code computation can fail for a collection that refers to itself [[2]](#references).

The following figure shows a node `s` that refers to itself, and a node `n₁` that refers to itself through `n₂` and `n₃`. Each arrow means "refers to," and its number gives the order in which the serializer restores the references. A dashed arrow is a back-reference to an object that the serializer has started but not finished reading. `r₁` and `r₂` are the hash-based collections at the roots, which serve as trampolines; deserialization completes them last.

![A graph in which r1 refers to s and s refers to itself, and a graph in which r2, n1, n2, and n3 refer to each other in turn and n3 refers to n1. The numbers on the arrows give the order in which references are restored](cycle.svg)

The hash code computation of `s` calls the hash code computation of itself as one of the objects it refers to, and each call adds a frame to the stack. The recursive calls have no condition to end on. What happens at the stack limit depends on the runtime; on a runtime with a stack limit, the hash code computation ends with an error. With a single node, the attacker keeps the object graph shallow while the recursive calls go on until the stack limit.

A serializer that calls a hash code computation during deserialization lets the attacker start these recursive calls with a small input. When it rebuilds a hash-based collection such as `r₂`, the serializer computes the hash code of each element to put the element into a hash table. A serializer that reads the stream from the start restores references depth-first, so `r₂` calls the hash code computation of its element `n₁` only after the references numbered 2 to 4 have been restored. The back-reference numbered 4, which closes the cycle, is among them, so the hash code computation that `r₂` calls keeps following the cycle.

### Amplification

In the following figure, the node `m` refers to a list `a` with many elements before it refers to `m` itself. Each arrow means "refers to," and its number gives the order in which the serializer restores the references; the dashed arrow numbered 3 is the back-reference to `m` itself. In this example, the hash code computation follows the references in the same order. When the trampoline `r₃` calls the hash code computation of `m`, the computation first computes the hash code of `a` and then calls the hash code computation of `m` itself. Every recursive call computes the hash code of `a` again, so `a` is processed as many times as the depth of recursion up to the stack limit.

![A graph in which r3 refers to m, m refers to a, and m refers back to itself. The numbers on the arrows give the order in which the references are restored](amplification.svg)

In general, a node on the cycle multiplies the work on the subgraph it refers to before the next node on the cycle by the depth of recursion up to the stack limit. The number of times is set by that depth, so the attacker increases the work without making the payload larger.

The paper doesn't discuss amplified subgraphs, but the amplification can be derived from two published observations. The hash code computation of a collection that refers to itself recurses until it reaches the stack limit [[1]](#references) [[2]](#references). According to Trail of Bits, the work that each level of a recursion does adds up before the stack limit is reached, and if each level allocates memory without freeing it, the heap can run out before the stack [[4]](#references).

A subgraph serves as an amplified subgraph if processing it once takes more time or memory than one recursive call. Examples:

- **A collection with many elements**: its hash code computation takes time in proportion to the number of elements, and every recursive call repeats it.
- **A SerialDOS graph**: its work grows exponentially with its depth, and the reference that closes the cycle multiplies the work by the depth of recursion, as [Amplification with a cycle](../serialdos/README.md#amplification-with-a-cycle) describes. Because the graph shares references, it's the smallest amplified subgraph in serialized form.
- **A long string or an array with many elements, under string conversion**: string conversion keeps the partial string of each recursive call until the call returns. The heap usage grows with the depth of recursion times the size of the string or array, and the heap can run out before the stack limit.

The amplification under string conversion is what Dietrich et al. call *resource-monotonic*: the method keeps recursing without releasing the resources it acquires. They base *Pufferfish* on resource-monotonic methods [[1]](#references).

An object that caches its hash code doesn't serve as an amplified subgraph, because every hash code computation after the first returns the stored value.

The amplified subgraph has to come before the reference to the next node: if the hash code computation follows that reference first, the recursive calls reach the stack limit without processing the amplified subgraph.

## Requirements

Turtles all the way down needs three things: a child-recursive method, a trampoline, and a cycle of references. Dietrich et al. list the child-recursive method and the trampoline as features, and note that unlike SerialDOS and Pufferfish, it needs no many-to-many pattern [[1]](#references). The paper shows the cycle as the shape of its payload, a list that refers to itself. The child-recursive method has to be one that doesn't detect the cycle. The technique works only when all three are present.

### Cycle

The object graph needs a path of references that leads from an object back to the same object. The reference that closes the cycle points to a node that the serializer hasn't finished reading, so the serializer has to restore references to objects under reconstruction. A serializer that writes every occurrence of an object separately can't express a cycle.

In a serializer that reads the stream from the start, a trampoline on the cycle calls the hash code computation of its elements before the reference that closes the cycle is restored, and the computation ends without following the cycle. So the trampoline lies outside the cycle, and the reference that closes the cycle is restored before the trampoline calls the child-recursive method.

### Child-recursive method

Invoking the method on a node invokes it on the objects the node refers to, as for [SerialDOS](../serialdos/README.md#child-recursive-method). In Turtles all the way down, the method also doesn't detect that it has reached an object whose processing hasn't finished, so it follows the cycle until it reaches the stack limit. Any class whose hash code is computed from the hash codes of the objects it refers to can serve as a node on the cycle, not only collections such as sets and lists.

Unlike SerialDOS, the method doesn't have to visit every path of the graph; following one cycle is enough.

Caching the hash code of a node doesn't stop the recursive calls either: when a recursive call comes back to a node on the cycle, the node has no hash code yet.

### Trampoline

The deserialization itself must invoke the child-recursive method on the rebuilt nodes, as for [SerialDOS](../serialdos/README.md#trampoline). The trampoline of Turtles all the way down is a hash-based collection that refers to one node on the cycle as an element or a key; the serializer calls the hash code computation of the elements when it rebuilds the trampoline.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. The sets and lists of `java.util` serve as nodes, the `readObject` methods of its hash-based sets and maps are trampolines, and the stack of a thread has a limit. See [Turtles all the way down on Java with jdk](java/jdk.md).
- **Ruby, `Marshal`**: not applicable, because the child-recursive method detects the cycle. The hash computation of Ruby detects its recursive calls and returns a constant value [[1]](#references). In a test on Ruby 3.3, `Marshal.load` rebuilt a `Hash` whose key was an array that referred to itself without an error.

Other runtimes and serializers aren't documented yet.

## Impact

With an amplified subgraph, the work of a payload is the cost of the amplified subgraph times the depth of recursion, and the error comes only after that work. With a single request, the attacker can occupy a thread for a long time, as with SerialDOS, or exhaust the heap of the process. On some runtimes, the error for an exhausted heap occurs in other threads too (see [Turtles all the way down on Java](java/README.md#handling-the-error-at-the-limit-of-the-stack)). In a test on Java, a list whose hash code computation took about a millisecond kept a thread busy for 14 to 25 seconds before the error; [Turtles all the way down on Java](java/README.md#amplification) has the details.

Without an amplified subgraph, the payload stays small and its work stays low, and it ends the deserialization with an error at the stack limit. Whether that denies service depends on how the application handles the error. On some runtimes, the error at the stack limit is of another kind than the errors that a deserializer reports for a malformed stream (such as `StackOverflowError` on Java). On those runtimes, the following happens:

- Code that catches only the errors of malformed input doesn't catch the error at the stack limit. Whatever runs the deserialization, such as the handling of a request or a worker thread, ends.
- Where the error at the stack limit carries a stack trace, and the application logs the error for each payload, a large stack trace is added to the log each time.

Even where the error is caught and the thread goes on, each payload costs CPU time. On Java, for example, one thread that deserialized payloads in a row spent 0.8 to 2.1 milliseconds per payload. Many requests add up.

In the case studies of Dietrich et al. on Jenkins and JBoss, payloads without an amplified subgraph had little effect on the response times of other requests. The threads that handled the payloads ended with a stack overflow, and the servers replaced them with new threads [[1]](#references). Dietrich et al. also note that the replacement of threads and the logging of errors could become measurable under a higher load.

## Detection

Turtles all the way down can be detected from outside the application (black box), by comparing a payload with a cycle of references against one without it. It can be detected from inside (white box), by reviewing the classes that a deserializer admits and how the application handles the error.

### Black-box testing

A black-box test first confirms that an entry point deserializes, with a well-formed payload of negligible cost, as for [SerialDOS](../serialdos/README.md#confirming-deserialization). It then sends two payloads that differ only in the reference that closes the cycle: one with a node that refers to itself under the root, and one with a node that refers to nothing under the root. If only the payload with the cycle ends in an error response or a closed connection, the serializer at the entry point rebuilds the cycle and calls a hash code computation on it. Both responses come back quickly, so the evidence is the difference in the outcome, not the time.

Where the logs or the threads of the server can be observed, they confirm the result: a stack trace that repeats the hash code method of a node many times, or a worker thread that is replaced after the request, shows that the cycle was rebuilt.

The amplification is tested with two payloads that hold the same amplified subgraph: one in which the cycle is closed, and one in which it isn't. If only the payload with the closed cycle takes much longer, the reference that closes the cycle multiplies the work on the amplified subgraph by the depth of recursion. The added time is the processing time of the amplified subgraph times the depth of recursion, so the first test uses a collection with few elements, so as not to occupy the target for long.

### White-box review

A white-box review checks, as for SerialDOS, whether the classes that the deserializer admits include a node and a trampoline ([Deserializable classes](../serialdos/README.md#deserializable-classes)): one of each is enough, and the payload needs no shared references. It then checks how the code that calls the deserializer handles an error at the stack limit: which errors it catches, whether the application replaces a thread that an uncaught error ends, and what the application logs for the error.

## Mitigation

The measures below act on the input, the child-recursive method, the cycle of references, and the classes. Others limit the time and the memory, or handle the error. Several of them are the measures of [SerialDOS](../serialdos/README.md#mitigation) and are only summarized here with what differs for a cycle.

### Not deserializing untrusted data

Not deserializing untrusted data with an object-graph serializer removes Turtles all the way down together with the rest of insecure deserialization, as for [SerialDOS](../serialdos/README.md#not-deserializing-untrusted-data). A data interchange format that the application reads into types it specifies can't express a cycle of references.

### Guarding child-recursive methods against cycles

If a child-recursive method marks the objects whose processing hasn't finished, and treats a marked object as a leaf, the method ends even on a cycle of references. The mark can be a flag in the object, set only during its hash code computation, or a set that holds the objects in progress by identity. Either way, a convention is needed, such as treating the hash code of an object that appears again as a constant, and the contract that equal objects have equal hash codes has to hold under that convention.

Ruby guards its hash computation with such a mark (see [Applicability](#applicability)). The recursive calls end when they reach the node again, so the mark also stops the amplification. Where the runtime offers an API to query the depth of the stack, Dietrich et al. also suggest stopping uncontrolled recursive calls by that depth [[1]](#references).

The mark stops the recursive calls only in the methods that set it. A collection library whose collections don't guard their methods leaves every one of them as a node. Reusing hash codes, which stops SerialDOS, doesn't stop Turtles all the way down (see [Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)).

### Keying hash tables by identity

If the hash tables that a deserializer rebuilds compare their keys by identity, rebuilding them calls no method of the keys, and there is no trampoline. The measure and its cost are the same as for [SerialDOS](../serialdos/README.md#keying-hash-tables-by-identity).

### Rejecting cycles

A serializer that rejects references to an object under reconstruction makes a cycle of references impossible. Unlike [rejecting shared references](../serialdos/README.md#rejecting-shared-references), the measure accepts graphs in which several objects refer to the same object, and rejects only the graphs that lead back to an object. Legitimate data with cycles of references, such as objects that refer to their parent, can then no longer be rebuilt unchanged.

### Restricting the classes

A class allowlist stops Turtles all the way down if it leaves the attacker without a trampoline or without a node, as for [SerialDOS](../serialdos/README.md#restricting-the-classes). One node that refers to itself forms a cycle, so one node class is enough.

### Handling the error at the limit of the stack

Catching the error at the call to the deserializer limits what a payload without an amplified subgraph does to the application, but not the work of a payload. Dietrich et al. deserialize in a worker thread and turn the error that ends the worker thread into a security exception for the application [[1]](#references). Where the runtime unwinds the stack and lets the thread continue, the application can answer the request as for any other malformed input, without losing a thread. Handlers for the errors of malformed input don't catch the error at the stack limit, so the handler has to catch it explicitly, and it should log the event without the full trace.

With an [amplified subgraph](#amplification), the error comes only after the amplified subgraph has been processed at every recursive call, so catching it reduces neither the CPU time nor the heap usage. Trail of Bits note the same for recursion in general: by the time the stack overflows, the resources have already been used, and catching the error isn't enough [[4]](#references). Under a method that keeps its partial results, the heap can also run out before the stack limit, and the error for an exhausted heap can occur in any thread of the process.

Catching the error is a measure against its side effects, such as ended threads and large volumes of logs, not against the work of Turtles all the way down. It has to be combined with a measure that stops the cycle of references or bounds the work, such as [rejecting cycles](#rejecting-cycles), [restricting the classes](#restricting-the-classes), or [limiting the time](#limiting-the-time).

### Limiting the size of the graph

A limit on the depth of the graph stops a cycle of references only at a value that rejects the nesting of a trampoline, a node, and the reference that closes the cycle (three levels) [[1]](#references). As the [note under SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph) says, a node that refers to itself adds one level of nesting and one reference to the object graph, whatever the depth of the recursive calls it causes. One node under the trampoline is enough to form a cycle, so a depth limit that rejects these three levels also rejects ordinary nested data.

Most [amplified subgraphs](#amplification) make the object graph larger. A collection with many elements adds a reference per element, and a long string or an array with many elements adds to the length of the stream, so limits on the references or on the length of the stream can bound the amplification. The exception is a SerialDOS graph, which makes the object graph barely larger (see [SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph)).

### Limiting the time

For a payload with an [amplified subgraph](#amplification), the work lies before the error, and a time limit bounds its CPU time under the same conditions as for [SerialDOS](../serialdos/README.md#limiting-the-time). Without an amplified subgraph, on a runtime with a stack limit, the recursive calls end at the stack limit before any reasonable timeout.

### Limiting the memory

A method that keeps what it allocates until its recursive call returns can exhaust the heap before a time limit runs out. Deserializing in a separate process with a memory limit keeps the exhausted heap inside that process, so other parts of the application can still get memory.

### Limiting the rate of requests

A limit on how often a client may send requests bounds the total work and the number of errors that one client can cause [[3]](#references). Without an amplified subgraph, each payload costs little, so the limit concerns the volume of requests and logs; a payload with an amplified subgraph occupies a thread for a long time with a single request, as a SerialDOS one does. The limits of the measure are the same as for [SerialDOS](../serialdos/README.md#limiting-the-rate-of-requests).

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2.2, 2.5, 3, 4, and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.Collection` (Java SE API), on self-referential instances: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
3. OWASP API Security Top 10 2023, *API4:2023 Unrestricted Resource Consumption*: <https://github.com/OWASP/API-Security/blob/master/editions/2023/en/0xa4-unrestricted-resource-consumption.md>
4. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
