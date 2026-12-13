---
title: Turtles all the way down
linkTitle: Turtles all the way down
weight: 20
---

## Summary

*Turtles all the way down* is a technique that makes a deserializer rebuild an object that refers to itself, and then makes the deserializer call a recursive method on it. The common example of such a method is hash code computation. A hash code computation that doesn't detect cycles has no condition to end on for an object that refers to itself: it calls itself recursively until it reaches the stack limit of the runtime.

The attacker can use the recursive calls to make the deserializer repeat the processing of other objects as many times as the depth of recursion up to the stack limit. One small payload can occupy a thread for a long time or exhaust the heap (see [Amplification](#amplification)).

Without amplification, on a runtime with a stack limit, the hash code computation ends with an error at the stack limit, and the work of one payload is small. Where the error handling of the application falls short, though, a payload as small as about 100 bytes can still deny service (see [Impact](#impact)).

Dietrich et al. described Turtles all the way down as the first of three attacks that craft object graphs for Java deserialization; the other two are SerialDOS and Pufferfish. They analyzed each attack as a combination of runtime-independent features, such as a child-recursive method and a trampoline [[1]](#references). The sections below follow that analysis and describe the technique independently of a runtime.

## Mechanism

The cost comes from a method that calls the same method on the objects an object refers to, and doesn't detect that it has reached an object whose processing hasn't finished. Hash code computation serves as the example. An object with a method that calls the same method on the objects it refers to is called a *node*.

The common example of a node is a collection such as a list. The hash code of a list is computed from the hash codes of its elements. Where a list contains itself as an element, the hash code computation of the list calls the hash code computation of that element, the list itself. It calls the same computation to compute a hash code that is still being computed, so the recursive calls don't end. The API documentation of Java's `Collection` also says that hash code computation can fail for a collection that contains itself [[2]](#references).

The following figure shows two examples of nodes that refer to themselves.

![A graph in which r1 refers to s and s refers to itself, and a graph in which r2, n1, n2, and n3 refer to each other in turn and n3 refers to n1. The numbers on the arrows give the order in which references are restored](cycle.svg)

The node `s` on the left refers to itself directly, and the node `n₁` on the right refers to itself through `n₂` and `n₃`. Each arrow means "refers to," and its number gives the order in which the serializer restores the references. A dashed arrow is a back-reference to an object that the serializer has started but not finished reading. `r₁` and `r₂` at the roots are *trampolines*. A trampoline is a class that calls a method of a node during deserialization. The trampolines in the figure are hash-based collections, which call the hash code computation of their elements.

The hash code computation of `s` calls the hash code computation of `s` itself as one of the objects it refers to, and each call adds frames to the stack. The recursive calls have no condition to end on. On a runtime with a stack limit, the hash code computation ends with an error at the stack limit. Even in a shallow object graph with a single node, the recursive calls go as deep as the stack limit.

Where the serializer calls a hash code computation during deserialization, the attacker can make the serializer start these recursive calls with a small input. When it rebuilds a hash-based collection such as `r₂`, the serializer computes the hash code of each element to put the element into a hash table. A serializer that reads the stream from the start and rebuilds objects in the order it reads them restores references depth-first. So `r₂` calls the hash code computation of its element `n₁` only after the references numbered 2 to 4 have been restored. The back-reference numbered 4, which leads back to `n₁`, is among them, so the hash code computation that `r₂` calls goes around `n₁`, `n₂`, and `n₃` again and again.

### Amplification

At every recursive call, a node processes again the subgraph that it refers to before the path that leads back to itself. Through the cycle of references, the attacker can make the deserializer repeat the processing of that subgraph as many times as the depth of recursion up to the stack limit. The subgraph that a node on the cycle refers to before the next node on the path (the node itself if the cycle has one node) is called the *amplified subgraph*.

The following figure shows an example of a node with an amplified subgraph.

![A graph in which r3 refers to m, m refers to a, and m refers back to itself. The numbers on the arrows give the order in which the references are restored](amplification.svg)

The node `m` refers to a list `a` with many elements before it refers to `m` itself. Each arrow means "refers to," and its number gives the order in which the serializer restores the references; the dashed arrow numbered 3 is the back-reference to `m` itself. In this graph, the hash code computation also follows the references in the order of the numbers. The trampoline `r₃` calls the hash code computation of `m`. The hash code computation of `m` computes the hash code of `a`, then calls itself recursively for `m`, and computes the hash code of `a` again at every recursive call. So `a` is processed as many times as the depth of recursion up to the stack limit. If `m` followed the reference to itself before `a`, the recursive calls would reach the stack limit without processing `a`.

In general, the work is the work of processing the amplified subgraph once, times the depth of recursion up to the stack limit. The number of repetitions is set by that depth, so the attacker increases the work without making the payload larger. On some runtimes, the depth of recursion up to the stack limit exceeds ten thousand. Measured on Java with a list of a million elements as the amplified subgraph, the deserialization took about 9,000 to 28,000 times as long as processing the list once (see [Java](java/README.md#amplification)).

The paper doesn't discuss amplified subgraphs, but the growth of the work through one can be derived from two published observations. The first is that the hash code computation of a collection that refers to itself recurses until it reaches the stack limit [[1]](#references). The second, as Trail of Bits and others point out, is that the work that each recursive call does adds up until the stack limit is reached [[4]](#references). If a method gets heap memory at each recursive call without freeing it, the heap can run out before the stack limit is reached [[4]](#references).

Amplified subgraphs whose processing takes much work include the following:

- **A long string**: where the recursive method converts objects to strings, the string under construction isn't freed until the recursive call ends. The heap usage grows with the depth of recursion times the length of the string, and the heap can run out before the stack limit is reached.
- **A list with many elements**: every recursive call repeats a hash code computation that takes time in proportion to the number of elements.
- **A SerialDOS graph**: its work grows exponentially with its depth, and placing the graph on a cycle multiplies the work further by the depth of recursion (see [Amplification with a cycle](../serialdos/README.md#amplification-with-a-cycle)). The graph shares references, so its serialized form is small for its work.

## Requirements

Turtles all the way down needs three things: a child-recursive method, a trampoline, and a cycle. The features that Dietrich et al. list are the child-recursive method and the trampoline; unlike SerialDOS and Pufferfish, the technique needs no many-to-many pattern [[1]](#references). The paper shows the cycle as the shape of its payload, a list that refers to itself. The technique works only when all three are present.

### Cycle

The object graph needs a path of references that leads from an object back to the same object. The reference that leads back to the first node points to a node that the serializer hasn't finished reading. So the serializer has to restore references to objects under reconstruction. A serializer that allows no references and writes out the same object in full at every occurrence can't express a cycle.

Where the serializer reads the stream from the start, the trampoline has to lie outside the cycle. If the trampoline lies on the cycle, then when the trampoline calls the hash code computation of an element, that element hasn't been added to the trampoline yet. The hash code computation that the trampoline calls comes back to the trampoline but can't go on to that element, and ends. A trampoline outside the cycle calls the hash code computation after all the references on the cycle have been restored.

### Child-recursive method

Invoking the method on a node invokes it on the objects the node refers to, as for [SerialDOS](../serialdos/README.md#child-recursive-method). Turtles all the way down also needs the method to be one that doesn't detect that it has reached an object whose processing hasn't finished. Its node has one condition more than a node of SerialDOS. Besides collections such as sets and lists, any class whose hash code is computed from the hash codes of the objects it refers to serves as a node.

Caching the hash code of a node doesn't stop the recursive calls: when a recursive call comes back to a node on the cycle, the node has no hash code yet.

### Trampoline

The serializer itself must invoke the child-recursive method on the rebuilt nodes, as for [SerialDOS](../serialdos/README.md#trampoline). For example, a hash-based collection that refers to one node on the cycle as an element or a key serves as a trampoline. The serializer calls the hash code computation of the elements when it rebuilds the hash-based collection.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**: applicable. Collections such as `HashSet` and `ArrayList` serve as nodes, and the `readObject` methods of classes such as `HashSet` and `HashMap` serve as trampolines. The stack also has a limit. See [Turtles all the way down on Java with jdk](java/jdk.md).

Other runtimes and serializers aren't documented yet.

## Impact

With a payload that uses amplification, the error at the stack limit comes only after all the processing of the amplified subgraph has finished. The work is the work of processing the amplified subgraph once, times the depth of recursion. With a single request, the attacker can occupy a thread for a long time, as with SerialDOS, or exhaust the heap of the process. On some runtimes, once the heap is exhausted, other threads fail to get memory too (see [Turtles all the way down on Java](java/README.md#catching-the-error-at-the-stack-limit)). A test on Java used as the amplified subgraph a list whose hash code computation took about a millisecond. The thread was occupied for the 14 to 25 seconds until `StackOverflowError` occurred (see [Turtles all the way down on Java](java/README.md#amplification)).

With a payload that is only a cycle, the serializer makes the recursive calls up to the stack limit and ends with an error. Whether that leads to a denial of service depends on the error handling of the application. On some runtimes, the error at the stack limit is of another kind than the exception that a failed deserialization usually raises. For example, Java's `readObject` throws `IOException` for a malformed stream and `StackOverflowError` at the stack limit. On runtimes where the kinds differ, the following happens:

- Code that catches only the errors for malformed input doesn't catch the error at the stack limit. The handling of the request ends, and on some runtimes the worker thread ends too.
- Where the error at the stack limit carries a stack trace, and the application logs the error for each payload, a large stack trace is added to the log.

Where the error is caught and the thread goes on, the CPU time of one payload is only that of the recursive calls up to the stack limit. With the default stack size of Java, `readObject` threw the error within 51 milliseconds (see [the impact on `jdk`](java/jdk.md#impact)).

In the case studies of Dietrich et al. on Jenkins and JBoss, payloads that were only a cycle had little effect on the response times of other requests. The threads that handled the payloads ended with a stack overflow, and the servers replaced them with new threads [[1]](#references). Dietrich et al. also note that the replacement of threads and the logging of errors could cause a measurable delay when the server is under a high load.

## Detection

Turtles all the way down can be detected from outside the application (black box) and from inside (white box). From outside, a payload with a cycle of references is compared against one without it. From inside, the review covers the classes that the serializer admits and the error handling of the application.

### Black-box testing

A black-box test takes the following steps:

1. Confirm that deserialization happens at an entry point, with a well-formed payload of negligible cost (see [Confirming deserialization](../serialdos/README.md#confirming-deserialization)).
2. Send two payloads that differ only in the reference back to the first node. One has a node that refers to itself under the root, and the other has a node that refers to nothing under the root.
3. Compare the two responses.

If only the payload with the node that refers to itself ends in an error response or a closed connection, the serializer at the entry point likely rebuilds the cycle of references and calls a hash code computation on it. Whether the responses differ, though, depends on the error handling of the application. If they don't differ, that doesn't prove that the entry point doesn't rebuild a cycle of references.

Where the logs or the threads of the server can be observed, a stack trace that repeats the hash code method of a node, or a worker thread that is replaced after the request, confirms the result.

The amplification is tested with two payloads that hold the same amplified subgraph: one with the reference back to the first node, and one without it. If only the payload with that reference takes much longer to answer, the cycle of references multiplies the processing of the amplified subgraph by the depth of recursion. The added time is the processing time of the amplified subgraph times the depth of recursion. So as not to occupy the target for long, the first test uses a list with few elements as the amplified subgraph.

### White-box review

A white-box review checks, as for SerialDOS, whether the classes that the serializer admits include a node and a trampoline (see [Deserializable classes](../serialdos/README.md#deserializable-classes)). One of each is enough, and the payload needs no shared references. The review then checks how the code that calls the serializer handles the error at the stack limit. It checks the following:

- The kinds of errors that the code catches
- Whether the application or the thread pool creates a replacement when an uncaught error ends a worker thread
- Whether the whole of a long stack trace is written to the log

## Mitigation

The following table lists each measure and what it acts on. For the measures shared with SerialDOS, only what is specific to Turtles all the way down is described (see [the mitigation of SerialDOS](../serialdos/README.md#mitigation)).

| Acts on | Measure |
|---|---|
| Input | Not deserializing untrusted data |
| Child-recursive method | Guarding child-recursive methods against cycles |
| Trampoline | Keying hash tables by identity |
| Cycle | Rejecting references to objects under reconstruction |
| Classes | Restricting the classes |
| Error | Catching the error at the stack limit |
| Object graph | Limiting the size of the graph |
| Processing time | Limiting the time |
| Memory | Isolating the deserialization |
| Requests | Limiting the rate of requests |

### Not deserializing untrusted data

If untrusted data isn't deserialized with an object-graph serializer, Turtles all the way down can't occur. The other problems of insecure deserialization go away at the same time (see also [SerialDOS](../serialdos/README.md#not-deserializing-untrusted-data)). A data interchange format with no means to express references to objects can't express a cycle of references.

### Guarding child-recursive methods against cycles

Where a child-recursive method records the objects in progress and stops the recursive calls once it reaches a recorded object, the method ends without following the cycle of references again and again. Ways to keep the record include a set that holds the objects in progress by identity and a flag in the object that is set only during its hash code computation. Either way, a convention is needed, such as treating the hash code of an object that appears again as a constant.

The hash computation of Ruby detects its recursive calls and returns a constant [[1]](#references). The recursive calls end when they reach the node again, so recording the objects in progress also stops the amplification through the cycle. Recording only the objects in progress doesn't stop the amplification of SerialDOS through shared references, though. Where the runtime offers an API to query the depth of the stack, Dietrich et al. also suggest stopping uncontrolled recursive calls by that depth [[1]](#references).

The recursive calls of a method that doesn't record the objects in progress don't stop. In a library whose collection methods don't record the objects in progress, every collection stays a node. Caching hash codes stops SerialDOS but not Turtles all the way down (see [Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)).

### Keying hash tables by identity

If the hash tables that a serializer rebuilds compare their keys by identity, rebuilding them calls no method of the keys, and there is no trampoline. The measure and its cost are the same as for SerialDOS (see [Keying hash tables by identity](../serialdos/README.md#keying-hash-tables-by-identity)).

### Rejecting references to objects under reconstruction

If the serializer rejects references to an object under reconstruction, the attacker can't make a cycle of references. Unlike [rejecting shared references](../serialdos/README.md#rejecting-shared-references), the serializer accepts graphs in which several objects refer to the same object, and rejects only the graphs that lead back to an object. Legitimate data with a cycle of references, such as objects that refer to their parent, can then no longer be rebuilt without a change of format.

### Restricting the classes

If a class allowlist rejects either every trampoline class or every node class, Turtles all the way down doesn't work (see also [SerialDOS](../serialdos/README.md#restricting-the-classes)). One node that refers to itself makes a cycle, so the attacker needs one node class.

### Catching the error at the stack limit

For a payload that is only a cycle, catching the error where the serializer is called limits what the payload does to the application. Where the runtime raises the error at the stack limit as a catchable exception and the thread can go on after catching it, the application can answer as it does when it receives malformed input, without losing a thread. On some runtimes, the handlers for errors from malformed input don't catch the error at the stack limit, so the code has to catch that error explicitly. The log records the kind of error and a one-line summary, not the whole stack trace. Dietrich et al. deserialize in a worker thread and convert the error that occurs in the worker thread into a security exception for the application [[1]](#references).

For a payload that uses amplification, catching the error doesn't limit the work. With an [amplified subgraph](#amplification), the error comes only after the processing of the amplified subgraph at every recursive call has finished. Trail of Bits also point out, for recursion in general, that by the time the stack overflows the resources have already been used, and catching the error isn't enough [[4]](#references). Under a method that keeps holding its resources, the heap can also run out before the stack limit is reached. On some runtimes, once the heap is exhausted, threads unrelated to the deserialization fail to get memory too.

Catching the error is a measure against side effects such as ended threads and large volumes of logs, not against the work of Turtles all the way down. It has to be combined with a measure that stops the cycle of references or bounds the work. Examples are [rejecting references to objects under reconstruction](#rejecting-references-to-objects-under-reconstruction), [restricting the classes](#restricting-the-classes), and [limiting the time](#limiting-the-time).

### Limiting the size of the graph

To reject a cycle of references, a limit on the depth of the graph has to reject the three levels of nesting of a trampoline, a node, and the reference back to the node [[1]](#references). A value that rejects three levels also rejects ordinary data with nested structure, so the limit is possible but not practical. One node is enough to make a cycle of references. A node that refers to itself makes the object graph larger by only one level of nesting and one reference. That growth doesn't depend on the depth of the recursive calls (see [the note under SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph)). Where the serializer reads the stream from the start, the trampoline has to lie outside the cycle (see [Cycle](#cycle)). So even if one class serves as both a node and a trampoline, the nesting isn't shallower than three levels.

For a payload that uses amplification, limits on the number of references or on the length of the stream have some effect. A collection with many elements or a long string as the amplified subgraph makes the object graph or the stream larger. A collection adds a reference per element, and a long string makes the stream longer. A SerialDOS graph barely adds references or length to the stream. Its nesting is deeper, though, so a strict limit on the depth of the graph can bound it (see [SerialDOS](../serialdos/README.md#limiting-the-size-of-the-graph)).

### Limiting the time

For a payload that uses amplification, a time limit stops the processing without waiting for the error, so it bounds the CPU time. Such a payload occupies a thread for a long time before the error occurs. The conditions under which a time limit works are the same as for SerialDOS (see [Limiting the time](../serialdos/README.md#limiting-the-time)). A payload that is only a cycle ends with the error before the time limit takes effect, so a time limit doesn't apply to it.

### Isolating the deserialization

A method that keeps the memory it gets until the recursive call ends can exhaust the heap before a time limit takes effect. If the deserialization runs in a separate process with a memory limit, the heap runs out only inside that process. The rest of the application can still get memory.

### Limiting the rate of requests

A limit on how often a client may send requests bounds the total work and errors that one client can cause [[3]](#references). For a payload that is only a cycle, each payload does little work, so the limit bounds the volume of requests and logs. For a payload that uses amplification, a single request occupies a thread for a long time, as a SerialDOS payload does. The limits of the measure are the same as for SerialDOS (see [Limiting the rate of requests](../serialdos/README.md#limiting-the-rate-of-requests)).

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2.2, 2.5, 3, 4, and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.Collection` (Java SE API), on self-referential instances: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
3. OWASP API Security Top 10 2023, *API4:2023 Unrestricted Resource Consumption*: <https://github.com/OWASP/API-Security/blob/master/editions/2023/en/0xa4-unrestricted-resource-consumption.md>
4. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
