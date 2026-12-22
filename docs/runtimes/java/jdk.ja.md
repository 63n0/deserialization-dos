---
title: jdk (Java)
linkTitle: jdk
source-commit: 44cfb1e5117a
---

`jdk` は、JDK に組み込まれた直列化の機能です。`java.io.ObjectOutputStream` がオブジェクトグラフを書き出し、`java.io.ObjectInputStream` がそれを読み込みます[[4]](#参考文献)。

## 逆直列化の仕組み

ストリームはバイト列 `AC ED 00 05` (`STREAM_MAGIC` と `STREAM_VERSION`) で始まり、Base64 では `rO0AB` になります[[4]](#参考文献)。ストリームには、含まれるオブジェクトのクラスの情報も記録されています。`ObjectInputStream.readObject` は、それらのクラスのインスタンスを生成し、フィールドに値を設定します。

グラフに複数回現れるオブジェクトは一度だけ書き込まれ、2回目以降の出現は後方参照になります。そのため、共有参照や循環は、直列化してから逆直列化しても保たれます。ストリームの大きさは、グラフを通る経路の数ではなく、オブジェクト数と参照数で決まります。

オブジェクトは深さ優先で読まれます。フィールドや要素にほかのオブジェクトがあれば、それらを最後まで読み終えてから、外側のオブジェクトの読み込みを続けます。

Java の直列化は、アプリケーションが直接使うだけではありません。プラットフォームの機能も内部で使います。例えば、Remote Method Invocation (RMI)、Java Management Extensions (JMX)、Java Message Service (JMS) です。そのため、これらのプロトコルも入力点になります[[3]](#参考文献)。

## 逆直列化したオブジェクトで実行されるメソッド

逆直列化は、再構築するクラスのコードを実行します。以下のサブセクションでは、オブジェクトの状態を読むメソッド、オブジェクトを置き換えるメソッド、逆直列化の後に実行されるメソッドを順に説明します。最後に、これらのメソッドの中で要素のメソッドを呼ぶ標準ライブラリのコレクションを扱います。

### 状態を読むメソッド

クラスは、`ObjectInputStream` が状態を読むために呼ぶメソッドを定義できます[[4]](#参考文献)。

- `readObject(ObjectInputStream)` は、`Serializable` なクラスの状態を読む
- `readExternal(ObjectInput)` は、`Externalizable` なクラスの状態を読む
- `validateObject()` は、グラフ全体を読み終えた後に実行される。`ObjectInputValidation` を実装し、`ObjectInputStream.registerValidation` で登録したオブジェクトが対象になる

オブジェクトの中にあるオブジェクトは、外側の `readObject` がフィールドを読む途中で、それぞれのメソッドも含めて読まれます。そのため、外側の `readObject` から戻る時点で、内側のオブジェクトは完成しています。

### オブジェクトを置き換えるメソッド

`readResolve()` は、読んだオブジェクトの代わりになるオブジェクトを返します。`ObjectInputStream` は、オブジェクトの状態を読み終えた後に `readResolve()` を呼びます。外側のオブジェクトや呼び出し元が受け取るのは、置き換えた後のオブジェクトです[[4]](#参考文献)。

`writeReplace()` は、書き出す側で `readResolve()` に対応するメソッドです。自身の代わりに `ObjectOutputStream` が書き出すオブジェクトを返します[[4]](#参考文献)。Java 9 以降の不変コレクションは、この2つを組み合わせて使います。不変コレクションは `writeReplace` によって `java.util.CollSer` として書き出され、`CollSer` の `readResolve` が要素から不変コレクションを新たに作ります。

### 逆直列化の後に実行されるメソッド

クラスが `finalize()` をオーバーライドしていれば、逆直列化で生成されたそのクラスの全てのオブジェクトに対して `finalize()` が実行されます。実行されるのは逆直列化の途中ではなく、ガベージコレクタがオブジェクトを到達不能と判断したときです[[12]](#参考文献)。逆直列化が途中で失敗しても、それまでに生成されたオブジェクトは対象になるので、例外は `finalize()` の実行を止めません。ファイナライズは非推奨で、Java 18 以降で使えるオプション `--finalization=disabled` で無効にできます[[13]](#参考文献)。

### コレクション

標準ライブラリの多くのコレクションは、内部の構造をストリームから読むのではなく、要素から作り直します。そのため、ストリームを読んでいる途中で要素のメソッドを呼びます。各コレクションが呼ぶ要素 (Map ではキー) のメソッドを、次の表に示します。

| コレクション | 逆直列化の途中で呼ぶメソッド |
|---|---|
| `HashSet`、`LinkedHashSet`、`ConcurrentHashMap$KeySetView` | `hashCode()` |
| `HashMap`、`LinkedHashMap`、`Hashtable`、`Properties`、`ConcurrentHashMap` | `hashCode()` |
| `ImmutableCollections$SetN`、`ImmutableCollections$MapN` | `hashCode()` |
| `CopyOnWriteArraySet`、要素が2つの `ImmutableCollections$Set12` | `equals()` |
| `PriorityQueue`、`PriorityBlockingQueue`、`ConcurrentSkipListSet` | `compareTo()` 又はコンパレータ |
| `TreeMap`、`TreeSet` | なし\* |
| `IdentityHashMap`、`Collections$SingletonSet` | なし |
| `ArrayList`、`LinkedList`、`Vector`、`ArrayDeque` | なし |

\* `TreeMap` 及び `TreeSet` はキーの比較結果に基づいてエントリを整列します。しかし、逆直列化はストリームが整列済みである前提で行われ、比較せずに木を作ります[[14]](#参考文献)。このため、逆直列化の後に Map や Set として操作される場合を除き、比較処理は呼び出されません。

ハッシュに基づくコレクションが `hashCode()` を呼ぶのは、ハッシュテーブルを作り直すからです。また、ハッシュ値の等しい要素があれば `equals()` も呼びます。例えば `HashSet.readObject` は、空の `HashMap` (`LinkedHashSet` では `LinkedHashMap`) を作り、要素を1つずつ読んで追加します[[7]](#参考文献)。

これらのコレクションをフィールドに持つクラスでも、同じメソッドが呼ばれます。フィールドのコレクションも一緒に再構築されるからです。コレクションが要素を受け取る時点で、要素は、それが含むオブジェクトも含めて完成しています[[7]](#参考文献)。

## 逆直列化可能なクラス

`ObjectInputStream` は、ストリームが指定するクラスのインスタンスを生成します。クラスパス上にあり、`java.io.Serializable` 又は `java.io.Externalizable` を実装するクラスなら、フィルタが拒否しない限り生成します[[4]](#参考文献)[[9]](#参考文献)。クラスを選ぶのはアプリケーションではなく、ストリームです。`readObject` の結果を受け取る変数の宣言型は、グラフ全体を読み終えた後、キャストで初めて検査されます。

**`Serializable` を実装するクラス**は、自身のコンストラクタも、`Serializable` なスーパークラスのコンストラクタも実行せずに生成されます。実行されるのは、`Serializable` でない最初のスーパークラスの引数なしコンストラクタだけです。その後、フィールドにストリームの値が設定され、クラスが `readObject` を定義していれば、その `readObject` が実行されます[[4]](#参考文献)。

**`Externalizable` を実装するクラス**は、public な引数なしコンストラクタで生成され、その後 `readExternal` メソッドが状態を読みます。

## 型の検証

直列化のフィルタは JDK Enhancement Proposal (JEP) 290[[1]](#参考文献) で追加され、JEP 415[[2]](#参考文献) で拡張されました。説明は Java SE のガイド[[5]](#参考文献)と API[[6]](#参考文献) にあります。フィルタは、ストリーム中の各クラスと各配列を受け付けるかを判断します。フィルタは通常パターン文字列で記述し、ファクトリはストリームごとに使うフィルタを選びます。最後のサブセクションでは、既定で適用されるフィルタと、フィルタの組み合わせ方を説明します。

### フィルタ

JEP 290 は、`java.io.ObjectInputFilter` インタフェース (Java 8 では `sun.misc.ObjectInputFilter`) を追加しました。`ObjectInputStream` は、ストリームから読む各クラス、各配列 (その長さを含む)、各後方参照についてフィルタを呼びます。クラスが逆直列化の途中で作る配列も、クラスが求めればフィルタで検査されます ([クラスが作る配列](#クラスが作る配列)を参照)。各呼び出しでは、現在の入れ子の深さ、参照数、それまでに読んだバイト数もフィルタに渡されます。

フィルタは3つの状態のどれかを返します[[6]](#参考文献)。`ALLOWED` (許可)、`REJECTED` (拒否)、`UNDECIDED` (未決定) です。逆直列化を止めるのは `REJECTED` だけで、`readObject` が `java.io.InvalidClassException` を投げます。`UNDECIDED` は許可と拒否のどちらでもないことを表し、`ObjectInputStream` はそのオブジェクトを許可された場合と同じように読みます。

ストリーム固有のフィルタは、`ObjectInputStream.setObjectInputFilter` で設定します。JVM全体のフィルタは、プロパティ `jdk.serialFilter` か `ObjectInputFilter.Config.setSerialFilter` で設定します。このプロパティは、システムプロパティかセキュリティプロパティとして指定します。次に例を示します。

```
-Djdk.serialFilter=java.util.HashSet;java.util.Map$Entry;!*
```

### パターン

パターン文字列は、`;` で区切ったパターンを並べたものです[[5]](#参考文献)[[6]](#参考文献)。クラスを許可するか拒否するかは、左から見て最初に一致したパターンで決まります。どのパターンにも一致しないクラスは `UNDECIDED` です。パターンの形は次のとおりです。

- `java.util.HashSet` はそのクラスを許可し、`!java.util.HashSet` は拒否する
- `java.util.*` はパッケージのクラスに一致し、`java.util.**` はサブパッケージのクラスにも一致する
- `*` は全てのクラスに一致するので、末尾の `!*` は、それより前のパターンで許可されなかったクラスを全て拒否する
- `maxdepth=10` などの制限は、[複雑さの制限](#複雑さの制限)で説明する

配列は、配列の要素型でパターンと照合されます。文字列はパターンと照合されません。

### クラスが作る配列

一部のコレクションは、`readObject` の中で配列を作る前に、その配列をフィルタに検査させます ([複雑さの制限](#複雑さの制限)を参照)。この配列も要素型でパターンと照合されるので、パターン文字列では、その要素型も許可する必要があります。

`HashSet.readObject` は、次に作るハッシュテーブルの大きさに合わせた `java.util.Map$Entry` の配列を検査させます。Set が空でも検査させます。そのため、パターン文字列 `java.util.HashSet;!*` は全ての `HashSet` を拒否します。`java.util.HashSet;java.util.Map$Entry;!*` は受け付けます。

`ArrayList.readObject` は、要素がある場合に `java.lang.Object` の配列を検査させます。そのため、パターン文字列 `java.util.ArrayList;!*` は、空の `ArrayList` を受け付けますが、別の `ArrayList` を保持する `ArrayList` は拒否します。パターン文字列に `java.lang.Object` を加えると、受け付けます。

末尾の `!*` がなければ、こうした配列は `UNDECIDED` となり、ストリームはそれを受け付けます。これらの例は [`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md) で再現できます。

### フィルタのファクトリ

JEP 415 (Java 17) は、フィルタのファクトリを追加しました。ファクトリを使うと、アプリケーションは、JVM全体のフィルタ1つを使う代わりに、スレッドや入力点などの状況ごとにフィルタを選べます。ファクトリはフィルタを返す関数です。プロパティ `jdk.serialFilterFactory` か `ObjectInputFilter.Config.setSerialFilterFactory` で設定します。JDK は、`ObjectInputStream` が作られるたびと、ストリームにフィルタが設定されるたびにファクトリを呼びます。ストリームは、ファクトリが返したフィルタを使います。

JEP 415 は、フィルタを作ったり組み合わせたりするメソッドも追加しました。`ObjectInputFilter.allowFilter`、`rejectFilter`、`merge`、`rejectUndecidedClass` です。Java 11 にはファクトリもこれらのメソッドもなく、プロパティ `jdk.serialFilterFactory` は警告なしに無視されます。

### フィルタの設定

既定では、フィルタは設定されていません。設定は `jdk.serialFilter` か `ObjectInputFilter.Config.setSerialFilter` で行います。設定しない限り、`ObjectInputStream` はクラスパス上の `Serializable` なクラスを全て、制限なしに受け付けます[[6]](#参考文献)。

明示していないクラスを拒否するには、パターン文字列を `!*` で終えます。`!*` がないと、パターン文字列は名前を挙げたクラスだけを拒否し、残りを `UNDECIDED` とします。ストリームは `UNDECIDED` のクラスを受け付けるので、パターン文字列が想定していないクラスは全て通ります。

ストリーム固有のフィルタは、そのストリームではJVM全体のフィルタを置き換えます。`setObjectInputFilter` はファクトリが返したフィルタを使い、既定のファクトリは設定されたフィルタをそのまま返します。そのため、`jdk.serialFilter` は適用されなくなります[[6]](#参考文献)[[15]](#参考文献)。JVM全体のフィルタも適用するには、例えば `ObjectInputFilter.merge` やフィルタのファクトリで両者を組み合わせます。どちらも Java 17 からあります。

JDK は、RMI の2つの入力点に独自のフィルタを設定しています。RMI レジストリと分散ガベージコレクタは、必要なクラスと大きさだけを受け付けます。このフィルタは、プロパティ `sun.rmi.registry.registryFilter` と `sun.rmi.transport.dgcFilter` で変えられます[[1]](#参考文献)[[16]](#参考文献)。アプリケーション独自のリモートメソッドの引数を検査するのは、JVM全体のフィルタだけです。ただし、`UnicastRemoteObject.exportObject` でオブジェクト独自のフィルタを指定してエクスポートした場合は除きます[[17]](#参考文献)。

## 複雑さの制限

パターン文字列では、オブジェクトグラフとストリームの大きさも制限できます。`jdk.serialFilter` で設定したパターン文字列の制限は、JVM の全てのストリームに適用され、フィルタが呼ばれるたびに検査されます。以下のサブセクションでは、4つの制限と、`maxarray` がどの配列に及ぶかを説明します。

### 制限の種類

パターン文字列で指定できる制限は、次の4つです。

- `maxdepth` は、オブジェクトの入れ子の深さを制限する。ルートのオブジェクトは深さ 1 で、ほかのオブジェクトの中で読まれるオブジェクトは1段深くなる
- `maxrefs` は、内部参照数、つまりオブジェクト数と後方参照数の合計を制限する
- `maxbytes` は、ストリームから読むバイト数を制限する。検査はストリームを読みながら行われるので、上限に達するまでに読んだ部分が引き起こす処理は実行される
- `maxarray` は、配列の長さを制限する

各制限は独立に検査されますが、ペイロードのコストはそれらの組み合わせで決まります。幅が広く浅いグラフは深さの制限を通り、幅が狭く深いグラフは参照数の制限を通ります。組み合わせで何を抑えられ、何を抑えられないかは、[Java の jdk における SerialDOS](../../techniques/serialdos/java/jdk.ja.md#グラフの大きさを制限する) を参照してください。

### 配列の長さ

`maxarray` の対象になる配列は2種類あります。**ストリーム中の配列**は、`int[]` 型のフィールドの値などで、配列としてストリームに書き込まれ、読み込むときに検査されます。**クラスが `readObject` で作る配列**は、ストリームにはありません。例えば `ArrayList` は、要素数を書き込んだ後に要素を1つずつ書き込みます。`readObject` は、その要素数の `Object[]` を作ります。

`readObject` で作る配列が検査されるのは、クラスがそれを作る前に、その長さの検査をストリームに求める場合だけです。そのための JDK の内部メソッド (`checkArray`) は、公開 API ではありません[[8]](#参考文献)。Java 21 でこれを呼ぶクラスは、次のとおりです。

```text
java.util.ArrayDeque
java.util.ArrayList
java.util.CollSer
java.util.Collections$CopiesList
java.util.HashMap
java.util.HashSet
java.util.Hashtable
java.util.IdentityHashMap
java.util.PriorityQueue
java.util.Properties
java.util.concurrent.CopyOnWriteArrayList
java.util.concurrent.PriorityBlockingQueue
javax.management.openmbean.TabularDataSupport
```

JDK の外のクラスはこのメソッドを使えないので、それらが作る配列は `maxarray` の対象になりません。ストリームが大きな長さを宣言すれば、そのクラスはその分のメモリを確保します。そうしたクラスは、ストリームが宣言する長さで配列を作らないことで、自身を守ります。Guava 24.1 までは、`AtomicDoubleArray` の配列を直列化形式が宣言する長さで作っていました (CVE-2018-10237)。Guava 24.1.1 は、要素を読むたびに大きくなるビルダへ要素を追加していきます[[10]](#参考文献)[[11]](#参考文献)。Guava 24.1 で試したところ、要素数を1億と宣言する 87 バイトのストリームで、`maxarray=1000` でもヒープ 256 MiB が尽きました。この例は [`examples/java/filter-arrays`](../../../examples/java/filter-arrays/README.md) で再現できます。

## 手法

次の表は、このリポジトリの手法と、各手法が `jdk` で成立するかどうかを示します。理由は各手法の「適用可能性」の節で説明し、成立しない場合は備考にも簡単に記載します。

| 手法 | 成立 | 備考 |
|---|---|---|
| [SerialDOS](../../techniques/serialdos/java/jdk.ja.md) (`java/jdk/serialdos`) | する | - |
| [Turtles all the way down](../../techniques/turtles/java/jdk.ja.md) (`java/jdk/turtles`) | する | - |
| [Pre-Allocation](../../techniques/pre-allocation/java/jdk.ja.md) (`java/jdk/pre-allocation`) | する | - |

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
14. `java.util.TreeMap` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/TreeMap.java>
15. `java.io.ObjectInputStream.setObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputStream.html#setObjectInputFilter(java.io.ObjectInputFilter)>
16. `java.security` configuration file (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/conf/security/java.security>
17. `java.rmi.server.UnicastRemoteObject` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.rmi/java/rmi/server/UnicastRemoteObject.html>
