# Filter depth of Turtles all the way down

This example reproduces the result under [Limiting the size of the graph](../../../docs/techniques/turtles/java/jdk.md#limiting-the-size-of-the-graph) in [Turtles all the way down on Java with jdk](../../../docs/techniques/turtles/java/jdk.md). It shows how deep a serialization filter counts two payloads that are only a cycle, and that one of them isn't stopped by `maxdepth=2`.

## How it works

The `Dockerfile` compiles [`FilterDepth`](src/FilterDepth.java) for Java 11 and runs it on a JRE. The program builds four streams in memory:

- A `HashSet` that holds itself. It's written with `ObjectOutputStream` after `set.add(set)`.
- The same stream, changed to declare two elements and to list the back-reference to the set twice. `HashSet.writeObject` writes the number of elements in a block of data before the elements, so the program changes that number and repeats the 5 bytes of the back-reference.
- An `ArrayList` that holds itself, under a `HashSet`: the shape of the payload in the paper by Dietrich et al.
- A `HashMap` from a string to an `ArrayList` of three integers, as ordinary data.

It deserializes each stream three times: under a filter that only records the deepest depth that it's asked about, then under `maxdepth=1`, `maxdepth=2`, and `maxdepth=3`.

## Running it

Build the image and run it. The build argument `JDK_VERSION` selects the JRE:

```bash
docker build -t dsdos-example-filter-depth examples/java/filter-depth
docker run --rm --network none --cpus 1 -m 1g dsdos-example-filter-depth
```

The image runs Java with a heap of 256 MiB and the default stack size.

## Results

The results below are from OpenJDK 21.0.13:

| Stream | Size | Deepest depth | `maxdepth=1` | `maxdepth=2` | `maxdepth=3` |
|---|---|---|---|---|---|
| `HashSet` holding itself once | 58 bytes | 2 | rejected | completed | completed |
| `HashSet` holding itself twice | 63 bytes | 2 | rejected | `StackOverflowError` | `StackOverflowError` |
| `ArrayList` holding itself, under a `HashSet` | 112 bytes | 3 | rejected | rejected | `StackOverflowError` |
| `HashMap` of a string to a list of integers | 237 bytes | 4 | rejected | rejected | rejected |

When the stream adds the only element of the first `HashSet`, the set is still empty, so the hash code computation ends at once. When the second stream adds its second element, the set already holds itself, and `AbstractSet.hashCode()` recurses through the set until the stack overflows.
