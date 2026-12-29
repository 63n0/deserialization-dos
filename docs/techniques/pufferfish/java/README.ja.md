---
title: Java における Pufferfish
linkTitle: Java
source-commit: 1cf1fe3
---

Java での Pufferfish のうち、シリアライザによらない部分を扱います。具体的には、ノードになるクラス、グラフの組み立て方、対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ固有の対策は、各シリアライザの文書で扱います。

- [`jdk`](jdk.ja.md) (`java/jdk/pufferfish`)

## 実現方法

[Pufferfish](../README.ja.md#仕組み) では、[Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と同じ形のグラフを使います。resource-monotonic なメソッドとしては、ノードの `toString()` を使います[[1]](#参考文献)。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  共有参照を保持するシリアライザは各コレクションを一度だけ書く。[Java における SerialDOS](../../serialdos/java/README.ja.md#実現方法) と同じ
- **resource-monotonic かつ child-recursive なメソッド**\
  ノードのクラスの `toString()`。全ての要素を文字列化した値を連結する ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)
- **トランポリン**\
  逆直列化の開始から、ルートオブジェクトの `toString()` の呼び出しまでをつなぐガジェットチェーン。[Java の jdk における Pufferfish](jdk.ja.md#トランポリン) を参照

`AbstractCollection.toString()` [[2]](#参考文献) と `AbstractMap.toString()` [[5]](#参考文献) は、全ての要素の `toString()` から文字列を組み立てます。したがって、共有されたノードの文字列は、経路の数だけ繰り返し現れます。

### ノード

全ての要素を文字列化した値を連結し、ほかのコレクションを要素として参照できるコレクションが、ノードになります ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)。`ArrayDeque`、`ArrayList`、`LinkedList`、`HashSet` などです。いずれも、`AbstractCollection.toString()` を継承し、全ての要素を文字列化するためです[[2]](#参考文献)。

ノードの選択はトランポリンと関係します。一部のトランポリンは、`toString()` を呼び出す前に、ルートオブジェクトの `hashCode()` を呼び出します ([トランポリン](jdk.ja.md#トランポリン)、[Pufferfish のトランポリンの要件](../README.ja.md#トランポリン)を参照)。`HashSet` や `ArrayList` の `hashCode()` は、全ての要素をたどるので、文字列化の前に [SerialDOS](../../serialdos/README.ja.md) の効果が生じます。十分に深いグラフでは、ハッシュ計算が現実的な時間では終わらず、`toString()` は呼び出されません。一方、`ArrayDeque` の `hashCode()` は、`Object` から継承したメソッドで、要素をたどりません[[4]](#参考文献)。したがって、`ArrayDeque` をノードに使うと、ハッシュ計算はすぐに終わり、`toString()` が呼び出されます。なお、`HashSet` は、逆直列化の途中で要素の `hashCode()` を呼び出すので、どのトランポリンと組み合わせてもハッシュ計算が先に行われます。

### グラフの組み立て

グラフは、[Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と同じく、コレクションの公開メソッドで、ルートオブジェクトから順に組み立てられます。ノードに Set を使う場合は、*マーカ* と呼ぶ要素を加えて、同じ段のノードを互いに不等にします。Set は、等しい要素を1つしか保持しないためです。List と Deque は等しい要素も保持するので、マーカは不要です。

グラフは、通常、循環させません。循環したグラフでは、ヒープが不足する前に `StackOverflowError` が発生する場合があるためです。グラフの大きさの制限を回避する場合は、自身を参照するコレクションを加えて、[循環](../README.ja.md#循環による増幅)させます。ただし、`AbstractCollection.toString()` は、コレクション自身である要素を文字列化しません。メソッドを継承するコレクションを使う場合は、2つのコレクションを相互参照させます。詳細は、[Java における Turtles all the way down](../../turtles/java/README.ja.md#増幅)で述べています。

## 対策

Java では、ヒープの容量に上限を設定し、逆直列化を別のプロセスに隔離します。対策の内容は、[Pufferfish の対策](../README.ja.md#対策)で述べています。アプリケーション独自のクラスでは、child-recursive なメソッドを避ける対策も使えます。[リクエストの頻度を制限する対策](../README.ja.md#serialdos-と共通する対策)を除き、ほかの対策は、シリアライザによって異なります。

### メモリの使用量を制限する

ヒープの容量の上限は、`-Xmx` オプションで設定します ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。文字列化に必要なメモリが足りなくなると、JVM は `java.lang.OutOfMemoryError` を投げます[[3]](#参考文献)。ヒープが不足して `OutOfMemoryError` を投げても、JVM は終了しません。`-XX:+ExitOnOutOfMemoryError` オプションを指定した場合は、JVM のプロセスが終了します。ヒープが大きくても、文字列が配列の長さの上限 (約 $2^{31}$ 要素) を超えると、`OutOfMemoryError` が発生します。

ただし、`OutOfMemoryError` は、逆直列化を行うスレッド以外でも発生する場合があります。JVM の全てのスレッドが、1つのヒープを共有するためです ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。ほかのスレッドへの影響を防ぐには、逆直列化を別のプロセスに隔離します。

### 逆直列化を別のプロセスに隔離する

逆直列化を行う専用の JVM を起動し、`-Xmx` オプションとタイムアウトを設定します。専用の JVM で `OutOfMemoryError` が発生しても、アプリケーション本体の JVM は影響を受けません。タイムアウトの設定は、[Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) で述べています。

JVM の内部でタイムアウトを設定しても、Pufferfish は防げません。ヒープは、タイムアウトの前に不足する場合があるためです。また、タイムアウトになっても、割り込みでは `toString()` を中断できません。Java 20 以降では、`Thread.stop()` でもスレッドを停止できません ([計算の停止](../../../runtimes/java/README.ja.md#計算の停止)を参照)。

### child-recursive なメソッドを避ける

アプリケーション独自のクラスでは、コレクションや `Object` 型など、ノードを参照できるフィールドを `toString()` の出力から除きます。`toString()` がノードを参照できるフィールドをたどらないクラスは、ノードとして使えません。

標準のコレクションの `toString()` は、アプリケーションからは変更できません。`AbstractCollection.toString()` [[2]](#参考文献) と `AbstractMap.toString()` [[5]](#参考文献) は、全ての要素を文字列化します。したがって、標準のコレクションを逆直列化できる場合は、ほかの対策も必要です。

### シリアライザによる対策

次の対策は、シリアライザによって異なるので、各シリアライザの文書で述べています。

**[信頼できないデータを逆直列化しない](../README.ja.md#serialdos-と共通する対策)**\
[`jdk`](jdk.ja.md#信頼できないデータを逆直列化しない)

**[クラスを制限する](../README.ja.md#serialdos-と共通する対策)**\
シリアライザが型を検証する機能を使います。[`jdk`](jdk.ja.md#クラスを制限する)

**[グラフの大きさを制限する](../README.ja.md#serialdos-と共通する対策)**\
シリアライザが深さや参照数を制限する機能を使います。[`jdk`](jdk.ja.md#グラフの大きさを制限する)

**[共有参照を拒否する](../README.ja.md#serialdos-と共通する対策)**、**[経路の数を数える](../README.ja.md#serialdos-と共通する対策)**\
`jdk` では使えません ([jdk では使えない対策](jdk.ja.md#jdk-では使えない対策)を参照)。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
