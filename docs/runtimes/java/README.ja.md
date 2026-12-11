---
title: Java
weight: 10
source-commit: 252a693fde02
---

このページは、逆直列化の手法が依存する Java の処理系と標準ライブラリの知識をまとめます。シリアライザは、[シリアライザ](#シリアライザ)に挙げた個別のページで説明します。

## オブジェクトモデル

Java のオブジェクトグラフは、ノードを共有でき、循環も含められます。全てのオブジェクトはヒープ上にあり、参照を通してたどられます。同じオブジェクトを任意の数の参照が指せるからです。2つの参照が同じオブジェクトを指すかどうかは、同一性（`==`）で分かります。

ノードを共有するグラフは、全ての参照を別々にたどって得られる木よりはるかに小さくなりえます。例えば、どのノードも次の段の同じ2つのノードを参照する $n$ 段の積み重ねを考えます。ノードは $2n$ 個しかありませんが、先頭からの経路は $2^n$ 本あります。

内容に対する再帰で定義される操作は、共有されたノードを経路の数だけたどります。ハッシュ値、等価性、文字列変換がその例です。これらは同一性ではなく参照をたどり、実装がたどったものを記録しない限り、同じノードを何度も訪れます。

## ハッシュと等価性

`Object.hashCode()` と `Object.equals(Object)` は契約をなしています。等しいオブジェクトは、同じハッシュ値を持たなければなりません[[1]](#参考文献)。ハッシュテーブルは、ハッシュ値でバケットを見つけ、`equals` でバケット内のエントリを区別します。

コレクションのインターフェースは、ハッシュ値と等価性をどちらも内容から定義しています。

- `java.util.Set` のハッシュ値は、要素のハッシュ値の和です。
- `java.util.List` のハッシュ値は、要素のハッシュ値から順に計算されます。
- `java.util.Map` のハッシュ値は、エントリのハッシュ値の和です。各エントリは、キーと値のハッシュ値を組み合わせます[[2]](#参考文献)[[3]](#参考文献)[[4]](#参考文献)。

`java.util` の実装は、呼び出しのたびに内容をたどってハッシュ値を計算します。対象は `AbstractSet`[[7]](#参考文献)、`AbstractList`、`AbstractMap` です。それらを上書きする `Vector`、`Hashtable`、`CopyOnWriteArrayList` などのクラスも同じです。

コレクションは変更されうるので、結果はキャッシュしません。同じ要素を異なる経路で何度もたどることへの対策もありません。したがって、1回の呼び出しのコストは、入れ子になったコレクションを通る経路の数になります。[SerialDOS](../../techniques/serialdos/README.ja.md) はこれを悪用します。

変更できないクラスは、ハッシュ値をキャッシュできます。`String` は最初の計算の後でハッシュ値をフィールドに保存するので、同じ文字列を再びハッシュするのは安価です。

同一性には、それ自身のハッシュ値があります。`System.identityHashCode` は、クラスが `hashCode()` をオーバーライドしていても、`Object.hashCode()` が返すはずのハッシュ値を返します[[12]](#参考文献)。`==` は同一性を比較します。`IdentityHashMap` は `hashCode()` と `equals()` の代わりにこれらを使うので、キーのメソッドを呼びません。そのため、キー1つのコストは、キーが何を含むかに左右されません[[13]](#参考文献)。

自分自身を含むコレクションには、有限のハッシュ値がありません。自分自身を含む `ArrayList` の `hashCode()` を呼び出すと、スタックが溢れるまで再帰します（[再帰とスタックの深さ](#再帰とスタックの深さ)を参照）。

## 文字列変換と比較

`java.util` のコレクションの `toString()` も、内容に対する再帰で定義されています。対象は `AbstractCollection.toString()` と `AbstractMap.toString()` です。自分自身を直接含むコレクションは `(this Collection)` と表示されますが[[8]](#参考文献)、共有された要素への対策はありません。結果は、全ての経路にわたる長さを持つ新しい文字列です。そのため、時間だけでなくメモリも消費します。例えば、2つのリストを20段積み重ねたグラフを考えます。各リストが次の段の両方のリストを参照し、1文字の要素を持つ場合、その文字列は 10,485,750 文字になります。

比較そのものに再帰はありません。`Comparable.compareTo` と `Comparator.compare` は、要素のクラスの実装どおりに動きます。どのコレクションがそれらを呼ぶかは、[コレクション](#コレクション)で説明します。

## メモリ割り当て

配列はひとまとまりで割り当てられ、長さは割り当て時に決まります。そのため、長さを読んでから配列を割り当てるコードは、内容が届く前にメモリを確保します。文字列も配列に支えられています。

割り当てがヒープ（`-Xmx`）に収まらないと、JVM は割り当てに失敗したスレッドで `java.lang.OutOfMemoryError` を投げます[[14]](#参考文献)。ヒープが満杯の間は、ヒープを埋めたスレッドに限らず、どのスレッドでも割り当てに失敗しえます。そのため、ほかのリクエストを処理するスレッドも失敗します。

これは `Exception` ではなく `Error` ですが、捕捉できます。大きなオブジェクトが到達不能になれば、JVM は通常どおり動き続けます。

## 再帰とスタックの深さ

単純な再帰は、スタックが尽きると `java.lang.StackOverflowError` で終わります。各スレッドは固定の大きさのスタックを持ちます。大きさは `-Xss`、又は `Thread` のコンストラクタに渡した値で決まります。再帰は1段あたり1つ以上のフレームを使います。`OutOfMemoryError` と同じく、この例外も捕捉でき、スレッドは動き続けられます。

再帰の深さの上限は、スタックの大きさとフレームの大きさで決まります。フレームの大きさは、インタプリタ実行とコンパイル済みのコードとで異なります。Java 21 と 25 の既定の設定で、入れ子になった `ArrayList` の `hashCode()` を試しました。3,000 段は完了し、10,000 段では溢れました。`-Xss256k` では 1,000 段で溢れました。浅く幅の広いグラフは、この上限に近づきません。そのため、そのような処理がひとりでに失敗することはありません。

## 計算の停止

Java には、スレッドを外から安全に止める方法がありません。取り消しは協調的です。`Thread.interrupt()` はフラグを立てるだけです。スレッドが止まる場合は2つだけです。実行中のコードがフラグを確認する場合（`Thread.interrupted()` など）と、`InterruptedException` を投げるメソッドを呼び出す場合です。後者の例は、`Object.wait`、`Thread.sleep`、割り込み可能なチャネルでのブロッキング I/O です。`Future.get` のタイムアウトに続く `Future.cancel(true)` も、割り込みでしかありません。ブロックせずに計算し、フラグを確認しないコードは走り続けます。コレクションの `hashCode()` がその例です。

`Thread.stop()` は、スレッドに `ThreadDeath` を投げ込んで強制的に止めるメソッドでした。更新の途中でロックを解放し、オブジェクトを不整合な状態に残すため、Java 1.2 から非推奨です[[5]](#参考文献)[[6]](#参考文献)。ハッシュ値を計算中のスレッドを、Java 8、11、17 では止めました。Java 21 と 25 では `UnsupportedOperationException` を投げました。

計算の時間に確実に上限をかけるには、別のプロセスで実行し、そのプロセスを終了させます。

## コレクション

標準のコレクションは、要素を追加するときや構築するときに、要素のどのメソッドを呼ぶかが異なります。以下では、ハッシュや比較をするコレクションから、何も呼ばないコレクションへと順に説明します。

ハッシュに基づくコレクションを作ると、各要素のハッシュ値が1回ずつ計算されます。`java.util.HashSet` と `LinkedHashSet` は、要素をキーとする `HashMap` 又は `LinkedHashMap` に支えられています[[9]](#参考文献)。`HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` は、キーのハッシュ値で選んだバケットの配列にエントリを格納します。要素やキーを追加すると、その `hashCode()` が呼ばれます。そのとき、各要素が含むものも全てたどられます。

`TreeMap.put` は、新しいキーを木の中のキーと比較します。`TreeSet.add` も同じです。`PriorityQueue` は、要素を追加するときにも、コレクションから構築するときにも要素を比較します[[10]](#参考文献)。一方、整列済みの Map や Set から作る `TreeMap` や `TreeSet` は、その順序をそのまま使い、比較せずに木を作ります。コンストラクタ `TreeMap(SortedMap)` がその例です[[11]](#参考文献)。

`IdentityHashMap` は、キーのメソッドを呼びません（[ハッシュと等価性](#ハッシュと等価性)を参照）。`ArrayList`、`Vector`、`CopyOnWriteArrayList` は要素を配列に格納し、`LinkedList` は連結されたノードに格納します。リストに要素を追加しても、要素のメソッドは呼ばれません。

シリアライザがこれらのコレクションをどう作り直し、どのメソッドを呼ぶかは、各シリアライザのページで説明します。例えば [jdk](jdk.ja.md#コレクション) を参照してください。

## シリアライザ

- [`jdk`](jdk.ja.md)：`java.io.ObjectInputStream`、JDK に組み込まれた直列化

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
