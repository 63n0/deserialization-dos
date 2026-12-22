---
title: Java における SerialDOS
linkTitle: Java
source-commit: ae0a9e68a2b0
---

このページでは、Java での SerialDOS のうち、処理系だけで決まる部分を扱います。ノードになるクラス、グラフの組み立て方、循環、シリアライザに依存しない対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ固有の対策は、各シリアライザのページで扱います。

- [`jdk`](jdk.ja.md) (`java/jdk/serialdos`)

## 実現方法

Java では、標準ライブラリのコレクションだけで [SerialDOS](../README.ja.md#仕組み) のグラフを作れます。Coekaerts が公開したペイロード[[1]](#参考文献)では、全てのコレクションが `java.util.HashSet` で、幅は 2 です。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**：共有参照を保持するシリアライザは、各コレクションを一度だけ書き込む。どう参照し直すかは、各シリアライザのページで説明する
- **child-recursive なメソッド**：ノードのクラスの `hashCode()`。`Set` と `List` の契約は、ハッシュ値を要素から定義している[[6]](#参考文献)[[7]](#参考文献)。`java.util` の実装は、呼び出しのたびに要素をたどって計算する[[3]](#参考文献)
- **トランポリン**：要素やキーをハッシュテーブルへ入れて再構築され、そのため要素の `hashCode()` を呼ぶコレクション。どのコレクションがそうなるかは、シリアライザによる

### ノード

呼び出しのたびに要素からハッシュ値を計算するコレクションなら、どれでもノードになります ([ハッシュと等価性](../../../runtimes/java/README.ja.md#ハッシュと等価性)を参照)。`HashSet`、`ArrayList`、`LinkedList` など `java.util` の Set と List のほか、同じ契約に従うほかのライブラリのコレクションも含まれます。これらのクラスは、どのシリアライザで再構築されてもノードになります。

### グラフの組み立て

グラフは、コレクションの公開メソッドで組み立てられます。次の断片は、[仕組み](../README.ja.md#仕組み)のグラフを `HashSet` で、幅 `width`、深さ `depth` で組み立てます。`root` の書き出しはシリアライザに任せます。

```java
Set<Object> root = new HashSet<>();
List<Set<Object>> parents = List.of(root);
for (int level = 0; level < depth; level++) {
    List<Set<Object>> nodes = new ArrayList<>();
    for (int i = 0; i < width; i++) {
        Set<Object> node = new HashSet<>();
        if (i > 0) node.add("marker" + i);  // unequal to its siblings
        nodes.add(node);
    }
    for (Set<Object> parent : parents) parent.addAll(nodes);
    parents = nodes;
}
```

グラフはルートから下へ組み立てます。この順序なら、組み立ての途中で指数的なハッシュ値を計算せずに済みます。各 Set は、`marker` しか持たないうちに親へ加わり、その下の段は後から加わります。そのため、親は古いハッシュ値で選んだバケットに子を置いたままになりますが、逆直列化の結果には影響しません。直列化されたコレクションはバケットではなく要素を記録し、トランポリンが全ての要素をハッシュし直すからです。

`marker` が必要なのは、ハッシュに基づくコレクションの直下だけです。このようなコレクションは等しい要素を1つしか保持せず、同じ段の Set は組み立ての途中では等しいからです。Coekaerts のペイロードも、同じ理由で新しい2つの Set の一方に文字列 `"foo"` を加えています[[1]](#参考文献)。List の下では `marker` は不要です。

### 循環による増幅

*Turtles all the way down* [[2]](#参考文献)の[循環](../README.ja.md#循環による増幅)では、ルートとグラフの間にコレクション `self` を1つ加えます。`self` は、ルートの代わりにグラフの最初の段を保持し、最後に自分自身を保持します。

![参照のスロットとして描いたコレクション s。SerialDOS のグラフの最初の段を参照した後、自分自身を参照する](../cycle.svg)

次の断片は、`self` に `ArrayList` を使ってこれを組み立てます。

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);                                    // while self is still empty
List<Collection<Object>> parents = List.of(self);  // self holds the first level
for (int level = 0; level < depth; level++) {
    List<Collection<Object>> nodes = new ArrayList<>();
    for (int i = 0; i < width; i++) {
        Set<Object> node = new HashSet<>();
        if (i > 0) node.add("marker" + i);
        nodes.add(node);
    }
    for (Collection<Object> parent : parents) parent.addAll(nodes);
    parents = nodes;
}
self.add(self);                                    // finally itself
```

ルートを再構築すると `self` がハッシュされ、そこから始まる再帰の各段がグラフ全体をハッシュします。計算は最後に `java.lang.StackOverflowError` で終わります ([再帰とスタックの深さ](../../../runtimes/java/README.ja.md#再帰とスタックの深さ)を参照)。

`self` は、自分自身より先にグラフをたどる必要があります。List と `LinkedHashSet` は挿入の順序でたどるので、`self` を最後に加えれば十分です。ハッシュに基づく `self` は、受け取った要素をハッシュします。そのため、下の Set がまだほとんど空のうち、つまり最初の段の直後に自分自身を受け取る必要があります。`HashSet` では、順序がハッシュ値によって決まるので、循環が処理を増幅するかどうかは幅と深さによります。測定結果は各シリアライザのページにあります。

## 対策

Java では、別のプロセスか、ハッシュ値を計算するメソッドに差し込んだ確認で時間を制限すれば、処理を止められます。アプリケーション独自のクラスでは、child-recursive なメソッドを避けることも、同一性で比較するハッシュテーブルを使うこともできます。ただし、標準のコレクションにはどちらも適用できません。ほかの対策はシリアライザによります。

### child-recursive なメソッドを避ける

アプリケーション独自のクラスは、保持するオブジェクトへハッシュ値の計算が再帰しなければ、ノードになりません。例えば、コレクションを保持するフィールドを `hashCode()` から外します。そうしたオブジェクトでは、何を含んでいても再帰が止まります。

標準のコレクションは、このように変えられません。`Set` と `List` の契約はハッシュ値を要素から定義しており[[6]](#参考文献)[[7]](#参考文献)、`java.util` の実装は呼び出しのたびにキャッシュせず計算し直します[[3]](#参考文献)。そのため、この対策で守れるのは、シリアライザが標準のコレクションもノードとして拒否する場合だけです。

### 同一性で比較するハッシュテーブルを使う

`IdentityHashMap` はキーを同一性で比較し、再構築の際にキーのメソッドを呼びません。そのため、アプリケーション独自のクラスが持つ `IdentityHashMap` 型のフィールドは、トランポリンになりません。

この対策は、既存のコレクションを変えません。`java.util` のハッシュに基づくコレクションはキーを等価性で比較し、シリアライザがそれらをどう再構築するかは、アプリケーションからは変えられません。また、`IdentityHashMap` は意味の異なる別のクラスです[[4]](#参考文献)。そのため、既存の型の `HashSet` や `HashMap` を置き換えられず、シリアライザが拒否しない限り、標準のコレクションはトランポリンのままです。

### 時間を制限する

別のプロセスで時間を制限すれば、どの Java のバージョンでも処理は止まります。ハッシュ値を計算するメソッドに確認を差し込めば、プロセス内でも止まります。一方、逆直列化しているスレッドに割り込むだけのタイムアウトでは、どのバージョンでも処理は止まりません。強制的に止める `Thread.stop()` も、Java 20 以降は常に例外を投げます。以下の測定では [`java/jdk/serialdos`](jdk.ja.md) のペイロードを Java 21 で逆直列化しましたが、結果は処理系だけで決まります。

**協調的な取り消し**が、実行中のスレッドを止める Java の方法です ([計算の停止](../../../runtimes/java/README.ja.md#計算の停止)を参照)。しかし、`AbstractSet.hashCode()` は割り込みを確認しません。次の断片は、タイムアウトの後で `cancel(true)` によりワーカに割り込みます[[8]](#参考文献)。

```java
ExecutorService pool = Executors.newSingleThreadExecutor();
Future<Object> result = pool.submit(() -> new ObjectInputStream(in).readObject());
try {
    result.get(2, TimeUnit.SECONDS);
} catch (TimeoutException e) {
    result.cancel(true);  // interrupts the worker
}
```

Coekaerts のペイロードを深さ 40 にしたもので検証したところ、`cancel(true)` は `true` を返しました。しかしワーカは実行可能な状態のままで、その後の5秒間に 4.9 秒の CPU 時間を使いました。

**強制終了**の `Thread.stop()` は、Java 19 まではそのようなスレッドも止めます。Java 8、11、17 で検証したところ、実際に止まりました。Java 20 以降は、常に `UnsupportedOperationException` を投げます ([計算の停止](../../../runtimes/java/README.ja.md#計算の停止)を参照)。

**別のプロセス**で逆直列化し、時間の上限を超えたら強制終了すれば、どの Java のバージョンでも処理は止まります。その代わり、プロセスの起動かワーカプロセスのプールが必要です。逆直列化したオブジェクトは、別の形でアプリケーションへ渡す必要があります。

**確認の差し込み**は、*SecureObjectInputStream*[[2]](#参考文献) のように割り込みの確認をメソッドに差し込み、プロセス内でもタイムアウトを効かせる方法です。ただし、止まるのは確認を差し込んだメソッドだけです。仕組みは次のとおりです。

1. 逆直列化は、専用のスレッドファクトリが作るワーカスレッドで実行する
2. タイムアウトすると、ワーカに割り込む
3. 標準ライブラリに織り込んだ AspectJ のアスペクトが (織り込みとは、アスペクトの処理を既存のクラスへ差し込むこと)、`java.util` の全ての `hashCode()` の冒頭で確認する。現在のスレッドがワーカで、割り込まれていれば、非チェック例外を投げる

この方法を再現しました ([`examples/java/aspectj-timeout`](../../../../examples/java/aspectj-timeout/README.md))。アスペクト `before(): execution(int java.util.*.hashCode())` を、AspectJ 1.9.27[[5]](#参考文献) で `java.util` のクラスに織り込みました。織り込んだクラスは `--patch-module java.base=...` で読み込みました。ワーカは、ファクトリが設定したスレッド名で識別しました。2秒後に割り込んだ逆直列化の結果は、次のとおりです。

- Coekaerts のペイロードを深さ 40 にしたもので、織り込みなしの場合、ワーカは割り込み後の3秒間に 2,957 ミリ秒の CPU を使った
- 織り込みありの場合、同じ期間の使用は 0 ミリ秒であった。次の `hashCode()` が例外を投げ、逆直列化が終わった
- 織り込みありでも、ファクトリが作っていないスレッドでは 2,938 ミリ秒であった。確認がワーカ以外のスレッドを対象外にするので、アプリケーションのほかのコードには影響しない
- 織り込みありで深さ 60 のペイロードの場合、`ArrayList` のノードは止まった (0 ミリ秒)。一方、`CopyOnWriteArrayList` のノードは止まらなかった (2,972 ミリ秒)。このクラスは `java.util.concurrent` にあり、ポイントカット `java.util.*` に一致しないからである

最後の例が、この対策の主な制約です。止まるのは、ポイントカットが指定する child-recursive なメソッドだけです。攻撃者は、クラスパス上のサードパーティライブラリのクラスも含め、その外にあるノードのクラスを選びます。そのため、ポイントカットは、シリアライザが受け付ける内容に基づくハッシュ値を持つ全てのクラスを覆う必要があります。また、この対策は `java.base` のバイトコードを書き換えます。Java 9 以降では `--patch-module` (又は改変した実行時イメージ) が必要で、JDK を更新するたびにやり直しが必要です。この再現でのオーバーヘッドは実行ごとのばらつきの範囲内で、深さ 22 のペイロードの逆直列化は、織り込みありで 171〜233 ミリ秒、なしで 177〜208 ミリ秒でした。一方、論文は DaCapo ベンチマークで最大 37% を測定しています[[2]](#参考文献)。

### シリアライザによる対策

手法の対策のうち5つはシリアライザに関わるので、各シリアライザのページで検討します。

**[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)** ことは、ペイロードの形に左右されない唯一の対策です：[`jdk`](jdk.ja.md#信頼できないデータを逆直列化しない)

**[共有参照を拒否する](../README.ja.md#共有参照を拒否する)** ことができるかは、共有参照を保持しないようシリアライザを設定できるかによります：[`jdk`](jdk.ja.md#jdk-では使えない対策)

**[経路の数を数える](../README.ja.md#経路の数を数える)** には、コレクションを再構築する前にグラフ全体を見られる仕組みが必要です：[`jdk`](jdk.ja.md#jdk-では使えない対策)

**[クラスを制限する](../README.ja.md#クラスを制限する)** ことは、シリアライザの型の検証によります：[`jdk`](jdk.ja.md#クラスを制限する)

**[グラフの大きさを制限する](../README.ja.md#グラフの大きさを制限する)** ことは、シリアライザの複雑さの制限によります：[`jdk`](jdk.ja.md#グラフの大きさを制限する)

## 参考文献

1. Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
2. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
3. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
4. `java.util.IdentityHashMap` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/IdentityHashMap.html>
5. AspectJ: <https://eclipse.dev/aspectj/>
6. `java.util.Set.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
7. `java.util.List.hashCode()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html#hashCode()>
8. `java.util.concurrent.Future.cancel(boolean)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/Future.html#cancel(boolean)>
