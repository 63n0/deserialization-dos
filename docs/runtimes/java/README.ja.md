---
title: Java
weight: 10
source-commit: 3b3400a2393c
---

デシリアライズの手法が依拠する、Java の処理系と標準ライブラリについての知識です。シリアライザは、[Serializers](#serializers) に挙げるそれぞれのページで記述します。

## Hashing, equality, string conversion and comparison

コレクションのハッシュコードは、その内容によって定義されます。`java.util.Set` では、`Set.hashCode()` の規約は要素のハッシュコードの合計です。`HashSet` が継承する `AbstractSet.hashCode()` は、要素を順にたどってそれぞれの `hashCode()` を呼ぶことでこれを実装しています。

結果はキャッシュされません。呼ばれるたびにすべての要素を改めてたどり、要素がそれ自体集合であれば、その要素をさらにたどります。異なる経路で同じ要素を何度もたどることへの対策はないので、1回の呼び出しのコストは、コレクションの数ではなく、入れ子のコレクションを通る経路の数で決まります。[SerialDOS](../../techniques/serialdos/README.ja.md) が利用するのはこの性質です。

## Recursion and stack depth

入れ子のコレクションのハッシュコードは、単純な再帰で計算されます。入れ子1段につき `AbstractSet.hashCode` のフレームが1つ積まれます。元の SerialDOS のペイロードと同じ深さ 100 では、既定のスレッドスタックは溢れません。

## Collections

`java.util.HashSet` は、集合の要素をキーとする `java.util.HashMap` で実装されています。要素の追加はマップへの `put` であり、`HashMap.put` はバケットを決めるためにキーの `hashCode()` を呼びます。したがって集合を再構築すると、すべての要素が一度ずつハッシュされます。

## Serializers

- [`jdk`](jdk.ja.md)：JDK に組み込まれたシリアライズである `java.io.ObjectInputStream`

## References

- `java.util.Set.hashCode()`（Java SE API）: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Set.html#hashCode()>
- `java.util.AbstractSet` のソース（OpenJDK）: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
- `java.util.HashSet` のソース（OpenJDK）: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
