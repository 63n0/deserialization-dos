---
name: apply-style
description: まだ改稿していない日本語の文書を style/ の規則に合わせて書き直し、改稿済みの文書に加える (Issue #22 の作業)。
---

# 文書を規則に合わせる

[改稿済みの文書](../../../style/README.md#改稿済みの文書) に入っていない日本語の文書を、全ての規則に合わせて書き直す。Lint が報告する所だけでなく、レビューで確かめる規則も適用する。

## 手順

1. 文書のパスを `.textlintrc.ja.json` の4か所 (`banned-words` の `scopes.revised`、`sentence-hints`、`pointing-back`、`undefined-compound` の `paths`) に加える。ディレクトリ単位で加える場合は、その下の全ての日本語の文書が対象になる
2. `npx textlint --config .textlintrc.ja.json <file>` で指摘と警告を集める
3. 指摘を直す。直すときは規則の ID を確かめ、語を替えるだけで済ませない。主語や動詞の指摘は文を書き直す (S-2、S-8)
4. [`style/ja-sentence.md`](../../../style/ja-sentence.md)、[`style/structure.md`](../../../style/structure.md)、[`style/content.md`](../../../style/content.md) を通読し、Lint が確かめない観点で文書を直す
5. 内容 (説明の順序、概要が何から始まるか) が変わったら、英語の原文を同じ変更で直し、訳の `source-commit` を新しいコミットに合わせる
6. `npm run lint` を通す
7. [review-docs](../review-docs/SKILL.md) でレビューする
8. Issue #22 のチェックリストの項目を、PR の番号と共に更新する
