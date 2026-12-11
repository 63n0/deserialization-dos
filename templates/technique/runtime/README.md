---
title: <Technique name> on <Runtime>
linkTitle: <Runtime>
---

<!--
Template for docs/techniques/<technique>/<runtime>/README.md.
What the realization owes to the runtime alone, whatever the serializer. Create this directory only
where the technique works on the runtime; where it doesn't, explain why under Applicability in the
technique's README.md.
-->

This page covers what <technique> on <Runtime> owes to the runtime alone. The serializer pages cover the rest:

- [`<serializer>`](<serializer>.md) (`<runtime>/<serializer>/<technique>`)

## Realization

<!--
How the requirements are met by the runtime: the classes that serve the technique because of the
runtime's contracts (link to ../../../runtimes/<runtime>/README.md), and how the object graph is built.
Mention versions only where behavior differs, next to that behavior.
-->

## Mitigation

<!--
The technique's measures that concern the runtime's classes or the stopping of a computation, under
the technique's subsection names and in the same order. For each: what it stops, what it doesn't
stop, and when it breaks. After them, name the other measures in one shared subsection, one paragraph
each, led by the bold name and linked to each serializer page that discusses them.
-->

## References

<!-- Public sources only, as a numbered list. Cite them in the text as [[1]](#references). -->
