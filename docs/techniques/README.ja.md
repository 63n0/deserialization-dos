---
title: 手法
weight: 10
source-commit: 177c5e4fd849
---

各手法は、処理系に依存しない形で一度だけ記述します。各手法のページには、成立に必要な要件と、処理系とシリアライザの組ごとに成立するかどうか、及びその理由を記述します。

- [SerialDOS](serialdos/README.ja.md)：入れ子になったコレクションで、ハッシュ値の計算量が深さに対して指数的に増えるもの (CPU)
- [Pufferfish](pufferfish/README.ja.md)：入れ子になったコレクションで、文字列への変換が深さに対して指数的に増え、その結果をメモリに保持するもの (メモリと CPU)
- [Turtles all the way down](turtles/README.ja.md)：自分自身を含むコレクションで、ハッシュ値の計算がスタックの上限に達するまで再帰するもの (スタック)
