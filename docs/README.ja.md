---
title: Deserialization DoS
source-commit: b41c963eabdc
---

> **AI の利用について：** このドキュメントは AI を利用して作成しています。誤りを見つけた場合は [issue](https://github.com/63n0/Deserialization-DoS/issues) でお知らせください。

デシリアライズに起因するサービス拒否（DoS）を扱います。対象は、ネイティブのシリアライズ機構や、オブジェクトグラフを復元するシリアライズライブラリが、信頼できない入力を復元する過程で起きる CPU・メモリ・スタックの枯渇です。

ドキュメントは作成中です。

## 構成

- [手法](techniques/README.ja.md)が主軸です。各手法を処理系に依存しない形で記述し、その要件、成立する処理系とシリアライザ、それ以外で成立しない理由をあわせて記述します。
- [処理系](runtimes/README.ja.md)では、手法が依拠する知識として、処理系そのものの知識と、その処理系の各シリアライザの知識を記述します。

特定の処理系とシリアライザにおける手法は `<runtime>/<serializer>/<technique>` で識別します（例：`java/jdk/nested-hash-collection`）。[ツール](../tools/SPEC.md)と[ラボ](../labs/README.md)でも同じ識別子を使います。

## ライセンス

このドキュメントは [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.ja) で提供します。
