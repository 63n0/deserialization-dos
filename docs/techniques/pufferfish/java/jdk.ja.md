---
title: Java の jdk における Pufferfish
linkTitle: jdk
source-commit: 5a7bfb0
---

識別子：`java/jdk/pufferfish`

`jdk` は、Java に組み込まれたシリアライザ (`java.io.ObjectInputStream`) です。ここでは `jdk` で Pufferfish を実現します。ノードになるクラスとグラフの組み立て方は処理系だけで決まるので、[Java における Pufferfish](README.ja.md) で説明しています。

## 実現方法

`jdk` では、[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフを `java.io.ObjectOutputStream` で書き出したものがペイロードです。ノードは `toString()` が child-recursive なコレクションです。また、ルートオブジェクトは、`ObjectInputStream` が再構築する間にノードの `toString()` に達するトランポリンです。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  [`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は各コレクションを一度だけ書き、以降は後方参照で指す
- **resource-monotonic な child-recursive なメソッド**\
  [ノード](README.ja.md#ノード)のクラスの `toString()`
- **トランポリン**\
  `ObjectInputStream` がオブジェクトの再構築中に呼び出し、直接又は等価性のテストを通じてノードの `toString()` に達するメソッド

### トランポリン

現行の Java では、ペイロードは等価性のテストを通じてノードの `toString()` に達します。直接のトランポリンである `BadAttributeValueExpException` がノードを文字列化するのは、Java 11 以前だけです。これに対して、等価性のテストを通じる連鎖は、`ObjectInputStream` に2つのオブジェクトを `equals()` で比較させ、比較の中でノードの `toString()` を呼びます。途中でノードをハッシュすると、`hashCode()` が child-recursive なノードでは [SerialDOS](../../serialdos/README.ja.md) が先に走ります。したがって、比較がノードをハッシュしない場合でも、再構築でハッシュされる `HashSet` ノードは避けます。また、ノードをハッシュする比較には、`hashCode()` が内容をたどらないノードが必要です ([トランポリンの選び方](../README.ja.md#トランポリンの選び方)を参照)。

`readObject` から `toString()` までに呼ばれるクラスの並びを、ここでは *連鎖* と呼びます。連鎖は2つの部分からなります。等価性トランポリンが担うのは `readObject` から `equals()` までで、`equals()` からノードの `toString()` までは別のクラスが担います。前半を担う比較するクラスは、次のとおりです。

- **`JComponent`** (`JPanel`)\
  `ArrayTable` が、パネルの2つのクライアントプロパティを `equals()` で、ハッシュせずに比較する [[4]](#参考文献)
- **`HashMap`、`Hashtable`、`ConcurrentHashMap`**\
  ノードをハッシュした後、衝突する2つの内側の Map を `AbstractMap.equals` で比較する

後半を担う文字列化するクラスは、次のとおりです。

- **`XString`、`XStringForFSB`** (`java.xml`)\
  `equals()` は `str().equals(obj.toString())` を返すので、ハッシュせずにノードの `toString()` を呼ぶ [[3]](#参考文献)
- **`UIDefaults$TextAndMnemonicHashMap`**\
  `get()` は、保持していないキーをハッシュした後に、キーの `toString()` を呼ぶ [[7]](#参考文献)

既定のノードは `ArrayDeque` です。`hashCode()` が `Object` の同一性のハッシュ値なので、ハッシュは1回の呼び出しで済みます。一方、`HashSet` ノードでは Set の再構築が要素をハッシュするので、どの連鎖でも、SerialDOS のハッシュ計算が文字列化より先に走ります。

`BadAttributeValueExpException` は比較するクラスを必要とせず、`SecurityManager` が無効な場合に `readObject` がノードを文字列化します。Java 8 と 11 で検証したところ文字列化しましたが、JDK-8019292 の修正が呼び出しを置き換えた Java 17 以降では文字列化しません[[6]](#参考文献)。

### ペイロードの書き出し

[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフは、`new ObjectOutputStream(out).writeObject(root)` で書き出します。`root` は連鎖の先頭です。ただし、`JPanel` の直列化も比較の `equals()` を呼ぶので、トップのノードを入れたパネルを直列化すると、ペイロードの生成中に文字列化が走ります。そこでジェネレータは、直列化するパネルではなく、書き出すストリームにだけトップのノードを入れます。

## 再現

[dsdos](../../../../tools/java/README.md) はペイロードを生成し、子プロセスでテストします。次のコマンドは、既定の連鎖、幅の広いグラフ、SerialDOS を避ける `ArrayDeque` ノードと `HashMap` の比較を試します。`XStringForFSB` と `UIDefaults$TextAndMnemonicHashMap` のクラスも試します。

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

パラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) に記述しています。`node` はノードのクラス、`trampoline` は逆直列化から `toString()` までのクラスを選びます。`width` と `depth` はグラフの形を、`marker` はマーカを持つコレクションを選びます。`./dsdos java describe java/jdk/pufferfish` が連鎖の文法を表示します。`tostring:badattribute` の連鎖は `JDK_VERSION=8` 又は `11` でビルドしたイメージが要り、より新しいバージョンでは使用法のエラーになります。ほかの JDK のバージョンは、別の `JDK_VERSION` でイメージをビルドすればテストできます。GadgetBuilder のカタログは、ほかのトランポリンと併せて、ここで使うクラスを収録しています[[5]](#参考文献)。

## 影響

逆直列化を行うスレッドは、幅 $w$、深さ $n$ に対して $w^n$ で増える文字列を組み立て、全体をまとめてヒープに置きます。また、スレッドは、文字列を組み立てる間 CPU コアを使い切ります。文字列が空きヒープを超えると、逆直列化の処理は `java.lang.OutOfMemoryError` で終わります。幅 2 では、結果は約 $8 \cdot 2^n$ 文字です。Java 21 で検証したところ、深さ 20 の `ArrayDeque` グラフの文字列は 8,388,601 文字でした。

### 観測結果

結果は全て、OpenJDK 21.0.13 (Temurin) で `test` を実行したものです。CPU 1個 (Intel Xeon @ 2.30 GHz) とメモリ 2 GiB に制限したコンテナで、`test` の既定のヒープ上限 512 MiB を使いました。時間は `readObject` の前後で測ります。「ピークメモリ」は逆直列化するプロセスのピークの実メモリです。

既定の連鎖、`XString` に達する `JComponent`、幅 2 の `ArrayDeque` ノード：

| 深さ | ペイロード (B) | 結果 | 時間 (ms) | ピークメモリ (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | 完了 | 281 | 176 |
| 22 | 3,832 | 完了 | 709 | 392 |
| 24 | 3,912 | 完了 | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

1段下がるごとに結果が2倍になります。ピークメモリは、深さ 20 の 176 MiB から深さ 24 の 570 MiB まで増え、深さ 26 はヒープを使い切りました。512 MiB の上限はヒープ (`-Xmx`) に対するもので、実メモリではありません。深さ 24 の実メモリのピークは 570 MiB です。プロセス全体を 512 MiB に制限すると、深さ 24 に必要な量を下回ります。ペイロードは1段当たり約 40 B 増えます。

比較する各クラスが `XString` に達する、幅 2 の `ArrayDeque` ノード、深さ 28 (いずれもヒープ 512 MiB)：

| 比較するクラス | 結果 | 時間 (ms) |
|---|---|---:|
| `JComponent` | `OutOfMemoryError` | 5,240 |
| `HashMap` | `OutOfMemoryError` | 4,842 |
| `Hashtable` | `OutOfMemoryError` | 4,465 |
| `ConcurrentHashMap` | `OutOfMemoryError` | 4,867 |

`JComponent` が起こす比較や検索で `toString()` を呼ぶ3つのクラス、同じグラフ：

| クラス | 結果 | 時間 (ms) |
|---|---|---:|
| `XString` | `OutOfMemoryError` | 5,240 |
| `XStringForFSB` | `OutOfMemoryError` | 3,999 |
| `UIDefaults$TextAndMnemonicHashMap` | `OutOfMemoryError` | 3,955 |

`hashCode()` が child-recursive なノードでは、衝突する2つの Map は [SerialDOS](../../serialdos/java/jdk.ja.md) を先に走らせます。`HashSet` ノードと `HashMap` の組み合わせでは、深さ 30 がハッシュで時間を費やし、`OutOfMemoryError` まで 85 s 掛かりました。深さ 34 では、120 s たってもハッシュが終わりませんでした。`ArrayDeque` ノードでは、同じ `HashMap` が、深さ 30 で `OutOfMemoryError` までに 4.8 s 掛かりました。トップのノードのハッシュ値が同一性のハッシュ値1つだからです。`JComponent` はハッシュ値を計算しませんが、`HashSet` ノードの再構築はハッシュ値を計算します。Java 21 で検証したところ、深さ 28 と 30 では、先にハッシュで時間を費やしてから `OutOfMemoryError` に達しました。

Java 8u462、11.0.28、17.0.16、25.0.1 でも、`ArrayDeque` ノードは深さ 28 で `OutOfMemoryError` に終わりました。`JComponent` と `ConcurrentHashMap` の両方で確認しました。Java 8・11・17 は 2.1～2.4 s、Java 25 は 4.6～4.7 s でした。

`BadAttributeValueExpException` は `toString()` に直接達するので、`ArrayDeque` ノードではハッシュ計算を経ずに文字列化が始まります。深さ 28 の `ArrayDeque` グラフは、Java 8 で 2.4 s、Java 11 で 2.7 s で `OutOfMemoryError` に達しました。`BadAttributeValueExpException.val` が `String` である Java 17 以降では、[dsdos](../../../../tools/java/README.md) はこの連鎖に使用法のエラーを報告します。

## 対策

`jdk` では、2つの対策があらゆるペイロードに対してメモリを抑えます。割り当てを失敗させるヒープの上限と、時間も抑えてアプリケーションのヒープを隔離する別プロセスです。クラスの許可リストとフィルタのグラフの制限は、通過するペイロードを狭めます。残りの対策は、文字列化に当てはめた [SerialDOS](../../serialdos/java/jdk.ja.md#対策) の対策です。

### 信頼できないデータを逆直列化しない

信頼できない入力に `ObjectInputStream` を使わなければ、ペイロードによらず Pufferfish を防げます。ヒープの上限と別プロセスは消費を抑えるだけで、以下のほかの対策は一部のペイロードを通します。

### メモリを制限する

ヒープの上限 (`-Xmx`) は、結果が空きヒープを超えると文字列化を `OutOfMemoryError` で失敗させます。途中までの結果が回収可能になるので、JVM は続きます ([メモリを制限する](README.ja.md#メモリを制限する)を参照)。512 MiB のヒープで測定したところ、深さ 26 と 28 のペイロードは `OutOfMemoryError` で失敗しました。失敗が逆直列化するスレッドだけにとどまらないので、アプリケーションを隔離するのは独立したヒープを持つ別プロセスです。

### 別プロセスで時間とメモリを制限する

時間とメモリの上限に達すると終了する別プロセスで逆直列化すれば、あらゆるペイロードの両方の資源を抑えます。どの Java のバージョンでも、フィルタが受け付けるクラスによらず働きます。これは [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) が記述する対策に、メモリの上限を加えたものです。`dsdos test` がこれを行います。独自の `-Xmx` と実時間のタイムアウトを持つ子 JVM で逆直列化するので、測定したペイロードはツールのメモリを取る代わりに `OutOfMemoryError` で失敗します。

### クラスを制限する

[`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証) によるクラスの許可リストが、ノードとトランポリンの対を1つも許可しない場合、ペイロードを拒否します。[SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) と同じ条件です。[トランポリン](#トランポリン)の連鎖は、次のとおりです。

- `BadAttributeValueExpException` だけ
- 文字列化するクラスと、比較するクラスの組み合わせ

文字列化するクラスは `XString`、`XStringForFSB` (`XString` のサブクラス)、又は `UIDefaults$TextAndMnemonicHashMap` です。比較するクラスは `JComponent` (`ArrayTable` 経由) 又はハッシュに基づく Map です。1つの連鎖と、内容に基づく `toString()` を持つノードを許可するリストは、ペイロードを許可します。`XString` を許可しないなど、1つの連鎖を塞いでも手法は防げません。別のクラスを通じた `toString()` への連鎖が代わりになるからです。別のクラスは、アプリケーションやクラスパス上のライブラリにあります。SerialDOS と同じく、内容から文字列化が定義されるノードと、文字列化に達するトランポリンの両方を攻撃者が使える場合、許可リストは手法を防げません。

### グラフの大きさを制限する

フィルタは `maxdepth`、`maxrefs`、`maxbytes` を制限します ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。Pufferfish に対しては、深さと参照数で結果を抑えます。結果をヒープ内に収める上限は [SerialDOS](../../serialdos/java/jdk.ja.md#グラフの大きさを制限する) より低くなります。CPU 時間の占有が問題になる深さより浅い深さで、ヒープが不足するからです。測定では深さ 26 で 512 MiB のヒープを使い切ったので、メモリを抑えるには `maxdepth` を 20 台前半以下にします。この上限は、20 台前半より深く入れ子になった正当なストリームも拒みます。サイズの上限 (`maxbytes`) は結果を抑えません。約 4 KB のペイロードが、512 MiB のヒープを使い切る文字列を生成させるからです。

### 時間を制限する

時間とメモリの両方に直接上限を掛けるには、別プロセスを使います。スレッドを中断する時間の上限は、メモリを抑えません。中断は処理を止めないので、結果がヒープを埋めることがあります。Java 20 以降は `Thread.stop()` でも停止できません ([Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する)を参照)。

### jdk では使えない対策

手法の2つの対策は `jdk` では使えません。理由は [SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) で挙げたとおりです。

**[共有参照を拒否する](../README.ja.md#serialdos-と共有する対策)** ことはフィルタではできません。`ObjectInputStream` は常に共有参照を保持します。

**[経路の数を数える](../README.ja.md#serialdos-と共有する対策)** こともできません。フィルタは一度に1つのオブジェクトを受け取り、グラフ全体を受け取らないからです。

### 処理系による対策

2つの対策は `jdk` ではなく処理系のクラスに関わり、[Java における Pufferfish](README.ja.md#対策) で扱います。

**[child-recursive なメソッドを避ける](README.ja.md#child-recursive-なメソッドを避ける)** ことは、保持するコレクションを `toString()` から外して、アプリケーション自身のクラスがノードになるのを止めます。標準のコレクションには当てはめられません。

**[メモリを制限する](README.ja.md#メモリを制限する)** ことは全てのペイロードを抑えます。[メモリを制限する](#メモリを制限する)でまとめています。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
