---
title: 手法
weight: 10
source-commit: 04ea701c3fd6
---

各手法は、処理系に依存しない形で一度だけ記述します。各手法のページには、成立に必要な要件と、処理系とシリアライザの組ごとに成立するかどうか、及びその理由を記述します。

- [SerialDOS](serialdos/README.ja.md)：入れ子になったコレクションで、ハッシュ計算の処理量が入れ子の深さに対して指数的に増えるもの (CPU)
- [Turtles all the way down](turtles/README.ja.md)：自分自身を参照するコレクションで、ハッシュ計算による再帰呼び出しがスタック上限まで続くもの (スタック)
- [Pre-Allocation](pre-allocation/README.ja.md)：ストリーム内の配列長を基に、要素を読む前に配列を割り当てる手法 (ヒープ)
