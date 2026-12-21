# dsdos for Java

Payload generator for Java, written in Java, compiled for Java 8 and without dependencies. For the command line shared by all runtimes, see [dsdos](../README.md).

## Techniques

dsdos for Java implements the following techniques:

| Identifier | Document | Exhausts |
|---|---|---|
| `java/jdk/serialdos` | [SerialDOS on Java with jdk](../../docs/techniques/serialdos/java/jdk.md) | CPU time |
| `java/jdk/turtles` | [Turtles all the way down on Java with jdk](../../docs/techniques/turtles/java/jdk.md) | Stack |
| `java/jdk/pre-allocation` | [Pre-Allocation on Java with jdk](../../docs/techniques/pre-allocation/java/jdk.md) | Heap |

## Parameters of `java/jdk/serialdos`

`java/jdk/serialdos` takes the following parameters:

| Parameter | Type | Default | Values | Meaning |
|---|---|---|---|---|
| `depth` | integer | `100` | 1 to 10000 | Number of levels of the graph |
| `width` | integer | `2` | 2 to 64 | Collections per level; each contains every collection of the next level |
| `node` | choice | `hashset` | see below | Class of the collections in the levels |
| `trampoline` | choice | `hashset` | see below | Class of the root, whose `readObject` hashes the first level |
| `cycle` | choice | `none` | `none`, `self` | `self` adds a collection that contains the first level and then itself |
| `marker` | choice | `all` | `all`, `needed` | Which collections get a string that makes them unequal to their siblings |

Choices for `node`:

| Value | Class |
|---|---|
| `hashset` | `java.util.HashSet` |
| `linkedhashset` | `java.util.LinkedHashSet` |
| `arraylist` | `java.util.ArrayList` |
| `linkedlist` | `java.util.LinkedList` |
| `vector` | `java.util.Vector` |
| `copyonwritearraylist` | `java.util.concurrent.CopyOnWriteArrayList` |

Choices for `trampoline` (with a map, the nodes are its keys):

| Value | Class |
|---|---|
| `hashset` | `java.util.HashSet` |
| `linkedhashset` | `java.util.LinkedHashSet` |
| `hashmap` | `java.util.HashMap` |
| `linkedhashmap` | `java.util.LinkedHashMap` |
| `hashtable` | `java.util.Hashtable` |
| `concurrenthashmap` | `java.util.concurrent.ConcurrentHashMap` |

Any `node` works with any `trampoline`, so a payload can be shaped to the classes a filter admits:

```bash
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
```

How the generator builds the graph:

- From the root down, through the public methods of the collections, so that building it never computes the exponential hash codes.
- With `marker=all`, every collection but the first of a level holds a string (`"1"`, `"2"`, ...), because a set or a map keeps one of several equal elements and the collections of a level are equal while they are built.
- With `marker=needed`, only collections whose parent is a set or a map hold the strings. This removes them below list nodes and lowers the number of objects a filter counts.
- With `cycle=self`, the root holds one collection of the `node` class, which receives the first level and then itself, so that a list or a `LinkedHashSet` iterates the graph before itself (see [Amplification with a cycle](../../docs/techniques/serialdos/java/README.md#amplification-with-a-cycle)).

## Parameters of `java/jdk/turtles`

`java/jdk/turtles` takes the following parameters:

| Parameter | Type | Default | Values | Meaning |
|---|---|---|---|---|
| `depth` | integer | `1` | 1 to 100 | Number of nodes in the cycle; `1` is a collection that refers to itself |
| `count` | integer | `0` | 0 to 10,000,000 | Length of a list before the next collection of the cycle; each level of the recursion hashes it |
| `node` | choice | `arraylist` | as for `java/jdk/serialdos` | Class of the collections in the cycle |
| `trampoline` | choice | `hashset` | as for `java/jdk/serialdos` | Class of the root, whose `readObject` hashes the first collection of the cycle |

The choices of `node` and `trampoline` are those of [`java/jdk/serialdos`](#parameters-of-javajdkserialdos), and any `node` works with any `trampoline`:

```bash
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
```

How the generator builds the cycle:

- The root receives the first collection while that collection holds nothing, and each collection receives the next one while that is empty, so that building the cycle never hashes it.
- The last collection receives the first one, which closes the cycle.
- With `count`, the first collection receives the list of `count` references to the same `Integer` before the next collection, so that a list node hashes it before it recurses. With `hashset` or `linkedhashset` nodes, the order of the two elements decides whether every level hashes the list.
- `depth` is limited to 100, because `ObjectOutputStream` writes nested collections recursively, and a cycle of 1,000 collections overflowed the stack of the generator.

## Parameters of `java/jdk/pre-allocation`

`java/jdk/pre-allocation` takes the following parameters:

| Parameter | Type | Default | Values | Meaning |
|---|---|---|---|---|
| `node` | choice | `object-array` | see below | Class of the containers that declare a length |
| `declared-length` | integer | `0` | 0 to 2,147,483,647 | Elements (entries for `hashmap`) that each container declares |
| `depth` | integer | `1` | 1 to 64 | Containers in the chain, each the first element of the one preceding; 1 means a single container |
| `count` | integer | `1` | 1 to 8 | Containers under an `Object[]` root, with no root when 1; all but the last are complete |

Choices for `node`:

| Value | Class | Allocation from the declared length |
|---|---|---|
| `byte-array` | `byte[]` | `ObjectInputStream` creates the array |
| `object-array` | `Object[]` | `ObjectInputStream` creates the array |
| `arraylist` | `java.util.ArrayList` | `readObject` creates an `Object[]` of the size |
| `hashmap` | `java.util.HashMap` | `readObject` creates a table for the number of entries |

With both `depth` and `count` above 1, the last container under the root is the top of the chain.

For example, the following command tests four nested `ArrayList` objects that each declare 2,097,152 elements, under a heap of 32 MiB:

```bash
./dsdos java test java/jdk/pre-allocation --param node=arraylist --param declared-length=2097152 --param depth=4 --memory 32m
```

How the generator writes the stream:

- It writes the stream byte by byte from the grammar of the stream protocol, so that it never allocates the declared lengths itself. A container with a declared length of 0 is written complete.
- The stream ends right after the declared length of the last container. With a depth above 1, every container above the last holds only its first element, the next container. The stream holds none of the other elements.
- With `count` above 1, the containers before the last one hold their elements: bytes of value 0 for `byte-array`, `null` for the others, and `null` keys and values for `hashmap`. `(count - 1) * declared-length` is limited to 8,388,608, so that the stream stays below 17 MiB.
- `byte-array` holds no references, so it allows only a depth of 1.

## Build and JDK versions

The image can be built by hand:

```bash
docker build -t dsdos-java tools/java
```

`./dsdos java ...` builds this image on first use. The build argument `JDK_VERSION` selects the JDK that the image runs on, which is also the JDK that `test` deserializes with. Any version with an `eclipse-temurin:<version>-jre` image works.

| `JDK_VERSION` | Notes |
|---|---|
| `21` | Default |
| `8`, `11`, `17`, `25` | Checked in CI and used in the documents' measurements |

```bash
docker build -t dsdos-java:jdk8 --build-arg JDK_VERSION=8 tools/java
DSDOS_IMAGE=dsdos-java:jdk8 ./dsdos java test java/jdk/serialdos --param depth=26
```

## How `test` works on Java

`test` follows the [specification](../SPEC.md) as follows on Java:

| Item | On Java |
|---|---|
| Deserialization | `ObjectInputStream.readObject` in a child JVM |
| `--memory` | The child's maximum heap (`-Xmx`); exceeding it gives `exception` with `java.lang.OutOfMemoryError` |
| `--timeout` | Kills the child JVM; the outcome is `timeout` |
| `elapsed_ms` | Measured inside the child around `readObject`; for `timeout`, from the start of the child |
| `peak_memory_bytes` | Peak resident set size (`VmHWM`) of the child JVM, sampled every 50 ms |

The JVM needs memory beyond the heap, so a container limit for `test` should leave room above `--memory`.

The child inherits `JAVA_TOOL_OPTIONS`, so serialization filters can be applied to it:

```bash
docker run --rm --network none -e 'JAVA_TOOL_OPTIONS=-Djdk.serialFilter=maxdepth=20' \
  dsdos-java test java/jdk/serialdos --param depth=26
```

## Layout

The implementation consists of the following files:

| File | Role |
|---|---|
| `src/dsdos/Main.java` | Command line (`list`, `describe`, `generate`, `test`) |
| `src/dsdos/Child.java` | Deserializes one payload in the child JVM and reports the outcome |
| `src/dsdos/Techniques.java` | The list of techniques |
| `src/dsdos/Technique.java`, `Param.java` | The interface of a technique and its parameters |
| `src/dsdos/Json.java` | JSON output |
| `src/dsdos/SerialDos.java` | `java/jdk/serialdos` |
| `src/dsdos/Turtles.java` | `java/jdk/turtles` |
| `src/dsdos/PreAllocation.java` | `java/jdk/pre-allocation` |
| `ci.sh` | Checks run in CI |
