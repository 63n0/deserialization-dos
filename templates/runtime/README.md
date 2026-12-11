---
title: <Runtime>
---

<!--
Template for docs/runtimes/<runtime>/README.md.
Knowledge about the runtime itself. Nothing about any particular serializer goes here.
Start from principles (what the language and its standard library guarantee or do),
then the concrete classes that matter. Use a diagram where it is clearer than prose.
-->

## Object model

<!--
How objects, references, and identity work; whether object graphs can share nodes and contain cycles;
how a graph with shared nodes differs in size from the tree it unfolds into.
-->

## Hashing and equality

<!--
The contract between hashing and equality, which classes compute them from their contents (and so recurse),
which cache the result, and what a hash table does on collisions.
-->

## String conversion and comparison

<!-- Which standard classes recurse into their contents when converted to text or compared, and how they guard cycles. -->

## Memory allocation

<!--
How arrays, strings, and objects are allocated; which allocations are sized up front from a number;
what happens when the heap or a size limit is exhausted, and whether the process survives it.
-->

## Recursion and stack depth

<!-- Stack size, how deep recursion fails, how that failure surfaces, and whether the program can continue. -->

## Stopping a computation

<!--
Whether a running computation can be stopped from outside (thread cancellation, interruption, timeouts),
and what a computation must do to be stoppable.
-->

## Collections

<!--
Which methods of their elements the standard collections call in ordinary use: when an element is added,
when one is looked up and when a collection is built from another. Serializers rebuild collections through
these operations, so their pages refer here; how a particular serializer rebuilds them belongs on its page.
-->

## Serializers

<!-- Links to the serializer documents for this runtime, e.g. [jdk](jdk.md). -->

## References

<!-- Public sources only, as a numbered list. Cite them in the text as [[1]](#references). -->
