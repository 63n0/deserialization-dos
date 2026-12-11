# Timeout with an interruption check woven into java.util

This example reproduces the measure *inserting checks* of [SerialDOS on Java, Limiting the time](../../../docs/techniques/serialdos/java/README.md#limiting-the-time). It follows the *SecureObjectInputStream* of Dietrich et al. (ECOOP 2017, section 5): deserialization runs in a worker thread with a timeout, and an AspectJ aspect makes every `hashCode()` in `java.util` throw once that worker has been interrupted.

## How it works

The `Dockerfile` builds everything in a first stage and runs it on a JRE:

1. `Extract` copies the classes of the package `java.util` out of the JDK.
2. `ajc` (AspectJ 1.9.27, downloaded from Maven Central with a checksum) weaves [`InterruptCheck.aj`](src/dsdosguard/InterruptCheck.aj) into them. The aspect runs before every `hashCode()` of a class in `java.util` and throws `CancellationException` if the current thread is interrupted and its name starts with `dsdos-sandbox`.
3. The image starts Java with `--patch-module java.base=/opt/woven:/opt/rt`, which replaces the classes of `java.util` with the woven ones and adds the AspectJ runtime to `java.base`.

[`Sandbox`](src/Sandbox.java) builds a SerialDOS graph of width 2 in memory, deserializes it in a worker thread, interrupts the worker with `Future.cancel(true)` after two seconds, and prints the CPU time that the worker uses in the following three seconds. [`Bench`](src/Bench.java) times the deserialization of a graph that completes, to compare the overhead.

## Running it

Build the image, then run the sandbox with the woven classes (the default entrypoint) and without them (plain `java`):

```bash
docker build -t dsdos-example-aspectj examples/java/aspectj-timeout
docker run --rm --network none --cpus 1 -m 1g dsdos-example-aspectj Sandbox hashset 40
docker run --rm --network none --cpus 1 -m 1g --entrypoint java dsdos-example-aspectj -cp /opt/app Sandbox hashset 40
```

`Sandbox` takes the node class (`hashset`, `arraylist` or `copyonwritearraylist`), the depth, and the name of the worker thread. `Bench` takes the depth (default 22).

## Results

The results below are from OpenJDK 21.0.13 (Temurin) with one CPU and 1 GiB of memory. The CPU time is that of the worker in the three seconds after the interrupt:

| Command | Woven | CPU time (ms) |
|---|---|---:|
| `Sandbox hashset 40` | no | 2,957 |
| `Sandbox hashset 40` | yes | 0 |
| `Sandbox hashset 40 other-thread` | yes | 2,938 |
| `Sandbox arraylist 60` | yes | 0 |
| `Sandbox copyonwritearraylist 60` | yes | 2,972 |

A worker whose name does not start with `dsdos-sandbox` is not stopped, because the aspect leaves other threads alone. `CopyOnWriteArrayList` nodes are not stopped either: the class is in `java.util.concurrent`, which the pointcut `java.util.*` does not match.

`Bench` took 171 to 233 ms per deserialization of a depth-22 graph with the woven classes and 177 to 208 ms without them, within the variation between runs.
