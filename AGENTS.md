# AGENTS.md

Instructions for AI coding agents working on this repository. Humans follow the same rules.

This repository collects documentation, payload generators and labs on denial of service through deserialization. Read [`README.md`](README.md) first for the purpose and scope.

## Hard rules

These rules apply to everything you write here: documents, code, labs, commit messages, issues and pull requests.

1. **Only publicly documented techniques, and simple applications of them.** Do not write techniques, variants or payloads that are not already publicly documented, except those that a competent engineer would derive from a documented one. This includes issues, commit messages, pull request descriptions and review comments.
   - **Native serializers** (part of the runtime or its standard library, such as `ObjectInputStream`): the exception applies only where past reports give strong reason to expect that the maintainers won't fix the behavior.
   - **Third-party serializers:** the exception applies only to a simple application of a technique that is already publicly documented for the same serializer. Do not carry a technique over from another serializer.
   - Look for a public source first, including the bug tracker of the project. If there is none, mark the section with the card in [`templates/style-guide.md`](templates/style-guide.md#show-a-missing-source-in-a-card).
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
templates/                     Templates for new documents, and the style guide for terms (style-guide.md)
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
- Documents in both languages are checked with [textlint](https://textlint.github.io/): `npm ci && npm run lint` (or `lint:en` / `lint:ja`). The configurations are [`.textlintrc.en.json`](.textlintrc.en.json) and [`.textlintrc.ja.json`](.textlintrc.ja.json), and the required terms are in [`prh.en.yml`](prh.en.yml) and [`prh.ja.yml`](prh.ja.yml): for example 逆直列化 for deserialization, ハッシュ値 for a hash code, ハッシュテーブル for a hash table, 共有参照 for a shared reference, Set and Map for the collection types, and child-recursive な for a child-recursive method. The vulnerability class is 安全でないデシリアライゼーション (insecure deserialization), not 逆直列化攻撃. Add a term there before using it in a new way. Fix a finding by rewording; do not disable a rule to silence one. Two local rules in [`textlint-rules/`](textlint-rules/) keep lists and tables short: `list-size` limits the items of a list and the length of an item (300 characters in English, 170 in Japanese; reference lists are exempt), and `table-size` limits the rows, columns and cell length of a table. When an item or a cell is too long, write a paragraph or a subsection instead. The English documents follow the Google developer documentation style guide for spelling, word choice, and punctuation, including negation contractions (isn't, doesn't) and the serial comma (A, B, and C); the style guide records how it's checked. The Japanese configuration also follows the kanji and kana usage of Japanese official documents (公用文作成の考え方): formal nouns and auxiliary verbs are written in kana, for example こと, とき and していく, most adverbs and the conjunctions 及び, 並びに, 又は and 若しくは in kanji, for example 例えば, 全て and 既に, and kanji are limited to the jōyō list. Numbers counted with つ are written in Arabic numerals (1つ, 2つ), departing from 公用文作成の考え方, numbers of four or more digits take commas, and the plain style uses である, not だ. [`templates/style-guide.md`](templates/style-guide.md) lists which rules of 公用文作成の考え方 textlint checks and where this repository departs from it. Loanwords in katakana drop the final long vowel mark of a word of three or more morae (サーバ, ワーカ, but キー, エラー), never use ヴ, and use small kana only as 外来語の表記 allows; the local rule `katakana-orthography` checks this, and [`templates/style-guide.md`](templates/style-guide.md) explains why. In Japanese, list items and table cells are written in the plain style (常体, checked by `preferInList` and the local rule `no-desumasu-in-table`), and the body text in the polite style. More local rules apply: `code-span-boundary` warns, in both languages, about inline code that touches a letter, a digit, or a dash (`try`–`catch`, plurals such as `HashSet`s), `pointing-back` rejects 上述, 前述, 上記, and と変わりません without a link to what they point to, `sentence-hints` warns, without failing the lint, about sentence patterns that the Japanese writing rules leave to review (two topic は in a sentence, 以下 that doesn't point to a figure, table, or list, たら and れば in one sentence, a comma before a short predicate, 倍 or 程度 after something other than a number, など or 例えば at the start of a section that has subsections, a bare ルート, dsdos without a link, a sentence that starts with 同じ, the same noun twice close together in a sentence, and 止まる or 止める next to a payload or a technique), `list-item-period` rejects 「。」 at the end of every list item, `no-taigendome` rejects body sentences that end with a noun (体言止め; headings, lists and tables are exempt), and `banned-words` rejects vague connectives such as そうすれば (name what the previous sentence did instead), unfamiliar jargon such as 計装 (say what is inserted), 前任/後継 for graph neighbors (say which object refers to which), and, in the Java documents of Turtles all the way down, general words such as セキュリティ例外 for a named exception (write `SecurityException`). Words that judge or dramatize, such as 陥る, 狙う, はるかに, exploit (unless the attacker is the subject) and cheap, are rejected in both languages; say what happens instead, as the Neutral wording section of [`templates/style-guide.md`](templates/style-guide.md) lists.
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

Use the terms in [`templates/style-guide.md`](templates/style-guide.md). It lists, for each concept, the variants to avoid, the term of the specification or official documentation, the term to use and why. Prefer the official term; where this repository deviates, record the reason there. Add a row before introducing a term for a concept that already has one.

### Writing style

- **Write prose, not tables.** A table invites one short verdict per cell and loses the conditions. Use tables only for genuinely tabular facts.
- **Name countermeasures with verb phrases**, such as "Limiting the time" (時間を制限する), not noun phrases.
- **Mitigation is a discussion, not a verdict.** For each countermeasure, first describe what it does and what it stops, then what it does not stop and under which conditions it breaks; a subsection that opens with its limits leaves the reader without the measure. Do not label a countermeasure simply "effective" or "ineffective". Where a countermeasure stops the technique but not a related one (for example, a depth limit against a self-containing cycle on a runtime without a fixed stack), say so in a `> **Note:**` block.
- **Technique pages stay runtime-neutral.** Describe the mechanism and each countermeasure in terms of the requirements; put runtime classes, APIs and measurements on the realization page. Name runtime-neutral concepts in runtime-neutral words, for example "reaches the limit of the stack" rather than `StackOverflowError`. Where a technique works with several methods, present the common one (such as hashing) as an example, not as the definition.
- Use diagrams where they are clearer than prose, for example for an object graph. Draw them as SVG files next to the document and embed them as images (`![...](graph.svg)`). Draw nodes as circles with minimal labels (for example `r` for the root and `n` with a subscript `i,j`), without level labels, and let the layout carry the structure; where the order of traversal matters, lay the graph out so that it reads in that order. Keep the labels short and in English: diagrams are not translated, and the Japanese document embeds the same file. Support dark mode with a `prefers-color-scheme` media query inside the SVG.
- Introduce every code block, table and figure in the text, and never put one, or a subheading, directly after a heading: a section starts with a sentence, which for a section with subsections says what they cover (checked by the local textlint rule `no-block-after-heading`).
- Start every paragraph with its conclusion, so that the first sentences of the paragraphs alone summarize the section (paragraph reading). Keep one topic per paragraph: where a paragraph moves on to another point, such as from a mechanism to its observation, start a new one. Split long discussions, such as the measures under Mitigation, into subsections. Where paragraphs of a subsection each discuss one option, start each with the option's name in bold.
- State specified behavior in the present tense, with a source. Write a result of an experiment so that it reads as one ("In a test on Java 21, ...", 「Java 21 で検証したところ…」), not as a statement of how the runtime behaves; in runtime and serializer documents, use such a result only to support a statement, and link to the example or lab that reproduces it where that helps.
- Mention runtime or library versions only where behavior differs, and only next to the behavior in question.
- **Explain the concept, not the tool.** Describe the mechanism in terms of the graph, the classes, and the methods that deserialization reaches. Don't explain it through dsdos parameters, their values, or their syntax (such as `trampoline`, `cycle=self`, or `method:gadget` chains): those belong in Reproduction, which maps them to the concepts already explained. Elsewhere, mentioning that dsdos offers a choice is a separate, secondary sentence with a link. The local rule `tool-in-reproduction` checks the syntax; [`templates/style-guide.md`](templates/style-guide.md#concepts-before-the-tool) has examples.
- **Follow the Japanese writing rules** in [`templates/style-guide.md`](templates/style-guide.md#japanese-writing) and check every one of them before a Japanese document goes to review. In short: name the thing instead of pointing back with その, この, それ, or これ; make a process or an actor the subject, not a bare 再帰, 循環, or 計算; say whose point of view a sentence takes and what follows from a difference; explain toward the conclusion and name an order with standard terms such as 深さ優先; give figures unique labels and numbered arrows where the order matters; keep runtime-specific behavior out of general statements; and lead a summary with what makes the technique a denial of service. `banned-words` checks the patterns of these rules for the documents listed in its `paths` options; add a document there when it is revised.
- Reproduction steps are short: the `generate` / `test` commands and which lab to use. Do not write step-by-step tutorials.
- Where a measurement or a mitigation needs code beyond dsdos (for example, a woven runtime), put that code in `examples/<runtime>/<example>/` and link to it from the section that reports the result.

### Links

- Cite sources by number instead of repeating authors and titles in the text: list them as a numbered list under References and link the number to that section, `[[2]](#references)` (`[[2]](#参考文献)` in Japanese). The site build points such a link to the numbered entry and highlights it; a number with no entry in the list fails the build. Name an author in the text only where it matters, such as who published or analyzed a technique first.
- Attach a citation number to the sentence that the source supports, not to a nearby claim it doesn't support. Where many have made a point, don't present the one cited source as its discoverer (X などが指摘しているように). The reviewer opens every cited source and checks it against its sentence.
- For the contracts of standard classes (what a method must do), cite the API documentation, such as the Javadoc, first; cite source code for what an implementation does.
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

The writer of a document reads it with the context it was written in, and misses what a reader without that context stumbles on. So every changed document gets an independent review before it goes to the maintainer:

1. **Start a fresh reviewer.** An agent starts a new subagent that doesn't inherit the conversation (for example, a general-purpose agent, not a fork), and passes it only [`templates/style-guide.md`](templates/style-guide.md), this file's Writing style section, and the paths of the documents to review. It passes one language only: the Japanese text and its English source go to separate reviewers, and neither is told that the other exists, because a reader who can look up an unclear sentence in the other language no longer notices that it's unclear. It doesn't pass the history of the change, the review comments that led to it, or its own explanation of what the text means. A human reviewer does the same by reading the documents cold.
2. **Ask what the reviewer couldn't understand.** Before looking for rule breaks, the reviewer reads the text once and reports every sentence that it couldn't understand, had to read twice, or could read in more than one way, and what it would need to know. It doesn't guess the meaning and move on. Such a sentence is a defect of the text, not of the reader, so rewrite it even when the reviewer's guess was right. Then the reviewer lists the headings with the first sentence of every paragraph under them, reads only that list, and reports every first sentence that doesn't state the conclusion of its paragraph, and every section whose first sentences don't show why the section is there or how it belongs to the heading above it.
3. **Ask for three lists.** The reviewer reports (a) every place that breaks a rule of the style guide, with the rule, (b) every expression that reads unnaturally, is ambiguous, or is logically unclear, even when no rule covers it, and (c) proposals for permanent changes to the style guide or the lint rules that would have caught those findings. Each finding of (a) and (b) names the file, the line, the text, the problem, and a rewrite.
4. **Apply the findings, not the proposals.** Fix the sentences of step 2 and the findings of (a) and (b) in the documents, or note why a finding is wrong. After the fixes, repeat step 2 with another fresh reviewer until it reports no sentence that it misunderstood. This applies to the English text as much as to the Japanese: the maintainer reads only the Japanese, so for the English this review is the only one. Don't change the style guide, the lint rules, or this file on the strength of (c): list the proposals for the maintainer, who decides which become rules. Write each proposal so the maintainer can decide on it without the review at hand: the wording of the rule to add, the background (the finding it came from, with before-and-after text from the document), the purpose (what it prevents), how it's checked (lint or review), and its side effects such as false positives. Put the proposals in a commentable document too, with a summary table first.
5. **Hand the result to the maintainer as a document they can comment on**, not as quotations in a chat or a pull request comment. Where the maintainer works with Claude, write the reviewed Japanese text into a Claude Docs document and give the link; the maintainer comments there.

## Licenses

Code (including dsdos), labs and configuration are MIT ([`LICENSE`](LICENSE)). Everything under `docs/` is CC BY 4.0 ([`docs/LICENSE`](docs/LICENSE)). Do not copy text from sources whose license does not allow it; cite and summarize instead.
