---
title: Java の jdk における SerialDOS
linkTitle: jdk
source-commit: ae0a9e68a2b0
---

識別子：`java/jdk/serialdos`

このページでは、Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で SerialDOS を実現します。ノードになるクラス、グラフの組み立て方、循環は処理系だけで決まるので、[Java における SerialDOS](README.ja.md) で説明しています。

## 実現方法

`jdk` では、[Java における SerialDOS](README.ja.md#グラフの組み立て) のグラフを `java.io.ObjectOutputStream` で書き出したものがペイロードです。クラスパス上のほかのものは必要ありません。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**：[`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は各コレクションを一度だけ書き込み、以降は後方参照で指す。そのため、幅 2 のペイロードは1段当たり 56 バイトしか増えない
- **child-recursive なメソッド**：[ノード](README.ja.md#ノード)のクラスの `hashCode()`
- **トランポリン**：ハッシュに基づくコレクションの `readObject` メソッド。各要素やキーをハッシュテーブルへ入れるので、その `hashCode()` を呼び出す[[5]](#参考文献)

### トランポリン

`jdk` では、`ObjectInputStream` がオブジェクトを再構築する際に呼ぶメソッドがトランポリンになります。クラスが private な `readObject` メソッドを持てば、`ObjectInputStream.readObject` はそれを呼び出します ([状態を読むメソッド](../../../runtimes/java/jdk.ja.md#状態を読むメソッド)を参照)。標準ライブラリのハッシュに基づくコレクションは、このメソッドで要素やキーをハッシュテーブルへ入れ直します。そのため、`ObjectInputStream.readObject` から各ノードの `hashCode()` まで呼び出しがつながります。

Coekaerts のペイロード[[1]](#参考文献)を逆直列化している最中のスレッドダンプは、次の呼び出し経路を示します。`AbstractSet.hashCode` が段ごとに1回ずつ繰り返されます。

```
java.util.AbstractSet.hashCode(AbstractSet.java:124)
...
java.util.AbstractSet.hashCode(AbstractSet.java:124)
java.util.HashMap.hash(HashMap.java:338)
java.util.HashMap.put(HashMap.java:618)
java.util.HashSet.readObject(HashSet.java:354)
...
java.io.ObjectInputStream.readObject(...)
```

トランポリンになるのは、`HashSet`、`LinkedHashSet`、`HashMap`、`LinkedHashMap`、`Hashtable`、`Properties`、`ConcurrentHashMap` です。Java 9 以降では、`ImmutableCollections$SetN` と `ImmutableCollections$MapN` もトランポリンです。これらは `java.util.CollSer` として書き込まれ、その `readResolve` が要素から新たに作り直します。Map の場合、ノードはそのキーです。これらをフィールドに持つクラスもトランポリンになります。`ObjectInputStream` は、そのクラスを読む途中でフィールドを再構築し、フィールドの `readObject` を実行するからです。逆直列化の際にどのコレクションがハッシュ、比較、等価性の判定をするかは、[`jdk` のページ](../../../runtimes/java/jdk.ja.md#コレクション)にまとめています。

Java 8、11、17、21、25 で検証したところ、[観測結果](#観測結果)の6つのノードのクラスと6つのトランポリンは、どの組み合わせでも逆直列化され、再帰しました。クラスの選択が主に効くのは、[クラスの許可リスト](#クラスを制限する)に対してです。処理量も定数倍変わります。ハッシュに基づくノードは再構築の際に自分の要素もハッシュしますが、List のノードはしません。

### ペイロードの書き出し

[Java における SerialDOS](README.ja.md#グラフの組み立て) で組み立てたグラフは、`new ObjectOutputStream(out).writeObject(root)` で書き出します。ストリームはコレクションのバケットを記録せず、`readObject` が全ての要素をハッシュし直すので、グラフを組み立てた順序は結果に影響しません。

*Turtles all the way down* [[2]](#参考文献)の[循環](README.ja.md#循環による増幅)では、コレクションを1つ加えます。そのページで `self` と呼んでいるコレクションで、グラフの最初の段を保持した後、自分自身を保持します。これを加えると、逆直列化は `StackOverflowError` で終わります。ただし、それは再帰の各段がグラフ全体をハッシュした後です。Java 21 で測定したところ、`self` に `ArrayList` を使った幅 3、深さ 10 のグラフに 4.7 秒掛かりました。`self` のない同じグラフは 88 ミリ秒でした ([観測結果](#観測結果)を参照)。

`self` に `HashSet` を使うと、要素をたどる順序がハッシュ値で決まるので、増幅されるかどうかはグラフの形によります。幅 2 のとき、深さ 12 は増幅されずに 27 ミリ秒で `StackOverflowError` になりました。深さ 14 と 16 は増幅されました。

## 再現

dsdos は、ペイロードを生成し、子プロセスでテストします。次のコマンドは、Coekaerts のペイロードを生成し、浅いペイロード、ほかのクラス、幅の広いグラフ、循環をそれぞれテストします。

```bash
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26
./dsdos java test java/jdk/serialdos --param node=linkedlist --param trampoline=hashtable --param width=8 --param depth=9
./dsdos java test java/jdk/serialdos --param node=arraylist --param cycle=self --param width=3 --param depth=10
```

dsdos のパラメータは、[Java 向けの dsdos](../../../../tools/java/README.md#parameters-of-javajdkserialdos) で説明しています。`node`、`trampoline`、`width`、`depth`、`cycle`、`marker` で、[実現方法](#実現方法)で説明したグラフの各部分を選びます。選択肢は `./dsdos java describe java/jdk/serialdos` で一覧できます。ほかの JDK のバージョンは、別の `JDK_VERSION` でイメージをビルドすればテストできます。

## 影響

ペイロードの逆直列化はスレッドを1つ占有し、そのスレッドが CPU コアを1つ使い切ります。CPU 時間は幅 $w$、深さ $n$ に対して $w^n$ で増えますが、ペイロードは深さに比例してしか大きくなりません。[観測結果](#観測結果)の測定で、逆直列化するプロセスの常駐メモリのピークは、どの深さでも 39 MiB から 45 MiB の間でした。ハッシュ計算は、戻った後にメモリを残さないからです。幅 2 では1段ごとに時間が2倍になり、深さ 30 で 46 秒掛かりました。深さ 100 のペイロード (5,643 バイト) は、120 秒以内に終わりませんでした。

### 観測結果

全ての結果は、OpenJDK 21.0.13 (Temurin) 上の `test` で測定しました。コンテナは 1 CPU (Intel Xeon @ 2.30 GHz) とメモリ 1 GiB に制限し、ヒープの上限は 512 MiB です。逆直列化するプロセスの常駐メモリのピークは、どの実行でも 39〜45 MiB でした。時間は `readObject` の前後で測り、JVM の起動は含みません。同じ制限で `test` を実行するには、`./dsdos` に `DSDOS_DOCKER_CPUS=1` と `DSDOS_DOCKER_MEMORY=1g` を設定します。`--memory` は既定の `512m` のままにします。既定の上限の 30 秒より長く掛かる実行には、`--timeout 120` が必要です。参照数は、直列化のフィルタが `maxrefs` のために数える値です。オブジェクトと後方参照数で、クラス記述子への後方参照も含みます。

Coekaerts のペイロードと同じ形 (`HashSet` のノードとトランポリン、幅 2)：

| 深さ | ペイロード (バイト) | 参照数 | 結果 | 時間 (ミリ秒) |
|---:|---:|---:|---|---:|
| 20 | 1,163 | 100 | completed | 134 |
| 22 | 1,275 | 110 | completed | 295 |
| 24 | 1,387 | 120 | completed | 889 |
| 26 | 1,499 | 130 | completed | 3,039 |
| 28 | 1,611 | 140 | completed | 11,761 |
| 30 | 1,723 | 150 | completed | 46,329 |
| 100 | 5,643 | 500 | timeout | > 120,000 |

同じ条件で、Java 8u514、11.0.33、17.0.21、25.0.5 は深さ 26 で 2.7〜3.1 秒掛かりました。

ほかのノードのクラス (`HashSet` のトランポリン、幅 2)：

| ノード | 深さ 24 (ミリ秒) | 深さ 26 (ミリ秒) |
|---|---:|---:|
| `HashSet` | 872 | 3,176 |
| `LinkedHashSet` | 694 | 2,429 |
| `Vector` | 908 | 3,330 |
| `LinkedList` | 250 | 689 |
| `ArrayList` | 189 | 482 |
| `CopyOnWriteArrayList` | 182 | 463 |

`HashSet` のノードでは、ほかのトランポリンもほぼ同じ時間でした。対象は `LinkedHashSet`、`HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` です。深さ 24 で 888〜912 ミリ秒、深さ 26 で 3,090〜3,201 ミリ秒でした。`ArrayList` のノードと `HashMap` のトランポリンでは、深さ 28 で 1,565 ミリ秒、深さ 30 で 6,239 ミリ秒でした。

より大きな幅 (`HashSet` のノードとトランポリン)：

| 幅 | 深さ | ペイロード (バイト) | 参照数 | 結果 | 時間 (ミリ秒) |
|---:|---:|---:|---:|---|---:|
| 4 | 12 | 1,865 | 218 | completed | 473 |
| 4 | 13 | 2,021 | 237 | completed | 1,596 |
| 8 | 8 | 3,581 | 514 | completed | 405 |
| 8 | 9 | 4,057 | 585 | completed | 2,429 |
| 16 | 6 | 8,465 | 1,388 | completed | 379 |
| 16 | 7 | 10,067 | 1,659 | completed | 4,418 |
| 16 | 8 | 11,669 | 1,930 | timeout | > 60,000 |

[循環による増幅](README.ja.md#循環による増幅)の、自分自身を含むコレクションを加えた結果です。トランポリンは `HashSet` です。同じグラフについて、循環の有無を並べています。

| ノード | 幅 | 深さ | 循環 | ペイロード (バイト) | 結果 | 時間 (ミリ秒) |
|---|---:|---:|---|---:|---|---:|
| `ArrayList` | 2 | 16 | none | 848 | completed | 87 |
| `ArrayList` | 2 | 16 | self | 870 | `StackOverflowError` | 6,617 |
| `LinkedHashSet` | 2 | 16 | none | 977 | completed | 41 |
| `LinkedHashSet` | 2 | 16 | self | 1,003 | `StackOverflowError` | 12,526 |
| `HashSet` | 2 | 16 | none | 939 | completed | 88 |
| `HashSet` | 2 | 16 | self | 965 | `StackOverflowError` | 16,753 |
| `ArrayList` | 3 | 10 | none | 950 | completed | 88 |
| `ArrayList` | 3 | 10 | self | 972 | `StackOverflowError` | 4,746 |

幅 3、深さ 10 の増幅は、ほかのバージョンでも同じでした。循環ありでは Java 8、11、17、25 で 4.6〜6.1 秒、循環なしでは 64〜89 ミリ秒です。

## 対策

`jdk` で全てのペイロードに対して効果があるのは2つです。信頼できないデータを逆直列化しないことと、逆直列化の時間を別のプロセスで制限することです。フィルタのクラスの許可リストとグラフの制限は通るペイロードを絞りますが、一部は通します。手法のほかの対策は、`jdk` では適用できないか、アプリケーション独自のクラスにしか効きません。

### 信頼できないデータを逆直列化しない

信頼できない入力に `ObjectInputStream` を使わないことは、ペイロードの形に左右されない唯一の対策です。以下のほかの対策は、どれも何らかのペイロードを通します。

### クラスを制限する

[`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証)[[3]](#参考文献) の許可リストでペイロードを止められるのは、ノードとトランポリンの組み合わせを1つも受け付けない場合だけです。次の3つの許可リストは、どれもペイロードを通します。

```
java.util.HashSet;java.util.Map$Entry;!*
java.util.Hashtable;java.util.LinkedList;java.util.Map$Entry;!*
java.util.HashMap;java.util.ArrayList;java.util.Map$Entry;java.lang.Object;!*
```

1つ目は、Coekaerts のペイロードを通します。2つ目は、`Hashtable` の下の `LinkedList` のノードを通します (深さ 26 で 679 ミリ秒)。3つ目は、`HashMap` の下の `ArrayList` のノードを通します (深さ 26 で 497 ミリ秒)。

許可リストは、コレクションそのものに加えて、各コレクションがフィルタに見せるクラスも受け付ける必要があります。そのクラスはコレクションごとに異なります。攻撃者は、それらも含めて許可リストが受け付ける組み合わせを選びます。

- `ConcurrentHashMap` 以外のハッシュに基づくクラスは、`readObject` の中で `java.util.Map$Entry` の配列を検査させる。フィルタはこの配列を、要素型で照合する
- `ArrayList`、`Vector`、`CopyOnWriteArrayList` では、フィルタが `java.lang.Object` の配列を検査する。`LinkedList` では検査しない
- `ConcurrentHashMap` は、`ConcurrentHashMap$Segment` とその配列、`ReentrantLock` のクラス群をフィルタに見せる。これらは互換性のため、直列化形式に含まれている

これらの配列のクラスを拒否しても、対策にはなりません。`java.util.Map$Entry` や `java.lang.Object` がなければ、上の許可リストはペイロードを拒否します。しかし、`HashSet`、`HashMap`、`ArrayList` を含む正当なストリームも全て拒否します。実質的に、これらのコレクションを受け付けなくなるということです。許可リストが SerialDOS を止めるのは、ハッシュに基づく Set や Map を1つも受け付けない場合か、内容によってハッシュ値が決まるコレクションを1つも受け付けない場合だけです。

### グラフの大きさを制限する

JDK Enhancement Proposal (JEP) 290 のフィルタは、3つの値を制限できます。入れ子の深さ (`maxdepth`)、参照数 (`maxrefs`)、ストリームのサイズ (`maxbytes`) です ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。SerialDOS に対して `maxdepth` と `maxrefs` で処理量を抑えられるのは、両方を組み合わせ、通常のデータが必要とする値より低くした場合だけです。

フィルタから見ると、深さ $n$ のペイロードの入れ子は $n + 1$ 段です。循環があれば1段増えます。`Vector` のノードでは2倍になります。`Vector` は要素の配列をオブジェクトとして書き出すからです。幅 2 では、フィルタが数える参照は1段当たり5個です ([観測結果](#観測結果)を参照)。

どちらか一方の制限だけでは、処理量に上限は掛かりません。測定結果は次のとおりです。

- `maxdepth=10` は Coekaerts のペイロードを拒否した。しかし、幅 16・深さ 9 の 13 KB のペイロードは受け付け、これは 20 秒以内に終わらなかった
- `maxrefs=1000` は Coekaerts のペイロード (深さ 100) を受け付け、これは 20 秒以内に終わらなかった

両方を組み合わせると、処理量は両方に収まる最大のグラフで決まり、そこに循環の増幅が掛かります。測定結果は次のとおりです。

- `maxdepth=10;maxrefs=100` は、幅 8・深さ 9 を 72 ミリ秒以内に拒否した。幅 3・深さ 8 は通り、29 ミリ秒で完了した。同じ形の `ArrayList` のノードに循環を加えると、`StackOverflowError` まで 612 ミリ秒掛かった
- `maxdepth=12;maxrefs=200` は、`ArrayList` のノードの幅 4・深さ 10 を受け付けた。循環なしでは 86 ミリ秒で完了し、循環ありでは 60 秒以内に終わらなかった (1,452 バイト)
- `maxdepth=15;maxrefs=500` は、循環ありの幅 3・深さ 13 を受け付け、これは 60 秒以内に終わらなかった
- `maxdepth=10;maxrefs=10000` は、循環なしでも幅 16・深さ 9 を受け付け、これは 20 秒以内に終わらなかった

コストを1秒未満に抑えたのは、最初の組み合わせだけです。この組み合わせは、10段より深いストリームや、オブジェクトと参照が合わせて100を超えるストリームを全て拒否します。したがって、制限は入力点ごとに、そこが受け取る最大の正当なストリームから決め、循環を加えたペイロードで確かめる必要があります。`StackOverflowError` を捕捉しても処理量は抑えられません。この例外が投げられるのは、処理が済んだ後だからです。

サイズの制限 (`maxbytes`) は、有効な対策になりません。ペイロードが小さいうえ、内側のコレクションはストリームの残りを読んでいる途中でハッシュされます。`maxbytes=1500` を設定しても、Coekaerts のペイロードを深さ 28 にしたものが拒否されるまでに約1秒の計算が行われました。

配列の長さの制限 (`maxarray`) は、SerialDOS に対して効果がありません。コレクションが検査させる配列の長さは要素の数から決まるので、短いままです。

コンテキストに応じたフィルタ (`jdk.serialFilterFactory`、JEP 415 [[4]](#参考文献)) を使うと、入力点ごとの制限を現実的に設定できます。アプリケーションが、ストリームごとに異なる許可リストと制限を適用できるからです。全てのストリームに `maxdepth=10;maxrefs=100` を合成するファクトリは、Java 17、21、25 で幅 8・深さ 9 を拒否し、深さ 8 を受け付けました。Java 11 にはファクトリがありません。このプロパティは警告なしに無視され、同じペイロードは 2,261 ミリ秒で完了しました。Java 8 と 11 で選べるのは、JVM全体のフィルタかストリーム固有のフィルタだけです。

これらの制限が抑えるのは各ストリームの処理量で、ストリームの数ではありません。制限の範囲内に収める攻撃者は、代わりに多数のペイロードを送る必要があります。そのため、制限は[リクエストの頻度の制限](../README.ja.md#リクエストの頻度を制限する)と組み合わせます。

### 時間を制限する

別のプロセスで逆直列化し、時間の上限を超えたら強制終了すれば、どのペイロードでも、処理量はその上限までに抑えられます。どの Java のバージョンでも、フィルタがどのクラスを受け付けていても同じです。クラスの許可リストやグラフの制限を十分に厳しくできない入力点では、この上限が残る歯止めになります。この対策は `jdk` に依存しないので、プロセス内で止める方法と合わせて [Java における SerialDOS](README.ja.md#時間を制限する) で検討します。

この対策には、逆直列化ごとにプロセスの起動かワーカプロセスのプールが必要で、オブジェクトは別の形でアプリケーションへ渡す必要があります。`readObject` を呼ぶスレッドに割り込むだけのタイムアウトでは、どの Java のバージョンでも処理は止まりません。グラフの制限と同じく、この対策が抑えるのは1つのペイロードの処理量で、ペイロードの数ではありません。そのため、[リクエストの頻度の制限](../README.ja.md#リクエストの頻度を制限する)と組み合わせます。

### jdk では使えない対策

手法の対策のうち2つは、`jdk` では適用できません。

**[共有参照を拒否する](../README.ja.md#共有参照を拒否する)** ことは、フィルタではできません。`ObjectInputStream` は共有参照を必ず保持します。フィルタは後方参照ごとに呼ばれますが、クラスの情報はなく、クラス記述子への後方参照と区別できません。Java 21 で検証したところ、オブジェクトを共有しない2つの `HashSet` のストリームでも、このような呼び出しが2回ありました。後方参照を拒否するフィルタは、ほとんど全てのストリームを拒否します。

**[経路の数を数える](../README.ja.md#経路の数を数える)** ことも、フィルタではできません。フィルタの各呼び出しが知るのは、1つのオブジェクトのクラス、配列の長さ、入れ子の深さ、それまでの参照数と読んだバイト数だけです[[3]](#参考文献) ([型の検証](../../../runtimes/java/jdk.ja.md#型の検証)を参照)。経路を数えるにはグラフ全体が必要ですが、グラフ全体がそろうのはハッシュ値を計算し終えた後です。

### 処理系による対策

手法の対策のうち2つは、`jdk` ではなく処理系のクラスに関わるので、[Java における SerialDOS](README.ja.md#対策) で検討します。

**[child-recursive なメソッドを避ける](README.ja.md#child-recursive-なメソッドを避ける)** と、アプリケーション独自のクラスはノードにならなくなります。標準のコレクションには適用できないので、この対策で守れるのは、フィルタが標準のコレクションも拒否する場合だけです。

**[同一性で比較するハッシュテーブルを使う](README.ja.md#同一性で比較するハッシュテーブルを使う)** と、アプリケーション独自のフィールドはトランポリンにならなくなります。`IdentityHashMap` は、逆直列化の際にキーのメソッドを呼ばないからです。ただし、既存の型の `HashSet` や `HashMap` は置き換えられないので、それらはフィルタで拒否する必要があります。

## 参考文献

1. Wouter Coekaerts, *SerialDOS*, 2015: <https://gist.github.com/coekie/a27cc406fc9f3dc7a70d>
2. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
3. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
4. JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
5. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
