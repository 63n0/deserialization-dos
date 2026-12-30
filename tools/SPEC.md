# dsdos specification

Every implementation of dsdos in `tools/` follows this specification, whatever its language. The goal is that a user who knows dsdos on one runtime can use it on every other one.

## Principles

- **Generate and test only.** dsdos writes payloads to files and can deserialize them locally. It never opens a network connection and never sends a payload anywhere.
- **Same command line everywhere.** Subcommands, options, output formats, and exit codes are identical across runtimes. Only the techniques and their parameters differ.
- **The image is dsdos.** Each runtime is a Docker image whose entrypoint is dsdos. The wrapper `./dsdos` is a convenience; the image works without it.

## Layout

Each runtime has its own directory under `tools/`, next to the wrapper and the shared documents:

```
tools/
  README.md          How to use dsdos
  SPEC.md            This file
  <runtime>/
    Dockerfile       Builds the image dsdos-<runtime>
    README.md        Runtime-specific notes: supported serializers, build, recommended docker flags
    ...              Implementation in the runtime's language
dsdos                Wrapper script at the repository root
```

## Invocation

dsdos is run through a wrapper in the repository root, which builds the image and applies resource limits, or directly as a Docker image.

### Through the wrapper

The wrapper `./dsdos` in the repository root takes the runtime as its first argument:

```bash
./dsdos <runtime> <subcommand> [options]
```

The wrapper builds `tools/<runtime>` into the image `dsdos-<runtime>` on first use. It mounts the current directory at `/work`, runs as the current user, and runs the image with safe defaults: `--rm`, `--network none`, and for `test`, `--memory` and `--cpus`.

| Variable | Meaning |
|---|---|
| `DSDOS_IMAGE` | Image to run instead of `dsdos-<runtime>`, for example one built for another runtime version |
| `DSDOS_DOCKER_MEMORY` | Container memory limit for `test` (default `2g`) |
| `DSDOS_DOCKER_CPUS` | Container CPU limit for `test` (default `2`) |

### Without the wrapper

The image can also be run directly with `docker run`:

```bash
docker run --rm --network none -v "$PWD:/work" dsdos-java <subcommand> [options]
```

- The working directory inside the image is `/work`. Relative paths in `--out` and `--in` are resolved against it.
- dsdos runs as a non-root user. To make output files belong to you, add `--user "$(id -u):$(id -g)"`.
- For `test`, the recommended flags are `--network none --memory <size> --cpus <n>`. dsdos also enforces its own limits (see [`test`](#test)), so it stays bounded without them.

Image tags and registry publishing aren't decided yet.

## Identifiers

Techniques are addressed as `<runtime>/<serializer>/<technique>`, for example `java/jdk/serialdos`. The same identifier is used in `docs/` and `labs/`.

Each implementation accepts only identifiers of its own runtime. Any other identifier is an unknown technique (exit code 3).

## Subcommands

Every implementation offers the same four subcommands: `list` and `describe` report the techniques, `generate` writes a payload, and `test` deserializes one in a child process.

### `list`

`list` prints the techniques that the runtime implements:

```
list [--json]
```

Lists the techniques the implementation supports: identifier, one-line summary, and the path of its document.

### `describe`

`describe` prints one technique with its parameters:

```
describe <id> [--json]
```

Shows one technique: summary, parameters (name, type, default, meaning), and the path of its document.

A parameter has one of three types:

- `integer`: a whole number, with an inclusive `min` and `max`.
- `choice`: one of the strings listed in `choices`, for example the class used for a part of the object graph.
- `string`: a free-form value that the technique validates itself, for a value whose grammar is richer than a list, such as a chain of links. The technique's description states the grammar.

A value outside the range or the list, or a `string` the technique rejects, is a usage error (exit code `2`).

### `generate`

`generate` writes a payload to a file:

```
generate <id> --out <path> [--param <key>=<value> ...] [--encoding raw|base64|hex]
```

Writes the payload to `<path>`. `--out -` writes to standard output. `--encoding` defaults to `raw`.

### `test`

`test` generates or reads a payload and deserializes it in a child process:

```
test <id> [--param <key>=<value> ...] [--in <path>] [--timeout <seconds>] [--memory <size>]
```

Deserializes a payload inside the image and reports what happened.

- Without `--in`, dsdos generates the payload from `<id>` and `--param`, then deserializes it. With `--in`, it reads a payload produced earlier by `generate` (raw encoding).
- Deserialization runs in a **child process** with limits enforced by dsdos: wall-clock time (`--timeout`, default `30`) and memory (`--memory`, default `512m`). Each runtime uses its own way to enforce the memory limit, for example `-Xmx` for Java or `setrlimit` for Python.
- dsdos reports one of these outcomes:
  - `completed`: deserialization returned.
  - `exception`: it threw. The exception type is reported (for example `java.lang.StackOverflowError` or `java.lang.OutOfMemoryError`).
  - `timeout`: the time limit was reached and the child was killed.
  - `oom-killed`: the child was killed for exceeding memory (by the limit of dsdos or by the operating system).

`test` always prints its result as JSON.

## Common options

Every runtime accepts the following options with the same meaning:

| Option | Meaning |
|---|---|
| `--json` | Machine-readable output for `list` and `describe` |
| `--param <key>=<value>` | A technique parameter. Repeatable. |
| `--out <path>` | Output file for `generate`, or `-` for standard output |
| `--in <path>` | Input payload for `test` |
| `--encoding raw\|base64\|hex` | Output encoding for `generate` |
| `--timeout <seconds>` | Time limit for `test` |
| `--memory <size>` | Memory limit for `test`, such as `256m` or `1g` |

## Parameter vocabulary

Parameters differ from technique to technique, but a parameter that means one of the following must use this name.

| Name | Meaning |
|---|---|
| `depth` | Nesting or recursion depth |
| `width` | Elements or branches per level |
| `count` | Total number of elements or repetitions |
| `declared-length` | A length declared in the payload, possibly larger than the data that follows |
| `size` | Actual size in bytes |
| `node` | Class of the objects that make up the repeated part of the graph (a choice) |
| `trampoline` | Class whose callback starts the computation, or a chain of links from it to the method |
| `cycle` | Whether and how the payload adds a cycle to the graph (a choice, such as `none` or `self`) |
| `marker` | Which nodes carry a value that makes them unequal to their siblings (a choice, such as `all`) |
| `string-length` | Length in characters of one string that every node of the last level refers to |

To introduce a new name, add it to this table and to the `params` option of the `tool-in-reproduction` rule in both textlint configurations, in the same change. Technique-specific parameters are expected; keep their names consistent across runtimes when they mean the same thing.

## Output formats

The JSON outputs of `list --json`, `describe --json`, and `test` share one schema across runtimes. Their schema files belong in `tools/schema/` and aren't written yet. A `test` result contains at least:

```json
{
  "id": "java/jdk/serialdos",
  "params": { "depth": 30 },
  "payload_bytes": 1234,
  "outcome": "timeout",
  "exception": null,
  "elapsed_ms": 30000,
  "peak_memory_bytes": 123456789,
  "limits": { "timeout_s": 30, "memory": "512m" },
  "runtime": { "name": "OpenJDK", "version": "21.0.5" },
  "library": { "name": "jdk", "version": "21.0.5" }
}
```

## Exit codes

Every runtime exits with the following codes:

| Code | Meaning |
|---|---|
| `0` | Success. For `test`, the test ran, whatever the outcome. |
| `1` | Internal error |
| `2` | Usage error (bad option or parameter) |
| `3` | Unknown technique identifier |

## Conformance

Each implementation is checked by validating the output of `list --json` and `describe --json` against the shared schema, and by running `test` on every technique with small parameters in CI.
