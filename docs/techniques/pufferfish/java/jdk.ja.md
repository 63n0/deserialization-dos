---
title: Java の jdk における Pufferfish
linkTitle: jdk
source-commit: 64c7bb3
---

識別子：`java/jdk/pufferfish`

`jdk` は Java に組み込まれたシリアライザ (`java.io.ObjectInputStream`) です。ここでは `jdk` で Pufferfish を実現する方法と、`jdk` での対策を説明します。ノードになるクラスとグラフの組み立て方は処理系だけで決まるため、[Java における Pufferfish](README.ja.md) で説明しています。

## 実現方法

`jdk` のペイロードはトランポリンのオブジェクトをクラス `java.io.ObjectOutputStream` で書き出したものです。トランポリンのオブジェクトは [Java における Pufferfish](README.ja.md#グラフの組み立て方) のグラフを参照します。ノードには、メソッド `toString()` が child-recursive なコレクションを使います[[1]](#参考文献)。トランポリンは逆直列化の途中でルートオブジェクトのメソッド `toString()` を呼び出します。

[要件](../README.ja.md#要件)は `jdk` では次のように満たされます。

- **多対多パターン**\
  クラス [`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は共有参照を後方参照として書き出すため、多対多パターンのグラフをそのまま復元できる [[2]](#参考文献)
- **resource-monotonic かつ child-recursive なメソッド**\
  [ノード](README.ja.md#ノード)になるコレクションのメソッド `toString()` を使える。逆直列化で復元したコレクションでも、各要素を再帰的に文字列化する
- **トランポリン**\
  標準ライブラリのクラスを組み合わせて、逆直列化の途中でルートオブジェクトのメソッド `toString()` を呼び出せる。使えるクラスは次の節で説明する

### トランポリン

ここでは2種類のトランポリンを扱います。標準クラス `BadAttributeValueExpException` を使うトランポリンは Java 14 以前で使えますが、Java 15 以降では使えません。メソッド `equals()` を使うトランポリンは Java 15 以降でも使えます。

メソッド `equals()` を使うトランポリンは、逆直列化の途中で2つのオブジェクトを比較するクラスと、比較されるとルートオブジェクトのメソッド `toString()` を呼び出すクラスで構成します。例えば、標準クラス `JComponent` の逆直列化の途中でクラス `XString` のオブジェクトとルートオブジェクトが比較されると、クラス `XString` のメソッド `equals()` がルートオブジェクトのメソッド `toString()` を呼び出します。

ただし、標準クラス `HashMap`、`Hashtable`、`ConcurrentHashMap`、`UIDefaults$TextAndMnemonicHashMap` は、メソッド `toString()` より先にルートオブジェクトのメソッド `hashCode()` を呼び出します。ノードのメソッド `hashCode()` が再帰すると、ヒープが枯渇する前に [SerialDOS](../../serialdos/README.ja.md) が発生するため、これらのクラスには、メソッド `hashCode()` が再帰しないノードを組み合わせる必要があります ([ノード](README.ja.md#ノード)を参照)。

2つのオブジェクトを比較するクラスは次のとおりです。比較させるのは、例えばクラス `XString` のオブジェクトとルートオブジェクトです。

- **`JComponent`** (`JPanel`)\
  2つのオブジェクトをそれぞれキーにして、クラス `JPanel` のオブジェクトに2つのクライアントプロパティを設定する。逆直列化の途中で、プロパティを格納するクラス `ArrayTable` がキーを比較する。キーのメソッド `hashCode()` は呼び出さない [[4]](#参考文献)
- **`HashMap`、`Hashtable`、`ConcurrentHashMap`**\
  ハッシュ値が等しい2つの Map を外側の Map のキーにする。外側の Map の逆直列化の途中で内側の2つの Map が比較され、2つのオブジェクトも比較される

内側の2つの Map のハッシュ値が異なる場合、外側の Map は2つを比較しません。攻撃者は次の方法でハッシュ値をそろえられます。内側の2つの Map はどちらも `"yy"` と `"zZ"` のような、ハッシュ値が等しい2つの文字列をキーに持ちます。2つのオブジェクトを A、B とすると、一方の Map では `"yy"` に A、`"zZ"` に B を対応させます。もう一方の Map では `"yy"` に B、`"zZ"` に A を対応させます。Map のハッシュ値は、各エントリのキーと値のハッシュ値から求めた値の合計です。どちらの Map も、ハッシュ値が等しいキーに A と B を1つずつ対応させるため、Map のハッシュ値も等しくなります。

外側の Map が内側の2つの Map をメソッド `equals()` で比較すると、同じキーに対応する値も比較されます。例えば `"yy"` に対応する値は一方が A、もう一方が B なので、A と B が比較されます。外側の Map は比較の前に内側の Map のハッシュ値を求めるため、2つのオブジェクトのメソッド `hashCode()` も呼び出されます。

比較されるとルートオブジェクトのメソッド `toString()` を呼び出すクラスは次のとおりです。比較させる2つのオブジェクトはクラスによって異なります。どちらのオブジェクトのメソッド `equals()` が呼び出されるかは格納する順序で決まるため、攻撃者はルートオブジェクトのメソッド `toString()` に到達する順序で格納します。

- **`XString`、`XStringForFSB`** (`java.xml`)\
  ルートオブジェクトとクラス `XString` のオブジェクトを比較させる。クラス `XString` のメソッド `equals()` がルートオブジェクトのメソッド `toString()` を呼び出す。ルートオブジェクトのメソッド `hashCode()` は呼び出さない [[3]](#参考文献)
- **`UIDefaults$TextAndMnemonicHashMap`**\
  エントリを1つ持つクラス `UIDefaults$TextAndMnemonicHashMap` のオブジェクトと、ルートオブジェクトだけをキーに持つ Map を比較させる。比較の途中で、ルートオブジェクトのメソッド `toString()` が呼び出される [[7]](#参考文献)

クラス `UIDefaults$TextAndMnemonicHashMap` のメソッド `get()` は、値が見つからないキーを文字列化します。比較では、もう一方の Map のメソッド `equals()` がキーであるルートオブジェクトをメソッド `get()` に渡します。メソッド `get()` はルートオブジェクトのメソッド `hashCode()` を呼び出して値を探します。ルートオブジェクトに対応する値はないため、続けてルートオブジェクトのメソッド `toString()` を呼び出します。

標準クラス `ArrayDeque` は、ここで挙げたどのトランポリンでもノードに使えます。一方、標準クラス `HashSet` をノードに使うと、どのトランポリンでも文字列化より先にハッシュ計算が行われ、十分に深いグラフでは SerialDOS が発生します (理由は[ノード](README.ja.md#ノード)を参照)。

クラス `BadAttributeValueExpException` を使うトランポリンでは、2つのオブジェクトの比較は不要です。このクラスのメソッド `readObject()` がルートオブジェクトのメソッド `toString()` を直接呼び出します。ただし、クラス `SecurityManager` が有効な場合は使えません[[8]](#参考文献)。また、Java 15 以降のメソッド `readObject()` はメソッド `toString()` を呼び出しません[[6]](#参考文献)。

ここで挙げたクラスはガジェットチェーンを生成するツールの GadgetBuilder にも収録されています[[5]](#参考文献)。

### ペイロードの書き出し

ペイロードはトランポリンの最も外側のオブジェクトをクラス `ObjectOutputStream` のメソッド `writeObject()` に渡して書き出します。グラフのルートオブジェクトはトランポリンのオブジェクトから参照されます。

ペイロードを生成するときは、生成する側でグラフが文字列化されないようにする必要があります。

Map を使うトランポリンでは、メソッド `put()` が追加するキーを比較します。そのため、ルートオブジェクトが空のうちにトランポリンを組み立て、残りのグラフを後から追加します。

クラス `JPanel` を使うトランポリンでは、直列化するときにも2つのキーが比較されます。そのため、グラフの代わりに空のコレクションを参照させて直列化を始め、途中で空のコレクションをルートオブジェクトに置き換えます。置き換えには、クラス `ObjectOutputStream` のサブクラスでオーバーライドしたメソッド `replaceObject()` を使います。

## 再現

[dsdos](../../../../tools/java/README.md) はペイロードを生成し、子プロセスで逆直列化して検証します。既定ではノードはクラス `ArrayDeque`、幅は 2、ヒープの上限は 512 MiB です。幅 2 のグラフでは深さ 24 で文字列化が完了し、深さ 28 でエラー `OutOfMemoryError` が発生します ([観測結果](#観測結果)を参照)。最初のコマンドはペイロードをファイルに書き出します。2番目はクラス `JComponent` と `XString` を組み合わせた既定のトランポリンを検証します。3番目は同じトランポリンで幅 8 のグラフを検証します。幅 8 では深さ 9 でエラー `OutOfMemoryError` が発生します。残りのコマンドは順に、クラス `HashMap`、`XStringForFSB`、`UIDefaults$TextAndMnemonicHashMap` を使うトランポリンを検証します。

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

パラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) に記述しています。`node` はノードのクラス、`trampoline` はトランポリンを構成するクラスを選びます。`width` と `depth` はグラフの形を、`marker` はどのノードにマーカ ([影響](#影響)を参照) を加えるかを選びます。`./dsdos java describe java/jdk/pufferfish` が `trampoline` の文法を表示します。`tostring:badattribute` はクラス `BadAttributeValueExpException` を使うトランポリンです。検証するには、`JDK_VERSION=8` 又は `11` を指定して [dsdos](../../../../tools/java/README.md) のコンテナイメージをビルドします。Java 17 以降のイメージではパラメータのエラーになります。ほかのバージョンの JDK で検証するには `JDK_VERSION` を変えてイメージをビルドします。

## 影響

逆直列化を行うスレッドは幅 $w$、深さ $d$ のグラフから、長さが $w^d$ に比例する文字列をヒープ上に組み立てます。文字列を組み立てる間は CPU コアを1つ使い切ります。文字列に必要なメモリがヒープに残っていないとエラー `java.lang.OutOfMemoryError` が発生します。

検証に使ったグラフでは、各段の先頭を除くノードが1文字の文字列 (*マーカ* と呼びます) も参照します。Set は等しい要素を1つしか保持しないため、[Set のグラフ](../../serialdos/java/README.ja.md#グラフの組み立て)では、同じ段のノードを区別するマーカが必要です。[dsdos](../../../../tools/java/README.md) はノードのクラスによらず既定でマーカを加えますが、クラス `ArrayDeque` のノードには不要です。マーカを加えた幅 2 のグラフでは、文字列の長さは約 $8 \cdot 2^d$ 文字です。Java 21 で検証したところ、深さ 20 の `ArrayDeque` グラフの文字列は 8,388,601 文字でした。

### 観測結果

バージョンを示していない結果は、OpenJDK 21.0.13 (Temurin) で `dsdos test` を実行したものです。CPU 1個 (Intel Xeon @ 2.30 GHz) とメモリ 2 GiB に制限したコンテナで、ヒープの上限を 512 MiB にしました。時間は `readObject` の前後で測ります。「ピークメモリ」は逆直列化を行うプロセスのピークの実メモリです。

クラス `JComponent` と `XString` を組み合わせた既定のトランポリン、幅 2 の `ArrayDeque` ノード：

| 深さ | ペイロード (B) | 結果 | 時間 (ms) | ピークメモリ (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | 完了 | 281 | 176 |
| 22 | 3,832 | 完了 | 709 | 392 |
| 24 | 3,912 | 完了 | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

深さを1段増やすごとに文字列の長さは約2倍になります。ピークメモリは深さ 20 の 176 MiB から深さ 24 の 570 MiB まで増え、深さ 26 ではヒープが枯渇しました。オプション `-Xmx` で制限されるのはヒープだけで、プロセス全体の実メモリは制限されないため、ピークメモリは 512 MiB を超えました。ペイロードは1段当たり約 40 B 増えます。

2つのオブジェクトを比較するクラスを変えた結果 (`XString`、幅 2 の `ArrayDeque` ノード、深さ 28、ヒープ 512 MiB)：

| 比較するクラス | 結果 | 時間 (ms) |
|---|---|---:|
| `JComponent` | `OutOfMemoryError` | 5,240 |
| `HashMap` | `OutOfMemoryError` | 4,842 |
| `Hashtable` | `OutOfMemoryError` | 4,465 |
| `ConcurrentHashMap` | `OutOfMemoryError` | 4,867 |

メソッド `toString()` を呼び出すクラスを変えた結果 (`JComponent`、同じグラフ)：

| メソッド `toString()` を呼び出すクラス | 結果 | 時間 (ms) |
|---|---|---:|
| `XString` | `OutOfMemoryError` | 5,240 |
| `XStringForFSB` | `OutOfMemoryError` | 3,999 |
| `UIDefaults$TextAndMnemonicHashMap` | `OutOfMemoryError` | 3,955 |

ノードのメソッド `hashCode()` が再帰すると、文字列化の前にハッシュ計算で CPU 時間が消費されます。`HashSet` ノードと `HashMap` の組み合わせでは深さ 30 でエラー `OutOfMemoryError` が発生するまでに 85 s 掛かり、深さ 34 では 120 s 以内にハッシュ計算が終わりませんでした。一方、メソッド `hashCode()` が再帰しない `ArrayDeque` ノードと `HashMap` の組み合わせでは、深さ 30 でエラー `OutOfMemoryError` が発生するまでに 4.8 s 掛かりました。

`HashSet` ノードでは、メソッド `hashCode()` を呼び出さないクラス `JComponent` と組み合わせても、文字列化より先にハッシュ計算が行われます。クラス `HashSet` が再構築されるときに、各要素のメソッド `hashCode()` が再帰的に呼び出されます。Java 21 で検証したところ、深さ 28 と 30 ではハッシュ計算の後にエラー `OutOfMemoryError` が発生しました。

Java 8u462、11.0.28、17.0.16、25.0.1 でも深さ 28 の `ArrayDeque` ノードでエラー `OutOfMemoryError` が発生しました。クラス `JComponent` を使うトランポリンと `ConcurrentHashMap` を使うトランポリンでそれぞれ確認しました。エラー `OutOfMemoryError` が発生するまでの時間は、Java 8、11、17 で 2.1～2.4 s、Java 25 で 4.6～4.7 s でした。

クラス `BadAttributeValueExpException` を使うトランポリンでも、Java 8 と 11 でエラー `OutOfMemoryError` が発生しました。深さ 28 の `ArrayDeque` グラフでエラー `OutOfMemoryError` が発生するまでの時間は、Java 8 で 2.4 s、Java 11 で 2.7 s でした。

## 対策

この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。

最も確実な対策は、[信頼できないデータを逆直列化しない](#信頼できないデータを逆直列化しない)ことです。ほかの対策の `jdk` での扱いは以下のとおりです。

| 手法の対策 | 対策する箇所 | `jdk` での扱い |
|---|---|---|
| メモリの使用量を制限する | 処理系 | `-Xmx` で上限を設定し、ほかのプロセスへの影響を抑える |
| 逆直列化を別のプロセスに隔離する | 処理系 | ヒープの枯渇の影響をワーカ側のプロセスに限定する |
| クラスを制限する | シリアライザ | ノードになるクラスを全て拒否するか、トランポリンを構成できないようにする |
| グラフの大きさを制限する | シリアライザ | 深さと参照数を制限する。循環を使う Pufferfish は防げない場合がある |
| 共有参照を拒否する | シリアライザ | 使えない |
| child-recursive なメソッドを避ける | アプリケーションのクラス | アプリケーション独自のクラスにだけ使える |

### 信頼できないデータを逆直列化しない

信頼できないデータをクラス `ObjectInputStream` で逆直列化せず、JSON のように、任意のクラスのオブジェクトを復元しない形式で受け取ると Pufferfish を防げます。

### メモリの使用量を制限する

オプション `-Xmx` でヒープの容量の上限を設定すると、ヒープが枯渇してもほかのプロセスへの影響を抑えられます ([メモリの使用量を制限する](README.ja.md#メモリの使用量を制限する)を参照)。上限を 512 MiB にした検証では、幅 2、深さ 26 のグラフで上限に達し、エラー `OutOfMemoryError` が発生しました。ただし、ヒープは JVM の全てのスレッドで共有されるため、同じプロセスのほかのスレッドへの影響を防ぐには、逆直列化を別のプロセスに隔離する必要があります。

### 逆直列化を別のプロセスに隔離する

逆直列化専用のワーカプロセスを使うと、逆直列化できるクラスや Java のバージョンによらず、ヒープを枯渇させるグラフの影響をワーカ側に限定できます。ワーカ側の JVM にオプション `-Xmx` とタイムアウトを設定し、ワーカ側が上限内で逆直列化できたデータだけをアプリケーション側で逆直列化します ([逆直列化を別のプロセスに隔離する](README.ja.md#逆直列化を別のプロセスに隔離する)を参照)。

### クラスを制限する

インタフェース [`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証) でクラスの許可リストを設定できます。ノードになるクラスを1つも許可しないか、トランポリンを構成できるクラスの組み合わせを許可しなければ、Pufferfish は成立しません。

ノードになるのは、直接又はほかのクラスを経由して参照する同じクラスの複数のオブジェクトを、メソッド `toString()` で再帰的に文字列化して連結するクラスです。`java.util` のコレクションの多くが当てはまります。ここで扱うトランポリンを構成するのは次のどちらかです。

- `BadAttributeValueExpException` (Java 14 以前)
- 2つのオブジェクトを比較するクラスと、比較されるとルートオブジェクトのメソッド `toString()` を呼び出すクラスの組み合わせ ([トランポリン](#トランポリン)を参照)

2つ目のトランポリンは、比較するクラスか、ルートオブジェクトのメソッド `toString()` を呼び出すクラスのどちらか一方を全て拒否すれば成立しません。Java 14 以前では、クラス `BadAttributeValueExpException` も拒否する必要があります。

ただし、拒否リストでは、トランポリンを構成できるクラスを全て拒否できるとは限りません。攻撃者は、アプリケーションやライブラリにあるほかのクラスを組み合わせてメソッド `toString()` を呼び出せることがあります。そのため、許可リストを使い、許可するクラスだけでノードとトランポリンがそろわないようにする必要があります。

### グラフの大きさを制限する

フィルタの `maxdepth` と `maxrefs` でグラフの深さと参照数を制限できます ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。どちらも、正当なデータに必要な値まで小さくする必要があります。`maxdepth` が数える深さにはトランポリンのオブジェクトも含まれるため、許可されるグラフの深さは `maxdepth` の値より浅くなります。

`maxdepth` でグラフの深さを制限しても、攻撃者は幅を大きくすると、制限内の深さでヒープを枯渇させられます。ヒープの上限を 512 MiB にした検証では、幅 2 のグラフは深さ 26 で、幅 8 のグラフは深さ 9 でヒープが枯渇しました。幅を大きくすると参照数が増えるため、`maxrefs` も設定して幅を制限する必要があります。

ただし、[循環](../README.ja.md#循環による増幅)を加えると制限内の深さと参照数でもヒープを枯渇させられる場合があるため、`maxdepth` と `maxrefs` だけでは Pufferfish を確実には防げません。そのため、[逆直列化を別のプロセスに隔離する](#逆直列化を別のプロセスに隔離する)必要があります。

ヒープを枯渇させるペイロードは正当なデータより小さい場合があるため、ストリームのバイト数を制限する `maxbytes` では Pufferfish を防げません。ヒープの上限を 512 MiB にした検証では、約 4 KB のペイロードでヒープが枯渇しました。

### jdk では使えない対策

`jdk` では[共有参照を拒否](../README.ja.md#serialdos-と共通する対策)できません ([Java の jdk における SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) も参照)。クラス `ObjectInputStream` は常に共有参照を復元します。フィルタは後方参照に対しても呼び出されますが、オブジェクトへの後方参照か、クラス記述子への後方参照かを区別できません。クラス記述子への後方参照は正当なデータにも現れるため、後方参照を一律に拒否すると、正当なデータも拒否することになります。

### child-recursive なメソッドを避ける

この対策が有効なのは、標準のコレクションなど、アプリケーション独自のクラス以外でノードになるクラスの逆直列化を全て禁止できる場合だけです。禁止できる場合は、独自のクラスで child-recursive なメソッドを避けると Pufferfish を防げます。詳細は [Java における Pufferfish](README.ja.md#child-recursive-なメソッドを避ける) で説明しています。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK 15): <https://github.com/openjdk/jdk/blob/jdk-15-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
8. `javax.management.BadAttributeValueExpException` source (OpenJDK 14): <https://github.com/openjdk/jdk/blob/jdk-14-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
