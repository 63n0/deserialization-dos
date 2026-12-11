---
title: <Technique name>
---

<!--
Template for docs/techniques/<technique>/README.md.
The technique independently of any runtime. Write prose; avoid tables.
Everything stated here must be verified and backed by public references.
-->

## Summary

<!-- One or two sentences: what the input looks like and which resource it exhausts. -->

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
One paragraph per runtime and serializer pair.
- Where it works: say so and link to the realization, e.g. [Java](java.md).
- Where it does not: explain which requirement is not met.
This is the only place that states applicability; runtime documents link here.
-->

## Impact

<!-- Which resources are consumed, and how the cost scales with the parameters. -->

## Detection

<!-- How a tester recognizes an affected entry point, and what a developer looks for in code and configuration. -->

## Mitigation

<!--
Discuss each countermeasure: what it stops, what it does not stop, and when it breaks.
Do not label countermeasures simply "effective" or "ineffective".
-->

## References

<!-- Public sources only. -->
