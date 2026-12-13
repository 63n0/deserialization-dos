---
title: Java における Turtles all the way down
linkTitle: Java
source-commit: 471c1982233f
---

Java における Turtles all the way down のうち、処理系だけで決まる部分を説明します。ノードになるクラス、循環参照を含むグラフの組み立て方、増幅のほか、エラーハンドリングのような、シリアライザに依存しない対策を述べます。トランポリン、ペイロードの形式、シリアライザ自身の対策は、シリアライザごとのページに書きます。

- [`jdk`](jdk.ja.md) (`java/jdk/turtles`)

## 実現方法

Java では、攻撃者は標準ライブラリのコレクションで、[Turtles all the way down](../README.ja.md#仕組み) の循環参照を含むグラフを組み立てられます。Dietrich らの論文のペイロードでは、`HashMap` のキーにした `ArrayList` が自分自身を参照します[[8]](#参考文献)。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：Java のコレクションは、要素として自分自身を参照できる。`List` の API ドキュメントは、List が自分自身を要素として参照することを認めている[[2]](#参考文献)
- **child-recursive なメソッド**：ノードのクラスの `hashCode()`。`Set` と `List` の契約は `hashCode()` を要素から定義する ([ハッシュと等価性](../../../runtimes/java/README.ja.md#ハッシュと等価性)を参照)。`Collection` の API ドキュメントによれば、自分自身を参照するコレクションの `hashCode()` は失敗し得る[[1]](#参考文献)
- **トランポリン**：シリアライザが全ての要素 (又はキー) をハッシュテーブルに入れて再構築するコレクション。トランポリンになるコレクションは、シリアライザごとのページで述べる

### ノード

`hashCode()` が呼ばれるたびに要素からハッシュ値を求めるコレクションは、ノードになります。例えば `HashSet`、`ArrayList`、`LinkedList` です。`AbstractList.hashCode()` と `AbstractSet.hashCode()` は、ハッシュ計算中のコレクションを記録せずに要素をたどります[[3]](#参考文献) [[4]](#参考文献)。`HashMap` が自分自身を値として参照する場合も、`HashMap` の `hashCode()` は同じように再帰呼び出しを繰り返します。

標準のコレクションのうち、`Hashtable` は例外です。`Hashtable` の `hashCode()` は、ハッシュ計算の間、ロードファクタの符号を反転してハッシュ計算中であることを記録します。記録のあるテーブルに再び達すると、`hashCode()` は 0 を返します[[5]](#参考文献)。Java 21 で試したところ、自分自身を値として参照する `Hashtable` を `HashSet` の下に置いても、エラーなく逆直列化されました。ただし、`Hashtable` は再構築の際にキーのハッシュ値を求めるので、トランポリンにはなります。

### 循環の組み立て

コレクションの公開メソッドで、循環参照を含むグラフを組み立てられます。次のコードは、自分自身を参照する `ArrayList` で最小の循環を作り、ルートの `HashSet` の下に置いて、`root` をシリアライザで書き出せる状態にします。

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

`HashSet` は要素を追加するときに要素のハッシュ値を求めます。`self` が空のうちにルートへ追加するので、グラフを組み立てる間の `self` のハッシュ計算は再帰呼び出しを起こしません。論文も、List を Map に入れた後で List を List 自身に加えます[[8]](#参考文献)。

複数のノードで循環を作る場合も、ノードが空のうちに追加します。`HashSet` には最初のノードを追加し、各ノードには次のノードを追加します。循環を閉じる参照、つまり最後のノードから最初のノードへの参照は、最後に追加します。ハッシュに基づくノードは追加された要素のハッシュ値を求めますが、追加の時点では最後のノードがまだ最初のノードを参照していないので、ハッシュ計算は終わります。

### 増幅

`AbstractList.hashCode()` と `AbstractSet.hashCode()` は、イテレータが返す順に要素をたどります[[3]](#参考文献) [[4]](#参考文献)。したがって、[増幅](../README.ja.md#増幅)で述べたとおり、List が自身への参照より前に参照する要素は、再帰呼び出しのたびにハッシュ計算し直されます。

[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) で、要素数 100 万の List を増幅対象の部分グラフにして検証しました。循環経路上の List は、自身への参照より前に、同じ `Integer` への参照 100 万個からなる List を参照します。ルートは `HashSet` で、環境は 1 CPU とヒープ 256 MiB、版は Java 8～25 です。時間は次のとおりで、逆直列化の時間は、List を1回ハッシュ計算する時間の約 9,000～28,000 倍になりました。

- List を1回ハッシュ計算する時間 (循環を含まない処理)：0.9～1.5 ms
- 循環を含むペイロード (約 5 MB) の逆直列化：14～25 s

増幅の程度は、増幅対象の部分グラフとメソッドで決まります。

- **要素数の多い List (`hashCode()`)**：[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) の測定結果のとおり増幅される。List を直列化するとストリームが大きくなるので、シリアライザの制限で抑えられる ([`jdk`](jdk.ja.md#グラフの大きさを制限する)を参照)
- **SerialDOS のグラフ (`hashCode()`)**：約 1 KB (870～1,003 B) のペイロードで 4.7～16.8 s 掛かる。循環のない同じグラフは 41～88 ms で終わる ([Java における SerialDOS](../../serialdos/java/README.ja.md#循環による増幅)を参照)
- **長い文字列 (`toString()`)**：ヒープの使用量が増幅される。各再帰呼び出しは、作った文字列を再帰呼び出しが終了するまで保持し続ける。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) での再現では、ヒープがスタック上限より先に尽きた

`toString()` の実装には、自分自身を指す要素を特別扱いするものが多くあります。例えば `AbstractCollection.toString()` は、自身を指す要素を `(this Collection)` と書きます[[9]](#参考文献)。`CopyOnWriteArrayList` は、自身を指す要素を検査しません[[10]](#参考文献)。`CopyOnWriteArrayList` を使うか、ほかのコレクションを経由して自身に戻るグラフで、コレクションが自身への参照より前に長い文字列を参照するとします。`toString()` は、長い文字列を保持したまま再帰呼び出しを続けます。結果として、ヒープが尽きます。再現では、どちらも 0.1～0.3 s で `OutOfMemoryError` になりました。

`toString()` の測定では、`toString()` を直接呼んでいます。逆直列化の途中で `toString()` を呼ぶクラスは、`toString()` のトランポリンになります。

## 対策

[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことは、処理系やシリアライザによらず Turtles all the way down を防ぎ、ペイロードの形に左右されない唯一の対策です。フレームワークが入力を逆直列化するなど、アプリケーションが逆直列化を避けられない場合は、次の対策を使います。

Java でも、循環だけのペイロードは、スタック上限までの再帰呼び出しの後ですぐにエラーで終わります。増幅を使うペイロードは、エラーまでに長時間掛かるか、ヒープを使い切ります。実際、`jdk` で計測した結果、循環だけのペイロードは 51 ms 以内に終わり ([`jdk` の観測結果](jdk.ja.md#観測結果)を参照)、増幅を使うペイロードはエラーまでに 4.7 s 以上掛かりました ([増幅](#増幅)を参照)。エラーの捕捉で抑えられるのは、循環だけのペイロードの副作用です。アプリケーション独自のクラスのハッシュ計算は、循環を検出するように書けます。一方、標準のコレクションの実装は、アプリケーションからは変更できません。時間とメモリは別のプロセスで制限でき、ほかの対策はシリアライザに依存します。

### child-recursive なメソッドを循環から守る

アプリケーション独自のクラスは、`Hashtable` のようにハッシュ計算中であることを記録するか、コレクションを参照するフィールドをハッシュ計算から外せば、ノードとして利用できなくなります。記録のあるオブジェクトに再び達した時点で再帰呼び出しが終わるので、循環参照があっても、ハッシュ計算は同じ経路をたどり続けません。ただし、ハッシュ計算中のオブジェクトだけを記録する方法では、SerialDOS は止まりません。例えば、同じクラスのフィールドを2つ持ち、両方をハッシュ計算に使うクラスを考えます。2つのフィールドが同じオブジェクトを参照すると、2つのフィールドを持つクラスは SerialDOS のノードになります。

`HashSet` や `ArrayList` など、多くの標準のコレクションのハッシュ計算は循環を検出せず[[3]](#参考文献) [[4]](#参考文献)、アプリケーションからは実装を変更できません。標準クラスにはノードとして利用できるものが多く含まれるので、シリアライザで対象のクラスを拒否する必要があります。

### 同一性で比較するハッシュテーブルを使う

`IdentityHashMap` の `readObject` はキーのメソッドを呼ばないので、`IdentityHashMap` はトランポリンになりません。ただし、[Java における SerialDOS](../../serialdos/java/README.ja.md#同一性で比較するハッシュテーブルを使う) と同じく、既存の型のフィールドにある `java.util` のハッシュに基づくコレクションは置き換えられません。

### スタック上限によるエラーを扱う

シリアライザを呼び出す際に `StackOverflowError` を捕捉すると、循環だけのペイロードを、ほかの不正な入力と同じようにエラーとして処理できます。`StackOverflowError` は `Exception` ではなく `Error` のサブクラスです[[7]](#参考文献)。多くのアプリケーションは `Exception` を捕捉するので、`StackOverflowError` は捕捉から漏れることがあります。`StackOverflowError` を捕捉すれば、スレッドは終了しません ([再帰とスタックの深さ](../../../runtimes/java/README.ja.md#再帰とスタックの深さ)を参照)。

`StackOverflowError` を捕捉しないアプリケーションでは、ペイロードごとにスレッドが終了し、ログにスタックトレースが記録されます。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) で、[`java/jdk/turtles`](jdk.ja.md) の 112 B のペイロードを Java 8～25 で逆直列化して検証しました。`ThreadPoolExecutor` の `execute()` で実行したタスクではワーカスレッドが終了し、`ThreadPoolExecutor` は新しいスレッドを作りました。`printStackTrace()` は、ペイロードごとに約 60,000 文字のスタックトレースを書き出しました。`StackOverflowError` を捕捉した場合、同じスレッドが 1,000 個のペイロードを続けて逆直列化できました。

`ThreadPoolExecutor` がワーカを置き換えるのは、タスクが投げたエラーでワーカが異常終了するからです[[6]](#参考文献)。スレッドプールに属さないスレッドは、終了したままです。呼び出し箇所で `StackOverflowError` を捕捉し、ログを1行にとどめるハンドラは、スレッドの終了とログの増加の両方を避けます。Dietrich らの *SecureObjectInputStream* は、executor フレームワークのワーカスレッドで逆直列化し、`StackOverflowError` を捕捉します。`Future` は `StackOverflowError` を `ExecutionException` でラップします。SecureObjectInputStream は、`ExecutionException` をセキュリティ例外に変換します[[8]](#参考文献)。

`StackOverflowError` を捕捉しても、エラーの発生前に生じる負荷は抑えられません。検証では、増幅を使うペイロードのエラーを捕捉できたのは、14～25 s のハッシュ計算を終えた後でした。増幅対象の部分グラフを [SerialDOS のグラフ](../../serialdos/java/README.ja.md#循環による増幅)にすると、約 1 KB のペイロードで 4.7～16.8 s 掛かります ([増幅](#増幅)を参照)。攻撃者は、要素数の多い List を使うペイロードの千分の一以下の大きさで、同じ程度の処理をさせられます。`toString()` で処理する場合は、ヒープがスタック上限より先に尽きます。ヒープが尽きた状態では、逆直列化と無関係のスレッドでも、新しくメモリを確保するときに `OutOfMemoryError` が発生します。ハンドラは、エラーでスレッドが終わることとログが増えることを防ぎますが、攻撃者が循環参照を含むグラフで増幅を起こすことは防ぎません。増幅による負荷を抑えるには[クラスの制限](../README.ja.md#クラスを制限する)又は[時間の制限](#時間を制限する)が、ヒープ枯渇の影響をアプリケーションから切り離すには[隔離した逆直列化](#隔離して逆直列化する)が必要です ([スタック上限によるエラーを扱う](../README.ja.md#スタック上限によるエラーを扱う)を参照)。

### 時間を制限する

増幅を使うペイロードには、Java でも、[Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) と同じ方法で時間を制限できます。`hashCode()` は割り込みを確かめないので、逆直列化しているスレッドに割り込むだけのタイムアウトでは止まりません。逆直列化を別のプロセスで行い、制限時間を過ぎたらプロセスを終了させれば、ハッシュ計算も止まります。

### 隔離して逆直列化する

`toString()` によるヒープ使用量の増幅は、時間の制限では抑えられません ([増幅](#増幅)を参照)。逆直列化を別のプロセスで行い、`-Xmx` などでプロセスのヒープを制限すれば、`OutOfMemoryError` は別のプロセスの中だけで起き、アプリケーションのスレッドには及びません。

### シリアライザによる対策

[再構築中のオブジェクトへの参照の拒否](../README.ja.md#再構築中のオブジェクトへの参照を拒否する)、[クラスの制限](../README.ja.md#クラスを制限する)、[グラフの大きさの制限](../README.ja.md#グラフの大きさを制限する)の3つの対策は、シリアライザの機能で決まります。3つの対策は、シリアライザごとのページで検討します。`jdk` のフィルタはクラスとグラフの大きさを制限できますが、循環参照を含むグラフを拒否できません (`jdk` の[対策](jdk.ja.md#対策)を参照)。

## 参考文献

1. `java.util.Collection` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
2. `java.util.List` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html>
3. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
4. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
5. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
6. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
7. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
8. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
9. `java.util.AbstractCollection` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
10. `java.util.concurrent.CopyOnWriteArrayList` source (OpenJDK), method `toString`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/CopyOnWriteArrayList.java>
