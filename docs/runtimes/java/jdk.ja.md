---
title: jdk (Java)
source-commit: 3b3400a2393c
---

JDK に組み込まれたシリアライズです。`java.io.ObjectOutputStream` がオブジェクトグラフを書き出し、`java.io.ObjectInputStream` がそれを読み戻します。

## How deserialization works

ストリームには、含まれるオブジェクトのクラスが記述されています。`ObjectInputStream.readObject` はそのクラスのインスタンスを作り、フィールドを埋めます。グラフの中に複数回現れるオブジェクトは一度だけ書かれ、2回目以降の出現はそのオブジェクトへの後方参照になるので、共有された参照は往復しても保たれます。

Java のシリアライズは、アプリケーションから直接使われるほか、RMI、JMX、JMS といったプラットフォームの機能の土台としても使われています。そのため、これらのプロトコルも入口になります（Dietrich ら、1節）。

## Callbacks during reconstruction

クラスは private な `readObject(ObjectInputStream)` メソッドを定義でき、`ObjectInputStream` はオブジェクトの状態を読むためにそれを呼び出します。標準ライブラリの多くのコレクションは、このメソッドを使って、内部構造をストリームから読む代わりに、要素から内部構造を再構築します。

`java.util.HashSet.readObject` は、容量、負荷係数、要素数を読み、その要素数に見合う長さの `java.util.Map$Entry` の配列をストリームに検査させ（[Type validation](#type-validation) を参照）、空の `HashMap` を作ります。その後、要素を1つずつ読んではマップに入れていきます。要素を入れるときにその `hashCode()` が呼ばれます。この時点で要素は完成しています。各要素は、それ自体の要素も含めて、すでに読み終わっているからです。

## Instantiable classes

ストリームに名前が書かれていて、クラスパス上にあるシリアライズ可能なクラスであれば、フィルタが拒否しない限り、どれでもインスタンス化されます。クラスを選ぶのはアプリケーションではなく、ストリームです。

## Type validation

JEP 290 で、シリアライズのフィルタが追加されました。`java.io.ObjectInputFilter` の API と、Java 8 では `jdk.serialFilter` プロパティによる同じフィルタリングです。フィルタは、ストリームから読むクラスごと、配列ごと（長さ付き）、後方参照ごとに呼ばれ、そのときの入れ子の深さ、参照の数、読み込んだバイト数も渡されます。フィルタは許可・拒否・判断保留のいずれかを返し、拒否すると `readObject` は `java.io.InvalidClassException` を投げます。

プロセス全体のフィルタは、システムプロパティ `jdk.serialFilter` にパターンとして設定できます。たとえば次のとおりです。

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

パターンは `;` で区切ります。クラス名はそのクラスを許可し、先頭に `!` を付けた名前はそのクラスを拒否します。`!*` は、パターンの前の方で許可されなかったものをすべて拒否します。配列の場合は、要素の型に対してパターンが照合されます。したがって、`java.util.HashSet` を許可するパターンは、`HashSet.readObject` が配列として検査させる `java.util.Map$Entry` も許可する必要があります。文字列はクラスのパターンによる検査を受けません。

## Complexity limits

同じパターンの書式で、ストリーム全体に適用される上限も設定できます。

- `maxdepth` は、オブジェクトの入れ子の深さを制限します。ルートのオブジェクトが深さ 1 で、別のオブジェクトの中で読まれるオブジェクトはそれより1段深くなります。
- `maxrefs` は、オブジェクトと後方参照の数を制限します。
- `maxbytes` は、ストリームから読むバイト数を制限します。検査はストリームを読みながら行われるので、上限に達する前に読んだ部分が引き起こした処理は、そのまま実行されます。
- `maxarray` は、配列の長さを制限します。

たとえば `-Djdk.serialFilter=maxdepth=20;maxrefs=1000` は、20段より深く入れ子になったストリームや、1000個を超える参照を含むストリームを拒否します。

## Techniques

- [SerialDOS](../../techniques/serialdos/java.ja.md)（`java/jdk/serialdos`）

## References

- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
- `java.io.ObjectInputFilter`（Java SE API）: <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
- `java.util.HashSet` のソース（OpenJDK）: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
