---
title: <Serializer> (<Runtime>)
linkTitle: <Serializer>
---

<!--
Template for docs/runtimes/<runtime>/<serializer>.md.
Knowledge about one serializer. Runtime-level behavior belongs in README.md of the runtime.
-->

## How deserialization works

<!-- The format and the reconstruction process, and where deserialization is typically reachable (entry points). -->

## Methods run on deserialized objects

<!--
The code of the rebuilt classes that deserialization runs, grouped by what it does, for example:
reading the state, replacing the object, methods run after deserialization (finalizers, destructors),
and the standard classes, such as collections, that call methods of their elements from these methods.
-->

## Deserializable classes

<!-- Which classes the serializer can create, and what decides it (registration, annotations, type information in the payload). -->

## Type validation

<!-- The mechanisms for restricting types, how to configure them, and how they evolved where it matters (e.g. newer APIs). -->

## Complexity limits

<!--
Limits on depth, references, array length, bytes, etc., and how to configure them.
Which allocations and structures each limit covers and which it doesn't (e.g. classes that allocate on their own),
and how the limits interact.
-->

## Techniques

<!--
A table of the techniques with the columns Technique, Applies, and Notes.
Link the technique to its realization where it applies. Write "-" in the notes where it applies;
where it doesn't, say briefly which requirement isn't met. The Applicability section of the technique explains in full.
-->

## References

<!-- Public sources only, as a numbered list. Cite them in the text as [[1]](#references). -->
