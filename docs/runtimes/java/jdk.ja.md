---
title: jdk (Java)
source-commit: 37334a25da90
---

`jdk` は、JDK に組み込まれた直列化です。`java.io.ObjectOutputStream` がオブジェクトグラフを書き出し、`java.io.ObjectInputStream` がそれを読み戻します[[4]](#参考文献)。

## 逆直列化の仕組み

ストリームはバイト列 `AC ED 00 05`（`STREAM_MAGIC` と `STREAM_VERSION`）で始まり、Base64 では `rO0AB` になります[[4]](#参考文献)。ストリームの大きさは、グラフを通る経路の数ではなく、オブジェクトと参照数で決まります。ストリームは含まれるオブジェクトのクラスを記述しています。`ObjectInputStream.readObject` は、それらのクラスのインスタンスを作ってフィールドを埋めます。グラフに複数回現れるオブジェクトは一度だけ書かれ、2回目以降の出現は後方参照になります。そのため、共有参照や循環は、往復の後も保たれます。

オブジェクトは深さ優先で読まれます。フィールドや内容にほかのオブジェクトがあれば、それらを完全に読んでから、外側のオブジェクトの読み込みを続けます。

Java の直列化は、アプリケーションが直接使うだけでなく、プラットフォームの機能の下でも使われます。RMI、JMX、JMS などがその例で、これらのプロトコルも入力点になります[[3]](#参考文献)。

## 再構築中のコールバック

標準ライブラリの多くのコレクションは、ストリームを読んでいる途中で要素のメソッドを呼び出します。クラスは private な `readObject(ObjectInputStream)` メソッドを定義でき、`ObjectInputStream` はオブジェクトの状態を読むためにこれを呼び出します。多くのコレクションは、内部構造をストリームから読む代わりに、このメソッドで要素から作り直します。

- `java.util.HashSet.readObject` は、空の `HashMap`（`LinkedHashSet` では `LinkedHashMap`）を作り、要素を1つずつ読んではそこに入れます。要素を入れると、その `hashCode()` が呼ばれます。同じハッシュ値の要素がほかにあれば、`equals()` も呼ばれます。
- `HashMap` などの Map は、キーについて同じことをします。対象は `HashMap`、`LinkedHashMap`、`Hashtable`、`Properties`、`ConcurrentHashMap`、`ConcurrentHashMap$KeySetView` です。値はハッシュしません。
- Java 9 以降の `ImmutableCollections$SetN` と `$MapN` は、`java.util.CollSer` として書かれます。要素から新たに作られるので、要素をハッシュします。要素が2つの `$Set12` は、代わりに `equals()` を呼びます。
- `PriorityQueue`、`PriorityBlockingQueue`、`ConcurrentSkipListSet` は、`compareTo` 又はコンパレータで要素を比較します。
- `CopyOnWriteArraySet` は、要素の `equals()` を呼びます。
- `TreeMap` と `TreeSet` は、要素を整列済みの順序で読み、比較せずに木を作ります。
- `IdentityHashMap` は同一性のハッシュ値を使い、キーのメソッドを呼びません。
- `ArrayList`、`LinkedList`、`Vector`、`ArrayDeque` などの List とキューは、要素のメソッドを呼びません。`Collections$SingletonSet` も同じです。

これらのコレクションをフィールドに持つクラスも、そのフィールドと一緒に再構築されるので、同じメソッドを呼びます。これらの呼び出しは、呼び出しを数える要素を使い、Java 8、11、17、21、25 で同じように観測しました。

`HashSet.readObject` は、要素を読む前に、容量、負荷係数、要素の数を読みます。そして、要素の数に応じた長さの `java.util.Map$Entry` の配列をストリームに検証させます（[複雑さの制限](#複雑さの制限)を参照）。`HashMap` が受け取る時点で、各要素は配下も含めて完成しています[[7]](#参考文献)。

## 生成可能なクラス

生成するクラスを選ぶのは、アプリケーションではなくストリームです。ストリームに名前が書かれたクラスは、クラスパス上にあって直列化可能なら、フィルタが拒否しない限り生成されます。`readObject` の結果を受け取る変数の型が検査されるのは、グラフ全体を読み終えた後のキャストのときだけです。

## 型の検証

直列化のフィルタは JEP 290[[1]](#参考文献) で追加され、JEP 415[[2]](#参考文献) で拡張されました。Java SE のガイド[[5]](#参考文献)と API[[6]](#参考文献)にも説明があります。

**JEP 290** は、`java.io.ObjectInputFilter` インターフェースを追加しました。Java 8 では `sun.misc.ObjectInputFilter` です。フィルタは、次のものについて呼ばれます。

- ストリームから読まれる各クラス
- 各配列（その長さとともに）
- 各後方参照
- クラスが `readObject` の中で検証させる配列

各呼び出しには、現在の入れ子の深さ、参照数、それまでに読んだバイト数が渡されます。フィルタの結果は、受け付け、拒否、保留のいずれかです。拒否すると、`readObject` は `java.io.InvalidClassException` を投げます。1つのストリームには、`ObjectInputStream.setObjectInputFilter` でフィルタを設定します。プロセス全体には、`jdk.serialFilter` か `ObjectInputFilter.Config.setSerialFilter` で設定します。`jdk.serialFilter` は、システムプロパティとセキュリティプロパティのどちらでも指定できます。

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

パターンは `;` で区切り、次のように解釈されます。

- クラス名は、そのクラスを受け付けます。`!` を前に付けると、そのクラスを拒否します。
- `.*` で終わる名前はパッケージに、`.**` で終わる名前はパッケージとそのサブパッケージに一致します。
- `!*` は、それより前で受け付けなかったものを全て拒否します。
- 配列は、要素の型でパターンと照合します。
- 文字列は、クラスのパターンと照合しません。

配列の扱いのため、`java.util.HashSet` を受け付けるパターンは `java.util.Map$Entry` も受け付ける必要があります。`HashSet.readObject` がこの型の配列を検証させるからです。同様に、`java.util.ArrayList` を受け付けるパターンは `java.lang.Object` も受け付ける必要があります。

**JEP 415**（Java 17）は、フィルタのファクトリを追加しました。ファクトリを使うと、アプリケーションはプロセス全体で1つのフィルタを使う代わりに、コンテキストごとにフィルタを選べます。例えば、スレッドや入力点ごとに選べます。ファクトリは関数で、プロパティ `jdk.serialFilterFactory` か `ObjectInputFilter.Config.setSerialFilterFactory` で設定します。新しい `ObjectInputStream` ごとに呼ばれ、ストリーム固有のフィルタが設定されたときにも呼ばれます。そして、そのストリームで使うフィルタを返します。同じ JEP は、フィルタを作ったり組み合わせたりするメソッドも追加しました。`ObjectInputFilter.allowFilter`、`rejectFilter`、`merge`、`rejectUndecidedClass` です。Java 11 にはどれもなく、プロパティ `jdk.serialFilterFactory` は警告なしに無視されます。

## 複雑さの制限

JEP 290 のパターンでは、制限も設定できます。プロセス全体のパターンは、制限を全てのストリームに適用します。制限は、フィルタが呼ばれるたびに検査されます。

- `maxdepth` は、オブジェクトの入れ子の深さを制限します。ルートのオブジェクトが深さ 1 で、別のオブジェクトの中で読まれるオブジェクトは1段深くなります。
- `maxrefs` は、オブジェクトと後方参照数を制限します。
- `maxbytes` は、ストリームから読むバイト数を制限します。検査は読みながら行うので、上限までに読んだ部分が引き起こす処理は実行されてしまいます。
- `maxarray` は、配列の長さを制限します。

各制限は独立に検査されますが、ペイロードのコストはそれらの組み合わせで決まります。幅が広く浅いグラフは深さの制限を通り、幅が狭く深いグラフは参照数の制限を通ります。組み合わせで何が抑えられ、何が抑えられないかは、[Java における SerialDOS](../../techniques/serialdos/java/jdk.ja.md#グラフの大きさを制限する) を参照してください。

`maxarray` が対象とする配列は2種類あり、2つ目は標準のクラスでしか検査されません。

- ストリームに書かれた配列は、読まれるときに検査されます。
- クラスが `readObject` の中で、ストリームから読んだ長さで割り当てる配列は、先に長さを検証させた場合だけ検査されます。そのためのメソッド（`checkArray`）は JDK 内部のもので、公開 API ではありません[[8]](#参考文献)。

Java 21 の `java.base` で長さを検証させる標準のクラスは、次のとおりです。

- リストとキューの `ArrayDeque`、`ArrayList`、`PriorityQueue`
- Map と Set の `HashMap`、`HashSet`、`Hashtable`、`IdentityHashMap`、`Properties`
- `CopyOnWriteArrayList` と `PriorityBlockingQueue`
- 不変コレクションと `Collections.nCopies` の直列化形式

`java.base` 以外では、次の2つも検証させます。`javax.management.openmbean.TabularDataSupport` と `javax.smartcardio.CommandAPDU` です。

JDK の外のクラスは、このメソッドを使えません。そのため、宣言された長さから配列を割り当てるクラスは対象外です。ほかのライブラリのコレクションも、アプリケーションのクラスも同様です。`maxarray=1000` のもとで、そのようなクラスの 47 バイトのストリームを試しました。長さ1億バイトを宣言すると 100 MB が割り当てられ、10億バイトでは `OutOfMemoryError` になりました。

## 手法

- [SerialDOS](../../techniques/serialdos/java/jdk.ja.md)（`java/jdk/serialdos`）

## 参考文献

1. JEP 290, *Filter Incoming Serialization Data*: <https://openjdk.org/jeps/290>
2. JEP 415, *Context-Specific Deserialization Filters*: <https://openjdk.org/jeps/415>
3. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, section 1: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
4. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
5. *Serialization Filtering* (Java SE Core Libraries guide): <https://docs.oracle.com/en/java/javase/21/core/serialization-filtering1.html>
6. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
7. `java.util.HashSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/HashSet.java>
8. `java.io.ObjectInputStream` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/io/ObjectInputStream.java>
