# Style guide

This guide fixes the terms used in `docs/`, `README.md`, and `README.ja.md`, and records why each was chosen. It complements [`AGENTS.md`](../AGENTS.md), which states the rules for structure and style; it isn't part of the published site. Where a term is also enforced by textlint, the rule lives in [`prh.en.yml`](../prh.en.yml) or [`prh.ja.yml`](../prh.ja.yml); add it there too when it can be checked mechanically.

The tables list, for each concept, the variants to avoid, the term the specification or official documentation uses, the term this repository uses, and the reason. Where this repository deviates from the official term, the reason says why. Add a row before using a new term for a concept that already has one, or a term that an official document translates differently.

## Sources

The official terms below were taken from these documents:

- **Java (English)**: the Javadoc of `java.io.ObjectInputFilter` and `java.io.ObjectInputStream` in the OpenJDK source, and the Java SE Core Libraries guide, *Serialization Filtering* (<https://docs.oracle.com/en/java/javase/21/core/serialization-filtering1.html>).
- **Java (Japanese)**: the Japanese Java SE 21 API documentation (<https://docs.oracle.com/javase/jp/21/docs/api/>) and the Japanese guide, シリアライズ・フィルタリング (<https://docs.oracle.com/javase/jp/21/core/serialization-filtering1.html>). Oracle's Japanese documents aren't consistent with each other: the API documentation says 直列化復元, the guide デシリアライズ.
- **Techniques**: Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017 (<https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>).
- **English usage**: the Google developer documentation style guide (<https://developers.google.com/style>), with American spelling as it prescribes. Its rules are encoded for the Vale linter in the `Google` package (<https://github.com/errata-ai/Google>); the rules ported to textlint follow that package.
- **Japanese orthography**: 公用文作成の考え方 (2022, <https://www.bunka.go.jp/seisaku/bunkashingikai/kokugo/hokoku/pdf/93731901_01.pdf>) and the Cabinet notices it builds on, such as 常用漢字表 and 外来語の表記.

## English

These terms apply to the English documents.

| Avoid | Official term | Use | Why |
|---|---|---|---|
| process-wide filter, global filter | JVM-wide filter (Javadoc) | JVM-wide filter | Official term |
| per-stream filter, a filter set on a stream | stream-specific filter (Javadoc, guide) | stream-specific filter | Official term; "set on a stream" stays where it describes the act of setting one |
| pattern (for the whole string), element (for one entry) | string of patterns, pattern string; pattern for one entry (`Config.createFilter`) | pattern string for the whole, pattern for one entry | Official term |
| serial filter factory | filter factory, serial filter factory (Javadoc) | filter factory | Shorter of the official terms |
| (for `maxrefs`) number of references | maximum number of internal references (`Config.createFilter`) | internal references, explained as objects and back-references | Official name, with what is counted |
| back reference | back reference, back-reference (Javadoc, both) | back-reference | One of the official spellings, used consistently |
| class-descriptor | class descriptor (Javadoc) | class descriptor | Official term |
| hashcode, hash-code | hash code (Javadoc) | hash code; `hashCode()` only for the method | Official term |
| classpath | class path (Oracle documents) | class path | Official term |
| whitelist, blacklist, reject-list | allow-list, reject-list (guide) | allowlist, denylist | Technique pages are runtime-neutral and use the general terms; avoid whitelist and blacklist |
| deserialisation filter | deserialization filter (Javadoc), serialization filter (guide, JEP 290) | serialization filter | Official, as in the guide and JEP 290 |
| self-recursive, recursive method (for the requirement) | child-recursive method (Evil Pickles) | child-recursive method | Term of the paper that defines the requirement |
| entry, callback (for the requirement) | trampoline (Evil Pickles) | trampoline | Term of the paper |
| shared graph | many-to-many pattern (Evil Pickles) | many-to-many pattern | Term of the paper |
| language, platform | — | runtime | Repository term: a language implementation with its standard library |
| endpoint (for any input) | — | entry point | Repository term: any place where untrusted data reaches a deserializer |

## Japanese

These terms apply to the Japanese documents. The Japanese term for a concept above follows the English choice unless a row here says otherwise.

| 避ける語 | 公式の語 | 使う語 | 理由 |
|---|---|---|---|
| デシリアライズ、デシリアライゼーション、直列化復元 | 直列化復元 (Javadoc)、デシリアライズ (ガイド) | 逆直列化 | 公式の文書間で揺れているため、リポジトリで1つに決めた (prh) |
| シリアライズ | 直列化 (Javadoc)、シリアライズ (ガイド) | 直列化 | 逆直列化と対にする (prh) |
| 逆直列化攻撃 | Insecure Deserialization (OWASP) | 安全でないデシリアライゼーション | 脆弱性の分類名として定着した語 (prh) |
| シリアライザー、デシリアライザ | — | シリアライザ | 読み書きの両方を担う部品の名前 (prh) |
| ハッシュコード、ハッシュ・コード | ハッシュ・コード (Javadoc) | ハッシュ値 | 一般的な技術用語。メソッド名 `hashCode()` と区別できる (prh) |
| ハッシュ表 | ハッシュ表 (Javadoc) | ハッシュテーブル | 一般的な技術用語 (prh) |
| 集合、セット、マップ | セット、マップ (Javadoc) | Set、Map | インタフェース名と一致させる (prh) |
| 共有された参照 | — | 共有参照 | 用語として固定する (prh) |
| バック参照、逆参照 | 後方参照 (Javadoc) | 後方参照 | 公式の語 |
| クラスディスクリプタ | クラス記述子 (Javadoc) | クラス記述子 | 公式の語 |
| オブジェクト・グラフ | オブジェクト・グラフ (Javadoc) | オブジェクトグラフ | 公式の語。中黒は使わない |
| プロセス全体のフィルタ | JVM全体のフィルタ (Javadoc、ガイド) | JVM全体のフィルタ | 公式の語 |
| ストリームごとのフィルタ、1つのストリームのフィルタ | ストリーム固有のフィルタ (Javadoc、ガイド) | ストリーム固有のフィルタ | 公式の語 |
| 要素 (パターンの1項目として) | パターンの文字列、一連のパターン | 全体はパターン文字列、1項目はパターン | 公式の語 |
| フィルタ・ファクトリ | フィルタ・ファクトリ (Javadoc) | フィルタのファクトリ | 公式の語。中黒は使わない |
| 参照の数 (`maxrefs`) | 内部参照の最大数 (`Config.createFilter`) | 内部参照数 | 公式の語。何を数えるかを併記する (prh) |
| 否認 | 否認済 (`Status`)、拒否 (ガイド) | 拒否 | ガイドの語 |
| ホワイトリスト、ブラックリスト | 許可リスト、拒否リスト (ガイド) | 許可リスト、拒否リスト | 公式の語 |
| アイデンティティ | 参照の同一性 (Javadoc) | 同一性 | 公式の語 |
| 割込み | 割込み (Javadoc) | 割り込み | 送り仮名の付け方の本則に従う |
| 上書き (メソッドについて) | オーバーライド (Javadoc) | オーバーライド | 公式の語 |
| 子再帰的な | — | child-recursive な | 論文の語を訳さない (prh) |
| 計算量 (処理の総量として) | — | 処理量 | 計算量は計算量理論の語と紛らわしい |
| 他の | — | ほかの | 公用文作成の考え方 (法令に倣い「外・他」は仮名で書く) |
| インターフェース | インタフェース (Javadoc) | インタフェース | 公式の語。長音の方針 (下記) にも合う |
| ワーカー、サーバー、メモリー | — | ワーカ、サーバ、メモリ | 長音の方針 (下記) |

## Katakana

Loanwords follow 外来語の表記 (1991 Cabinet notice) for small kana and 公用文作成の考え方 for ヴ, but deviate from both for long vowel marks. The local textlint rule [`katakana-orthography`](../textlint-rules/katakana-orthography/index.js) checks all three, and prh checks the long vowel marks inside compounds.

**Small kana** appear only in the combinations of the first and second tables of 外来語の表記, such as ファ, ティ, ジェ, and ウェ (ミドルウェア). 公用文作成の考え方 prefers the first table and doesn't use combinations outside the two tables.

**ヴ** isn't used; the バ row is written instead. 公用文作成の考え方 allows ヴ under the second table but asks that it not be used without need, since Japanese rarely pronounces it.

**Long vowel marks** at the end of a word of three or more morae are dropped: サーバ, ワーカ, フィルタ, メモリ, ライブラリ. Words of one or two morae keep them: キー, エラー. A mora is a kana other than a small ァィゥェォャュョ, and ー, ッ, and ン each count as one. 外来語の表記 and 公用文作成の考え方 write the mark (コンピューター, カテゴリー); this repository drops it instead, as the Japanese Java SE documentation does and as has long been common in technical writing, so that the terms match the official Java terms (フィルタ, ファクトリ, インタフェース). Exceptions are listed in the rule's `allow` option with a reason:

| Word | Why it keeps the mark |
|---|---|
| ラッパー | ラッパ reads as the trumpet |

Loanwords are written without a middle dot (オブジェクトグラフ, not オブジェクト・グラフ).

## Neutral wording

The documents describe what a runtime or a payload does, not how the writer feels about it. Words that judge, dramatize, or attribute intent are replaced with what happens, and the most common ones are rejected by `banned-words` in both configurations. Words that name a technical state stay, even when they sound strong: the stack overflows (あふれる), a resource is exhausted (使い切る, 枯渇, exhausts), the operating system kills a process, the JVM terminates abnormally (異常終了), and data is legitimate (正当な). 実際に (actually) and 際限なく also stay, because they contrast a nominal limit with what the computation does.

| Avoid | Use instead | Note |
|---|---|---|
| 陥る | 〜になる、〜の状態になる | |
| 尽きる | 枯渇する | |
| 悪用する | 利用する | Allowed when the attacker is the subject of the sentence (攻撃者は〜を悪用します) |
| 奪う | 窃取する, or the result (使えないようにする) | |
| 狙う | 対象にする | |
| 巻き込む | Who is affected and how (その利用者のリクエストも制限される) | |
| 本当に、やはり、さえ | Drop them, or use も | 押さえる isn't matched |
| はるかに | Drop it, or give the numbers | |
| 安価 | What the operation does (保存した値を返すだけ) | |
| 役に立つ、役立つ | What it can or can't do (使える、止められない) | |
| 壊す | What changes (動作を変える) | 壊れる (for corrupted data) and 破壊 aren't matched |
| 奥深く | A concrete description (深く再帰している) | |
| 頼る、耐える | What stops what (タイムアウトで止める、変形を加えたペイロードも止める) | 信頼 and 依頼 aren't matched |
| 問題はありません、問題になりません | What isn't affected (結果に影響しない) | この問題 and similar nouns stay |
| exploit (the technique exploits ...) | uses, relies on | Allowed when the attacker is the subject |
| cheap | What the operation does (returns the stored value) | |
| far fewer, far smaller, far below | Drop far, or give the numbers | |
| help, harm | What the measure stops, bounds, or affects | |

## Japanese writing

The rules below come from reviews of the Japanese documents. Each rule says what to do, why, and gives an example from a reviewed draft. Check every rule before a Japanese document is opened for review: the reviewer reads the Japanese text first, and a finding that a rule covers shouldn't have to be made again. The check is done by a reviewer without the context of the change, as [Reviewing documents](../AGENTS.md#reviewing-documents) in AGENTS.md describes; new rules come from that reviewer's proposals once the maintainer accepts them. The rules apply to the English documents too where the language allows it, for example in naming the subject and in the order of an explanation.

The rules that a pattern can check are enforced by `banned-words` in [`.textlintrc.ja.json`](../.textlintrc.ja.json), for the paths listed in each entry's `paths` option. The documents written before these rules don't follow them yet; when a document is revised, add its path to the `paths` of every entry, and fix what the rules report. The other rules are left to review.

### Name the thing instead of pointing back to it

Don't refer to something in an earlier sentence or clause with a demonstrative (その, それ, そのような). Repeat the noun, or a shorter noun for the same thing. A demonstrative makes the reader search for what it points to, and in technical text the nearest candidate is often the wrong one. Demonstratives whose target is clear without searching are fine: ここでは and ここで to set the scope of a passage, そのまま, その後, このリポジトリ, and この with a noun that names the thing, when the sentence before has only one candidate (このメソッド, この対策). Prefer この to repeating a long modifier. A document isn't called ページ at all; see [Call a document by its title](#call-a-document-by-its-title).

| Avoid | Write |
|---|---|
| そのペイロードは、自分自身を含む List を Map のキーにしたものです。 | 論文のペイロードは、自分自身を参照する List を `HashMap` のキーにしたものです。 |
| そのような計算を呼び出すシリアライザでは | ハッシュ計算を呼び出すシリアライザでは |
| その場合に影響を左右するのは、アプリケーションがそのエラーをどう扱うかです。 | サービス拒否になるかどうかは、アプリケーションが `StackOverflowError` をどう扱うかで決まります。 |
| シリアライザは、…メソッドを呼び出す場合があります。攻撃者は、シリアライザが呼び出すメソッドを起点に、… | シリアライザは、…メソッドを呼び出す場合があります。攻撃者は、このメソッドを起点に、… |

そのため and このため are conjunctions, not demonstratives in this sense, and are fine; see [Use conjunctions and particles in one meaning](#use-conjunctions-and-particles-in-one-meaning).

Checked by `banned-words` for その and それ; そのまま, その後, そのため, and それぞれ aren't matched. Other demonstratives (これ, そう, こうした, and この with more than one candidate) are left to review, because a pattern can't tell what they point to.

〜と同じです, 同じ点, 同じ再現で, 前者, and 後者 point back the same way: they leave the reader to look up what is the same, or which one is meant. Say what is the same, or name the thing. 〜と同じく followed by the statement itself in the same sentence is fine.

| Avoid | Write |
|---|---|
| SerialDOS と同じです。Turtles all the way down では更に… | SerialDOS と同じく、コレクションのメソッドは要素の同じメソッドを呼びます。Turtles all the way down では更に… |
| 同じ再現で、ハンドラが… | `examples/java/stack-overflow-handling` の再現で、ハンドラが… |

Checked by `banned-words`.

Don't use 自分自身 or 自身 away from its subject, or in a sentence with more than one candidate subject. Name whose self it is (コレクション自身, List 自身). 自分自身を参照するコレクション, where the subject is next to it, is fine.

| Avoid | Write |
|---|---|
| 100 万文字の文字列と自分自身を参照する List | 100 万文字の文字列と List 自身とを参照する List |

Left to review.

A count that a reader can't take at face value is defined where it first appears: write what is counted and who counts it (フィルタが `maxrefs` と比べる参照数), then use the short name. Add a qualifier such as 内部 only when the page uses two counts of the same name; a bare 内部参照数 doesn't tell the reader what 内部 means.

Left to review.

### Link what 上述 and 前述 point to

When 上述, 前述, 上記, or (の場合)と変わりません points back to something, put a link to the section it means in the same sentence ([増幅](#増幅)で述べた測定結果). Where no link is possible, name the thing instead. These words make the reader search the page, for the same reason as その and この; a link ends the search without making the sentence longer. A sentence with a link, such as SerialDOS の場合と変わりません ([時間を制限する](…)を参照), is fine.

| Avoid | Write |
|---|---|
| 上述の測定結果のとおり増幅されます。 | [前述](#増幅)の測定結果のとおり増幅されます。 |
| 時間の制限が働く条件は SerialDOS の場合と変わりません。 | 時間の制限が働く条件は SerialDOS の場合と変わりません ([時間を制限する](../serialdos/README.ja.md#時間を制限する)を参照)。 |

The local rule `pointing-back` reports a sentence with one of these words and no link.

### Don't repeat a noun within a sentence

Don't use the same noun twice in one sentence. Fold the second occurrence into a modifier (追加する要素のハッシュ値を求めます). Japanese would usually avoid the repetition with a demonstrative, but その is rejected here, as [Name the thing instead of pointing back to it](#name-the-thing-instead-of-pointing-back-to-it) explains, so restructure the sentence instead.

| Avoid | Write |
|---|---|
| 要素を追加するときに要素のハッシュ値を求めます。 | 追加する要素のハッシュ値を求めます。 |
| トランポリンのクラスとノードのクラスのどちらか | トランポリンとノードのどちらかのクラス |

The local rule `sentence-hints` warns, as a hint for review, about the same standalone noun twice within 12 characters of a sentence; a noun inside a compound such as ハッシュ値 isn't counted. A parallel that needs the noun twice for clarity can stay.

### Don't open a sentence with 同じ

Don't start a sentence with 同じ to point to something in the previous sentence. Use この, 同, or 当該 instead, as Japanese usually does. 当該 points to something the previous sentence singled out (当該のクラス). この still names the thing it points to (この検証の環境), as [Name the thing instead of pointing back to it](#name-the-thing-instead-of-pointing-back-to-it) asks.

| Avoid | Write |
|---|---|
| 同じ処理系で、… | この検証の環境で、… |
| 同じクラスを許可リストから外すと、… | 当該のクラスを許可リストから外すと、… |

The local rule `sentence-hints` warns about a sentence that starts with 同じ and suggests この, 同, and 当該.

### Make a process or an actor the subject, not an abstract noun

Don't make an abstract noun such as 再帰, 循環, or 計算 the bare subject of a sentence. Write the process (再帰処理, 再帰呼び出し, ハッシュ計算), or the actor that does something (メソッド, 処理系, シリアライザ, 攻撃者). A bare abstract noun hides who does what, and the reader can't tell which computation or which structure is meant.

| Avoid | Write |
|---|---|
| 再帰は数ミリ秒でスタックの上限に達して止まります。 | 再帰呼び出しはスタック上限に達して止まります。 |
| 循環は、ほかのペイロードの増幅器にもなります。 | 自分自身を参照するコレクションは、ほかのペイロードの処理量も増幅します。 |
| 計算はエラーで終わります。 | ハッシュ計算はエラーで終わります。 |

The same holds for nouns such as 増幅, 逆直列化, 文法, and 入力点. After writing a sentence, read its subject and predicate alone (X が Y する) and check that X really does Y. Use a causative (〜させる) only when the subject makes another actor do something.

| Avoid | Write |
|---|---|
| 逆直列化は参照を深さ優先で復元するので | ストリームを先頭から読むシリアライザは参照を深さ優先で復元するので |
| 増幅は、同じ増幅対象の部分グラフを持つ2つのペイロードで確かめます。 | 増幅を確かめるには、同じ増幅対象の部分グラフを持つ2つのペイロードを送ります。 |
| 攻撃者は、…増幅対象の部分グラフを格納させます。 | 攻撃者は、…増幅対象の部分グラフを置きます。 (the attacker builds the payload, so nothing is made to act) |
| ペイロードが増幅するのは `hashCode()` です。 | ペイロードで増幅できるのは `hashCode()` の処理量です。 |

Checked by `banned-words` for 再帰, 循環, and 計算 followed by は, が, or も, for 逆直列化 and 文字列化 followed by は or が, and for 増幅 followed by は or が at the start of a sentence or clause. The other nouns, the subject–predicate check, and causatives are left to review.

### Call one thing by one name

Once something is called by the name of a kind (ペイロード, ルート, 循環, コレクション), keep that name in the paragraph. Switching to another kind's name makes the reader think a second thing was introduced.

| Avoid | Write |
|---|---|
| 2つのペイロードを送ります。1つは…コレクションを参照するルート、もう1つは… | 2つのペイロードを送ります。1つはルートの下に…コレクションを置いたペイロード、もう1つは… |

A table and the text around it call the same quantity by the same name: a column 循環経路上のノード数 and a sentence 循環経路上のコレクションを 100 個 make the reader look for a second quantity. Across the sections of a page, two names for related things can be right when each section's context makes clear what it means, for example ノード in a general explanation and コレクション in a section about Java collections; the reviewer judges from the text.

Left to review.

### Define a page-specific term before its first use

A word used in a meaning of the page's own (ノード, 増幅対象の部分グラフ) is defined in the sentence where it first appears or in an earlier one. A reader who meets the word before its definition fills in a meaning of their own.

| Avoid | Write |
|---|---|
| …は、自分自身を参照するノードを逆直列化させ、…攻撃手法です。ノードは、…オブジェクトで、… | …は、自分自身を参照するオブジェクトを逆直列化させ、…攻撃手法です。…オブジェクトを *ノード* と呼びます。 |

A word that is neither in the term tables nor in an official document counts as page-specific. The number of words in a compound doesn't decide whether it needs a definition: 循環経路上のノード数 is long but defined, and 重い要素 was short but vague.

The local rule `undefined-compound` warns, without failing the lint, about a run of three or more nouns that the page doesn't define with *…* と呼びます and that isn't in its `allow` option or in `prh.ja.yml`. The warning is a prompt for the review: define the word, rewrite it, or add an ordinary compound to `allow`.

Define a page-specific term in one place only, and use it without a definition after that. A second definition in other words makes the reader wonder whether it is a second notion. A section far from the definition can link to it instead.

| Avoid | Write |
|---|---|
| 概要で「…部分グラフを *増幅対象の部分グラフ* と呼びます」、増幅の節で再び「…を増幅対象の部分グラフと呼びます」 | 定義は概要の1か所だけにし、増幅の節は「増幅対象の部分グラフになるのは、…」と使うだけにする |

Left to review: the lint can count *…* と呼びます, but not a definition in other words.

### Say whose point of view a sentence takes

Write each sentence so that the reader can tell who needs, does, or observes what it says. A sentence that only states a condition and an outcome (〜だけなら〜済みます) leaves the reader guessing whether it describes the attacker, the application, or the runtime.

| Avoid | Write |
|---|---|
| 循環だけなら共有参照は要らず、処理も少なく済みます。 | 攻撃者は、共有参照のないペイロードで循環を作れます。循環だけのペイロードでは、ハッシュ計算の処理量はスタック上限までの再帰呼び出しの分だけです。 |

Left to review.

### State the consequence, not only a difference

Don't end a point with 異なる, 左右する, or 影響する alone. Say what follows from the difference for the reader. Otherwise the reader knows that something differs but not why it matters.

| Avoid | Write |
|---|---|
| このエラーは、不正な形式のストリームに対してシリアライザが報告するエラーとは異なります。 | 不正な形式のストリームのエラーだけを捕捉するハンドラは、`StackOverflowError` を捕捉しません。 |

Left to review.

### Explain toward the conclusion

Explain a mechanism in the order that leads to the point the section makes. Don't start from what doesn't change or from a negation when the point is what does happen.

| Avoid | Write |
|---|---|
| 循環を長くしても、再帰が通るコレクションの数が変わるだけです。 | 循環を作るにはコレクションが1つあれば足り、オブジェクトグラフは浅いままです。それでも再帰呼び出しは、スタック上限に達するまで続きます。 |

Left to review.

### Explain an order with the standard terms and the figure

Where the order of processing matters, name it with the standard term (深さ優先, 先に格納された要素から) and show it in the figure, for example with numbered arrows. Don't describe the order only in prose such as 書かれたとおりに再構築される.

| Avoid | Write |
|---|---|
| 循環の最後のコレクションから最初のコレクションへの参照は書かれたとおりに再構築されるので、`r` がハッシュ値を求める時点では循環は閉じています。 | 逆直列化は参照を深さ優先で復元します。`r₂` が要素 `n₁` のハッシュ計算を呼ぶのは、`n₁` より下の参照を全て復元した後で、図の番号 4 の後方参照も復元済みです。 |

Left to review. The figure rules are in [Figures and symbols](#figures-and-symbols).

### Figures and symbols

A figure doesn't use the same label for two nodes, even in two separate graphs: a reader who sees `r` twice can't tell which one the text means. A sentence doesn't repeat one symbol in two roles (`n` のハッシュ計算は `n` で同じ計算を呼び); name the role of the second occurrence instead (要素として自分自身のハッシュ計算を呼び出す). Arrows mean 参照する, and the text says so; where the order of processing matters, the arrows carry numbers in that order. A cycle through other nodes is described by the nodes it passes (`n₂` と `n₃` を仲介して自分自身を参照する).

Each figure's text states what its arrows, numbers, and dashed arrows mean, even when an earlier figure used the same key: readers often reach a section through a link and haven't read the earlier figure. The numbers in a figure stand for one order only, such as the order in which the serializer restores the references. When the text uses them for another order, such as the order in which a method follows the references, it says that the two orders coincide in that figure.

Introduce a figure with one sentence, 以下の図は、…を示します。, then place the figure, then explain its labels, arrows, and numbers after it. A term that names a part of the figure, such as トランポリン, is defined in that explanation. The reader then doesn't have to remember a key before seeing what it describes.

| Avoid | Write |
|---|---|
| 次の図に2つの例を示します。左のノード s は…。矢印は参照を…。ルートの r₁ と r₂ はトランポリンです。(figure) | 以下の図は、自分自身を参照するノードの2つの例を示します。(figure) 左のノード s は…。矢印は参照を…。 |

Left to review.

### Define a symbol in the section that uses it

Don't use a symbol such as $w$ or $d$ in a section (a heading of level 2) that doesn't define it. A reader who opens that section directly doesn't know what the symbol means. Define the symbol again, or write the name or a concrete value instead.

| Avoid | Write |
|---|---|
| (検出の節) 深さを1段増やすたびに、約 $w$ 倍になる | 幅 2 のグラフでは、深さを1段増やすたびに約2倍になる |

Left to review.

### Write units as symbols

Write units as symbols, separated from the number by a space: B, KB, MB (powers of 1,000), KiB, MiB (powers of 1,024), ms, s. Use KB or KiB according to how the value was counted. Don't spell units out in katakana or kanji (バイト, キロバイト, ミリ秒, 秒), because 数 and a spelled-out unit invite an estimate without a basis, and the symbol form can't be estimated that way.

Separate a unit symbol by a space from the Japanese text after it too, but not from 、, 。, ), or ：. Write 112 B、 and 約 1 ms 掛かる, not 112 B 、 or 約 1 ms掛かる.

Don't write s 後 or s followed by a verb other than 掛かる (14 s 占有された), where the lone letter reads like a typo: state the time as a value (エラーまでの時間は 14 s), or with 掛かる (エラーまでに 14 s 掛かった).

Keep the precision of the measurement when choosing the unit: 0.2～0.3 s and 200～300 ms claim different precision, so don't convert one into the other only for the look.

Checked by `banned-words` for spelled-out units after a number or 数 (100 バイト, 数キロバイト, 14 秒), and for a unit symbol directly followed by Japanese text or by a space and 、 or 。.

### Don't repeat a verb in adjacent sentences

Don't end two adjacent sentences or clauses in a paragraph with the same verb. Merge them, or vary the structure. Keep the terms of the tables below even if they repeat: one name for one notion matters more than variety.

| Avoid | Write |
|---|---|
| 矢印は参照を表し、番号は…順序を表します。 | 矢印は参照を、番号は…順序を表します。 |

Left to review.

### Put one topic は in a sentence

Don't use the topic marker は twice in one sentence, unless the sentence contrasts two things. Split the sentence, or turn the second topic into が or a modifier. Two topics blur what the sentence is about. This includes an opening such as 〇〇では、〇〇は、, 〇〇の場合、〇〇は、, or 〇〇のとき、〇〇は、.

A contrast with two は is fine when it is a real contrast: its two predicates use the same verb or antonyms (X は A を拒否し、Y は A を受け付けます). A parallel with two は is fine when the relation between the things it lists is clear; it doesn't need the same verb.

| Avoid | Write |
|---|---|
| オブジェクトグラフは浅いまま、再帰呼び出しはスタック上限まで深くなります。 | ノードが1つだけの浅いオブジェクトグラフでも、再帰呼び出しはスタック上限まで深くなります。 |
| X は A を拒否し、Y は B を通します。 | X は A を拒否し、Y は A を受け付けます。 |

The local rule `sentence-hints` warns, without failing the lint, about a sentence with two は other than には, とは, からは, までは, and ではない; a sentence with 一方 or が、 is taken as a contrast and skipped. Whether a contrast or a parallel is right is left to review.

### Don't open a sentence with このページでは

Don't start a sentence with このページでは. Rewrite it with a subject of its own. A term is introduced where it is used, with …を *X* と呼びます, not by a statement about the whole page. ここで、 to move to another topic is fine, because it doesn't read as a remark about the page.

| Avoid | Write |
|---|---|
| このページでは、…オブジェクトを *ノード* と呼びます。 | …オブジェクトを *ノード* と呼びます。 |
| このページでは、Java での SerialDOS のうち、処理系だけで決まる部分を扱います。 | Java での SerialDOS のうち、処理系だけで決まる部分は、ノードになるクラスと…です。 |

Checked by `banned-words` for このページでは at the start of a sentence. The message asks for a subject and suggests no replacement.

### Use 以下 only for a figure, a table, or a list that follows

Use 以下 only to point to the figure, table, or list right after the sentence. Don't announce what a paragraph or a section will explain (以下では、…を説明します); start the explanation instead. 以下 for a number (100 以下) is a different word and stays.

| Avoid | Write |
|---|---|
| …検出しないことです。以下では、ハッシュ計算を例に説明します。 | …検出しないことです。ハッシュ計算を例に説明します。 |
| (a table with no sentence before it) | 各対策と、対策が作用する対象は以下の表のとおりです。 |

The local rule `sentence-hints` warns about 以下 that isn't followed by の図, の表, のとおり, or の各. Whether a list or a table follows 以下のとおり is left to review, as is 以下の各節, which points to sections.

### State a limiting condition by its contrapositive

Write a limitation such as X は Y の場合だけです or X が成立するのは Y のときだけです by its contrapositive: Y でない場合、X は成立しません. The reader can't easily tell whether a limiting だけ narrows the thing or the condition, and the contrapositive puts the condition first.

Two kinds of だけ are out of scope: a sentence that names what met a condition among the cases tried (全てのペイロードを止めたのは maxdepth=1 だけでした), where the contrapositive would have to list what was tried again, and だけ for an amount or a count (1回だけ書き出され).

| Avoid | Write |
|---|---|
| 手法が成立するのは、3つの要件が全てそろったときだけです。 | 3つの要件のいずれかが欠けると、手法は成立しません。 |
| クラスの許可リストは、ノード又はトランポリンを受け付けなければペイロードを止めます。 | 許可リストが、ノードのクラスとトランポリンのクラスのどちらか一方でも受け付けない場合、ペイロードは止まります。 |

Left to review: 場合にだけ and ときだけ are often right, so they aren't linted.

### Say where in the code, not 周り

Don't use 周り. Name the position: 呼び出し箇所, 前後, or を囲む `try` 文.

| Avoid | Write |
|---|---|
| `readObject` の周りで捕捉する | `readObject` の呼び出し箇所で捕捉する |

Checked by `banned-words`.

### Don't put a condition inside a condition

Don't put a condition (たら, れば, 場合) inside another one in the same sentence. State the premise in the sentence before, or turn it into a point in time (…した時点で). Nested conditions leave the reader unsure which condition leads to which result.

| Avoid | Write |
|---|---|
| 記録済みのオブジェクトに達したら再帰呼び出しをやめれば | 記録済みのオブジェクトに到達した時点で再帰呼び出しを中断する場合 |

The local rule `sentence-hints` warns about a sentence with both たら and れば; it also matches れば inside words such as あれば. Nesting with 場合 is left to review.

### Don't put a comma before a short predicate

Don't put 、 after the topic or subject (は, が, も) when only a short predicate, up to six characters before 。, follows. This holds even when the subject is long. A comma marks a place where the reader needs to pause, and a short predicate isn't one.

| Avoid | Write |
|---|---|
| 処理中のオブジェクトを記録しないメソッドの再帰呼び出しは、止まりません。 | 処理中のオブジェクトを記録しないメソッドの再帰呼び出しは止まりません。 |

The local rule `sentence-hints` warns about は、, が、, or も、 followed by up to six characters and 。. The limit is six because at eight it also matches sentences where the comma helps, such as …コレクションは、ノードになります。

### Put a comma only where the reader needs it

Decide on each 、 by the distance between a word and the word it modifies. The sentence should read correctly without the comma; where it can only be read with one, rewrite the sentence first.

- **The modified word follows directly or nearby**: no comma.
- **The modified word is far away**, such as after a long topic, or behind a clause with its own subject and predicate: put a comma.
- **A sentence would need two or more commas**: keep the one for the word whose target is farthest, and drop the one for the word whose target is closer.
- **The sentence can be read in two ways without the comma**: put a comma, or change the word order. A comma that moves can change the meaning (公用文作成の考え方).
- **A conjunction at the start of a sentence, and a list**: a comma is fine.

は often reaches far and takes a comma; が usually relates to the words right after it and doesn't. Don't add a comma to silence the lint rule against a repeated particle (`no-doubled-joshi`), which accepts one; rewrite the sentence instead.

| Avoid | Write |
|---|---|
| ルートオブジェクトは、すぐ下の段の全てのノードを参照します。 | ルートオブジェクトはすぐ下の段の全てのノードを参照します。 |
| 経路の数が増えても、処理時間だけが、長くなります。 | 経路の数が増えても処理時間だけが長くなります。 |
| 専用のプロセスの上限と同時に逆直列化する数 (reads as 上限と同時に) | 専用のプロセスの上限と、同時に逆直列化する数 |

The local rule `sentence-hints` warns about a sentence with three or more 、, and `max-ten` rejects more than three. Whether each comma is needed is left to review.

### Add something new instead of repeating

Don't repeat a conclusion that follows from the previous sentence with another example. Use a restatement or an example only where it helps the reader understand, and mark it with a conjunction such as つまり or 例えば, so that the reader doesn't take it for a new claim. Where another example is given, say what it adds, such as how efficient the attack becomes or how far the effect reaches.

| Avoid | Write |
|---|---|
| SerialDOS のグラフを増幅対象の部分グラフにした場合も、ハンドラは処理の後でしかエラーを捕捉しません。 | SerialDOS のグラフを増幅対象の部分グラフにすると、約 1 KB のペイロードで 4.7～16.8 s 掛かります。攻撃者は、要素数の多い List を使うペイロードの千分の一以下の大きさで、同じだけの処理時間を掛けさせられます。 |

Left to review.

### Call a document by its title

Don't call a document ページ (〇〇のページ, このページ), in the text or in link text. Call it by its title. ページ describes how the site shows the document, not what it is, and the same document is a file on GitHub.

| Avoid | Write |
|---|---|
| 詳しくは Java のページを参照してください。 | 詳しくは [Java における Turtles all the way down](java/README.ja.md) を参照してください。 |

Checked by `banned-words`, which covers [Don't open a sentence with このページでは](#dont-open-a-sentence-with-このページでは) too.

### Put 倍 only after a number

Put 倍 only after a number (約 15,000 倍). Don't attach it to a variable or a noun (再帰の深さ倍); say what the quantity is proportional to instead, as [Write a product as a proportion](#write-a-product-as-a-proportion) describes.

| Avoid | Write |
|---|---|
| 処理時間は増幅対象の部分グラフの処理時間の再帰の深さ倍です。 | 処理時間は、増幅対象の部分グラフ1回分の処理時間と再帰の深さの両方に比例します。 |

The local rule `sentence-hints` warns about 倍 that doesn't follow a number.

### Name an exception or a class in a concrete context

In a quotation, a verification result, or another concrete context, write the name of an exception or a class (`SecurityException`, `StreamCorruptedException`) instead of a general word (セキュリティ例外, 不正な入力のエラー). A reader can't tell what a general word refers to. In an abstract explanation that doesn't depend on a runtime or a serializer, such as a technique's README, a general word can be the right choice.

| Avoid | Write |
|---|---|
| (in the Java document) 不正な入力を受けたときと同じようにエラーとして扱います。 | `StreamCorruptedException` を受けたときと同じように扱います。 |

`banned-words` rejects セキュリティ例外 and 不正な入力のエラー in the Java documents of Turtles all the way down. Elsewhere, whether the context is concrete is left to review.

### Put 程度 only after a number or a unit

Put 程度 only after a number or a unit, where it means an approximation (100 B 程度, 12段程度). Don't attach it to a vague noun to make it look like a quantity (増幅の程度); say what grows and by how much instead.

| Avoid | Write |
|---|---|
| 増幅の程度は、増幅対象の部分グラフによって変わります。 | 何回の再帰でどれだけの処理が繰り返されるかは、増幅対象の部分グラフによって変わります。 |

The local rule `sentence-hints` warns about 程度 that doesn't follow a number or a unit, in the same way as 倍.

### Write a product as a proportion

Don't write a product of quantities with 掛かる or 掛ける (処理量に再帰の深さが掛かる). Say what the quantity is proportional to. For a concrete value, use 倍 after the number, as [Put 倍 only after a number](#put-倍-only-after-a-number) says. 掛かる for time (4.7 s 掛かる) and 時間を掛ける aren't products and stay.

| Avoid | Write |
|---|---|
| 処理量は、部分グラフ1回分の処理量に再帰の深さを掛けたものです。 | 処理量は、部分グラフ1回分の処理量と再帰の深さの両方に比例します。 |
| 循環の増幅が掛かります。 | 処理量は、循環経路上のノード数に比例して増えます。 |
| (a measured ratio) 処理時間に約 15,000 が掛かりました。 | 処理時間は約 15,000 倍になりました。 |

Left to review, because 掛かる for time is common and correct.

### Link dsdos every time

Link dsdos to the README of the runtime's tool, such as [`tools/java/README.md`](../tools/java/README.md), every time the text mentions it, not only the first time. A reader often reaches a section through a link and hasn't seen the first mention. A code block is exempt.

| Avoid | Write |
|---|---|
| dsdos で生成したペイロードを使います。 | [dsdos](../../../../tools/java/README.md) で生成したペイロードを使います。 |

The local rule `sentence-hints` warns about dsdos outside a link and outside code.

### Write バージョン, not 版

Write a software version as バージョン, not 版. Where a plain replacement reads awkwardly (バージョンは Java 8～25 です), rephrase the sentence around what was tested, or list the version among the conditions of the test (Java のバージョン：8～25), as [Give a quantity its measurement and its baseline](#give-a-quantity-its-measurement-and-its-baseline) describes. 版 for a language edition (英語版, 日本語版) and 出版 stay.

| Avoid | Write |
|---|---|
| 試した全ての版で、… | 検証した全てのバージョンで、… |
| 試した版は Java 8～25 です。 | Java 8～25 で検証しました。 |

Checked by `banned-words` for 版 on the Turtles documents, except in 出版, 英語版, 日本語版, and 翻訳版.

### Use しかし only for a contrary conclusion

Use しかし only where the sentence draws a conclusion contrary to what the previous one leads the reader to expect. Where a sentence only adds another point of view, use no conjunction.

| Avoid | Write |
|---|---|
| 時間の制限は CPU 時間を抑えます。しかし、ヒープの制限はメモリを抑えます。 | 時間の制限は CPU 時間を抑えます。ヒープの制限はメモリを抑えます。 |
| (a contrary conclusion) | 時間の制限は CPU 時間を抑えます。しかし、ヒープ使用量は抑えられません。 |

Left to review.

### Use 止まる and 止める only for processing

Use 止まる and 止める only for processing, such as a hash computation or a recursive call. For a payload or a technique, say what happens instead: deserialization fails, a filter rejects, a measure prevents.

| Avoid | Write |
|---|---|
| ペイロードは止まります。 | 逆直列化は例外で失敗します。 |
| フィルタはペイロードを止めません。 | フィルタはペイロードを拒否しません。 |
| SerialDOS は止まりません。 | SerialDOS は防げません。 |
| (processing) | 再帰呼び出しはノードに再び到達した時点で止まります。 |

The local rule `sentence-hints` warns about 止ま or 止め in a sentence that also names a payload (ペイロード) or a technique (SerialDOS, Turtles, Pufferfish, 手法). Whether the verb applies to processing is left to review.

### Don't drop the subject of a result

A sentence that reports a measurement or a test says what did what. A sentence without a subject leaves the reader to guess which method, error, or process it is about. Use this together with the past tense and the range that [Give a quantity its measurement and its baseline](#give-a-quantity-its-measurement-and-its-baseline) asks for.

| Avoid | Write |
|---|---|
| 検証では 51 ms 以内にエラーで終わりました。 | 検証で、`readObject` は 51 ms 以内に `StackOverflowError` を投げました。 |

Left to review.

### Use conjunctions and particles in one meaning

Use the conjunctions and the frequent particles below only in the meaning the table gives. Looking up a word each time lets its meaning drift from one document to another. Before using a conjunction that isn't in the table, add it with its meaning.

| 語 | 意味 | 使う場面 |
|---|---|---|
| しかし | 逆接 | 前の文から予想される結論と反対の結論を述べる |
| ただし | 例外・条件 | 前の文の主張を保ったまま、例外や条件を1文で補う。段落の冒頭では使わない |
| また | 並列 | 前の文と同じ種類の事柄を加える |
| したがって | 結論 | 2つ以上の文で述べた根拠から、段落の結論を導く。直前の1文の結果を述べるだけの文には使わない |
| そのため、このため | 結果 | 直前の1文が理由で、後の文が結果である。短ければ「〜は…ため、〜です」の1文にする |
| なぜなら | 理由 | 前の文の理由を述べる。文末は「ためです」にする |
| 一方 | 対比 | 前の文と対になる事柄を、比べる観点をそろえて述べる |
| なお | 補足 | 本筋から外れる情報を付け足す |
| は (係助詞) | 主題・対比 | 文が何について述べるかを示す。ほかと比べる場合にも使う。1つの文で主題の「は」は1回にする |
| が (格助詞) | 主語 | 動作や状態の主体を示す。主題には「は」、手段や範囲には「で」を使う |
| を (格助詞) | 対象 | 動作の対象を示す。1つの述語に「を」は1つにする |
| に (格助詞) | 相手・到達点・時点 | 動作の相手や行き先、起きる時点を示す |
| で (格助詞) | 手段・範囲 | 「Java 8～25 で検証した」のように、方法や条件を示す |
| の (格助詞) | 連体修飾 | 名詞と名詞をつなぐ。「A の B の C」のように3つ以上続けない |

| Avoid | Write |
|---|---|
| Java 8～25 が検証した結果、… | Java 8～25 で検証した結果、… |
| `HashSet` は…を呼び出します。したがって、ハッシュ計算が先に行われます。 (one sentence of grounds, a minor point) | `HashSet` は…を呼び出すため、ハッシュ計算が先に行われます。 |
| 時間の制限は CPU 時間を抑えます。なお、時間の制限はヒープ使用量を抑えません。 (a limit of the measure, not a side note) | 時間の制限は CPU 時間を抑えます。ただし、ヒープ使用量は抑えません。 |
| 処理中のオブジェクトの記録の方法の限界 | 処理中のオブジェクトを記録する方法の限界 |

Before writing ただし, check two things. First, the statement before it must have led the reader to expect something that the exception corrects; a ただし that comes before the reader has formed that expectation has nothing to correct. Second, the point of the passage must stay with the statement before it. If the rest of the paragraph builds on the exception, the exception is the point: state it directly without a conjunction, or start a new paragraph with it.

| Avoid | Write |
|---|---|
| 循環を使うと、制限内のグラフでもヒープを枯渇させられます。ただし、自己参照を検出するコレクションがあります。例えば、… この機構は互いに参照する2つのコレクションで回避できます。 (the paragraph goes on about the exception, and the usable graph comes last) | 循環を使うと、制限内のグラフでもヒープを枯渇させられます。標準のコレクションで循環させる場合は、互いに参照する2つのコレクションを使います。自己参照を検出するコレクションがあるためです。 |
| ただし、拒否リストでは、… (at the start of a paragraph) | 拒否リストでは、… |

`banned-words` reports a paragraph that starts with ただし in the documents on Pufferfish and on the runtimes. Left to review, except the topic は, which `sentence-hints` warns about (see [Put one topic は in a sentence](#put-one-topic-は-in-a-sentence)). This table also fixes the meanings that [Use しかし only for a contrary conclusion](#use-しかし-only-for-a-contrary-conclusion) relies on.

### Don't put part of an ordinary word in code format

Write an ordinary word, such as try–catch, as text. Use code format only for an identifier, a command, or other text that has to be typed exactly as shown.

| Avoid | Write |
|---|---|
| `try`–`catch` で捕捉します。 | try–catch で捕捉します。 |
| (an identifier) | `catch (StackOverflowError e)` で捕捉します。 |
| a list of `HashSet`s | a list of `HashSet` objects |

Inline code stands apart from the words around it: before and after it comes a space, the start or end of a line, or punctuation, never a letter, a digit, a hyphen, a dash, kana, or kanji. The local rule `code-span-boundary` checks this in both languages. It warns, without failing the lint, until the English documents that still use plurals such as `HashSet`s are revised (#22); it becomes an error after that. Whether a word is ordinary or an identifier is left to review.

### Say what a code name is

Put a noun that says what it is before a name in code format: メソッド `toString()`, クラス `ArrayDeque`, オプション `-Xmx`, エラー `OutOfMemoryError`. The noun comes first, not after (`toString()` メソッド). In an enumeration, one noun before the first name is enough. A name that acts as a term of the page after its introduction, such as `jdk`, needs no noun.

Write 標準クラス instead of クラス where a class of the Java standard library first appears in a section, or where the text sets it apart from the application's own classes. The reader then knows that the class is available without the application. Later mentions in the section can use クラス.

| Avoid | Write |
|---|---|
| 一方、`toString()` は呼び出されません。 | 一方、メソッド `toString()` は呼び出されません。 |
| 例えば、クラス `ArrayDeque` をノードに使えます。 | 例えば、標準クラス `ArrayDeque` をノードに使えます。 |

Checked by the local rule `code-qualifier` for method names, that is, code that ends with `()`. Other names are left to review.

### Terms for graphs and recursion

These terms apply to the Japanese documents in addition to the table in [Japanese](#japanese).

| Avoid | Use | Why |
|---|---|---|
| (グラフについて) 含む | 参照する | A collection refers to its elements; 含む reads as containment, which a cycle can't have. A Java collection holding an element is still 参照する in a graph |
| 循環のコレクション | 循環経路上のコレクション, 循環を作るコレクション | 循環の reads as a part of an abstract notion |
| ハッシュ値の計算 | ハッシュ計算 | Shorter, and keeps ハッシュ値 for the value |
| 文字列への変換、文字列に変換 | 文字列化 | Shorter, and the established term |
| 負荷の源, 負荷の発生源 | what is processed to cause the load | A load doesn't arise without the attacker |
| 再帰 (as a bare noun) | 再帰処理, 再帰呼び出し, 再帰的に | See [Make a process or an actor the subject](#make-a-process-or-an-actor-the-subject-not-an-abstract-noun) |
| スタックの上限、スタックが許す段数 | スタック上限, スタック上限までの再帰の深さ | One term for one notion |
| 段数 (of a recursion) | 再帰の深さ | 段 is used for the levels of a graph |
| 長い List、長いコレクション | 要素数の多い List | A collection has a number of elements, not a length; 長い文字列 stays |
| ため込む、溜め込む | メモリに保持し続ける, 解放せずに確保する | Colloquial. 保持 alone doesn't say that memory is meant |
| 中身 | 要素, フィールド | Vague |
| (結果や文字列を) 作る | 組み立てる, 生成する, 連結する | 作る doesn't say how |
| 戻った後, 呼び出しの完了後 | what accumulates while the method traverses | The technique grows memory during the traversal; an "after the call" framing reads as if the call always completes |
| (再帰呼び出しのたびにヒープが減っていく話で) 確保する | 解放せずに確保する, 保持し続ける | Memory that is freed again doesn't accumulate across the recursive calls. A single allocation larger than the free heap is another case: it fails at once (for example, an array allocated from a length declared in the stream) |
| (ヒープの意味で) メモリが尽きる | ヒープが尽きる | The stack is memory too; name which one runs out |
| 要素に持つ | 参照する; 要素として参照する where it matters that it's an element | A graph is made of references, whatever the runtime |
| (再帰について) 段, 1段目, 各段 | 再帰呼び出しのたびに, 1回目 | 段 is used for the levels of a graph |
| (グラフについて) 段 without a modifier (段を重ねた, 段の番号) | 各段, 次の段, 最初の段, *d* 個の段, ノードのある段 | 段 alone is easy to misread and doesn't say which level. Checked by `banned-words` |
| 差 without a modifier (差を求める, 1つ前の深さとの差) | 時間差, 処理時間の差 | 差 alone doesn't say what differs. Checked by `banned-words` |
| …からです (理由) | …ため、… | One form for a reason; see [Give the reason before the claim](#give-the-reason-before-the-claim). Checked by `banned-words` on the Pufferfish documents |
| 処理できた (when the limit was not reached) | 上限内で逆直列化を完了できた | Handling an error is also 処理 |
| (循環経路上のノードの数として) 深さ | 循環経路上のノード数 | 深さ alone is the depth of a recursion or a graph; qualify 深さ wherever it appears (再帰の深さ, グラフの深さ, 入れ子の深さ) |
| (手法のページで、循環経路上のオブジェクトを) コレクション | ノード | A technique page needs only an object with a child-recursive method, which isn't always a collection. Keep コレクション for trampolines, which rebuild hash tables, for concrete examples, and on runtime pages where the nodes are collections |
| 記憶する, 再利用する (a hash code) | キャッシュする | One term for one mechanism |
| スタックのフレーム | スタックフレーム | The standard term |
| スタックの大きさが固定の処理系 | スタック上限のある処理系 | One term for one condition |
| 言語 (for what decides the behavior) | 処理系 | The implementation decides the behavior, not the language specification |
| 参照の循環, 自己参照する | 循環参照, 自己参照 (どちらも「X を含むグラフ」「自己参照を含む List」の形で使い、単独で主語や目的語にしない) | 循環参照 is the common term; as a bare subject or object it hides what refers to what |
| 増幅したペイロード | 増幅を使うペイロード (増幅を使わないものは循環だけのペイロード) | The payload doesn't amplify anything; the node on the cycle multiplies the work on the subgraph. 増幅対象の部分グラフ names a part of the graph, not the payload |
| (グラフについて) 深さの制限 | グラフの深さの制限, 入れ子の深さの制限 | Says which depth is limited |
| 重い (処理が重い, 重い要素) | 高負荷, 処理量が多い, 時間が掛かる; 増幅対象の部分グラフ | 重い is colloquial; see the note below the table |
| (片方だけを挙げて) 区別する | 検出する (X かどうかを検出する) | 区別する names two alternatives (X か Y かを区別する); with one alone it implies the other |
| スタック上限でのエラー | スタック上限によるエラー | One name for one error, saying what causes it (prh) |
| ヒープが尽きたエラー | ヒープ枯渇によるエラー | One name for one error, saying what causes it (prh) |
| エラーの扱い | エラーハンドリング | The established term (prh) |
| (処理中のオブジェクトに再び) 達する | 到達する | One verb for reaching a node again; スタック上限に達する stays |
| 捕捉されないエラー | 未捕捉のエラー | One term for one notion (prh) |
| 自分自身への参照, (ノード) 自身への参照 | 自己参照; 自身に戻る参照 for a path through other objects | 自己参照 is the established term for an object that refers to itself directly (prh for 自分自身への参照, `banned-words` for the rest) |
| ハッシュ計算を呼び出す, ハッシュ計算する, ハッシュ計算し直す | ハッシュ関数を呼び出す, ハッシュ値を求め直す | A method is called; ハッシュ計算 names the processing itself (ハッシュ計算は…で終わります) |
| ルート, ルートの下に, ルートノード | ルートオブジェクト, or the role (トランポリン) | ルート alone doesn't say what it is, and ノード is reserved for an object with a child-recursive method |

Replace any everyday word with several meanings, such as 重い, 軽い, 長い, or 深い, with a term that has one meaning in the text. An everyday word lets each reader fill in a different meaning.

Checked by `banned-words` (including 重い, 増幅したペイロード, 深さの制限, に再び達, and ハッシュ計算する) and by prh for the names of errors. `sentence-hints` warns about ルート on the Turtles documents; the check becomes an error once the SerialDOS and `jdk` documents are revised (#22). 再帰, 段数, 深さ, 記憶, 言語, and 区別 in other senses are left to review.

## Structure

These rules are about how a page, a section, and a list are arranged. They apply to both languages; the examples come from reviews of the Japanese documents.

### Keep a section to the point its heading names

Every paragraph explains the point that its heading names. A point of its own, such as limiting memory in a section on limiting time, gets its own heading. A reader who scans the headings then finds every measure.

| Avoid | Write |
|---|---|
| 「時間を制限する」の最後に「別のプロセスのヒープを制限すれば、`toString()` によるヒープ使用量の増幅も別のプロセスの中に閉じ込められます。」 | 「メモリを制限する」の節を立て、時間の制限では抑えられないヒープの増幅をそこで説明する |

A point that has only one sentence to say needs a judgment: give it a heading, or mention it in the section above. Left to review.

### Open a limited measure with the case it applies to

When a measure works differently depending on the payload, start its paragraphs with the case (循環だけのペイロードの場合、…, 増幅を使うペイロードの場合、…). Say where it works first, then where it doesn't, with しかし、…の場合は…. Don't add the case where it doesn't work as ただし at the end of a paragraph. This adds the form of the opening to the rule in AGENTS.md that a measure isn't introduced by its limits.

| Avoid | Write |
|---|---|
| シリアライザの呼び出し箇所でエラーを捕捉すると、循環だけのペイロードがアプリケーションに及ぼす影響を抑えられます。ただし、増幅を使うペイロードの処理量は抑えられません。 | 循環だけのペイロードの場合、シリアライザの呼び出し箇所でエラーを捕捉すると、アプリケーションに及ぶ影響を抑えられます。(…) 増幅を使うペイロードの場合、エラーを捕捉しても、処理量は抑えられません。 |

Where a measure prevents the technique only together with another one, name both in the opening sentence, as steps toward the effect. The reader then sees what it takes to apply the measure, and the section still opens with what the measure does.

| Avoid | Write |
|---|---|
| この対策が有効なのは、標準のコレクションの逆直列化を全て禁止できる場合だけです。 | 標準のコレクションなどの逆直列化を全て禁止し、さらに独自のクラスで child-recursive なメソッドを避けると、Pufferfish を防げます。 |

A section on a measure is also read on its own, from a link. Its first sentences say what is done, how that works, and what it prevents, without relying on the section before it.

Left to review: check how each paragraph of a Mitigation section opens.

### Don't anticipate the subsections at the start of a section

When a section has subsections, its opening says only what the subsections cover. Don't give, at the start, an example or a condition that a subsection is about (フレームワークが入力を逆直列化するなど). A reader who sees one case at the start takes the whole section to be about that case.

| Avoid | Write |
|---|---|
| 「対策」の冒頭に「フレームワークが入力を逆直列化するなど、アプリケーションが逆直列化を呼ばない場合も、…」 | 「対策」の冒頭では対策の分け方だけを述べ、フレームワークが逆直列化する場合は、その場合を扱う小節で述べる |

The local rule `sentence-hints` warns about など and 例えば in the opening paragraphs of a section that has subsections. Whether the example anticipates a subsection is left to review.

### Keep the reasons out of list items

A list item states a claim only. Give the reasons in one of these forms, by their length:

1. Every item's reason fits in a phrase and a citation: a table with the item, the claim, and the reason. If any reason doesn't fit in a phrase, don't use a table, because a cell that is cut to fit the width loses the reason.
2. A reason of one or two sentences is needed for some items: a paragraph after the list.
3. Every item needs a long reason: a subsection for each item, with paragraphs.

| Avoid | Write |
|---|---|
| - 循環：ストリームの文法に従い、`ObjectInputStream` はオブジェクトの要素やフィールドを読む前に、オブジェクトへハンドルを割り当てる[1]。したがって、コレクションの要素は、読み込み途中のコレクション自身を後方参照で指せる | - 循環：コレクションの要素は、読み込み途中のコレクション自身を後方参照で指せる (and after the list) ストリームの文法では、`ObjectInputStream` はオブジェクトの要素やフィールドを読む前に、オブジェクトへハンドルを割り当てます[1]。 |

Left to review: look again at a list item of two or more sentences.

### Explain in full sentences in a list

Where a list item explains something, write the explanation as full sentences that carry out what the sentence before the list promises. After 要件は次のように満たされます, each item says how the requirement is met. A noun with a note (ノードのクラスの `toString()`) says nothing about it. A noun ending is only for a list of names or definitions.

| Avoid | Write |
|---|---|
| ノードのクラスの `toString()`。全ての要素を文字列化した値を連結する | 標準のコレクションの多くでは、メソッド `toString()` が各要素のメソッド `toString()` を呼び出し、返された文字列を順に連結する |

Checked by `no-taigendome` for list items with a label, on the documents listed in its `labeledItemPaths` option.

### Break the line before a list item's explanation

When a list item leads with a label, such as a term or a short heading, and then explains it, don't run the explanation onto the same line as `- label: explanation`: the explanation then starts at a different column for each label. End the label line with a backslash, a hard line break, and put the explanation on the next line, so that every explanation starts at the same indent. The break renders as `<br>` in both GitHub and Hugo. Use a table instead where each item lists the same three or more attributes, or where naming the columns makes each value clearer.

| Avoid | Write |
|---|---|
| `- **長いラベル**: 説明` | `- **長いラベル**\` and, on the next line, `  説明` |

Left to review.

### Put a long enumeration of system names in a code block

Name at most four system names, such as classes, methods, configuration keys, commands, or file paths, in one sentence. Where more are needed, put them in a code block with one name per line. Write a class with its fully qualified name in the code block; in a sentence, drop the package unless two classes of the same name need to be told apart. The sentence stays short, and the list can be copied.

| Avoid | Write |
|---|---|
| ハッシュテーブルを再構築するクラスには、`java.util.HashMap`、`java.util.HashSet`、`java.util.Hashtable`、`java.util.LinkedHashMap`、`java.util.LinkedHashSet` があります。 | ハッシュテーブルを再構築するクラスには、次のものがあります。 (followed by a code block with `java.util.HashMap`, `java.util.HashSet`, … one per line) |

Left to review. The limit of four is a working value.

### Open a serializer's Mitigation with its scope and a table

On a serializer page, the Mitigation section starts with one sentence that says it details the measures that concern this serializer (この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。). The measures that concern the runtime or the application are discussed on the runtime page. A sentence that introduces the table follows, and the table has a column for where each measure applies: the serializer (シリアライザ), the application's classes (アプリケーションのクラス), the application (アプリケーション), or the runtime (処理系). The reader then sees which measures belong to the serializer before reading them. [`templates/technique/runtime/serializer.md`](technique/runtime/serializer.md) has the form.

| Avoid | Write |
|---|---|
| (the section opens with the table, whose columns are 手法の対策 and `jdk` での扱い) | この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。 (then the introducing sentence, and a table with 手法の対策, 対策する箇所, and `jdk` での扱い) |

Left to review.

### Write plainly

Write what happens, to what, in the words a reader already knows. A sentence that has to be decoded is the fault of the text, not of the reader. Replace a figure of speech, an abstract noun, or a word coined for the page with the ordinary technical term, and name the amount that a measure limits.

| Avoid | Write |
|---|---|
| ヒープが満杯の間、結果がヒープを埋める、空きヒープを超える | ヒープが容量の上限に達する |
| 時間の上限が発火する | タイムアウトになる |
| メモリを抑える | メモリの使用量を制限する |
| 対策が働く | 対策が有効である |
| ペイロードを拒む、ペイロードを運ぶリクエスト | ペイロードを拒否する、ペイロードを含むリクエスト |
| 内容から文字列化が定義されるノード | 要素やフィールドを文字列化した値を連結するノード |
| (ヒープが) 不足する、尽きる | 枯渇する |
| コレクションやシリアライザが書く | 書き出す、出力する |
| 要素をたどらない (which elements, and what isn't done?) | 各要素のメソッド `hashCode()` を再帰的に呼び出さない |
| 各要素のメソッド `hashCode()` を呼び出す、各要素を文字列化する (one level, or down to the bottom of the graph?) | 各要素のメソッド `hashCode()` を再帰的に呼び出す、各要素を再帰的に文字列化する. Leave 再帰的に out for a single call, such as a trampoline calling a method of the root object |
| 要素 without a modifier | 各要素、全ての要素、コレクションの要素 |
| 本体の JVM、専用の JVM | アプリケーション側の JVM、ワーカ側の JVM (name both sides) |
| グラフの大きさ (nodes, references, depth?) | グラフの深さや参照数 |
| 手法を防ぐ (the noun points back to the technique) | Pufferfish を防ぐ |
| Pufferfish は SerialDOS と同じく検出します。 | Pufferfish を検出するには、SerialDOS の検出と同じ手順で、メモリの使用量も測定します。 |
| ブラックボックスでのテスト (checking for a vulnerability) | ブラックボックスでの検証. テスト is for software tests such as 単体テスト |
| 共有参照を保つシリアライザ | 共有参照を表現できるシリアライザ (保つ is ambiguous; elsewhere write 保持する) |
| 要素を文字列化した値を連結する | 各要素を文字列化し、順に連結する (say that several are processed: 各, 全ての, 順に) |
| resource-monotonic なメソッドは、使用量を増やし続けます。 (a definition written as a statement) | resource-monotonic なメソッドとは、使用量が増え続けるメソッドです。 |
| 呼び出し先のメソッドも調べる (one call deep, or all of them?) | 間接的に呼び出されるメソッドも調べる |
| 循環による増幅は、制限を回避するための応用です。 (a label for how the writer ranks the techniques, not a fact) | 攻撃者は、参照を循環させて制限を回避することがあります。 |
| エラーで失敗する (an error of the runtime, or a kill by the operating system?) | 処理系がエラーを発生させる、OS がプロセスを強制終了する |

- State a choice of the attacker or of the page as a choice (攻撃者は、要素もコレクションになるようにグラフを組み立て), not as a fact (要素もコレクションなので).
- Don't assume a setting that the text hasn't introduced, such as a web application (ほかのリクエスト), garbage collection, or the example of the page (文字列化). Introduce it as an example, or write the general statement.
- Say what an example is an example of. Where one class behaves in a way that others share, state the general behavior first, and then the class with 例えば.
- Where a measure works only under a condition, state the condition and say plainly that the measure doesn't work without it. Don't write that other measures are needed too: a measure that has no effect would then read as part of the defense.
- Open a section with the answer to the question that its heading asks. A section that introduces a concept opens with its definition (トランポリンは、…です).
- When a recommended limit has no value, say what it's chosen from: 適切な上限 alone, or 上限, also describes a limit of 10 GB.

`banned-words` checks the words of the table, for now only in the documents of Pufferfish. The rest is left to review.

### Test every sentence with a conjunction

Before a Japanese document goes to review, put a conjunction in front of every sentence of a paragraph, using the meanings in [Use conjunctions and particles in one meaning](#use-conjunctions-and-particles-in-one-meaning). Remove the conjunction where the relation is obvious without it, and keep it where it isn't. Where no conjunction fits, the sentences aren't connected: reorder or rewrite them. Never remove a contrary conjunction (しかし), and don't use two contrary conjunctions in one paragraph. Check that each remaining conjunction has its meaning from that table. A conjunction that doesn't hold shows that content is missing: supply the missing step as a sentence instead of keeping or swapping the word.

| Avoid | Write |
|---|---|
| グラフのノードは少数です。経路の数は指数的に多くなります。 | グラフのノードは少数です。しかし、共有参照があるので、経路の数は指数的に多くなります。 |
| 要素の文字列を連結します。したがって、全ての経路をたどります。 | 各要素を文字列化した値を連結します。攻撃者は、要素もコレクションになるようにグラフを組み立て、文字列化を次の段へ再帰させます。したがって、全ての経路をたどります。 |

`sentence-hints` warns about a paragraph with two しかし. The rest is left to review.

### State the cause and the basis first

Name the cause before its effect (参照の共有 before 少ないノード), and state the grounds before a conclusion drawn from them. Don't add a sentence that only restates an earlier property as a consequence, such as この負荷は小さなペイロードでも掛かります after stating exponential growth. Don't turn with a contrary conjunction right after the first sentence of a paragraph, and don't use the words of an example (連結) before the example is introduced. When a finding is about a subject or a verb, rewrite the sentence; swapping the word alone usually keeps the problem.

Left to review.

### Give the reason before the claim

Don't state a claim and then give the reason in a sentence of its own that ends in ためです (XXX です。YYY ためです。). The second sentence has no subject, and the reader learns only at its end that it's a reason. Put the reason first in one sentence (ZZZ は YYY ため、XXX です). Where that sentence gets too long, open the second one with これは or なぜなら.

| Avoid | Write |
|---|---|
| `OutOfMemoryError` は逆直列化を行うスレッド以外でも発生する場合があります。JVM の全てのスレッドが1つのヒープを共有するためです。 | ヒープは JVM の全てのスレッドで共有されるため、エラー `OutOfMemoryError` は逆直列化と無関係なスレッドでも発生します。 |

Checked by the local rule `reason-sentence`.

### Name the compared things in a topic sentence

The first sentence of a paragraph can be understood without reading the previous paragraph, including both sides of a comparison.

| Avoid | Write |
|---|---|
| SerialDOS との違いは、消費する資源です。 | Pufferfish と SerialDOS の違いは、消費する資源です。 |

Left to review.

### Don't make the payload the subject of its effect

In a statement of fact, don't open with the thing the attacker sends and don't make ペイロード the subject of the damage. ペイロード alone doesn't say which payload: a reader takes it as some payload, not every one, and one technique has many. Say who processes what, and give the small payload as the condition of the load.

| Avoid | Write |
|---|---|
| 小さなペイロードを逆直列化させると、… | …の負荷は、小さなペイロードでも掛かります。 |
| ペイロードはヒープを使い切ります。 | 逆直列化するスレッドがヒープを使い切ります。 |

Left to review.

### Use the words of the example

Where a passage explains a mechanism through an example, use the words of the example, such as 連結 and 長さ for strings, instead of staying abstract. Keep one level of abstraction within a sentence. In a summary, start from the example (文字列化など) and say later that the technique isn't limited to it. Say which resource the technique exhausts first, and give the other as the minor effect.

| Avoid | Write |
|---|---|
| 要素ごとの結果を作るので、結果の大きさは… | 要素の文字列を連結するので、文字列の長さは… |

Left to review.

### Start every paragraph with its conclusion

The first sentences of the paragraphs alone summarize the section, and the first one says what the section is for (paragraph reading). Keep one topic per paragraph.

Left to review.

### Check a universal claim against its data

Where a sentence says 全て, どれでも, or gives a ratio such as 2倍, check it against the measurement or the source it rests on.

Left to review. Don't check it mechanically.

## Technical content

These rules are about what a page claims and how its content is organized, rather than how its sentences are written. They apply to both languages; the examples come from reviews of the Japanese documents. They are kept in this guide so that a reviewer without context sees them; they may move to a separate technical review later.

### Lead the summary with what makes the technique a denial of service

The summary opens with the effect that justifies the page: what the attacker makes the deserializer consume, and how much. A harmless baseline, such as a payload that only ends in an error, comes after it and is labeled as the baseline. A summary that presents the harmless case as the essence makes the reader ask why the technique is documented at all.

The summary cites the source that defines the technique. A source that supports a derived claim is cited where the claim is made, not in the summary, because an indirect source in the summary reads as if it were about the technique.

Left to review.

### Keep runtime-specific behavior out of general statements

A technique page describes the technique for every runtime. Don't state a property that depends on the runtime, such as how deep a recursion goes, what happens at the limit of the stack, or how long a payload takes, as if it held everywhere. Name the runtime (Java では), or the condition (スタック上限のある処理系では), and move the details to the runtime page.

Use one of these forms, and link to the page that has the details:

- 処理系によっては〜場合があります (link to the runtime page)
- シリアライザによっては〜ことがあります (link to the serializer page)
- 例えば Java では〜です, 例えば `jdk` では〜です

Check these claims in particular, because they are the ones that were stated generally in reviewed drafts: the kind of error at the limit of the stack, whether the thread ends, whether there is a stack trace and how large it is, which thread an exhausted heap affects, sizes in bytes and times in milliseconds, and the order in which a serializer restores references.

| Avoid | Write |
|---|---|
| スタック上限によるエラーは、不正な形式のストリームに対してシリアライザが報告するエラーとは別の種類なので、次のことが起きます。 | 処理系によっては、スタック上限によるエラーは、…エラーとは別の種類です (Java の `StackOverflowError` など)。 |

| Avoid | Write |
|---|---|
| 再帰は数ミリ秒でスタックの上限に達して止まり、循環を長くしても深くはなりません。 | スタック上限までの再帰の深さと、上限に達したときの動作は処理系で決まります。実際、Java で計測した結果、逆直列化は 51 ms 以内に `StackOverflowError` で終わりました。 |

Left to review.

### Classify measures by what they depend on

On a runtime or serializer page, group the measures by what they depend on: the runtime, or the serializer. A measure that depends on neither, such as not deserializing untrusted data, isn't presented as a measure of the runtime or of the serializer. Mention it in one sentence at the start of every Mitigation section instead. The grouping then tells the reader at which layer each measure works.

| Avoid | Write |
|---|---|
| 「シリアライザによる対策」の1項目目に「信頼できないデータを逆直列化しない」を置き、`jdk` のページへリンクする | 「対策」の冒頭で「処理系やシリアライザによらず、信頼できないデータを逆直列化しなければ Turtles all the way down を防げます」と書き、それができない場合にほかの対策を使うと続ける |

Left to review.

### Write about a related technique where it belongs

When a document on one technique touches another one, such as SerialDOS, put what belongs to the technique's own mechanism in the text, for example a SerialDOS graph used as the amplified subgraph of Turtles all the way down. In a Mitigation section, a measure that doesn't stop a related technique (SerialDOS, Pufferfish) should say so in a `> **Note:**` (`> **注記：**`) block. Mitigations are written per technique, so a reader who follows one document can take a measure that is complete for that technique as complete for its neighbors. The note gives no example and links to the other technique's document.

| Avoid | Write |
|---|---|
| (no mention) 処理中のオブジェクトを記録するメソッドでは、循環をたどる再帰呼び出しはノードに再び到達した時点で終わります。 | (the same paragraph, then) > **注記：** 処理中のオブジェクトの記録では、共有参照による [SerialDOS](../serialdos/README.ja.md) は止まりません。 |
| 対策の本文で、SerialDOS のグラフに対する効果を例を挙げて説明する | 仕組みに関わる部分 (増幅対象の部分グラフとしての SerialDOS のグラフ) だけを本文に書き、対策の限界は注記にする |

Left to review.

### Say how one measure complements another

Where a measure leaves something that another measure covers, say so in one sentence before naming the other measure. Do the same where one measure can replace another. Otherwise the reader sees two measures side by side and can't tell that one is needed because of the other. Write the sentence as a need, as [Present a measure as a need or a possibility](#present-a-measure-as-a-need-or-a-possibility) says.

| Avoid | Write |
|---|---|
| エラーを捕捉しても、スレッドは終わります。時間を制限できます。 | エラーの捕捉で防げないこれらの影響は、ほかの対策で補う必要があります。例えば、… |

Left to review.

### Don't rebut a claim that the page doesn't make

A page speaks to a reader who has only the page. Don't argue against a view, a criterion, or a misunderstanding that the page hasn't stated, and don't rely on something that only the writer knows: an earlier draft, a review comment, the writer's own reasoning, or a statement that appears only in a cited source. State the condition or the fact directly instead.

Raising a point on the page and then qualifying it (〜できます。ただし、〜) is fine, and so is a caution about a mistake that the reader can make. If the point comes from a source, say what the source states and cite it before responding to it.

| Avoid | Write |
|---|---|
| 許可リストを使う場合は、通常のデータに必要かどうかだけでなく、許可しても安全かどうかも基準にしてクラスを選びます。 (the page never said that need is the criterion) | 許可リストを使う場合は、許可するクラスだけでノードとトランポリンがそろわないようにします。 |

Left to review. Ask of every だけでなく, ではなく, とは限りません, and わけではありません: where on the page is the view that this answers?

### Present a measure as a need or a possibility

A Mitigation section describes measures; it doesn't say that the reader applies them. Write a measure with 〜する必要があります, 〜できます, or 〜すれば、〜を防げます, not as an action that is done (補います, 切り離します). How a measure works (フィルタがクラスを拒否します) and what a test observed aren't affected. That includes the steps of a method that the text has already introduced: 〜する必要があります on each step makes the description read as a list of further requirements.

| Avoid | Write |
|---|---|
| ほかの対策で補います。逆直列化を別のプロセスに切り離します。 | ほかの対策で補う必要があります。逆直列化を別のプロセスに切り離せば、アプリケーションのスレッドは影響を受けません。 |
| ログには、スタックトレースの要約を記録します。 | ログには、スタックトレースの要約を記録する必要があります。 |
| (ワーカプロセスを使う方法の説明で) アプリケーション側は、ほかのデータを拒否する必要があります。 | アプリケーション側は、ほかのデータを拒否します。 |

Left to review.

### Choose measurements by the claim they support

Report a measurement where it supports a claim of the page, and present it as a table or a figure that the text introduces and explains. Compare what changes the outcome, and include a case that works as the baseline. Leave out a table whose rows differ only by a constant factor. State the conditions, such as the CPUs, the memory, and the heap limit, from the command that was run.

| Avoid | Write |
|---|---|
| トランポリンのクラスごとに時間を並べた表 (every row ends in the same error after a similar time) | `hashCode()` が再帰するノードと再帰しないノードを、2種類のトランポリンと組み合わせた表 (the outcome differs) |

Left to review.

### Give a quantity its measurement and its baseline

Don't write a quantity without a basis (数 KB, 数秒), or modifiers that cancel each other (小さい重い要素). Give the measured value with its unit, and the baseline that makes it large or small: 1,003 B のペイロードで 16.8 s (循環のない同じグラフでは 88 ms). A relative phrase with its basis stated (要素数 1,000 程度の小さい List) is fine.

A general statement doesn't carry the numbers of one measurement, because they read as if they held everywhere. State the general claim with an approximate magnitude, then give the measurement in the next sentence, introduced as one (実際、Java で計測した結果、…), or in a table.

| Avoid | Write |
|---|---|
| ペイロードは少ない処理量と数バイトの入力で… | 逆直列化は、スタック上限までの再帰呼び出しだけを行ってエラーで終わります。 (with the measured size on the runtime page) |
| 最初は小さい重い要素で試します。 | 最初は要素数の少ない List で試します。 |
| Java では、約 100 バイトのペイロードで、逆直列化は 14～51 ms でエラーで終わります。 | 攻撃者は、100 B 程度の小さいペイロードでも、逆直列化をエラーで終わらせられます。実際、Java で 79 B と 112 B の最小のペイロードを計測した結果、`readObject` は 51 ms 以内に `StackOverflowError` を投げました。 |

Write a measurement as a result, in the past tense, with the range it covers (検証では, Java 8～25 で計測したところ). Don't turn it into a general statement in the present tense, which claims more than was measured. Say that a value was measured or observed (計測しました, 観測しました), not that it was obtained (得ました).

| Avoid | Write |
|---|---|
| `readObject` は 51 ms 以内に `StackOverflowError` を投げます。 | Java 8～25 で計測したところ、`readObject` は 51 ms 以内に `StackOverflowError` を投げました。 |
| 次の結果を得ました。 | 次の値を計測しました。 |

Call a test that this repository ran a verification: 検証したところ, 検証では. Don't write 試したところ or 再現では, which read as an informal try.

| Avoid | Write |
|---|---|
| Java 21 で試したところ、… | Java 21 で検証したところ、… |
| `examples/java/stack-overflow-handling` の再現では、… | [`stack-overflow-handling`](../examples/java/stack-overflow-handling/README.md) で検証したところ、… |

Checked by `banned-words` for 試したところ and 再現では on the Turtles documents.

After 〜で検証しました。 the reader expects the result. Don't follow it with a sentence of conditions. Put the conditions into the sentence that says what was verified, as modifiers, or mark the next sentence as conditions with a connective such as ここで、. Where there are many conditions, a list after 検証の条件は次のとおりです。 reads best; whether two conditions need a list depends on the context.

| Avoid | Write |
|---|---|
| …を増幅対象の部分グラフにして検証しました。ルートオブジェクトは `HashSet` で、環境は 1 CPU とヒープ 256 MiB です。 | …を増幅対象の部分グラフにして検証しました。検証の条件は次のとおりです。 (followed by a list: the root object, the environment, the Java versions) |
| (conditions as modifiers) | 1 CPU とヒープ 256 MiB の環境で、…を増幅対象の部分グラフにして検証しました。逆直列化に掛かる時間は次のとおりです。 |

Left to review: a pattern can't tell a result from a condition.

When pages state the same measured quantity, they use the same bound and the same expression (51 ms 以内). Don't round a value into 程度 on the page that holds the measurement, where the estimate would contradict the data next to it.

Start a section or a paragraph with the general claim, and put the measurement after it as support (実際、…で計測した結果). State one measurement on one page; other pages link to it, or say how their environment differs when they give their own value. Two pages that give 14～25 s and 13.6 s for the same thing without naming the environments leave the reader with a contradiction.

| Avoid | Write |
|---|---|
| (a section that opens with) Java 21 で計測した結果、逆直列化は 51 ms 以内に…。 | 攻撃者は小さいペイロードで逆直列化をエラーで終わらせられます。実際、Java で計測した結果、… |

A ratio derived from measured ranges holds at both ends of the ranges. Compute it from the combinations of the ends, and give a value or a range that covers all of them, or give only the ratio of values measured together. Otherwise the reader can't check the ratio against the measurements next to it.

| Avoid | Write |
|---|---|
| (14～25 s and 0.9～1.5 ms) List を1回ハッシュ計算する時間の約1万倍である | List を1回ハッシュ計算する時間の約1万～3万倍である, or the ratio of one version's pair (約 15,000 倍) |

Checked by `banned-words` for 数 before a unit (数キロバイト, 数 KB, 数十 ms), together with the unit rule in [Write units as symbols](#write-units-as-symbols). Whether a general statement carries measured numbers, the order of claim and measurement, and ratios are left to review.

### Cite a source for what it supports

A citation number supports the sentence it is attached to. Don't attach a source that says something else, such as an API document that only states a class hierarchy, to a claim about applications. Split the sentence and put the citation where it belongs.

| Avoid | Write |
|---|---|
| 多くのアプリケーションは `Exception` を捕捉するので、`StackOverflowError` は漏れることがあります[7]。 ([7] only says that it is a subclass of `Error`) | `StackOverflowError` は `Error` のサブクラスです[7]。`Exception` だけを捕捉するアプリケーションでは、… |

A finding that many people have pointed out isn't presented as the discovery of the one source cited for it. Write X などが指摘しているように.

| Avoid | Write |
|---|---|
| Trail of Bits によれば、… | Trail of Bits などが指摘しているように、… |

Left to review: the reviewer opens every cited source and checks it against the sentence.

### Show a missing source in a card

The first hard rule in [`AGENTS.md`](../AGENTS.md#hard-rules) allows some techniques and variants that no public source describes directly. For those, say so in a card at the start of the section, not in the body text. The card has the same wording on every page, so that readers recognize it. It says what the section is based on, because a missing source doesn't mean that the content is wrong. Look for a source first, for example in the paper that defines the technique and in the bug system of the runtime, and prefer a source to the card.

| Language | Card |
|---|---|
| English | > **Sources:** We found no public source that describes this technique directly. This section is based on the listed references and on measurements. |
| Japanese | > **出典について：** この節の手法を直接説明した公開資料は見つかっていません。内容は、参考文献に挙げた資料と動作の測定に基づいています。 |

Left to review.

### Base a detection on a comparison that changes one thing

When a black-box test draws a conclusion, compare payloads that differ only in the property being tested. A comparison that changes two things at once has another explanation.

| Avoid | Write |
|---|---|
| 増幅対象の部分グラフを大きくすると応答時間が延びる場合、自分自身への参照が増幅対象の部分グラフの処理を再帰の深さ倍にしています。 | 同じ増幅対象の部分グラフを持つ2つのペイロードを送ります。1つは循環を閉じたペイロード、もう1つは循環を閉じないペイロードです。循環を閉じたペイロードの応答時間だけが大きく延びる場合、… |

Left to review.

### Concepts before the tool

The documents explain a technique by its concepts: the shape of the object graph, the classes that serve as nodes and trampolines, and the methods that deserialization reaches. dsdos is one way to reproduce it, and its parameters are names for those concepts, not the concepts themselves. A passage that explains a mechanism through a parameter, its values, or its syntax makes the reader learn the tool to follow the technique, and it goes out of date when the tool changes.

So a section other than Reproduction names the concept and the classes, and doesn't name a dsdos parameter, a value of one, or the syntax that combines them. Reproduction gives the `generate` and `test` commands and maps the parameters to the concepts that the earlier sections explain, linking to the tool's README for the rest. Elsewhere, a document can say in a separate sentence that dsdos offers a choice, with a link, after the concept has been explained. The same applies to the measurements under Impact: describe the graph that was measured, not the command line that produced it.

| Avoid | Use instead |
|---|---|
| The path is the chain given as the `trampoline` parameter: comma-separated `method:gadget` links | The path is a chain of classes: a class whose deserialization calls `toString()` on the node, reached from a class whose deserialization compares two objects |
| `trampoline` パラメータが与えるクラスの連鎖 | 逆直列化の途中で〜を呼ぶクラスの連鎖 |
| With a cycle (`cycle=self`) | With the collection that contains itself |
| a list of `count` references | a list of many references to the same object |
| The `badattribute` gadget | `BadAttributeValueExpException` |

The local rule `tool-in-reproduction` checks this in `docs/`. Outside a section titled Reproduction (再現), it reports a code span that holds a `--param` option, an assignment to a parameter of the vocabulary in [`tools/SPEC.md`](../tools/SPEC.md#parameter-vocabulary) such as `depth=26`, a chain of `method:gadget` links, or a code span directly followed by parameter (パラメータ). It can't tell when a plain word or the value of a choice, such as `count` or `tostring`, refers to dsdos, so those are left to review. The vocabulary in the rule's options follows the SPEC; add a name to both in the same change.

## Google developer documentation style guide

The English documents follow the Google developer documentation style guide for spelling, word choice, and punctuation. The table lists the rules that textlint checks and where each is configured.

| Rule | Checked by |
|---|---|
| American spelling (serialization, behavior) | `common-misspellings`, prh for the -ise forms |
| Word list: preceding for above, email, filename, open source, regular expression, to for in order to | prh |
| for example and that is instead of e.g. and i.e.; no via | prh, `banned-words` |
| No human qualities for software (sees, tells) | `banned-words` |
| No words that date the text (currently, latest, soon) | `banned-words` |
| Commas and periods inside quotation marks | `banned-words` |
| Sentence case for headings | `en-capitalization` |
| Negation contractions (isn't, doesn't, can't) | prh |

Two rules change the most text. **Negation contractions** (isn't, doesn't, can't) are used throughout, because a reader who scans can miss the not in is not; to stress a negation, write it in italics. **A serial comma** goes before and or or in a list of three or more items (zones, regions, and multi-regions), because without it the last two items can read as one.

Some choices apply the guide rather than depart from it. **application** stays, as the word list allows for complex software such as servers. **killed** stays where it names what the operating system does to a process, since the word list only asks to avoid kill when possible. **JVM, JDK, and JRE** aren't spelled out, because the guide spells out only abbreviations that are likely to be unfamiliar to the audience and every page that uses them is about Java; other abbreviations are spelled out on first use on each page, for example JDK Enhancement Proposal (JEP) 290.

The other rules are left to review, because a pattern can't tell when they apply. Examples are the serial comma, which a pattern can't tell from a comma between clauses, preferring the active voice, using will only for an action that happens later, spelling out numbers from zero through nine except technical quantities such as a width or a depth, starting the text after a colon in lowercase, using parentheses and semicolons sparingly, avoiding etc., and spelling out an unfamiliar abbreviation on its first use on a page.

## 公用文作成の考え方

The Japanese documents follow 公用文作成の考え方 as explanatory documents for general readers (解説・広報等). The table lists the rules that textlint checks and where each is configured.

Where a word can be written in kana or in kanji, the jōyō table decides: if it gives the kanji with that reading, write the kanji (掛かる, 関わる), unless 公用文作成の考え方 writes the word in kana, as it does for formal nouns, auxiliary verbs, and some adverbs and conjunctions (こと, とき, ていく, ただし). When the synonym check finds both spellings in a document, add the word to prh.ja.yml following this rule. Words whose kana form is also correct in another use are left to review instead: さらに is 更に as an adverb but stays in kana as a conjunction, and 〜し得る isn't checked because え and うる also occur inside other words.

| Rule | Checked by |
|---|---|
| Kanji only from the jōyō list | local rule `joyo-kanji` |
| A word in kanji where the jōyō table gives its reading, unless one of the rules below writes it in kana | prh for each word; `@textlint-ja/no-synonyms` (Sudachi synonym dictionary) finds both spellings in one document |
| Formal nouns, auxiliary verbs, and other words in kana (こと, とき, ていく, ない, できる, ほか) | `ja-hiragana-keishikimeishi`, `ja-hiragana-hojodoushi`, prh |
| Conjunctions and adverbs in kanji (及び, 又は, 並びに, 若しくは, 例えば, 既に, 全て) | prh |
| Small kana, ヴ | local rule `katakana-orthography` |
| Commas in numbers of four or more digits, except years | `banned-words` |
| 3 か所, 7 か月, not ヶ所 or カ月 | `banned-words` |
| 、 and 。, not ， and ． | `banned-words` |
| Half-width Latin letters and digits | `banned-words` |
| Half-width parentheses (see below) | `banned-words` |
| No repetition marks other than 々 | `banned-words` |
| である, not だ, in the plain style | local rule `dearu-style` |
| すべき, not するべき; no べく or べし | `banned-words` |
| No literary forms (ごとく, べからざる, 大いなる) | `banned-words` |
| No excessive honorifics (ございます, 申します, 参ります) | `banned-words` |
| No redundant expressions (まず最初, 従来から, 違和感を感じる) | `banned-words`, `ja-no-redundant-expression` |
| No ？ or ！ | `no-exclamation-question-mark` |
| No double negatives | `no-double-negative-ja` |
| No repeated particles in a sentence | `no-doubled-joshi` |

This repository departs from 公用文作成の考え方 in these points:

- **Long vowel marks** are dropped at the end of a word of three or more morae (see [Katakana](#katakana)).
- **Sentence length** is limited to 100 characters. 公用文作成の考え方 suggests checking a sentence once it reaches 50 to 60 characters; that is a prompt for review, not a limit.
- **脆弱** is allowed in 脆弱性 and 脆弱な, as the established term for a vulnerability, although 脆 isn't a jōyō kanji.
- **Parentheses** are half-width ( ), not full-width （ ）, as the maintainer prefers. Like other half-width text, they take a space on the outside next to Japanese text (処理系の知識 (メモリ割り当てなど) と), but not next to 、, 。, ： or inside them. Code spans and quoted source text keep their own characters.
- **Numbers counted with つ** are written in Arabic numerals (1つ, 2つ), not in kanji (一つ, 二つ), as the maintainer prefers; the preset rule `arabic-kanji-numbers` of `preset-ja-technical-writing` checks this.

**Okurigana** follow the main rule (本則) of 送り仮名の付け方, also for the 186 compound nouns that official notices write without okurigana (呼び出し, 組み合わせ, not 呼出し, 組合せ). 公用文作成の考え方 allows this in explanatory documents for general readers; it isn't a departure.

The other rules can't be checked mechanically and are left to review. Examples are using から for a starting point and より only for comparisons, putting three or more parallel items into a list, keeping one point per sentence, placing a modifier next to what it modifies, and ending a sentence inside parentheses with 。 before the closing parenthesis.
