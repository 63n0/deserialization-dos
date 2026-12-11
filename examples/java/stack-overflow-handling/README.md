# Handling StackOverflowError from readObject

This example reproduces the results under [Handling the error at the limit of the stack](../../../docs/techniques/turtles/java/README.md#handling-the-error-at-the-limit-of-the-stack) in [Turtles all the way down on Java](../../../docs/techniques/turtles/java/README.md). It shows which handlers around `ObjectInputStream.readObject` the `StackOverflowError` of [`java/jdk/turtles`](../../../docs/techniques/turtles/java/jdk.md) passes, what it does to a thread pool, and what catching it costs.

## How it works

The `Dockerfile` compiles [`Handling`](src/Handling.java) for Java 8 and runs it on a JRE. The program builds the payload of `java/jdk/turtles` in memory, a `HashSet` that holds an `ArrayList` that contains itself, and deserializes it in the following ways:

- Inside `catch (IOException | ClassNotFoundException e)` and inside `catch (Exception e)`.
- Once more to count the frames of the error and the characters that `printStackTrace()` writes.
- In a `ThreadPoolExecutor` of one thread: three tasks with `execute()` and one with `submit()`, recording the names of the threads that ran them.
- A thousand times in a row inside `catch (StackOverflowError e)`, followed by a stream without a cycle.

## Running it

Build the image and run it. The build argument `JDK_VERSION` selects the JRE:

```bash
docker build -t dsdos-example-stack-overflow-handling examples/java/stack-overflow-handling
docker run --rm --network none --cpus 1 -m 1g dsdos-example-stack-overflow-handling
docker build -t dsdos-example-stack-overflow-handling:jdk8 --build-arg JDK_VERSION=8 examples/java/stack-overflow-handling
```

The image runs Java with a heap of 256 MiB and the default stack size.

## Results

Java 8u514, 11.0.33, 17.0.21, 21.0.13, and 25.0.5 (Temurin) gave the same outcomes, in a container limited to one CPU:

| Case | Outcome |
|---|---|
| `catch (IOException \| ClassNotFoundException e)` | the error passed through |
| `catch (Exception e)` | the error passed through |
| Stack trace | 1,024 frames, 60,445 characters on Java 8 and 63,005 on the others |
| `execute()` three times, then `submit()` | four threads, `worker-1` to `worker-4`; each `execute()` ended its worker |
| `submit()` | `Future.get` threw `ExecutionException` caused by `StackOverflowError` |
| `catch (StackOverflowError e)`, 1,000 times | 0.8 ms per payload on Java 8, 1.5 to 2.1 ms on the others |
| A stream without a cycle, afterwards | completed |
