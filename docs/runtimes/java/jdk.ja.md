---
title: jdk (Java)
source-commit: 2aa6f4ad3146
---

`jdk` は、JDK に組み込まれた直列化です。`java.io.ObjectOutputStream` がオブジェクトグラフを書き出し、`java.io.ObjectInputStream` がそれを読み戻します[[4]](#参考文献)。

## 逆直列化の仕組み

ストリームはバイト列 `AC ED 00 05`（`STREAM_MAGIC` と `STREAM_VERSION`）で始まり、Base64 では `rO0AB` になります[[4]](#参考文献)。ストリームは含まれるオブジェクトのクラスを記述しています。`ObjectInputStream.readObject` は、それらのクラスのインスタンスを作ってフィールドを埋めます。

グラフに複数回現れるオブジェクトは一度だけ書かれ、2回目以降の出現は後方参照になります。そのため、共有参照や循環は往復の後も保たれます。ストリームの大きさは、グラフを通る経路の数ではなく、オブジェクト数と参照数で決まります。

オブジェクトは深さ優先で読まれます。フィールドや内容にほかのオブジェクトがあれば、それらを完全に読んでから、外側のオブジェクトの読み込みを続けます。

Java の直列化は、アプリケーションが直接使うだけでなく、プラットフォームの機能の下でも使われます。RMI、JMX、JMS などがその例で、これらのプロトコルも入力点になります[[3]](#参考文献)。

## 再構築中のコールバック

`ObjectInputStream` は、再構築するクラスがそのために定義したメソッドを呼びます。標準ライブラリのコレクションは、それらのメソッドの中で要素のメソッドを呼びます。

### コールバックメソッド

クラスは次のメソッドを定義でき、`ObjectInputStream` はこの順序で呼びます[[4]](#参考文献)。

- `readObject(ObjectInputStream)` はオブジェクトの状態を読む。中にあるオブジェクトは、そのコールバックも含めて、戻る前に読まれる
- `readExternal(ObjectInput)` は、`Externalizable` なクラスで同じことをする
- `readResolve()` はオブジェクトを読んだ直後に実行され、グラフの中でそのオブジェクトに置き換わるオブジェクトを返す
- `registerValidation` で登録した検証の `validateObject()` は、グラフ全体を読んだ後に実行される

Java 21 では、別のオブジェクトを保持するオブジェクトの場合、内側の `readObject` と `readResolve` が外側の `readObject` より先に実行されました。登録した検証は、両方の `readResolve` の後に実行されました。

`writeReplace()` は、書き出す側の対応するメソッドです。このオブジェクトの代わりに `ObjectOutputStream` が書き出すオブジェクトを返します[[4]](#参考文献)。Java 9 以降の不変コレクションは、これを使って `java.util.CollSer` として書き出されます。`CollSer` の `readResolve` が、要素から不変コレクションを新たに作ります。

`finalize()` は逆直列化のコールバックではありませんが、これをオーバーライドするクラスでは、逆直列化した全てのオブジェクトで実行されます。ガベージコレクタは、オブジェクトが到達不能になった後でこれを実行します。逆直列化がオブジェクトを作った後に失敗した場合も同じで、`readObject` の呼び出しの外で実行されます[[12]](#参考文献)。Java 21 では、`readObject` が例外を投げたオブジェクトも、次のガベージコレクションの後に `finalize()` が実行されました。Java 18 以降のオプション `--finalization=disabled` を指定すると、実行されませんでした[[13]](#参考文献)。

### コレクション

標準ライブラリの多くのコレクションは、`readObject` で内部の構造をストリームから読まず、要素から作り直します。そのため、ストリームを読んでいる途中で要素のメソッドを呼びます。要素（Map ではキー）のどのメソッドを呼ぶかは、次の表のとおりです。

| コレクション | `readObject` で呼ぶメソッド |
|---|---|
| `HashSet`、`LinkedHashSet`、`ConcurrentHashMap$KeySetView` | `hashCode()` |
| `HashMap`、`LinkedHashMap`、`Hashtable`、`Properties`、`ConcurrentHashMap` | `hashCode()` |
| `ImmutableCollections$SetN`、`ImmutableCollections$MapN` | `hashCode()` |
| `CopyOnWriteArraySet`、要素が2つの `ImmutableCollections$Set12` | `equals()` |
| `PriorityQueue`、`PriorityBlockingQueue`、`ConcurrentSkipListSet` | `compareTo()` 又はコンパレータ |
| `TreeMap`、`TreeSet` | なし\* |
| `IdentityHashMap`、`Collections$SingletonSet` | なし |
| `ArrayList`、`LinkedList`、`Vector`、`ArrayDeque` | なし |

\* `TreeMap` や `TreeSet` を `Map` や `Set` として受け付ける入力点は、クラスを制限しない限り、ハッシュに基づくクラスも受け付けます。詳しくは後で述べます。

ハッシュに基づくコレクションが `hashCode()` を呼ぶのは、ハッシュテーブルを作り直すからです。等しいハッシュ値の要素があれば、`equals()` も呼びます。`HashSet.readObject` は、空の `HashMap`（`LinkedHashSet` では `LinkedHashMap`）を作り、要素を1つずつ読んではそこに入れます[[7]](#参考文献)。Map がハッシュするのはキーで、値ではありません。

ほかのコレクションは、作り直し方が異なります。不変コレクションは、`java.util.CollSer` が新たに作ります。`TreeMap` と `TreeSet` は要素を整列済みの順序で読み、比較せずに木を作ります。`IdentityHashMap` は同一性のハッシュ値を使います。

メソッドを呼ばないのはこれらのクラスの性質で、それを受け取る入力点の性質ではありません。各オブジェクトのクラスはストリームが指定します[[4]](#参考文献)。そのため、`Map` と宣言したフィールドやキャストのように任意の `Map` を受け付ける入力点は、`TreeMap` と同じように `HashMap` も受け取ります。アプリケーションがそこで `TreeMap` を想定していても、ハッシュは防げません。防ぐのは、[型の検証](#型の検証)で述べるクラスの制限です。

これらのコレクションをフィールドに持つクラスも、同じメソッドを呼びます。そのフィールドと一緒に再構築されるからです。これらの呼び出しは、呼ばれた回数を数える要素を使って、Java 8、11、17、21、25 のどれでも同じように観測しました。コレクションが要素を受け取る時点で、要素はそれが含むものも含めて完成しています[[7]](#参考文献)。

## 生成可能なクラス

`ObjectInputStream` は、ストリームが指定するクラスのインスタンスを作ります。対象は、クラスパス上にあり、`java.io.Serializable` 又は `java.io.Externalizable` を実装するクラスで、フィルタが拒否しない限り作られます[[4]](#参考文献)[[9]](#参考文献)。クラスを選ぶのはアプリケーションではなく、ストリームです。`readObject` の結果を受け取る変数の宣言型は、グラフ全体を読んだ後のキャストで初めて検査されます。

**`Serializable` を実装するクラス**は、自分のコンストラクタも、`Serializable` なスーパークラスのコンストラクタも実行せずに作られます。実行されるのは、`Serializable` でない最初のスーパークラスの引数なしコンストラクタだけです。その後、フィールドがストリームから埋められ、`readObject` を定義するクラスではそれが実行されます[[4]](#参考文献)。

**`Externalizable` を実装するクラス**は、public な引数なしコンストラクタで作られ、`readExternal` メソッドが状態を読みます。

Java 21 では、スーパークラスが `Serializable` でないクラスを逆直列化すると、スーパークラスのコンストラクタだけが実行されました。`Externalizable` なクラスでは、コンストラクタの後に `readExternal` が実行されました。

## 型の検証

直列化のフィルタは JEP 290[[1]](#参考文献) で追加され、JEP 415[[2]](#参考文献) で拡張されました。Java SE のガイド[[5]](#参考文献)と API[[6]](#参考文献) に説明があります。フィルタはストリームの各クラスと各配列について判断し、パターンはフィルタを書く通常の方法で、ファクトリは各ストリームのフィルタを選びます。

### フィルタ

JEP 290 は、`java.io.ObjectInputFilter` インタフェース（Java 8 では `sun.misc.ObjectInputFilter`）を追加しました。`ObjectInputStream` は次の時点でフィルタを呼びます。ストリームから読む各クラス、各配列（長さとともに）、各後方参照、そしてクラスが `readObject` の中で検査を求める各配列（[クラスが検査を求める配列](#クラスが検査を求める配列)を参照）です。各呼び出しには、現在の入れ子の深さ、参照数、それまでに読んだバイト数も渡されます。

フィルタは3つの状態のどれかを返します[[6]](#参考文献)。`ALLOWED`（許可）、`REJECTED`（拒否）、`UNDECIDED`（未決定）です。逆直列化を止めるのは `REJECTED` だけで、`readObject` が `java.io.InvalidClassException` を投げます。`UNDECIDED` はフィルタが判断しないことを表し、`ObjectInputStream` はそのオブジェクトを許可された場合と同じように読みます。

1つのストリームのフィルタは、`ObjectInputStream.setObjectInputFilter` で設定します。プロセス全体のフィルタは、プロパティ `jdk.serialFilter` か `ObjectInputFilter.Config.setSerialFilter` で設定します。このプロパティは、システムプロパティかセキュリティプロパティとして指定します。例を示します。

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

### パターン

パターンは、`;` で区切った要素の並びです[[5]](#参考文献)。クラスの許可と拒否は、左から見て最初に一致した要素で決まります。どの要素にも一致しないクラスは `UNDECIDED` です。要素の形は次のとおりです。

- `java.util.HashSet` はそのクラスを許可し、`!java.util.HashSet` は拒否する
- `java.util.*` はパッケージのクラスに一致し、`java.util.**` はサブパッケージのクラスにも一致する
- `*` は全てのクラスに一致するので、末尾の `!*` は、それより前の要素が許可しなかったクラスを全て拒否する
- `maxdepth=10` などの制限は、[複雑さの制限](#複雑さの制限)で説明する

配列は、要素の型で要素と照合されます。フィルタは、文字列を要素と照合しません。

### クラスが検査を求める配列

パターンは、クラスが検査を求める配列も許可する必要があります。一部のコレクションは、`readObject` の中で配列を作る前に、その配列の検査をフィルタに求めます（[複雑さの制限](#複雑さの制限)を参照）。フィルタは、この配列も要素の型で照合します。

`HashSet.readObject` は、次に作るハッシュテーブルの大きさの `java.util.Map$Entry` の配列を検査させます。Set が空でも同じです。そのため、パターン `java.util.HashSet;!*` は全ての `HashSet` を拒否し、`java.util.HashSet;java.util.Map$Entry;!*` は受け付けます。

`ArrayList.readObject` は、要素があれば `java.lang.Object` の配列を検査させます。パターン `java.util.ArrayList;!*` は空の `ArrayList` を受け付けましたが、空の `ArrayList` を保持する `ArrayList` は拒否しました。`java.lang.Object` を加えると受け付けました。

末尾の `!*` がなければ、フィルタはこうした配列を `UNDECIDED` とし、ストリームは受け付けます。これらの結果は、Java 11、17、21、25 で同じでした（[`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md)）。

### フィルタのファクトリ

JEP 415（Java 17）は、フィルタのファクトリを追加しました。ファクトリを使うと、アプリケーションは、プロセス全体で1つのフィルタを使う代わりに、スレッドや入力点などの状況ごとにフィルタを選べます。ファクトリは関数で、プロパティ `jdk.serialFilterFactory` か `ObjectInputFilter.Config.setSerialFilterFactory` で設定します。JDK は、新しい `ObjectInputStream` を作るたびと、ストリームにフィルタが設定されたときにファクトリを呼び、ストリームはファクトリが返したフィルタを使います。

JEP 415 は、フィルタを作ったり組み合わせたりするメソッドも追加しました。`ObjectInputFilter.allowFilter`、`rejectFilter`、`merge`、`rejectUndecidedClass` です。Java 11 にはファクトリもこれらのメソッドもなく、プロパティ `jdk.serialFilterFactory` は警告なしに無視されます。

## 複雑さの制限

パターンでは、オブジェクトグラフとストリームの大きさも制限できます。`jdk.serialFilter` で設定したパターンは、プロセスの全てのストリームに制限を適用し、制限はフィルタが呼ばれるたびに検査されます。

- `maxdepth` は、オブジェクトの入れ子の深さを制限します。ルートのオブジェクトは深さ 1 で、ほかのオブジェクトの中で読まれるオブジェクトは1段深くなります。
- `maxrefs` は、オブジェクト数と後方参照数の合計を制限します。
- `maxbytes` は、ストリームから読むバイト数を制限します。検査はストリームを読みながら行われるので、上限までに読んだ部分が引き起こす処理は行われます。
- `maxarray` は、配列の長さを制限します。

各制限は独立に検査されますが、ペイロードのコストはそれらの組み合わせで決まります。幅が広く浅いグラフは深さの制限を通り、幅が狭く深いグラフは参照数の制限を通ります。組み合わせで何を抑えられ、何を抑えられないかは、[Java の jdk における SerialDOS](../../techniques/serialdos/java/jdk.ja.md#グラフの大きさを制限する) を参照してください。

`maxarray` の対象になる配列は2種類あります。**ストリーム中の配列**は、オブジェクトの `int[]` のフィールドなどで、配列として書かれ、読むときに検査されます。**クラスが `readObject` で作る配列**は、ストリームにはありません。例えば `ArrayList` は、要素数を書いた後に要素を1つずつ書き、`readObject` がその要素数の `Object[]` を作ります。

この配列が検査されるのは、クラスが先に長さの検査をストリームに求める場合だけです。そのための JDK の内部メソッド（`checkArray`）は、公開 API ではありません[[8]](#参考文献)。Java 21 では、`java.base` の次のクラスがこれを呼びます。`ArrayDeque`、`ArrayList`、`CopyOnWriteArrayList`、`PriorityBlockingQueue`、`PriorityQueue` です。`HashMap`、`HashSet`、`Hashtable`、`IdentityHashMap`、`Properties` も呼びます。`java.util.CollSer` と `Collections$CopiesList` も同様です。`java.base` の外では、`javax.management.openmbean.TabularDataSupport` と `javax.smartcardio.CommandAPDU` も呼びます。

JDK の外のクラスはこのメソッドを使えないので、それらが作る配列は `maxarray` の対象になりません。そうしたクラスは、宣言された長さで配列を作らないことで身を守ります。Guava 24.1 までは、`AtomicDoubleArray` の配列を直列化形式が宣言する長さで作っていました（CVE-2018-10237）。Guava 24.1.1 は、要素を1つ読むごとに伸びるビルダーへ要素を読み込みます[[10]](#参考文献)[[11]](#参考文献)。

Java 21 で `maxarray=1000`、ヒープ 256 MiB のもと、要素数を1億と宣言する `AtomicDoubleArray` の 87 バイトのストリームを試しました。Guava 24.1 では `OutOfMemoryError`、24.1.1 では `EOFException` で終わりました（[`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md)）。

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
9. `java.io.Serializable` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/Serializable.html>
10. Guava, *CVE-2018-10237*: <https://github.com/google/guava/wiki/CVE-2018-10237>
11. Guava, `AtomicDoubleArray` source: <https://github.com/google/guava/blob/master/guava/src/com/google/common/util/concurrent/AtomicDoubleArray.java>
12. `java.lang.Object.finalize()` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/Object.html#finalize()>
13. JEP 421, *Deprecate Finalization for Removal*: <https://openjdk.org/jeps/421>
