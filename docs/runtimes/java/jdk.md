---
title: jdk (Java)
---

The serialization built into the JDK: `java.io.ObjectOutputStream` writes object graphs and `java.io.ObjectInputStream` reads them back [[4]](#references).

## How deserialization works

A stream starts with the bytes `AC ED 00 05` (`STREAM_MAGIC` and `STREAM_VERSION`), which is `rO0AB` in Base64 [[4]](#references). The stream describes the classes of the objects it contains, and `ObjectInputStream.readObject` creates instances of those classes and fills in their fields.

An object that occurs more than once in the graph is written once; later occurrences are back-references to it. Shared references and cycles thus survive a round trip, and the stream grows with the number of objects and references, not with the number of paths through the graph.

Objects are read depth first. When an object's fields or contents include other objects, those are read, completely, before the reading of the enclosing object continues.

Java serialization is used directly by applications and underneath platform features such as RMI, JMX and JMS, which makes these protocols entry points as well [[3]](#references).

## Callbacks during reconstruction

`ObjectInputStream` calls methods that the classes it rebuilds define for that purpose, and the collections of the standard library use them to call methods of their elements.

### Callback methods

A class can define the following methods, which `ObjectInputStream` calls in this order [[4]](#references):

- `readObject(ObjectInputStream)` reads the object's state. The objects inside it are read, with their own callbacks, before it returns.
- `readExternal(ObjectInput)` does the same for an externalizable class.
- `readResolve()` runs right after the object has been read, and returns the object that takes its place in the graph.
- `validateObject()` of an `ObjectInputValidation` registered with `ObjectInputStream.registerValidation` runs after the whole graph has been read.

On Java 21, an object holding another object ran the inner `readObject` and `readResolve` before its own `readObject`, and a registered validation ran after both `readResolve` methods.

`writeReplace()` is the counterpart on the writing side: it returns the object that `ObjectOutputStream` writes in place of this one [[4]](#references). The immutable collections of Java 9 and later use it to be written as `java.util.CollSer`, whose `readResolve` creates them anew from their elements.

`finalize()` is not a callback of deserialization, but it runs on every deserialized object whose class overrides it. The garbage collector runs it after the object has become unreachable, also when the deserialization failed after creating the object, and outside the call to `readObject` [[12]](#references). On Java 21, an object whose `readObject` threw an exception was still finalized after the next garbage collection. The option `--finalization=disabled`, available from Java 18, prevented that [[13]](#references).

### Collections

Many collections of the standard library use `readObject` to rebuild their internal structure from their elements instead of reading that structure from the stream, and so call methods of the elements while the stream is still being read. They call the following methods of their elements, or of their keys for a map:

- **`hashCode()` (sets)**: `HashSet`, `LinkedHashSet` and `ConcurrentHashMap$KeySetView`
- **`hashCode()` (maps)**: `HashMap`, `LinkedHashMap`, `Hashtable`, `Properties` and `ConcurrentHashMap`
- **`hashCode()` (immutable collections)**: `ImmutableCollections$SetN` and `ImmutableCollections$MapN`
- **`equals()`**: `CopyOnWriteArraySet`, and `ImmutableCollections$Set12` with two elements
- **`compareTo()` or the comparator**: `PriorityQueue`, `PriorityBlockingQueue` and `ConcurrentSkipListSet`
- **None in their own `readObject` (sets and maps)**: `TreeMap`, `TreeSet`, `IdentityHashMap` and `Collections$SingletonSet`
- **None in their own `readObject` (lists and queues)**: `ArrayList`, `LinkedList`, `Vector` and `ArrayDeque`

The hash-based collections call `hashCode()` because they rebuild their hash table, and `equals()` when two elements have the same hash code. `HashSet.readObject` creates an empty `HashMap` (or `LinkedHashMap` for a `LinkedHashSet`) and reads the elements one by one, putting each into the map [[7]](#references). The maps hash their keys, not their values.

The others differ in how they rebuild. The immutable collections are created anew by `java.util.CollSer`. `TreeMap` and `TreeSet` read their elements in sorted order and build the tree without comparing them, and `IdentityHashMap` uses identity hash codes.

The collections of the last two items are not safe containers. They call no method of their elements themselves, but each element is rebuilt with its own callbacks, so a `HashSet` inside an `ArrayList` or a `TreeMap` still hashes its elements, as it did on Java 21. Once deserialization has returned, the application calls the methods of the elements as soon as it uses the collection, for example the comparisons of `TreeMap.get` [[14]](#references).

A class that holds one of these collections in a field calls the same methods, because the field is rebuilt with it. These calls were observed with an element that counts its calls, on Java 8, 11, 17, 21 and 25 alike. Each element is complete, including everything it contains, by the time the collection receives it [[7]](#references).

## Instantiable classes

`ObjectInputStream` instantiates the classes that the stream names, if they are on the class path and implement `java.io.Serializable` or `java.io.Externalizable`, unless a filter rejects them [[4]](#references) [[9]](#references). The application does not choose the classes; the stream does. The declared type of the variable that receives the result of `readObject` is checked only after the whole graph has been read, by the cast.

**A serializable class** is instantiated without running its own constructors or those of its serializable superclasses. Only the no-argument constructor of its first superclass that is not serializable runs; the fields are then filled in from the stream, and the `readObject` methods run where the classes define them [[4]](#references).

**An externalizable class** is created with its public no-argument constructor, and its `readExternal` method reads its state.

On Java 21, deserializing a serializable class whose superclass is not serializable ran the constructor of the superclass only, and an externalizable class ran its constructor and then `readExternal`.

## Type validation

Serialization filters were added by JEP 290 [[1]](#references) and extended by JEP 415 [[2]](#references), and are described in the Java SE guide [[5]](#references) and API [[6]](#references). A filter decides about each class and array of a stream, a pattern is the usual way to write one, and a factory chooses the filter of each stream.

### Filters

JEP 290 added the `java.io.ObjectInputFilter` interface (on Java 8, `sun.misc.ObjectInputFilter`). `ObjectInputStream` consults a filter for each class read from the stream, for each array (with its length), for each back-reference, and for each array that a class asks it to check in `readObject` (see [Arrays that a class checks](#arrays-that-a-class-checks)). Each call also reports the current nesting depth, the number of references and the number of bytes read so far.

The filter returns one of three statuses [[6]](#references): `ALLOWED`, `REJECTED` or `UNDECIDED`. Only `REJECTED` stops the deserialization, by making `readObject` throw `java.io.InvalidClassException`. `UNDECIDED` means that the filter takes no decision, and `ObjectInputStream` then reads the object as if it were allowed.

A filter is set for one stream with `ObjectInputStream.setObjectInputFilter`, or for the whole process with the system or security property `jdk.serialFilter` or `ObjectInputFilter.Config.setSerialFilter`, for example:

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

### Patterns

A pattern is a list of elements separated by `;` [[5]](#references). The first element that matches a class, from left to right, allows or rejects it, and a class that no element matches is `UNDECIDED`. The elements take the following forms:

- `java.util.HashSet` allows that class, and `!java.util.HashSet` rejects it
- `java.util.*` matches the classes of a package, and `java.util.**` also those of its subpackages
- `*` matches every class, so a final `!*` rejects every class that no earlier element allows
- `maxdepth=10` and the other limits are described under [Complexity limits](#complexity-limits)

An array matches an element by its element type. The filter does not check strings against the elements.

### Arrays that a class checks

A pattern has to allow the arrays that classes check, too. Some collections ask the filter to check an array in their `readObject`, before they create it (see [Complexity limits](#complexity-limits)), and the filter matches the array by its element type.

`HashSet.readObject` checks an array of `java.util.Map$Entry`, sized for the hash table that it creates next, even when the set is empty. The pattern `java.util.HashSet;!*` thus rejects every `HashSet`, and `java.util.HashSet;java.util.Map$Entry;!*` accepts it.

`ArrayList.readObject` checks an array of `java.lang.Object` as long as the list has elements. The pattern `java.util.ArrayList;!*` accepted an empty `ArrayList` but rejected one that holds an empty `ArrayList`, and adding `java.lang.Object` accepted it.

Without the final `!*`, the filter leaves such an array `UNDECIDED`, and the stream accepts it. These results were the same on Java 11, 17, 21 and 25 ([`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md)).

### Filter factories

JEP 415 (Java 17) added a filter factory, which lets an application choose a filter per context, for example per thread or per entry point, instead of one filter for the whole process. The factory is a function, set with the property `jdk.serialFilterFactory` or `ObjectInputFilter.Config.setSerialFilterFactory`. The JDK calls it for every new `ObjectInputStream` and again when a filter is set on a stream, and the stream uses the filter that it returns.

JEP 415 also added methods to build and combine filters: `ObjectInputFilter.allowFilter`, `rejectFilter`, `merge` and `rejectUndecidedClass`. Java 11 has neither the factory nor these methods, and ignores the property `jdk.serialFilterFactory` without a warning.

## Complexity limits

Patterns can also limit the size of the object graph and of the stream. A pattern set with `jdk.serialFilter` applies the limits to every stream of the process, and they are checked each time the filter is consulted.

- `maxdepth` limits the nesting depth of objects. The root object is at depth 1, and each object read inside another one is one level deeper.
- `maxrefs` limits the number of objects and back-references.
- `maxbytes` limits the number of bytes read from the stream. The check happens as the stream is read, so work triggered by the part of the stream read before the limit is still done.
- `maxarray` limits the length of arrays.

The limits are checked independently, but the cost of a payload depends on how they combine. A graph that is wide and shallow passes a depth limit, and one that is narrow and deep passes a reference limit; see [SerialDOS on Java](../../techniques/serialdos/java/jdk.md#limiting-the-size-of-the-graph) for what the combination does and does not bound.

`maxarray` covers two kinds of arrays. **Arrays in the stream**, such as an `int[]` field of an object, are written as arrays and checked when they are read. **Arrays that a class allocates in `readObject`** are not in the stream. `ArrayList`, for example, writes its size and then its elements one by one, and its `readObject` allocates an `Object[]` of that size.

Such an array is checked only if the class asks the stream to check its length first. It does so through an internal method of the JDK (`checkArray`) that is not part of the public API [[8]](#references). On Java 21, these classes of `java.base` call it: `ArrayDeque`, `ArrayList`, `CopyOnWriteArrayList`, `PriorityBlockingQueue` and `PriorityQueue`. So do `HashMap`, `HashSet`, `Hashtable`, `IdentityHashMap` and `Properties`, and `java.util.CollSer` and `Collections$CopiesList`. Outside `java.base`, `javax.management.openmbean.TabularDataSupport` and `javax.smartcardio.CommandAPDU` call it too.

Classes outside the JDK cannot use that method, so `maxarray` does not cover the arrays that they create. Such a class protects itself by not creating an array of a declared length. Guava up to 24.1 created the array of `AtomicDoubleArray` for the length declared in its serialized form (CVE-2018-10237), and Guava 24.1.1 reads the elements into a builder that grows as they arrive [[10]](#references) [[11]](#references).

With `maxarray=1000` and a heap of 256 MiB on Java 21, an 87-byte stream of an `AtomicDoubleArray` that declares 100 million elements ended in `OutOfMemoryError` with Guava 24.1 and in `EOFException` with 24.1.1 ([`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md)).

## Techniques

- [SerialDOS](../../techniques/serialdos/java/jdk.md) (`java/jdk/serialdos`)

## References

1. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
2. JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
3. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, section 1: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
4. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
5. *Serialization Filtering* (Java SE Core Libraries guide): <https://docs.oracle.com/en/java/javase/21/core/serialization-filtering1.html>
6. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
7. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
8. `java.io.ObjectInputStream` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java>
9. `java.io.Serializable` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/Serializable.html>
10. Guava, *CVE-2018-10237*: <https://github.com/google/guava/wiki/CVE-2018-10237>
11. Guava, `AtomicDoubleArray` source: <https://github.com/google/guava/blob/master/guava/src/com/google/common/util/concurrent/AtomicDoubleArray.java>
12. `java.lang.Object.finalize()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Object.html#finalize()>
13. JEP 421, *Deprecate Finalization for Removal*: <https://openjdk.org/jeps/421>
14. `java.util.TreeMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/TreeMap.html>
