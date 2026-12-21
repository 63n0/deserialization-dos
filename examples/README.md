# Examples

Small, self-contained programs that reproduce a measurement or a mitigation described in [`docs/`](../docs/README.md), so that a reader can run it instead of trusting the numbers.

## Conventions

- **Layout.** Each example lives in `examples/<runtime>/<example>/`, with a `README.md`, its sources, and a `Dockerfile` that builds and runs it.
- **Local and bounded.** An example builds its payload in memory or with [dsdos](../tools/README.md), never reads one from the network and never sends one anywhere. Run it with `--network none` and with CPU and memory limits.
- **No generated output in Git.** Commit the sources, not payloads, woven classes, or other build output. Downloads in a `Dockerfile` are pinned to a version and a checksum.
- **Linked to the documents.** Each example's `README.md` names the document and section it reproduces, and that section links back.

## Examples

- [`java/aspectj-timeout`](java/aspectj-timeout/README.md): stopping SerialDOS with a timeout by weaving an interruption check into `java.util` ([SerialDOS on Java, Limiting the time](../docs/techniques/serialdos/java/README.md#limiting-the-time))
- [`java/filter-depth`](java/filter-depth/README.md): how deep a serialization filter counts the payloads of Turtles all the way down, and a payload that `maxdepth=2` doesn't stop ([Turtles all the way down on Java with jdk, Limiting the size of the graph](../docs/techniques/turtles/java/jdk.md#limiting-the-size-of-the-graph))
- [`java/filter-arrays`](java/filter-arrays/README.md): which arrays a serialization filter checks, and an array that `maxarray` doesn't cover ([jdk (Java)](../docs/runtimes/java/jdk.md#type-validation))
- [`java/pre-allocation`](java/pre-allocation/README.md): readers that keep the storage of a declared length while they wait, and classes that grow their storage or are written through a proxy so that `maxarray` checks it ([Pre-Allocation on Java](../docs/techniques/pre-allocation/java/README.md#readers-that-wait-for-the-elements))
- [`java/stack-overflow-handling`](java/stack-overflow-handling/README.md): which handlers around `readObject` the `StackOverflowError` of Turtles all the way down passes, and what catching it costs ([Turtles all the way down on Java, Handling the error at the stack limit](../docs/techniques/turtles/java/README.md#handling-the-error-at-the-stack-limit))
