---
title: Java における Turtles all the way down
linkTitle: Java
source-commit: bf197967acdb
---

このページでは、Java における Turtles all the way down のうち、処理系だけで決まる部分を扱います。ノードになるクラス、参照の循環の組み立て方、増幅のほか、`StackOverflowError` の扱いのようにシリアライザに依存しない対策を述べます。トランポリン、ペイロードの形式、測定結果、シリアライザ自身の対策は、シリアライザごとのページに書きます。

- [`jdk`](jdk.ja.md) (`java/jdk/turtles`)

## 実現方法

Java では、攻撃者は標準ライブラリのコレクション1つにコレクション自身を参照させて、[Turtles all the way down](../README.ja.md#仕組み) の参照の循環を組み立てられます。Dietrich らの論文のペイロードでは、`HashMap` のキーにした `ArrayList` が自分自身を参照します[[8]](#参考文献)。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：Java のコレクションは、要素として自分自身を参照できる。`List` の API ドキュメントは List が自分自身を要素にすることを認めているが、`equals` と `hashCode` が適切に定義されなくなると注意している[[2]](#参考文献)
- **child-recursive なメソッド**：ノードのクラスの `hashCode()`。`Set` と `List` の契約は `hashCode()` を要素から定義する ([ハッシュと等価性](../../../runtimes/java/README.ja.md#ハッシュと等価性)を参照)。`Collection` の API ドキュメントによれば、自分自身を参照するコレクションの `hashCode()` は失敗し得る[[1]](#参考文献)
- **トランポリン**：シリアライザが全ての要素 (又はキー) をハッシュテーブルに入れて再構築するコレクション。トランポリンになるコレクションは、シリアライザごとのページで述べる

### ノード

ノードのクラスは [SerialDOS](../../serialdos/java/README.ja.md#ノード) と同じで、`hashCode()` が呼ばれるたびに要素からハッシュ値を求めるコレクションです。例えば `HashSet`、`ArrayList`、`LinkedList` がノードになります。`AbstractList.hashCode()` と `AbstractSet.hashCode()` は、ハッシュ計算中のコレクションに印を付けずに要素をたどります[[3]](#参考文献) [[4]](#参考文献)。`HashMap` が自分自身を値として参照する場合も、`HashMap` の `hashCode()` は同じように再帰呼び出しを繰り返します。

標準のコレクションのうち、`Hashtable` は例外です。`Hashtable` の `hashCode()` は、ハッシュ計算の間、ロードファクタの符号を反転してテーブルに印を付け、印の付いたテーブルに達すると 0 を返します[[5]](#参考文献)。Java 21 で試したところ、自分自身を値として参照する `Hashtable` を `HashSet` の下に置いても、エラーなく逆直列化されました。ただし、`Hashtable` は再構築の際にキーのハッシュ値を求めるので、トランポリンにはなります。

### 循環の組み立て

コレクションの公開メソッドで、参照の循環を組み立てられます。次のコードは、自分自身を参照する `ArrayList` で最小の循環を作り、ルートの `HashSet` の下に置いて、`root` をシリアライザで書き出せる状態にします。

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

`HashSet` は要素を追加するときに要素のハッシュ値を求めます。`self` が空のうちにルートへ追加するので、グラフを組み立てる間の `self` のハッシュ計算は再帰呼び出しを起こしません。論文も、List を Map に入れた後で List を List 自身に加えます[[8]](#参考文献)。

$k$ 個のコレクションで循環を作る場合も、同じ方法で組み立てます。ルートが最初のコレクションを受け取り、各コレクションは、空のままの次のコレクションを受け取り、最後のコレクションが最初のコレクションを受け取ります。ハッシュに基づくノードは、受け取ったコレクションのハッシュ値を最後の参照が加わる前に求めるので、ハッシュ計算は終わります。

### 増幅

`AbstractList.hashCode()` と `AbstractSet.hashCode()` は反復の順に要素をたどります[[3]](#参考文献) [[4]](#参考文献)。したがって、[増幅](../README.ja.md#増幅)で述べたとおり、List が List 自身への参照より前に参照する要素は、再帰呼び出しのたびにハッシュ計算し直されます。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) では、循環経路上の List は、List 自身への参照より前に、別の List を参照します。別の List は、同じ `Integer` への参照 100 万個からなります。ルートは `HashSet` です。1 CPU とヒープ 256 MiB の環境で、Java 8、11、17、21、25 を使って実行しました。

- 要素数 100 万の List のハッシュ計算は、1回で 0.9～1.5 ms 掛かった
- 約 5 MB (5,000,201 B) のペイロードの逆直列化は `StackOverflowError` で終わった。エラーまでの時間は、Java 11～25 では 14～17 s、Java 8 では 25 s であった。List を1回ハッシュ計算する時間の約1万倍である

増幅の程度は、増幅対象の部分グラフとメソッドで決まります。

- **`hashCode()` で処理する要素数の多い List**：上の測定のとおり増幅される。直列化した List はストリーム上で大きいので、シリアライザの制限で抑えられる ([`jdk`](jdk.ja.md#グラフの大きさを制限する)を参照)
- **`hashCode()` で処理する SerialDOS のグラフ**：約 1 KB (870～1,003 B) のペイロードで 4.7～16.8 s 掛かる。循環のない同じグラフは 41～88 ms で終わる。[Java における SerialDOS](../../serialdos/java/README.ja.md#循環による増幅) のとおりである
- **`hashCode()` で処理する長い文字列**：増幅されない。`String` はハッシュ値をキャッシュするからである[[9]](#参考文献)。100 万文字の文字列と List 自身とを参照する List は、1～2 ms でスタック上限に達した
- **`toString()` で処理する長い文字列**：ヒープの使用量が増幅される。各再帰呼び出しは、作った文字列を呼び出しから戻るまで保持し続けるからである。再現では、スタック上限より先にヒープが尽きた

`AbstractCollection.toString()` は、コレクション自身を指す要素には `(this Collection)` と書きます[[10]](#参考文献)。したがって、攻撃者が文字列化でヒープの使用量を増幅するには、循環をほかのコレクション経由で閉じるか、自分自身を指す要素を検査しないクラスを使う必要があります。`CopyOnWriteArrayList` は自分自身を指す要素を検査しないクラスで、配列を `Arrays.toString` で文字列化します[[11]](#参考文献)。再現では、`CopyOnWriteArrayList` に 100 万文字の文字列と `CopyOnWriteArrayList` 自身とを参照させました。文字列化は `OutOfMemoryError` で終わり、エラーまでに 0.2～0.3 s 掛かりました。2つの `ArrayList` が互いを参照し、最初の `ArrayList` が文字列を参照する場合も `OutOfMemoryError` で終わり、エラーまでの時間は 0.1～0.2 s でした。

`toString()` の測定では、`toString()` を直接呼んでいます。文字列化のトランポリンは、Turtles all the way down ではなく Pufferfish の要件です ([SerialDOS の child-recursive なメソッド](../../serialdos/README.ja.md#child-recursive-なメソッド)を参照)。`jdk` には、コレクションを文字列化するトランポリンはありません ([`jdk` のトランポリン](jdk.ja.md#トランポリン)を参照)。

## 対策

[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことは、処理系やシリアライザによらず Turtles all the way down を防ぎ、ペイロードの形に左右されない唯一の対策です。フレームワークが入力を逆直列化するなど、アプリケーションが逆直列化を避けられない場合は、次の対策を使います。

Java では、増幅対象の部分グラフがなければ逆直列化は 51 ms 以内に終わります ([`jdk` の観測結果](jdk.ja.md#観測結果)を参照)。[増幅対象の部分グラフ](#増幅)のあるペイロードは、上の測定ではエラーまでに 4.7～25 s 掛かるか、ヒープを使い切ります。エラーの捕捉で抑えられるのは、増幅対象の部分グラフのないペイロードの副作用だけです。アプリケーション独自のクラスはハッシュ計算を守り、同一性で比較するハッシュテーブルを使えますが、標準のコレクションは変えられません。時間とメモリは別のプロセスで制限でき、ほかの対策はシリアライザに依存します。

### child-recursive なメソッドを循環から守る

アプリケーション独自のクラスは、`Hashtable` のようにハッシュ計算中のオブジェクトに印を付けるか、コレクションを参照するフィールドをハッシュ計算から外せば、ノードにならなくなります。印の付いたオブジェクトに達すると、オブジェクトが何を参照していても、再帰呼び出しはオブジェクトで終わります。

`Hashtable` 以外の標準のコレクションはハッシュ計算を守っておらず、変えることもできません[[1]](#参考文献)。標準のコレクションのノードは、シリアライザがクラスを制限しなければ止まりません。

### 同一性で比較するハッシュテーブルを使う

`IdentityHashMap` の `readObject` はキーのメソッドを呼ばないので、`IdentityHashMap` はトランポリンになりません。ただし、[Java における SerialDOS](../../serialdos/java/README.ja.md#同一性で比較するハッシュテーブルを使う) と同じく、既存の型のフィールドにある `java.util` のハッシュに基づくコレクションは置き換えられません。

### スタック上限でのエラーを扱う

シリアライザの呼び出しの周りで `StackOverflowError` を捕捉すると、増幅対象の部分グラフのないペイロードは拒否された入力として終わります。`StackOverflowError` は `Exception` ではなく `Error` なので[[7]](#参考文献)、アプリケーションが `readObject` の呼び出しに一般的に付けるハンドラを通り抜けます。`StackOverflowError` を捕捉すれば、スレッドは動き続けられます ([再帰とスタックの深さ](../../../runtimes/java/README.ja.md#再帰とスタックの深さ)を参照)。[`java/jdk/turtles`](jdk.ja.md) の 112 B のペイロードを、Java 8～25 の5つの版で試しました ([`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md))。どの版でも結果は同じでした。

- `catch (IOException | ClassNotFoundException e)` と `catch (Exception e)` は、`StackOverflowError` を捕捉しなかった。`StackOverflowError` はメソッドの外へ出た
- `ThreadPoolExecutor` では、`execute()` で実行したタスクごとにワーカスレッドが終わり、プールは新しいスレッドを作った。`submit()` で実行したタスクは `StackOverflowError` を `Future` に保持し、`Future.get()` は `ExecutionException` を投げた
- `StackOverflowError` は 1,024 個のフレームを持ち、`printStackTrace()` はペイロードごとに約 60,000 文字を書き出した
- `catch (StackOverflowError e)` では、同じスレッドが 1,000 個のペイロードを続けて逆直列化し、続いて普通のストリームも逆直列化した。ペイロード1つ当たり 0.8～2.1 ms であった

プールがワーカを置き換えるのは、タスクが投げたエラーでワーカが異常終了するからです[[6]](#参考文献)。プールに属さないスレッドは、終わったままです。`StackOverflowError` を捕捉しないアプリケーションでは、ペイロードごとにスレッドが作り直されるか、トレースの分だけログが増えます。呼び出し箇所で `StackOverflowError` を捕捉し、ログを1行にとどめるハンドラは、スレッドとログの負担を両方避けます。Dietrich らの *SecureObjectInputStream* は、executor フレームワークのワーカスレッドで逆直列化し、`StackOverflowError` を捕捉します。`Future` は `StackOverflowError` を `ExecutionException` で包みます。SecureObjectInputStream は、`ExecutionException` をセキュリティ例外に変えます[[8]](#参考文献)。

ハンドラでは、エラーより前の処理は抑えられません。`examples/java/stack-overflow-handling` の再現では、[増幅対象の部分グラフ](#増幅)のあるペイロードのエラーを捕捉できたのは、14～25 s のハッシュ計算を終えた後でした。[SerialDOS のグラフ](../../serialdos/java/README.ja.md#循環による増幅)を増幅対象の部分グラフにすると、約 1 KB のペイロードで 4.7～16.8 s 掛かります ([増幅](#増幅)を参照)。攻撃者は、要素数の多い List を使うペイロードの千分の一以下の大きさで、同じ程度の処理をさせられます。`toString()` で処理する場合は、スタック上限より先にヒープが尽きます。ヒープが尽きた状態では、逆直列化と無関係のスレッドでも、新しくメモリを確保するときに `OutOfMemoryError` が発生します。ハンドラは、エラーでスレッドが終わることとログが増えることを防ぎますが、攻撃者が参照の循環を増幅に悪用することは防ぎません。増幅を防ぐには、フィルタ、[時間の制限](#時間を制限する)又は[メモリの制限](#メモリを制限する)も必要です ([スタック上限でのエラーを扱う](../README.ja.md#スタック上限でのエラーを扱う)を参照)。

### 時間を制限する

増幅対象の部分グラフがなければ逆直列化は 51 ms 以内に終わるので、時間の制限が必要になるのは[増幅対象の部分グラフ](#増幅)のあるペイロードだけです。Java では、[Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) と同じ方法で時間を制限できます。`hashCode()` は割り込みを確かめないので、逆直列化しているスレッドに割り込むだけのタイムアウトでは止まりません。逆直列化を別のプロセスで行い、制限時間を過ぎたらプロセスを終了させれば、ハッシュ計算も止まります。

### メモリを制限する

`toString()` によるヒープ使用量の増幅は、時間の制限では抑えられません ([増幅](#増幅)を参照)。逆直列化を別のプロセスで行い、`-Xmx` などでプロセスのヒープを制限すれば、`OutOfMemoryError` は別のプロセスの中だけで起き、アプリケーションのスレッドには及びません。

### シリアライザによる対策

[循環の拒否](../README.ja.md#循環を拒否する)、[クラスの制限](../README.ja.md#クラスを制限する)、[グラフの大きさの制限](../README.ja.md#グラフの大きさを制限する)の3つの対策は、シリアライザの機能で決まります。3つの対策は、シリアライザごとのページで検討します。`jdk` のフィルタはクラスとグラフの大きさを制限できますが、参照の循環を拒否できません (`jdk` の[対策](jdk.ja.md#対策)を参照)。

## 参考文献

1. `java.util.Collection` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
2. `java.util.List` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html>
3. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
4. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
5. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
6. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
7. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
8. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
9. `java.lang.String` source (OpenJDK), field `hash`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/lang/String.java>
10. `java.util.AbstractCollection` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
11. `java.util.concurrent.CopyOnWriteArrayList` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/CopyOnWriteArrayList.java>
