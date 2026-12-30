# dsdos

dsdos generates deserialization payloads and deserializes them locally, to measure what a payload does. It never opens a network connection and never sends a payload anywhere. Each runtime has its own implementation, written in that runtime's language and shipped as a Docker image, and every tool has the same command line.

This page explains how to use dsdos. [`SPEC.md`](SPEC.md) is the contract that every implementation follows.

## Runtimes

dsdos is implemented for the following runtimes:

| Runtime | Image | Techniques | Notes |
|---|---|---|---|
| Java | `dsdos-java` | `java/jdk/serialdos`, `java/jdk/pufferfish`, `java/jdk/turtles` | [dsdos for Java](java/README.md) |

## Quick start

The wrapper `./dsdos` at the repository root builds the image on first use and runs it with safe defaults: no network, the current directory mounted at `/work`, and memory and CPU limits for `test`. It needs Docker.

```bash
./dsdos java list
./dsdos java describe java/jdk/serialdos
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
```

## Command line

Every runtime is run through the wrapper with the same subcommands and options:

```
./dsdos <runtime> <subcommand> [options]
```

| Subcommand | What it does |
|---|---|
| `list` | Lists the techniques of the runtime, with a summary and the document of each |
| `describe <id>` | Shows one technique and its parameters: type, default, range or choices |
| `generate <id>` | Writes a payload to a file or to standard output |
| `test <id>` | Deserializes a payload in a limited child process and reports the outcome as JSON |

A technique is addressed as `<runtime>/<serializer>/<technique>`, the same identifier as in the [documentation](../docs/README.md), for example `java/jdk/serialdos`.

| Option | Subcommands | Meaning | Default |
|---|---|---|---|
| `--param <key>=<value>` | `generate`, `test` | A technique parameter; repeatable | the parameter's default |
| `--out <path>` | `generate` | Output file, or `-` for standard output | required |
| `--encoding raw\|base64\|hex` | `generate` | Encoding of the output | `raw` |
| `--in <path>` | `test` | Deserialize this file (raw, from `generate`) instead of generating a payload | none |
| `--timeout <seconds>` | `test` | Time limit for the deserialization | `30` |
| `--memory <size>` | `test` | Memory limit for the deserialization, such as `256m` or `1g` | `512m` |
| `--json` | `list`, `describe` | Machine-readable output | off |

## Parameters

Each technique has its own parameters; `describe` lists them. A parameter is either an integer within a range or a choice from a list, and a value outside them is a usage error. Parameters that mean the same thing have the same name on every technique and runtime:

| Name | Meaning |
|---|---|
| `depth` | Nesting or recursion depth |
| `width` | Elements or branches per level |
| `count` | Total number of elements or repetitions |
| `declared-length` | A length declared in the payload, possibly larger than the data that follows |
| `size` | Actual size in bytes |
| `node` | Class of the objects that make up the repeated part of the graph |
| `trampoline` | Class whose deserialization callback starts the expensive computation |
| `cycle` | Whether and how the payload adds a cycle to the graph |
| `marker` | Which nodes carry a value that only makes them unequal to their siblings |
| `string-length` | Length in characters of one string that every node of the last level refers to |

Choices such as `node` and `trampoline` let a payload be shaped to what a target admits, for example to the classes that a deserialization filter allows.

## Results of `test`

`test` prints one JSON object. Its `outcome` is one of:

| Outcome | Meaning |
|---|---|
| `completed` | Deserialization returned |
| `exception` | Deserialization threw; `exception` names the type, such as `java.lang.StackOverflowError` |
| `timeout` | The time limit was reached and the child process was killed |
| `oom-killed` | The child process was killed for exceeding the memory limit |

The object also reports the payload size (`payload_bytes`), the time (`elapsed_ms`), the peak memory of the child (`peak_memory_bytes`), the limits, and the runtime and library versions. Each runtime's page explains how it measures them.

## Exit codes

dsdos exits with the following codes:

| Code | Meaning |
|---|---|
| `0` | Success; for `test`, the test ran, whatever the outcome |
| `1` | Internal error |
| `2` | Usage error, such as an unknown option or a parameter out of range |
| `3` | Unknown technique identifier |

## Environment variables of the wrapper

The wrapper reads the following environment variables:

| Variable | Meaning | Default |
|---|---|---|
| `DSDOS_IMAGE` | Image to run instead of `dsdos-<runtime>`, for example one built for another runtime version | `dsdos-<runtime>` |
| `DSDOS_DOCKER_MEMORY` | Container memory limit for `test` | `2g` |
| `DSDOS_DOCKER_CPUS` | Container CPU limit for `test` | `2` |

## Running an image without the wrapper

The image's entrypoint is dsdos, so it takes the same subcommands and options:

```bash
docker run --rm --network none --user "$(id -u):$(id -g)" -v "$PWD:/work" \
  dsdos-java generate java/jdk/serialdos --out serialdos.bin
```

For `test`, add `--memory` and `--cpus` to the container. dsdos enforces its own time and memory limits on the child process as well, so it stays bounded without them. Run payloads only in these containers or in the [labs](../labs/README.md) on your own machine.
