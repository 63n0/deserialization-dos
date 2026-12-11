---
title: <Technique name> on <Runtime>
---

<!--
Template for docs/techniques/<technique>/<runtime>.md.
How the technique is realized on one runtime. Create this file only where the technique works;
where it does not, explain why under Applicability in the technique's README.md.
-->

## Realization

<!--
Which classes meet the requirements and how the payload is built.
Differences between serializers on this runtime (e.g. jdk vs kryo).
Mention versions only where behavior differs, next to that behavior.
Link to the runtime and serializer documents, e.g. [jdk](../../runtimes/java/jdk.md).
-->

## Reproduction

<!--
Keep it short: the dsdos commands and the lab to use.

    ./dsdos <runtime> generate <runtime>/<serializer>/<technique> --param ... --out payload.bin
    ./dsdos <runtime> test <runtime>/<serializer>/<technique> --param ...

Lab: [<lab>](../../../labs/<runtime>/<lab>/README.md)
-->

## Impact

<!-- Impact on this runtime. -->

### Observed results

<!-- Results of `test` for a range of parameters, and the environment they were observed in. -->

## Mitigation

<!--
Countermeasures specific to this runtime and its serializers (filters, configuration, alternative APIs).
For each: what it stops, what it does not stop, and when it breaks.
-->

## References

<!-- Public sources only, as a numbered list. Cite them in the text as [[1]](#references). -->
