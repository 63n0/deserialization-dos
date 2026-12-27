---
title: Pufferfish
weight: 20
---

## Summary

Pufferfish is a denial-of-service technique that exhausts the heap during deserialization. The attacker uses an object graph in which several objects refer to the same object. Because the references are shared, few nodes are enough to make the number of paths from the root object to the bottom grow exponentially with the depth of the graph. When the deserializing thread processes the graph, for example by converting it to a string, it adds a result to memory for every path and keeps every result. So the size of the accumulated results also grows exponentially with the depth, until the heap runs out. Traversing the graph also consumes CPU time, but the heap usually runs out first. String conversion is only an example, and the technique isn't limited to it.

Pufferfish uses an object graph of the same shape as [SerialDOS](../serialdos/README.md); the difference is the method that processes the graph. The method that SerialDOS uses doesn't accumulate what it has visited, so more paths only make it take longer. The method that Pufferfish uses, in contrast, accumulates a result with every path it visits, so its memory use keeps growing. Dietrich et al. call the property of accumulating a resource such as memory while following the references *resource-monotonic* [[1]](#references). The following sections use their terms.

## Mechanism

In Pufferfish, a graph with many paths is processed by a method that accumulates a result for every path. String conversion serves as the example here. The graph has the shape of the [SerialDOS](../serialdos/README.md#mechanism) graph, a stack of levels. Each object in the graph is a *node*, and here the nodes are collections. Below the root object there are $n$ levels ($n$ is the *depth*), and every level holds $w$ nodes ($w$ is the *width*). Every node except those of the bottom level refers to all nodes of the next level. The following graph has width 2 and depth 3.

![Object graph of Pufferfish with width 2 and depth 3](graph.svg)

`r` is the root object, and the subscripts of `n` give the level and the position in the level. Each arrow is a reference.

A method that converts a collection to a string converts each element and concatenates the converted values in order. The attacker builds the graph so that the elements are collections too, which makes the conversion recurse into the next level. The string of a shared node is written into the string of every collection that refers to it. So the string of the root object contains the string of a bottom node once for every path that leads there. A graph of depth $n$ and width $w$ has $w^n$ paths, so the finished string has at least $w^n$ characters. The graph itself, in contrast, has only about $n w$ collections and $n w^2$ references.

The deserializing thread builds this long string on the heap, intermediate values included. The length of the string grows about $w$ times with each level, and the memory and running time it needs grow at the same rate. But the heap usually runs out before the running time becomes a problem. For example, in an example graph of width 2, Dietrich et al. show that the result has about $2^{n+3}$ characters [[1]](#references). At depth 100 that is about $10^{31}$ characters. Even at 1 B per character, that makes about $10^{22}$ GB, so the conversion can't complete.

Both the width and the depth increase the load, but in different ways. The size of the payload follows the number of references, $n w^2$, so it grows linearly with the depth and quadratically with the width. The size of the result follows $w^n$, so it grows exponentially with the depth and polynomially, with degree $n$, with the width. Width 2 needs the fewest references for a result of a given size. The depth that the result needs is proportional to $1 / \log w$, and each level has $w^2$ references, so the total is proportional to $w^2 / \log w$. But where the depth is limited, a larger width reaches the same size with a shallower graph. The same holds for [SerialDOS](../serialdos/README.md#mechanism), with the amount of work in place of the size of the result.

## Requirements

Like [SerialDOS](../serialdos/README.md#requirements), Pufferfish has three requirements: a many-to-many pattern in the object graph, a child-recursive method that is *resource-monotonic*, and a trampoline that causes the method to be called during deserialization. If any of them is missing, Pufferfish doesn't work.

### Many-to-many pattern

As in [SerialDOS](../serialdos/README.md#many-to-many-pattern), objects of the same type are each referenced by more than one object and refer to more than one object. The pattern needs a serializer that preserves shared references. The graph must also be acyclic. On a cycle, the recursion can reach the limit of the stack and end before the heap runs out.

> **Note:** There is also an attack that uses a cycle and exhausts the heap before the recursion reaches the limit of the stack. See [the amplification of Turtles all the way down](../turtles/README.md#amplification).

### Resource-monotonic child-recursive method

Pufferfish needs a method that is both child-recursive and resource-monotonic.

A child-recursive method, when called on an object, calls the same method on the objects that the object refers to. The calls continue to the bottom of the graph.

A resource-monotonic method keeps using more memory as it follows the references. For example, a method that converts a collection to a string concatenates the converted values of the elements, so the string grows with every element that it visits. A class can serve as a node if it can be deserialized and concatenates the converted values of several elements or fields.

Whether the method is resource-monotonic is the difference between Pufferfish and SerialDOS. [SerialDOS](../serialdos/README.md) uses a method that is child-recursive but not resource-monotonic, and consumes only CPU time. For example, a hash code computation usually isn't resource-monotonic, because the size of the value it returns doesn't depend on the number of elements that it visits.

### Trampoline

A trampoline is a gadget chain that connects the start of the deserialization to the call of the resource-monotonic method. While a serializer rebuilds an object, it can call methods of the class that it rebuilds. The attacker combines classes so that a method that the serializer calls leads to a call of the resource-monotonic method on the root object. The trampoline is needed only up to the call of the method on the root object. From there, the child-recursive method visits the rest of the graph.

### Combinations where the effect of SerialDOS comes first

Pufferfish and [SerialDOS](../serialdos/README.md) use a graph of the same shape, so some combinations of trampoline and node consume CPU time for a long time, as SerialDOS does, before the heap runs out. For example, where the hash code of a node is computed before the node is converted to a string, the string conversion doesn't start until the hash code computation has visited every path. Dietrich et al. also note that SerialDOS can run for a long time before the heap runs out [[1]](#references).

The effect of SerialDOS alone is often enough for a denial of service. But with a combination where the effect of SerialDOS comes first, a suitable timeout cancels the deserialization before the heap runs out. To test the effect of the memory consumption, choose a trampoline and a node that don't first call a method that consumes only CPU time, such as a hash code computation. The available classes depend on the runtime and the serializer.

## Applicability

- **Java, `jdk` (`java.io.ObjectInputStream`)**\
  Works. The collections of `java.util` serve as nodes, and there are trampolines that call the `toString()` of a node during deserialization. See [Pufferfish in jdk for Java](java/jdk.md)

## Impact

Pufferfish makes the process that deserializes consume much memory. The attacker controls the amount through the width and the depth of the graph. With width 2, one more level roughly doubles the memory that a method such as string conversion needs. The payload, in contrast, grows by only two nodes and four references per level.

As the memory use grows, either the heap reaches the limit configured in the runtime, or the operating system runs out of memory. The impact depends on which happens first.

**Where the heap reaches its limit first**, memory allocations fail and the runtime raises an error. In a runtime whose threads share the heap, allocations can also fail on threads that have nothing to do with the deserialization, and interrupt their work.

**Where the operating system runs out of memory first**, it can kill a process before the runtime raises an error. On Linux, for example, when the kernel can't reclaim enough memory, the OOM killer selects a process and kills it [[2]](#references). The process it kills isn't always the one that deserializes.

Even where neither happens, less memory is available to other work until the string conversion or similar processing ends.

## Detection

To detect Pufferfish, follow the same steps as for [the detection of SerialDOS](../serialdos/README.md#detection), and measure the memory use as well as the response time.

### Black-box testing

A black-box test sends payloads that differ only in depth and compares the response times. Where the memory use can be observed too, for example with a monitoring tool, it also compares the memory use of the process that deserializes. The response time alone doesn't distinguish Pufferfish from SerialDOS. [Black-box testing of SerialDOS](../serialdos/README.md#black-box-testing) describes how to send the payloads.

With width 2, each level roughly doubles the memory that a method such as string conversion needs. So even if there is memory to spare at one depth, one or two more levels can exhaust it. Raise the depth one level at a time, and stop once the response time or the memory use has roughly doubled with each level. There is no need to continue until the process stops.

### White-box review

A white-box review identifies the places that deserialize untrusted data and checks which classes can be deserialized. [White-box review of SerialDOS](../serialdos/README.md#white-box-review) describes the steps. For Pufferfish, make sure that the serializer preserves shared references, then check whether those classes include both of the following:

- A class that serves as a node, because it has a resource-monotonic child-recursive method
- A class that forms a trampoline, because it calls that method of a node during deserialization

When looking for a trampoline, check not only the methods that the serializer calls directly but also the methods that they call, because a trampoline can go through the methods of several classes.

## Mitigation

Not deserializing untrusted data prevents Pufferfish. Where untrusted data must be deserialized, isolate the deserialization in a separate process and limit the memory use. There are also [measures shared with SerialDOS](#measures-shared-with-serialdos).

### Limiting the memory use

With a limit on the heap size of the runtime, only the process or script that reaches the limit runs out of memory. Without a limit, or with one that is too high, the whole machine can run out of memory, which affects other processes too. If the limit is too low, processing legitimate data also runs out of memory. Choose the limit from the memory that legitimate data needs and the number of processes that run at the same time.

What the limit applies to depends on the runtime.

- **The whole process**\
  In Java, all threads of a process share one heap. Reaching the limit also affects threads that have nothing to do with the deserialization, so isolate the deserialization in a separate process
- **One script**\
  The `memory_limit` of PHP limits the memory that one script can use [[3]](#references). Once the script that deserializes reaches the limit, it ends with an error

### Isolating the deserialization in a separate process

Deserialize in a dedicated process, and give the dedicated process a suitable memory limit. If the dedicated process runs out of memory, the main process of the application can keep running. Isolating the deserialization is effective in any runtime, whichever classes can be deserialized.

When choosing the memory limit, also consider how many dedicated processes run at the same time. For example, 20 dedicated processes with a heap limit of 512 MiB each consume up to 10 GiB for their heaps alone. Limit the number of dedicated processes too.

Also set a timeout on the dedicated process, as [the measure against SerialDOS](../serialdos/README.md#limiting-the-time). A timeout alone doesn't prevent Pufferfish, because the memory can run out before the timeout.

The main process of the application starts the dedicated process and receives the needed values from it. Receive only the needed values, converted to a data interchange format such as JSON. Receiving the deserialized objects through the same serializer would deserialize the same graph in the main process. Converting the whole graph to JSON would expand the shared references once per path, which makes the output grow exponentially.

### Measures shared with SerialDOS

Pufferfish and SerialDOS both use a graph with a many-to-many pattern and a child-recursive method, so the following measures are effective against both. The linked sections of SerialDOS describe the details.

**[Not deserializing untrusted data](../serialdos/README.md#not-deserializing-untrusted-data)**\
This prevents not only Pufferfish but also the other attacks of insecure deserialization, such as arbitrary code execution.

**[Avoiding child-recursive methods](../serialdos/README.md#avoiding-child-recursive-methods)**\
In the classes of the application, keep resource-monotonic methods from visiting fields that hold collections. For example, leave those fields out of the output of `toString()`. Reusing a computed value prevents SerialDOS but not Pufferfish, because reusing a string doesn't change the length of the concatenated string.

**[Rejecting shared references](../serialdos/README.md#rejecting-shared-references)**\
The attacker can no longer build the many-to-many pattern that Pufferfish requires. To make the process consume much memory, the attacker has to send much data.

**[Counting the paths](../serialdos/README.md#counting-the-paths)**\
Reject the deserialization when the number of paths in the graph exceeds a threshold.

**[Restricting the classes](../serialdos/README.md#restricting-the-classes)**\
List the classes that may be deserialized and reject the others. Pufferfish doesn't work if the list has no class that serves as a node, or no class that forms a trampoline.

**[Limiting the size of the graph](../serialdos/README.md#limiting-the-size-of-the-graph)**\
Limit the depth and the number of references of the graph, and through them the memory that a method such as string conversion needs. The heap runs out with a shallower graph than the one at which CPU time becomes a problem in SerialDOS, so the limits must be lower than those against SerialDOS.

**[Limiting the rate of requests](../serialdos/README.md#limiting-the-rate-of-requests)**\
Limit how often and how many at a time one client can send requests, to reduce the total memory consumed at once. The memory that one request consumes stays the same, so combine this with a measure that limits the memory use.

## References

1. Jens Dietrich, Kamil Jezek, Shawn Rasheed, Amjed Tahir, Alex Potanin, *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, LIPIcs vol. 74, 10:1–10:32, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Concepts overview* (Linux kernel documentation), OOM killer: <https://docs.kernel.org/admin-guide/mm/concepts.html#oom-killer>
3. *Description of core php.ini directives* (PHP Manual), `memory_limit`: <https://www.php.net/manual/en/ini.core.php#ini.memory-limit>
