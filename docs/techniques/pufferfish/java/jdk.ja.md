---
title: Java の jdk における Pufferfish
linkTitle: jdk
source-commit: e5ef87c36ec7
---

識別子：`java/jdk/pufferfish`

このページでは、Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で Pufferfish を実現します。ノードになるクラスとグラフの組み立て方は処理系だけで決まるので、[Java における Pufferfish](README.ja.md) で説明しています。

## 実現方法

`jdk` では、[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフを `java.io.ObjectOutputStream` で書き出したものがペイロードです。ノードは `toString()` が child-recursive なコレクションです。ルートは、`ObjectInputStream` がそれを再構築する間にノードの `toString()` に達するトランポリンです。

[要件](../README.ja.md#要件)は次のように満たされます。

- **多対多パターン**：[`ObjectOutputStream`](../../../runtimes/java/jdk.ja.md#逆直列化の仕組み) は各コレクションを一度だけ書き、以降は後方参照で指す
- **resource-monotonic な child-recursive なメソッド**：[ノード](README.ja.md#ノード)のクラスの `toString()`
- **トランポリン**：`ObjectInputStream` がオブジェクトの再構築中に呼び出し、直接又は等価性のテストを通じてノードの `toString()` に達するメソッド

### トランポリン

ペイロードがトップのノードの `toString()` に達する経路は、`trampoline` パラメータが与えるクラスの連鎖です。カンマ区切りの `method:gadget` リンクを、主たるものから順に書きます。最初のリンクは `tostring` ガジェットで、到達するメソッドがノードの `toString()` です。`badattribute` を除く各ガジェットは、それを呼ぶ1つの `equals` トリガリンクから達します。連鎖は `tostring` リンクで始まる必要があります。`toString()` が手法に必要なメソッドだからです。緩い形はメソッドだけを書いて既定を補い、`tostring` は `tostring:xstring,equals:jcomponent` になります。詳細な形は各ガジェットを明示し、例えば `tostring:uidefaults,equals:hashmap` です。ガジェットは GadgetBuilder の toString トランポリンと等価性トランポリンのカタログに従います[[5]](#参考文献)。連鎖は [SerialDOS](../../serialdos/README.ja.md) の計算が先に走るかどうかで異なります ([トランポリンの選び方](../README.ja.md#トランポリンの選び方)を参照)。`jcomponent` と `badattribute` はノードをハッシュしません。Map のトリガはハッシュし、`uidefaults` ガジェットもハッシュします。

`tostring` ガジェットはノードの `toString()` に達します。3つは別のオブジェクトと比較し、`badattribute` は直接変換します。

**`badattribute`** はノードを直接変換し、トリガリンクを取りません。`BadAttributeValueExpException.readObject` は、文字列でない `val` に対して `val.toString()` を呼びます。セキュリティマネージャが設定されていないときです。これが等価性のテストもノードのハッシュもなしにトップのノードの `toString()` に達するので、どのノードでも動きます。JDK-8019292 がこの呼び出しを同一性のハッシュ値から作る文字列に置き換えたので、ガジェットが `toString()` に達するのはその変更より前だけです。試験では Java 8 と 11 で達し、`val` が `String` として宣言される Java 17 以降では達しません[[6]](#参考文献)。dsdos は、処理系が `val` をまだ `Object` として宣言する場合にだけこのペイロードを作り、それ以外では使用法のエラーを報告します。

**`xstring`** は `java.xml` モジュールの `XString.equals(Object)` で比較します。これは `str().equals(obj.toString())` を返すので、相手の `toString()` を呼びます[[3]](#参考文献)。

**`xstringforfsb`** は `XStringForFSB` を使います。同じパッケージの `XString` のサブクラスで、`equals()` は同じです[[3]](#参考文献)。文字列を取るコンストラクタがないので、dsdos はコンストラクタなしで割り当て、文字列キャッシュのフィールドを直接設定します。

**`uidefaults`** は、トップのノードを素の `HashMap` のキーにし、`UIDefaults$TextAndMnemonicHashMap` と比較します。この Map の `get(Object)` は、保持しないキーに対して `key.toString()` を呼びます[[7]](#参考文献)。比較はノードを引くので、このガジェットはノードをハッシュします。`ArrayDeque` ノードは、Map のトリガと同じく SerialDOS を回避します。

`equals` トリガは、オブジェクトの対を `equals()` で比較して、逆直列化の途中で `tostring` ガジェットを呼びます。`badattribute` を除く各ガジェットにトリガが要り、既定のトリガは `jcomponent` です。

**`jcomponent`** は、クライアントプロパティを `javax.swing.ArrayTable` に保持します。その `writeObject` と `readObject` は各キーと値の対をテーブルへ入れます。`ArrayTable` は保持するキーが8個未満の間、新しいキーを既にあるキーと `equals()` だけで比較し、ハッシュしません[[4]](#参考文献)。`JPanel` は2つのクライアントプロパティを逆直列化の途中で `equals()` で比較し、テーブルはハッシュ値を計算しません。どのノードでも動きます。ただし `uidefaults` ガジェットは、自身の検索でノードをハッシュします。

**`hashmap`、`hashtable`、`concurrenthashmap`** は、ハッシュ値が衝突する2つの内側の `HashMap` を保持します。外側の Map の再構築がそれらを `AbstractMap.equals` で比較します。外側の Map の再構築は、先に2つの内側の Map をハッシュします。そのハッシュ値はトップのノードのハッシュ値を含むので、`hashCode()` が child-recursive なノードは SerialDOS を先に走らせます。`hashCode()` が `Object` の同一性のハッシュ値である `ArrayDeque` ノードでは、ハッシュが安く済み、文字列への変換だけが高コストになります。

### ペイロードの書き出し

[Java における Pufferfish](README.ja.md#グラフの組み立て) のグラフは、`new ObjectOutputStream(out).writeObject(root)` で書き出します。`root` は連鎖の先頭です。`jcomponent` トリガでは、パネル自体の直列化がグラフを変換しないように書き出します。`ArrayTable.writeArrayTable` は各値を `get()` で引き、これが同じ `equals()` を呼びます。そこで、ジェネレータはトップのノードの位置にプレースホルダを書き、`ObjectOutputStream.replaceObject` でトップのノードに置き換えます。書き出されたストリームはグラフ全体を保持し、書き出しだけが変換を避けます。

## 再現

dsdos はペイロードを生成し、子プロセスでテストします。次のコマンドは、緩い既定の連鎖、幅の広いグラフ、SerialDOS を回避する `ArrayDeque` ノードのハッシュに基づくトリガを試します。さらに `xstringforfsb` と `uidefaults` のガジェットも試します。

```bash
./dsdos java generate java/jdk/pufferfish --param depth=40 --out pufferfish.bin
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param depth=24
./dsdos java test java/jdk/pufferfish --param trampoline=tostring --param width=8 --param depth=9
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:xstring,equals:hashmap --param depth=28
./dsdos java test java/jdk/pufferfish --param trampoline=tostring:xstringforfsb --param depth=24
./dsdos java test java/jdk/pufferfish --param node=arraydeque --param trampoline=tostring:uidefaults,equals:hashmap --param depth=28
```

パラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkpufferfish) に記述しています。`node`、`trampoline`、`width`、`depth`、`marker` がグラフの各部を選びます。`./dsdos java describe java/jdk/pufferfish` が連鎖の文法を表示します。`tostring:badattribute` の連鎖は `JDK_VERSION=8` 又は `11` でビルドしたイメージが要り、より新しいバージョンでは使用法のエラーになります。ほかの JDK のバージョンは、別の `JDK_VERSION` でイメージをビルドすればテストできます。

## 影響

ペイロードの逆直列化は、幅 $w$、深さ $n$ に対して $w^n$ で増える文字列を作り、それをまとめてヒープ上に保持します。スレッドは文字列を作る間 CPU コアを使い切り、文字列が空きヒープを超えると逆直列化は `java.lang.OutOfMemoryError` で終わります。幅 2 では、結果は約 $8 \cdot 2^n$ 文字です。Java 21 で試したところ、深さ 20 の `ArrayDeque` グラフの文字列は 8,388,601 文字でした。

### 観測結果

結果は全て、OpenJDK 21.0.13 (Temurin) で `test` を実行したものです。CPU 1個 (Intel Xeon @ 2.30 GHz) とメモリ 2 GiB に制限したコンテナで、`test` の既定のヒープ上限 512 MiB を使いました。時間は `readObject` の前後で測ります。「ピークメモリ」は逆直列化するプロセスのピークの実メモリです。

既定の連鎖、幅 2 の `ArrayDeque` ノードと `jcomponent` トリガ、`xstring` ガジェット：

| 深さ | ペイロード (バイト) | 結果 | 時間 (ms) | ピークメモリ (MiB) |
|---:|---:|---|---:|---:|
| 20 | 3,752 | 完了 | 281 | 176 |
| 22 | 3,832 | 完了 | 709 | 392 |
| 24 | 3,912 | 完了 | 2,512 | 570 |
| 26 | 3,992 | `OutOfMemoryError` | 4,878 | 571 |
| 28 | 4,072 | `OutOfMemoryError` | 5,240 | 571 |

各段が結果を2倍にするので、割り当てが失敗するまでメモリも2倍ずつ増える。深さ 24 はピーク 570 MiB で完了し、深さ 26 はヒープを使い切った。ペイロードは1段当たり約 80 バイト増える。

既定の `xstring` ガジェットと各 `equals` トリガ、幅 2 の `ArrayDeque` ノード、深さ 28 (いずれもヒープ 512 MiB)：

| トリガ | 結果 | 時間 (ms) |
|---|---|---:|
| `jcomponent` | `OutOfMemoryError` | 5,240 |
| `hashmap` | `OutOfMemoryError` | 4,842 |
| `hashtable` | `OutOfMemoryError` | 4,465 |
| `concurrenthashmap` | `OutOfMemoryError` | 4,867 |

`jcomponent` トリガと3つの `tostring` ガジェット、同じグラフ：

| ガジェット | 結果 | 時間 (ms) |
|---|---|---:|
| `xstring` | `OutOfMemoryError` | 5,240 |
| `xstringforfsb` | `OutOfMemoryError` | 3,999 |
| `uidefaults` | `OutOfMemoryError` | 3,955 |

`hashCode()` が child-recursive なノードでは、Map のトリガは [SerialDOS](../../serialdos/java/jdk.ja.md) を先に走らせます。`HashSet` ノードと `hashmap` トリガでは、深さ 30 はハッシュで時間を費やし、85 秒後に `OutOfMemoryError` へ達しました。深さ 34 は 120 秒ではハッシュが終わりませんでした。`ArrayDeque` ノードでは、同じ `hashmap` トリガが、深さ 30 で 4.8 秒後に `OutOfMemoryError` へ達しました。トップのノードのハッシュ値が同一性のハッシュ値1つだからです。`jcomponent` トリガはハッシュ値を計算しないので、そこでは `HashSet` ノードもグラフを変換した後にヒープを使い切ります。

Java 8u462、11.0.28、17.0.16、25.0.1 でも `ArrayDeque` ノードは深さ 28 で `OutOfMemoryError` に終わりました。`jcomponent` と `concurrenthashmap` の両方のトリガで同じです。Java 8・11・17 は 2.1〜2.4 秒、Java 25 は 4.6〜4.7 秒でした。

`badattribute` ガジェットは `toString()` に直接達するので、どのノードでもヒープを使い切ります。同じ深さ 28 の `ArrayDeque` グラフは、Java 8 で 2.4 秒、Java 11 で 2.7 秒で `OutOfMemoryError` に達しました。`BadAttributeValueExpException.val` が `String` である Java 17 以降では、dsdos はこの連鎖に使用法のエラーを報告します。

## 対策

`jdk` では、2つの対策があらゆるペイロードに対してメモリを抑えます。割り当てを失敗させるヒープの上限と、時間も抑えてアプリケーションのヒープを隔離する別プロセスです。クラスの許可リストとフィルタのグラフの制限は、通過するペイロードを狭めます。残りの対策は、文字列への変換に当てはめた [SerialDOS](../../serialdos/java/jdk.ja.md#対策) の対策です。

### 信頼できないデータを逆直列化しない

信頼できない入力に `ObjectInputStream` を使わないことは、別プロセス以外でペイロードの形によらない唯一の対策です。以下のほかの対策は、いずれも一部のペイロードを通します。

### メモリを制限する

ヒープの上限 (`-Xmx`) は、結果が空きヒープを超えると文字列への変換を `OutOfMemoryError` で失敗させます。途中までの結果は回収可能になるので、JVM は続きます ([メモリを制限する](README.ja.md#メモリを制限する)を参照)。測定では、512 MiB のヒープが全てのペイロードを止めましたが、運んだリクエストは失敗しました。失敗は逆直列化するスレッドだけにとどまらないので、アプリケーションを隔離するのは独立したヒープを持つ別プロセスです。

### 別プロセスで時間とメモリを制限する

時間とメモリの上限に達したら終了する別プロセスで逆直列化すれば、あらゆるペイロードの両方の資源を抑えます。どの Java のバージョンでも、フィルタが受け付けるクラスによらず同じです。これは [Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する) が記述する対策に、メモリの上限を加えたものです。`dsdos test` がこれを行います。独自の `-Xmx` と実時間のタイムアウトを持つ子 JVM で逆直列化するので、上のペイロードはツールのメモリを取る代わりに `OutOfMemoryError` で失敗します。

### クラスを制限する

[`ObjectInputFilter`](../../../runtimes/java/jdk.ja.md#型の検証) によるクラスの許可リストは、ノードとトランポリンの対を1つも許可しない場合にだけペイロードを止めます。[SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) と同じです。Pufferfish のトランポリンは、上に挙げたいずれかの連鎖のクラスです。

- `BadAttributeValueExpException` だけ
- `tostring` ガジェットとトリガの組み合わせ

`tostring` ガジェットは `XString`、そのサブクラス `XStringForFSB`、又は `UIDefaults$TextAndMnemonicHashMap` です。トリガは `JComponent` (`ArrayTable` 経由) 又はハッシュに基づく Map です。1つの連鎖と、内容に基づく `toString()` を持つノードを許可するリストは、ペイロードを許可します。`XString` を許可しないなど、1つの連鎖を塞いでも手法は止まりません。別のクラスを通じた `toString()` への連鎖が代わりになるからです。そのクラスは、アプリケーションやクラスパス上のライブラリにあります。SerialDOS と同じく、許可リストが手法を止めるのは次の場合だけです。内容から文字列への変換が定義されるノードや、文字列への変換に達するトランポリンを1つも許可しない場合です。

### グラフの大きさを制限する

フィルタは `maxdepth`、`maxrefs`、`maxbytes` を制限します ([複雑さの制限](../../../runtimes/java/jdk.ja.md#複雑さの制限)を参照)。Pufferfish に対しては、深さと参照数で結果を抑えます。結果をヒープ内に収める上限は [SerialDOS](../../serialdos/java/jdk.ja.md#グラフの大きさを制限する) より低くなります。CPU を占有し続ける深さより浅い深さでヒープが埋まるからです。測定では深さ 20 台で既に 512 MiB のヒープを使い切ったので、メモリを抑えるほど低い `maxdepth` は、約 20 段より深く入れ子になったストリームを拒みます。サイズの上限 (`maxbytes`) は効きません。ペイロードが数キロバイトなのに対し、結果は数百メガバイトだからです。

### 時間を制限する

逆直列化するスレッドを中断するだけの時間の上限は、メモリを抑えません。上限が発火する前に結果がヒープを埋めうるうえ、そもそもスレッドは外から止められません ([Java における SerialDOS](../../serialdos/java/README.ja.md#時間を制限する)を参照)。時間とメモリの両方を抑えるのは別プロセスだけです。

### jdk では使えない対策

手法の2つの対策は `jdk` では使えません。理由は [SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) で挙げたとおりです。

**[共有参照を拒否する](../README.ja.md#serialdos-と共有する対策)**ことはフィルタではできません。`ObjectInputStream` は常に共有参照を保持します。

**[経路の数を数える](../README.ja.md#serialdos-と共有する対策)**こともできません。フィルタは一度に1つのオブジェクトを受け取り、グラフ全体を受け取らないからです。

### 処理系による対策

2つの対策は `jdk` ではなく処理系のクラスに関わり、[Java における Pufferfish](README.ja.md#対策) で扱います。

**[child-recursive なメソッドを避ける](README.ja.md#child-recursive-なメソッドを避ける)**ことは、保持するコレクションを `toString()` から外して、アプリケーション自身のクラスがノードになるのを止めます。標準のコレクションには当てはめられません。

**[メモリを制限する](README.ja.md#メモリを制限する)**ことと別プロセスは処理系に関わり、前の項でまとめています。

## 参考文献

1. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, sections 2 and 5: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
2. *Java Object Serialization Specification*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/index.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
4. `javax.swing.ArrayTable` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/ArrayTable.java>
5. Bruno Kreyssig et al., *GadgetBuilder*, trampoline implementations: <https://github.com/software-engineering-and-security/gadgetbuilder>
6. `javax.management.BadAttributeValueExpException` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.management/share/classes/javax/management/BadAttributeValueExpException.java>
7. `javax.swing.UIDefaults` source (OpenJDK), nested `TextAndMnemonicHashMap`: <https://github.com/openjdk/jdk/blob/master/src/java.desktop/share/classes/javax/swing/UIDefaults.java>
