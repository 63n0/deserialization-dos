# Java tool

Payload generator for Java, following [`tools/SPEC.md`](../SPEC.md). It is written in Java, compiled for Java 8, and has no dependencies.

## Techniques

| Identifier | Document |
|---|---|
| `java/jdk/serialdos` | [SerialDOS on Java](../../docs/techniques/serialdos/java.md) |

## Build

```bash
docker build -t dsdos-java tools/java
```

`./dsdos java ...` builds this image on first use.

`JDK_VERSION` selects the JDK the image runs on, and therefore the JDK that `test` deserializes with. It defaults to 21; any version with an `eclipse-temurin:<version>-jre` image works.

```bash
docker build -t dsdos-java:jdk8 --build-arg JDK_VERSION=8 tools/java
DSDOS_IMAGE=dsdos-java:jdk8 ./dsdos java test java/jdk/serialdos --param depth=26
```

## Parameters

`./dsdos java describe java/jdk/serialdos` lists the parameters, their ranges and the classes available for `node` and `trampoline`. The choices let a payload be shaped to what a filter admits:

```bash
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
```

`cycle=self` wraps the graph in a collection that contains itself, which multiplies the cost until the stack overflows (see [Amplification with a cycle](../../docs/techniques/serialdos/README.md#amplification-with-a-cycle)).

The graph is built from the root down through the public methods of the collections, so building it never computes the exponential hash codes. With `cycle=self`, the collection that contains itself receives the first level and then itself, so that it iterates the graph first when it is a list or a `LinkedHashSet`.

`marker` chooses which nodes carry a string that makes them unequal to their siblings (`"1"`, `"2"`, ... in every node but the first of a level). A set or a map keeps one of several equal elements, and the nodes of a level are equal while they are being built. `all` (the default) adds the strings to every level; `needed` adds them only where the parent is a set or a map, which removes them below list nodes and reduces the number of objects a filter counts. See [Building the payload](../../docs/techniques/serialdos/java.md#building-the-payload).

## Running the image directly

```bash
docker run --rm --network none --user "$(id -u):$(id -g)" -v "$PWD:/work" \
  dsdos-java generate java/jdk/serialdos --out serialdos.bin

docker run --rm --network none --memory 2g --cpus 2 \
  dsdos-java test java/jdk/serialdos --param depth=26
```

## Notes on `test`

- Deserialization runs in a child JVM with `ObjectInputStream.readObject`.
- `--memory` is the child's maximum heap (`-Xmx`). Exceeding it shows up as `exception` with `java.lang.OutOfMemoryError`. The JVM itself needs memory beyond the heap, so a container limit should leave room for it.
- `--timeout` kills the child JVM; the result is `timeout`.
- `peak_memory_bytes` is the peak resident set size (`VmHWM`) of the child JVM, sampled every 50 ms.
- `elapsed_ms` is measured inside the child around `readObject` when the child reports a result, and from the start of the child otherwise (`timeout`).
- Serialization filters can be applied to the child through `JAVA_TOOL_OPTIONS`, which the child inherits:

  ```bash
  docker run --rm --network none -e 'JAVA_TOOL_OPTIONS=-Djdk.serialFilter=maxdepth=20' \
    dsdos-java test java/jdk/serialdos --param depth=26
  ```

## Layout

- `src/dsdos/Main.java`: command line (`list`, `describe`, `generate`, `test`)
- `src/dsdos/Child.java`: deserializes one payload in the child JVM and reports the outcome
- `src/dsdos/Techniques.java`: the list of techniques; one class per technique (e.g. `SerialDos.java`)
