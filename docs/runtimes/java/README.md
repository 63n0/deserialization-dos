---
title: Java
weight: 10
---

Knowledge about the Java runtime and its standard library that deserialization techniques rely on. Serializers are described on their own pages under [Serializers](#serializers).

## Hashing, equality, string conversion and comparison

The hash code of a collection is defined by its contents. For a `java.util.Set`, the contract of `Set.hashCode()` is the sum of the hash codes of its elements; `AbstractSet.hashCode()`, which `HashSet` inherits, implements it by iterating over the elements and calling `hashCode()` on each.

The result is not cached. Every call visits all elements again, and an element that is itself a set visits its own elements in turn. Nothing guards against visiting the same element along different paths, so the cost of one call is the number of paths through the nested collections, not the number of collections. This is what [SerialDOS](../../techniques/serialdos/README.md) exploits.

## Recursion and stack depth

The hash code of nested collections is computed by plain recursion: one `AbstractSet.hashCode` frame per level of nesting. A nesting depth of 100, as in the original SerialDOS payload, does not overflow the default thread stack.

## Collections

`java.util.HashSet` is backed by a `java.util.HashMap` whose keys are the elements of the set. Adding an element puts it into the map, and `HashMap.put` calls `hashCode()` on the key to find its bucket. Rebuilding a set therefore hashes every element once.

## Serializers

- [`jdk`](jdk.md): `java.io.ObjectInputStream`, the serialization built into the JDK.

## References

- `java.util.Set.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
- `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
