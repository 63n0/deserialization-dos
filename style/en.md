# 英語 (E)

英語の文書は、綴り、語の選択、句読点について Google developer documentation style guide に従う。綴りは同ガイドのとおり米国式にする。用語は [T-2](terms.md#t-2-英語の用語)、評価を含む語は [W](neutral.md) が定める。日本語の文の規則 ([S](ja-sentence.md)) のうち、主語の立て方、説明の順序、指す物を名前で書くことは英語にも適用する。

### E-1 Lint で確かめる Google の規則

次の規則は textlint で確かめる。

| 規則 | 確かめるルール |
|---|---|
| 米国式の綴り (serialization, behavior) | `common-misspellings`、-ise の形は prh |
| 語の一覧：above ではなく preceding、email、filename、open source、regular expression、in order to ではなく to | prh |
| e.g. と i.e. ではなく for example と that is。via を使わない | prh、`banned-words` |
| 時点に依存する語 (currently, latest, soon) を使わない | `banned-words` |
| 引用符の中にコンマとピリオドを置く (引用がコードや値ならコード書式にする) | `banned-words` |
| 見出しは sentence case | `en-capitalization` |
| 否定の短縮形 (isn't, doesn't, can't) | prh |
| 冗長な言い回しと決まり文句 | `write-good` (`tooWordy`, `cliches`, `illusion`) |
| 文の長さ 250 字、1文のコンマ 5 個まで | `sentence-length`、`max-comma` |

検査：表のとおり。

### E-2 否定の短縮形と serial comma を使う

否定は短縮形 (isn't, doesn't, can't) で書く。流し読みする読み手は is not の not を見落とす。否定を強調するときは斜体にする。3つ以上の列挙では and か or の前にコンマを置く (zones, regions, and multi-regions)。ないと最後の2つが1つに読める。

検査：prh (短縮形)。serial comma はレビュー (節の間のコンマと区別できないため)。

### E-3 ガイドを適用した結果として残す語

次の語は、ガイドから外れるのではなく、ガイドを適用した結果として残す。

- **application**：語の一覧が、サーバのような複雑なソフトウェアには使ってよいとしている
- **killed**：OS がプロセスにすることを指す場合。語の一覧は、できる限り避けるとしているだけである
- **JVM、JDK、JRE**：読み手が知らない可能性の高い略語だけを書き下すというガイドに従い、全ての文書が Java を扱うので書き下さない。ほかの略語は文書ごとの初出で書き下す (JDK Enhancement Proposal (JEP) 290)

検査：レビュー。

### E-4 パターンで確かめられないガイドの規則

次の規則はパターンで適用を判断できないので、レビューで確かめる：能動態を優先する、will は後で起きる動作にだけ使う、0 から 9 の数は書き下す (幅や深さのような技術的な量は除く)、コロンの後は小文字で始める、括弧とセミコロンを控える、etc. を使わない、知らない可能性のある略語を初出で書き下す。

検査：レビュー。
