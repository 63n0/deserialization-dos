---
title: Java における Turtles all the way down
linkTitle: Java
source-commit: 6f013ff657db
---

Java における Turtles all the way down のうち、処理系だけで決まる部分を説明します。ノードになるクラス、循環参照を含むグラフの組み立て方、増幅のほか、エラーハンドリングのような、シリアライザに依存しない対策を述べます。トランポリン、ペイロードの形式、シリアライザ自身の対策は、シリアライザごとの文書で説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/turtles`)

## 実現方法

Java では、攻撃者は標準ライブラリのコレクションで、[Turtles all the way down](../README.ja.md#仕組み) の循環参照を含むグラフを組み立てられます。Dietrich らの論文のペイロードでは、`HashMap` のキーにした `ArrayList` が自分自身を参照します[[1]](#参考文献)。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：Java のコレクションは、要素として自分自身を参照できる
- **child-recursive なメソッド**：後述の[ノード](#ノード)のクラスの `hashCode()` や `toString()`
- **トランポリン**：逆直列化の途中で `hashCode()` や `toString()` を呼び出すクラス。シリアライザごとの文書で述べる

### ノード

`hashCode()` が呼ばれるたびに要素からハッシュ値を求めるコレクションは、ノードになります。例えば `HashSet`、`ArrayList`、`LinkedList` です。`AbstractList.hashCode()` と `AbstractSet.hashCode()` は、コレクションがハッシュ計算中であるかどうかを記録せずに要素をたどります[[2]](#参考文献) [[3]](#参考文献)。`HashMap` などの Map も、自分自身を参照する場合は同じように再帰呼び出しを繰り返します。

標準のコレクションのうち、`Hashtable` は例外です。`Hashtable` の `hashCode()` は、ハッシュ計算の間、ロードファクタの符号を反転してハッシュ計算中であることを記録します。記録のあるテーブルに再び到達すると、`hashCode()` は 0 を返します[[4]](#参考文献)。Java 21 で検証したところ、自分自身を参照する `Hashtable` を `HashSet` の下に置いても、エラーなく逆直列化されました。ただし、`Hashtable` は再構築の際にキーのハッシュ値を求めるので、トランポリンにはなります。

### 循環の組み立て

コレクションの公開メソッドで、循環参照を含むグラフを組み立てられます。次のコードは、自分自身を参照する `ArrayList` で最小の循環を作り、ルートオブジェクトの `HashSet` の下に置いて、`root` をシリアライザで書き出せる状態にします。

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

`HashSet` は、追加する要素のハッシュ値を求めます。`self` が空のうちにルートオブジェクトへ追加するので、グラフを組み立てる間の `self` のハッシュ計算は再帰呼び出しを起こしません。論文も、List を Map に入れた後で List を List 自身に加えます[[1]](#参考文献)。

### 増幅

`AbstractList.hashCode()` と `AbstractSet.hashCode()` は、イテレータが返す順に要素をたどります[[2]](#参考文献) [[3]](#参考文献)。したがって、[増幅](../README.ja.md#増幅)で述べたとおり、再帰呼び出しのたびに、List が自己参照より前に参照する要素のハッシュ値が求め直されます。

[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) で、要素数 100 万の List を増幅対象の部分グラフにして検証しました。検証の条件は次のとおりです。

- ペイロード：循環経路上の List をルートオブジェクトの `HashSet` の下に置き、この List から自己参照より前に、同じ `Integer` への参照 100 万個からなる List を参照する
- 環境：1 CPU、ヒープ 256 MiB
- Java のバージョン：8～25

逆直列化に掛かった時間は次のとおりで、List のハッシュ値を1回求める時間の約 9,000～28,000 倍でした。

- List のハッシュ値を1回求める時間 (循環を含まない処理)：0.9～1.5 ms
- 循環を含むペイロード (約 5 MB) の逆直列化：14～25 s

何がどれだけ増幅されるかは、増幅対象の部分グラフと、再帰呼び出しを繰り返すメソッドで決まります。

- **要素数の多い List (`hashCode()`)**：[前述](#増幅)の測定結果のとおり増幅される。List を直列化するとストリームが大きくなるので、シリアライザの制限で抑えられる ([`jdk`](jdk.ja.md#グラフの大きさを制限する)を参照)
- **SerialDOS のグラフ (`hashCode()`)**：約 1 KB (870～1,003 B) のペイロードで 4.7～16.8 s 掛かる。循環のない同じグラフは 41～88 ms で終わる ([Java における SerialDOS](../../serialdos/java/README.ja.md#循環による増幅)を参照)
- **長い文字列 (`toString()`)**：ヒープの使用量が増幅される。組み立て中の文字列は、再帰呼び出しが終わるまで解放されない。後述の検証では、スタックが上限まで伸びる前にヒープが枯渇した

`toString()` の実装の多くは、コレクション自身である要素を特別扱いします。例えば `AbstractCollection.toString()` は、コレクション自身である要素を `(this Collection)` と表します[[5]](#参考文献)。ただし、検査の対象がコレクション自身だけなので、2つのコレクションが相互参照すると、`toString()` は再帰呼び出しを続けます。一方のコレクションが、もう一方より前に長い文字列を参照すると、`toString()` は組み立て中の文字列を保持したまま再帰呼び出しを続け、ヒープが枯渇します。

[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) で、[`jdk` の `toString()` のトランポリン](jdk.ja.md#トランポリン)を使い、逆直列化を通じて検証しました。2つの `ArrayDeque` が相互参照し、1つ目が 100 万文字の文字列を参照するペイロードです。Java 8～25 では、約 1 MB のペイロードの逆直列化が 0.3～0.4 s で `OutOfMemoryError` になりました。この検証では、エラーは逆直列化しているスレッドで発生しました。

## 対策

[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことは、処理系やシリアライザによらず Turtles all the way down を防ぎ、ペイロードの形に左右されない唯一の対策です。アプリケーションが逆直列化を避けられない場合は、以下の各節の対策を組み合わせる必要があります。アプリケーション独自のクラスは循環を検出するように実装できますが、標準のコレクションの実装は変更できません。時間とメモリは別のプロセスで制限でき、ほかの対策はシリアライザに依存します。

### child-recursive なメソッドを循環から守る

アプリケーション独自のクラスは、ノードとして利用できないように実装できます。方法は、`hashCode()` や `toString()` のような再帰的なメソッドで処理中であることを記録するか、循環を作り得るフィールドを全て再帰的なメソッドの処理から外すことです。記録のあるオブジェクトに再び到達した時点で再帰呼び出しが終わるので、循環参照があっても、メソッドは同じ経路をたどり続けません。

コレクションを参照するフィールドを外すだけでは、再帰呼び出しの経路をなくせません。例えば、Lombok が `@Data` に対して生成する `hashCode()` は、static でも transient でもない全てのフィールドを使います[[6]](#参考文献)。次のクラスはコレクションのフィールドを持ちませんが、フィールドが循環を作るとノードになります。

```java
@Data
class A {
    A a1;
    A a2;
}
```

> **注記：** 処理中のオブジェクトだけを記録する方法では、SerialDOS は防げません ([Java における SerialDOS](../../serialdos/java/README.ja.md) を参照)。

標準のコレクションの場合、`HashSet` や `ArrayList` など、多くのコレクションのハッシュ計算は循環を検出せず[[2]](#参考文献) [[3]](#参考文献)、アプリケーションからは実装を変更できません。標準クラスにはノードとして利用できるものが多く含まれるので、シリアライザで対象のクラスを拒否する必要があります。

### 同一性で比較するハッシュテーブルを使う

`IdentityHashMap` の `readObject` がキーのハッシュ関数を呼ばないので、`IdentityHashMap` はトランポリンになりません。この対策を使えるのは、キーを同一性で比較してよいフィールドだけです。`IdentityHashMap` は、キーを等価性ではなく同一性で比較するので、`Map` の一般的な契約を意図的に破っています[[7]](#参考文献)。したがって、既存の型のフィールドにある `HashMap` などを、動作を変えずに `IdentityHashMap` へ置き換えることはできません ([Java における SerialDOS](../../serialdos/java/README.ja.md#同一性で比較するハッシュテーブルを使う)も参照)。

また、この対策を使えるのは、アプリケーション独自のクラスのフィールドだけです。標準のハッシュに基づくコレクションはトランポリンのままなので、シリアライザでクラスを制限する必要もあります。

### スタック上限によるエラーを捕捉する

循環だけのペイロードの場合、シリアライザの呼び出し箇所で `StackOverflowError` を捕捉できます。捕捉すると、`readObject` が投げる `StreamCorruptedException` などの例外と同じく、逆直列化の失敗として処理できます。このとき、スレッドは終了せずに処理を続けます ([再帰とスタックの深さ](../../../runtimes/java/README.ja.md#再帰とスタックの深さ)を参照)。`StackOverflowError` は `Exception` ではなく `Error` のサブクラスです[[8]](#参考文献)。したがって、`Exception` だけを捕捉するアプリケーションでは、`StackOverflowError` は捕捉から漏れます。

`StackOverflowError` を捕捉しないアプリケーションでは、ペイロードを逆直列化するたびにスレッドが終了し、ログの設定によってはスタックトレースがログに記録されます。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) で検証したところ、`ThreadPoolExecutor` はワーカスレッドを新しいスレッドに置き換えました。`printStackTrace()` は、1回の逆直列化につき約 60,000 文字を書き出しました。`ThreadPoolExecutor` がワーカを置き換えるのは、タスクが投げたエラーでワーカが異常終了するからです[[9]](#参考文献)。Dietrich らの *SecureObjectInputStream* は、executor フレームワークのワーカスレッドで逆直列化します。`Future` は `StackOverflowError` を `ExecutionException` でラップします。*SecureObjectInputStream* は、`ExecutionException` を `SecurityException` に変換します[[1]](#参考文献)。

増幅を使うペイロードの場合、`StackOverflowError` を捕捉しても、エラーの発生前に生じる負荷は抑えられません。要素数 100 万の List を増幅対象の部分グラフにしたペイロードで検証したところ、Java 8～25 でエラーを捕捉できたのは、14～25 s のハッシュ計算を終えた後でした ([増幅](#増幅)を参照)。`toString()` が再帰的に呼ばれる場合は、スタックが上限まで伸びる前にヒープが枯渇し、`OutOfMemoryError` が発生します。ヒープは JVM 全体で共有されるので、ヒープの枯渇中にメモリを確保できなかったスレッドであれば、逆直列化と無関係のスレッドでも `OutOfMemoryError` が発生し得ます[[10]](#参考文献)。どのスレッドで発生するかはタイミングで決まるので、確実には再現しません。エラーを捕捉しても防げない長時間の負荷とヒープの枯渇は、ほかの対策で補う必要があります。[クラスの制限](../README.ja.md#クラスを制限する)でトランポリンのクラスを全て拒否すれば、`StackOverflowError` も、増幅による負荷も、ヒープの枯渇も防げます。クラスを制限できない場合は、増幅による負荷を[時間の制限](#時間を制限する)で抑え、ヒープの枯渇を[隔離した逆直列化](#隔離して逆直列化する)でアプリケーションから切り離す必要があります。

### 時間を制限する

増幅を使うペイロードの場合、アプリケーションは逆直列化に掛ける時間を制限できます。方法は [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する)と共通です。`hashCode()` がスレッドの割り込みフラグを確認しないので、逆直列化しているスレッドに割り込むだけのタイムアウトでは、ハッシュ計算は止まりません。逆直列化を別のプロセスで行い、制限時間を過ぎた時点でプロセスを終了させれば、ハッシュ計算も止まります。

### 隔離して逆直列化する

逆直列化を別のプロセスで行い、`-Xmx` などでプロセスのヒープの容量を制限すれば、ヒープの枯渇を逆直列化用のプロセスに閉じ込められます。`toString()` によるヒープ使用量の増幅は時間の制限では抑えられないので ([増幅](#増幅)を参照)、この対策で補う必要があります。

### シリアライザによる対策

[再構築中のオブジェクトへの参照の拒否](../README.ja.md#再構築中のオブジェクトへの参照を拒否する)、[クラスの制限](../README.ja.md#クラスを制限する)、[グラフの大きさの制限](../README.ja.md#グラフの大きさを制限する)の3つの対策は、シリアライザの機能で決まります。3つの対策は、シリアライザごとの文書で検討します。`jdk` のフィルタはクラスとグラフの大きさを制限できますが、循環参照を含むグラフだけを選んで拒否できません (`jdk` の[対策](jdk.ja.md#対策)を参照)。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
3. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
4. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
5. `java.util.AbstractCollection` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
6. Project Lombok, *@EqualsAndHashCode*: <https://projectlombok.org/features/EqualsAndHashCode>
7. `java.util.IdentityHashMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/IdentityHashMap.html>
8. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
9. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
10. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
