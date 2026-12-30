# AGENTS.md

Instructions for AI coding agents working on this repository. Humans follow the same rules.

This repository collects documentation, payload generators and labs on denial of service through deserialization. Read [`README.md`](README.md) first for the purpose and scope.

## Hard rules

These rules apply to everything you write here: documents, code, labs, commit messages, issues and pull requests.

1. **Only publicly documented techniques, and simple applications of them.** Do not write techniques, variants or payloads that are not already publicly documented, except those that a competent engineer would derive from a documented one. This includes issues, commit messages, pull request descriptions and review comments.
   - **Native serializers** (part of the runtime or its standard library, such as `ObjectInputStream`): the exception applies only where past reports give strong reason to expect that the maintainers won't fix the behavior.
   - **Third-party serializers:** the exception applies only to a simple application of a technique that is already publicly documented for the same serializer. Do not carry a technique over from another serializer.
   - Look for a public source first, including the bug tracker of the project. If there is none, mark the section with the card in [`style/citations.md`](style/citations.md#r-3-直接の出典がない内容はカードで示す).
   - In every other case, or if you are unsure, stop and tell the maintainer privately instead of writing it down here.
2. **Always cite public sources.** Every technique document and every realization of a technique must link to public references (papers, talks, advisories, blog posts, upstream documentation or source code) that support what it says.
3. **No unverified content.** Everything stated in `docs/` must be verified, normally with `dsdos test` or a lab. Do not add content you have not verified. Do not mark content as "verified" or "unverified" in documents either: verification is an internal step, not something to publish.
4. **No network delivery in dsdos.** dsdos generates payloads and deserializes them locally. They never open network connections or send payloads anywhere.
5. **Never target systems you are not authorized to test.** Run payloads only in the dsdos containers or in the labs on your own machine.
6. **No generated payloads in git.** Commit the generators, never their output. Large or harmful binaries do not belong in the repository.

## Scope

In scope: native serialization mechanisms (Java `ObjectInputStream`, .NET `BinaryFormatter`, Python `pickle`, PHP `unserialize`, Ruby `Marshal`, Go `gob`, ...) and third-party libraries that reconstruct object graphs (Kryo, Hessian, XStream, polymorphic Jackson, SnakeYAML, ...), including their library-specific behavior.

Out of scope: formats that carry only data (as a rule), ReDoS, XXE and XML parsers in general, remote code execution gadget chains, and catalogs of known vulnerabilities. Versions matter only where behavior differs; do not organize content around affected versions.

## Repository layout

```
docs/                          Documentation (Hugo source, CC BY 4.0)
  techniques/<technique>/
    README.md                  The technique, independent of any runtime
    <runtime>/
      README.md                What the realization owes to the runtime alone (only where it works)
      <serializer>.md          The realization on one serializer: <runtime>/<serializer>/<technique>
  runtimes/<runtime>/
    README.md                  Runtime knowledge only (no serializer knowledge)
    <serializer>.md            One serializer, e.g. jdk.md, kryo.md, binaryformatter.md, pickle.md
tools/                         dsdos, the payload generator, one Docker image per runtime (usage: tools/README.md, contract: tools/SPEC.md)
  <runtime>/
labs/                          Deliberately vulnerable applications (see labs/README.md)
  <runtime>/<lab>/
examples/                      Programs that reproduce a measurement or mitigation in docs/ (see examples/README.md)
  <runtime>/<example>/
site/                          Hugo configuration and layouts for GitHub Pages
templates/                     Templates for new documents
style/                         The style guide, in modules with rule IDs (see style/README.md), and the review modules (style/review/)
```

### Identifiers

A technique on a runtime and serializer is identified as `<runtime>/<serializer>/<technique>`, for example `java/jdk/serialdos`. Use exactly this form in documents, dsdos and labs.

- `<technique>` is the directory name under `docs/techniques/`. It names the technique, not a runtime.
- `<serializer>` is the file name under `docs/runtimes/<runtime>/`. The runtime's built-in mechanism has a concrete name, such as `jdk`, not `native`.
- All identifiers are lowercase ASCII words joined with hyphens.

## Documents (`docs/`)

### Languages

- English is the source. Every document is `name.md`.
- The Japanese translation sits next to it as `name.ja.md`, with the same sections in the same order.
- A Japanese file records the commit of the English file it was translated from, in its front matter: `source-commit: <sha>`.
- Documents in both languages are checked with [textlint](https://textlint.github.io/): `npm ci && npm run lint` (or `lint:en` / `lint:ja`). The configurations are [`.textlintrc.en.json`](.textlintrc.en.json) and [`.textlintrc.ja.json`](.textlintrc.ja.json), the required terms are in [`prh.en.yml`](prh.en.yml) and [`prh.ja.yml`](prh.ja.yml), and the local rules are in [`textlint-rules/`](textlint-rules/). Every finding names the rule of the style guide it serves, such as `(S-1)`; the rules are in [`style/`](style/README.md). `npm run lint:config` checks that the configuration and the style guide agree. Fix a finding by rewording; do not disable a rule to silence one. Add a term to the style guide and to prh before using it in a new way.
- Headings are translated too. Links to a section of a Japanese document use the anchor of the translated heading, for example `java.ja.md#仕組み`. Translate the standard section headings consistently:

  | English | Japanese |
  |---|---|
  | Summary / Mechanism / Requirements / Applicability | 概要 / 仕組み / 要件 / 適用可能性 |
  | Impact / Observed results / Detection / Mitigation / References | 影響 / 観測結果 / 検出 / 対策 / 参考文献 |
  | Realization / Reproduction | 実現方法 / 再現 |
  | Object model / Hashing and equality / String conversion and comparison | オブジェクトモデル / ハッシュと等価性 / 文字列変換と比較 |
  | Memory allocation / Recursion and stack depth / Stopping a computation / Collections / Serializers | メモリ割り当て / 再帰とスタックの深さ / 計算の停止 / コレクション / シリアライザ |
  | How deserialization works / Methods run on deserialized objects / Deserializable classes | 逆直列化の仕組み / 逆直列化したオブジェクトで実行されるメソッド / 逆直列化可能なクラス |
  | Type validation / Complexity limits / Techniques | 型の検証 / 複雑さの制限 / 手法 |

- A missing translation is acceptable. A translation that contradicts its English source is not: update or remove it.

### Formulas

Write formulas in TeX: `$w^n$` inline, `$$...$$` as a block. The site renders them to MathML at build time (`site/layouts/_markup/render-passthrough.html`), and invalid TeX fails the build. Do not write formulas as code spans.

### Front matter

Every document starts with YAML front matter that has at least `title`. Do not repeat the title as a `#` heading in the body; the site renders it. The title can be as long as the page needs. The sidebar nests pages under their sections, so a page below another one also sets `linkTitle` to the part its parent does not already say, for example `Java` for `SerialDOS on Java` and `jdk` for `SerialDOS on Java with jdk`, so that the sidebar reads SerialDOS > Java > jdk. A Japanese document uses the same `linkTitle` as its English source where the words are the same.

### What goes where

- **Technique (`techniques/<technique>/README.md`)**: Summary (its first sentence defines the technique narrowly enough to tell it apart from related ones; sizes and timings only for a named runtime), Mechanism, Requirements, Applicability, Impact, Detection, Mitigation, References.
  - *Requirements* states what the technique needs: from classes (for example, a method that recurses during deserialization) and from the serializer (for example, shared references).
  - *Applicability* covers each runtime and serializer pair, as a bulleted list with one item per pair. Where the technique works, link to the realization. Where it does not, explain which requirement is not met. This is the only place that explains why a technique works on a runtime or not. Serializer documents summarize it in the table under Techniques and link here; runtime documents link here instead of repeating it.
- **Realization** is split into two levels, so that adding a serializer adds a page instead of growing one.
  - *Runtime level (`techniques/<technique>/<runtime>/README.md`)*: what does not depend on a serializer, such as the classes that serve as nodes because of the runtime's hash code contracts, how the object graph is built, and the countermeasures that concern the runtime's classes or the stopping of a computation. It lists the serializer pages.
  - *Serializer level (`techniques/<technique>/<runtime>/<serializer>.md`)*: the identifier `<runtime>/<serializer>/<technique>`, the callbacks of the serializer that serve as trampolines and how they chain to the child-recursive method, how the payload is written, Reproduction, Impact (including observed results and the environment they were observed in), the serializer's countermeasures, References.
  - Every measure of the technique appears on both pages, under the technique's subsection name and in the same order, so that it can be followed from one page to another. It is discussed on the page of the level it belongs to; the other page names it in one paragraph that starts with the measure's name in bold, linked to the discussion. Measures that a level cannot apply, or that belong to the other level, may share one subsection, in the same form. A measure of the other level that bounds every payload, such as a time limit enforced by a separate process, keeps a subsection of its own with a short summary and the link, so that it is not hidden among the shared ones. The measures with their own subsections come first, in the technique's order, and the shared subsections follow them, so that all subsections before them are at the same level. Measures that belong to neither level, such as limiting the rate of requests, are discussed only in the technique; the realization pages link to them where they complement a measure. How to configure a serializer belongs in its serializer document.
- **Runtime (`runtimes/<runtime>/README.md`)**: knowledge about the runtime itself, not about any serializer, starting from principles. Examples: the object model (references, sharing, cycles), the contracts of hashing, equality, string conversion and comparison and which standard classes recurse or are expensive in them, how memory is allocated and what happens when it runs out, stack depth and recursion limits, whether and how a running computation can be stopped, which methods of their elements the collections call in ordinary use (adding, looking up, building one from another). How a serializer rebuilds a collection belongs in the serializer document, which refers to the runtime document for the ordinary operations.
- **Serializer (`runtimes/<runtime>/<serializer>.md`)**: how deserialization works and where it is reachable, the methods it runs on the objects it rebuilds, which classes it can deserialize, its type validation and how to configure it, its complexity limits and how to configure them, and a table of the techniques with whether each applies and a short note. Group the methods by what they do (reading the state, replacing the object, running after deserialization, such as finalizers or destructors), not by whether the serializer calls them directly.

Start new documents from [`templates/`](templates/).

### Terms

Use the terms in [`style/terms.md`](style/terms.md). It lists, for each concept, the variants to avoid, the term of the specification or official documentation, the term to use and why. Prefer the official term; where this repository deviates, record the reason there. Add a row before introducing a term for a concept that already has one.

### Writing style

The rules for writing are in [`style/`](style/README.md), one module per concern, each rule with an ID that lint findings and review comments refer to. The maintainer reviews in Japanese, so the style guide is written in Japanese. In short:

- **Structure ([`style/structure.md`](style/structure.md), K)**: write prose, not tables; start every section with a sentence and every paragraph with its conclusion; keep reasons out of list items; draw object graphs as SVG with dark-mode support.
- **Technical content ([`style/content.md`](style/content.md), C)**: lead a summary with what makes the technique a denial of service; keep technique pages runtime-neutral; give every quantity its measurement and baseline, and write a measurement as a result; discuss a mitigation instead of giving a verdict, and name it with a verb phrase; explain the concept, not dsdos, outside Reproduction; keep Reproduction short.
- **Japanese sentences ([`style/ja-sentence.md`](style/ja-sentence.md), S)** and **notation ([`style/ja-notation.md`](style/ja-notation.md), N)**: check every rule before a Japanese document goes to review. Most pattern checks apply only to the documents already revised under these rules, listed in [Revised documents](style/README.md#改稿済みの文書).
- **English ([`style/en.md`](style/en.md), E)**, **neutral wording ([`style/neutral.md`](style/neutral.md), W)**, and **citations ([`style/citations.md`](style/citations.md), R)**.

Where a measurement or a mitigation needs code beyond dsdos (for example, a woven runtime), put that code in `examples/<runtime>/<example>/` and link to it from the section that reports the result.

### Links

- Cite sources by number instead of repeating authors and titles in the text: list them as a numbered list under References and link the number to that section, `[[2]](#references)` (`[[2]](#参考文献)` in Japanese). The site build points such a link to the numbered entry and highlights it; a number with no entry in the list fails the build. Name an author in the text only where it matters, such as who published or analyzed a technique first.
- Attach a citation number to the sentence that the source supports, and cite the API documentation first for the contracts of standard classes ([`style/citations.md`](style/citations.md)).
- Use relative links to files, as you would on GitHub: `../../runtimes/java/jdk.md`, `java.ja.md#mechanism`, `../../../labs/java/<lab>/README.md`.
- The site build resolves them: links inside `docs/` go to the page, a `README.md` goes to its directory's page, and links that leave `docs/` go to the file on GitHub. An unresolvable link fails the build: a missing page or file, or an anchor that names no heading of the target (for Markdown outside `docs/`, by GitHub's anchor rules).

### Building the site

The site is built with [Hugo](https://gohugo.io/) (the version is pinned in `.github/workflows/pages.yml`).

```bash
sh site/prepare.sh && hugo --source site
```

`site/prepare.sh` copies `docs/` into `site/build/content/`, renaming `README.md` to `_index.md`. Do not edit `site/build/`.

## dsdos (`tools/`)

Follow [`tools/SPEC.md`](tools/SPEC.md), and keep [`tools/README.md`](tools/README.md) (usage) and `tools/<runtime>/README.md` (parameters, in tables) up to date with every change to the command line or a technique. In short:

- One implementation per runtime, written in that runtime's language, under `tools/<runtime>/`, shipped as a Docker image whose entrypoint is dsdos.
- Subcommands `list`, `describe`, `generate` and `test`, with the same options on every runtime.
- Technique parameters are passed as `--param key=value`. Reuse the shared names in the SPEC's vocabulary (`depth`, `width`, `count`, `declared-length`, `size`, `node`, `trampoline`, `cycle`, `marker`). Where the class of a part of the payload can vary, expose it as a choice parameter, so that a payload can be shaped to what a target admits. Add a new name to the vocabulary in the same change that introduces it.
- `test` deserializes in a child process with its own time and memory limits, so the image is safe even when run without the wrapper's Docker limits.

## Labs (`labs/`)

Follow [`labs/README.md`](labs/README.md). In short:

- Labs are realistic applications on real frameworks or middleware, under `labs/<runtime>/<lab>/`, started with Docker Compose.
- Bind every published port to `127.0.0.1` only.
- Set `mem_limit` and `cpus` on every service.
- Resource monitoring, if any, is an optional Compose profile and uses existing software.
- Each lab's README lists the technique identifiers it reproduces and links to their documents; the documents link back.
- Labs pin vulnerable dependency versions on purpose. Keep `labs/**` excluded from Dependabot: when you add a package ecosystem to `.github/dependabot.yml`, add `exclude-paths: ["labs/**"]` to it.

## Git

- Write commit messages in English, in the imperative mood.
- Keep a change focused: one technique, one dsdos feature or one lab at a time.
- Before opening or updating a pull request that changes documents, run `npm run lint` and fix every finding, then review the changed text as described in [Reviewing documents](#reviewing-documents). CI runs the same lint on every pull request, but a check that passed isn't run again when `main` changes; run it again before merging after the rules change.

### Reviewing documents

The writer of a document reads it with the context it was written in, and misses what a reader without that context stumbles on. So every changed document gets an independent review before it goes to the maintainer, as [`style/review/README.md`](style/review/README.md) describes and the skill [`review-docs`](.claude/skills/review-docs/SKILL.md) carries out. In short:

1. **Fresh reviewers, one concern each.** An agent starts a new subagent that doesn't inherit the conversation (a general-purpose agent, not a fork) for each review module, and passes it only the module, the rules it names, the paths of the documents, and the lint warnings. It doesn't pass the history of the change, the review comments that led to it, or its own explanation of what the text means.
2. **A cold read first, one language at a time.** The first reviewer has no rules: it reports every sentence it couldn't understand, had to read twice, or could read in more than one way, and checks the first sentences of the paragraphs. The Japanese text and its English source go to separate reviewers, and neither is told that the other exists. Repeat the cold read after the fixes until it reports nothing.
3. **Apply the findings, not the proposals.** Fix every finding, or note why it's wrong. Don't change the style guide, the lint rules, or this file on the strength of a reviewer's proposal; the maintainer decides which become rules, and [`add-style-rule`](.claude/skills/add-style-rule/SKILL.md) adds them.
4. **Hand the result to the maintainer as a document they can comment on**, in Japanese, not as quotations in a chat or a pull request comment. Where the maintainer works with Claude, use a Claude Docs document.

## Licenses

Code (including dsdos), labs and configuration are MIT ([`LICENSE`](LICENSE)). Everything under `docs/` is CC BY 4.0 ([`docs/LICENSE`](docs/LICENSE)). Do not copy text from sources whose license does not allow it; cite and summarize instead.
