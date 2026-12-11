---
title: Deserialization DoS
---

> **AI usage:** This documentation is written with AI assistance. Please report anything wrong through an [issue](https://github.com/63n0/Deserialization-DoS/issues).

Denial of service through deserialization: CPU, memory and stack exhaustion that happens while native serialization mechanisms and object-graph serialization libraries reconstruct untrusted input.

The documentation is under construction.

## How it is organized

- [Techniques](techniques/README.md) are the main axis. Each technique is described independently of any runtime, with its requirements, the runtimes and serializers where it works, and the reasons it does not work elsewhere.
- [Runtimes](runtimes/README.md) describe what the techniques rely on: knowledge about each runtime, and about each serializer on it.

A technique on a particular runtime and serializer is identified as `<runtime>/<serializer>/<technique>`, for example `java/jdk/nested-hash-collection`. The [tools](../tools/SPEC.md) and [labs](../labs/README.md) use the same identifiers.

## License

This documentation is licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
