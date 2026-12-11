---
title: Java
weight: 10
source-commit: 177c5e4fd849
---

デシリアライズの手法が依存する、Java の処理系と標準ライブラリについての知識です。シリアライザは[シリアライザ](#シリアライザ)に挙げた個別のページで説明します。

## オブジェクトモデル

Java のオブジェクトはすべてヒープ上にあり、参照を通してたどられます。同じオブジェクトを任意の数の参照が指せるので、オブジェクトグラフはノードを共有でき、循環も含められます。2つの参照が同じオブジェクトを指しているかどうかは同一性（`==`）でわかります。ノードを共有するグラフは、すべての参照を別々にたどって得られる木よりはるかに小さくなりえます。どのノードも次の段の同じ2つのノードを参照する `n` 段の積み重ねには、ノードは `2n` 個しかありませんが、先頭からの異なる経路は `2^n` 本あります。

ハッシュコード、等価性、文字列変換のように、オブジェクトの内容に対する再帰で定義される操作は、同一性ではなく参照をたどります。実装がたどったものを覚えていない限り、共有されたノードは、そこに至る経路の数だけたどられます。

## ハッシュと等価性

`Object.hashCode()` と `Object.equals(Object)` は契約をなしています。等しいオブジェクトは同じハッシュコードを持たなければなりません。ハッシュ表はハッシュコードでバケットを見つけ、`equals` でバケット内のエントリを区別します。

コレクションのインターフェースは、どちらも内容から定義しています。`java.util.Set` のハッシュコードは要素のハッシュコードの和、`java.util.List` のハッシュコードは要素のハッシュコードから順に計算される値、`java.util.Map` のハッシュコードはエントリのハッシュコード（それぞれキーと値のハッシュコードを組み合わせたもの）の和です。`java.util` の実装（`AbstractSet`、`AbstractList`、`AbstractMap` と、それらを上書きする `Vector`、`Hashtable`、`CopyOnWriteArrayList` などのクラス）は、呼び出しのたびに内容をたどって計算します。コレクションは変更されうるので結果をキャッシュせず、同じ要素を異なる経路で何度もたどることへの対策もありません。したがって1回の呼び出しのコストは、コレクションの数ではなく、入れ子になったコレクションを通る経路の数になります。[SerialDOS](../../techniques/serialdos/README.ja.md) はこれを悪用します。

変更できないクラスはハッシュコードをキャッシュできます。`String` はそうしており、最初の計算の後でハッシュコードをフィールドに保存するので、同じ文字列を再びハッシュするのは安価です。

自分自身を含むコレクションには有限のハッシュコードがありません。自分自身を含む `ArrayList` に対して `hashCode()` を呼び出すと、スタックが溢れるまで再帰します（[再帰とスタックの深さ](#再帰とスタックの深さ)を参照）。

## 文字列変換と比較

`java.util` のコレクションの `toString()`（`AbstractCollection.toString()`、`AbstractMap.toString()`）も、内容に対する再帰で定義されています。対策されているのは自分自身を直接含むコレクションだけで、これは `(this Collection)` と表示されます。共有された要素への対策はありません。結果はすべての経路にわたる長さの和を持つ新しい文字列なので、時間だけでなくメモリも消費します。2つのリストを20段積み重ね、各リストが次の段の両方のリストを参照し、1文字の目印を持つ場合、その文字列は 10,485,750 文字になります。

比較は、もともとは再帰的ではありません。`Comparable.compareTo` と `Comparator.compare` は、要素のクラスが実装するとおりに動きます。要素を順序づけるコレクションは、構築の際にそれらを呼び出します。要素から再構築される `java.util.PriorityQueue` は、要素を比較してヒープの順序を復元します。一方、`java.util.TreeMap` と `TreeSet` は、すでに整列済みの要素から再構築されるので、比較せずに木を作ります。

## メモリ割り当て

配列はひとまとまりで割り当てられ、長さは割り当て時に決まります。そのため、長さを読んでからその長さの配列を割り当てるコードは、内容が届く前にメモリを確保します。文字列も配列に支えられています。

割り当てがヒープ（`-Xmx`）に収まらないと、JVM は割り当てを行ったスレッドで `java.lang.OutOfMemoryError` を投げます。これは `Exception` ではなく `Error` ですが、捕捉でき、大きなオブジェクトが到達不能になれば JVM は通常どおり動き続けます。

## 再帰とスタックの深さ

各スレッドは固定の大きさのスタックを持ちます（`-Xss`、または `Thread` のコンストラクタに渡した大きさ）。単純な再帰は1段あたり1つ以上のフレームを使い、スタックが尽きると、JVM はそのスレッドで `java.lang.StackOverflowError` を投げます。`OutOfMemoryError` と同じく、これも捕捉でき、スレッドは動き続けられます。

再帰がどこまで深くなれるかは、スタックの大きさとフレームの大きさによって決まり、フレームの大きさはインタプリタ実行とコンパイル済みのコードとで異なります。既定の設定の Java 21 と 25 では、3,000 段に入れ子になった `ArrayList` の `hashCode()` は完了し、10,000 段ではスタックが溢れました。`-Xss256k` では 1,000 段で溢れました。浅く幅の広いグラフはこの限界に近づくことがないので、そのような処理がひとりでに失敗することはありません。

## 計算の停止

Java には、スレッドを外から安全に止める方法がありません。取り消しは協調的です。`Thread.interrupt()` はフラグを立てるだけで、スレッドが止まるのは、実行中のコードがそのフラグを確認する（`Thread.interrupted()`、`isInterrupted()`）か、`Object.wait`、`Thread.sleep`、割り込み可能なチャネルでのブロッキング I/O のように `InterruptedException` を投げるメソッドを呼び出した場合だけです。`Future.get` のタイムアウトに続く `Future.cancel(true)` も、割り込みでしかありません。コレクションの `hashCode()` のように、ブロックせずに計算し、フラグを確認しないコードは走り続けます。

`Thread.stop()` は、スレッドに `ThreadDeath` を投げ込んで強制的に止めるものでした。更新の途中でロックを解放してオブジェクトを不整合な状態に残すため、Java 1.2 から非推奨です。ハッシュコードを計算中のスレッドを、Java 8、11、17 では止めましたが、Java 21 と 25 では `UnsupportedOperationException` を投げました。

計算の時間に確実に上限をかける方法は、別のプロセスで実行し、そのプロセスを終了させることです。

## コレクション

`java.util.HashSet` と `LinkedHashSet` は、要素をキーとする `HashMap` または `LinkedHashMap` に支えられています。`HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` は、キーのハッシュコードで選ばれるバケットの配列にエントリを格納します。要素やキーを追加するとその `hashCode()` が呼ばれるので、`k` 個の要素からこのようなコレクションを作ると、各要素が1回ずつハッシュされ、それを通じて各要素が含むすべてのものがたどられます。

`ArrayList`、`Vector`、`CopyOnWriteArrayList` は要素を配列に、`LinkedList` は連結されたノードに格納します。リストに要素を追加しても、要素のメソッドは呼ばれません。

## シリアライザ

- [`jdk`](jdk.ja.md)：`java.io.ObjectInputStream`、JDK に組み込まれたシリアライズです。

## 参考文献

- `java.lang.Object.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Object.html#hashCode()>
- `java.util.Set.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
- `java.util.List.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html#hashCode()>
- `java.util.Map.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Map.html#hashCode()>
- `java.lang.Thread.stop()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Thread.html#stop()>
- *Java Thread Primitive Deprecation*: <https://docs.oracle.com/en/java/javase/21/core/java-thread-primitive-deprecation.html>
- `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
- `java.util.AbstractCollection` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractCollection.java>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
- `java.util.PriorityQueue` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/PriorityQueue.java>
- `java.util.TreeMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/TreeMap.java>
