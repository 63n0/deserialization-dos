# Arrays and serialization filters

This example reproduces two observations of [jdk (Java)](../../../docs/runtimes/java/jdk.md): which arrays a filter is asked about, under [Type validation](../../../docs/runtimes/java/jdk.md#type-validation), and that `maxarray` does not cover an array that a library allocates itself, under [Complexity limits](../../../docs/runtimes/java/jdk.md#complexity-limits).

## How it works

The `Dockerfile` compiles two programs on a JDK and runs them on a JRE.

[`ArrayChecks`](src/ArrayChecks.java) deserializes an empty `ArrayList`, an `ArrayList` that holds an empty `ArrayList`, and `HashSet`s under several pattern strings. For every class and array that the filter receives, it prints the status that the filter returned.

[`EagerAllocation`](src/EagerAllocation.java) serializes a Guava `AtomicDoubleArray` of one element in memory, changes the length that its serialized form declares, and deserializes it under `maxarray=1000`. The stream still holds one element. Guava 24.1 and 24.1.1 are downloaded from Maven Central with a checksum: 24.1 creates the array for the declared length (CVE-2018-10237), and 24.1.1 does not.

## Running it

Build the image, then run the two programs. `EagerAllocation` takes the declared length, and the class path selects the Guava version:

```bash
docker build -t dsdos-example-filter-arrays examples/java/filter-arrays
docker run --rm --network none --cpus 1 -m 1g dsdos-example-filter-arrays
docker run --rm --network none --cpus 1 -m 1g dsdos-example-filter-arrays -cp /opt/app:/opt/guava/guava-24.1.jar EagerAllocation 100000000
docker run --rm --network none --cpus 1 -m 1g dsdos-example-filter-arrays -cp /opt/app:/opt/guava/guava-24.1.1.jar EagerAllocation 100000000
```

The image runs Java with a heap of 256 MiB. To run `ArrayChecks` on another Java version, compile it with `--release 11` and run it on that version's JRE.

## Results

The results below are from OpenJDK 21.0.13 (Temurin). `ArrayChecks` gave the same results on Java 11, 17 and 25:

| Stream | Pattern string | Outcome |
|---|---|---|
| empty `ArrayList` | `java.util.ArrayList;!*` | accepted |
| `ArrayList` holding an empty `ArrayList` | `java.util.ArrayList;!*` | rejected at `Object[]` |
| `ArrayList` holding an empty `ArrayList` | `java.util.ArrayList;java.lang.Object;!*` | accepted |
| `ArrayList` holding an empty `ArrayList` | `java.util.ArrayList` | accepted, `Object[]` undecided |
| empty `HashSet` | `java.util.HashSet;!*` | rejected at `Map$Entry[]` |
| empty `HashSet` | `java.util.HashSet;java.util.Map$Entry;!*` | accepted |

`EagerAllocation` used an 87-byte stream in every run. With a declared length of 100 million, Guava 24.1 ended in `OutOfMemoryError` and Guava 24.1.1 in `EOFException`. With 10 million, both ended in `EOFException`.
