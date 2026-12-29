---
title: Java における Pufferfish
linkTitle: Java
source-commit: 44c2ae1
---

Java での Pufferfish のうち、シリアライザによらない部分を扱います。具体的には、ノードになるクラス、グラフの組み立て方、対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ固有の対策は各シリアライザの文書で扱います。

- [`jdk`](jdk.ja.md) (`java/jdk/pufferfish`)

## 実現方法

[Pufferfish](../README.ja.md#仕組み) では [Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と同じ形のグラフを使います。resource-monotonic なメソッドとしてはノードの `toString()` を使います[[1]](#参考文献)。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  共有参照を保持するシリアライザは各コレクションを一度だけ書く ([Java における SerialDOS](../../serialdos/java/README.ja.md#実現方法) を参照)
- **resource-monotonic かつ child-recursive なメソッド**\
  ノードのクラスの `toString()`。全ての要素を文字列化した値を連結する ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)
- **トランポリン**\
  逆直列化の開始からルートオブジェクトの `toString()` の呼び出しまでをつなぐガジェットチェーン。[Java の jdk における Pufferfish](jdk.ja.md#トランポリン) を参照

`AbstractCollection.toString()` [[2]](#参考文献) と `AbstractMap.toString()` [[5]](#参考文献) は全ての要素の `toString()` から文字列を組み立てます。したがって、共有されたノードの文字列は経路の数だけ繰り返し現れます。

### ノード

全ての要素を文字列化した値を連結し、ほかのコレクションを要素として参照できるコレクションがノードになります ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)。`ArrayDeque`、`ArrayList`、`LinkedList`、`HashSet` などが当てはまります。いずれも `AbstractCollection.toString()` を継承し、全ての要素を文字列化します[[2]](#参考文献)。

ノードの選択はトランポリンと関係します。一部のトランポリンは `toString()` を呼び出す前にルートオブジェクトの `hashCode()` を呼び出します ([トランポリン](jdk.ja.md#トランポリン)、[Pufferfish のトランポリンの要件](../README.ja.md#トランポリン)を参照)。`HashSet` や `ArrayList` の `hashCode()` は全ての要素をたどるので、文字列化の前に [SerialDOS](../../serialdos/README.ja.md) の効果が生じます。十分に深いグラフではハッシュ計算が現実的な時間内に終わらず、`toString()` は呼び出されません。一方、`ArrayDeque` の `hashCode()` は `Object` から継承したメソッドで、要素をたどりません[[4]](#参考文献)。したがって、`ArrayDeque` をノードに使うとハッシュ計算はすぐに終わり、`toString()` が呼び出されます。なお、`HashSet` は逆直列化の途中で要素の `hashCode()` を呼び出します。したがって、`HashSet` をノードに使うと、どのトランポリンと組み合わせてもハッシュ計算が先に行われます。

### グラフの組み立て

グラフは [Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と同じく、コレクションの公開メソッドでルートオブジェクトから順に組み立てられます。ノードに Set を使う場合は、*マーカ* と呼ぶ要素を加えて同じ段のノードを互いに不等にします。Set は等しい要素を1つしか保持しないためです。List と Deque は等しい要素も保持するので、マーカは不要です。

通常、グラフは循環させません。循環したグラフでは、ヒープが不足する前に `StackOverflowError` が発生する場合があるためです。グラフの大きさの制限を回避する場合は、自身を参照するコレクションを加えて[循環](../README.ja.md#循環による増幅)させます。ただし、`AbstractCollection.toString()` はコレクション自身である要素を文字列化しません。`AbstractCollection.toString()` を継承するコレクションを使う場合は、2つのコレクションを相互参照させます。詳細は [Java における Turtles all the way down](../../turtles/java/README.ja.md#増幅)で述べています。

## 対策

処理系やシリアライザによらず、[信頼できないデータを逆直列化しなければ](../README.ja.md#serialdos-と共通する対策) Pufferfish を防げます。逆直列化せざるを得ない場合は、ヒープの容量に上限を設定し、逆直列化を別のプロセスに隔離する必要があります。アプリケーション独自のクラスでは child-recursive なメソッドを避ける対策も使えます。[リクエストの頻度を制限する対策](../README.ja.md#serialdos-と共通する対策)もシリアライザによらず使えます。残りの対策はシリアライザによって異なります。

### メモリの使用量を制限する

ヒープの容量の上限を `-Xmx` オプションで設定すると、逆直列化でヒープが不足してもほかのプロセスへの影響を抑えられます ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。文字列化に必要なメモリが足りなくなると、JVM は `java.lang.OutOfMemoryError` を投げます[[3]](#参考文献)。`OutOfMemoryError` を投げても JVM は終了しません。ただし、`-XX:+ExitOnOutOfMemoryError` オプションを指定した場合は終了します。ヒープが大きくても、文字列が配列の長さの上限 (約 $2^{31}$ 要素) を超えると `OutOfMemoryError` が発生します。

`OutOfMemoryError` は逆直列化を行うスレッド以外でも発生する場合があります。JVM の全てのスレッドが1つのヒープを共有するためです ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。ほかのスレッドへの影響を防ぐには逆直列化を別のプロセスに隔離します。

### 逆直列化を別のプロセスに隔離する

逆直列化を行う専用の JVM を `-Xmx` オプションを付けて起動し、タイムアウトになったら専用の JVM のプロセスを終了させます。アプリケーション本体の JVM では、専用の JVM が上限内で逆直列化を完了できたデータだけを逆直列化します ([Pufferfish の対策](../README.ja.md#逆直列化を別のプロセスに隔離する)を参照)。専用の JVM で `OutOfMemoryError` が発生してもアプリケーション本体の JVM は影響を受けません。タイムアウトの設定は [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) で述べています。

逆直列化を行う JVM の内部でタイムアウトを設定しても Pufferfish は防げません。ヒープはタイムアウトの前に不足する場合があるためです。また、タイムアウトになっても割り込みでは `toString()` を中断できません。Java 20 以降では `Thread.stop()` でもスレッドを停止できません ([計算の停止](../../../runtimes/java/README.ja.md#計算の停止)を参照)。

### child-recursive なメソッドを避ける

アプリケーション独自のクラスでは、コレクションや `Object` 型のフィールドなど、ノードを参照できるフィールドを `toString()` の出力から除きます。`toString()` がノードを参照できるフィールドをたどらないクラスは、ノードとして使えません。

標準のコレクションの `toString()` はアプリケーションからは変更できません。`AbstractCollection.toString()` [[2]](#参考文献) と `AbstractMap.toString()` [[5]](#参考文献) は全ての要素を文字列化します。したがって、標準のコレクションを逆直列化できる場合は、ほかの対策も必要です。

### シリアライザによる対策

次の対策はシリアライザによって異なるので、各シリアライザの文書で述べています。

**[クラスを制限する](../README.ja.md#serialdos-と共通する対策)**\
シリアライザの型検証の機能を使います。[`jdk`](jdk.ja.md#クラスを制限する)

**[グラフの大きさを制限する](../README.ja.md#serialdos-と共通する対策)**\
深さや参照数を制限するシリアライザの機能を使います。[`jdk`](jdk.ja.md#グラフの大きさを制限する)

**[共有参照を拒否する](../README.ja.md#serialdos-と共通する対策)**\
`jdk` では使えません ([jdk では使えない対策](jdk.ja.md#jdk-では使えない対策)を参照)。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
