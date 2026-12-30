---
title: Java
weight: 10
source-commit: 44cfb1e5117a
---

このページは、逆直列化の手法が依存する Java の処理系と標準ライブラリの知識をまとめます。シリアライザは、[シリアライザ](#シリアライザ)に挙げた個別のページで説明します。パッケージを書いていないクラスは、`java.lang`、`java.util`、`java.util.concurrent` のいずれかのクラスです。

## オブジェクトモデル

Java のオブジェクトグラフは、ノードを共有でき、循環も含められます。全てのオブジェクトはヒープ上にあって参照を通してたどられ、同じオブジェクトを任意の数の参照が指せるからです。2つの参照が同じオブジェクトを指すかどうかは、同一性 (`==`) で分かります。

ノードを共有するグラフは、全ての参照を別々にたどって得られる木より小さくなり得ます。例えば、どのノードも次の段の同じ2つのノードを参照する $d$ 段の積み重ねを考えます。ノードは $2d$ 個しかありませんが、先頭からの経路は $2^d$ 本あります。

内容に対する再帰で定義される操作は、共有されたノードを経路の数だけたどります。ハッシュ値、等価性、文字列変換がその例です。これらの操作は、たどったオブジェクトを同一性で記録しない限り、参照をたどるたびに同じノードを再び訪れます。

## ハッシュと等価性

`Object.hashCode()` と `Object.equals(Object)` の間には契約があります。等しいオブジェクトは、同じハッシュ値を持たなければなりません[[1]](#参考文献)。ハッシュテーブルは、ハッシュ値でバケットを見つけ、`equals` でバケット内のエントリを区別します。

コレクションのインタフェースは、ハッシュ値と等価性をどちらも内容から定義しています[[2]](#参考文献)[[3]](#参考文献)[[4]](#参考文献)。

- `Set` のハッシュ値は、要素のハッシュ値の和である
- `List` のハッシュ値は、要素のハッシュ値から順に計算される
- `Map` のハッシュ値は、キーと値のハッシュ値を組み合わせたエントリのハッシュ値の和である

これらのインタフェースの実装は、呼び出しのたびに内容をたどってハッシュ値を計算します。対象は `AbstractSet`[[7]](#参考文献)、`AbstractList`、`AbstractMap` です。これらのメソッドをオーバーライドする `Vector`、`Hashtable`、`CopyOnWriteArrayList` などのクラスも同じです。これらのインタフェースをどれも実装しないコレクションは、`Object` の `hashCode()` と `equals()` をそのまま使い、内容を見ません[[15]](#参考文献)。`ArrayDeque`、`PriorityQueue`、`java.util.concurrent` のキューがその例です。

これらの実装は、コレクションが変更されうるので、結果をキャッシュしません。同じ要素を異なる経路で何度もたどることへの対策もありません。したがって、1回の呼び出しのコストは、入れ子になったコレクションを通る経路の数になります。[SerialDOS](../../techniques/serialdos/README.ja.md) はこれを利用します。

変更できないクラスは、ハッシュ値をキャッシュできます。`String` は最初の計算の後でハッシュ値をフィールドに保存するので、同じ文字列を再びハッシュするときは、保存した値を返すだけです。

同一性に基づくハッシュ値もあります。`System.identityHashCode` は、クラスが `hashCode()` をオーバーライドしていても、`Object.hashCode()` が返すはずのハッシュ値を返します[[12]](#参考文献)。`==` は同一性を比較します。`IdentityHashMap` は `hashCode()` と `equals()` の代わりにこれらを使うので、キーのメソッドを呼びません。そのため、キー1つ当たりのコストは、キーが何を含むかに左右されません[[13]](#参考文献)。

自分自身を含むコレクションには、有限のハッシュ値がありません。自分自身を含む `ArrayList` の `hashCode()` を呼び出すと、スタックがあふれるまで再帰します ([再帰とスタックの深さ](#再帰とスタックの深さ)を参照)。

## 文字列変換と比較

コレクションの `toString()` は、全ての要素の `toString()` から文字列を組み立てます。`AbstractCollection.toString()` と `AbstractMap.toString()` がそう定義しています[[16]](#参考文献)。このメソッドをオーバーライドする `CopyOnWriteArrayList` などのコレクションも同じです。

変換の際に対策されているのは、自分自身を直接含むコレクションだけです。`AbstractCollection` と `AbstractMap` は、これを `(this Collection)` 又は `(this Map)` と表示します[[8]](#参考文献)。互いを含み合う2つのコレクションは対策されておらず、どちらを変換してもスタックがあふれるまで再帰します。自分自身を含む場合も対策していないコレクションもあります。Java 21 で試したところ、次のコレクションではスタックがあふれました。`CopyOnWriteArrayList`、`ConcurrentLinkedQueue`、`Collections.synchronizedList` が返すリストです。

共有参照への対策もないので、共有された要素は、そこに至る経路の数だけ変換されます。結果は、全ての経路の長さを合計した長さの新しい文字列になり、変換は時間だけでなくメモリも消費します。例えば、2つのリストを20段積み重ね、各リストが次の段の両方のリストを参照し、1文字の要素を持つとします。この場合、文字列は 10,485,750 文字になります。

比較そのものに再帰はありません。`Comparable.compareTo` と `Comparator.compare` は、要素のクラスの実装どおりに動きます。どのコレクションがそれらを呼ぶかは、[コレクション](#コレクション)で説明します。

## メモリ割り当て

配列はひとまとまりで割り当てられ、長さは割り当て時に決まります。そのため、長さを読んでから配列を割り当てるコードは、内容が届く前にメモリを確保します。文字列も配列に支えられています。

割り当てがヒープ (`-Xmx`) に収まらないと、JVM は割り当てに失敗したスレッドで `java.lang.OutOfMemoryError` を投げます[[14]](#参考文献)。ヒープが満杯の間は、ヒープを埋めたスレッドに限らず、どのスレッドでも割り当てに失敗し得ます。そのため、ほかのリクエストを処理するスレッドも失敗します。

`OutOfMemoryError` は `Exception` ではなく `Error` ですが、捕捉できます。大きなオブジェクトが到達不能になれば、JVM は通常どおり動き続けます。

OpenJDK の JVM である HotSpot では、次の2種類の配列の割り当てが、ヒープを埋めずにすぐ失敗します[[17]](#参考文献)。

**ヒープより大きい配列**の割り当ては、`OutOfMemoryError` (Java heap space) で失敗します。そのため、ほかのスレッドは影響を受けず、次の割り当ては成功します。宣言された長さが最も害をなすのは、配列がヒープに収まる場合です。そのような配列は1つでヒープの大半を占めるか、幾つか集まってヒープを使い果たします。

**VM の上限を超える長さ** (`Integer.MAX_VALUE` など) の割り当ては、ヒープの大きさに関わらず失敗します。このときの `OutOfMemoryError` は Requested array size exceeds VM limit です。上限は `Integer.MAX_VALUE` の数要素手前です。

次の表のオプションは、ヒープの大きさを決めるか、`OutOfMemoryError` が起きたときの動作を変えます[[18]](#参考文献)。

| オプション | 効果 |
|---|---|
| `-Xmx`、`-XX:MaxRAMPercentage` | ヒープの最大サイズを、バイト数又は使えるメモリに対する割合で指定する |
| `-XX:+ExitOnOutOfMemoryError` | 最初の `OutOfMemoryError` で JVM を終了する |
| `-XX:+CrashOnOutOfMemoryError` | 最初の `OutOfMemoryError` で JVM を異常終了させ、クラッシュログを書く |
| `-XX:+HeapDumpOnOutOfMemoryError`、`-XX:HeapDumpPath` | 最初の `OutOfMemoryError` が起きたときに、指定したパスへヒープダンプを書く |
| `-XX:OnOutOfMemoryError` | 最初の `OutOfMemoryError` が起きたときに、指定したコマンドを実行する |

HotSpot では、`OutOfMemoryError` が起きたときの動作を変えるオプションの対象は、JVM が発生させたエラーだけです[[20]](#参考文献)。ヒープより大きい配列や、VM の上限を超える長さの配列の割り当てで発生したエラーは対象になります。例えば、`-XX:+ExitOnOutOfMemoryError` を指定すると、ヒープより大きい配列1つでプロセスが終了します。一方、ライブラリやアプリケーションのコードが `throw new OutOfMemoryError(...)` で投げたエラーは対象になりません。

OpenJ9 のバージョン 0.20.0 以降でも、`-XX:+ExitOnOutOfMemoryError` の対象は VM が発生させたエラーだけです[[21]](#参考文献)。

## 再帰とスタックの深さ

単純な再帰は、スタックが枯渇すると `java.lang.StackOverflowError` で終わります。各スレッドは固定の大きさのスタックを持ちます。大きさは `-Xss`、又は `Thread` のコンストラクタに渡した値で決まります。再帰は1段当たり1つ以上のフレームを使います。`OutOfMemoryError` と同じく、`StackOverflowError` も捕捉でき、スレッドは動き続けられます。

再帰の深さの上限は、スタックの大きさとフレームの大きさで決まります。フレームの大きさは、インタプリタ実行とコンパイル済みのコードとで異なります。Java 21 と 25 の既定の設定で、入れ子になった `ArrayList` の `hashCode()` を試したところ、3,000 段は完了し、10,000 段ではあふれました。`-Xss256k` では 1,000 段であふれました。

再帰の深さは、グラフの幅ではなく深さで決まります。幅が広くても深さが上限より小さいグラフでは、処理は最後まで続きます。

## 計算の停止

Java には、スレッドを外から安全に止める方法がありません。取り消しは協調的です。`Thread.interrupt()` はフラグを立てるだけです。スレッドが止まる場合は2つだけです。実行中のコードがフラグを確認する場合 (`Thread.interrupted()` など) と、`InterruptedException` を投げるメソッドを呼び出す場合です。後者の例は、`Object.wait`、`Thread.sleep`、割り込み可能なチャネルでのブロッキング I/O です。`Future.get` のタイムアウトに続く `Future.cancel(true)` も、割り込みでしかありません。ブロックせずに計算し、フラグを確認しないコードは走り続けます。コレクションの `hashCode()` がその例です。

`Thread.stop()` は、スレッドに `ThreadDeath` を投げ込んで強制的に止めるメソッドです。更新の途中でロックを解放し、オブジェクトを不整合な状態に残すため、Java 1.2 から非推奨です[[5]](#参考文献)[[6]](#参考文献)。Java 19 までは、フラグを確認せずに計算しているスレッドも止められます。Java 20 以降は、常に `UnsupportedOperationException` を投げます[[5]](#参考文献)[[19]](#参考文献)。

計算時間に確実に上限をかけるには、計算を別のプロセスで実行し、上限に達したらそのプロセスを終了させる必要があります。

## コレクション

標準のコレクションは、要素を追加するときや構築するときに、要素のどのメソッドを呼ぶかが異なります。以下では、ハッシュや比較をするコレクションから、何も呼ばないコレクションへと順に説明します。

ハッシュに基づくコレクションを作ると、各要素のハッシュ値が1回ずつ計算されます。`HashSet` と `LinkedHashSet` は、要素をキーとする `HashMap` 又は `LinkedHashMap` に支えられています[[9]](#参考文献)。`HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` は、キーのハッシュ値で選んだバケットの配列にエントリを格納します。要素やキーを追加すると、その `hashCode()` が呼ばれます。そのとき、各要素が含むものも全てたどられます。

`TreeMap.put` は、新しいキーを木の中のキーと比較します。`TreeSet.add` も同じです。`PriorityQueue` は、要素を追加するときにも、コレクションから構築するときにも要素を比較します[[10]](#参考文献)。一方、整列済みの Map や Set から作る `TreeMap` や `TreeSet` は、その順序をそのまま使い、比較せずに木を作ります。コンストラクタ `TreeMap(SortedMap)` がその例です[[11]](#参考文献)。

`IdentityHashMap` は、キーのメソッドを呼びません ([ハッシュと等価性](#ハッシュと等価性)を参照)。`ArrayList`、`Vector`、`CopyOnWriteArrayList` は要素を配列に格納し、`LinkedList` は連結されたノードに格納します。リストに要素を追加しても、要素のメソッドは呼ばれません。

シリアライザがこれらのコレクションをどう作り直し、どのメソッドを呼ぶかは、各シリアライザのページで説明します。例えば [jdk](jdk.ja.md#コレクション) を参照してください。

## シリアライザ

次の表は、このリポジトリが扱う Java のシリアライザです。

| シリアライザ | 逆直列化するクラス | 説明 |
|---|---|---|
| [`jdk`](jdk.ja.md) | `java.io.ObjectInputStream` | JDK に組み込まれた直列化 |

## 参考文献

1. `java.lang.Object.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Object.html#hashCode()>
2. `java.util.Set.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
3. `java.util.List.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html#hashCode()>
4. `java.util.Map.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Map.html#hashCode()>
5. `java.lang.Thread.stop()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Thread.html#stop()>
6. *Java Thread Primitive Deprecation*: <https://docs.oracle.com/en/java/javase/21/core/java-thread-primitive-deprecation.html>
7. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
8. `java.util.AbstractCollection` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
9. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
10. `java.util.PriorityQueue` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/PriorityQueue.java>
11. `java.util.TreeMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/TreeMap.java>
12. `java.lang.System.identityHashCode(Object)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/System.html#identityHashCode(java.lang.Object)>
13. `java.util.IdentityHashMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/IdentityHashMap.html>
14. `java.lang.OutOfMemoryError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/OutOfMemoryError.html>
15. `java.util.Collection.equals(Object)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html#equals(java.lang.Object)>
16. `java.util.AbstractCollection.toString()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/AbstractCollection.html#toString()>
17. *Understand the OutOfMemoryError Exception* (Java SE Troubleshooting Guide): <https://docs.oracle.com/en/java/javase/21/troubleshoot/troubleshooting-memory-leaks.html>
18. *The java Command* (Java SE Tool Reference): <https://docs.oracle.com/en/java/javase/21/docs/specs/man/java.html>
19. JDK-8289610, *Degrade Thread.stop*: <https://bugs.openjdk.org/browse/JDK-8289610>
20. JDK-8257790, *ExitOnOutOfMemoryError doesn't cover OOMEs from Java libraries*: <https://bugs.openjdk.org/browse/JDK-8257790>
21. *What's new in version 0.20.0* (Eclipse OpenJ9): <https://github.com/eclipse-openj9/openj9-docs/blob/master/docs/version0.20.md>
