---
title: Java における SerialDOS
source-commit: 177c5e4fd849
---

識別子：`java/jdk/serialdos`

## 実現方法

Java では、ペイロードは [SerialDOS](README.ja.md#仕組み) で説明したグラフで、標準ライブラリのコレクションと `String` の目印からなり、`java.io.ObjectOutputStream` で書き出されます。クラスパス上のそれ以外のものは必要ありません。Coekaerts による元のペイロードでは、すべてのコレクションが `java.util.HashSet` で、幅は 2 です。

[要件](README.ja.md#要件)は次のように満たされます。

- **多対多パターン**：[`ObjectOutputStream`](../../runtimes/java/jdk.ja.md#デシリアライズの仕組み) は各コレクションを一度だけ書き、以降はそれを後方参照するので、幅 2 のペイロードは1段あたり約 57 バイトしか増えません。
- **子に再帰するメソッド**：ノードのクラスの `hashCode()` です。`Set` と `List` の契約はハッシュコードを内容から定義しており、`java.util` の実装は呼び出しのたびに要素をたどって計算します（[ハッシュと等価性](../../runtimes/java/README.ja.md#ハッシュと等価性)を参照）。`HashSet`、`LinkedHashSet`、`ArrayList`、`LinkedList`、`Vector`、`java.util.concurrent.CopyOnWriteArrayList` のいずれもノードになります。
- **トランポリン**：ハッシュに基づくコレクションの `readObject` メソッドです。各要素（またはキー）をハッシュ表に入れるので、その `hashCode()` を呼び出します（[再構築中のコールバック](../../runtimes/java/jdk.ja.md#再構築中のコールバック)を参照）。`HashSet`、`LinkedHashSet`、`HashMap`、`LinkedHashMap`、`Hashtable`、`java.util.concurrent.ConcurrentHashMap` のいずれもトランポリンになります。マップの場合、ノードはそのキーです。

これらのノードとトランポリンのクラスのどの組み合わせも、Java 8、11、17、21、25 でデシリアライズされ、再帰します。どれを選ぶかは2つの理由で重要です。1つ目は、[フィルタ](../../runtimes/java/jdk.ja.md#型の検証)から見えるクラスが異なることです。攻撃者は、ある許可リストが受け付ける組み合わせを選べます。

- `ConcurrentHashMap` 以外のハッシュに基づくクラスはすべて、`readObject` の中で `java.util.Map$Entry` の配列を検証させます。フィルタはこの配列を要素の型でパターンと照合します。
- `ArrayList`、`Vector`、`CopyOnWriteArrayList` では、フィルタが `java.lang.Object` の配列を検査します。`LinkedList` ではそうなりません。
- `ConcurrentHashMap` は、`ConcurrentHashMap$Segment` とその配列、そして `java.util.concurrent.locks.ReentrantLock` のクラス群を持ち込みます。これらは互換性のためにシリアライズ形式に含まれています。
- `Vector` は要素の配列をオブジェクトとして書き出すので、フィルタが数える入れ子の深さと参照の数が2倍になります。

2つ目は、コストが定数倍異なることです。ノードがハッシュに基づくコレクションであれば、入れ子になった各 `readObject` も再構築の際に自分の要素をハッシュします。ノードがリストであれば、ハッシュするのはルートのトランポリンだけです。幅 2、深さ 1 から 16 の `HashSet` のグラフをデシリアライズする間の `hashCode()` の呼び出しをすべて数えたところ、合計は1段ごとに2倍になり、深さ `n` に対して約 `9 × 2^n` 回でした。これは、Dietrich らが `5 × 2^(n−1) − 2` と数えたルートの呼び出し木だけの場合より、定数倍多い値です。

元のペイロードをデシリアライズしている間のスレッドダンプには、次の呼び出し経路が現れ、`AbstractSet.hashCode` が段ごとに1回ずつ繰り返されます。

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

## 再現

```bash
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
```

`depth` は段の数（既定値 100）、`width` は1段あたりのコレクションの数（既定値 2）、`node` は各段のコレクションのクラス、`trampoline` はルートのクラスです。選択肢は `./dsdos java describe java/jdk/serialdos` で表示されます。ほかの JDK のバージョンは、別の `JDK_VERSION` でイメージをビルドすれば試せます。[Java のツール](../../../tools/java/README.md)を参照してください。

## 影響

ペイロードをデシリアライズすると、1つのスレッドがハッシュコードの計算で占有されます。時間は `width^depth` に比例して増え、メモリ使用量はほぼ一定です。実用的などの大きさでも、`readObject` は例外を投げることも戻ることもなく、何もログに残りません。

### 観測結果

すべての結果は、OpenJDK 21.0.13（Temurin）上の `test` によるもので、1 CPU（Intel Xeon @ 2.30 GHz）、メモリ 1 GiB に制限したコンテナで、ヒープの上限を 512 MiB として測定しました。デシリアライズするプロセスの常駐メモリのピークは、どの実行でも 39〜45 MiB でした。

元の形（`HashSet` のノードとトランポリン、幅 2）：

| 深さ | ペイロード（バイト） | 結果 | 時間（ミリ秒） |
|---:|---:|---|---:|
| 20 | 1,184 | completed | 134 |
| 22 | 1,298 | completed | 295 |
| 24 | 1,412 | completed | 889 |
| 26 | 1,526 | completed | 3,039 |
| 28 | 1,640 | completed | 11,761 |
| 30 | 1,754 | completed | 46,329 |
| 100 | 5,744 | timeout | > 120,000 |

同じ条件で、Java 8u514、11.0.33、17.0.21、25.0.5 では、深さ 26 で 2.7〜3.1 秒かかりました。

ほかのノードのクラス（`HashSet` のトランポリン、幅 2）：

| ノード | 深さ 24（ミリ秒） | 深さ 26（ミリ秒） |
|---|---:|---:|
| `HashSet` | 872 | 3,176 |
| `LinkedHashSet` | 694 | 2,429 |
| `Vector` | 908 | 3,330 |
| `LinkedList` | 250 | 689 |
| `ArrayList` | 189 | 482 |
| `CopyOnWriteArrayList` | 182 | 463 |

`HashSet` のノードでは、トランポリン `LinkedHashSet`、`HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` は、深さ 24 で 888〜912 ミリ秒、深さ 26 で 3,090〜3,201 ミリ秒かかりました。`ArrayList` のノードと `HashMap` のトランポリンでは、深さ 28 で 1,565 ミリ秒、深さ 30 で 6,239 ミリ秒かかりました。

より大きな幅（`HashSet` のノードとトランポリン）：

| 幅 | 深さ | ペイロード（バイト） | 結果 | 時間（ミリ秒） |
|---:|---:|---:|---|---:|
| 4 | 12 | 1,865 | completed | 473 |
| 4 | 13 | 2,021 | completed | 1,596 |
| 8 | 8 | 3,581 | completed | 405 |
| 8 | 9 | 4,057 | completed | 2,429 |
| 16 | 6 | 8,465 | completed | 379 |
| 16 | 7 | 10,067 | completed | 4,418 |
| 16 | 8 | 11,669 | timeout | > 60,000 |

## 対策

**信頼できない入力に `ObjectInputStream` を使わない**ことは、ここで挙げる中でペイロードの形に左右されない唯一の対策です。

### クラスの許可リスト

**[`ObjectInputFilter`](../../runtimes/java/jdk.ja.md#型の検証) によるクラスの許可リスト**でペイロードを止められるのは、ノードとトランポリンの組み合わせを1つも受け付けない場合だけです。ペイロードに含まれるのは、コレクションと、コレクションが検証させる配列と、文字列だけで、文字列はクラスの検査の対象にもなりません。次の許可リストは、どれもペイロードを通します。

- `java.util.HashSet;java.util.Map$Entry;!*` は元のペイロードを受け付けます。
- `java.util.Hashtable;java.util.LinkedList;java.util.Map$Entry;!*` は、`Hashtable` の下の `LinkedList` のノードを受け付けます（深さ 26 で 679 ミリ秒）。
- `java.util.HashMap;java.util.ArrayList;java.util.Map$Entry;java.lang.Object;!*` は、`HashMap` の下の `ArrayList` のノードを受け付けます（深さ 26 で 497 ミリ秒）。

配列の要素の型を外しても防御にはなりません。`java.util.Map$Entry` や `java.lang.Object` がなければ同じ許可リストはペイロードを拒否しますが、それらのコレクションを含む正当なストリームもすべて拒否するので、アプリケーションで使える許可リストにはそれらが含まれているはずです。許可リストが SerialDOS を止めるのは、ハッシュに基づく集合やマップを1つも含まない場合（`java.util.HashSet;!*` は足りない配列のために、`!java.util.HashSet` は集合そのもののために拒否されます）か、内容によってハッシュコードが決まるコレクションを1つも含まない場合です。

### グラフの制限

**深さと参照の数の制限（`maxdepth`、`maxrefs`）**は組み合わせる必要があります。攻撃者は深さの代わりに幅を使えるからです（[仕組み](README.ja.md#仕組み)を参照）。フィルタから見ると、深さ `n` のペイロードの入れ子は `n + 1` 段（`Vector` のノードではその2倍）で、参照の数は約 `n × width²`、幅 2 なら1段あたり約5個です。

- `maxdepth` だけでは処理量に上限はかかりません。`maxdepth=10` は元のペイロードを拒否しましたが、幅 16、深さ 9 の 13 KB のペイロードを受け付け、これは 20 秒以内に終わりませんでした。
- `maxrefs` だけでも上限はかかりません。`maxrefs=1000` は深さ 100 の元のペイロードを受け付け、これは 20 秒以内に終わりませんでした。
- 両方を組み合わせると、処理量は両方の制限に収まる範囲に限られます。`maxdepth=10;maxrefs=100` は幅 8、深さ 9 を 72 ミリ秒以内に拒否し、幅 3、深さ 8 を受け付けました（27 ミリ秒で完了）。`maxdepth=10;maxrefs=1000` は幅 8、深さ 9 を受け付け（2,470 ミリ秒）、`maxdepth=10;maxrefs=10000` は幅 16、深さ 9 を受け付け、これは 20 秒以内に終わりませんでした。

最後の組み合わせは、10段までの深さで1万個までのオブジェクトを持つ任意のオブジェクトグラフを受け付けます。これは正当なデータとして珍しくない大きさですが、終わらないペイロードも受け付けてしまいます。したがって、攻撃のコストを小さく抑える制限は通常のデータの形よりはるかに低く、入口ごとに、そこが受け取る最大の正当なストリームから決める必要があります。

**サイズの制限（`maxbytes`）**は弱い対策です。ペイロードは小さく、しかも内側のコレクションはストリームの残りを読んでいる途中でハッシュされます。`maxbytes=1500` では、深さ 28 の元のペイロードが拒否されたのは約1秒の計算の後でした。

**配列の長さの制限（`maxarray`）**は SerialDOS に対して何も加えません。コレクションが検証させる配列の長さは要素の数（幅と目印の数）から決まるので、短いままです。

**コンテキストに応じたフィルタ**（`jdk.serialFilterFactory`、JEP 415）を使うと、アプリケーションはストリームごとに異なる許可リストと制限を適用できるので、上で述べたように入口ごとに制限を設定できます。すべてのストリームに `maxdepth=10;maxrefs=100` を合成するファクトリは、Java 17、21、25 で、幅 8、深さ 9 を拒否し、深さ 8 を受け付けました。Java 11 にはファクトリがなく、このプロパティを警告なしに無視したので、同じペイロードは 2,261 ミリ秒で完了しました。Java 8 と 11 では、プロセス全体のフィルタかストリームごとのフィルタしか選べません。

### 時間の制限

**デシリアライズしているスレッドのタイムアウト**では処理は止まりません。`AbstractSet.hashCode()` は割り込みを確認しません。`Future.get` がタイムアウトし、`Future.cancel(true)` でワーカーに割り込んだ後も、ワーカーは走り続け、その後の5秒間 CPU コアを1つ使い切りました。`Thread.stop()` は、Java 8、11、17 ではこのようなスレッドを止めましたが、Java 21 と 25 では `UnsupportedOperationException` を投げました（[計算の停止](../../runtimes/java/README.ja.md#計算の停止)を参照）。

**デシリアライズを別のプロセスで実行し**、時間の上限を超えたらプロセスを強制終了すれば、どの Java のバージョンでも処理は止まります。ツールの `test` はこの方法をとっています。プロセスの起動かワーカープロセスのプールが必要になり、デシリアライズしたオブジェクトは別の形でアプリケーションに渡す必要があります。

**割り込みの確認を注入する**方法（Dietrich らの *SecureObjectInputStream*）は、プロセス内でタイムアウトを有効にします。デシリアライズは専用のスレッドファクトリが作るワーカースレッドで実行されます。タイムアウトするとワーカーに割り込みがかかり、標準ライブラリに織り込まれた AspectJ のアスペクトが、`java.util` のすべての `hashCode()` の冒頭で、現在のスレッドがそのワーカーで、かつ割り込まれていれば、非検査例外を投げます。Java 21 での再現では、AspectJ 1.9.27 でアスペクト `before(): execution(int java.util.*.hashCode())` を `java.util` のクラスに織り込み、`--patch-module java.base=...` で読み込み、ファクトリが設定したスレッド名でワーカーを識別しました。2秒後に割り込んだデシリアライズの結果は次のとおりです。

- 深さ 40 の元のペイロードで、織り込みなしの場合、ワーカーは割り込み後の3秒間に 2,996 ミリ秒の CPU を使いました。
- 織り込みありの場合、同じ期間の使用は 0 ミリ秒でした。次の `hashCode()` が例外を投げ、デシリアライズが終わりました。
- 織り込みありでも、ファクトリが作ったのではないスレッドでは 2,987 ミリ秒でした。ガードがサンドボックス外のスレッドを対象外にするので、アプリケーションのほかのコードには影響しません。
- 織り込みありで深さ 60 のペイロードの場合、`ArrayList` のノードは止まりました（0 ミリ秒）が、`CopyOnWriteArrayList` のノードは止まりませんでした（2,991 ミリ秒）。このクラスは `java.util.concurrent` にあり、ポイントカット `java.util.*` に一致しないからです。

最後の例が主な制約です。この対策で止まるのはポイントカットが指定する子に再帰するメソッドだけで、攻撃者はクラスパス上のサードパーティライブラリのクラスも含め、その外にあるノードのクラスを選びます。ポイントカットは、フィルタが受け付ける、内容に基づくハッシュコードを持つすべてのクラスに広げる必要があります。また、この対策は `java.base` のバイトコードを書き換えるので、Java 9 以降では `--patch-module`（または改変した実行時イメージ）が必要で、JDK を更新するたびにやり直す必要があります。この再現でのオーバーヘッドは小さく（深さ 22 のペイロードのデシリアライズは、織り込みありで 207〜213 ミリ秒、なしで 200〜211 ミリ秒）、一方 Dietrich らは DaCapo ベンチマークで最大 37% を測定しています。

## 参考文献

- Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 5.3 to 5.6: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
- `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
- AspectJ: <https://eclipse.dev/aspectj/>
