---
title: Java の jdk における Pufferfish
linkTitle: jdk
source-commit: bf59389
---

識別子：`java/jdk/pufferfish`

`jdk` は Java に組み込まれたシリアライザ (`java.io.ObjectInputStream`) です。ここでは `jdk` で Pufferfish を実現する方法と、`jdk` での対策を説明します。ノードになるクラスの条件とグラフの組み立て方はシリアライザによらないため、[Java における Pufferfish](README.ja.md) で説明しています。

## 実現方法

`jdk` のペイロードはトランポリンのオブジェクトをクラス `java.io.ObjectOutputStream` で書き出したものです。トランポリンのオブジェクトは [Java における Pufferfish](README.ja.md#グラフの組み立て方) のグラフを参照します。ノードには、メソッド `toString()` が child-recursive なコレクションを使います[[1]](#参考文献)。トランポリンは逆直列化の途中でルートオブジェクトのメソッド `toString()` を呼び出します。

[要件](../README.ja.md#要件)は `jdk` では次のように満たされます。

- **多対多パターン**\
  クラス [`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は共有参照を後方参照として書き出すため、多対多パターンのグラフをそのまま復元できる [[2]](#参考文献)
- **resource-monotonic かつ child-recursive なメソッド**\
  [ノード](README.ja.md#ノード)になるコレクションのメソッド `toString()` が当てはまる。逆直列化で復元したコレクションでも、各要素を再帰的に文字列化する
- **トランポリン**\
  標準ライブラリのクラスを組み合わせて、逆直列化の途中でルートオブジェクトのメソッド `toString()` を呼び出せる。使えるクラスは次の節で説明する

### トランポリン

ルートオブジェクトのメソッド `toString()` を呼び出す既知のクラスには、次のものがあります。

- **`BadAttributeValueExpException`**\
  メソッド `readObject()` が、フィールド `val` のメソッド `toString()` を呼び出す。Java 14 以前で、クラス `SecurityManager` が無効な場合に使える[[8]](#参考文献)。Java 15 以降では呼び出さない[[6]](#参考文献)
- **`XString`、`XStringForFSB`** (`java.xml`)\
  メソッド `equals()` が、比較相手のメソッド `toString()` を呼び出す。比較相手のメソッド `hashCode()` は呼び出さない[[3]](#参考文献)
- **`UIDefaults$TextAndMnemonicHashMap`**\
  メソッド `get()` が、値の見つからないキーのメソッド `toString()` を呼び出す[[7]](#参考文献)

クラス `BadAttributeValueExpException` は、単独でトランポリンになります。ほかのクラスは、逆直列化の途中で2つのオブジェクトを比較するクラスと組み合わせます。比較させる2つのオブジェクトは次のとおりです。

- **クラス `XString` か `XStringForFSB` を使う場合**\
  クラス `XString` か `XStringForFSB` のオブジェクトと、ルートオブジェクトを比較させる
- **クラス `UIDefaults$TextAndMnemonicHashMap` を使う場合**\
  エントリを1つ持つこのクラスのオブジェクトと、別の Map を比較させる。別の Map のキーはルートオブジェクトだけにする。この Map のメソッド `equals()` が、キーをメソッド `get()` に渡す

逆直列化の途中で2つのオブジェクトを比較する既知のクラスには、次のものがあります。

- **`JComponent`** (`JPanel`)\
  2つのオブジェクトをそれぞれキーにして、クラス `JPanel` のオブジェクトに2つのクライアントプロパティを設定する。プロパティを格納するクラス `ArrayTable` は、8個未満のキーを線形探索で比較し、メソッド `hashCode()` を呼び出さない[[4]](#参考文献)
- **`HashMap`、`Hashtable`、`ConcurrentHashMap`**\
  2つのオブジェクトを値に持つ Map を2つ、互いのハッシュ値が等しくなるように組み立てて、外側の Map のキーにする。逆直列化の途中で外側の Map がキー同士を比較すると、値の2つのオブジェクトも比較される

どちらのオブジェクトのメソッド `equals()` が呼び出されるかは格納する順序で決まるため、攻撃者はルートオブジェクトのメソッド `toString()` に到達する順序で格納します。

外側の Map は、内側の2つの Map のハッシュ値が等しい場合にだけ2つを比較するため、攻撃者は次の方法でハッシュ値をそろえます。内側の2つの Map はどちらも `"yy"` と `"zZ"` のような、ハッシュ値が等しい2つの文字列をキーに持ちます。2つのオブジェクトを A、B とすると、一方の Map では `"yy"` に A、`"zZ"` に B を対応させます。もう一方の Map では `"yy"` に B、`"zZ"` に A を対応させます。Map のハッシュ値は、各エントリのキーと値のハッシュ値から求めた値の合計です。どちらの Map も、ハッシュ値が等しいキーに A と B を1つずつ対応させるため、Map のハッシュ値も等しくなります。

外側の Map が内側の2つの Map をメソッド `equals()` で比較すると、同じキーに対応する値も比較されます。例えば `"yy"` に対応する値は一方が A、もう一方が B なので、A と B が比較されます。

標準クラス `HashMap`、`Hashtable`、`ConcurrentHashMap`、`UIDefaults$TextAndMnemonicHashMap` を使うトランポリンは、メソッド `toString()` より先にルートオブジェクトのメソッド `hashCode()` を呼び出します。ノードのメソッド `hashCode()` が再帰すると、グラフが深い場合、ヒープが枯渇する前に [SerialDOS](../../serialdos/README.ja.md) が発生します。そのため、深いグラフを使う場合、これらのクラスには、標準クラス `ArrayDeque` のように、メソッド `hashCode()` が再帰しないノードを組み合わせる必要があります ([ノード](README.ja.md#ノード)を参照)。

ここで挙げたクラスはガジェットチェーンを生成するツールの GadgetBuilder にも収録されています[[5]](#参考文献)。

### ペイロードの書き出し

ペイロードはトランポリンの最も外側のオブジェクトをクラス `ObjectOutputStream` のメソッド `writeObject()` に渡して書き出します。グラフのルートオブジェクトはトランポリンのオブジェクトから参照されます。

ペイロードを生成するときも、2つのオブジェクトが比較されます。比較の時点では、グラフの代わりに空のコレクションを参照させておく必要があります。例えば、標準クラス `HashMap` はキーを追加するときに、クラス `JPanel` はクライアントプロパティを設定するときと直列化するときに比較します。グラフを組み立てた後に比較が行われると、ペイロードを生成する側でグラフが文字列化され、ヒープが枯渇します。[dsdos の実装](../../../../tools/java/src/dsdos/Pufferfish.java)は、空のコレクションを参照させてトランポリンを組み立て、比較が終わった後、参照させたコレクションに次の段のノードを追加します。クラス `JPanel` は直列化するときにも比較するため、空のコレクションを参照させたままにして、ストリームに出力するときだけルートオブジェクトに置き換えます。

## 再現

[dsdos](../../../../tools/java/README.md) を使うと、ペイロードを生成し、子プロセスで逆直列化して検証できます。ノードには標準クラス `ArrayDeque` を使用し、トランポリンには標準クラス `JComponent` とクラス `XString` を使用します。

次のコマンドは、幅 2、深さ 40 のグラフのペイロードをファイルに書き出します。

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
```

次のコマンドは、ペイロードを生成し、ヒープの上限が 512 MiB の子プロセスで逆直列化します。幅 2 のグラフは深さ 24 では文字列化が完了し、深さ 28 ではエラー `OutOfMemoryError` が発生します。幅 8 のグラフでは、深さ 9 でエラーが発生します ([観測結果](#観測結果)を参照)。

```bash
./dsdos java test java/jdk/pufferfish --param depth=24
./dsdos java test java/jdk/pufferfish --param depth=28
./dsdos java test java/jdk/pufferfish --param width=8 --param depth=9
```

トランポリンのクラスは、オプション `--param trampoline` で変えられます。`tostring:` の後にメソッド `toString()` を呼び出すクラスを、`equals:` の後に2つのオブジェクトを比較するクラスを指定します。次のコマンドは、クラス `UIDefaults$TextAndMnemonicHashMap` と標準クラス `HashMap` を組み合わせます。

```bash
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

オプション `--param leaf` で[長い文字列](../README.ja.md#長い文字列による増幅)か標準クラス `BitSet` のオブジェクトをグラフに加え、オプション `--param size` で文字列や `BitSet` の大きさ (B) を指定できます。文字列では1文字が 1 B です。次のコマンドでは、どちらも深さ 24 より浅いグラフでヒープが枯渇します。

```bash
./dsdos java test java/jdk/pufferfish --param leaf=string --param size=10000 --param depth=14
./dsdos java test java/jdk/pufferfish --param leaf=bitset --param size=1024 --param depth=12
```

指定できるクラスとほかのオプションは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) に記述しています。

## 影響

幅と深さの大きいグラフを文字列化すると、ヒープが枯渇し、エラー `java.lang.OutOfMemoryError` が発生します。ヒープは JVM の全てのスレッドで共有されるため、エラーは逆直列化と無関係なスレッドでも発生し、処理を中断させる場合があります ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。

ヒープが枯渇しないグラフでも、逆直列化を行うスレッドは、文字列を組み立てる間、CPU コア1つとヒープの一部を占有します。幅 $w$、深さ $d$ のグラフから組み立てられる文字列の長さは $w^d$ に比例するため、グラフを1段深くすると、必要なヒープの容量と CPU 時間は約 $w$ 倍になります。

### 観測結果

バージョンを示していない結果は、OpenJDK 21.0.13.1 (Temurin) のものです。`dsdos test` を、CPU 2個 (Intel Xeon @ 2.70 GHz) とメモリ 2 GiB に制限したコンテナで実行し、ヒープの上限を 512 MiB にしました。ガベージコレクタは G1 です。ヒープが枯渇する深さは、ガベージコレクタの種類などによって変わる場合があります。断りのない限り、グラフの幅は 2 で、ノードは標準クラス `ArrayDeque`、トランポリンは標準クラス `JComponent` とクラス `XString` の組み合わせです。時間は `readObject` の前後で測りました。「ピークメモリ」は逆直列化を行うプロセスのピークの実メモリです。

**グラフの深さ**

次の表は、深さを変えて3回ずつ測定した中央値です。測定した深さのうち、深さ 20～24 では文字列化が完了し、深さ 26 と 28 ではヒープが枯渇しました。

| 深さ | ペイロード (B) | 結果 | 時間 (ms) | ピークメモリ (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | 完了 | 270 | 209 |
| 22 | 3,832 | 完了 | 623 | 384 |
| 24 | 3,912 | 完了 | 2,498 | 571 |
| 26 | 3,992 | `OutOfMemoryError` | 4,919 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,330 | 571 |

幅 8 のグラフでは、深さ 9、ペイロード 6,390 B でエラー `OutOfMemoryError` が発生しました (2,090 ms、566 MiB)。

なお、オプション `-Xmx` で制限されるのはヒープだけなので、プロセス全体の実メモリであるピークメモリは 512 MiB を超えています。

**長い文字列と `BitSet`**

最下段のノードが参照するオブジェクトの文字列が長いほど、より浅いグラフでヒープが枯渇しました。次の表は、最下段の全てのノードが[同じ1つの長い文字列](../README.ja.md#長い文字列による増幅)か、同じ1つの標準クラス `BitSet` のオブジェクトを参照するグラフの結果です。どの行でも、1段浅いグラフでは文字列化が完了しました。時間はエラー `OutOfMemoryError` が発生するまでの時間で、3回の中央値です。

| 最下段のノードが参照するオブジェクト | ヒープが枯渇した最も浅い深さ | ペイロード (B) | 時間 (ms) |
|---|---:|---:|---:|
| なし | 25 | 3,952 | 4,278 |
| 1,000 文字の文字列 | 18 | 4,680 | 2,450 |
| 10,000 文字の文字列 | 14 | 13,520 | 1,113 |
| 100,000 文字の文字列 | 11 | 103,406 | 1,319 |
| 1,000,000 文字の文字列 | 8 | 1,003,286 | 1,499 |
| 1,024 B の `BitSet` | 12 | 4,530 | 1,549 |
| 8,192 B の `BitSet` | 9 | 11,578 | 1,727 |

標準クラス `BitSet` を使うと、文字列を使う場合よりも小さいペイロードと浅いグラフでヒープを枯渇させられることがあります。例えば、1,024 B の `BitSet` を加えた場合は、深さ 12、ペイロード 4,530 B で枯渇しました。10,000 文字の文字列を加えた場合は、深さ 14、ペイロード 13,520 B で枯渇しました。標準クラス `BitSet` のメソッド `toString()` は、値が true のビットの番号を全て並べます[[9]](#参考文献)。この検証では全てのビットを true にしたため、1,024 B の `BitSet` は 48,042 文字の文字列になりました。

**ヒープ使用量の推移**

次の図は、深さ 22、24、26 のグラフを逆直列化したときのヒープ使用量です。深さを変えた測定とは別に実行し、JVM のオプション `-Xlog:gc` で GC の直後の使用量を記録しました。

![逆直列化の開始から終了までのヒープ使用量。深さ 22 と 24 では逆直列化が完了し、深さ 26 は 512 MiB の上限に達してエラー OutOfMemoryError が発生する](heap-usage.svg)

ヒープ使用量は、文字列が長くなるにつれて、上下しながら増え続けました。深さ 26 では、JVM の起動から約 4.8 s でヒープの上限に達しました。上限に達するまでに、256 MiB 以上のヒープを合計で約 2.7 s 占有しました。

**ノードとトランポリンの組み合わせ**

次の表は、ノードのメソッド `hashCode()` の影響を、深さ 34 のグラフで比べた結果です。60 s 以内に終わらない処理は打ち切りました。

| ノード | 2つのオブジェクトを比較するクラス | 結果 | 時間 (s) | ピークメモリ (MiB) |
|---|---|---|---:|---:|
| `ArrayDeque` | `JComponent` | `OutOfMemoryError` | 5.5 | 572 |
| `ArrayDeque` | `HashMap` | `OutOfMemoryError` | 4.5 | 573 |
| `ArrayList` | `JComponent` | `OutOfMemoryError` | 5.1 | 571 |
| `ArrayList` | `HashMap` | 打ち切り | 60 | 41 |
| `HashSet` | `JComponent` | 打ち切り | 60 | 56 |
| `HashSet` | `HashMap` | 打ち切り | 60 | 51 |

打ち切った3つの組み合わせでは、ハッシュ計算が 60 s 以内に終わらず、ピークメモリは 41～56 MiB でした。ノードが標準クラス `ArrayList` の場合は、標準クラス `HashMap` を使うトランポリンがルートオブジェクトのメソッド `hashCode()` を呼び出します。ノードが標準クラス `HashSet` の場合は、トランポリンによらず、`HashSet` の再構築でメソッド `hashCode()` が呼び出されます。

**Java のバージョン**

次の表は、深さ 28 のグラフを、トランポリンと Java のバージョン (Temurin) を変えて逆直列化した結果です。クラス `BadAttributeValueExpException` を使うトランポリンでは、Java 11 で生成した同じペイロードを全てのバージョンで逆直列化しました。

| バージョン | `JComponent` と `XString` | `BadAttributeValueExpException` |
|---|---|---|
| 8u514 | `OutOfMemoryError` (2.0 s) | `OutOfMemoryError` (2.0 s) |
| 11.0.33.1 | `OutOfMemoryError` (2.4 s) | `OutOfMemoryError` (2.1 s) |
| 17.0.21.1 | `OutOfMemoryError` (2.1 s) | 完了 (0.03 s) |
| 21.0.13.1 | `OutOfMemoryError` (5.0 s) | 完了 (0.04 s) |
| 25.0.5.1 | `OutOfMemoryError` (4.1 s) | 完了 (0.03 s) |

クラス `BadAttributeValueExpException` を使うトランポリンは、Java 17 以降では成立しませんでした。`serialVersionUID` が変わっていないので逆直列化は完了しますが、修正されたメソッド `readObject()` がルートオブジェクトのメソッド `toString()` を呼び出さないため、ヒープは枯渇しません[[6]](#参考文献)。

## 対策

この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。

最も確実な対策は、[信頼できないデータを逆直列化しない](#信頼できないデータを逆直列化しない)ことです。ほかの対策の `jdk` での扱いは以下のとおりです。

| 手法の対策 | 対策する箇所 | `jdk` での扱い |
|---|---|---|
| メモリの使用量を制限する | 処理系 | `-Xmx` で上限を設定し、ほかのプロセスへの影響を抑える |
| 逆直列化を別のプロセスに隔離する | 処理系 | ヒープの枯渇の影響をワーカ側のプロセスに限定する |
| クラスを制限する | シリアライザ | ノードになるクラスを全て拒否するか、トランポリンを構成できないようにする |
| グラフの大きさを制限する | シリアライザ | 深さ、参照数、バイト数、配列の長さを制限する。制限内のグラフでもヒープが枯渇する場合がある |
| child-recursive なメソッドを避ける | アプリケーションのクラス | 標準のコレクションなど、独自のクラス以外でノードになるクラスを全て拒否したうえで、独自のクラスに適用する |
| 共有参照を拒否する | シリアライザ | 使えない |

### 信頼できないデータを逆直列化しない

信頼できないデータをクラス `ObjectInputStream` で逆直列化せず、JSON のように、任意のクラスのオブジェクトを復元しない形式で受け取ると Pufferfish を防げます。

### メモリの使用量を制限する

オプション `-Xmx` でヒープの容量の上限を設定すると、ヒープが枯渇してもほかのプロセスへの影響を抑えられます ([メモリの使用量を制限する](README.ja.md#メモリの使用量を制限する)を参照)。上限を 512 MiB にした検証では、幅 2、深さ 25 のグラフで上限に達し、エラー `OutOfMemoryError` が発生しました。ヒープは JVM の全てのスレッドで共有されるため、同じプロセスのほかのスレッドへの影響を防ぐには、逆直列化を別のプロセスに隔離する必要があります。

### 逆直列化を別のプロセスに隔離する

アプリケーションとは別のプロセス (*ワーカ*と呼びます) で先にデータを逆直列化すると、逆直列化できるクラスや Java のバージョンによらず、ヒープが枯渇したときの影響をワーカ側に限定できます。ワーカ側の JVM にオプション `-Xmx` とタイムアウトを設定し、ワーカ側が上限内で逆直列化できたデータだけをアプリケーション側で逆直列化します ([逆直列化を別のプロセスに隔離する](README.ja.md#逆直列化を別のプロセスに隔離する)を参照)。

### クラスを制限する

インタフェース [`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証) でクラスの許可リストを設定できます。ノードになるクラスを1つも許可しないか、トランポリンを構成できるクラスの組み合わせを許可しなければ、Pufferfish は成立しません。

ノードになるのは、直接又はほかのクラスを経由して参照する同じクラスの複数のオブジェクトを、メソッド `toString()` で再帰的に文字列化して連結するクラスです。標準クラス `HashSet` を含め、`java.util` のコレクションの多くが当てはまります。

[トランポリン](#トランポリン)で挙げた既知のトランポリンは、ルートオブジェクトのメソッド `toString()` を呼び出す次のクラスを全て拒否すれば成立しません。

- `javax.management.BadAttributeValueExpException` (Java 14 以前)
- `com.sun.org.apache.xpath.internal.objects.XString`
- `com.sun.org.apache.xpath.internal.objects.XStringForFSB`
- `javax.swing.UIDefaults$TextAndMnemonicHashMap`

これらのクラスだけを拒否リストに加えても、トランポリンを構成できるクラスを全て拒否できるとは限りません。攻撃者は、アプリケーションやライブラリにあるほかのクラスを組み合わせてメソッド `toString()` を呼び出せることがあります。そのため、許可リストを使い、許可するクラスだけでノードとトランポリンがそろわないようにする必要があります。

> **注記：** トランポリンのクラスを拒否しても、メソッド `hashCode()` を使う [SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) は防げません。

### グラフの大きさを制限する

インタフェース `ObjectInputFilter` のフィルタに `maxdepth` と `maxrefs` を設定すると、グラフの深さと参照数を制限できます ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。どちらも、正当なデータに必要な値まで小さくする必要があります。`maxdepth` が数える深さにはトランポリンのオブジェクトも含まれるため、許可されるグラフの深さは `maxdepth` の値より浅くなります。

`maxdepth` でグラフの深さを制限しても、攻撃者は幅を大きくすることで、制限内の深さでもヒープを枯渇させることができます。ヒープの上限を 512 MiB にした検証では、幅 2 のグラフは深さ 25 で、幅 8 のグラフは深さ 9 でヒープが枯渇しました。幅を大きくすると参照数が増えるため、`maxrefs` も設定して幅を制限する必要があります。

コレクションのメソッド `toString()` は、[長い文字列](../README.ja.md#長い文字列による増幅)も経路の数だけ連結します。そのため、攻撃者は `maxdepth` と `maxrefs` の制限内でも、長い文字列を加えてヒープを枯渇させられます。`maxbytes` でストリームのバイト数も制限し、加えられる文字列の長さを抑える必要があります。`maxbytes` の値が大きすぎると、長い文字列を加えたペイロードを拒否できません。検証では、幅 2、深さ 14 のグラフに 10,000 文字の文字列を加えました。このペイロードはフィルタ `maxdepth=17;maxrefs=200;maxbytes=16384` を通過し、文字列化で 512 MiB のヒープが枯渇しました。フィルタが数える深さは、グラフの深さ 14 に、トランポリン、ルートオブジェクト、文字列の3つ分を加えた 17 です。`maxbytes=8192` に下げると、フィルタはこのペイロードを拒否しました。

標準クラス `BitSet` を加えたグラフは、長い文字列を加えたグラフよりもペイロードが小さく、`maxbytes` だけでは拒否しにくくなります。そのため、`maxarray` で配列の長さも制限する必要があります。検証では、幅 2、深さ 12 のグラフに 1,024 B の `BitSet` を加えました。このペイロードはフィルタ `maxdepth=17;maxrefs=200;maxbytes=8192` を通過し、文字列化で 512 MiB のヒープが枯渇しました。標準クラス `BitSet` のビットは `long` の配列としてストリームに書き出され、この検証での配列の長さは 128 です。`maxarray=100` を加えると、フィルタはこのペイロードを拒否しました。`maxarray` は文字列には適用されないため、`maxbytes` の代わりにはなりません。

`maxbytes` と `maxarray` だけでは Pufferfish を防げません。長い文字列や `BitSet` を加えない幅 2、深さ 25 のグラフのペイロードは 3,952 B です。検証では、このペイロードはフィルタ `maxbytes=8192;maxarray=100` を通過し、文字列化で 512 MiB のヒープが枯渇しました。そのため、`maxdepth` と `maxrefs` も設定する必要があります。

4つの制限を全て設定しても、攻撃者は制限に収まるようにグラフを調整できます。検証では、幅 2、深さ 13 のグラフに 800 B の `BitSet` を加えたペイロード (4,346 B) がフィルタ `maxdepth=17;maxrefs=200;maxbytes=8192;maxarray=100` を通過し、512 MiB のヒープを枯渇させました。[循環](../README.ja.md#循環による増幅)を加えて、更に小さいグラフでヒープを枯渇させられる場合もあります ([Java での例](../../turtles/java/README.ja.md#増幅)を参照)。グラフの大きさの制限だけでは Pufferfish を確実には防げないため、[クラスを制限する](#クラスを制限する)か、[逆直列化を別のプロセスに隔離する](#逆直列化を別のプロセスに隔離する)必要があります。

### child-recursive なメソッドを避ける

標準のコレクションなど、アプリケーション独自のクラス以外でノードになるクラスの逆直列化を全て禁止し、さらに独自のクラスで child-recursive なメソッドを避けると、Pufferfish を防げます。詳細は [Java における Pufferfish](README.ja.md#child-recursive-なメソッドを避ける) で説明しています。

### jdk では使えない対策

`jdk` には、[共有参照を拒否する](../README.ja.md#serialdos-と共通する対策)設定がありません。クラス `ObjectInputStream` は常に共有参照を復元します ([Java の jdk における SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) も参照)。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK 15): <https://github.com/openjdk/jdk/blob/jdk-15-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
8. `javax.management.BadAttributeValueExpException` source (OpenJDK 14): <https://github.com/openjdk/jdk/blob/jdk-14-ga/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
9. `java.util.BitSet` source (OpenJDK), `toString()`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/BitSet.java>
