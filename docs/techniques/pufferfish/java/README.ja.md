---
title: Java における Pufferfish
linkTitle: Java
source-commit: 5b6bd05
---

Java における Pufferfish のうち、シリアライザによらない内容を説明します。扱う内容は、ノードになるクラス、グラフの組み立て方、対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ固有の対策は各シリアライザの文書で説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/pufferfish`)

## 実現方法

Java では、標準のコレクションを入れ子にしたグラフを文字列化させることで [Pufferfish](../README.ja.md#仕組み) を実現できます[[1]](#参考文献)。グラフの形は [Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) と共通です。

Pufferfish の3つの[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  標準のコレクションは任意のオブジェクトを要素として参照できるため、同じクラスのコレクションを入れ子にできる。各段の全てのコレクションに次の段の全てのコレクションを参照させると、多対多パターンになる
- **resource-monotonic かつ child-recursive なメソッド**\
  標準のコレクションのメソッド `toString()` が当てはまる。コレクションを入れ子にすると、このメソッドは再帰的に呼び出され、返す文字列はたどった要素の分だけ長くなる
- **トランポリン**\
  逆直列化の途中でルートオブジェクトのメソッド `toString()` が呼び出されるようにクラスを組み合わせる。使えるクラスはシリアライザによって異なる ([Java の jdk における Pufferfish](jdk.ja.md#トランポリン) を参照)

多対多パターンのグラフを文字列化すると、共有されたノードの文字列は経路の数だけ繰り返し現れます。例えば、標準クラス `AbstractCollection` [[2]](#参考文献) と `AbstractMap` [[5]](#参考文献) のメソッド `toString()` は、共有された要素かどうかを区別せず、各要素を再帰的に文字列化して順に連結します。

### ノード

ノードになるのは、直接又はほかのクラスを経由して参照する同じクラスの複数のオブジェクトを、メソッド `toString()` で再帰的に文字列化して連結するクラスです。アプリケーション独自のクラスも、この条件を満たせばノードになります ([child-recursive なメソッドを避ける](#child-recursive-なメソッドを避ける)の例を参照)。

標準クラスでは、例えばコレクションの `ArrayDeque`、`ArrayList`、`LinkedList` をノードに使えます。これらのクラスは、各要素を文字列化するメソッド `toString()` を標準クラス `AbstractCollection` から継承しています[[2]](#参考文献)。

トランポリンによっては、文字列化より先に [SerialDOS](../../serialdos/README.ja.md) が発生し、ヒープを枯渇させられないことがあります。例えば、標準クラス `HashMap` を使うトランポリンは、キーのハッシュ値を求めるときに、ルートオブジェクトのメソッド `hashCode()` も呼び出します ([トランポリン](jdk.ja.md#トランポリン)を参照)。このとき、ノードのメソッド `hashCode()` が参照先のノードのメソッド `hashCode()` を再帰的に呼び出すと、文字列化より先に SerialDOS が発生します。グラフを深くするとハッシュ計算が現実的な時間内に終わらないため、ヒープを枯渇させられません。

文字列化より先に SerialDOS が発生するのを避ける方法は2つあります。

- **ハッシュ値を先に求めないトランポリンを使う**\
  例えば、`jdk` では標準クラス `JComponent` とクラス `XString` を組み合わせたトランポリンが当てはまる。このトランポリンなら、メソッド `hashCode()` が再帰する標準クラス `ArrayList` や `LinkedList` もノードに使える
- **メソッド `hashCode()` が再帰しないクラスをノードに選ぶ**\
  例えば、標準クラス `ArrayDeque` は、全てのクラスに共通するクラス `Object` のメソッド `hashCode()` をオーバーライドせずに継承している[[4]](#参考文献)。このメソッドは各要素のハッシュ値を求めないため、再帰しない

標準クラス `HashSet` もノードの条件を満たしますが、Pufferfish には適しません。`jdk` では、逆直列化で再構築されるときに各要素のメソッド `hashCode()` が再帰的に呼び出されるため、どのトランポリンでも文字列化より先に SerialDOS が発生します。

### グラフの組み立て方

グラフは、ルートオブジェクトから順に、各段のコレクションを1つ前の段の全てのコレクションに追加して組み立てます。具体的な手順は [Java における SerialDOS](../../serialdos/java/README.ja.md#グラフの組み立て) で説明しています。

循環するグラフを文字列化すると、ヒープが枯渇する前にエラー `StackOverflowError` が発生する場合があるため、Pufferfish では通常、循環しないグラフを使います。

ヒープの容量に余裕がある場合は、グラフを深くしても、1つのグラフの文字列化だけではヒープを枯渇させられないことがあります。標準クラス `StringBuilder` で組み立てられる文字列には最大長があり、最大長に達すると、ヒープに空きがあってもエラー `OutOfMemoryError` が発生します[[7]](#参考文献)。Java 21 で幅 2、深さ 29 の `ArrayDeque` グラフを文字列化したところ、ヒープの容量の上限が 4 GiB の場合はヒープが枯渇しましたが、5 GiB から 12 GiB までの場合は先に文字列が最大長に達しました。この場合にヒープを枯渇させるには、複数のグラフを同時に文字列化させる必要があります。ヒープの容量の上限が 12 GiB の場合も、4つのスレッドで深さ 30 のグラフを同時に文字列化すると、ヒープが枯渇しました。

シリアライザがグラフの深さや参照数を制限している場合は、[循環による増幅](../README.ja.md#循環による増幅)を使うと、制限内のグラフでもヒープを枯渇させられることがあります。標準のコレクションには自己参照を検出して再帰呼び出しを行わないものがあるため、循環するグラフには、互いに参照する2つのコレクションを使います ([Java における Turtles all the way down](../../turtles/java/README.ja.md#増幅) を参照)。例えば、標準クラス `AbstractCollection` のメソッド `toString()` は、自己参照を `(this Collection)` という文字列に置き換えます ([文字列変換と比較](../../../runtimes/java/README.ja.md#文字列変換と比較)を参照)。

## 対策

[信頼できないデータを逆直列化しなければ](../README.ja.md#serialdos-と共通する対策)、処理系やシリアライザによらず Pufferfish を防げます。

信頼できないデータを逆直列化せざるを得ない場合は、逆直列化を別のプロセスに隔離し、隔離したプロセスのヒープの容量に上限を設定する必要があります。隔離したプロセスが上限内で逆直列化できたデータだけをアプリケーション側で受け入れれば、ヒープの枯渇による影響は隔離したプロセスの中に収まります。隔離したプロセスが同時に多数動作すると、ヒープの合計がマシンのメモリ容量を超える場合があるため、[リクエストの頻度を制限する対策](../README.ja.md#serialdos-と共通する対策)などで、同時に動作するプロセスの数も制限する必要があります。

ほかの対策は、Pufferfish の要件が満たされるのを防ぐものや、攻撃者が組み立てられるグラフを制限するものです。有効な範囲は、逆直列化を許可するクラスやシリアライザの機能によって異なります。

### メモリの使用量を制限する

オプション `-Xmx` でヒープの容量の上限を設定すると、逆直列化でヒープが枯渇しても、ほかのプロセスへの影響を抑えられます。上限に達すると、メモリを割り当てられなくなったスレッドでエラー `java.lang.OutOfMemoryError` が発生します[[3]](#参考文献)。

JVM の全てのスレッドはヒープを共有するため、エラー `OutOfMemoryError` は逆直列化と無関係なスレッドでも発生し、処理を中断させる場合があります ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。また、オプション `-XX:+ExitOnOutOfMemoryError` が設定されている場合は、ヒープが枯渇すると JVM のプロセスが終了します。このオプションは既定では無効ですが、エラーが発生した JVM を動作させ続けるよりも、終了させて起動し直すほうが望ましい場合などに使われます[[6]](#参考文献)。HotSpot では、標準クラス `StringBuilder` のコードが文字列の最大長で投げるエラーを、`-XX:+ExitOnOutOfMemoryError` は対象としません。

ほかのスレッドやプロセス全体への影響を防ぐには、逆直列化を別のプロセスに隔離する必要があります。

### 逆直列化を別のプロセスに隔離する

アプリケーションとは別のプロセス (*ワーカ*と呼びます) で先にデータを逆直列化すると、グラフがヒープを枯渇させても、影響をワーカ側に限定できます。ヒープはプロセスごとに分かれているため、ワーカ側でエラー `OutOfMemoryError` が発生しても、アプリケーション側のスレッドは影響を受けません。ワーカ側の JVM にはオプション `-Xmx` とタイムアウトを設定します。アプリケーション側は、ワーカ側が上限内で逆直列化できたデータだけを逆直列化し、ほかのデータを拒否します。タイムアウトの設定は [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) で説明しています。

アプリケーション側は同じデータをもう一度逆直列化するため、ワーカ側と同程度のメモリを使用します。また、メモリの使用量は、同時に処理するリクエストの数に応じて増えます。したがって、ワーカ側のヒープの上限と、同時に処理するリクエストの数は、ワーカ側とアプリケーション側の使用量の合計がマシンのメモリ容量を超えない値にする必要があります。さらに、アプリケーション側のヒープには、同時に逆直列化するデータを収められるだけの余裕を確保する必要があります。具体的な決め方は [Pufferfish の対策](../README.ja.md#逆直列化を別のプロセスに隔離する)で説明しています。

### child-recursive なメソッドを避ける

標準のコレクションなど、アプリケーション独自のクラス以外でノードになるクラスの逆直列化を全て禁止し、さらに独自のクラスで child-recursive なメソッドを避けると、Pufferfish を防げます。標準のコレクションのメソッド `toString()` は各要素を再帰的に文字列化します[[2]](#参考文献) [[5]](#参考文献)。そのため、標準のコレクションの逆直列化が許可されていると、攻撃者は標準クラスだけでグラフを組み立てられます。

標準のコレクションの逆直列化を禁止できない場合は、代わりに[トランポリンを構成するクラスの逆直列化を禁止する](#シリアライザによる対策)か、[逆直列化を別のプロセスに隔離する](#逆直列化を別のプロセスに隔離する)必要があります。

標準のコレクションなどの逆直列化を禁止できる場合は、アプリケーション独自のクラスのメソッド `toString()` が、参照先のオブジェクトを再帰的に文字列化しないようにします。対象になるのは、同じクラスのオブジェクトを、直接又はほかのクラスを経由して複数参照できるクラスです。フィールドの型が `Object`、インタフェース、型変数の場合も、同じクラスのオブジェクトを参照できれば対象になります。

例えば、次のクラス `Person` はノードになります。演算子 `+` でフィールド `father` と `mother` を連結すると、それぞれの参照先のメソッド `toString()` が再帰的に呼び出されます。

```java
class Person {
    String name;
    Person father;
    Person mother;

    @Override
    public String toString() {
        return name + " (" + father + ", " + mother + ")";
    }
}
```

再帰呼び出しを避けるには、メソッド `toString()` でフィールド `father` と `mother` を文字列化の対象から除きます。

```java
@Override
public String toString() {
    return name;
}
```

メソッド `toString()` を記述していないクラスでも、自動で生成されたメソッドが参照先のオブジェクトを文字列化する場合があります。例えば、レコードクラスのメソッド `toString()` は全てのコンポーネントを文字列化し[[8]](#参考文献)、Lombok のアノテーション `@ToString` が生成するメソッド `toString()` は、既定で static でない全てのフィールドを文字列化します[[9]](#参考文献)。Lombok では、アノテーション `@ToString.Exclude` を付けたフィールドが文字列化の対象から除かれます。

### シリアライザによる対策

次の対策はシリアライザによって異なるので、各シリアライザの文書で述べています。

**[クラスを制限する](../README.ja.md#serialdos-と共通する対策)**\
シリアライザの型検証の機能で、逆直列化できるクラスを制限できます。ノードになるクラスか、トランポリンを構成するクラスを全て拒否すると、Pufferfish を防げます ([`jdk`](jdk.ja.md#クラスを制限する) を参照)。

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
8. `java.lang.Record.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Record.html#toString()>
9. *@ToString* (Project Lombok): <https://projectlombok.org/features/ToString>
