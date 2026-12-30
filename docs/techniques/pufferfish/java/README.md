---
title: Pufferfish on Java
linkTitle: Java
---

This page describes the parts of Pufferfish on Java that don't depend on the serializer: the node classes, how the graph is built, and the measures against it. The serializer pages cover the trampolines, the payload format, the measurements, and the serializer's own measures:

- [`jdk`](jdk.md) (`java/jdk/pufferfish`)

## Realization

On Java, [Pufferfish](../README.md#mechanism) can be realized by converting a graph of nested standard collections to a string [[1]](#references). The graph has the same shape as in [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph).

The three [requirements](../README.md#requirements) of Pufferfish are met as follows:

- **Many-to-many pattern**\
  A standard collection accepts any object as an element, so collections of the same class can be nested. When every collection of a level refers to every collection of the next level, they form the many-to-many pattern.
- **Resource-monotonic child-recursive method**\
  The `toString()` method of the standard collections can be used. In nested collections, this method calls itself recursively, and the string it returns grows with every element visited.
- **Trampoline**\
  Classes are combined so that the `toString()` method of the root object is called during deserialization. The available classes depend on the serializer (see [Pufferfish on Java with jdk](jdk.md#trampolines)).

When a graph with the many-to-many pattern is converted to a string, the string of a shared node is repeated once per path. For example, the `toString()` methods of the standard classes `AbstractCollection` [[2]](#references) and `AbstractMap` [[5]](#references) convert each element, or each key and value, and concatenate the results. They don't check whether an object is shared.

### Nodes

A class can serve as a node if its `toString()` method recursively converts several objects of the same class, referred to directly or through other classes, and concatenates the results. A class of the application that meets this condition can serve as a node too (see the example in [Avoiding child-recursive methods](#avoiding-child-recursive-methods)).

Among the standard classes, collections such as `ArrayDeque`, `ArrayList`, and `LinkedList` can serve as nodes. These classes inherit the `toString()` method of the standard class `AbstractCollection`, which converts each element [[2]](#references).

With some trampolines, [SerialDOS](../../serialdos/README.md) occurs before the string conversion, and the heap may not run out. For example, a trampoline that uses the standard class `HashMap` also calls the `hashCode()` method of the root object when it computes the hash codes of the keys (see [Trampolines](jdk.md#trampolines)). If the `hashCode()` method of a node then calls the `hashCode()` methods of the nodes that it refers to, recursively, SerialDOS occurs before the string conversion. With a deep enough graph, the hash code computation doesn't finish in a practical time, so `toString()` is never called and the heap doesn't run out.

There are two ways to keep SerialDOS from occurring before the string conversion:

- **Use a trampoline that doesn't compute the hash code first**\
  With `jdk`, a trampoline that uses the standard class `JComponent` is an example. The standard classes `ArrayList` and `LinkedList`, whose `hashCode()` methods recurse, can serve as nodes with this trampoline.
- **Choose a node class whose `hashCode()` method doesn't recurse**\
  For example, the standard class `ArrayDeque` inherits the `hashCode()` method of `Object`, the base class of every class, without overriding it [[4]](#references). That method doesn't compute the hash codes of the elements, so it doesn't recurse.

The standard class `HashSet` also converts each element and concatenates the results, but it isn't suitable as a node. It calls the `hashCode()` method of each element recursively when the deserialization rebuilds it, so the hash codes are computed before the string conversion with every trampoline. With a deep enough graph, SerialDOS occurs and `toString()` is never called.

### How to build the graph

The graph is built from the root object down: the collections of each level are added to every collection of the previous level. [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph) describes the steps.

Converting a graph with a cycle can cause a `StackOverflowError` before the heap runs out, so Pufferfish normally uses a graph without a cycle.

When the heap has enough room, converting a single graph may not exhaust it, even if the graph is made deeper, because the standard class `StringBuilder` limits the length of the string that it builds. At that limit, an `OutOfMemoryError` occurs and ends the conversion, even if the heap has free space [[7]](#references). On Java 21, the conversion of an `ArrayDeque` graph of width 2 and depth 29 ran out of heap with a heap limit of 4 GiB, but with limits from 5 GiB to 12 GiB, the string reached the length limit first. To exhaust the heap in that case, several graphs have to be converted at the same time. With a heap limit of 12 GiB, the heap ran out when four threads each converted a graph of depth 30 at the same time.

Where the serializer limits the depth of the graph or the number of references, [amplification with a cycle](../README.md#amplification-with-a-cycle) can exhaust the heap with a graph that stays within the limits. But the `toString()` methods of some collections detect a self-reference and don't recurse into it. For example, the `toString()` method of the standard class `AbstractCollection` replaces a self-reference with the text `(this Collection)` (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)). Two collections that refer to each other aren't detected by this check, so amplification with a cycle also works with such collections (see [Turtles all the way down on Java](../../turtles/java/README.md#amplification)).

## Mitigation

[Not deserializing untrusted data](../README.md#measures-shared-with-serialdos) prevents Pufferfish, whatever the runtime and the serializer.

Where untrusted data must be deserialized, isolate the deserialization in a separate process, and set a limit on the heap size of that process. If the application side accepts only the data that the isolated process deserialized within the limit, the effect of running out of heap stays inside the isolated process. But if many isolated processes run at the same time, their heaps together can exceed the memory of the machine. So also limit how many run at the same time, for example by [limiting the rate of requests](../README.md#measures-shared-with-serialdos).

The other measures remove one of the conditions that Pufferfish needs, or restrict the graphs that an attacker can build. How effective they are depends on the classes that can be deserialized and on the features of the serializer.

### Limiting the memory use

A limit on the heap size, set with the `-Xmx` option, reduces the effect on other processes when the deserialization runs out of heap. When the heap reaches the limit, a `java.lang.OutOfMemoryError` occurs on a thread whose allocation fails [[3]](#references).

All threads of the JVM share the heap, so an `OutOfMemoryError` can also occur on threads that have nothing to do with the deserialization, and interrupt their work (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). If the `-XX:+ExitOnOutOfMemoryError` option is set, running out of heap also ends the JVM process. The option is off by default, but it can be used where ending the JVM and starting it again is preferred over keeping it running after the error [[6]](#references). To protect the other threads and the process as a whole, isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

With a worker process that only deserializes, a graph that exhausts the heap doesn't affect the process on the application side. The JVM on the worker side has the `-Xmx` option and a timeout set, and deserializes the data before the application side does. The application side deserializes only the data that the worker side deserialized within the limits, and rejects all other data. [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes how to set the timeout.

Data that was deserialized within the limits takes about as much memory on the application side as on the worker side. The memory use also grows with the number of requests processed at the same time. So choose the heap limit of the workers and the number of concurrent requests so that the total use of both sides fits in the memory of the machine. [Mitigation of Pufferfish](../README.md#isolating-the-deserialization-in-a-separate-process) describes how to choose them.

### Avoiding child-recursive methods

This measure works only if every class outside the application that can serve as a node, such as the standard collections, is excluded from deserialization. The `toString()` methods of the standard collections convert each element recursively [[2]](#references) [[5]](#references). If the standard collections are allowed, the attacker can build the graph from standard classes alone.

If the standard collections can't be excluded, [exclude the classes that form trampolines](#serializer-specific-measures) or [isolate the deserialization in a separate process](#isolating-the-deserialization-in-a-separate-process) instead.

If they can, keep the `toString()` methods of the application's own classes from recursively converting the objects that they refer to. The classes to check are those whose objects can refer to several objects of the same class, directly or through other classes. For example, the following `Person` class can serve as a node. Concatenating the fields `father` and `mother` calls the `toString()` method of the `Person` objects that they refer to, recursively.

```java
class Person {
    String name;
    Person father;
    Person mother;

    @Override
    public String toString() {
        return name + " (" + father + ", " + mother + ")";
    }
}
```

To avoid the recursive calls, leave the fields `father` and `mother` out of the string that `toString()` returns.

```java
@Override
public String toString() {
    return name;
}
```

### Serializer-specific measures

The following measures depend on the serializer, so the page of each serializer describes them.

**[Restricting the classes](../README.md#measures-shared-with-serialdos)**\
Restrict the classes that can be deserialized, with the type validation of the serializer (see [`jdk`](jdk.md#restricting-the-classes)).

**[Limiting the size of the graph](../README.md#measures-shared-with-serialdos)**\
Limit the depth of the graph and the number of references, with a feature of the serializer (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)**\
Available if the serializer has a setting that rejects data with shared references. `jdk` doesn't offer one (see [Measures that jdk doesn't offer](jdk.md#measures-that-jdk-doesnt-offer)).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
6. *Java SE 8 Update 92 Release Notes* (Oracle), New JVM Options: <https://www.oracle.com/java/technologies/javase/8u92-relnotes.html>
7. `java.lang.AbstractStringBuilder` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/lang/AbstractStringBuilder.java>
