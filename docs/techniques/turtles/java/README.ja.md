---
title: Java における Turtles all the way down
linkTitle: Java
source-commit: 041d6894e06d
---

このページでは、Java における Turtles all the way down のうち、処理系だけで決まる部分を扱います。ノードになるクラス、循環の組み立て方、`StackOverflowError` の扱いのようにシリアライザに依存しない対策です。トランポリン、ペイロードの形式、測定結果、シリアライザ自身の対策は、シリアライザごとのページで扱います。

- [`jdk`](jdk.ja.md) (`java/jdk/turtles`)

## 実現方法

Java では、[Turtles all the way down](../README.ja.md#仕組み) の循環を、自分自身を含む標準ライブラリのコレクション1つで組み立てられます。Dietrich らの論文のペイロードでは、それは `HashMap` のキーにした `ArrayList` です[[8]](#参考文献)。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：Java のコレクションは自分自身を含んでよい。`List` インタフェースはこれを認めているが、その場合 `equals` と `hashCode` は適切に定義されなくなると注意している[[2]](#参考文献)
- **child-recursive なメソッド**：ノードのクラスの `hashCode()`。`Set` と `List` の契約は、これを要素から定義している ([ハッシュと等価性](../../../runtimes/java/README.ja.md#ハッシュと等価性)を参照)。`Collection` インタフェースによれば、自分自身を含むコレクションではこのメソッドは失敗することがあり、ほとんどの実装はその場合を扱わない[[1]](#参考文献)
- **トランポリン**：シリアライザが全ての要素 (又はキー) をハッシュテーブルに入れて再構築するコレクション。どのコレクションがそうするかは、シリアライザによる

### ノード

ノードのクラスは [SerialDOS](../../serialdos/java/README.ja.md#ノード) と同じで、呼ばれるたびに要素からハッシュ値を計算するコレクションです。例えば `HashSet`、`ArrayList`、`LinkedList` がそうです。`AbstractList.hashCode()` と `AbstractSet.hashCode()` は、ハッシュ値を求めているコレクションに印を付けずに要素をたどります[[3]](#参考文献) [[4]](#参考文献)。自分自身を値として保持する `HashMap` も、同じように再帰します。

標準のコレクションのうち、`Hashtable` は例外です。`Hashtable` の `hashCode()` は、計算中にロードファクタの符号を反転してテーブルに印を付け、印の付いたテーブルに達すると 0 を返します[[5]](#参考文献)。Java 21 で試したところ、自分自身を値として保持する `Hashtable` を `HashSet` の下に置いても、エラーなく逆直列化されました。それでも `Hashtable` は、再構築の際にキーのハッシュ値を求めるので、トランポリンにはなります。

### 循環の組み立て

循環は、コレクションの公開メソッドで組み立てられます。次のコードは、最小の循環である自分自身を含む `ArrayList` を `HashSet` のルートの下に組み立て、`root` をシリアライザで書き出せる状態にします。

```java
List<Object> self = new ArrayList<>();
Set<Object> root = new HashSet<>();
root.add(self);  // while self is still empty
self.add(self);
```

ルートは、`self` が何も保持していないうちに `self` を受け取ります。そのため、グラフを組み立てる間に循環のハッシュ値は計算されません。論文のペイロードも同じ方法で組み立てます。List は Map に入れた後で自分自身に加えられ、そのときハッシュ値は求め直されません[[8]](#参考文献)。$k$ 個のコレクションからなる長い循環も、同じ方法で組み立てます。ルートが最初のコレクションを受け取り、各コレクションは次のコレクションを空のうちに受け取り、最後のコレクションが最初のコレクションを受け取ります。ハッシュに基づくノードでは、循環を閉じるときに連鎖のハッシュ値を1回求めますが、循環はその後に閉じるので、計算は終わります。

## 対策

Java では、エラーが数ミリ秒で逆直列化を終わらせるので、処理系に関わる対策は時間ではなくエラーを扱います。アプリケーション独自のクラスはハッシュ値の計算を守り、同一性で比較するハッシュテーブルを使えますが、標準のコレクションは変えられません。ほかの対策はシリアライザに依存します。

### child-recursive なメソッドを循環から守る

アプリケーション独自のクラスは、`Hashtable` のようにハッシュ値を計算中のオブジェクトに印を付けるか、コレクションを保持するフィールドを計算から外せば、ノードにならなくなります。そうしたオブジェクトに達すると、何を含んでいても再帰はそこで終わります。

`Hashtable` 以外の標準のコレクションはハッシュ値の計算を守っておらず、変えることもできません[[1]](#参考文献)。この対策で守れるのは、シリアライザが標準のコレクションもノードとして拒否する場合だけです。

### 同一性で比較するハッシュテーブルを使う

`IdentityHashMap` は、シリアライザが再構築する際にキーのメソッドを呼ばないので、トランポリンになりません。[Java における SerialDOS](../../serialdos/java/README.ja.md#同一性で比較するハッシュテーブルを使う) と同じく、既存の型の `java.util` のハッシュに基づくコレクションを置き換えることはできません。

### スタックの上限でのエラーを扱う

シリアライザの呼び出しの周りで `StackOverflowError` を捕捉すると、ペイロードは拒否された入力として終わります。このエラーは `Exception` ではなく `Error` なので[[7]](#参考文献)、アプリケーションが `readObject` の周りに普通書くハンドラを通り抜けます。捕捉すれば、スレッドは動き続けられます ([再帰とスタックの深さ](../../../runtimes/java/README.ja.md#再帰とスタックの深さ)を参照)。[`java/jdk/turtles`](jdk.ja.md) の 112 バイトのペイロードを Java 8～25 の5つの版で試しました ([`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md))。どの版でも結果は同じでした。

- `catch (IOException | ClassNotFoundException e)` と `catch (Exception e)` はエラーを捕捉せず、エラーはメソッドの外へ出た
- `ThreadPoolExecutor` では、`execute()` で渡したタスクごとにワーカスレッドが終わり、プールは新しいスレッドで置き換えた。`submit()` に渡したタスクはエラーを `Future` に保持し、その `get()` は `ExecutionException` を投げた
- エラーは 1,024 個のフレームを持ち、`printStackTrace()` はペイロードごとに約 60,000 文字を書き出した
- `catch (StackOverflowError e)` では、同じスレッドが 1,000 個のペイロードを続けて逆直列化し、その後に普通のストリームも逆直列化した。ペイロード1つ当たり 0.8～2.1 ms であった

プールがワーカを置き換えるのは、タスクが投げたエラーでワーカが異常終了するからです[[6]](#参考文献)。このようなプールに属さないスレッドは、終わったままです。置き換えのたびに新しいスレッドが作られ、トレースを記録するたびにログが増えるので、エラーを通すアプリケーションは、ペイロードごとにスレッド又はログの分の負担を負います。呼び出し箇所で `StackOverflowError` を捕捉し、ログを1行にとどめるハンドラは、その両方を避けます。Dietrich らの *SecureObjectInputStream* は、executor フレームワークのワーカスレッドでこれを行います。`Future` はエラーを `ExecutionException` で包み、SecureObjectInputStream はそれをセキュリティ例外に変えます[[8]](#参考文献)。

このハンドラでは、エラーより前の処理は止まりません。[SerialDOS のグラフを囲む循環](../../serialdos/java/README.ja.md#循環による増幅)では、エラーは数秒の計算の後に起きるので、捕捉しても何も抑えられません。

### シリアライザによる対策

手法の対策のうち4つはシリアライザに関わるので、シリアライザごとのページで検討します。

**[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)** ことは、ペイロードの形に左右されない唯一の対策です：[`jdk`](jdk.ja.md#信頼できないデータを逆直列化しない)

**[循環を拒否する](../README.ja.md#循環を拒否する)** ことができるかは、再構築中のオブジェクトへの参照をシリアライザが拒否できるかで決まります：[`jdk`](jdk.ja.md#jdk-では使えない対策)

**[クラスを制限する](../README.ja.md#クラスを制限する)** 方法は、シリアライザの型の検証で決まります：[`jdk`](jdk.ja.md#クラスを制限する)

**[グラフの大きさを制限する](../README.ja.md#グラフの大きさを制限する)** 方法は、シリアライザの複雑さの制限で決まります：[`jdk`](jdk.ja.md#グラフの大きさを制限する)

### 当てはまらない対策

**[時間を制限する](../README.ja.md#時間を制限する)** ことは、Java には当てはまりません。スレッドのスタックの大きさは固定で、再帰は数ミリ秒で終わるからです。SerialDOS のグラフを囲む循環については、[Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) を参照してください。

## 参考文献

1. `java.util.Collection` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/Collection.html>
2. `java.util.List` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/List.html>
3. `java.util.AbstractList` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractList.java>
4. `java.util.AbstractSet` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/AbstractSet.java>
5. `java.util.Hashtable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/Hashtable.java>
6. `java.util.concurrent.ThreadPoolExecutor` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/ThreadPoolExecutor.html>
7. `java.lang.StackOverflowError` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/StackOverflowError.html>
8. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2.2 and 5.3: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
