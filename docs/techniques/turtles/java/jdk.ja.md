---
title: Java の jdk における Turtles all the way down
linkTitle: jdk
source-commit: 34b4e7737d11
---

識別子：`java/jdk/turtles`

Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で Turtles all the way down を実現する方法を説明します。ノードのクラス、循環参照を含むグラフの組み立て方、増幅、`StackOverflowError` の扱いは処理系だけで決まります。[Java における Turtles all the way down](README.ja.md) を参照してください。

## 実現方法

`jdk` でのペイロードは、[Java における Turtles all the way down](README.ja.md#循環の組み立て) の循環参照を含むグラフを、ハッシュに基づくコレクションの下に置いたものです。グラフは `java.io.ObjectOutputStream` で書き出します。標準ライブラリ以外のクラスは要りません。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：ストリームの文法に従い、`ObjectInputStream` はオブジェクトの要素やフィールドを読む前に、オブジェクトへハンドルを割り当てる[[1]](#参考文献)。したがって、コレクションの要素は、読み込み途中のコレクション自身を後方参照で指せる
- **child-recursive なメソッド**：[ノードのクラス](README.ja.md#ノード)の `hashCode()`
- **トランポリン**：ハッシュに基づくコレクションの `readObject` メソッド。全ての要素 (又はキー) をハッシュテーブルに入れるので、要素の `hashCode()` を呼ぶ

### トランポリン

トランポリンのクラスは [jdk における SerialDOS](../../serialdos/java/jdk.ja.md#トランポリン) と共通です。`java.util` のハッシュに基づく Set と Map の `readObject` メソッドと、ハッシュに基づく Set や Map をフィールドに持つクラスがトランポリンになります。例えば `HashSet`、`HashMap`、`ConcurrentHashMap` です。Java 21 で、6種類のノードと6種類のトランポリンの組み合わせを全て試したところ、36 通りの全てが `StackOverflowError` で終わりました。ノードは `HashSet`、`LinkedHashSet`、`ArrayList`、`LinkedList`、`Vector`、`CopyOnWriteArrayList` です。トランポリンは `HashSet`、`LinkedHashSet`、`HashMap`、`LinkedHashMap`、`Hashtable`、`ConcurrentHashMap` です。

トランポリンは、循環経路の外に置く必要があります。`ObjectInputStream` は参照を深さ優先で復元し、ハッシュに基づくコレクションは要素を1つ読むたびにハッシュテーブルへ入れます。循環経路上のハッシュに基づくコレクションが要素のハッシュ値を求める時点では、循環経路上で最初に読み始めたコレクションはまだ要素を持たないので、ハッシュ計算は終わります。トランポリンは、循環経路上の全ての参照を読んだ後で、最初のコレクションのハッシュ値を求めます。Java 21 で試したところ、次の2つのペイロードはエラーなく逆直列化されました。1つは `HashSet` が `ArrayList` を参照し、`ArrayList` が元の `HashSet` を参照するペイロード、もう1つは自分自身を参照する `HashSet` です。どちらもトランポリン自身が循環経路上にあり、トランポリンが要素のハッシュ値を求める時点で、トランポリンはまだ空です。

### ペイロードの書き出し

[Java における Turtles all the way down](README.ja.md#循環の組み立て) のグラフは、`new ObjectOutputStream(out).writeObject(root)` で書き出します。自分自身を参照するコレクションは1回だけ書き出され、コレクションの要素は、コレクション自身への後方参照になります。`HashSet` の下の `ArrayList` ではストリームは 112 B、`HashSet` の下の `HashSet` では 79 B です。Dietrich らの論文のペイロードは、自分自身を参照する `ArrayList` を `HashMap` のキーにしたもので[[3]](#参考文献)、144 B です。

増幅を使うペイロード ([増幅](README.ja.md#増幅)を参照) では、増幅対象の部分グラフは同じ `Integer` への多数の参照からなる List です。循環経路上の最初のコレクションは、循環経路上の次のコレクション (コレクションが1つなら自分自身) への参照より前に、増幅対象の部分グラフを参照します。`Integer` は1回だけ書き出され、2回目からは後方参照になるので、要素1つ当たり、ストリームは 5 B 増えます。[トランポリン](#トランポリン)は要素のハッシュ値を求めるので、ペイロードで増幅できるのは `hashCode()` の処理量です。

## 再現

dsdos はペイロードを生成し、子プロセスで試します。次のコマンドの1行目は最小のペイロードを生成します。2行目以降は順に、最小のペイロード、論文のペイロード、別のノードとトランポリン、循環経路上のノードが 100 個のペイロード、増幅を使うペイロードを試します。

```bash
./dsdos java generate java/jdk/turtles --out turtles.bin
./dsdos java test java/jdk/turtles
./dsdos java test java/jdk/turtles --param trampoline=hashmap
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
./dsdos java test java/jdk/turtles --param depth=100
./dsdos java test java/jdk/turtles --param count=100000
```

dsdos のパラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkturtles) で説明しています。`node` と `trampoline` は[実現方法](#実現方法)で述べたクラスを選びます。`depth` は循環経路上のノード数、`count` は増幅対象の部分グラフにする List の要素数です ([ペイロードの書き出し](#ペイロードの書き出し)を参照)。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) は、最小のペイロードを逆直列化します。`readObject` は、`try`–`catch` やスレッドプールなど、アプリケーションが一般的に使う方法で呼びます。

## 影響

循環だけのペイロードでは、`readObject` は 51 ms 以内に `StackOverflowError` を投げ、循環経路上のノードを 100 個にしても時間はほぼ変わりません。サービス拒否になるかどうかは、アプリケーションのエラーハンドリングで決まります ([スタック上限によるエラーを扱う](README.ja.md#スタック上限によるエラーを扱う)を参照)。増幅を使うペイロードでは、時間は List の要素数と再帰の深さの積に比例して延び、要素数 100 万の List ではエラーまでの時間は 13.6 s です。

### 観測結果

結果は全て、2 CPU (Intel Xeon) とメモリ 2 GiB に制限したコンテナで得たもので、ヒープの上限は 512 MiB、スタックの大きさは既定のままです。逆直列化するプロセスの常駐メモリのピークは 45 MiB 未満でした。時間は `readObject` の呼び出しの前後で測ったもので、JVM の起動を含まず、エラーの生成を含みます。参照数は、フィルタが `maxrefs` と比べる、ストリーム内のオブジェクト参照数です。

OpenJDK 21.0.13 (Temurin) で、`HashSet` のトランポリンの下に `ArrayList` 又は `HashSet` の循環を置いた結果です。

| ノード | 循環経路上のノード数 | ペイロード (B) | 参照数 | 結果 | 時間 (ms) |
|---|---:|---:|---:|---|---:|
| `ArrayList` | 1 | 112 | 5 | `StackOverflowError` | 23～32 |
| `ArrayList` | 10 | 265 | 14 | `StackOverflowError` | 24 |
| `ArrayList` | 100 | 1,795 | 104 | `StackOverflowError` | 27 |
| `HashSet` | 1 | 79 | 4 | `StackOverflowError` | 31 |

ほかの版でも、循環経路上のノード数が 1 と 100 のペイロードを試しました。`ArrayList` と `HashSet` のどちらでも `StackOverflowError` で終わり、14～51 ms 掛かりました。試した版は Java 8u514、11.0.33、17.0.21、25.0.5 です。Java 21 でノードとトランポリンのクラスの 36 通りの組み合わせを試したところ、時間は 23～41 ms でした。ペイロードが最も大きくなったのは `ConcurrentHashMap` をトランポリンにした場合で、1,054～1,172 B でした。`ConcurrentHashMap` の直列化形式は、互換性のためにセグメントとロックを持ちます[[4]](#参考文献)。

増幅を使うペイロードの結果です。OpenJDK 21.0.13 (Temurin) で、`HashSet` のトランポリンの下に、自分自身を参照する `ArrayList` を置きました。

| List の要素数 | ペイロード (B) | 結果 | 時間 (ms) |
|---:|---:|---|---:|
| 0 | 112 | `StackOverflowError` | 24 |
| 1,000 | 5,201 | `StackOverflowError` | 44～45 |
| 10,000 | 50,201 | `StackOverflowError` | 134～139 |
| 100,000 | 500,201 | `StackOverflowError` | 980～982 |
| 1,000,000 | 5,000,201 | `StackOverflowError` | 13,638～13,675 |

List のハッシュ計算が時間の大半を占めるようになると、時間は List の要素数に比例して延びました。同じ処理系で、要素数 100 万の List を1回ハッシュ計算する時間は約 0.9 ms でした。`ArrayList` 自身への参照によって、List のハッシュ計算の時間は約 15,000 倍になりました。

## 対策

`jdk` では、信頼できないデータを逆直列化しなければ、Turtles all the way down は起きません。クラスの許可リストも、ノード又はトランポリンを受け付けなければペイロードを止めます。グラフの深さの制限で止めるには、入れ子構造を持つ通常のデータも拒否する値にする必要があります。フィルタは循環参照を含むグラフを拒否できません。参照数と配列の制限は要素数の多い List による増幅を抑えますが、SerialDOS のグラフによる増幅は抑えません。`StackOverflowError` の捕捉は、どちらの増幅も抑えません。処理系に関わる対策、特に `StackOverflowError` の扱いは、[Java における Turtles all the way down](README.ja.md#対策) で検討します。

### 信頼できないデータを逆直列化しない

[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#信頼できないデータを逆直列化しない) と同じく、信頼できない入力に `ObjectInputStream` を使わないことは、ペイロードの形に左右されない唯一の対策です。

### クラスを制限する

[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) と同じく、`ObjectInputFilter` の許可リストでペイロードを止められるのは、ノードとトランポリンの組み合わせを1つも受け付けない場合だけです。SerialDOS を通す許可リストは、Turtles all the way down のペイロードも通します。1つのクラスがノードとトランポリンを兼ねることもあります。Java 21 で、自分自身を参照する `HashSet` を `HashSet` のルートの下に置いて試しました。許可リスト `java.util.HashSet;java.util.Map$Entry;!*` はペイロードを通し、逆直列化は `StackOverflowError` で終わりました。

### グラフの大きさを制限する

通常のデータを通す `maxrefs` の値ではペイロードは止まらず、`maxdepth` でペイロードが止まるのは 2 以下のときだけです。フィルタは元のノードに戻る参照を、参照を保持するコレクションの1段下に数えます。したがって、最小のペイロードの入れ子は3段で、参照数は `HashSet` のノードでは4、`ArrayList` のノードでは5です。Java 21 で試したところ、`maxdepth=3;maxrefs=5` は循環経路上のコレクションが1つのペイロードを通し、`maxrefs=4` は `HashSet` のノードのペイロードを通しました。`maxdepth=2` は `java/jdk/turtles` の全てのペイロードを拒否しました。ただし、`maxdepth=2` は、ルートの参照するコレクションが更にコレクションを参照するストリームを全て拒否します。例えば、値が数値の List である Map も拒否されます。

循環経路上のコレクションが1つ増えるごとに、入れ子は1段深くなります。攻撃者はコレクション1つで、入れ子の深さが3の循環を作れます。グラフの深さの制限が3以上なら、ペイロードは通ります。最小のペイロードは 79 B と 112 B なので、ストリームの大きさの制限でも止まりません。

[ペイロードの書き出し](#ペイロードの書き出し)で述べた、要素数の多い List による増幅は、`maxrefs` と `maxarray` で抑えられます。各要素が参照として数えられ、`ArrayList` の `readObject` は配列の長さをフィルタに検査させるからです。Java 21 で要素数 10,000 の List を試しました。

- `maxrefs=1000` と `maxarray=1000` は、どちらも 30 ms 以内にペイロードを拒否した
- `maxrefs=100000` はペイロードを通し、逆直列化は 138 ms 後に `StackOverflowError` で終わった

増幅対象の部分グラフが SerialDOS のグラフなら、ペイロードは参照数と配列の制限の下に収まります。自分自身を参照するコレクションで SerialDOS のグラフを囲んだペイロードの参照数は、[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#グラフの大きさを制限する) に示しています。

### jdk では使えない対策

手法の対策のうち1つは、`jdk` では適用できません。

**[再構築中のオブジェクトへの参照を拒否する](../README.ja.md#再構築中のオブジェクトへの参照を拒否する)** ことは、フィルタではできません。`ObjectInputStream` は、再構築中のオブジェクトへの後方参照も含め、後方参照を必ず解決します。`ObjectInputStream` は、後方参照ごとにクラスなしでフィルタを呼びます[[2]](#参考文献) ([jdk における SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) を参照)。フィルタには、元のノードに戻る後方参照と、完成したオブジェクト又はクラス記述子への後方参照を区別できません。

### 処理系による対策

手法の対策のうち5つは、`jdk` ではなく処理系又はアプリケーションのクラスに関わるので、[Java における Turtles all the way down](README.ja.md#対策) で検討します。

**[child-recursive なメソッドを循環から守る](README.ja.md#child-recursive-なメソッドを循環から守る)** と、アプリケーション独自のクラスはノードとして利用できなくなります。標準のコレクションには適用できないので、標準のコレクションのノードは、フィルタがクラスを制限しなければ止まりません。

**[同一性で比較するハッシュテーブルを使う](README.ja.md#同一性で比較するハッシュテーブルを使う)** と、`IdentityHashMap` を使ったアプリケーション独自のフィールドはトランポリンにならなくなります。ただし、`java.util` のハッシュに基づくコレクションは変わりません。

**[スタック上限によるエラーを扱う](README.ja.md#スタック上限によるエラーを扱う)** 対策では、`readObject` の周りで `StackOverflowError` を捕捉します。循環だけのペイロードでは、スレッドを終了させずに逆直列化の失敗として扱えます。増幅を使うペイロードでは、処理の大半がエラーより前に行われるので、捕捉してもエラーの発生前に生じる負荷は抑えられません。

**[時間を制限する](README.ja.md#時間を制限する)** 対策では、増幅を使うペイロードを、エラーを待たずに打ち切ります。循環だけのペイロードは、逆直列化が 51 ms 以内にエラーで終わるので、時間の制限の対象になりません。

**[隔離して逆直列化する](README.ja.md#隔離して逆直列化する)** 対策では、別のプロセスで逆直列化し、プロセスのヒープを制限します。`toString()` によるヒープ使用量の増幅で `OutOfMemoryError` が起きても、アプリケーションのスレッドには及びません。

## 参考文献

1. *Java Object Serialization Specification*, section 6.4, *Grammar for the Stream Format*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
3. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, section 2.2: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
4. `java.util.concurrent.ConcurrentHashMap` source (OpenJDK), methods `writeObject` and `readObject`: <https://github.com/openjdk/jdk/blob/master/src/java.base/share/classes/java/util/concurrent/ConcurrentHashMap.java>
