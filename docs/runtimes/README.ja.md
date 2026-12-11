---
title: 処理系
weight: 20
source-commit: 66a9a7bfb18e
---

処理系ごとに、その `README` で処理系そのもの（メモリの確保、ハッシュ化、再帰、コレクションなど）を記述します。あわせてシリアライザごとに1ページを設け、そのシリアライザがオブジェクトをどう復元するか、どう制限できるかを記述します。

- [Java](java/README.ja.md)。シリアライザ [`jdk`](java/jdk.ja.md)（`java.io.ObjectInputStream`）
