---
title: <Technique name> on <Runtime> with <serializer>
linkTitle: <serializer>
---

<!--
Template for docs/techniques/<technique>/<runtime>/<serializer>.md.
How the technique is realized with one serializer. What depends on the runtime alone belongs in
README.md next to this file. Create this file only where the technique works; where it doesn't,
explain why under Applicability in the technique's README.md.
-->

Identifier: `<runtime>/<serializer>/<technique>`

## Realization

<!--
Which classes the serializer calls back during reconstruction and how the payload is written.
Link to the runtime level (README.md) for the classes and the graph.
Mention versions only where behavior differs, next to that behavior.
Link to the serializer document, e.g. [jdk](../../../runtimes/java/jdk.md).
-->

## Reproduction

<!--
Keep it short: the dsdos commands and the lab to use. This is the only section that names
dsdos parameters; map each to the concept the sections above explain.

    ./dsdos <runtime> generate <runtime>/<serializer>/<technique> --param ... --out payload.bin
    ./dsdos <runtime> test <runtime>/<serializer>/<technique> --param ...

Lab: [<lab>](../../../../labs/<runtime>/<lab>/README.md)
-->

## Impact

<!-- Impact on this runtime. -->

### Observed results

<!-- Results of `test` for a range of graphs, and the environment they were observed in. Describe
the graph that was measured (classes, width, depth), not the command line that produced it. -->

## Mitigation

This section details the measures that concern the serializer `<serializer>`.

Besides [not deserializing untrusted data](../README.md#not-deserializing-untrusted-data), the measures for `<serializer>` are as follows:

| Measure of the technique | Where it applies | With `<serializer>` |
|---|---|---|
| <measure> | serializer / application classes / application / runtime | <what it does here> |

<!--
Start with the sentence above, then the sentence that introduces the table. Japanese:
この節では、手法の対策のうち、シリアライザ `<serializer>` に関わるものを詳しく述べます。
"Where it applies" (対策する箇所) is one of: serializer (シリアライザ), application classes
(アプリケーションのクラス), application (アプリケーション), runtime (処理系). One row per measure
of the technique, in the technique's order.

Then the technique's measures that concern this serializer (filters, configuration, alternative APIs),
under the technique's subsection names and in the same order. For each: what it stops, what it
doesn't stop, and when it breaks. After them, name the measures discussed on the runtime
level in one shared subsection, one paragraph each, led by the bold name linked to README.md.
-->

## References

<!-- Public sources only, as a numbered list. Cite them in the text as [[1]](#references). -->
