---
title: Java の jdk における Pre-Allocation
linkTitle: jdk
source-commit: 47cbb29dbdcc
---

識別子：`java/jdk/pre-allocation`

Java 組み込みのシリアライザ `jdk` (`java.io.ObjectInputStream`) を使う Pre-Allocation の実現方法を説明します。Java の配列長と仮想マシンの割り当て上限は、[Java における Pre-Allocation](README.ja.md) で説明します。

## 実現方法

Java 直列化ストリームは、配列のクラス記述子、要素数、要素の値を記録します [[2]](#参考文献)。`ObjectInputStream` はクラス記述子と要素数を読み、配列を割り当ててから要素を読みます [[1]](#参考文献)。入力は大きな要素数の直後で終わる形にできます。配列の割り当てを試みた後で、不足した要素の読み込みが失敗します。

dsdos の単一配列形式は、空の `byte[]` を直列化し、要求した長さで要素数を書き換え、要素を含まないストリームを生成します。複数配列形式は、複数の `byte[]` を含む `Object[]` を直列化します。ストリームを読むと、オブジェクト配列と内側の配列が順に割り当てられます [[1]](#参考文献) [[2]](#参考文献)。複数配列形式には内側の配列の全データが含まれるため、ストリームの大きさは配列長の合計に応じて増えます。

配列内にある配列も、同じ順序で割り当てられます。最外層の配列を先に割り当て、ストリームが要素へ到達した時点で内側の配列を割り当てます [[1]](#参考文献) [[2]](#参考文献)。[入れ子の配列](../README.ja.md#入れ子の配列)では、より深いグラフを応用例として扱います。

## 再現

dsdos は単一配列のストリームを生成し、子 JVM でテストします。最初のコマンドは、配列長を64 MiBに設定し、要素データを含めないストリームを作ります。小さなヒープを指定して、割り当て失敗を観測します。2つ目のコマンドは、12 MiB の配列を2つ完全に含むストリームを20 MiBのヒープで逆直列化します。

```bash
./dsdos java test java/jdk/pre-allocation --param declared-length=67108864 --memory 32m
./dsdos java test java/jdk/pre-allocation --param count=2 --param declared-length=12582912 --memory 20m
```

`count` は内側の `byte[]` の数です。1では、指定した長さを持ち要素を含まない配列を直接書き出します。2以上では、`Object[]` のルートとデータを全て含む内側の配列を書き出します。内側の配列データは合計32 MiBまでです。パラメータは[Java 向けの dsdos の Pre-Allocation](../../../../tools/java/README.md#parameters-of-javajdkpre-allocation)で説明しています。

## 影響

途中で終わる単一のストリームでも、`ObjectInputStream` は要素を読み込む前に大きなヒープ割り当てを要求します [[1]](#参考文献)。複数の配列は合計で大きなヒープを使う場合がありますが、配列へ到達する有効なストリームには各配列のデータが必要です。

### 観測結果

次の結果は、microsandbox の Eclipse Temurin OpenJDK 21.0.13.1+2、64ビット HotSpot、512 MiB のサンドボックスメモリ上限で観測しました。各逆直列化のヒープ上限には、表に示した `-Xmx` を設定しました。

| ストリーム | ヒープ上限 | 観測結果 |
|---|---:|---|
| 27バイトのストリーム：長さ 67,108,864 の `byte[]` 1つ、要素データなし | 32 MiB | `OutOfMemoryError: Java heap space` |
| 長さ 12,582,912 の `byte[]` 2つを含む `Object[]` | 20 MiB | `OutOfMemoryError: Java heap space` |

配列長が1,024を超える場合に拒否する `ObjectInputFilter` を使いました。すると64 MiB のストリームは `InvalidClassException: filter status: REJECTED` で拒否されました。`ObjectInputStream` の割り当て前に、フィルタへ配列長が渡ることも確認しました。

HotSpot は `Integer.MAX_VALUE` に近い配列長の一部を、使用可能なヒープを確認する前に拒否します。検証したビルドで `-Xmx32m` を設定した場合、`byte[]` と `Object[]` の割り当て結果は次のとおりでした。

| 要求した長さ | 観測結果 |
|---:|---|
| 2,147,483,647 (`Integer.MAX_VALUE`) | `OutOfMemoryError: Requested array size exceeds VM limit` |
| 2,147,483,646 (`Integer.MAX_VALUE - 1`) | `OutOfMemoryError: Requested array size exceeds VM limit` |
| 2,147,483,645 (`Integer.MAX_VALUE - 2`) | `OutOfMemoryError: Java heap space` |
| 2,147,483,639 (`Integer.MAX_VALUE - 8`) | `OutOfMemoryError: Java heap space` |

最後の2つはHotSpotの配列長検査を通りました。一方、32 MiB のヒープでは割り当てに失敗しました。この結果は、ヒープ上限を大きくすれば割り当てに成功することを示すものではありません。OpenJDK の `SOFT_MAX_ARRAY_LENGTH` は `Integer.MAX_VALUE - 8` です。ソースでは配列拡張に用いる保守的なソフト上限と説明され、仮想マシンの厳密な最大長とはされていません [[6]](#参考文献)。

## 対策

`jdk` に関わる対策は、次のとおりです。Java の処理系に関わる対策は[Java における Pre-Allocation](README.ja.md#対策)でまとめています。

| 対策 | 対象 | `jdk` での適用 |
|---|---|---|
| [信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない) | アプリケーション | 配列長を制御する入力経路をなくす |
| [大き過ぎる配列を拒否する](../README.ja.md#大き過ぎる配列を拒否する) | シリアライザ | `ObjectInputFilter` が割り当て前に配列長を検査する |
| [オブジェクトグラフとストリームを制限する](../README.ja.md#オブジェクトグラフとストリームを制限する) | シリアライザ | 参照数とバイト数を制限し、配列長の検査を補完する |
| [メモリを制限する](../README.ja.md#メモリを制限する) | アプリケーション | ヒープ上限のある別プロセスで、フィルタを通過した割り当てを抑える |
| [リクエストの頻度を制限する](../README.ja.md#リクエストの頻度を制限する) | アプリケーション | 繰り返しの試行を減らすが、1つのストリームの配列長は制限しない |

### 信頼できないデータを逆直列化しない

信頼できない入力に `ObjectInputStream` を使わなければ、ストリームで制御された配列長がシリアライザに届きません。クラスの許可リストではメモリ量を制限できません。許可済みの `byte[]` でも、大きな長さを指定できます。

### 大き過ぎる配列を拒否する

`ObjectInputFilter` は、配列のクラスと長さを検査してから配列を割り当てます [[1]](#参考文献) [[3]](#参考文献)。具体例として、`maxarray=1048576` を設定したフィルタは、要素数が1,048,576を超える配列を拒否します [[2]](#参考文献) [[3]](#参考文献)。上限は入力点が必要とする最大の配列長に合わせます。

配列ごとの上限だけでは、多数の配列が使うメモリの合計を制限できません。参照数とストリームのバイト数にも上限を設け、入力点が受け付ける正当なデータの上限から値を決めます。`ObjectInputFilter` API は Java 9 で追加され、パターンフィルタの `maxarray`、`maxrefs`、`maxbytes` を使えます。Oracle は JDK 8 update 121 に `jdk.serialFilter` プロパティによるフィルタ設定を追加しました [[3]](#参考文献) [[4]](#参考文献) [[5]](#参考文献)。

`maxbytes` はストリームから読んだバイト数を測り、要求されたメモリ量を表しません。配列ごとの割り当て上限にはならないため、`maxarray` の代わりにはなりません。

### オブジェクトグラフとストリームを制限する

`maxrefs` と `maxbytes` は、オブジェクト参照数と読み込むバイト数を制限します [[4]](#参考文献)。入力が到達できる配列の数を減らせますが、配列のクラス記述子と長さを読み終えた時点でも、要素を読む前に大きな割り当てを要求できます。配列長を直接検査する `maxarray` も設定します。

### `jdk` 以外に適用する対策

**[メモリを制限する](README.ja.md#メモリを制限する)** と、`-Xmx` で子 JVM のヒープを制限できます。Java 処理系に関わる対策と制限は[Java における Pre-Allocation](README.ja.md#対策)で説明します。

**[リクエストの頻度を制限する](../README.ja.md#リクエストの頻度を制限する)** と、配列割り当てを繰り返す試行を減らせます。1つのストリームが要求するメモリ量は制限しないため、`maxarray` とプロセスのメモリ上限を併用します。

## 参考文献

1. OpenJDK, [`ObjectInputStream.readArray`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java#L2134-L2175).
2. Java Object Serialization Specification, ["6. Object Serialization Stream Protocol"](https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html).
3. Java SE 21 API, [`ObjectInputFilter`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html).
4. Java SE 21 API, [`ObjectInputFilter.Config`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.Config.html).
5. Oracle, ["Java SE Development Kit 8, Update 121 Release Notes: Serialization Filter Configuration"](https://www.oracle.com/java/technologies/javase/8u121-relnotes.html).
6. OpenJDK, [`jdk.internal.util.ArraysSupport`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java).
7. ["Java Deserialization DoS - payloads"](https://topolik-at-work.blogspot.com/2016/04/java-deserialization-dos-payloads.html), 2016.
8. [`ois-dos`](https://github.com/topolik/ois-dos), historical Java serialization DoS proof of concept.

## 付録：ObjectInputStream の過去のヒープ枯渇報告

2016年のブログ記事とリンク先のプロジェクトは、入れ子の `Object[]`、`ArrayList`、`HashMap` などによるヒープ枯渇を報告しています。また、`ObjectInputStream.readProxyDesc` の問題も扱っています [[7]](#参考文献) [[8]](#参考文献)。これらはOpenJDK 21で測定した直接配列ストリームとはペイロードの形が異なります。過去の報告を現在のJDKの挙動として扱いません。
