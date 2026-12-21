---
title: Java の jdk における Pre-Allocation
linkTitle: jdk
source-commit: 6b1ede353039
---

識別子：`java/jdk/pre-allocation`

Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で Pre-Allocation を実現する方法を説明します。要素当たりのメモリ、HotSpot が受け付ける長さ、及び処理系に関わる対策は、[Java における Pre-Allocation](README.ja.md) で説明します。

## 実現方法

`jdk` でのコンテナは、ストリーム中の配列と、ストリーム中の大きさから `readObject` が配列を作るコレクションです。JDK の外のクラスは必要ありません。

[要件](../README.ja.md#要件)は次のように満たされます。

- **宣言長**：ストリームは、配列の長さ、`ArrayList` の要素数、及び `HashMap` のエントリ数を記録する
- **要素より前の割り当て**：`ObjectInputStream` とコレクションの `readObject` は、要素を読む前に長さから配列を作る。[コンテナ](#コンテナ)を参照
- **入れ子**：`Object[]`、`ArrayList`、`HashMap` の要素はオブジェクトとして読まれるので、別のコンテナにできる

### コンテナ

ストリームは、配列をクラス記述子、要素の数、要素の値の並びで表します[[1]](#参考文献)。`ObjectInputStream.readArray` はクラス記述子と長さを読み、配列について直列化フィルタに問い合わせます。次に `Array.newInstance` で配列を作り、その後で初めて要素を読みます[[2]](#参考文献)。配列の型は、`byte[]` や `Object[]` など何でも構いません。

一部のコレクションの `readObject` は、要素より先に大きさを読み、大きさに合わせた配列を作ります[[3]](#参考文献) [[4]](#参考文献)。

- **`ArrayList`**：フィールド `size` を読み、同じ長さの `Object[]` を作る
- **`HashMap`**：エントリ数を読み、エントリ数を負荷係数で割った値以上の最小の2の累乗 (最大 $2^{30}$) を長さとするテーブルを作る

どちらも、配列を作る前に、配列の長さを直列化フィルタで検査するよう `ObjectInputStream` に求めます[[3]](#参考文献) [[4]](#参考文献)。JDK のほかのクラスも同様に検査を求めます。検査を求めるクラスは[配列の長さ](../../../runtimes/java/jdk.ja.md#配列の長さ)に挙げています。

### ペイロードの書き出し

コンテナ1つのペイロードは、大きい長さを宣言し、長さの直後でストリームが終わります。例えば、67,108,864 個の要素を宣言する `byte[]` のストリームは 27 B で、`Object[]` で同じ宣言をしたストリームは 44 B です。`ObjectOutputStream` は、渡された配列の実際の長さを書きます。したがって、持つ要素より大きい長さを宣言するストリームは、ストリームの文法に従ってバイト単位で書くか、`ObjectOutputStream` が書いたストリームの長さを書き換えて作ります[[1]](#参考文献) [[6]](#参考文献)。

複数のコンテナを持つペイロードは、コンテナをルートオブジェクトの `Object[]` の下に置きます。最後以外のコンテナは要素を全て持ちます。要素は `null` でも構いません。`null` 1つはストリーム上で 1 B を占めます。したがって、ルートオブジェクトの下に4つの `Object[]` を置いたペイロードは 6,291,540 B です。各 `Object[]` の要素数は 2,097,152 です。

入れ子のペイロードでは、各コンテナの最初の要素が次のコンテナで、最後のコンテナの長さの直後でストリームが終わります。2016 年に公開されたペイロードも、各コンテナの最初の要素を次のコンテナにしています[[5]](#参考文献) [[6]](#参考文献)。入れ子が1段深くなるたびに、コンテナ1つの記述が加わります。`Object[]` のクラス記述子は一度だけ書かれ、以降は後方参照で参照されるので、1段は 10 B です。要素数 2,097,152 をそれぞれ宣言する `Object[]` を4段入れ子にしたペイロードは 74 B です。

## 再現

[dsdos](../../../../tools/java/README.md) でペイロードを生成し、子プロセスでテストできます。最初のコマンドは、要素数 2,097,152 を宣言する `Object[]` 1つのペイロードを生成します。次の2つのコマンドは、64 MiB のヒープで `byte[]` 1つと `ArrayList` 1つをテストします。`byte[]` の宣言長は 67,108,864 です。`ArrayList` は 16,777,216 個の要素を宣言します。最後の2つは、32 MiB のヒープで、ルートオブジェクトの下の4つの `Object[]` と、4段入れ子の `Object[]` をテストします。

```bash
./dsdos java generate java/jdk/pre-allocation --param declared-length=2097152 --out pre-allocation.bin
./dsdos java test java/jdk/pre-allocation --param node=byte-array --param declared-length=67108864 --memory 64m
./dsdos java test java/jdk/pre-allocation --param node=arraylist --param declared-length=16777216 --memory 64m
./dsdos java test java/jdk/pre-allocation --param declared-length=2097152 --param count=4 --memory 32m
./dsdos java test java/jdk/pre-allocation --param declared-length=2097152 --param depth=4 --memory 32m
```

パラメータは [Java の dsdos](../../../../tools/java/README.md#parameters-of-javajdkpre-allocation) で説明しています。`node` はコンテナのクラスを `byte-array`、`object-array`、`arraylist`、`hashmap` から選びます。`declared-length` は各コンテナの宣言長、`count` はルートオブジェクトの下のコンテナの数、`depth` は入れ子のコンテナの数です ([ペイロードの書き出し](#ペイロードの書き出し)を参照)。

## 影響

コンテナ1つで、`ObjectInputStream` は宣言長の分のメモリを確保し、その後で要素の不足により失敗します。配列がヒープに収まらない場合、割り当てはすぐに `OutOfMemoryError` で失敗します。何も確保されないので、アプリケーションのその後の割り当ては成功します ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。配列がヒープに収まる場合、読み手が要素を待つ間、配列は使用中のままです ([要素を待つ読み手](README.ja.md#要素を待つ読み手)を参照)。複数のコンテナや入れ子のコンテナは、先に読んだ全てのコンテナを使用中に保つので、コンテナ1つずつなら収まるヒープも使い切らせます。

### 観測結果

以下の表は、Eclipse Temurin (64 ビットの HotSpot) の Java 8、11、17、21、25 で、32 MiB のヒープを使って計測した結果を示します。各 `Object[]` は要素数 2,097,152 を宣言し、8 MiB を占めます。

| ペイロード | ストリーム | 結果 |
|---|---:|---|
| `Object[]` 1つ | 44 B | `EOFException` |
| 3段入れ子の `Object[]` | 64 B | `EOFException` |
| 4段入れ子の `Object[]` | 74 B | `OutOfMemoryError` |
| ルートオブジェクトの下の3つの `Object[]` | 4,194,378 B | `EOFException` |
| ルートオブジェクトの下の4つの `Object[]` | 6,291,540 B | `OutOfMemoryError` |

全ての Java のバージョンで結果は同じでした。ヒープには3つのコンテナまでが同時に収まり、4つ目は収まりませんでした。コンテナが4つの場合、入れ子のペイロードは 74 B でしたが、ルートオブジェクトの下に4つ置いたペイロードは 6,291,540 B でした。先の3つのコンテナの要素を持つからです。

フィルタがなくても、より大きい長さを宣言する単独のコンテナで、割り当てはヒープ不足により失敗しました。Java 21 で 64 MiB のヒープを使って検証したところ、67,108,864 個の要素を宣言する `byte[]` (27 B) は `OutOfMemoryError` で終わりました。要素数 16,777,216 の `Object[]` (44 B) と `ArrayList` (57 B) も `OutOfMemoryError` で終わりました。エントリ数 12,582,912 の `HashMap` (81 B) も同様でした。

## 対策

この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。

[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことのほか、`jdk` での対策は以下の表のとおりです。

| 手法の対策 | 対策する箇所 | `jdk` での扱い |
|---|---|---|
| 割り当て前に宣言長を検査する | シリアライザ | `maxarray`。ストリーム中の配列と、検査を求める JDK のクラスに及ぶ |
| グラフと入力の大きさを制限する | シリアライザ | `maxdepth` が入れ子を、`maxbytes` が複数のコンテナを抑える |
| クラスを制限する | シリアライザ | 検査なしに割り当てるクラスを拒否できる。配列は残る |
| 隔離して逆直列化する | 処理系 | ヒープ枯渇の影響をアプリケーションから切り離す |
| 要素の到着に合わせて格納領域を広げる | アプリケーションのクラス | アプリケーション独自のクラスにだけ使える |

### 割り当て前に宣言長を検査する

`maxarray` を設定した直列化フィルタは、長さが上限を超える配列を、`ObjectInputStream` が作る前に拒否します[[2]](#参考文献) [[7]](#参考文献) [[8]](#参考文献)。フィルタは、ストリーム中の全ての配列と、`ArrayList`、`HashMap`、及び[配列の長さ](../../../runtimes/java/jdk.ja.md#配列の長さ)に挙げたほかのクラスが検査を求める配列について、長さとともに問い合わせを受けます。Java 8～25 で、`jdk.serialFilter` に `maxarray=1024` を設定して検証しました。このフィルタは、[コンテナ](#コンテナ)の各クラスで 67,108,864 個の要素を宣言するコンテナを拒否しました。逆直列化は、割り当ての前に `InvalidClassException` で失敗しました。

JDK の外のクラスは検査を求められません。JDK のクラスが使うメソッドは公開されていないからです。したがって、`maxarray` は、JDK の外のクラスが `readObject` の中で、読んだ長さから作る配列には及びません。Guava 24.1 までの `AtomicDoubleArray` はこの方法で配列を作っていました[[9]](#参考文献)。[配列の長さ](../../../runtimes/java/jdk.ja.md#配列の長さ)の検証では、100,000,000 個の要素を宣言するストリームが、`maxarray` を設定してもヒープを使い切りました。

**直列化プロキシ**を使うと、JDK の外のクラスの格納領域も `maxarray` の対象にできます。クラスは `writeReplace` で、要素を `Object[]` のフィールドに持つプロキシオブジェクトを書き出します。プロキシオブジェクトは `readResolve` でクラスのインスタンスを再構築します[[10]](#参考文献) [[11]](#参考文献)。配列がストリーム中のフィールドになるので、フィルタは `ObjectInputStream` が配列を作る前に長さを検査します。ただし、クラス自身は、プロキシオブジェクトを経由しない読み込みを拒否する必要があります。例えば、`InvalidObjectException` を投げる `readObject` を定義すれば、プロキシオブジェクトを経由しない読み込みを拒否できます。拒否しない場合、攻撃者は、クラスを直接指定したストリームで、プロキシオブジェクトを経由せずにクラスを読み込ませられます。

Java 11～25 で `maxarray=1000` を設定して検証しました。要素数 100,000,000 の `Object[]` を宣言するプロキシオブジェクトのストリーム (115 B) は、`InvalidClassException` で拒否されました。この宣言長から `readObject` の中で配列を作るクラス (52 B) は、`OutOfMemoryError` で終わりました。プロキシオブジェクトを使うクラスを直接指定したストリーム (43 B) は、`InvalidObjectException` で終わりました。これらの結果は [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) で再現できます。

`maxarray` は配列を1つずつ制限します。上限を下回る複数の配列や入れ子の配列は合計すると大きくなるので、[グラフと入力の大きさを制限する](#グラフと入力の大きさを制限する)対策も必要です。

### グラフと入力の大きさを制限する

`maxdepth` はグラフの深さを制限するので、入れ子の深さを抑えます。`maxbytes` はストリームから読むバイト数を制限するので、最後のコンテナより前にペイロードが持つ完全なコンテナの数を抑えます[[8]](#参考文献)。Java 8～25 で、4段入れ子の `Object[]` のペイロードを検証しました。`maxdepth=3` はこのペイロードを拒否しました。`maxdepth=4` 又は `maxbytes=4194304` の下では、同じペイロードがフィルタを通り、逆直列化は `OutOfMemoryError` で終わりました。ルートオブジェクトの下に4つの `Object[]` を置いたペイロードは、`maxbytes=4194304` が拒否しました。

どちらの制限も、1つのコンテナが宣言する長さを抑えません。単独のコンテナは深さが 1 で、ストリームも 27～81 B だからです。`maxdepth` と `maxbytes` は `maxarray` を補う制限です。厳しい `maxdepth` は、入れ子の構造を持つ通常のデータも拒否します。

### クラスを制限する

フィルタに設定したクラスの許可リストは、フィルタへ問い合わせずに格納領域を作る `readObject` を持つクラスを拒否できます。例えば、アプリケーションが逆直列化しないライブラリのクラスです。配列と、`ArrayList` や `HashMap` のようなコレクションは、通常は許可リストに残す必要があり、受け付けても長さは制限されません[[5]](#参考文献) [[12]](#参考文献)。したがって、許可リストは `maxarray` と組み合わせる必要があります。

### 処理系による対策

**[隔離して逆直列化する](README.ja.md#隔離して逆直列化する)**対策では、ヒープ上限のある別の JVM で逆直列化します。ペイロードの形によらず、`OutOfMemoryError` は当該 JVM の中に留まります。

### アプリケーションのクラスによる対策

**[要素の到着に合わせて格納領域を広げる](README.ja.md#要素の到着に合わせて格納領域を広げる)**対策は、アプリケーション独自のクラスが宣言長の分を確保しないようにします。ストリーム中の配列と JDK のコレクションは引き続き宣言長の分を確保するので、[割り当て前に宣言長を検査する](#割り当て前に宣言長を検査する)対策は依然として必要です。

## 付録：プロキシクラス記述子

2016 年の記事は、ストリーム中の数から、プロキシクラス記述子のインタフェースのための配列を `ObjectInputStream` に作らせる 9 B のストリームも公開しました[[5]](#参考文献) [[13]](#参考文献)。ストリームは `Integer.MAX_VALUE - 8` 個のインタフェースを宣言します。OpenJDK 8～25 は、65,535 を超える数を、配列を作る前に拒否します[[2]](#参考文献)。Java 8～25 で検証したところ、ストリームは `InvalidObjectException` (interface limit exceeded) で終わりました。

## 参考文献

1. *Java Object Serialization Specification*, chapter 6, *Object Serialization Stream Protocol*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputStream` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java>
3. `java.util.ArrayList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/ArrayList.java>
4. `java.util.HashMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashMap.java>
5. Topolik @ Work, *Java Deserialization DoS - payloads*, 2016: <https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html>
6. Tomas Polesovsky, `ois-dos`, `OISHeapOverflowAttack.java`: <https://github.com/topolik/ois-dos/blob/master/src/main/java/cz/topolik/oisdos/OISHeapOverflowAttack.java>
7. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
8. `java.io.ObjectInputFilter.Config` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.Config.html>
9. Guava, *CVE-2018-10237*: <https://github.com/google/guava/wiki/CVE-2018-10237>
10. *Java Object Serialization Specification*, section 2.5, *The writeReplace Method*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/output.html>
11. *Java Object Serialization Specification*, section 3.7, *The readResolve Method*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/input.html>
12. OWASP Foundation, *Deserialization of untrusted data*: <https://community.owasp.org/vulnerabilities/Deserialization_of_untrusted_data>
13. `ois-dos`, `README.md`: <https://github.com/topolik/ois-dos/blob/master/README.md>
