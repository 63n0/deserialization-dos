---
title: <Technique name>
---

<!--
Template for docs/techniques/<technique>/README.md.
The technique independently of any runtime. Write prose; avoid tables.
Everything stated here must be verified and backed by public references.
-->

## Summary

<!-- The first sentence defines the technique: what the input makes the deserializer do, narrowly enough to tell it from related techniques. Then which resource it exhausts. State sizes and timings only for a named runtime. -->

## Mechanism

<!--
The principle, independent of any runtime: why the cost grows, and how fast relative to the payload size.
Draw the object graph as an SVG diagram where it helps (see AGENTS.md). Explain how the parameters (depth, width, ...) trade against each other.
-->

## Requirements

<!--
What must hold for the technique to work.
- From classes: for example, a method invoked during deserialization that recurses into its contents.
- From the serializer: for example, support for shared references.
Link to the runtime and serializer documents that describe these properties.
-->

## Applicability

<!--
A bulleted list with one item per runtime and serializer pair.
- Where it works: say so and link to the realization, e.g. [Java with jdk](java/jdk.md).
- Where it does not: explain which requirement is not met.
This is the only place that states applicability; runtime documents link here.
-->

## Impact

<!-- Which resources are consumed, and how the cost scales with the parameters. -->

## Detection

<!-- How a tester recognizes an affected entry point, and what a developer looks for in code and configuration. -->

## Mitigation

<!--
Discuss each countermeasure in a subsection: first what it does and what it stops, then what it does not stop and when it breaks.
Do not label countermeasures simply "effective" or "ineffective".
-->

## References

<!-- Public sources only, as a numbered list. Cite them in the text as [[1]](#references). -->
