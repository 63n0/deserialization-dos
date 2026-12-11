---
title: jdk (Java)
---

The serialization built into the JDK: `java.io.ObjectOutputStream` writes object graphs and `java.io.ObjectInputStream` reads them back.

## How deserialization works

The stream describes the classes of the objects it contains, and `ObjectInputStream.readObject` creates instances of those classes and fills in their fields. An object that occurs more than once in the graph is written once; later occurrences are back-references to it, so shared references survive a round trip.

Java serialization is used directly by applications and underneath platform features such as RMI, JMX and JMS, which makes these protocols entry points as well (Dietrich et al., section 1).

## Callbacks during reconstruction

A class can define a private `readObject(ObjectInputStream)` method, which `ObjectInputStream` invokes to read the object's state. Many collections of the standard library use it to rebuild their internal structure from their elements instead of reading that structure from the stream.

`java.util.HashSet.readObject` reads the capacity, load factor and number of elements, asks the stream to validate an array of `java.util.Map$Entry` sized for that number of elements (see [Type validation](#type-validation)), creates an empty `HashMap`, and then reads the elements one by one, putting each into the map. Putting an element calls its `hashCode()`. The elements are complete at that point: each one has already been read, including its own elements.

## Instantiable classes

Any serializable class on the class path that is named in the stream can be instantiated, unless a filter rejects it. The application does not choose the classes; the stream does.

## Type validation

JEP 290 added serialization filters: the `java.io.ObjectInputFilter` API, and on Java 8 the same filtering through the `jdk.serialFilter` property. A filter is consulted for each class read from the stream, for arrays (with their length), and for back-references, together with the current nesting depth, the number of references and the number of bytes read so far. It can accept, reject or leave the decision open; a rejection makes `readObject` throw `java.io.InvalidClassException`.

A process-wide filter can be set as a pattern in the system property `jdk.serialFilter`, for example:

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

Patterns are separated by `;`. A class name accepts that class, a name prefixed with `!` rejects it, and `!*` rejects everything not accepted earlier in the pattern. For an array, the pattern is matched against its element type. A pattern that admits `java.util.HashSet` must therefore also admit `java.util.Map$Entry`, which `HashSet.readObject` validates as an array. Strings are not checked against class patterns.

## Complexity limits

The same pattern syntax sets limits, which apply to the whole stream:

- `maxdepth` limits the nesting depth of objects. The root object is at depth 1, and each object read inside another one is one level deeper.
- `maxrefs` limits the number of objects and back-references.
- `maxbytes` limits the number of bytes read from the stream. The check happens as the stream is read, so work triggered by the part of the stream read before the limit is still done.
- `maxarray` limits the length of arrays.

For example, `-Djdk.serialFilter=maxdepth=20;maxrefs=1000` rejects any stream that nests deeper than 20 levels or holds more than 1000 references.

## Techniques

- [SerialDOS](../../techniques/serialdos/java.md) (`java/jdk/serialdos`)

## References

- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
- `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
