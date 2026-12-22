---
title: Java における Pre-Allocation
linkTitle: Java
source-commit: 2268ae2b9a12
---

この文書では、Java での Pre-Allocation のうち、シリアライザによらず処理系だけで決まる部分を説明します。対象は、宣言長に応じて確保されるメモリの量、HotSpot が受け付ける配列の長さ、要素を待つ読み手が格納領域を保持する期間、及び処理系に関わる対策です。シリアライザが長さを読む方法、ペイロードの形式、シリアライザ自身の対策については、シリアライザごとの文書で説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/pre-allocation`)

## 実現方法

Java で [Pre-Allocation](../README.ja.md#仕組み) のコンテナに当たるのは、配列と、配列を格納領域に使うコレクションです。JVM は配列を連続した1つの領域として割り当て、長さは割り当てのときに確定します ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。したがって、ストリームから読んだ長さで配列を作るコードは、要素が届く前に配列全体を確保します。

Java で[要件](../README.ja.md#要件)が満たされる仕組みは次のとおりです。

- **宣言長**：配列の長さの型が `int` なので、宣言長の最大値は `Integer.MAX_VALUE` である[[1]](#参考文献)
- **要素より前の割り当て**：ストリーム中の長さで配列を作るコードがあれば満たされる (該当するコードはシリアライザごとの文書を参照)
- **入れ子**：`Object[]` は、ほかの配列やコレクションを要素として参照できる[[1]](#参考文献)

### 要素当たりのメモリ

確保されるメモリは、宣言長と要素1つの大きさの積に、ヘッダの大きさを足した量です。`byte[]` の要素1つは 1 B を、`Object[]` の要素1つは参照1つ分を占めます。Java 21 と 25 で 32 MiB のヒープを使って検証したところ、要素数 2,097,152 の `Object[]` 1つでヒープ使用量が 8 MiB 増えました。つまり、参照1つが 4 B を占めていました。Java 8 での増分は 6～10 MiB でした ([`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md#results) を参照)。

コレクションが作る格納領域の大きさは、ストリームに記録された要素数で決まります。`ArrayList` は、要素数と同じ長さの `Object[]` を作ります。`HashMap` は、エントリ数を負荷係数で割った値以上の最小の2の累乗を長さとするテーブルを作ります ([`jdk`](jdk.ja.md#実現方法)を参照)。

### `Integer.MAX_VALUE` 付近の長さ

HotSpot (OpenJDK の JVM) は、配列の長さに実装上の上限を設けています。この上限を *実装上限* と呼びます。実装上限は、`Integer.MAX_VALUE` から配列ヘッダの大きさ (8 B の語を単位とする) を引き、オブジェクトの整列単位に切り下げた値です[[3]](#参考文献) [[4]](#参考文献)。HotSpot は、実装上限を超える長さを、ヒープの大きさによらず拒否します。拒否された割り当ては、`Requested array size exceeds VM limit` というメッセージの `OutOfMemoryError` で失敗します[[2]](#参考文献)。したがって、実装上限は要素の型によらず、ヘッダの大きさとオブジェクトの整列単位で決まります。

以下の表は、Java 8～25 で 32 MiB のヒープを使い、`Integer.MAX_VALUE` 付近の長さの配列を割り当てた結果を示します。`byte[]`、`int[]`、`long[]`、`Object[]` のいずれでも結果は同じでした。

| オプション | `MAX_VALUE`、`MAX_VALUE - 1` | `MAX_VALUE - 2` | `MAX_VALUE - 3` 以下 |
|---|---|---|---|
| 既定 | VM limit | Java heap space | Java heap space |
| `-XX:-UseCompressedClassPointers` | VM limit | VM limit | Java heap space |
| `-XX:ObjectAlignmentInBytes=16` | VM limit | VM limit | Java heap space |

表の「VM limit」はメッセージ `Requested array size exceeds VM limit` を表します。「Java heap space」は、ヒープに収まらない割り当てのメッセージです。Java 25 で `-XX:+UseCompactObjectHeaders` を指定した結果は、既定のオプションの場合と同じでした。既定のオプションで実装上限に拒否されなかった最大の長さは `MAX_VALUE - 2` でした。この長さの割り当てが失敗した原因は、32 MiB のヒープに収まらないことだけでした。

したがって、宣言長が実装上限を超えると、シリアライザはメモリを確保しないまま失敗します。メモリを確保させるには、攻撃者は実装上限以下の宣言長をペイロードに書き込む必要があります。JDK のライブラリは、配列を広げるときの長さの上限を `Integer.MAX_VALUE - 8` (`SOFT_MAX_ARRAY_LENGTH`) にしています。ソースコードのコメントによると、`SOFT_MAX_ARRAY_LENGTH` は、JVM の実装上限を下回るよう余裕を持たせて決めた値です[[5]](#参考文献)。2016 年に公開されたペイロードは、宣言長に `Integer.MAX_VALUE - 8` を使っています。この値は、Java 8 の `ArrayList` の `MAX_ARRAY_SIZE` や、後のバージョンの `SOFT_MAX_ARRAY_LENGTH` と等しい値です。参照が 4 B の場合、この宣言長の `Object[]` 1つは約 8 GiB を占めます。公開されたペイロードの1つは、宣言長 `Integer.MAX_VALUE - 8` の `Object[]` を8段入れ子にした 114 B のストリームです。作者は、このペイロードがヒープを 64 GB 消費すると説明しています[[6]](#参考文献) [[7]](#参考文献)。

### 要素を待つ読み手

逆直列化を行うスレッドを *読み手* と呼びます。読み手が割り当てた格納領域は、要素を待つ間、使用中のままです。[`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) では、4つの読み手を順に起動し、要素数 2,097,152 の `Object[]` を宣言する同じペイロードを逆直列化させました。各読み手は、開いたままの専用のパイプからペイロードを読みました。Java 8、21、25 で 32 MiB のヒープを使って検証したところ、最初の3つの読み手が待つ間、ヒープ使用量は 24～25 MiB に達しました。4つ目の読み手はすぐに `OutOfMemoryError` で失敗しました。パイプを閉じると、最初の3つの読み手は `EOFException` を投げて終わりました。

## 対策

処理系やシリアライザによらず、[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことで Pre-Allocation を防げます。アプリケーションが信頼できないデータの逆直列化をやめられない場合は、ほかの対策を組み合わせる必要があります。この節では、Java のクラスとメモリに関わる対策を述べます。シリアライザに関わる対策は、シリアライザごとの文書で説明します。

### 要素の到着に合わせて格納領域を広げる

クラスの逆直列化のコードは、上限のある初期容量で格納領域を作り、要素の到着に合わせて広げられます。`ArrayList` の容量は、要素の追加につれて自動的に増えます[[8]](#参考文献)。したがって、初期容量に宣言長を使わず、要素を `ArrayList` へ読み込むクラスは、ストリーム中の実際の要素の分だけメモリを確保します。`InputStream.readNBytes(int)` も、バイトを段階的に読み込みます。`readNBytes` が確保するメモリは読んだバイト数に比例します。API ドキュメントには、`readNBytes` を非常に大きい長さで呼び出してもよいと記載されています[[9]](#参考文献)。Guava 24.1.1 は CVE-2018-10237 を修正しました。修正後の `AtomicDoubleArray` は、宣言長の配列ではなく、読んだ要素の数に応じて大きくなるビルダへ要素を読み込みます ([jdk の「配列の長さ」](../../../runtimes/java/jdk.ja.md#配列の長さ)を参照)。

Java 11～25 で 256 MiB のヒープを使い、100,000,000 個の要素を宣言する 52 B のストリームを2つのクラスで読み比べました。宣言長の `Object[]` を作るクラスでは、`ObjectInputStream` が `OutOfMemoryError` で失敗しました。初期容量を最大 1,024 に抑えた `ArrayList` へ要素を読み込むクラスは、宣言長の分のメモリを確保しませんでした。このクラスは、要素が尽きたところで `OptionalDataException` を投げて終わりました ([`examples/java/pre-allocation`](../../../../examples/java/pre-allocation/README.md) を参照)。

シリアライザ自身が復元する配列と JDK のコレクションには、格納領域を段階的に広げる対策を適用できません。これらの格納領域は、引き続き宣言長で割り当てられます。したがって、シリアライザによる検査と組み合わせる必要があります ([Java の jdk における Pre-Allocation](jdk.ja.md#割り当て前に宣言長を検査する)を参照)。

### 隔離して逆直列化する

ヒープ上限 (`-Xmx`) を設定した別の JVM で逆直列化すれば、ペイロードが確保させるメモリは当該 JVM のヒープに限られ、アプリケーションを動かす JVM は影響を受けません。アプリケーションは、`OutOfMemoryError` が起きた別の JVM を破棄できます。`-XX:+ExitOnOutOfMemoryError` を指定すれば、別の JVM は自ら終了します ([メモリ割り当て](../../../runtimes/java/README.ja.md#メモリ割り当て)を参照)。ヒープ上限は、ペイロードの形によらず、確保されるメモリの合計を抑えます。しかし、ヒープに収まる長さのコンテナは隔離した JVM でも割り当てられ、読み手が要素を待つ間、保持されたままになります。割り当ての前に入力を拒否するには、シリアライザによる長さの検査が必要です。

### シリアライザによる対策

**[割り当て前に宣言長を検査する](jdk.ja.md#割り当て前に宣言長を検査する)**、**[グラフと入力の大きさを制限する](jdk.ja.md#グラフと入力の大きさを制限する)**、**[クラスを制限する](jdk.ja.md#クラスを制限する)** の3つの対策はシリアライザがストリームを読む方法に依存するので、シリアライザごとの文書で説明します。

## 参考文献

1. *The Java Language Specification*, Java SE 21, chapter 10, *Arrays*: <https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html>
2. *Understand the OutOfMemoryError Exception* (Java SE Troubleshooting Guide): <https://docs.oracle.com/en/java/javase/21/troubleshoot/troubleshooting-memory-leaks.html>
3. HotSpot, `arrayOop.hpp` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/hotspot/share/oops/arrayOop.hpp>
4. HotSpot, `klass.cpp` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/hotspot/share/oops/klass.cpp>
5. `jdk.internal.util.ArraysSupport` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java>
6. Topolik @ Work, *Java Deserialization DoS - payloads*, 2016: <https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html>
7. Tomas Polesovsky, `ois-dos`, `OISHeapOverflowAttack.java`: <https://github.com/topolik/ois-dos/blob/master/src/main/java/cz/topolik/oisdos/OISHeapOverflowAttack.java>
8. `java.util.ArrayList` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/ArrayList.html>
9. `java.io.InputStream.readNBytes(int)` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/InputStream.html#readNBytes(int)>
