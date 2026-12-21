---
title: Java における Pre-Allocation
linkTitle: Java
source-commit: 6b07be78bfe4
---

Java での Pre-Allocation のうち、処理系だけで決まる部分を説明します。対象は、宣言長が確保させるメモリの量、HotSpot が受け付ける長さ、要素を待つ読み手が格納領域を保持する期間、及び処理系に関わる対策です。シリアライザが長さを読む方法、ペイロードの形式、シリアライザ自身の対策は、シリアライザごとの文書で説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/pre-allocation`)

## 実現方法

Java では、[Pre-Allocation](../README.ja.md#仕組み) のコンテナは、配列と、格納領域が配列のコレクションです。Java は配列を一塊で割り当て、長さは割り当てのときに決まります ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。したがって、長さを読んで同じ長さの配列を作るコードは、要素が届く前に配列全体を確保します。

[要件](../README.ja.md#要件)は次のように満たされます。

- **宣言長**：配列の長さは `int` なので、コンテナは `Integer.MAX_VALUE` 個までの要素を宣言できる[[1]](#参考文献)
- **要素より前の割り当て**：ストリーム中の長さから配列を作るコードは、シリアライザごとの文書で挙げる
- **入れ子**：`Object` の配列は、ほかの配列やコレクションを要素として参照できる[[1]](#参考文献)

### 要素当たりのメモリ

確保されるメモリは、宣言長と要素1つの大きさの両方に比例する量と、ヘッダの大きさの和です。`byte[]` の要素は 1 B を占め、`Object[]` の要素は参照を保持します。Java 21 と 25 で 32 MiB のヒープを使って検証したところ、要素数 2,097,152 の `Object[]` 1つでヒープ使用量が 8 MiB 増えました。参照1つは 4 B を占めていました。Java 8 での増分は 6～10 MiB でした ([`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md#results) を参照)。

コレクションの格納領域は、コレクションが宣言する大きさに従います。`ArrayList` は要素数と同じ長さの `Object[]` を作ります。`HashMap` は、負荷係数の下でエントリ数を収められる最小の2の累乗を長さとするテーブルを作ります ([`jdk`](jdk.ja.md#実現方法)を参照)。

### `Integer.MAX_VALUE` 付近の長さ

OpenJDK の JVM である HotSpot は、`Integer.MAX_VALUE` より配列ヘッダの分だけ小さい実装上限を超える配列長を、ヒープの大きさによらず拒否します。拒否された割り当ては、`Requested array size exceeds VM limit` というメッセージの `OutOfMemoryError` で失敗します[[2]](#参考文献)。実装上限は、`Integer.MAX_VALUE` から配列ヘッダの大きさ (8 B 単位の語数) を引き、オブジェクトの整列単位に切り下げた値です[[3]](#参考文献) [[4]](#参考文献)。実装上限は、要素の型ではなくヘッダの配置で決まります。

以下の表は、Java 8～25 で 32 MiB のヒープを使い、`Integer.MAX_VALUE` 付近の長さの配列を割り当てた結果を示します。`byte[]`、`int[]`、`long[]`、`Object[]` のいずれでも結果は同じでした。

| オプション | `MAX_VALUE`、`MAX_VALUE - 1` | `MAX_VALUE - 2` | `MAX_VALUE - 3` 以下 |
|---|---|---|---|
| 既定 | VM limit | Java heap space | Java heap space |
| `-XX:-UseCompressedClassPointers` | VM limit | VM limit | Java heap space |
| `-XX:ObjectAlignmentInBytes=16` | VM limit | VM limit | Java heap space |

表の「VM limit」はメッセージ `Requested array size exceeds VM limit` を表します。「Java heap space」はヒープに収まらない割り当てのメッセージです。Java 25 で `-XX:+UseCompactObjectHeaders` を指定した結果は、既定のオプションの場合と同じでした。既定のオプションで実装上限を通った最大の長さは `MAX_VALUE - 2` でした。この長さの割り当てが失敗した原因は、32 MiB のヒープが小さすぎることだけでした。

したがって、実装上限を超える宣言長は逆直列化処理にメモリを確保させず、メモリを確保させるには、ペイロードは実装上限以下の宣言長を書く必要があります。JDK のライブラリは、配列を広げるときの長さを `Integer.MAX_VALUE - 8` (`SOFT_MAX_ARRAY_LENGTH`) で止めます。ソースは、`SOFT_MAX_ARRAY_LENGTH` を、遭遇しそうな実装上限より小さくなるよう保守的に選んだ値と説明しています[[5]](#参考文献)。2016 年に公開されたペイロードは、`SOFT_MAX_ARRAY_LENGTH` と等しい値を宣言長に使います。この値は、Java 8 で `ArrayList` が定める `MAX_ARRAY_SIZE` と等しい値です。参照が 4 B の場合、この宣言長の `Object[]` 1つは約 8 GiB を占めます。これらのペイロードの1つは、このような `Object[]` を8段の入れ子にした 114 B のもので、作者はヒープを 64 GB 消費すると説明しています[[6]](#参考文献) [[7]](#参考文献)。

### 要素を待つ読み手

読み手が割り当てた格納領域は、読み手が要素を待つ間、使用中のままです。[`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) では、順に起動した4つのスレッドが、要素数 2,097,152 の `Object[]` を宣言する同じペイロードを逆直列化しました。各スレッドは、開いたままの専用のパイプから読みました。Java 8、21、25 で 32 MiB のヒープを使って検証したところ、最初の3つの読み手が待つ間、ヒープ使用量は 24～25 MiB に達しました。4つ目の読み手はすぐに `OutOfMemoryError` で失敗しました。パイプを閉じると、最初の3つの読み手は `EOFException` で終わりました。

## 対策

処理系やシリアライザによらず、[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことで Pre-Allocation を防げます。逆直列化をやめられない場合は、この節の対策を組み合わせる必要があります。この節では Java のクラスとメモリに関わる対策を述べ、残りはシリアライザごとの文書で述べます。

### 要素の到着に合わせて格納領域を広げる

クラスの逆直列化のコードは、上限のある初期容量で格納領域を作り、要素の到着に合わせて広げられます。`ArrayList` の容量は要素を追加するにつれて自動的に増えます[[9]](#参考文献)。したがって、要素を `ArrayList` に読み込むクラスは、宣言長ではなく、ストリームが実際に持つ要素の分だけメモリを確保します。`InputStream.readNBytes(int)` も同様にバイトを読みます。`readNBytes` が確保するメモリは読んだバイト数に比例し、ドキュメントは非常に大きい長さでも呼び出せると述べています[[8]](#参考文献)。Guava 24.1.1 は CVE-2018-10237 を修正しました。修正後の `AtomicDoubleArray` は、要素を宣言長の配列ではなく、要素の数に応じて大きくなるビルダへ読み込みます ([配列の長さ](../../../runtimes/java/jdk.ja.md#配列の長さ)を参照)。

Java 11～25 で 256 MiB のヒープを使って検証しました。ストリームが宣言する長さの `Object[]` を作るクラスは、100,000,000 個の要素を宣言する 52 B のストリームに対し `OutOfMemoryError` で失敗しました。初期容量 1,024 以下の `ArrayList` に同じ形式を読み込むクラスは、宣言長の分の割り当てを起こしませんでした。このクラスは要素が尽きたところで `OptionalDataException` を投げて終わりました ([`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) を参照)。

格納領域を段階的に広げる対策が及ぶのは、アプリケーションが書くクラスです。シリアライザ自身が再構築する配列と JDK のコレクションは、引き続き宣言長から割り当てるので、シリアライザの検査と組み合わせる必要があります ([`jdk`](jdk.ja.md#割り当て前に宣言長を検査する)を参照)。

### 隔離して逆直列化する

ヒープ上限 (`-Xmx`) のある別の JVM で逆直列化すれば、ペイロードが確保させるメモリは当該 JVM のヒープに収まり、アプリケーションの JVM のヒープは影響を受けません。別の JVM は、`OutOfMemoryError` の後に破棄するか、`-XX:+ExitOnOutOfMemoryError` で終了させられます ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。ヒープ上限は全てのペイロードを抑えます。しかし、ヒープに収まる長さのコンテナは、隔離した JVM でも割り当てられ、読み手が要素を待つ間保持されます。割り当ての前に入力を拒否するには、シリアライザの長さの検査が必要です。

### シリアライザによる対策

**[割り当て前に宣言長を検査する](jdk.ja.md#割り当て前に宣言長を検査する)**、**[グラフと入力の大きさを制限する](jdk.ja.md#グラフと入力の大きさを制限する)**、**[クラスを制限する](jdk.ja.md#クラスを制限する)** の3つはシリアライザがストリームを読む方法で決まるので、シリアライザごとの文書で述べます。

## 参考文献

1. *The Java Language Specification*, Java SE 21, chapter 10, *Arrays*: <https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html>
2. *Understand the OutOfMemoryError Exception* (Java SE Troubleshooting Guide): <https://docs.oracle.com/en/java/javase/21/troubleshoot/troubleshooting-memory-leaks.html>
3. HotSpot, `arrayOop.hpp` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/hotspot/share/oops/arrayOop.hpp>
4. HotSpot, `klass.cpp` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/hotspot/share/oops/klass.cpp>
5. `jdk.internal.util.ArraysSupport` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java>
6. Topolik @ Work, *Java Deserialization DoS - payloads*, 2016: <https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html>
7. Tomas Polesovsky, `ois-dos`, `OISHeapOverflowAttack.java`: <https://github.com/topolik/ois-dos/blob/master/src/main/java/cz/topolik/oisdos/OISHeapOverflowAttack.java>
8. `java.io.InputStream.readNBytes(int)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/InputStream.html#readNBytes(int)>
9. `java.util.ArrayList` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/ArrayList.html>
