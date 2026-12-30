# スタイルガイド

`docs/`、`README.md`、`README.ja.md` を書くときの規則をまとめる。リポジトリの構成、文書の種類ごとに何を書くか、サイトのビルドの制約は [`AGENTS.md`](../AGENTS.md) が定める。ここは文と語の書き方を定め、レビューの手順と観点は [`review/`](review/README.md) が定める。このディレクトリは公開サイトには含まれない。

## モジュール

規則は、レビューで1人の読み手が一度に確かめられる単位でファイルに分ける。各規則には ID を振り、Lint のメッセージとレビューの指摘はこの ID で規則を指す。

| ID | ファイル | 扱うこと | 対象 |
|---|---|---|---|
| T | [terms.md](terms.md) | 用語の選び方と用語表、定義、1つの物に1つの名前 | 両言語 |
| N | [ja-notation.md](ja-notation.md) | 表記：漢字と仮名、カタカナ、数字と単位、記号、文体、コード書式 | 日本語 (コード書式は両言語) |
| S | [ja-sentence.md](ja-sentence.md) | 文：指示語、主語、主題、条件、読点、繰り返し、接続詞、量の言い方 | 日本語 (言語が許す範囲で英語にも) |
| W | [neutral.md](neutral.md) | 評価や誇張を含まない語 | 両言語 |
| E | [en.md](en.md) | 英語の表記と語法 (Google developer documentation style guide) | 英語 |
| K | [structure.md](structure.md) | 構成：節、段落、リスト、表、図、リンク | 両言語 |
| C | [content.md](content.md) | 技術的内容：一般と処理系固有の区別、量と測定、対策の書き方、概念と道具 | 両言語 |
| R | [citations.md](citations.md) | 出典の付け方 | 両言語 |

## 規則の書き方

各規則は `### <ID> <見出し>` で始め、次の順に書く。

1. **原則**：何をするかを1文で述べ、理由を続ける。似た規則は1つの原則にまとめ、個別の場合は原則の下に例として挙げる。
2. **例**：「避ける」と「書く」の表。レビューで出た実際の文を使う。
3. **検査**：`検査：` で始まる1行。Lint で確かめる部分はルール名を、確かめない部分は「レビュー」と書く。Lint で一部だけを確かめる場合は、どこまでを Lint が確かめるかを書く。

規則の ID は付け直さない。規則を廃止したときは見出しを残して「廃止」と書き、移した先の ID を書く。

## 改稿済みの文書

日本語の文の規則 (S) と、グラフと再帰の用語 (T-4) の Lint は、規則に沿って改稿した文書だけに掛ける。ほかの文書は [#22](https://github.com/63n0/Deserialization-DoS/issues/22) で順に改稿する。改稿した文書は、[`.textlintrc.ja.json`](../.textlintrc.ja.json) の次の4か所に同じパスを加える。`npm run lint:config` は4か所が一致しているかを確かめる。

- `banned-words` の `scopes.revised`
- `sentence-hints` の `paths`
- `pointing-back` の `paths`
- `undefined-compound` の `paths`

## Lint との対応

Lint のルールは、報告するメッセージの末尾に規則の ID を付ける (`(S-1)`)。`banned-words` の各項目は `rule` に ID を持つ。`npm run lint:config` は、`banned-words` の全ての項目が ID を持ち、その ID の規則がこのディレクトリにあることを確かめる。

規則を加える、変える、廃止する手順は [`.claude/skills/add-style-rule`](../.claude/skills/add-style-rule/SKILL.md) にある。

## 出典

公式の語と表記は、次の文書から採った。

- **Java (英語)**：OpenJDK のソースにある `java.io.ObjectInputFilter` と `java.io.ObjectInputStream` の Javadoc、及び Java SE Core Libraries のガイド *Serialization Filtering* (<https://docs.oracle.com/en/java/javase/21/core/serialization-filtering1.html>)
- **Java (日本語)**：Java SE 21 の日本語 API ドキュメント (<https://docs.oracle.com/javase/jp/21/docs/api/>) とガイド「シリアライズ・フィルタリング」(<https://docs.oracle.com/javase/jp/21/core/serialization-filtering1.html>)。Oracle の日本語文書は互いに一致せず、API ドキュメントは直列化復元、ガイドはデシリアライズと書く
- **手法**：Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017 (<https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>)
- **英語の語法**：Google developer documentation style guide (<https://developers.google.com/style>)。Vale 用の `Google` パッケージ (<https://github.com/errata-ai/Google>) の規則を textlint に移した
- **日本語の表記**：公用文作成の考え方 (2022、<https://www.bunka.go.jp/seisaku/bunkashingikai/kokugo/hokoku/pdf/93731901_01.pdf>) と、その基になる常用漢字表、外来語の表記などの内閣告示
