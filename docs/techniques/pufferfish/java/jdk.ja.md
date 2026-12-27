---
title: Java の jdk における Pufferfish
linkTitle: jdk
source-commit: 0c349fd
---

識別子：`java/jdk/pufferfish`

`jdk` は、Java に組み込まれたシリアライザ (`java.io.ObjectInputStream`) です。ここでは `jdk` で Pufferfish を実現します。ノードになるクラスとグラフの組み立て方は処理系だけで決まるので、[Java における Pufferfish](README.ja.md) で説明しています。

## 実現方法

`jdk` のペイロードは、トランポリンのオブジェクトを `java.io.ObjectOutputStream` で書き出したものです。トランポリンのオブジェクトは、[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフを参照します。ノードは、`toString()` が child-recursive なコレクションです[[1]](#参考文献)。トランポリンは、逆直列化の途中でルートオブジェクトの `toString()` を呼び出します。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**\
  [`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は各コレクションを一度だけ書き、以降は後方参照で指す [[2]](#参考文献)
- **resource-monotonic な child-recursive なメソッド**\
  [ノード](README.ja.md#ノード)のクラスの `toString()`
- **トランポリン**\
  逆直列化の開始から、ルートオブジェクトの `toString()` の呼び出しまでをつなぐガジェットチェーン

### トランポリン

トランポリンは、2種類あります。`BadAttributeValueExpException` を使うトランポリンは、Java 8 と 11 で使えますが、Java 17 以降では使えません。`equals()` を使うトランポリンは、Java 17 以降でも使えます。

`equals()` を使うトランポリンは、逆直列化の途中で2つのオブジェクトを比較するクラスと、比較されるとルートオブジェクトの `toString()` を呼び出すクラスで構成します。

一部のクラスは、`toString()` を呼び出す前に、ルートオブジェクトの `hashCode()` も呼び出します。このとき、ノードの `hashCode()` が全ての経路をたどると、ヒープが不足する前に CPU 時間が長く消費されます ([SerialDOS の効果が先に生じる組み合わせ](../README.ja.md#serialdos-の効果が先に生じる組み合わせ)を参照)。したがって、`hashCode()` を呼び出すトランポリンには、`hashCode()` が要素やフィールドをたどらないノードを組み合わせます。

2つのオブジェクトを比較するクラスは、次のとおりです。比較する2つのオブジェクトは、攻撃者が選びます。

- **`JComponent`** (`JPanel`)\
  `JPanel` の2つのクライアントプロパティのキーを、2つのオブジェクトにする。逆直列化の途中で、プロパティを格納する `ArrayTable` がキーを比較する。キーの `hashCode()` は呼び出さない [[4]](#参考文献)
- **`HashMap`、`Hashtable`、`ConcurrentHashMap`**\
  ハッシュ値が等しい2つの Map を、外側の Map のキーにする。外側の Map の逆直列化の途中で、内側の2つの Map が比較され、2つのオブジェクトも比較される

内側の2つの Map は、どちらも `"yy"` と `"zZ"` のような、ハッシュ値が等しい2つの文字列をキーに持ちます。2つのオブジェクトは、キーとの対応を逆にして、それぞれの Map に値として格納します。すると、内側の2つの Map のハッシュ値が等しくなり、比較されると、2つのオブジェクトも比較されます。比較の前に、内側の Map のハッシュ値を計算するので、2つのオブジェクトの `hashCode()` も呼び出されます。

比較されるとルートオブジェクトの `toString()` を呼び出すクラスは、次のとおりです。比較する2つのオブジェクトは、クラスによって異なります。

- **`XString`、`XStringForFSB`** (`java.xml`)\
  2つのオブジェクトは、ルートオブジェクトと `XString` である。`XString` の `equals()` が、ルートオブジェクトの `toString()` を呼び出す。`hashCode()` は呼び出さない [[3]](#参考文献)
- **`UIDefaults$TextAndMnemonicHashMap`**\
  2つのオブジェクトは、要素を1つ持つ `UIDefaults$TextAndMnemonicHashMap` と、ルートオブジェクトだけをキーに持つ Map である [[7]](#参考文献)

`UIDefaults$TextAndMnemonicHashMap` では、比較の相手の Map の `equals()` が、キーに持つルートオブジェクトを `get()` に渡します。`get()` は、ルートオブジェクトの `hashCode()` を呼び出して、値を探します。値が見つからないので、続けてルートオブジェクトの `toString()` を呼び出します。

`ArrayDeque` は、ここで挙げたどのトランポリンでもノードに使えます。`ArrayDeque` の `hashCode()` は、`Object` から継承したメソッドで、要素をたどりません。一方、`HashSet` は、逆直列化の途中で要素の `hashCode()` を呼び出すので、どのトランポリンでも CPU 時間が先に消費されます。

`BadAttributeValueExpException` を使うトランポリンでは、`equals()` を使わず、`readObject` がルートオブジェクトの `toString()` を呼び出します。ただし、Java 8 と 11 でも、`SecurityManager` が有効な場合は使えません。Java 17 以降の `readObject` は、`toString()` を呼び出しません[[6]](#参考文献)。Java 12 から 16 までは検証していません。

ここで挙げたクラスは、ガジェットチェーンを生成するツールの GadgetBuilder にも収録されています[[5]](#参考文献)。

### ペイロードの書き出し

ペイロードは、トランポリンの最も外側のオブジェクトを `ObjectOutputStream` の `writeObject()` に渡して書き出します。グラフのルートオブジェクトは、トランポリンのオブジェクトから参照されます。

ただし、`JPanel` は、直列化するときにも2つのキーを比較します。グラフを入れた `JPanel` を直列化すると、ペイロードの生成中に `toString()` が呼び出され、生成する側のヒープが不足します。したがって、グラフの代わりに空のコレクションを `JPanel` に入れて直列化します。書き出すときに、`ObjectOutputStream` の `replaceObject()` で、空のコレクションをルートオブジェクトに置き換えます。

## 再現

[dsdos](../../../../tools/java/README.md) はペイロードを生成し、子プロセスで逆直列化して検証します。既定では、ノードは `ArrayDeque`、幅は 2、ヒープの上限は 512 MiB です。幅 2 のグラフでは、深さ 24 で文字列化が完了し、深さ 28 で `OutOfMemoryError` が発生します ([観測結果](#観測結果)を参照)。最初のコマンドは、ペイロードをファイルに書き出します。2番目は、`JComponent` と `XString` を組み合わせた既定のトランポリンを検証します。3番目は、同じトランポリンで、幅 8 のグラフを検証します。幅 8 では、深さ 9 で `OutOfMemoryError` が発生します。残りのコマンドは、順に、`HashMap`、`XStringForFSB`、`UIDefaults$TextAndMnemonicHashMap` を使うトランポリンを検証します。

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

パラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) に記述しています。`node` はノードのクラス、`trampoline` はトランポリンを構成するクラスを選びます。`width` と `depth` はグラフの形を、`marker` はどのノードにマーカを加えるかを選びます。`./dsdos java describe java/jdk/pufferfish` が `trampoline` の文法を表示します。`tostring:badattribute` を使うには、`JDK_VERSION=8` 又は `11` を指定して、dsdos のコンテナイメージをビルドします。Java 17 以降のイメージでは、パラメータのエラーになります。ほかのバージョンの JDK で検証するには、`JDK_VERSION` を変えてイメージをビルドします。

## 影響

逆直列化を行うスレッドは、幅 $w$、深さ $n$ のグラフから、長さが $w^n$ に比例する文字列をヒープ上に組み立てます。文字列を組み立てる間は、CPU コアを1つ使い切ります。文字列に必要なメモリがヒープに残っていないと、`java.lang.OutOfMemoryError` が発生します。検証では、それぞれの段で先頭を除くノードに、`ArrayDeque` では不要な1文字の[マーカ](README.ja.md#グラフの組み立て)も加えました。マーカを加えた幅 2 のグラフでは、文字列の長さは約 $8 \cdot 2^n$ 文字です。Java 21 で検証したところ、深さ 20 の `ArrayDeque` グラフの文字列は 8,388,601 文字でした。

### 観測結果

バージョンを示していない結果は、OpenJDK 21.0.13 (Temurin) で `dsdos test` を実行したものです。CPU 1個 (Intel Xeon @ 2.30 GHz) とメモリ 2 GiB に制限したコンテナで、ヒープの上限を 512 MiB にしました。時間は `readObject` の前後で測ります。「ピークメモリ」は逆直列化を行うプロセスのピークの実メモリです。

`JComponent` と `XString` を組み合わせた既定のトランポリン、幅 2 の `ArrayDeque` ノード：

| 深さ | ペイロード (B) | 結果 | 時間 (ms) | ピークメモリ (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | 完了 | 281 | 176 |
| 22 | 3,832 | 完了 | 709 | 392 |
| 24 | 3,912 | 完了 | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

深さを1段増やすごとに、文字列の長さは約2倍になります。ピークメモリは、深さ 20 の 176 MiB から深さ 24 の 570 MiB まで増え、深さ 26 ではヒープが不足しました。ピークメモリが 512 MiB を超えたのは、`-Xmx` で制限されるのがヒープだけで、プロセス全体の実メモリではないからです。ペイロードは1段当たり約 40 B 増えます。

2つのオブジェクトを比較するクラスを変えた結果 (`XString`、幅 2 の `ArrayDeque` ノード、深さ 28、ヒープ 512 MiB)：

| 比較するクラス | 結果 | 時間 (ms) |
|---|---|---:|
| `JComponent` | `OutOfMemoryError` | 5,240 |
| `HashMap` | `OutOfMemoryError` | 4,842 |
| `Hashtable` | `OutOfMemoryError` | 4,465 |
| `ConcurrentHashMap` | `OutOfMemoryError` | 4,867 |

`toString()` を呼び出すクラスを変えた結果 (`JComponent`、同じグラフ)：

| `toString()` を呼び出すクラス | 結果 | 時間 (ms) |
|---|---|---:|
| `XString` | `OutOfMemoryError` | 5,240 |
| `XStringForFSB` | `OutOfMemoryError` | 3,999 |
| `UIDefaults$TextAndMnemonicHashMap` | `OutOfMemoryError` | 3,955 |

ノードの `hashCode()` が全ての経路をたどると、文字列化の前に CPU 時間が長く消費されます。`HashSet` ノードと `HashMap` の組み合わせでは、深さ 30 で `OutOfMemoryError` が発生するまでに 85 s 掛かりました。深さ 34 では、120 s 以内にハッシュ計算が終わりませんでした。一方、`ArrayDeque` ノードと `HashMap` の組み合わせでは、深さ 30 で `OutOfMemoryError` が発生するまでの時間は 4.8 s でした。`ArrayDeque` の `hashCode()` が要素をたどらないからです。

`JComponent` は `hashCode()` を呼び出しませんが、`HashSet` は逆直列化の途中で要素の `hashCode()` を呼び出します。したがって、`HashSet` ノードと `JComponent` の組み合わせでも、ハッシュ計算に時間が掛かります。Java 21 で検証したところ、深さ 28 と 30 では、ハッシュ計算の後に `OutOfMemoryError` が発生しました。

Java 8u462、11.0.28、17.0.16、25.0.1 でも、深さ 28 の `ArrayDeque` ノードで `OutOfMemoryError` が発生しました。`JComponent` を使うトランポリンと、`ConcurrentHashMap` を使うトランポリンで、それぞれ確認しました。`OutOfMemoryError` が発生するまでの時間は、Java 8、11、17 で 2.1～2.4 s、Java 25 で 4.6～4.7 s でした。

`BadAttributeValueExpException` を使うトランポリンは、Java 8 と 11 で検証しました。深さ 28 の `ArrayDeque` グラフで `OutOfMemoryError` が発生するまでの時間は、Java 8 で 2.4 s、Java 11 で 2.7 s でした。

## 対策

`jdk` では、信頼できないデータを逆直列化しないことが、最も確実な対策です。信頼できないデータの逆直列化をやめられない場合は、逆直列化を別のプロセスに隔離し、メモリの使用量を制限します。クラスの許可リストと、グラフの大きさの制限も併用します。

### 信頼できないデータを逆直列化しない

信頼できないデータを `ObjectInputStream` で逆直列化せず、JSON のような、任意のクラスのオブジェクトを復元しない形式で受け取ると、Pufferfish を防げます。

### メモリの使用量を制限する

ヒープの容量の上限を `-Xmx` オプションで設定します ([メモリの使用量を制限する](README.ja.md#メモリの使用量を制限する)を参照)。上限を設定しても `OutOfMemoryError` は発生しますが、ほかのプロセスへの影響を防げます。上限を 512 MiB にした測定では、深さ 26 と 28 のペイロードで `OutOfMemoryError` が発生しました。ただし、`OutOfMemoryError` は、逆直列化を行うスレッド以外でも発生する場合があるので、逆直列化を別のプロセスに隔離する対策と組み合わせます。

### 逆直列化を別のプロセスに隔離する

逆直列化を行う専用の JVM を起動し、`-Xmx` オプションとタイムアウトを設定します ([逆直列化を別のプロセスに隔離する](README.ja.md#逆直列化を別のプロセスに隔離する)を参照)。逆直列化できるクラスや、Java のバージョンによらず有効です。

### クラスを制限する

[`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証) で、クラスの許可リストを設定します。ノードになるクラスを1つも許可しないか、トランポリンを構成するクラスを1つも許可しなければ、Pufferfish は成立しません。

ノードになるのは、要素やフィールドを文字列化した値を `toString()` で連結するクラスです。`java.util` のコレクションの多くが当てはまります。トランポリンを構成するのは、次のどちらかです。

- `BadAttributeValueExpException` (Java 8 と 11。Java 12 から 16 までは検証していない)
- 2つのオブジェクトを比較するクラスと、比較されるとルートオブジェクトの `toString()` を呼び出すクラスの組み合わせ ([トランポリン](#トランポリン)を参照)

`XString` など、一部のクラスだけを拒否しても、Pufferfish は防げません。攻撃者は、アプリケーションやライブラリにあるほかのクラスを組み合わせて、`toString()` を呼び出せる場合があるからです。

### グラフの大きさを制限する

フィルタの `maxdepth` と `maxrefs` で、グラフの深さと参照数を制限します ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。ヒープの上限を 512 MiB にした測定では、幅 2 のグラフは深さ 24 で完了し、深さ 26 でヒープが不足しました。`maxdepth` には、正当なデータに必要な深さを設定します。`maxdepth` が数える深さには、トランポリンのオブジェクトも含まれます。`maxdepth` だけでは、ヒープの不足を防げない場合があります。例えば、幅 2 で深さ 25 以上のグラフを許可すると、512 MiB のヒープは不足する場合があります。幅が大きいグラフは、より浅い深さでヒープが不足する一方、参照数が増えるので、`maxrefs` も併せて設定します。

`maxbytes` は、Pufferfish の対策としては有効ではありません。512 MiB のヒープは、約 4 KB のペイロードで不足します。正当なデータの多くを受け入れる上限を設定すると、約 4 KB のペイロードも受け入れます。

### 時間を制限する

JVM の内部で設定したタイムアウトは、Pufferfish の対策としては有効ではありません。スレッドに割り込んでも文字列化は中断されず、メモリの消費が続くからです。Java 20 以降では、`Thread.stop()` でもスレッドを停止できません ([Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する)を参照)。

### jdk では使えない対策

次の2つの対策は、`jdk` では使えません。詳細は、[Java の jdk における SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) で述べています。

**[共有参照を拒否する](../README.ja.md#serialdos-と共通する対策)**\
`ObjectInputStream` は常に共有参照を復元します。フィルタは後方参照でも呼び出されますが、オブジェクトへの後方参照か、クラス記述子への後方参照かを区別できません。クラス記述子への後方参照は正当なデータにも現れるので、後方参照は、一律に拒否できません。

**[経路の数を数える](../README.ja.md#serialdos-と共通する対策)**\
フィルタはオブジェクトを1つずつ検査するので、グラフ全体の経路の数を数えられません。

### 処理系による対策

アプリケーション独自のクラスで [child-recursive なメソッドを避ける](README.ja.md#child-recursive-なメソッドを避ける)対策は、シリアライザによらないので、[Java における Pufferfish](README.ja.md#対策) で述べています。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
