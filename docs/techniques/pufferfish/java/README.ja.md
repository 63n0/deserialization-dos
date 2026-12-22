---
title: Java における Pufferfish
linkTitle: Java
source-commit: 5a7bfb0
---

Java での Pufferfish のうち、処理系だけで決まる部分は、文字列化を通じてノードになるクラス、グラフの組み立て方、シリアライザに依存しない対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ固有の対策は、各シリアライザの文書で扱います。

- [`jdk`](jdk.ja.md) (`java/jdk/pufferfish`)

## 実現方法

[Pufferfish](../README.ja.md#仕組み) のグラフは、[Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) のものです。ただし、resource-monotonic なメソッドであるノードのクラスの `toString()` を呼ばせるように、ノードとトランポリンを選びます。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  共有参照を保持するシリアライザは各コレクションを一度だけ書く。[Java における SerialDOS](../../serialdos/java/README.ja.md#実現方法) と同じ
- **resource-monotonic な child-recursive なメソッド**\
  ノードのクラスの `toString()`。呼び出しのたびに要素から文字列を組み立てる ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)
- **トランポリン**\
  `ObjectInputStream` が再構築中に呼び出し、直接又は等価性のテストを通じて `toString()` に達するメソッド。[Java の jdk における Pufferfish](jdk.ja.md#トランポリン) を参照

`AbstractCollection.toString()` と `AbstractMap.toString()` は、全ての要素の `toString()` から文字列を組み立てます[[2]](#参考文献)。キャッシュせず、共有要素への対策もないので、結果は共有ノードの文字列を経路ごとに繰り返します。`BadAttributeValueExpException` の `readObject` は、Java 11 以前では、`SecurityManager` が無効な場合にオブジェクトを直接文字列化します。一方、Java 17 以降では文字列化しません。したがって、Java 17 以降では、このクラスは直接のトランポリンになりません。そこで、トランポリンは別のメソッドを通じて `toString()` に達します ([トランポリン](jdk.ja.md#トランポリン)を参照)。

### ノード

呼び出しのたびに要素から文字列を組み立てるコレクションなら、どれでもノードになります ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)。`ArrayDeque`、`ArrayList`、`LinkedList`、`HashSet` など `java.util` の List、Set、Queue、Deque が含まれます。`AbstractCollection.toString()` が要素から文字列化を定義し、これらのクラスはキャッシュや対策のためにオーバーライドしないからです[[2]](#参考文献)。

ノードの選択はトランポリンと関係します。グラフの最上段のノードを *トップのノード* と呼びます。トランポリンがハッシュに基づくコレクションを通じて `toString()` に達する場合、トップのノードが再構築中にまずハッシュされます ([トランポリンの選び方](../README.ja.md#トランポリンの選び方)を参照)。`HashSet` や `ArrayList` のように `hashCode()` が child-recursive なノードは、ハッシュのときに [SerialDOS](../../serialdos/README.ja.md) の計算を文字列化より前に走らせます。深いグラフでは、指数的に長いハッシュ計算が、文字列化より先に時間を費やします。一方、`ArrayDeque` の `hashCode()` は `Object` のもので、内容をたどりません[[4]](#参考文献)。したがって、トップのノードのハッシュは同一性のハッシュ値1つで済みます。先に計算を走らせず、トランポリンがそのまま文字列化に達します。このような性質から、`ArrayDeque` が [dsdos](../../../../tools/java/README.md) の既定のノードです。

### グラフの組み立て

グラフは、[Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と全く同じく、ルートオブジェクトからコレクションの公開メソッドで組み立てられます。トップのノードは、トランポリンが `toString()` に達する対象のオブジェクトです。段のコレクションを互いに不等にするマーカは、SerialDOS と同じく Set では必要です。List と Deque では不要です。

Java における Pufferfish は循環を加えません。非循環のグラフでも浅い深さでヒープを使い切るので、[SerialDOS の循環による増幅](../../serialdos/README.ja.md#循環による増幅)を重ねる必要はありません。

## 対策

Java では、メモリはヒープの上限か別プロセスで、時間は別プロセスで抑えます。[Pufferfish](../README.ja.md#対策) が記述するとおりです。アプリケーション自身のクラスは child-recursive な文字列化を避けられますが、標準のコレクションには当てはめられず、ほかの対策はシリアライザによります。

### メモリを制限する

ヒープの上限 (`-Xmx`、[メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照) は、結果が空きヒープを超えると文字列化を `java.lang.OutOfMemoryError` で失敗させます。そして、途中までの結果が回収可能になるので、JVM は続きます[[3]](#参考文献)。一方、`-XX:+ExitOnOutOfMemoryError` など `OutOfMemoryError` 時の動作を変えるオプションは、この失敗をプロセスの終了に変えます。

ただし、この上限は、失敗を逆直列化するスレッドだけにとどめません。ヒープが満杯の間は、別のスレッドの割り当てが先に `OutOfMemoryError` で失敗することがあります。したがって、ペイロードを運ぶリクエストが無関係な処理を失敗させることがあります ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。独立したヒープを持つ別プロセスは、この影響なしにメモリを制限します。

### 別プロセスで時間とメモリを制限する

時間とメモリの上限で終了する別プロセスは、どの Java のバージョンでも両方の資源を抑えます。これは [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) が時間を制限する対策として記述するもので、SerialDOS の時間の測定結果が当てはまります。加えて、メモリの上限 (子のヒープや、オペレーティングシステムの上限) が、結果によるアプリケーションのヒープの消費を止めます。一方、JVM の内側から逆直列化するスレッドを終了させてもメモリは抑えられません。タイムアウトが発火する前に結果がヒープを埋めうるからです。`Thread.stop()` も、Java 20 以降は常に `UnsupportedOperationException` を投げます ([計算の停止](../../../runtimes/java/README.ja.md#計算の停止)を参照)。

### child-recursive なメソッドを避ける

アプリケーション自身のクラスは、フィールドに持つコレクションを `toString()` で文字列化しなければ、ノードになりません。例えば、コレクションのフィールドを文字列化から外します。ただし、標準のコレクションは、この方法で変えられません。`AbstractCollection.toString()` と `AbstractMap.toString()` は、呼び出しのたびに要素から結果を組み立てます[[2]](#参考文献)。したがって、この対策は、シリアライザが標準のコレクションもノードとして拒む場合にだけ保護します。

### シリアライザによる対策

手法の残りの対策はシリアライザに関わり、[Pufferfish](../README.ja.md#対策) と [SerialDOS](../../serialdos/README.ja.md#対策) が付けた名前で、各シリアライザの文書で扱います。

**[信頼できないデータを逆直列化しない](../README.ja.md#serialdos-と共有する対策)** ことは、別プロセス以外でペイロードの形によらない唯一の対策です：[`jdk`](jdk.ja.md#信頼できないデータを逆直列化しない)

**[クラスを制限する](../README.ja.md#serialdos-と共有する対策)** ことは、シリアライザの型の検証によります：[`jdk`](jdk.ja.md#クラスを制限する)

**[グラフの大きさを制限する](../README.ja.md#serialdos-と共有する対策)** ことは、シリアライザの複雑さの制限によります：[`jdk`](jdk.ja.md#グラフの大きさを制限する)

**[共有参照を拒否する](../README.ja.md#serialdos-と共有する対策)** ことと **[経路の数を数える](../README.ja.md#serialdos-と共有する対策)** ことは、`jdk` が提供しないフックによります：[`jdk`](jdk.ja.md#jdk-では使えない対策)

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
