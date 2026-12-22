# Waiting readers and length checks of Pre-Allocation

This example reproduces two observations of Pre-Allocation on Java. The first is that a reader waiting for the elements of a payload keeps the storage it has reserved, under [Readers that wait for the elements](../../../docs/techniques/pre-allocation/java/README.md#readers-that-wait-for-the-elements). The second compares how three classes reserve storage from a declared length under `maxarray`, reported under [Growing the storage as elements arrive](../../../docs/techniques/pre-allocation/java/README.md#growing-the-storage-as-elements-arrive) and [Checking declared lengths before allocation](../../../docs/techniques/pre-allocation/java/jdk.md#checking-declared-lengths-before-allocation).

## How it works

The `Dockerfile` compiles two programs on a JDK and runs them on a JRE.

[`WaitingReaders`](src/WaitingReaders.java) deserializes one payload in several threads, one after another. Each thread reads from a pipe that holds the payload and stays open, so the thread waits for the elements that the payload declares. After starting each thread, the program prints the heap in use, and after all threads have started, it closes the pipes and prints how each thread ended. The payload comes from [dsdos](../../../tools/java/README.md).

[`ProxyChecks`](src/ProxyChecks.java) builds every stream in memory and deserializes it under the filter `maxarray=1000`. It compares three classes that hold an array of elements:

- `EagerBag` writes its length and its elements, and its `readObject` creates an array of the length it reads.
- `GrowingBag` writes the same form, but its `readObject` reads the elements into an `ArrayList` whose initial capacity is at most 1,024.
- `ProxiedBag` is written, through `writeReplace`, as a `Proxy` whose field holds the elements as an `Object[]`. The proxy's `readResolve` rebuilds the bag, and the bag's own `readObject` throws `InvalidObjectException`.

The program reads, in turn: a `ProxiedBag` of three elements; a `Proxy`, an `EagerBag`, and a `GrowingBag` of one element each, with the declared length changed to the argument; and a stream that names `ProxiedBag` directly, without the proxy.

## Running it

Build the image, then run the two programs. `WaitingReaders` takes the payload and the number of threads, and `ProxyChecks` takes the declared length:

```bash
docker build -t dsdos-example-pre-allocation examples/java/pre-allocation
./dsdos java generate java/jdk/pre-allocation --param declared-length=2097152 --out object-array.bin
docker run --rm --network none --cpus 1 -m 1g -v "$PWD:/work:ro" dsdos-example-pre-allocation -Xmx32m WaitingReaders /work/object-array.bin 4
docker run --rm --network none --cpus 1 -m 1g dsdos-example-pre-allocation -Xmx256m ProxyChecks 100000000
```

The image compiles both programs with `--release 11`, so the classes in `/opt/app` run on Java 11 or later. To run `WaitingReaders` on Java 8, compile [`src/WaitingReaders.java`](src/WaitingReaders.java) with `--release 8` and run it on a Java 8 JRE. `ProxyChecks` needs Java 11 or later.

## Results

`WaitingReaders` gave the following results on OpenJDK 8, 21, and 25 (Temurin) with a heap of 32 MiB. The payload declares an `Object[]` of 2,097,152 elements (44 B), and the program numbers the readers from 0:

| Reader | Heap in use after it started | How it ended |
|---|---:|---|
| 0 | 9 MiB (10 MiB on Java 8) | `EOFException` once the pipe closed |
| 1 | 17 MiB (16 MiB on Java 8) | `EOFException` once the pipe closed |
| 2 | 25 MiB (24 MiB on Java 8) | `EOFException` once the pipe closed |
| 3 | 25 MiB (24 MiB on Java 8) | `OutOfMemoryError` at once |

`ProxyChecks` gave the following results, identical on OpenJDK 11, 17, 21, and 25 (Temurin), with a heap of 256 MiB:

| Stream | Size | Outcome |
|---|---:|---|
| `ProxiedBag` of three elements | - | read |
| `Proxy` declaring 100,000,000 elements | 115 B | `InvalidClassException` (filter status `REJECTED`) |
| `EagerBag` declaring 100,000,000 elements | 52 B | `OutOfMemoryError` |
| `GrowingBag` declaring 100,000,000 elements | 54 B | `OptionalDataException` at the end of the elements |
| `ProxiedBag` without the proxy | 43 B | `InvalidObjectException` |

With a declared length of 10,000,000, `EagerBag` created its array and ended with `OptionalDataException`, and the other outcomes didn't change.
