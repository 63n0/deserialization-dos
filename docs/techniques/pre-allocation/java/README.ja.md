---
title: Java における Pre-Allocation
linkTitle: Java
source-commit: 341b4b333892
---

Java の Pre-Allocation に関して、処理系だけに依存する性質を説明します。ストリーム内の配列長を基にJava直列化が配列を割り当てる時点と、配列の割り当てを制限する方法はシリアライザのページで説明します。

- [`jdk`](jdk.ja.md) (`java/jdk/pre-allocation`)

## 実現方法

Java の配列長は `int` で表され、言語上の理論的な上限は `Integer.MAX_VALUE` です [[1]](#参考文献)。上限に近い長さでも必ず配列を割り当てられるわけではなく、使用可能なヒープと仮想マシンの実装上の制限によって失敗することがあります。

Java の多次元配列は、要素が別の配列を参照できる配列です。各内側の配列は独自の長さを持ち、別々に割り当てるオブジェクトです。合計メモリ量は、最外層の長さだけでなく、配列の数、要素型、各配列の長さで決まります [[1]](#参考文献)。

`Integer.MAX_VALUE - 8` は、OpenJDK の配列拡張計算で使うソフト上限であり、HotSpot の一律な割り当て上限ではありません。OpenJDK のソースは、実際の実装上の上限が配列ヘッダなどの仮想マシンの特性で変わる場合があると説明しています [[2]](#参考文献)。`Integer.MAX_VALUE` 近傍で測定した結果は、[jdk のページ](jdk.ja.md#観測結果)に記載します。

## 対策

プロセスのメモリ境界はJava処理系に関わり、全てのシリアライザに適用できます。次の対策は、ストリームがシリアライザの配列長検査を通過した場合にメモリ使用量を抑えます。

### メモリを制限する

**メモリを制限する** ために、ヒープ上限を設けた子プロセスで逆直列化すると、フィルタを通過した割り当てを抑えられます。`-Xmx` オプションはJavaヒープの使用量を制限し、`OutOfMemoryError` の後にプロセスを破棄できます。ヒープ上限は配列ごとの長さを制限しないため、シリアライザの配列長フィルタも使います。

## 参考文献

1. Java Language Specification, ["Chapter 10. Arrays"](https://docs.oracle.com/javase/specs/jls/se21/html/jls-10.html).
2. OpenJDK, [`jdk.internal.util.ArraysSupport`](https://github.com/openjdk/jdk21u/blob/master/src/java.base/share/classes/jdk/internal/util/ArraysSupport.java).
