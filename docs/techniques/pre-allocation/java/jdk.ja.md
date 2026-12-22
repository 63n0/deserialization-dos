---
title: Java の jdk における Pre-Allocation
linkTitle: jdk
source-commit: fe90a51d3f93
---

識別子：`java/jdk/pre-allocation`

Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で Pre-Allocation を実現する方法を説明します。要素当たりのメモリ、HotSpot が受け付ける配列の長さ、要素を待つ読み手、及び処理系に関わる対策については、[Java における Pre-Allocation](README.ja.md) で説明します。

## 実現方法

`jdk` でコンテナに当たるのは、ストリーム中の配列と、ストリームに記録された要素数で `readObject` が配列を作るコレクションです。攻撃者は、JDK の外のクラスを使う必要がありません。

`jdk` で[要件](../README.ja.md#要件)が満たされる仕組みは次のとおりです。

- **宣言長**：ストリームは、配列の長さ、`ArrayList` の要素数、及び `HashMap` のエントリ数を記録する
- **要素より前の割り当て**：`ObjectInputStream` とコレクションの `readObject` は、要素を読む前に、読んだ長さで配列を作る ([コンテナ](#コンテナ)を参照)
- **入れ子**：`Object[]`、`ArrayList`、`HashMap` の要素はオブジェクトとして読まれるので、要素に別のコンテナを置ける

### コンテナ

ストリームは、配列をクラス記述子、要素の数、要素の値の並びで表します[[1]](#参考文献)。`ObjectInputStream.readArray` はクラス記述子と長さを読み、配列について直列化フィルタに問い合わせます。次に `Array.newInstance` で配列を作ってから、初めて要素を読みます[[2]](#参考文献)。攻撃者は、`byte[]` や `Object[]` など、どの型の配列も使えます。

一部のコレクションの `readObject` は、要素より先に要素数を読み、読んだ要素数に合わせて配列を作ります[[3]](#参考文献) [[4]](#参考文献)。

- **`ArrayList`**：フィールド `size` を読み、同じ長さの `Object[]` を作る
- **`HashMap`**：エントリ数を読み、エントリ数を負荷係数で割った値以上の最小の2の累乗 (最大 $2^{30}$) を長さとするテーブルを作る

`ArrayList` と `HashMap` は、どちらも配列を作る前に、作ろうとする長さを直列化フィルタで検査するよう `ObjectInputStream` に求めます[[3]](#参考文献) [[4]](#参考文献)。JDK のほかの一部のクラスも、同じように検査を求めます。検査を求めるクラスは[配列の長さ](../../../runtimes/java/jdk.ja.md#配列の長さ)に挙げています。

### ペイロードの書き出し

コンテナ1つのペイロードを作るには、コンテナに大きい長さを宣言し、長さの直後でストリームを終わらせます。例えば、67,108,864 個の要素を宣言する `byte[]` のストリームは 27 B で、同じ数の要素を宣言する `Object[]` のストリームは 44 B です。`ObjectOutputStream` は、渡された配列の実際の長さをストリームに書き込みます。したがって、要素の数より大きい長さを宣言するには、ストリームの文法に従ってバイト列を組み立てるか、`ObjectOutputStream` が書き込んだ長さを後から書き換える必要があります[[1]](#参考文献) [[6]](#参考文献)。

複数のコンテナを含むペイロードでは、ルートオブジェクトである `Object[]` が各コンテナを参照します。最後以外のコンテナには、要素を全て含める必要があります。要素は `null` でも構いません。ただし、`null` 1つもストリーム上で 1 B を占めます。例えば、ルートオブジェクトが `Object[]` を4つ参照するペイロードは 6,291,540 B です。各 `Object[]` の要素数は 2,097,152 です。

入れ子のペイロードでは、各コンテナの最初の要素を次のコンテナにし、最後のコンテナの長さの直後でストリームを終わらせます。2016 年に公開されたペイロードも、この入れ子の形です[[5]](#参考文献) [[6]](#参考文献)。入れ子を1段深くするたびに、コンテナ1つの記述が加わります。`Object[]` のクラス記述子はストリームに一度だけ書き込まれ、2回目以降は後方参照に置き換わります。したがって、1段当たりの増分は 10 B です。それぞれ要素数 2,097,152 を宣言する `Object[]` を4段入れ子にしたペイロードは 74 B です。

## 再現

[dsdos](../../../../tools/java/README.md) でペイロードを生成し、子プロセスでテストできます。最初のコマンドは、宣言長 2,097,152 の `Object[]` 1つからなるペイロードを生成します。次の2つのコマンドは、64 MiB のヒープで `byte[]` 1つと `ArrayList` 1つをテストします。`byte[]` の宣言長は 67,108,864 です。`ArrayList` の宣言長は 16,777,216 です。最後の2つのコマンドは、32 MiB のヒープで、ルートオブジェクトが参照する4つの `Object[]` と4段入れ子の `Object[]` をテストします。

```bash
./dsdos java generate java/jdk/pre-allocation --param declared-length=2097152 --out pre-allocation.bin
./dsdos java test java/jdk/pre-allocation --param node=byte-array --param declared-length=67108864 --memory 64m
./dsdos java test java/jdk/pre-allocation --param node=arraylist --param declared-length=16777216 --memory 64m
./dsdos java test java/jdk/pre-allocation --param declared-length=2097152 --param count=4 --memory 32m
./dsdos java test java/jdk/pre-allocation --param declared-length=2097152 --param depth=4 --memory 32m
```

パラメータは [Java の dsdos](../../../../tools/java/README.md#parameters-of-javajdkpre-allocation) で説明しています。`node` はコンテナのクラスを `byte-array`、`object-array`、`arraylist`、`hashmap` から選びます。`declared-length` は各コンテナの宣言長です。`count` はルートオブジェクトが参照するコンテナの数で、`depth` は入れ子の深さ (入れ子にするコンテナの数) です ([ペイロードの書き出し](#ペイロードの書き出し)を参照)。

## 影響

コンテナ1つのペイロードを読むと、`ObjectInputStream` は宣言長の分の配列を割り当てようとします。配列がヒープに収まらない場合、割り当てはすぐに `OutOfMemoryError` で失敗します。メモリは確保されないので、アプリケーションが後で行う割り当てには影響しません ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。配列がヒープに収まる場合、`ObjectInputStream` は配列を確保した後で、要素の不足により失敗します。逆直列化するスレッドが要素を待つ間、配列は使用中のままです ([要素を待つ読み手](README.ja.md#要素を待つ読み手)を参照)。複数のコンテナや入れ子のコンテナを含むペイロードでは、先に読んだコンテナが全て使用中のまま残ります。したがって、攻撃者は、1つずつならヒープに収まるコンテナを重ねて、ヒープを使い切ることができます。

### 観測結果

以下の表は、Eclipse Temurin (64 ビットの HotSpot) の Java 8、11、17、21、25 で、32 MiB のヒープを使って計測した結果を示します。各 `Object[]` は要素数 2,097,152 を宣言し、8 MiB を占めます。

| ペイロード | ストリーム | 結果 |
|---|---:|---|
| `Object[]` 1つ | 44 B | `EOFException` |
| 3段入れ子の `Object[]` | 64 B | `EOFException` |
| 4段入れ子の `Object[]` | 74 B | `OutOfMemoryError` |
| ルートオブジェクトが参照する3つの `Object[]` | 4,194,378 B | `EOFException` |
| ルートオブジェクトが参照する4つの `Object[]` | 6,291,540 B | `OutOfMemoryError` |

全ての Java のバージョンで結果は同じでした。ヒープには3つのコンテナまでが同時に収まり、4つ目は収まりませんでした。コンテナが4つの場合、入れ子のペイロードは 74 B でしたが、ルートオブジェクトが4つを参照するペイロードは 6,291,540 B でした。コンテナをルートオブジェクトが参照するペイロードは、最初の3つのコンテナの要素を全て含むからです。

フィルタがない場合、ヒープより大きい格納領域を宣言する単独のコンテナでは、`ObjectInputStream` は配列の割り当てに失敗しました。Java 21 で 64 MiB のヒープを使い、4つのストリームを検証しました。1つ目は、67,108,864 個の要素を宣言する `byte[]` (27 B) です。2つ目と3つ目は、要素数 16,777,216 の `Object[]` (44 B) と `ArrayList` (57 B) です。4つ目は、エントリ数 12,582,912 の `HashMap` (81 B) です。`ObjectInputStream` は、どのストリームでも `OutOfMemoryError` で失敗しました。

## 対策

この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。

[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)以外の対策と、`jdk` での扱いは以下の表のとおりです。

| 手法の対策 | 対策する箇所 | `jdk` での扱い |
|---|---|---|
| 割り当て前に宣言長を検査する | シリアライザ | `maxarray`。ストリーム中の配列と、検査を求める JDK のクラスに及ぶ |
| グラフと入力の大きさを制限する | シリアライザ | `maxdepth` が入れ子を、`maxbytes` が複数のコンテナを抑える |
| クラスを制限する | シリアライザ | 検査を求めずに割り当てるクラスを拒否できる。配列の長さは制限できない |
| 隔離して逆直列化する | 処理系 | ヒープ枯渇の影響をアプリケーションから切り離す |
| 要素の到着に合わせて格納領域を広げる | アプリケーションのクラス | アプリケーション独自のクラスにだけ使える |

### 割り当て前に宣言長を検査する

`maxarray` を設定した直列化フィルタは、長さが上限を超える配列を、`ObjectInputStream` が作る前に拒否します[[2]](#参考文献) [[7]](#参考文献) [[8]](#参考文献)。`ObjectInputStream` は、ストリーム中の全ての配列について、長さを添えてフィルタに問い合わせます。`ArrayList`、`HashMap`、及び [jdk の「配列の長さ」](../../../runtimes/java/jdk.ja.md#配列の長さ)に挙げたほかのクラスが検査を求める配列についても、`ObjectInputStream` はフィルタに問い合わせます。Java 8～25 で、`jdk.serialFilter` に `maxarray=1024` を設定して検証しました。このフィルタは、[コンテナ](#コンテナ)で挙げた配列、`ArrayList`、`HashMap` のいずれについても、67,108,864 個の要素を宣言するものを拒否しました。`ObjectInputStream` は、割り当ての前に `InvalidClassException` を投げました。

JDK の外のクラスは、配列の長さの検査をフィルタに依頼できません。JDK のクラスが検査を求めるときに使うメソッドは公開されていないからです。したがって、JDK の外のクラスが `readObject` の中で、読んだ長さで配列を作る場合、`maxarray` は配列の長さを制限しません。Guava 24.1 までの `AtomicDoubleArray` は、この方法で配列を作っていました[[9]](#参考文献)。[jdk の「配列の長さ」](../../../runtimes/java/jdk.ja.md#配列の長さ)での検証では、`maxarray` を設定しても、`ObjectInputStream` は `OutOfMemoryError` で失敗しました。読んだストリームは、100,000,000 個の要素を宣言していました。

**直列化プロキシ**を使うと、JDK の外のクラスの格納領域も `maxarray` の対象にできます。クラスは `writeReplace` で、自身の代わりにプロキシオブジェクトをストリームに書き出します。プロキシオブジェクトは要素を `Object[]` のフィールドに保持し、逆直列化の後に `readResolve` でクラスのインスタンスを復元します[[10]](#参考文献) [[11]](#参考文献)。要素の配列はストリーム中のフィールドになるので、`ObjectInputStream` が配列を作る前に、フィルタが配列の長さを検査します。ただし、クラス自身は、プロキシオブジェクトを経由しない読み込みを拒否する必要があります。拒否するには、`InvalidObjectException` を投げる `readObject` を定義する必要があります。拒否しない場合、攻撃者はクラスを直接指定したストリームを送り、プロキシオブジェクトを経由せずにクラスを読み込ませられます。

Java 11～25 で `maxarray=1000` を設定して検証しました。要素数 100,000,000 の `Object[]` を宣言するプロキシオブジェクトのストリーム (115 B) は、`InvalidClassException` で拒否されました。この宣言長の配列を `readObject` の中で作るクラスのストリーム (52 B) では、`ObjectInputStream` は `OutOfMemoryError` で失敗しました。プロキシオブジェクトを使うクラスを直接指定したストリーム (43 B) では、`readObject` が `InvalidObjectException` を投げました。これらの結果は [`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) で再現できます。

`maxarray` は配列を1つずつ制限します。上限を下回る配列でも、複数並べたり入れ子にしたりすれば、格納領域の合計は大きくなります。したがって、[グラフと入力の大きさを制限する](#グラフと入力の大きさを制限する)対策も必要です。

### グラフと入力の大きさを制限する

`maxdepth` はグラフの深さを制限するので、入れ子の深さを抑えられます。`maxbytes` はストリームから読むバイト数を制限するので、最後のコンテナより前に置けるコンテナの数を抑えられます。最後以外のコンテナは要素を全て含む必要があるからです[[8]](#参考文献)。Java 8～25 で、4段入れ子の `Object[]` のペイロードを検証しました。`maxdepth=3` のフィルタは、このペイロードを拒否しました。`maxdepth=4` 又は `maxbytes=4194304` のフィルタはこのペイロードを通し、`ObjectInputStream` は `OutOfMemoryError` で失敗しました。ルートオブジェクトが4つの `Object[]` を参照するペイロードは、`maxbytes=4194304` のフィルタで拒否されました。

どちらの制限でも、1つのコンテナが宣言する長さは抑えられません。単独のコンテナは深さが 1 で、ストリームも 27～81 B しかないからです。`maxdepth` と `maxbytes` は、`maxarray` を補う制限として使えます。ただし、`maxdepth` を小さくしすぎると、入れ子の構造を含む正当なデータも拒否されます。

### クラスを制限する

フィルタにクラスの許可リストを設定すると、長さの検査を求めずに格納領域を作るクラスのうち、アプリケーションが逆直列化する必要のないライブラリのクラスなどを拒否できます。一方、配列と、`ArrayList` や `HashMap` のようなコレクションは、通常、許可リストに残す必要があります。許可リストで受け付けた配列やコレクションの長さは制限されません[[5]](#参考文献) [[12]](#参考文献)。したがって、許可リストは `maxarray` と組み合わせる必要があります。

### 処理系による対策

**[隔離して逆直列化する](README.ja.md#隔離して逆直列化する)**対策として、ヒープ上限を設定した別の JVM で逆直列化できます。この方法では、ペイロードの形によらず、`OutOfMemoryError` は当該 JVM の中だけで起きます。

### アプリケーションのクラスによる対策

**[要素の到着に合わせて格納領域を広げる](README.ja.md#要素の到着に合わせて格納領域を広げる)**対策として、アプリケーション独自のクラスを、宣言長の分のメモリを確保しないように実装できます。ストリーム中の配列と JDK のコレクションの格納領域は引き続き宣言長の分だけ確保されるので、[割り当て前に宣言長を検査する](#割り当て前に宣言長を検査する)対策も必要です。

## 付録：プロキシクラス記述子

2016 年の記事では、9 B のストリームも公開されました。このストリームは、プロキシクラス記述子に列挙するインタフェースの数を `Integer.MAX_VALUE - 8` と宣言します。`ObjectInputStream` は、宣言された数に従って、インタフェース名を格納する配列を作ります[[5]](#参考文献) [[13]](#参考文献)。`ObjectInputStream` は、65,535 を超えるインタフェースの数を、配列を作る前に拒否します[[2]](#参考文献)。Java 8～25 で検証したところ、`ObjectInputStream` は `InvalidObjectException` (interface limit exceeded) を投げました。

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
