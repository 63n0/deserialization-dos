---
title: jdk (Java)
source-commit: 177c5e4fd849
---

JDK に組み込まれたシリアライズです。`java.io.ObjectOutputStream` がオブジェクトグラフを書き出し、`java.io.ObjectInputStream` がそれを読み戻します。

## デシリアライズの仕組み

ストリームは含まれるオブジェクトのクラスを記述しており、`ObjectInputStream.readObject` はそれらのクラスのインスタンスを作ってフィールドを埋めます。グラフの中に複数回現れるオブジェクトは一度だけ書かれ、2回目以降の出現はそれへの後方参照になります。そのため、共有された参照や循環は往復の後も保たれ、ストリームの大きさはグラフを通る経路の数ではなく、オブジェクトと参照の数に応じて増えます。

オブジェクトは深さ優先で読まれます。あるオブジェクトのフィールドや内容がほかのオブジェクトを含む場合、それらが完全に読まれてから、外側のオブジェクトの読み込みが続きます。

Java のシリアライズは、アプリケーションが直接使うほか、RMI、JMX、JMS などのプラットフォームの機能の下でも使われており、これらのプロトコルも入口になります（Dietrich ら、1節）。

## 再構築中のコールバック

クラスは private な `readObject(ObjectInputStream)` メソッドを定義でき、`ObjectInputStream` はオブジェクトの状態を読むためにそれを呼び出します。標準ライブラリの多くのコレクションは、内部構造をストリームから読む代わりに、このメソッドで要素から内部構造を作り直します。そのため、ストリームを読んでいる途中で要素のメソッドを呼び出します。

- `java.util.HashSet.readObject` は、容量、負荷係数、要素の数を読み、その要素の数に応じた大きさの `java.util.Map$Entry` の配列をストリームに検証させ（[複雑さの制限](#複雑さの制限)を参照）、空の `HashMap`（`LinkedHashSet` では `LinkedHashMap`）を作り、要素を1つずつ読んではマップに入れます。要素を入れるとその `hashCode()` が呼ばれ、同じハッシュコードの要素がほかにあれば `equals()` も呼ばれます。その時点で各要素は、含むものも含めて完成しています。
- `HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` は、キーについて同じことをします。
- `PriorityQueue.readObject` は要素を配列に読み込んでからヒープの順序を復元し、その際に `compareTo` またはキューのコンパレータで要素を比較します。
- `TreeMap` と `TreeSet` は要素を整列済みの順序で読み、比較せずに木を作ります。
- `ArrayList`、`LinkedList`、`Vector` などのリストは、要素のメソッドを呼び出しません。

## 生成可能なクラス

ストリームに名前が書かれた、クラスパス上のシリアライズ可能なクラスは、フィルタが拒否しない限りどれでも生成できます。クラスを選ぶのはアプリケーションではなく、ストリームです。`readObject` の結果を受け取る変数の宣言された型が検査されるのは、グラフ全体を読み終えた後のキャストのときだけです。

## 型の検証

シリアライズのフィルタは JEP 290 で追加され、JEP 415 で拡張されました。

**JEP 290** は `java.io.ObjectInputFilter` インターフェース（Java 8 では `sun.misc.ObjectInputFilter`）を追加しました。フィルタは、ストリームから読まれる各クラス、各配列（その長さとともに）、各後方参照、そしてクラスが `readObject` の中で検証させる配列について呼ばれます。各呼び出しでは、現在の入れ子の深さ、参照の数、それまでに読んだバイト数が渡されます。フィルタは受け付ける、拒否する、判断を保留するのいずれかを返し、拒否すると `readObject` は `java.io.InvalidClassException` を投げます。フィルタは、1つのストリームには `ObjectInputStream.setObjectInputFilter` で、プロセス全体にはシステムプロパティまたはセキュリティプロパティの `jdk.serialFilter` か `ObjectInputFilter.Config.setSerialFilter` で設定します。たとえば次のようにします。

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

パターンは `;` で区切ります。クラス名はそのクラスを受け付け、`!` を前に付けた名前はそのクラスを拒否し、`.*` や `.**` で終わる名前はパッケージ、またはパッケージとそのサブパッケージに一致し、`!*` はそれより前で受け付けられなかったものをすべて拒否します。配列の場合は、要素の型がパターンと照合されます。したがって、`java.util.HashSet` を受け付けるパターンは、`HashSet.readObject` が配列として検証させる `java.util.Map$Entry` も受け付ける必要があり、`java.util.ArrayList` を受け付けるパターンは `java.lang.Object` も受け付ける必要があります。文字列はクラスのパターンと照合されません。

**JEP 415**（Java 17）はフィルタのファクトリを追加しました。これはプロパティ `jdk.serialFilterFactory` か `ObjectInputFilter.Config.setSerialFilterFactory` で設定する関数で、新しい `ObjectInputStream` ごとに、またストリーム固有のフィルタが設定されたときにも呼ばれ、そのストリームで使うフィルタを返します。これにより、アプリケーションはプロセス全体で1つのフィルタを使う代わりに、たとえばスレッドや入口ごとに、コンテキストに応じたフィルタを選べます。同じ JEP は、フィルタを作ったり組み合わせたりするメソッド `ObjectInputFilter.allowFilter`、`rejectFilter`、`merge`、`rejectUndecidedClass` も追加しました。Java 11 にはどれもなく、プロパティ `jdk.serialFilterFactory` は警告なしに無視されます。

## 複雑さの制限

JEP 290 のパターンの構文では制限も設定できます。プロセス全体のパターンはそれをすべてのストリームに適用し、制限はフィルタが呼ばれるたびに検査されます。

- `maxdepth` はオブジェクトの入れ子の深さを制限します。ルートのオブジェクトが深さ 1 で、別のオブジェクトの中で読まれるオブジェクトは1段深くなります。
- `maxrefs` はオブジェクトと後方参照の数を制限します。
- `maxbytes` はストリームから読むバイト数を制限します。検査はストリームを読みながら行われるので、上限までに読まれた部分が引き起こした処理は行われてしまいます。
- `maxarray` は配列の長さを制限します。

制限はそれぞれ独立に検査されますが、ペイロードのコストはそれらの組み合わせで決まります。幅が広く浅いグラフは深さの制限を通り、幅が狭く深いグラフは参照の数の制限を通ります。組み合わせが何に上限をかけ、何にかけないかは [Java における SerialDOS](../../techniques/serialdos/java.ja.md#グラフの制限) を参照してください。

`maxarray` が対象とする配列は2種類あります。ストリームに書かれた配列は、読まれるときに検査されます。クラスが `readObject` の中で、ストリームから読んだ長さで自ら割り当てる配列は、そのクラスが先に長さをストリームに検証させた場合にだけ検査されます。そのためのメソッド（`checkArray`）は JDK 内部のもので、公開 API ではありません。Java 21 でこれを行う標準のクラスは、`java.base` では `ArrayDeque`、`ArrayList`、`HashMap`、`HashSet`、`Hashtable`、`IdentityHashMap`、`PriorityQueue`、`Properties`、`CopyOnWriteArrayList`、`PriorityBlockingQueue`、そして不変コレクションと `Collections.nCopies` のシリアライズ形式で、それ以外では `javax.management.openmbean.TabularDataSupport` と `javax.smartcardio.CommandAPDU` です。JDK の外のクラスはこのメソッドを使えないので、宣言された長さから配列を割り当てる、ほかのライブラリのコレクションやアプリケーションのクラスは対象になりません。`maxarray=1000` のもとで、そのようなクラスの 47 バイトのストリームが 100,000,000 バイトの長さを宣言すると 100 MB が割り当てられ、1,000,000,000 バイトでは `OutOfMemoryError` になりました。

## 手法

- [SerialDOS](../../techniques/serialdos/java.ja.md)（`java/jdk/serialdos`）

## 参考文献

- JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
- JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
- Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
- *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
- *Serialization Filtering* (Java SE Core Libraries guide): <https://docs.oracle.com/en/java/javase/21/core/serialization-filtering1.html>
- `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
- `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
- `java.io.ObjectInputStream` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java>
