---
title: jdk (Java)
---

The serialization built into the JDK: `java.io.ObjectOutputStream` writes object graphs and `java.io.ObjectInputStream` reads them back [[4]](#references).

## How deserialization works

A stream starts with the bytes `AC ED 00 05` (`STREAM_MAGIC` and `STREAM_VERSION`), which is `rO0AB` in Base64 [[4]](#references). The stream describes the classes of the objects it contains, and `ObjectInputStream.readObject` creates instances of those classes and fills in their fields. An object that occurs more than once in the graph is written once; later occurrences are back-references to it. Shared references and cycles thus survive a round trip, and the stream grows with the number of objects and references, not with the number of paths through the graph.

Objects are read depth first. When an object's fields or contents include other objects, those are read, completely, before the reading of the enclosing object continues.

Java serialization is used directly by applications and underneath platform features such as RMI, JMX and JMS, which makes these protocols entry points as well [[3]](#references).

## Callbacks during reconstruction

A class can define a private `readObject(ObjectInputStream)` method, which `ObjectInputStream` invokes to read the object's state. Many collections of the standard library use it to rebuild their internal structure from their elements instead of reading that structure from the stream, and so call methods of the elements while the stream is still being read.

- `java.util.HashSet.readObject` creates an empty `HashMap` (or `LinkedHashMap` for a `LinkedHashSet`) and reads the elements one by one, putting each into the map. Putting an element calls its `hashCode()`, and `equals()` when another element has the same hash code.
- `HashMap`, `LinkedHashMap`, `Hashtable`, `Properties` and `ConcurrentHashMap`, and the key set view of `ConcurrentHashMap.newKeySet()`, do the same with their keys. Values are not hashed.
- The immutable collections of `Set.of` and `Map.of` (Java 9 and later) are created anew from their elements. With three or more elements, or two or more entries, this hashes them; a set of two elements calls `equals()` instead.
- `PriorityQueue`, `PriorityBlockingQueue` and `ConcurrentSkipListSet` compare their elements with `compareTo` or their comparator.
- `CopyOnWriteArraySet` calls `equals()` on its elements.
- `TreeMap` and `TreeSet` read their elements in sorted order and build the tree without comparing them.
- `IdentityHashMap` uses identity hash codes and calls no method of its keys.
- Lists and queues such as `ArrayList`, `LinkedList`, `Vector`, `ArrayDeque` and `ConcurrentLinkedQueue`, and `Collections.singleton`, call no method of their elements.

A class that holds one of these collections in a field calls the same methods, because the field is rebuilt with it. These calls were observed with an element that counts its calls, on Java 8, 11, 17, 21 and 25 alike.

Before reading the elements, `HashSet.readObject` reads the capacity, the load factor and the number of elements, and asks the stream to validate an array of `java.util.Map$Entry` sized for that number (see [Complexity limits](#complexity-limits)). Each element is complete, including everything it contains, by the time the map receives it [[7]](#references).

## Instantiable classes

Any serializable class on the class path that is named in the stream can be instantiated, unless a filter rejects it. The application does not choose the classes; the stream does. The declared type of the variable that receives the result of `readObject` is checked only after the whole graph has been read, by the cast.

## Type validation

Serialization filters were added by JEP 290 [[1]](#references) and extended by JEP 415 [[2]](#references), and are described in the Java SE guide [[5]](#references) and API [[6]](#references).

**JEP 290** added the `java.io.ObjectInputFilter` interface (on Java 8, `sun.misc.ObjectInputFilter`). A filter is consulted for each class read from the stream, for each array (with its length), for each back-reference, and for arrays that classes validate in their `readObject`. Each call reports the current nesting depth, the number of references and the number of bytes read so far. The filter accepts, rejects or leaves the decision open; a rejection makes `readObject` throw `java.io.InvalidClassException`. A filter is set for one stream with `ObjectInputStream.setObjectInputFilter`, or for the whole process with the system or security property `jdk.serialFilter` or `ObjectInputFilter.Config.setSerialFilter`, for example:

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

Patterns are separated by `;`. A class name accepts that class, a name prefixed with `!` rejects it, a name ending in `.*` or `.**` matches a package or a package and its subpackages, and `!*` rejects everything not accepted earlier in the pattern. For an array, the pattern is matched against its element type. A pattern that admits `java.util.HashSet` must also admit `java.util.Map$Entry`, which `HashSet.readObject` validates as an array, and one that admits `java.util.ArrayList` must admit `java.lang.Object`. Strings are not checked against class patterns.

**JEP 415** (Java 17) added a filter factory, set with the property `jdk.serialFilterFactory` or `ObjectInputFilter.Config.setSerialFilterFactory`. The factory is a function that returns the filter to use for a stream; the JDK calls it for every new `ObjectInputStream` and again when a stream-specific filter is set. It allows an application to choose a filter per context, for example per thread or per entry point, instead of one filter for the whole process. The same JEP added methods to build and combine filters: `ObjectInputFilter.allowFilter`, `rejectFilter`, `merge` and `rejectUndecidedClass`. Java 11 has none of them and ignores the property `jdk.serialFilterFactory` without a warning.

## Complexity limits

The pattern syntax of JEP 290 also sets limits. A process-wide pattern applies them to every stream; they are checked each time the filter is consulted.

- `maxdepth` limits the nesting depth of objects. The root object is at depth 1, and each object read inside another one is one level deeper.
- `maxrefs` limits the number of objects and back-references.
- `maxbytes` limits the number of bytes read from the stream. The check happens as the stream is read, so work triggered by the part of the stream read before the limit is still done.
- `maxarray` limits the length of arrays.

The limits are checked independently, but the cost of a payload depends on how they combine. A graph that is wide and shallow passes a depth limit, and one that is narrow and deep passes a reference limit; see [SerialDOS on Java](../../techniques/serialdos/java.md#limiting-the-size-of-the-graph) for what the combination does and does not bound.

`maxarray` covers two kinds of arrays. Arrays written in the stream are checked when they are read. Arrays that a class allocates itself in `readObject`, from a length it read from the stream, are checked only if the class asks the stream to validate the length first. It does so through an internal method of the JDK (`checkArray`) that is not part of the public API [[8]](#references). On Java 21, the following standard classes in `java.base` call it:

- The lists and queues `ArrayDeque`, `ArrayList` and `PriorityQueue`
- The maps and sets `HashMap`, `HashSet`, `Hashtable`, `IdentityHashMap` and `Properties`
- `CopyOnWriteArrayList` and `PriorityBlockingQueue`
- The serialized forms of the immutable collections and of `Collections.nCopies`

Outside `java.base`, `javax.management.openmbean.TabularDataSupport` and `javax.smartcardio.CommandAPDU` call it too. Classes outside the JDK cannot use that method. A collection from another library, or an application class, that allocates an array from a declared length is not covered. With `maxarray=1000`, a 47-byte stream of such a class declaring a length of 100 million bytes allocated 100 MB, and a length of one billion ended in `OutOfMemoryError`.

## Techniques

- [SerialDOS](../../techniques/serialdos/java.md) (`java/jdk/serialdos`)

## References

1. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
2. JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
3. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, section 1: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
4. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
5. *Serialization Filtering* (Java SE Core Libraries guide): <https://docs.oracle.com/en/java/javase/21/core/serialization-filtering1.html>
6. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
7. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
8. `java.io.ObjectInputStream` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java>
