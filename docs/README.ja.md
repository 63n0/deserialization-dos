---
title: Deserialization DoS
source-commit: 44cfb1e5117a
---

> **AI の利用について：** このドキュメントは AI を利用して作成しています。誤りを見つけた場合は [issue](https://github.com/63n0/Deserialization-DoS/issues) でお知らせください。

逆直列化に起因するサービス拒否 (DoS) を扱います。対象は、ネイティブの直列化機構や、オブジェクトグラフを復元する直列化ライブラリが、信頼できない入力からオブジェクトを再構築する過程で起きる CPU・メモリ・スタックの枯渇です。

ドキュメントは作成中です。

## 構成

- [手法](techniques/README.ja.md)が主軸である。各手法を処理系に依存しない形で記述し、その要件、成立する処理系とシリアライザ、成立しない組ではその理由を併せて記述する
- [処理系](runtimes/README.ja.md)では、手法が依拠する知識として、処理系そのものの知識と、その処理系の各シリアライザの知識を記述する

特定の処理系とシリアライザにおける手法は `<runtime>/<serializer>/<technique>` で識別します (例：`java/jdk/serialdos`)。[dsdos](../tools/README.md)と[ラボ](../labs/README.md)でも同じ識別子を使います。

## ライセンス

このドキュメントは [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.ja) で提供します。
