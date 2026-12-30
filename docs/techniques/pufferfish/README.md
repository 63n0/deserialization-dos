---
title: Pufferfish
weight: 20
---

## Summary

Pufferfish is a denial-of-service technique that exhausts the heap during deserialization. The attacker uses an object graph in which several objects refer to the same object. Because objects are shared, the number of paths from the root object to the bottom grows exponentially with the depth of the graph, while the number of nodes grows only linearly. When the deserializing thread processes the graph recursively during deserialization, for example by converting it to a string, it adds a result to memory for every path and keeps every result. So the size of the accumulated results also grows exponentially with the depth, until the heap runs out. Traversing the graph also consumes CPU time, but the heap usually runs out first. String conversion is only an example, and the technique can use other recursive processing.

Pufferfish uses an object graph of the same shape as [SerialDOS](../serialdos/README.md); the difference is the method that processes the graph recursively. The method that SerialDOS uses doesn't accumulate results, so more paths increase only its running time. The method that Pufferfish uses, in contrast, accumulates a result with every path it visits, so its memory use keeps growing. Dietrich et al. call a method *resource-monotonic* if it accumulates a resource such as memory while it follows the references [[1]](#references). The following sections use this and other terms of the paper.

## Mechanism

In Pufferfish, a graph with many paths is processed by a method that accumulates a result for every path. String conversion serves as the example here. The graph has the shape of the [SerialDOS](../serialdos/README.md#mechanism) graph, a stack of levels. Each object in the graph is a *node*, and here the nodes are collections. Below the root object there are $d$ levels ($d$ is the *depth*), and every level holds $w$ nodes ($w$ is the *width*). The root object and every node except those of the bottom level refer to all nodes of the next level. The following graph has width 2 and depth 3.

![Object graph of Pufferfish with width 2 and depth 3](graph.svg)

`r` is the root object, and each `n` is one of the other nodes, with subscripts for the level and the position in the level. Each arrow is a reference.

In general, a method that converts a collection to a string converts each element and concatenates the results in order. The attacker builds the graph from nested collections, which makes the conversion recurse into the next level. Except in the level directly below the root object, every node is shared: all nodes of the previous level refer to it. The string of a shared node is written into the string of every collection that refers to it. So the string of the root object contains the string of a bottom node once for every path that leads there. A graph of depth $d$ and width $w$ has $w^d$ paths, so the finished string has at least $w^d$ characters. The graph itself, in contrast, has only about $d w$ collections and $d w^2$ references.

The deserializing thread builds this long string on the heap. Each level multiplies the length of the string by about $w$, and the memory and running time of the conversion grow at the same rate. But the heap usually runs out before the running time becomes a problem. For a graph of width 2, for example, Dietrich et al. show that the result has about $2^{d+3}$ characters [[1]](#references). At depth 100 that is about $10^{31}$ characters. Even at 1 B per character, that makes about $10^{22}$ GB, so the conversion can't complete.

Both the width and the depth increase the load, but in different ways. The size of the payload follows the number of references, $d w^2$, so it grows linearly with the depth and quadratically with the width. The size of the result follows $w^d$, so it grows exponentially with the depth, and as the $d$-th power of the width. For a result of a given size, the depth needed is proportional to $1 / \log w$, and each level has $w^2$ references. So the total number of references is proportional to $w^2 / \log w$, which is lowest at width 2. But where the depth is limited, a larger width reaches the same size with a shallower graph. The same holds for [SerialDOS](../serialdos/README.md#mechanism), with the amount of work in place of the size of the result.

### Amplification with a cycle

> **Sources:** We found no public source that describes this technique directly. This section is based on the listed references and on measurements.

Amplifying the memory use with a cycle of references is effective where the graph is limited, for example in its depth and its number of references. The method that converts the graph to a string follows the cycle again and again, so its memory use keeps growing even if the graph is small. The following figure shows a graph of width 2 and depth 3 with a cycle added.

![A graph in which the trampoline t refers to r, and r refers to the nodes of the first level and then to itself](cycle.svg)

`t` is the [trampoline](#trampoline), which causes the string conversion of `r` during deserialization. `r` is the root object. The nodes of all levels form a *subgraph*, and `r` refers to the nodes of the first level and to itself. The three slots below `r` are these references: the upper two refer to the subgraph, and the last one to `r`. The string conversion follows the slots from top to bottom. Each `n` is one of the other nodes, with subscripts for the level and the position in the level. Each arrow is a reference.

Because `r` refers to itself, its string conversion repeats, and the memory use keeps increasing. The method that converts `r` converts the subgraph first, and then calls itself recursively to convert `r` again. Each call keeps the string that it has built so far until its recursive call returns. So every recursive call adds another copy of the strings from the subgraph to the heap. If the strings that one call adds are long enough, the heap runs out before the recursion exhausts the stack [[5]](#references).

In some collection classes, the string conversion method detects that a collection refers directly to itself, and doesn't make the recursive call. But if the method detects only this case, two collections that refer to each other still make the string conversion repeat (see [an example in Java](../turtles/java/README.md#amplification)).

[Turtles all the way down](../turtles/README.md) is another technique that uses a cycle. Its [amplification section](../turtles/README.md#amplification) explains the amplification with a cycle in more detail.

### Amplification with long strings

> **Sources:** We found no public source that describes this technique directly. This section is based on the listed references and on measurements.

A long string added to the graph enlarges the accumulated result without a deeper graph and with only a few more references. The attacker adds one long string and lets every node of the bottom level refer to it. The method that converts the graph to a string writes this string into the result once for every path. So with a string of $L$ characters, the result has at least $w^d L$ characters. The payload contains the string only once, because the nodes share it, so the payload grows by about $L$ characters, not by $w^d L$.

The attacker can use a long string where the application limits the depth or the number of references but accepts a larger payload. The length of the result is proportional to the length of the string, but grows exponentially with the depth. With width 2, for example, a string that is ten times as long lengthens the result as much as adding about 3.3 levels does. Doubling the string doubles the result but costs another $L$ characters, while one more level of width 2 also doubles the result and costs only a few references. So for an already long string, extra bytes lengthen the result more if they add levels. So where neither the depth nor the number of references is limited, a long string doesn't make the payload smaller.

Instead of a long string, the attacker can also use an object whose string is much longer than its serialized data. One example is a set of bits whose string lists the position of every bit that is set: each byte of data adds up to eight numbers to the string. Such an object enlarges the result with a smaller payload than a long string needs (see [an example in Java](java/jdk.md#observed-results)).

Pufferfish with a long string corresponds to a combination of two attacks on XML parsers. In *billion laughs*, nested entities make the expanded string grow exponentially, as the levels of the graph do. In *quadratic blowup*, one large entity is referenced many times, as the long string is. Dietrich et al. discuss both as related work [[1]](#references).

## Requirements

Like [SerialDOS](../serialdos/README.md#requirements), Pufferfish has three requirements: a many-to-many pattern in the object graph, a [child-recursive method](#resource-monotonic-child-recursive-method) that is *resource-monotonic*, and a trampoline that causes the method to be called during deserialization. If any of them is missing, Pufferfish doesn't work.

### Many-to-many pattern

As in [SerialDOS](../serialdos/README.md#many-to-many-pattern), the graph needs objects of the same type that are each referenced by several objects and themselves refer to several objects. The pattern needs a serializer that can represent shared references.

Objects of a class that serves as a node must be able to refer to objects of the same class, directly or through other classes. If no class can refer to objects of its own type in this way, the class definitions fix the depth of the graph, and the attacker can't increase it. A collection that accepts any object as an element, in contrast, can be nested in collections of the same class, so it can serve as a node.

Pufferfish normally uses an acyclic graph, because on a cycle the recursion can reach the limit of the call stack before the heap runs out. Where the size of the graph is limited, though, the attacker can [add a cycle](#amplification-with-a-cycle) to get around the size limit.

### Resource-monotonic child-recursive method

Pufferfish needs a method that is both child-recursive and resource-monotonic.

A *child-recursive* method is a method that, when called on an object, calls the same method on each object that the object refers to, and so recurses to the bottom of the graph.

A *resource-monotonic* method is a method that keeps accumulating a resource, such as memory, as it follows the references. For example, most methods that convert a collection to a string convert each element and concatenate the results in order, so the string grows with every element that they visit.

Whether the method is resource-monotonic is the difference between Pufferfish and SerialDOS. [SerialDOS](../serialdos/README.md) uses a method that is child-recursive but not resource-monotonic, and consumes only CPU time. For example, a hash code computation usually isn't resource-monotonic, because the size of the value it returns doesn't depend on the number of elements that it visits.

### Trampoline

A trampoline is a gadget chain that connects the start of the deserialization to the call of the resource-monotonic method. While a serializer rebuilds an object, it can call methods of that object. The attacker combines classes so that one of these calls leads to the resource-monotonic method of the root object. The trampoline is needed only up to the call of the method on the root object. From there, the child-recursive method visits the rest of the graph.

A suitable trampoline calls the resource-monotonic method without first calling another child-recursive method that consumes only CPU time. For example, where a trampoline computes the hash code of the root object before it converts the root object to a string, the string conversion doesn't start until the hash code computation has visited every path. With a deep graph, the target stays in the same state as under [SerialDOS](../serialdos/README.md) for a long time, so a target with a timeout, for example, stops the processing before the heap runs out. Dietrich et al. also describe combinations of classes that keep the target in the SerialDOS state for a long time before the heap runs out [[1]](#references).

Even with a trampoline that computes the hash code first, the string conversion starts at once if the hash code computation of the node class doesn't follow the references. Which classes are available as nodes and trampolines depends on the runtime and the serializer.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**\
  Works. The collections of `java.util` serve as nodes, and there are trampolines that call the `toString()` of a node during deserialization. See [Pufferfish on Java with jdk](java/jdk.md)

## Impact

Pufferfish makes the process that deserializes consume a large amount of memory. The attacker controls the amount through the width and the depth of the graph. With width 2, one more level roughly doubles the memory that an operation such as string conversion needs. The payload, in contrast, grows by only two nodes and four references per level. Even where the size of the graph is limited, adding [a cycle](#amplification-with-a-cycle) can increase the memory use.

If the memory use grows far enough, either the heap reaches the limit of the runtime, or the operating system runs out of memory. The effect depends on which happens first, or on whether neither happens.

**Where the heap reaches the limit of the runtime first**, an out-of-memory error occurs. In a runtime whose threads share the heap, allocations can also fail on threads that have nothing to do with the deserialization, and interrupt their work.

**Where the operating system runs out of memory first**, it can kill a process before the runtime raises an error. On Linux, for example, when free memory runs short and the kernel can't reclaim enough, the out-of-memory (OOM) killer kills one process [[2]](#references). The more memory a process uses, the more likely the OOM killer selects it [[3]](#references). But the settings of each process also affect the selection. So the OOM killer can also kill a process that has nothing to do with the deserialization.

**Even where neither happens**, less memory is available to other work until the string conversion or similar processing ends.

## Detection

To detect Pufferfish, follow the same steps as for [the detection of SerialDOS](../serialdos/README.md#detection): send payloads and measure the processing time, or review the code and the classes. To distinguish Pufferfish from SerialDOS, also measure the memory use where possible.

### Black-box testing

A black-box test sends payloads of different depths and compares the processing times. As the depth increases, the number of paths grows exponentially, and the time that an operation such as string conversion takes grows at the same rate. With width 2, for example, each level roughly doubles the processing time. [Black-box testing of SerialDOS](../serialdos/README.md#black-box-testing) describes how to send the payloads.

A processing time that grows exponentially doesn't show whether the cause is Pufferfish or SerialDOS, because SerialDOS increases it in the same way. Where the memory use can be observed too, for example with a monitoring tool, also compare the memory use of the process that deserializes. If the memory use also grows exponentially with the depth, Pufferfish very likely works on the target.

Raise the depth one level at a time, and stop once the processing time or the memory use has increased noticeably with each level for two or three levels in a row. There is no need to continue until the process stops.

### White-box review

A white-box review identifies the places that deserialize untrusted data and checks which classes can be deserialized. [White-box review of SerialDOS](../serialdos/README.md#white-box-review) describes the steps. For Pufferfish, first check whether the serializer can represent shared references. If it can, check whether both of the following can be formed from the classes that can be deserialized:

- **Node**\
  A class that has a resource-monotonic child-recursive method, and whose objects can refer to objects of the same class, directly or indirectly
- **Trampoline**\
  A gadget chain that calls the resource-monotonic child-recursive method of the node during deserialization

When looking for a trampoline, check not only the methods that the serializer calls directly but also the methods that are called indirectly, because a trampoline can go through the methods of several classes.

## Mitigation

Not deserializing untrusted data prevents Pufferfish. Where untrusted data must be deserialized, first deserialize in a separate process with limited memory, and deserialize in the main process of the application only the data whose deserialization finished within the limit. There are also [measures shared with SerialDOS](#measures-shared-with-serialdos).

### Limiting the memory use

A limit on the heap size of the runtime reduces the effect on other processes when the deserialization runs out of memory. Without a limit, or with one that is too high, the whole machine can run out of memory, which affects other processes too. If the limit is too low, processing legitimate data also runs out of memory. Choose the limit from the memory that legitimate data needs and the number of processes that run at the same time.

Whether reaching the limit also affects other work in the same process depends on what the limit applies to.

- **The whole process**\
  In a runtime where all threads of a process share one heap, such as Java, threads that have nothing to do with the deserialization can run out of memory too. Isolate the deserialization in a separate process
- **Each unit of work, such as a request**\
  In a runtime that applies a memory limit to each unit of work, such as PHP, only the work that reaches the limit ends with an error [[4]](#references). The limit can be as low as what one unit of work needs

Even where the limit applies to each unit of work, such as a request, also limit how many units run at the same time. The limit times the number of units can exceed the memory limit of a container, or the memory capacity of the machine.

### Isolating the deserialization in a separate process

Before the main process of the application deserializes a payload, deserialize the same payload in a dedicated process that has a memory limit and a timeout (a [measure against SerialDOS](../serialdos/README.md#limiting-the-time)), to check that the deserialization finishes within the limits. If the dedicated process runs out of memory, the main process of the application can keep running. Isolating the deserialization is effective in any runtime, regardless of which classes can be deserialized.

When choosing the memory limit, also consider how many dedicated processes run at the same time. For example, 20 dedicated processes with a heap limit of 512 MiB each consume up to 10 GiB for their heaps alone. Limit the number of dedicated processes too.

The main process of the application deserializes only the payloads that the dedicated process has finished deserializing within its limits. It rejects a payload for which the dedicated process ran out of memory or reached the timeout. A payload that the dedicated process finished deserializing needs about the same memory and time in the main process, if both use the same classes and settings. The main process can run several deserializations at the same time, and each can need as much memory as the limit of the dedicated process. Leave at least that limit times the number of simultaneous deserializations free in the heap of the main process.

The main process must deserialize the same bytes that it passed to the dedicated process. If the dedicated process instead serializes the objects again and passes the result to the main process, the bytes can differ from those it checked. Its success then no longer shows that the main process can finish deserializing them.

Note that checking in the dedicated process first doesn't prevent attacks other than denial of service, such as arbitrary code execution, because the main process still deserializes untrusted data.

### Measures shared with SerialDOS

The following measures against SerialDOS are also effective against Pufferfish, because both techniques rely on deserializing untrusted data, and use a graph with a many-to-many pattern and a child-recursive method. The linked sections of SerialDOS describe the details.

**[Not deserializing untrusted data](../serialdos/README.md#not-deserializing-untrusted-data)**\
This prevents not only Pufferfish but also other attacks that rely on insecure deserialization, such as arbitrary code execution.

**[Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)**\
In the classes of the application, keep resource-monotonic methods from visiting fields that can refer to a node, such as collections. For example, leave those fields out of the string conversion. But classes from outside the application, such as the collections of the standard library, can also serve as nodes. If the serializer accepts these classes, this measure has no effect, and another measure is needed.

**[Rejecting shared references](../serialdos/README.md#rejecting-shared-references)**\
If shared references are rejected, the attacker can't build the many-to-many pattern that Pufferfish requires. Without shared references, each path needs its own nodes, so a large accumulated result requires a large payload.

**[Restricting the classes](../serialdos/README.md#restricting-the-classes)**\
Reject the classes that serve as nodes, or the classes that form trampolines. Pufferfish doesn't work if all classes of either kind are rejected. With an allowlist, make sure that the allowed classes don't provide both a node and a trampoline. Include the collections of the standard library in this check, because they can also serve as nodes. If the allowlist can't avoid providing both, combine it with other measures.

**[Limiting the size of the graph](../serialdos/README.md#limiting-the-size-of-the-graph)**\
Limit the depth of the graph, its number of references, and the size of the payload, which makes it harder for the attacker to enlarge the accumulated result. The limits on the depth and the number of references reduce the number of paths, and the limit on the size of the payload restricts the length of [the strings](#amplification-with-long-strings) that the attacker can add. An object whose string is much longer than its serialized data can still fit in a small payload, so also limit the length of arrays where the serializer allows it. Pufferfish can exhaust the heap at a smaller depth than SerialDOS needs to consume a problematic amount of CPU time, so set lower limits than you would for SerialDOS.

The limits alone don't reliably prevent Pufferfish. An attacker who fits the length of the string to the limits, or adds [a cycle](#amplification-with-a-cycle), can sometimes exhaust the heap within them.

**[Limiting the rate of requests](../serialdos/README.md#limiting-the-rate-of-requests)**\
For requests from the same source, limit how often the application accepts them and how many it processes at the same time, to reduce the total memory in use. The memory that one request consumes stays the same, so combine this with a measure that limits the memory use.

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2, 5, and 6.4: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Concepts overview* (Linux kernel documentation), OOM killer: <https://docs.kernel.org/admin-guide/mm/concepts.html#oom-killer>
3. *The /proc Filesystem* (Linux kernel documentation), 3.1 Adjust the oom-killer score: <https://docs.kernel.org/filesystems/proc.html#proc-pid-oom-adj-proc-pid-oom-score-adj-adjust-the-oom-killer-score>
4. *Description of core php.ini directives* (PHP Manual), `memory_limit`: <https://www.php.net/manual/en/ini.core.php#ini.memory-limit>
5. Trail of Bits, *Input-Driven Recursion: Ongoing Security Risks*, white paper, 2024: <https://github.com/trailofbits/publications/blob/master/papers/trailofbits-20241218-recursion-whitepaper.pdf>
