---
title: Java における Pre-Allocation
linkTitle: Java
source-commit: 764ffc1b3237
---

Java の配列長と仮想マシンの割り当て上限は、シリアライザに依存しません。シリアライザ固有の動作は[Java の jdk における Pre-Allocation](jdk.ja.md)で説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/pre-allocation`)

## 実現方法

Java の配列長は `int` で表され、言語上の理論的な上限は `Integer.MAX_VALUE` です [[1]](#参考文献)。上限に近い長さでも必ず配列を割り当てられるわけではなく、使用可能なヒープと仮想マシンの実装上の制限によって失敗することがあります。

Java の多次元配列は、要素が別の配列を参照できる配列です。各内側の配列は独自の長さを持ち、別々に割り当てるオブジェクトです。合計メモリ量は、最外層の長さだけでなく、配列の数、要素型、各配列の長さで決まります [[1]](#参考文献)。

`Integer.MAX_VALUE - 8` は、OpenJDK の配列拡張計算で使うソフト上限であり、HotSpot の一律な割り当て上限ではありません。OpenJDK のソースは、実際の実装上の上限が配列ヘッダなどの仮想マシンの特性で変わる場合があると説明しています [[2]](#参考文献)。`Integer.MAX_VALUE` 近傍で測定した結果は、[Java の jdk における Pre-Allocation](jdk.ja.md#観測結果)に記載します。

## 対策

プロセスのメモリ上限は Java 処理系に関わり、全てのシリアライザに適用できます。次の対策は、配列長の検査を通過した入力によるメモリ使用量を、子プロセスのヒープ上限内に抑えます。

### メモリを制限する

**メモリを制限する** ために、ヒープ上限を設けた子プロセスで逆直列化します。`-Xmx` オプションは Java ヒープの使用量を制限し、`OutOfMemoryError` の後にプロセスを破棄できます。ヒープ上限は配列ごとの長さを制限しないため、シリアライザの配列長フィルタも使う必要があります。

## 参考文献

1. Java Language Specification, ["Chapter 10. Arrays"](https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html).
2. OpenJDK, [`jdk.internal.util.ArraysSupport`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java).
