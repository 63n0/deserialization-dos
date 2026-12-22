---
title: jdk (Java)
linkTitle: jdk
---

`jdk` is the serialization built into the JDK: `java.io.ObjectOutputStream` writes object graphs and `java.io.ObjectInputStream` reads them back [[4]](#references).

## How deserialization works

A stream starts with the bytes `AC ED 00 05` (`STREAM_MAGIC` and `STREAM_VERSION`), which is `rO0AB` in Base64 [[4]](#references). The stream describes the classes of the objects it contains, and `ObjectInputStream.readObject` creates instances of those classes and fills in their fields.

An object that occurs more than once in the graph is written once; later occurrences are back-references to it. Shared references and cycles thus survive a round trip, and the stream grows with the number of objects and references, not with the number of paths through the graph.

Objects are read depth first. When an object's fields or contents include other objects, those are read completely before the reading of the enclosing object continues.

Applications use Java serialization directly, and platform features such as Remote Method Invocation (RMI), Java Management Extensions (JMX), and Java Message Service (JMS) use it internally, which makes these protocols entry points as well [[3]](#references).

## Methods run on deserialized objects

Deserialization runs code of the classes that it rebuilds. The subsections below cover the methods that read an object's state, the methods that replace an object, the methods that run after deserialization, and the standard collections, which call methods of their elements from these methods.

### Reading the state

A class can define methods that `ObjectInputStream` calls to read its state [[4]](#references):

- `readObject(ObjectInputStream)` reads the state of a serializable class.
- `readExternal(ObjectInput)` reads the state of an externalizable class.
- `validateObject()` of an `ObjectInputValidation` registered with `ObjectInputStream.registerValidation` runs once the whole graph has been read.

The objects inside an object are read, with their own methods, while the enclosing `readObject` reads its fields. They are complete before it returns.

### Replacing the object

`readResolve()` returns the object that takes the place of the one that was read. `ObjectInputStream` calls it after that object's state has been read, and the replacement is what the enclosing object and the caller receive [[4]](#references).

`writeReplace()` is its counterpart on the writing side: it returns the object that `ObjectOutputStream` writes in place of this one [[4]](#references). The immutable collections of Java 9 and later use the pair. Their `writeReplace` writes them as `java.util.CollSer`, whose `readResolve` creates them anew from their elements.

### Methods run after deserialization

`finalize()` runs on every deserialized object whose class overrides it, not during deserialization but when the garbage collector finds the object unreachable [[12]](#references). This includes objects that deserialization created before it failed, so an exception doesn't keep their `finalize()` from running. Finalization is deprecated, and the option `--finalization=disabled`, available from Java 18, turns it off [[13]](#references).

### Collections

Many collections of the standard library rebuild their internal structure from their elements instead of reading that structure from the stream, and so call methods of the elements while the stream is still being read. The table below lists which method of their elements, or of their keys for a map, they call.

| Collections | Method called during deserialization |
|---|---|
| `HashSet`, `LinkedHashSet`, `ConcurrentHashMap$KeySetView` | `hashCode()` |
| `HashMap`, `LinkedHashMap`, `Hashtable`, `Properties`, `ConcurrentHashMap` | `hashCode()` |
| `ImmutableCollections$SetN`, `ImmutableCollections$MapN` | `hashCode()` |
| `CopyOnWriteArraySet`, `ImmutableCollections$Set12` with two elements | `equals()` |
| `PriorityQueue`, `PriorityBlockingQueue`, `ConcurrentSkipListSet` | `compareTo()` or the comparator |
| `TreeMap`, `TreeSet` | None\* |
| `IdentityHashMap`, `Collections$SingletonSet` | None |
| `ArrayList`, `LinkedList`, `Vector`, `ArrayDeque` | None |

\* `TreeMap` and `TreeSet` order their entries by comparing their keys, but their deserialization assumes that the stream is already sorted and builds the tree without comparing [[14]](#references). Comparisons run only when the application operates on them as a map or a set after deserialization.

The hash-based collections call `hashCode()` because they rebuild their hash table, and `equals()` when two elements have the same hash code. `HashSet.readObject`, for example, creates an empty `HashMap` (or `LinkedHashMap` for a `LinkedHashSet`) and reads the elements one by one, putting each into the map [[7]](#references).

A class that holds one of these collections in a field causes the same calls, because the field is rebuilt with it. Each element is complete, including everything it contains, by the time the collection receives it [[7]](#references).

## Deserializable classes

`ObjectInputStream` instantiates the classes that the stream names, if they are on the class path and implement `java.io.Serializable` or `java.io.Externalizable`, unless a filter rejects them [[4]](#references) [[9]](#references). The application doesn't choose the classes; the stream does. The declared type of the variable that receives the result of `readObject` is checked only after the whole graph has been read, by the cast.

**A serializable class** is instantiated without running its own constructors or those of its serializable superclasses. Only the no-argument constructor of its first superclass that isn't serializable runs; the fields are then filled in from the stream, and the `readObject` methods run where the classes define them [[4]](#references).

**An externalizable class** is created with its public no-argument constructor, and its `readExternal` method reads its state.

## Type validation

Serialization filters were added by JDK Enhancement Proposal (JEP) 290 [[1]](#references) and extended by JEP 415 [[2]](#references), and are described in the Java SE guide [[5]](#references) and API [[6]](#references). A filter decides whether to accept each class and array of a stream, a pattern string is the usual way to write one, and a factory chooses the filter of each stream. The last subsection covers which filters apply by default and how to combine them.

### Filters

JEP 290 added the `java.io.ObjectInputFilter` interface (on Java 8, `sun.misc.ObjectInputFilter`). `ObjectInputStream` consults a filter for each class read from the stream, for each array (with its length), for each back-reference, and for each array that a class creates during deserialization and asks it to check (see [Arrays that classes create](#arrays-that-classes-create)). Each call also reports the current nesting depth, the number of references, and the number of bytes read so far.

The filter returns one of three statuses [[6]](#references): `ALLOWED`, `REJECTED`, or `UNDECIDED`. Only `REJECTED` stops the deserialization, by making `readObject` throw `java.io.InvalidClassException`. `UNDECIDED` means that the filter makes no decision, and `ObjectInputStream` then reads the object as if it were allowed.

A stream-specific filter is set with `ObjectInputStream.setObjectInputFilter`, and the JVM-wide filter with the system or security property `jdk.serialFilter` or `ObjectInputFilter.Config.setSerialFilter`, for example:

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

### Patterns

A pattern string is a list of patterns separated by `;` [[5]](#references) [[6]](#references). The first pattern that matches a class, from left to right, allows or rejects it, and a class that no pattern matches is `UNDECIDED`. The patterns take the following forms:

- `java.util.HashSet` allows that class, and `!java.util.HashSet` rejects it.
- `java.util.*` matches the classes of a package, and `java.util.**` also those of its subpackages.
- `*` matches every class, so a final `!*` rejects every class that no earlier pattern allows.
- `maxdepth=10` and the other limits are described under [Complexity limits](#complexity-limits).

An array matches a pattern by its element type. The filter doesn't check strings against the patterns.

### Arrays that classes create

Some collections ask the filter to check an array in their `readObject`, before they create it (see [Complexity limits](#complexity-limits)). The filter matches this array by its element type too, so a pattern string has to allow that type as well.

`HashSet.readObject` checks an array of `java.util.Map$Entry`, sized for the hash table that it creates next, even when the set is empty. The pattern string `java.util.HashSet;!*` thus rejects every `HashSet`, and `java.util.HashSet;java.util.Map$Entry;!*` accepts it.

`ArrayList.readObject` checks an array of `java.lang.Object` when the list has elements. The pattern string `java.util.ArrayList;!*` thus accepts an empty `ArrayList` but rejects one that holds another `ArrayList`, and adding `java.lang.Object` accepts it.

Without the final `!*`, the filter leaves such an array `UNDECIDED`, and the stream accepts it. [`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md) reproduces these cases.

### Filter factories

JEP 415 (Java 17) added a filter factory, which lets an application choose a filter per context, for example per thread or per entry point, instead of a single JVM-wide filter. The factory is a function, set with the property `jdk.serialFilterFactory` or `ObjectInputFilter.Config.setSerialFilterFactory`. The JDK calls it for every new `ObjectInputStream` and again when a filter is set on a stream, and the stream uses the filter that it returns.

JEP 415 also added methods to build and combine filters: `ObjectInputFilter.allowFilter`, `rejectFilter`, `merge`, and `rejectUndecidedClass`. Java 11 has neither the factory nor these methods, and ignores the property `jdk.serialFilterFactory` without a warning.

### Configuring filters

No filter is set by default. Unless `jdk.serialFilter` or `ObjectInputFilter.Config.setSerialFilter` sets one, `ObjectInputStream` accepts every serializable class on the class path, without limits [[6]](#references).

A pattern string that rejects what it doesn't name ends with `!*`. Without it, the pattern string rejects only the classes it names and leaves the rest `UNDECIDED`, which the stream accepts, so every class that the pattern string doesn't foresee passes.

A stream-specific filter replaces the JVM-wide filter for that stream. `setObjectInputFilter` takes the filter that the factory returns, and the default factory returns the filter that was set, so `jdk.serialFilter` no longer applies [[6]](#references) [[15]](#references). To keep the JVM-wide filter, combine the two, for example with `ObjectInputFilter.merge` or with a filter factory, both available from Java 17.

The JDK sets filters of its own for two RMI endpoints. The RMI registry and the distributed garbage collector accept only the classes and sizes that they need, and the properties `sun.rmi.registry.registryFilter` and `sun.rmi.transport.dgcFilter` change them [[1]](#references) [[16]](#references). The arguments of an application's own remote methods are checked only by the JVM-wide filter, unless the object is exported with a filter of its own, which `UnicastRemoteObject.exportObject` accepts [[17]](#references).

## Complexity limits

Pattern strings can also limit the size of the object graph and of the stream. A pattern string set with `jdk.serialFilter` applies the limits to every stream in the JVM, and they are checked each time the filter is consulted. The subsections below cover the four limits and which arrays `maxarray` covers.

### Kinds of limits

A pattern string can set four limits:

- `maxdepth` limits the nesting depth of objects. The root object is at depth 1, and each object read inside another one is one level deeper.
- `maxrefs` limits the number of internal references, that is, of objects and back-references.
- `maxbytes` limits the number of bytes read from the stream. The check happens as the stream is read, so work triggered by the part of the stream read before the limit is still done.
- `maxarray` limits the length of arrays.

The limits are checked independently, but the cost of a payload depends on how they combine. A graph that is wide and shallow passes a depth limit, and one that is narrow and deep passes a reference limit; see [SerialDOS on Java](../../techniques/serialdos/java/jdk.md#limiting-the-size-of-the-graph) for what the combination does and doesn't bound.

### Array lengths

`maxarray` covers two kinds of arrays. **Arrays in the stream**, such as the value of an `int[]` field, are written as arrays and checked when they are read. **Arrays that a class allocates in `readObject`** aren't in the stream. `ArrayList`, for example, writes its size and then its elements one by one, and its `readObject` allocates an `Object[]` of that size.

Such an array is checked only if the class asks the stream to check its length before creating it. It does so through an internal method of the JDK (`checkArray`) that isn't part of the public API [[8]](#references). In Java 21, the following classes call it:

```text
java.util.ArrayDeque
java.util.ArrayList
java.util.CollSer
java.util.Collections$CopiesList
java.util.HashMap
java.util.HashSet
java.util.Hashtable
java.util.IdentityHashMap
java.util.PriorityQueue
java.util.Properties
java.util.concurrent.CopyOnWriteArrayList
java.util.concurrent.PriorityBlockingQueue
javax.management.openmbean.TabularDataSupport
```

Classes outside the JDK can't use that method, so `maxarray` doesn't cover the arrays that they create, and a stream that declares a large length makes them reserve that much memory. Such a class protects itself by not creating an array of a declared length. Guava up to 24.1 created the array of `AtomicDoubleArray` for the length declared in its serialized form (CVE-2018-10237), and Guava 24.1.1 reads the elements into a builder that grows as they arrive [[10]](#references) [[11]](#references). In a test with Guava 24.1, an 87-byte stream that declared 100 million elements exhausted a 256 MiB heap despite `maxarray=1000`, as [`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md) reproduces.

## Techniques

The table below lists the techniques of this repository and whether they apply to `jdk`. The Applicability section of each technique explains why, and the notes say briefly why a technique doesn't apply.

| Technique | Applies | Notes |
|---|---|---|
| [SerialDOS](../../techniques/serialdos/java/jdk.md) (`java/jdk/serialdos`) | Yes | - |
| [Turtles all the way down](../../techniques/turtles/java/jdk.md) (`java/jdk/turtles`) | Yes | - |
| [Pre-Allocation](../../techniques/pre-allocation/java/jdk.md) (`java/jdk/pre-allocation`) | Yes | - |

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
14. `java.util.TreeMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/TreeMap.java>
15. `java.io.ObjectInputStream.setObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputStream.html#setObjectInputFilter(java.io.ObjectInputFilter)>
16. `java.security` configuration file (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/conf/security/java.security>
17. `java.rmi.server.UnicastRemoteObject` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.rmi/java/rmi/server/UnicastRemoteObject.html>
