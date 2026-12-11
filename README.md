# Deserialization DoS

[日本語](README.ja.md)

> [!NOTE]
> **AI usage:** This repository is built with AI assistance. Large parts of its documentation, code, and configuration are written with AI coding agents. Read it with that in mind, and please report anything wrong through an issue.

A body of knowledge and a payload generator, dsdos, on **denial of service through deserialization**. It covers CPU, memory, and stack exhaustion while native serialization mechanisms and object-graph serialization libraries reconstruct untrusted input.

The material is for **testers** who need to show that an endpoint is affected, and for **developers** who need to understand why and what to do about it.

> [!IMPORTANT]
> **Status:** early. The first technique, [SerialDOS](docs/techniques/serialdos/README.md), is documented for Java, and dsdos generates its payloads. No labs exist yet.

## What is in this repository

- **[`docs/`](docs/README.md)**: the documentation, published with GitHub Pages at <https://63n0.github.io/Deserialization-DoS/>.
  - `techniques/` is the main axis. A technique, such as a nested hash collection, is described once, independently of any runtime, together with the runtimes and serializers where it works and why it doesn't work elsewhere.
  - `runtimes/` holds runtime knowledge such as memory allocation, hashing, and recursion, and serializer knowledge such as the methods that deserialization runs, type validation, and complexity limits.
- **[`tools/`](tools/README.md)**: dsdos, the payload generator, with one implementation per runtime, each written in the language of its runtime and shipped as a Docker image with a common command line. They only generate payloads and deserialize them locally (`test`). They never send anything over the network.
- **[`labs/`](labs/README.md)**: deliberately vulnerable applications built on real frameworks and middleware, run with Docker Compose, for reproducing the techniques.
- **[`examples/`](examples/README.md)**: small programs that reproduce a measurement or a mitigation described in the documents.

Documents, dsdos, and labs share one identifier for each technique on a runtime and serializer: `<runtime>/<serializer>/<technique>`, for example `java/jdk/serialdos`.

## Scope

In scope:

- Native serialization mechanisms, such as Java `ObjectInputStream`, .NET `BinaryFormatter`, Python `pickle`, PHP `unserialize`, and Ruby `Marshal`.
- Third-party libraries that reconstruct object graphs, including their specific behavior. Examples are Kryo, Hessian, XStream, polymorphic Jackson, and SnakeYAML.

Out of scope:

- Formats that carry only data, as a rule.
- Regular expression denial of service (ReDoS), XML external entity (XXE) attacks, and XML parser issues in general.
- Remote code execution gadget chains.
- A catalog of known vulnerabilities (CVEs).

Java comes first; other runtimes follow.

## Quick start

dsdos lists the techniques of a runtime, describes one, generates its payload, and tests it locally:

```bash
./dsdos java list
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26 --timeout 30 --memory 512m
```

The wrapper needs Docker. Each image can also be used without the wrapper. See [`tools/README.md`](tools/README.md) for the command line and [`tools/SPEC.md`](tools/SPEC.md) for the contract that every implementation follows.

## Responsible use

Use the payloads and labs only on systems you own or are explicitly authorized to test. Run the labs locally; they are vulnerable by design.

## Contributing with AI agents

Rules for AI coding agents (and humans) working on this repository are in [`AGENTS.md`](AGENTS.md).

## License

- Code (including dsdos), labs, and configuration: [MIT](LICENSE)
- Documentation under `docs/`: [CC BY 4.0](docs/LICENSE)
