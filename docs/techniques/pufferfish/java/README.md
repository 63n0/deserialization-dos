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
  The `toString()` method of the standard collections is such a method. In nested collections, this method calls itself recursively, and the string it returns grows with every element visited.
- **Trampoline**\
  Classes are combined so that the `toString()` method of the root object is called during deserialization. The available classes depend on the serializer (see [Pufferfish on Java with jdk](jdk.md#trampolines)).

When a graph with the many-to-many pattern is converted to a string, the string of a shared node is repeated once per path. For example, the `toString()` methods of the standard classes `AbstractCollection` [[2]](#references) and `AbstractMap` [[5]](#references) convert each element, or each key and value, and concatenate the results. They don't check whether an object is shared.

### Nodes

A class can serve as a node if its `toString()` method recursively converts several objects of the same class, referred to directly or through other classes, and concatenates the results. A class of the application that meets this condition can serve as a node too (see the example in [Avoiding child-recursive methods](#avoiding-child-recursive-methods)).

Among the standard classes, collections such as `ArrayDeque`, `ArrayList`, and `LinkedList` can serve as nodes. These classes inherit the `toString()` method of the standard class `AbstractCollection`, which converts each element [[2]](#references).

With some trampolines, [SerialDOS](../../serialdos/README.md) occurs before the string conversion, and the heap may not run out. For example, a trampoline that uses the standard class `HashMap` also calls the `hashCode()` method of the root object when it computes the hash codes of the keys (see [Trampolines](jdk.md#trampolines)). If the `hashCode()` method of a node then calls the `hashCode()` methods of the nodes that it refers to, recursively, SerialDOS occurs before the string conversion. The hash code computation of a deep graph doesn't finish in a practical time, so the payload can't exhaust the heap.

There are two ways to keep SerialDOS from occurring before the string conversion:

- **Use a trampoline that doesn't compute the hash code first**\
  With `jdk`, the trampoline that combines the standard class `JComponent` with `XString` is an example. The standard classes `ArrayList` and `LinkedList`, whose `hashCode()` methods recurse, can serve as nodes with this trampoline.
- **Choose a node class whose `hashCode()` method doesn't recurse**\
  For example, the standard class `ArrayDeque` inherits the `hashCode()` method of `Object`, the base class of every class, without overriding it [[4]](#references). That method doesn't compute the hash codes of the elements, so it doesn't recurse.

The standard class `HashSet` also meets the condition for a node, but it isn't suitable for Pufferfish. With `jdk`, it calls the `hashCode()` method of each element recursively when the deserialization rebuilds it, so SerialDOS occurs before the string conversion with every trampoline.

### How to build the graph

The graph is built from the root object down: the collections of each level are added to every collection of the previous level. [SerialDOS on Java](../../serialdos/java/README.md#building-the-graph) describes the steps.

Converting a graph with a cycle can cause a `StackOverflowError` before the heap runs out, so Pufferfish normally uses a graph without a cycle.

When the heap has enough room, converting a single graph may not exhaust it, even if the graph is made deeper, because the standard class `StringBuilder` limits the length of the string that it builds. At that limit, an `OutOfMemoryError` occurs and ends the conversion, even if the heap has free space [[7]](#references). In a test on Java 21, the conversion of an `ArrayDeque` graph of width 2 and depth 29 ran out of heap with a heap limit of 4 GiB, but with limits from 5 GiB to 12 GiB, the string reached the length limit first. To exhaust the heap in that case, several graphs have to be converted at the same time. With a heap limit of 12 GiB, the heap ran out when four threads each converted a graph of depth 30 at the same time.

Where the serializer limits the depth of the graph or the number of references, [amplification with a cycle](../README.md#amplification-with-a-cycle) can exhaust the heap with a graph that stays within the limits. With the standard collections, the cycle consists of two collections that refer to each other (see [Turtles all the way down on Java](../../turtles/java/README.md#amplification)), because some collections detect a self-reference and don't recurse into it. For example, the `toString()` method of the standard class `AbstractCollection` replaces a self-reference with the text `(this Collection)` (see [String conversion and comparison](../../../runtimes/java/README.md#string-conversion-and-comparison)).

## Mitigation

[Not deserializing untrusted data](../README.md#measures-shared-with-serialdos) prevents Pufferfish, whatever the runtime and the serializer.

Where untrusted data must be deserialized, isolate the deserialization in a separate process, and set a limit on the heap size of that process. If the application side accepts only the data that the isolated process deserialized within the limit, the effect of running out of heap stays inside the isolated process. The heaps of many isolated processes together can exceed the memory of the machine, so also limit how many run at the same time, for example by [limiting the rate of requests](../README.md#measures-shared-with-serialdos).

The other measures remove one of the conditions that Pufferfish needs, or restrict the graphs that an attacker can build. How effective they are depends on the classes that can be deserialized and on the features of the serializer.

### Limiting the memory use

A limit on the heap size, set with the `-Xmx` option, reduces the effect on other processes when the deserialization runs out of heap. When the heap reaches the limit, a `java.lang.OutOfMemoryError` occurs on a thread whose allocation fails [[3]](#references).

All threads of the JVM share the heap, so an `OutOfMemoryError` can also occur on threads that have nothing to do with the deserialization, and interrupt their work (see [Memory allocation](../../../runtimes/java/README.md#memory-allocation)). If the `-XX:+ExitOnOutOfMemoryError` option is set, running out of heap also ends the JVM process. The option is off by default, but can be used where ending the JVM and starting it again is preferred over keeping it running after the error [[6]](#references). On HotSpot, the option doesn't apply to the error at the length limit of a string, because the code of `StringBuilder` throws that error.

To protect the other threads and the process as a whole, isolate the deserialization in a separate process.

### Isolating the deserialization in a separate process

When a process separate from the application, called a *worker*, deserializes the data first, the effect of a graph that exhausts the heap stays on the worker side. Each process has its own heap, so the threads on the application side aren't affected when an `OutOfMemoryError` occurs on the worker side. The JVM on the worker side has the `-Xmx` option and a timeout set. The application side deserializes only the data that the worker side deserialized within the limits, and rejects all other data. [SerialDOS on Java](../../serialdos/java/README.md#limiting-the-time) describes how to set the timeout.

The application side deserializes the same data again, so it uses about as much memory as the worker side. The memory use also grows with the number of requests processed at the same time. So choose the heap limit of the workers and the number of concurrent requests so that the total use of both sides fits in the memory of the machine. The heap on the application side also needs enough free space for the data that it deserializes at the same time. [Mitigation of Pufferfish](../README.md#isolating-the-deserialization-in-a-separate-process) describes how to choose them.

### Avoiding child-recursive methods

Two steps together prevent Pufferfish: rejecting the standard collections and every other library class that can serve as a node, and avoiding child-recursive methods in the application's own classes. The `toString()` methods of the standard collections convert each element recursively [[2]](#references) [[5]](#references). If the standard collections are allowed, the attacker can build the graph from standard classes alone.

If the standard collections can't be excluded, [exclude the classes that form trampolines](#serializer-specific-measures) or [isolate the deserialization in a separate process](#isolating-the-deserialization-in-a-separate-process) instead.

If the standard collections and the other node classes can be excluded, keep the `toString()` methods of the application's own classes from recursively converting the objects that they refer to. The classes to check are those whose objects can refer to several objects of the same class, directly or through other classes. This includes a class with fields of type `Object`, an interface, or a type variable, if they can refer to objects of the same class.

For example, the following `Person` class can serve as a node. Concatenating the fields `father` and `mother` calls the `toString()` method of the `Person` objects that they refer to, recursively.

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

A class whose source doesn't declare `toString()` can still convert the objects that it refers to, because the method may be generated. For example, the `toString()` method of a record class converts every component [[8]](#references), and the one that the `@ToString` annotation of Lombok generates converts every non-static field by default [[9]](#references). With Lombok, `@ToString.Exclude` leaves a field out of the string.

### Serializer-specific measures

The following measures depend on the serializer, so the page of each serializer describes them.

**[Restricting the classes](../README.md#measures-shared-with-serialdos)**\
Restrict the classes that can be deserialized, with the type validation of the serializer. Rejecting every class that can serve as a node, or every class that can form a trampoline, prevents Pufferfish (see [`jdk`](jdk.md#restricting-the-classes)).

**[Limiting the size of the graph](../README.md#measures-shared-with-serialdos)**\
Limit the depth of the graph and the number of references, with a feature of the serializer (see [`jdk`](jdk.md#limiting-the-size-of-the-graph)).

**[Rejecting shared references](../README.md#measures-shared-with-serialdos)**\
This measure is available if the serializer has a setting that rejects data with shared references. `jdk` doesn't offer one (see [Measures that jdk doesn't offer](jdk.md#measures-that-jdk-doesnt-offer)).

## References

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
6. *Java SE 8 Update 92 Release Notes* (Oracle), New JVM Options: <https://www.oracle.com/java/technologies/javase/8u92-relnotes.html>
7. `java.lang.AbstractStringBuilder` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/lang/AbstractStringBuilder.java>
8. `java.lang.Record.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Record.html#toString()>
9. *@ToString* (Project Lombok): <https://projectlombok.org/features/ToString>
