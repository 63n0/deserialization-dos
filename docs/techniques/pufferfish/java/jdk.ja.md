---
title: Java の jdk における Pufferfish
linkTitle: jdk
source-commit: 50a34d9
---

識別子：`java/jdk/pufferfish`

`jdk` は、Java に組み込まれたシリアライザ (`java.io.ObjectInputStream`) です。ここでは `jdk` で Pufferfish を実現します。ノードになるクラスとグラフの組み立て方は処理系だけで決まるので、[Java における Pufferfish](README.ja.md) で説明しています。

## 実現方法

`jdk` では、[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフを `java.io.ObjectOutputStream` で書き出したものがペイロードです。ノードは `toString()` が child-recursive なコレクションです。ルートオブジェクトは、`ObjectInputStream` が再構築する間にノードの `toString()` に達するトランポリンです。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**：[`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は各コレクションを一度だけ書き、以降は後方参照で指す
- **resource-monotonic な child-recursive なメソッド**：[ノード](README.ja.md#ノード)のクラスの `toString()`
- **トランポリン**：`ObjectInputStream` がオブジェクトの再構築中に呼び出し、直接又は等価性のテストを通じてノードの `toString()` に達するメソッド

### トランポリン

ペイロードがトップのノードの `toString()` に達する経路は、クラスの連鎖です。1つのクラスがノードの `toString()` に達します。このクラスが単独で達しない場合は、2つのオブジェクトを比較するもう1つのクラスが呼びます。`BadAttributeValueExpException` は自身の `readObject` からノードの `toString()` に直接達します。ほかのクラスは、比較するクラスが起こす等価性のテストを通じて達します。どのクラスを組み合わせるかで、[SerialDOS](../../serialdos/README.ja.md) のハッシュ計算が先に走るかどうかが決まります ([トランポリンの選び方](../README.ja.md#トランポリンの選び方)を参照)。`JComponent` と `BadAttributeValueExpException` はノードをハッシュしません。衝突する2つの Map はノードをハッシュし、`UIDefaults$TextAndMnemonicHashMap` の検索もハッシュします。[dsdos](../../../../tools/java/README.md) はクラスの連鎖を組み立てます。コマンドは[再現](#再現)にあります。これらのクラスは GadgetBuilder の toString トランポリンと等価性トランポリンのカタログに従います[[5]](#参考文献)。

次のクラスがノードの `toString()` に達します。3つは別のオブジェクトと比較し、`BadAttributeValueExpException` は直接文字列化します。

**`BadAttributeValueExpException`** はノードを直接文字列化し、比較するクラスを要しません。`BadAttributeValueExpException` の `readObject` は、文字列でない `val` に対して `val.toString()` を呼びます。セキュリティマネージャが設定されていないときです。`val.toString()` の呼び出しは、等価性のテストもノードのハッシュもなしにトップのノードの `toString()` に達するので、どのノードでも動きます。JDK-8019292 がこの呼び出しを同一性のハッシュ値から作る文字列に置き換えたので、`toString()` に達するのはこの変更より前だけです。検証した Java 8 と 11 では達し、`val` が `String` として宣言される Java 17 以降では達しません[[6]](#参考文献)。[dsdos](../../../../tools/java/README.md) は、処理系が `val` をまだ `Object` として宣言する場合にだけこのペイロードを作ります。宣言しない場合は、使用法のエラーを報告します。

**`XString`** (`com.sun.org.apache.xpath.internal.objects.XString`) は `java.xml` モジュールのクラスです。`XString.equals(Object)` は `str().equals(obj.toString())` を返すので、相手の `toString()` を呼びます[[3]](#参考文献)。

**`XStringForFSB`** は、同じパッケージの `XString` のサブクラスで、`equals()` を継承します[[3]](#参考文献)。文字列を取るコンストラクタがないので、[dsdos](../../../../tools/java/README.md) はコンストラクタなしで割り当て、文字列のキャッシュフィールドを直接設定します。

**`UIDefaults$TextAndMnemonicHashMap`** は Map です。保持しないキーに対して、`get(Object)` が `key.toString()` を呼びます[[7]](#参考文献)。ペイロードはトップのノードを素の `HashMap` のキーにします。この `HashMap` を `UIDefaults$TextAndMnemonicHashMap` と比較するので、検索がノードの `toString()` に達します。検索はノードをハッシュするので、`ArrayDeque` ノードは衝突する2つの Map と同じく SerialDOS を回避します。

2つのオブジェクトを比較するクラスは、逆直列化の途中で、対を `equals()` で比較して前のクラスのいずれかを呼びます。比較するクラスは `BadAttributeValueExpException` を除く各クラスに必要です。

**`JComponent`** は、クライアントプロパティを `javax.swing.ArrayTable` に保持します。`JComponent` の `writeObject` と `readObject` は各キーと値の対をテーブルへ入れます。`ArrayTable` は保持するキーが8個未満の間、新しいキーを既にあるキーと `equals()` だけで比較し、ハッシュしません[[4]](#参考文献)。`JPanel` は、2つのクライアントプロパティを逆直列化の途中で `equals()` で比較します。テーブルは比較のときにハッシュ値を計算しません。どのノードでも動きます。ただし `UIDefaults$TextAndMnemonicHashMap` は、自身の検索でノードをハッシュします。

**`HashMap`、`Hashtable`、`ConcurrentHashMap`** は、ハッシュ値が衝突する2つの内側の `HashMap` を保持します。外側の Map を再構築するとき、`ObjectInputStream` は内側の2つの Map を `AbstractMap.equals` で比較します。比較の前に、両方をハッシュします。内側の Map のハッシュ値はトップのノードのハッシュ値を含むので、`hashCode()` が child-recursive なノードは SerialDOS を先に走らせます。`hashCode()` が `Object` の同一性のハッシュ値である `ArrayDeque` ノードでは、ハッシュが1つの値を返すだけで済み、文字列化だけに処理量が集中します。

### ペイロードの書き出し

[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフは、`new ObjectOutputStream(out).writeObject(root)` で書き出します。`root` は連鎖の先頭です。`JComponent` が比較を起こす場合は、パネル自体の直列化がグラフを文字列化しないように書き出します。`ArrayTable.writeArrayTable` は各値を `get()` で引き、これが同じ `equals()` を呼びます。そこで、ジェネレータはトップのノードの位置にプレースホルダを書き、`ObjectOutputStream.replaceObject` でトップのノードに置き換えます。書き出されたストリームはグラフ全体を保持し、書き出しだけが文字列化を避けます。

## 再現

[dsdos](../../../../tools/java/README.md) はペイロードを生成し、子プロセスでテストします。次のコマンドは、緩い既定の連鎖、幅の広いグラフ、SerialDOS を回避する `ArrayDeque` ノードのハッシュに基づくトリガを試します。さらに `xstringforfsb` と `uidefaults` のガジェットも試します。

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

パラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) に記述しています。`node`、`trampoline`、`width`、`depth`、`marker` がグラフの各部を選びます。`./dsdos java describe java/jdk/pufferfish` が連鎖の文法を表示します。`tostring:badattribute` の連鎖は `JDK_VERSION=8` 又は `11` でビルドしたイメージが要り、より新しいバージョンでは使用法のエラーになります。ほかの JDK のバージョンは、別の `JDK_VERSION` でイメージをビルドすればテストできます。

## 影響

ペイロードの逆直列化は、幅 $w$、深さ $n$ に対して $w^n$ で増える文字列を作り、全体をまとめてヒープ上に保持します。スレッドは、文字列を作る間 CPU コアを使い切ります。文字列が空きヒープを超えると、逆直列化は `java.lang.OutOfMemoryError` で終わります。幅 2 では、結果は約 $8 \cdot 2^n$ 文字です。Java 21 で検証したところ、深さ 20 の `ArrayDeque` グラフの文字列は 8,388,601 文字でした。

### 観測結果

結果は全て、OpenJDK 21.0.13 (Temurin) で `test` を実行したものです。CPU 1個 (Intel Xeon @ 2.30 GHz) とメモリ 2 GiB に制限したコンテナで、`test` の既定のヒープ上限 512 MiB を使いました。時間は `readObject` の前後で測ります。「ピークメモリ」は逆直列化するプロセスのピークの実メモリです。

既定の連鎖、`XString` に達する `JComponent`、幅 2 の `ArrayDeque` ノード：

| 深さ | ペイロード (バイト) | 結果 | 時間 (ms) | ピークメモリ (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | 完了 | 281 | 176 |
| 22 | 3,832 | 完了 | 709 | 392 |
| 24 | 3,912 | 完了 | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

1段下がるごとに結果が2倍になるので、割り当てが失敗するまでヒープも2倍ずつ増えます。深さ 24 はピーク 570 MiB で完了し、深さ 26 はヒープを使い切りました。512 MiB の上限はヒープ (`-Xmx`) に対するもので、実メモリではありません。深さ 24 の実メモリのピークは 570 MiB で 512 MiB を超えるため、プロセス全体のメモリを 512 MiB に制限すると深さ 24 で終了します。ペイロードは1段当たり約 80 B 増えます。

比較する各クラスが `XString` に達する、幅 2 の `ArrayDeque` ノード、深さ 28 (いずれもヒープ 512 MiB)：

| 比較するクラス | 結果 | 時間 (ms) |
|---|---|---:|
| `JComponent` | `OutOfMemoryError` | 5,240 |
| `HashMap` | `OutOfMemoryError` | 4,842 |
| `Hashtable` | `OutOfMemoryError` | 4,465 |
| `ConcurrentHashMap` | `OutOfMemoryError` | 4,867 |

`JComponent` が起こす比較で `toString()` に達する3つのクラス、同じグラフ：

| クラス | 結果 | 時間 (ms) |
|---|---|---:|
| `XString` | `OutOfMemoryError` | 5,240 |
| `XStringForFSB` | `OutOfMemoryError` | 3,999 |
| `UIDefaults$TextAndMnemonicHashMap` | `OutOfMemoryError` | 3,955 |

`hashCode()` が child-recursive なノードでは、衝突する2つの Map は [SerialDOS](../../serialdos/java/jdk.ja.md) を先に走らせます。`HashSet` ノードと `HashMap` の組み合わせでは、深さ 30 がハッシュで時間を費やし、85 s 後に `OutOfMemoryError` へ達しました。深さ 34 では、120 s たってもハッシュが終わりませんでした。`ArrayDeque` ノードでは、同じ `HashMap` が、深さ 30 で 4.8 s 後に `OutOfMemoryError` へ達しました。トップのノードのハッシュ値が同一性のハッシュ値1つだからです。`JComponent` はハッシュ値を計算しないので、`HashSet` ノードもグラフを文字列化した後にヒープを使い切ります。

Java 8u462、11.0.28、17.0.16、25.0.1 でも、`ArrayDeque` ノードは深さ 28 で `OutOfMemoryError` に終わりました。`JComponent` と `ConcurrentHashMap` の両方で確認しました。Java 8・11・17 は 2.1～2.4 s、Java 25 は 4.6～4.7 s でした。

`BadAttributeValueExpException` は `toString()` に直接達するので、どのノードでもヒープを使い切ります。深さ 28 の `ArrayDeque` グラフは、Java 8 で 2.4 s、Java 11 で 2.7 s で `OutOfMemoryError` に達しました。`BadAttributeValueExpException.val` が `String` である Java 17 以降では、[dsdos](../../../../tools/java/README.md) はこの連鎖に使用法のエラーを報告します。

## 対策

`jdk` では、2つの対策があらゆるペイロードに対してメモリを抑えます。割り当てを失敗させるヒープの上限と、時間も抑えてアプリケーションのヒープを隔離する別プロセスです。クラスの許可リストとフィルタのグラフの制限は、通過するペイロードを狭めます。残りの対策は、文字列化に当てはめた [SerialDOS](../../serialdos/java/jdk.ja.md#対策) の対策です。

### 信頼できないデータを逆直列化しない

信頼できない入力に `ObjectInputStream` を使わないことは、別プロセス以外でペイロードの形によらない唯一の対策です。ほかの対策は、いずれも一部のペイロードを通します。

### メモリを制限する

ヒープの上限 (`-Xmx`) は、結果が空きヒープを超えると文字列化を `OutOfMemoryError` で失敗させます。途中までの結果が回収可能になるので、JVM は続きます ([メモリを制限する](README.ja.md#メモリを制限する)を参照)。測定では、512 MiB のヒープで全てのペイロードが `OutOfMemoryError` になりました。ただし、運んだリクエストは失敗しました。失敗が逆直列化するスレッドだけにとどまらないので、アプリケーションを隔離するのは独立したヒープを持つ別プロセスです。

### 別プロセスで時間とメモリを制限する

時間とメモリの上限に達すると終了する別プロセスで逆直列化すれば、あらゆるペイロードの両方の資源を抑えます。どの Java のバージョンでも、フィルタが受け付けるクラスによらず働きます。これは [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) が記述する対策に、メモリの上限を加えたものです。`dsdos test` がこれを行います。独自の `-Xmx` と実時間のタイムアウトを持つ子 JVM で逆直列化するので、上のペイロードはツールのメモリを取る代わりに `OutOfMemoryError` で失敗します。

### クラスを制限する

[`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証) によるクラスの許可リストが、ノードとトランポリンの対を1つも許可しない場合、ペイロードを拒否します。[SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) と同じ条件です。Pufferfish のトランポリンは、上に挙げたいずれかの連鎖のクラスです。

- `BadAttributeValueExpException` だけ
- 文字列化するクラスと、比較するクラスの組み合わせ

文字列化するクラスは `XString`、`XStringForFSB` (`XString` のサブクラス)、又は `UIDefaults$TextAndMnemonicHashMap` です。比較するクラスは `JComponent` (`ArrayTable` 経由) 又はハッシュに基づく Map です。1つの連鎖と、内容に基づく `toString()` を持つノードを許可するリストは、ペイロードを許可します。`XString` を許可しないなど、1つの連鎖を塞いでも手法は防げません。別のクラスを通じた `toString()` への連鎖が代わりになるからです。別のクラスは、アプリケーションやクラスパス上のライブラリにあります。SerialDOS と同じく、許可リストが手法を防ぐのは次の場合だけです。内容から文字列化が定義されるノードや、文字列化に達するトランポリンを1つも許可しない場合です。

### グラフの大きさを制限する

フィルタは `maxdepth`、`maxrefs`、`maxbytes` を制限します ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。Pufferfish に対しては、深さと参照数で結果を抑えます。結果をヒープ内に収める上限は [SerialDOS](../../serialdos/java/jdk.ja.md#グラフの大きさを制限する) より低くなります。CPU を占有し続ける深さより浅い深さでヒープが埋まるからです。測定では深さ 20 台で既に 512 MiB のヒープを使い切ったので、メモリを抑えるほど低い `maxdepth` は、約 20 段より深く入れ子になったストリームを拒みます。サイズの上限 (`maxbytes`) は効きません。約 4 KB のペイロードが、512 MiB のヒープを使い切る文字列を作るからです。

### 時間を制限する

逆直列化するスレッドを中断するだけの時間の上限は、メモリを抑えません。上限が発火する前に結果がヒープを埋めうるうえ、そもそもスレッドを外から停止できません ([Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する)を参照)。時間とメモリの両方を抑えるのは別プロセスだけです。

### jdk では使えない対策

手法の2つの対策は `jdk` では使えません。理由は [SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) で挙げたとおりです。

**[共有参照を拒否する](../README.ja.md#serialdos-と共有する対策)**ことはフィルタではできません。`ObjectInputStream` は常に共有参照を保持します。

**[経路の数を数える](../README.ja.md#serialdos-と共有する対策)**こともできません。フィルタは一度に1つのオブジェクトを受け取り、グラフ全体を受け取らないからです。

### 処理系による対策

2つの対策は `jdk` ではなく処理系のクラスに関わり、[Java における Pufferfish](README.ja.md#対策) で扱います。

**[child-recursive なメソッドを避ける](README.ja.md#child-recursive-なメソッドを避ける)**ことは、保持するコレクションを `toString()` から外して、アプリケーション自身のクラスがノードになるのを止めます。標準のコレクションには当てはめられません。

**[メモリを制限する](README.ja.md#メモリを制限する)**ことと別プロセスは処理系に関わり、前の項でまとめています。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
