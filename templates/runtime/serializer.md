---
title: <Serializer> (<Runtime>)
---

<!--
Template for docs/runtimes/<runtime>/<serializer>.md.
Knowledge about one serializer. Runtime-level behavior belongs in README.md of the runtime.
-->

## How deserialization works

<!-- The format and the reconstruction process, and where deserialization is typically reachable (entry points). -->

## Callbacks during reconstruction

<!-- Methods and processing invoked while rebuilding objects, e.g. collections calling hashCode on their elements. -->

## Instantiable classes

<!-- Which classes the serializer can create, and what decides it (registration, annotations, type information in the payload). -->

## Type validation

<!-- The mechanisms for restricting types and how to configure them. -->

## Complexity limits

<!-- Limits on depth, references, array length, bytes, etc., and how to configure them. -->

## Techniques

<!--
Links to the techniques that apply, e.g. [Nested hash collection](../../techniques/nested-hash-collection/README.md).
For techniques that do not apply, link to the Applicability section of the technique instead of restating the reason.
-->

## References

<!-- Public sources only. -->
