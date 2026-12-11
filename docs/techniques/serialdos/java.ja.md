---
title: Java における SerialDOS
source-commit: 3b3400a2393c
---

識別子：`java/jdk/serialdos`

## Realization

Java では、集合として `java.util.HashSet` を、目印として `String` を使います。ペイロードは [SerialDOS](README.ja.md#mechanism) で説明したグラフを `java.io.ObjectOutputStream` で書き出したもので、クラスパス上のほかのものは何も必要ありません。

[要件](README.ja.md#requirements)は次のように満たされます。

- **多対多パターン**：ルートより下のすべての `HashSet` は、2つの集合の要素であり、かつ2つの集合を含みます。[`ObjectOutputStream`](../../runtimes/java/jdk.ja.md#how-deserialization-works) は各集合を一度だけ書き出し、それ以降は後方参照で参照するので、ペイロードは1段あたり約57バイトしか増えません。
- **子に再帰するメソッド**：`AbstractSet` から継承した `HashSet.hashCode()` は、呼ばれるたびに要素のハッシュコードを合計します（[ハッシュ化](../../runtimes/java/README.ja.md#hashing-equality-string-conversion-and-comparison)を参照）。
- **トランポリン**：`HashSet.readObject` は、各要素を新しい `HashMap` に入れて集合を再構築し、その際に要素の `hashCode()` が呼ばれます（[再構築中のコールバック](../../runtimes/java/jdk.ja.md#callbacks-during-reconstruction)を参照）。

このペイロードをデシリアライズしている最中にスレッドダンプを取ると、次の呼び出し経路が見えます。`AbstractSet.hashCode` は1段ごとに1回ずつ繰り返されます。

```
java.util.AbstractSet.hashCode(AbstractSet.java:124)
...
java.util.AbstractSet.hashCode(AbstractSet.java:124)
java.util.HashMap.hash(HashMap.java:338)
java.util.HashMap.put(HashMap.java:618)
java.util.HashSet.readObject(HashSet.java:354)
...
java.io.ObjectInputStream.readObject(...)
```

ルートだけでなく、入れ子になったそれぞれの `HashSet.readObject` も、再構築のときに自分の要素をハッシュします。深さ 1 から 16 のグラフをデシリアライズする間の `hashCode()` の呼び出しをすべて数えると、合計は1段ごとに2倍になり、深さ `n` で約 `9 × 2^n` 回でした。これは、Dietrich らが `5 × 2^(n−1) − 2` と数えたルートの呼び出し木だけの場合よりも、定数倍多い値です。

挙動は Java 8、11、17、21、25 で同じです。

## Reproduction

```bash
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
```

`depth` は2本の鎖の段数です（既定値は 100）。ほかの JDK のバージョンは、`JDK_VERSION` を変えてイメージをビルドすれば試せます。[Java のツール](../../../tools/java/README.md)を参照してください。

## Impact

ペイロードをデシリアライズすると、1つのスレッドがハッシュコードの計算で占有されます。時間は深さが1段増えるごとに2倍になり、メモリ使用量はほぼ一定です。実用的などの深さでも `readObject` は例外を投げず、戻ることもなく、何もログに残りません。

### Observed results

OpenJDK 21.0.13（Temurin）で、CPU を1つ（Intel Xeon @ 2.30 GHz）、メモリを 1 GiB に制限したコンテナの中で、ヒープの上限を 512 MiB として `test` を実行した結果です。

| 深さ | ペイロード（バイト） | 結果 | 時間（ms） | 最大 RSS（MiB） |
|---:|---:|---|---:|---:|
| 20 | 1,184 | completed | 134 | 45 |
| 22 | 1,298 | completed | 295 | 45 |
| 24 | 1,412 | completed | 889 | 45 |
| 26 | 1,526 | completed | 3,039 | 45 |
| 28 | 1,640 | completed | 11,761 | 45 |
| 30 | 1,754 | completed | 46,329 | 45 |
| 100 | 5,744 | timeout | > 120,000 | 45 |

同じ条件で、Java 8u514、11.0.33、17.0.21、25.0.5 は、深さ 26 で 2.7 秒から 3.1 秒かかりました。

## Mitigation

**信頼できない入力に `ObjectInputStream` を使わない**ことが、ここではペイロードの形に左右されない唯一の対策です。

**[`ObjectInputFilter`](../../runtimes/java/jdk.ja.md#type-validation) によるクラスの許可リスト**は、`java.util.HashSet` を許可していなければペイロードを止めます。フィルタは何かがハッシュされる前に、最初の `HashSet` を拒否します。`HashSet` を許可している場合、許可リストは役に立ちません。ペイロードに含まれる、フィルタが検査するクラスは、`HashSet.readObject` が検査させる `java.util.Map$Entry` の配列だけで、目印の文字列はそもそもクラスの検査を受けません。`java.util.HashSet;java.util.Map$Entry;!*` という許可リストでは、ペイロード全体が通ります。内容からハッシュコードを計算する集合やマップを許可する許可リストであれば、どれも同じです。

**深さの上限（`maxdepth`）**は、入れ子が上限を超えた時点でペイロードを拒否します。フィルタには、深さ `n` のペイロードの入れ子が `n + 1` に見えるので、`maxdepth=26` は深さ 26 を数ミリ秒で拒否します。ただし、この上限はコストに上限をかけるだけです。`maxdepth=26` がまだ受け付ける深さ 25 は、上の条件で1件あたり 1.6 秒かかり、深さ 20 でも 0.1 秒を超えました。コストを小さく抑えられるほど低い上限は、同じくらい深く入れ子になった正当なオブジェクトグラフも拒否します。

**参照の数の上限（`maxrefs`）**も同様に働きます。ペイロードには1段あたり約5個の参照があり、`maxrefs=100` は深さ 28 を数ミリ秒で拒否し、`maxrefs=150` は通しました。

**サイズの上限（`maxbytes`）**は弱い対策です。ペイロードは小さいうえ、内側の集合はストリームの残りを読んでいる間にハッシュされます。`maxbytes=1500` では、深さ 28 は約1秒の計算の後でようやく拒否されました。

**デシリアライズしているスレッドのタイムアウト**では、処理は止まりません。`AbstractSet.hashCode()` は割り込みを確認しないからです。`Future.get` がタイムアウトし、`Future.cancel(true)` でワーカーに割り込んだ後も、ワーカーは走り続け、その後の5秒間 CPU コアを1つ使い切りました。時間の制限が有効なのは、デシリアライズを終了させられる場合だけです。たとえば、強制終了できる別のプロセスで実行する方法があり、ツールの `test` はこの方法を取っています。

## References

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- `java.util.HashSet` のソース（OpenJDK）: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
- `java.util.AbstractSet` のソース（OpenJDK）: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
