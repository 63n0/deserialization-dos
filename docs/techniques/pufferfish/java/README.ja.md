---
title: Java における Pufferfish
linkTitle: Java
source-commit: eea9e2a
---

Java における Pufferfish のうち、シリアライザによらない内容を説明します。扱う内容は、ノードになるクラス、グラフの組み立て方、対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ固有の対策は各シリアライザの文書で説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/pufferfish`)

## 実現方法

Java では、標準のコレクションを入れ子にしたグラフを文字列化させることで [Pufferfish](../README.ja.md#仕組み) を実現できます[[1]](#参考文献)。グラフの形は [Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と共通です。

Pufferfish の3つの[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  標準のコレクションは任意のオブジェクトを要素として参照できるため、同じクラスのコレクションを入れ子にできる。各段の全てのコレクションに次の段の全てのコレクションを参照させると、多対多パターンになる
- **resource-monotonic かつ child-recursive なメソッド**\
  標準のコレクションのメソッド `toString()` を使える。コレクションを入れ子にすると、このメソッドは再帰的に呼び出され、返す文字列はたどった要素の分だけ長くなる
- **トランポリン**\
  逆直列化の途中でルートオブジェクトのメソッド `toString()` が呼び出されるようにクラスを組み合わせる。使えるクラスはシリアライザによって異なる ([Java の jdk における Pufferfish](jdk.ja.md#トランポリン) を参照)

多対多パターンのグラフを文字列化すると、共有されたノードの文字列は経路の数だけ繰り返し現れます。例えば、クラス `AbstractCollection` [[2]](#参考文献) と `AbstractMap` [[5]](#参考文献) のメソッド `toString()` は、共有された要素かどうかを区別せず、各要素を再帰的に文字列化して順に連結します。

### ノード

各要素を再帰的に文字列化して連結し、かつ同じクラスのコレクションを要素として参照できるコレクションがノードになります。例えば、クラス `ArrayDeque`、`ArrayList`、`LinkedList` をノードに使えます。これらのクラスは、各要素を文字列化するメソッド `toString()` をクラス `AbstractCollection` から継承しています[[2]](#参考文献)。

ルートオブジェクトのハッシュ値を文字列化より先に求めるトランポリンでは、メソッド `hashCode()` が再帰しないクラスをノードに選ぶ必要があります。例えば、クラス `HashMap` を使うトランポリンは、キーを比較する前にルートオブジェクトのメソッド `hashCode()` を呼び出します ([トランポリン](jdk.ja.md#トランポリン)を参照)。クラス `ArrayList` や `LinkedList` のメソッド `hashCode()` は各要素のメソッド `hashCode()` を再帰的に呼び出すため、文字列化より先に [SerialDOS](../../serialdos/README.ja.md) が発生します。十分に深いグラフではハッシュ計算が現実的な時間内に終わらず、メソッド `toString()` は呼び出されません。したがって、消費されるのは CPU 時間だけで、ヒープを枯渇させる攻撃にも、Pufferfish の検証にもなりません。

一方、クラス `ArrayDeque` は、ルートオブジェクトのハッシュ値を先に求めるトランポリンでもノードに使えます。クラス `ArrayDeque` は、全てのクラスに共通するクラス `Object` のメソッド `hashCode()` をオーバーライドせずに継承しています[[4]](#参考文献)。クラス `Object` のメソッド `hashCode()` は、コレクションの各要素のメソッド `hashCode()` を再帰的に呼び出しません。したがって、SerialDOS は発生せず、ルートオブジェクトのメソッド `toString()` が呼び出されます。

クラス `HashSet` も各要素を文字列化して連結しますが、ノードには適しません。逆直列化で再構築されるときに各要素のメソッド `hashCode()` が再帰的に呼び出されるため、どのトランポリンでも SerialDOS が先に発生します。

### グラフの組み立て方

グラフは、ルートオブジェクトから順に、各段のコレクションを1つ前の段の全てのコレクションに追加して組み立てられます。具体的な手順は [Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) で説明しています。

循環するグラフを文字列化すると、ヒープが枯渇する前にエラー `StackOverflowError` が発生する場合があるため、Pufferfish では通常、循環しないグラフを使います。

シリアライザがグラフの深さや参照数を制限している場合は、[循環による増幅](../README.ja.md#循環による増幅)を使うと、制限内のグラフでもヒープを枯渇させられることがあります。ただし、文字列化するメソッドが自己参照を検出し、再帰呼び出しを行わない場合があります。例えば、クラス `AbstractCollection` のメソッド `toString()` は、自己参照を `(this Collection)` という文字列に置き換えます ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)。この機構は互いに参照する2つのコレクションを用いることで回避できるため、自己参照を検出するコレクションでも循環による増幅は成立します ([Java における Turtles all the way down](../../turtles/java/README.ja.md#増幅) を参照)。

## 対策

[信頼できないデータを逆直列化しなければ](../README.ja.md#serialdos-と共通する対策)、処理系やシリアライザによらず Pufferfish を防げます。

信頼できないデータを逆直列化せざるを得ない場合は、逆直列化を別のプロセスに隔離し、隔離したプロセスのヒープの容量に上限を設定する必要があります。隔離したプロセスが上限内で逆直列化できたデータだけをアプリケーション側で受け入れれば、ヒープの枯渇による影響は隔離したプロセスの中に収まります。ただし、隔離したプロセスが同時に多数動作すると、ヒープの合計がマシンのメモリ容量を超える場合があります。そのため、[リクエストの頻度を制限する対策](../README.ja.md#serialdos-と共通する対策)などで、同時に動作するプロセスの数も制限する必要があります。

ほかの対策は、Pufferfish の要件が満たされるのを防ぐものや、攻撃者が組み立てられるグラフを制限するものです。有効な範囲は、逆直列化を許可するクラスやシリアライザの機能によって異なります。

### メモリの使用量を制限する

オプション `-Xmx` でヒープの容量の上限を設定すると、逆直列化でヒープが枯渇しても、ほかのプロセスへの影響を抑えられます。上限に達すると、メモリを割り当てられなくなったスレッドでエラー `java.lang.OutOfMemoryError` が発生します[[3]](#参考文献)。

JVM の全てのスレッドはヒープを共有するため、エラー `OutOfMemoryError` は逆直列化と無関係なスレッドでも発生し、処理を中断させる場合があります ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。また、オプション `-XX:+ExitOnOutOfMemoryError` が設定されている場合は、ヒープが枯渇すると JVM のプロセスが終了します。このオプションは既定では無効ですが、エラーを処理せずに JVM を再起動する運用などで有効にする場合があります[[6]](#参考文献)。ほかのスレッドやプロセス全体への影響を防ぐには、逆直列化を別のプロセスに隔離する必要があります。

ヒープの容量の上限を大きくしても、Pufferfish は防げません。幅 2 のグラフでは、深さを1段増やすと文字列の長さが約2倍になるため、攻撃者は深さを数段増やすだけで、大きくした上限も超えさせられます。

ヒープの容量に余裕がある場合も、文字列の長さが上限に達すると、メソッド `toString()` はエラー `OutOfMemoryError` で終わります。クラス `StringBuilder` は組み立て中の文字列を1つの配列に保持し、必要な配列の長さが `int` 型の最大値 (2,147,483,647) を超えるとエラーを発生させます[[7]](#参考文献)。Java 9 以降ではバイト配列なので、エラーが発生するまでに約 2 GiB の配列を割り当てることになり、この上限は対策の代わりになりません。Java 21 でヒープの容量の上限を 13 GiB にして検証したところ、幅 2、深さ 29 のグラフの文字列化は、ヒープが枯渇する前に配列の長さの上限に達しました。

### 逆直列化を別のプロセスに隔離する

逆直列化専用のワーカプロセスを使うと、ヒープを枯渇させるグラフを逆直列化しても、アプリケーション側のプロセスは影響を受けません。ワーカ側の JVM にはオプション `-Xmx` とタイムアウトを設定し、アプリケーション側より先に同じデータを逆直列化させる必要があります。アプリケーション側は、ワーカ側が上限内で逆直列化できたデータだけを逆直列化し、ほかのデータを拒否する必要があります。ワーカ側で成功したデータの逆直列化にはアプリケーション側でも同程度のメモリを使うため、アプリケーション側のヒープにも余裕が必要です。上限と余裕の決め方は [Pufferfish の対策](../README.ja.md#逆直列化を別のプロセスに隔離する)、タイムアウトの設定は [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) で説明しています。

### child-recursive なメソッドを避ける

アプリケーション独自のクラスは、メソッド `toString()` から参照先のオブジェクトを再帰的に文字列化しないようにすると、ノードとして使えなくなります。対象になるのは、同じクラスのオブジェクトを、直接又はほかのクラスを経由して複数参照できるクラスです。例えば、クラス `Person` がフィールド `father` と `mother` で別の `Person` を参照し、メソッド `toString()` で両方を文字列化すると、クラス `Person` はノードになります。この場合は、2つのフィールドを文字列化の対象から除くか、参照先の名前などの識別子だけを出力すれば、クラス `Person` はノードとして使えなくなります。

この対策は、標準のコレクションなど、アプリケーションが変更できないクラスの逆直列化を禁止できる場合に有効です。標準のコレクションのメソッド `toString()` は各要素を再帰的に文字列化し、アプリケーションからは変更できません[[2]](#参考文献) [[5]](#参考文献)。標準のコレクションを逆直列化できる場合、攻撃者は標準のコレクションだけでグラフを組み立てられるため、この対策は機能しません。そのため、[逆直列化を別のプロセスに隔離する](#逆直列化を別のプロセスに隔離する)など、別の対策を実施する必要があります。

### シリアライザによる対策

次の対策はシリアライザによって異なるので、各シリアライザの文書で述べています。

**[クラスを制限する](../README.ja.md#serialdos-と共通する対策)**\
シリアライザの型検証の機能で、逆直列化できるクラスを制限できます ([`jdk`](jdk.ja.md#クラスを制限する) を参照)。

**[グラフの大きさを制限する](../README.ja.md#serialdos-と共通する対策)**\
シリアライザの機能で、逆直列化できるグラフの深さや参照数を制限できます ([`jdk`](jdk.ja.md#グラフの大きさを制限する) を参照)。

**[共有参照を拒否する](../README.ja.md#serialdos-と共通する対策)**\
共有参照を含むデータを拒否する設定がシリアライザにあれば使えます。`jdk` では使えません ([jdk では使えない対策](jdk.ja.md#jdk-では使えない対策)を参照)。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
3. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
4. `java.util.ArrayDeque` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayDeque.java>
5. `java.util.AbstractMap.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractMap.html#toString()>
6. *Java SE 8 Update 92 Release Notes* (Oracle), New JVM Options: <https://www.oracle.com/java/technologies/javase/8u92-relnotes.html>
7. `java.lang.AbstractStringBuilder` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/lang/AbstractStringBuilder.java>
