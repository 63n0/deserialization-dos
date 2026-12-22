---
title: Java の jdk における Turtles all the way down
linkTitle: jdk
source-commit: b420bdabcadf
---

識別子：`java/jdk/turtles`

Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で Turtles all the way down を実現する方法を説明します。ノードのクラス、循環参照を含むグラフの組み立て方、増幅、エラーハンドリングは処理系だけで決まります。[Java における Turtles all the way down](README.ja.md) を参照してください。

## 実現方法

`jdk` でのペイロードは、[Java における Turtles all the way down](README.ja.md#循環の組み立て) の循環参照を含むグラフを、ハッシュに基づくコレクションの下に置いたものです。グラフは `java.io.ObjectOutputStream` で書き出します。標準ライブラリ以外のクラスは要りません。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：コレクションの要素は、読み込み途中のコレクション自身を後方参照で指せる
- **child-recursive なメソッド**：[ノードのクラス](README.ja.md#ノード)の `hashCode()` や `toString()`
- **トランポリン**：読み込んだオブジェクトの `hashCode()` や `toString()` を呼ぶ `readObject` メソッド。[トランポリン](#トランポリン)を参照

ストリームの文法では、`ObjectInputStream` はオブジェクトの要素やフィールドを読む前に、オブジェクトへハンドルを割り当てます[[1]](#参考文献)。したがって、要素は読み込み途中のコレクションを後方参照で指せます。

### トランポリン

トランポリンのクラスは [jdk における SerialDOS](../../serialdos/java/jdk.ja.md#トランポリン) と共通です。`HashSet`、`HashMap`、`ConcurrentHashMap` などの `readObject` メソッドは、トランポリンになり得ます。ハッシュに基づく Set や Map をフィールドに持つクラスも、トランポリンになり得ます。これらのクラスは、要素 (又はキー) をハッシュテーブルに入れるので、要素の `hashCode()` を呼びます。

ノードの `toString()` には、直接ではなく等価性のテストを通じて達することもできます。例えば、比較するクラスが、`ArrayDeque` のノードを渡して `XString.equals` を呼びます。`XString.equals` はノードの `toString()` を呼びます[[3]](#参考文献) ([Java の jdk における Pufferfish](../../pufferfish/java/jdk.ja.md#トランポリン)を参照)。

トランポリンは、通常、循環経路の外に置きます ([循環](../README.ja.md#循環)を参照)。

### ペイロードの書き出し

[Java における Turtles all the way down](README.ja.md#循環の組み立て) のグラフは、次のコードで書き出します。

```java
ObjectOutputStream out = new ObjectOutputStream(stream);
out.writeObject(root);
```

自分自身を参照するコレクションは1回だけ書き出され、コレクションの要素は、コレクション自身への後方参照になります。例えば、`HashSet` の下に自分自身を参照する `ArrayList` を置いたストリームは 112 B です。

増幅を使うペイロード ([増幅](README.ja.md#増幅)を参照) で、循環経路上の最初のコレクションは、経路上の次のコレクション (コレクションが1つなら自分自身) への参照より前に、増幅対象の部分グラフを参照します。[dsdos](../../../../tools/java/README.md) では、増幅対象の部分グラフは同じ `Integer` への多数の参照からなる List です。`Integer` は1回だけ書き出され、2回目から後方参照になるので、ストリームは要素1つ当たり 5 B 増えます。[dsdos](../../../../tools/java/README.md) のトランポリンは、要素のハッシュ値を求めるハッシュに基づくコレクションです。したがって、ペイロードで増幅できるのは `hashCode()` の処理量です。

## 再現

[dsdos](../../../../tools/java/README.md) はペイロードを生成し、子プロセスで試します。次のコマンドの1行目は、ノードが1つの循環だけのペイロードを生成します。2行目以降は順に、ノードが1つの循環だけのペイロード、論文のペイロード、別のノードとトランポリン、循環経路上のノードが 100 個のペイロード、増幅を使うペイロードを試します。

```bash
./dsdos java generate java/jdk/turtles --out turtles.bin
./dsdos java test java/jdk/turtles
./dsdos java test java/jdk/turtles --param trampoline=hashmap
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
./dsdos java test java/jdk/turtles --param depth=100
./dsdos java test java/jdk/turtles --param count=100000
```

[dsdos](../../../../tools/java/README.md) のパラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkturtles) で説明しています。`node` と `trampoline` ではクラスを選びます。`depth` は循環経路上のノード数、`count` は増幅対象の部分グラフにする List の要素数です ([ペイロードの書き出し](#ペイロードの書き出し)を参照)。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) は、ノードが1つの循環だけのペイロードを逆直列化します。`readObject` は、try–catch やスレッドプールなど、アプリケーションが一般的に使う方法で呼びます。

## 影響

検証では、循環だけのペイロードの `readObject` は 51 ms 以内に `StackOverflowError` を投げました。サービス拒否に至るかどうかは、アプリケーションのエラーハンドリングで決まります ([スタック上限によるエラーを捕捉する](README.ja.md#スタック上限によるエラーを捕捉する)を参照)。増幅を使うペイロードでは、エラーまでの時間が List の要素数にほぼ比例して延びます。要素数 100 万の List では 13.6 s でした。

### 観測結果

結果は全て、メモリを 2 GiB に制限したコンテナで計測しました。ヒープの上限は 512 MiB で、スタックの大きさは既定のままです。時間は `readObject` の呼び出しの前後で測ったもので、JVM の起動を含まず、エラーの生成を含みます。

循環だけのペイロードは、検証した全てのバージョンで `StackOverflowError` で終わり、14～51 ms 掛かりました。検証したバージョンは Java 8u514、11.0.33、17.0.21、21.0.13、25.0.5 (Temurin) です。

増幅を使うペイロードの結果です。OpenJDK 21.0.13 (Temurin) で、`HashSet` のトランポリンの下に、自分自身を参照する `ArrayList` を置きました。

| List の要素数 | ペイロード (B) | 結果 | 時間 (ms) |
|---:|---:|---|---:|
| 0 | 112 | `StackOverflowError` | 24 |
| 1,000 | 5,201 | `StackOverflowError` | 44～45 |
| 10,000 | 50,201 | `StackOverflowError` | 134～139 |
| 100,000 | 500,201 | `StackOverflowError` | 980～982 |
| 1,000,000 | 5,000,201 | `StackOverflowError` | 13,638～13,675 |

List のハッシュ計算が時間の大半を占めるようになると、時間は List の要素数に比例して延びました。この検証の環境で、要素数 100 万の List のハッシュ値を1回求める時間は約 0.9 ms でした。逆直列化の時間は、List のハッシュ値を1回求める時間の約 15,000 倍になりました。SerialDOS のグラフを増幅対象の部分グラフにした場合、約 1 KB (870～1,003 B) のペイロードで `StackOverflowError` まで 4.7～16.8 s 掛かりました。循環のない同じグラフは 41～88 ms で終わりました ([jdk における SerialDOS](../../serialdos/java/jdk.ja.md#観測結果) を参照)。

## 対策

この節では、手法の対策のうち、シリアライザ `jdk` に関わるものを詳しく述べます。

[信頼できないデータを逆直列化しない](../README.ja.md#信頼できないデータを逆直列化しない)ことのほかに、`jdk` で使える対策は以下のとおりです。

| 手法の対策 | 対策する箇所 | `jdk` での扱い |
|---|---|---|
| クラスを制限する | シリアライザ | トランポリンのクラスとノードのクラスのいずれか又は両方を全て拒否する |
| グラフの大きさを制限する | シリアライザ | 循環だけのペイロードには現実的でない。増幅には一定の効果がある |
| 再構築中のオブジェクトへの参照を拒否する | シリアライザ | 使えない |
| child-recursive なメソッドを循環から守る | アプリケーションのクラス | アプリケーション独自のクラスにだけ使える |
| 同一性で比較するハッシュテーブルを使う | アプリケーションのクラス | アプリケーション独自のクラスにだけ使える |
| スタック上限によるエラーを捕捉する | アプリケーション | 循環だけのペイロードによるスレッドの終了を防ぐ。増幅には効かない |
| 時間を制限する | 処理系 | 増幅による負荷を抑える。別のプロセスで制限する必要がある |
| 隔離して逆直列化する | 処理系 | ヒープ枯渇の影響をアプリケーションから切り離す |

### クラスを制限する

`ObjectInputFilter` が、トランポリンのクラスとノードのクラスのいずれか又は両方を全て拒否するとします。この場合、逆直列化は child-recursive なメソッドを呼ぶ前に例外で失敗します ([jdk における SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) も参照)。SerialDOS と Turtles all the way down では、child-recursive なメソッドの条件が異なります。SerialDOS のノードだけを拒否するように選んだフィルタが、Turtles all the way down のノードも拒否するとは限りません。`HashSet` などの一部のクラスは、ノードとトランポリンを兼ねます。したがって、`HashSet` を受け付けるフィルタは、ほかのクラスを全て拒否しても、`HashSet` だけでできたペイロードを拒否できません。

### グラフの大きさを制限する

論文のペイロードと同じ形の、`HashSet` の下に自分自身を参照する `ArrayList` を置いたペイロードは、フィルタの数える深さが3です。したがって、`maxdepth` が3以上のフィルタは、循環だけのペイロードを拒否しません。`maxdepth=2` でも、全ての循環だけのペイロードを拒否できるわけではありません。Java 21 で検証したところ、自分自身への後方参照を2回並べた `HashSet` のストリームは、深さが2でした。このストリームは、`maxdepth=2` の下で `StackOverflowError` になりました ([`examples/java/filter-depth`](../../../../examples/java/filter-depth/README.md)を参照)。全てのペイロードを拒否したのは、要素を持つコレクションを全て拒否する `maxdepth=1` だけでした。厳しい `maxdepth` は、入れ子構造を持つ通常のデータも拒否します。

増幅を使うペイロードの場合、参照数と配列の制限は一定の効果があります。[ペイロードの書き出し](#ペイロードの書き出し)で述べた、要素数の多い List は、`maxrefs` と `maxarray` で拒否できます。各要素が参照として数えられ、`ArrayList` の `readObject` は配列の長さをフィルタに検査させるからです。SerialDOS のグラフを増幅対象の部分グラフにしたペイロードは、参照数と配列の制限の下に収まります。ただし、グラフの深さを厳しく制限すれば拒否できることがあります ([jdk における SerialDOS](../../serialdos/java/jdk.ja.md#グラフの大きさを制限する) を参照)。循環だけのペイロードの `StackOverflowError` を捕捉できる場合、制限は増幅を使うペイロードだけを拒否すれば足ります。この場合、循環だけのペイロードまで拒否する制限より大きな値にできますが、値は依然として小さくなります。jdk における SerialDOS の測定でコストを 1 s 未満に抑えたのは、`maxdepth=10;maxrefs=100` だけでした。

### jdk では使えない対策

手法の対策のうち1つは、`jdk` では適用できません。

**[再構築中のオブジェクトへの参照を拒否する](../README.ja.md#再構築中のオブジェクトへの参照を拒否する)** ことは、フィルタではできません。`ObjectInputStream` は、再構築中のオブジェクトへの後方参照も含め、後方参照を必ず解決します。`ObjectInputStream` は、後方参照ごとにクラスなしでフィルタを呼びます[[2]](#参考文献) ([jdk における SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) を参照)。フィルタには、元のノードに戻る後方参照と、完成したオブジェクト又はクラス記述子への後方参照を区別できません。

### 処理系による対策

手法の対策のうち5つは、`jdk` ではなく処理系又はアプリケーションのクラスに関わるので、[Java における Turtles all the way down](README.ja.md#対策) で検討します。

**[child-recursive なメソッドを循環から守る](README.ja.md#child-recursive-なメソッドを循環から守る)** と、アプリケーション独自のクラスはノードとして利用できなくなります。ただし、標準ライブラリのコレクションは依然としてノードとして利用できるので、[クラスを制限する](#クラスを制限する)方法で拒否する必要があります。

**[同一性で比較するハッシュテーブルを使う](README.ja.md#同一性で比較するハッシュテーブルを使う)** と、アプリケーション独自のクラスのうち、フィールドに `IdentityHashMap` を使うものはトランポリンにならなくなります。ただし、`HashSet` や `HashMap` などの標準のコレクションはトランポリンのままなので、[クラスを制限する](#クラスを制限する)対策が依然として必要です。

**[スタック上限によるエラーを捕捉する](README.ja.md#スタック上限によるエラーを捕捉する)** 対策では、`readObject` の呼び出し箇所で `StackOverflowError` を捕捉します。循環だけのペイロードの場合、スレッドを終了させずに逆直列化の失敗として処理できます。増幅を使うペイロードの場合、処理の大半がエラーより前に行われるので、捕捉してもエラーの発生前に生じる負荷は抑えられません。

**[時間を制限する](README.ja.md#時間を制限する)** 対策では、増幅を使うペイロードを、エラーを待たずに打ち切ります。循環だけのペイロードでは、検証で `readObject` が 51 ms 以内に `StackOverflowError` を投げました。したがって、循環だけのペイロードに時間の制限は要りません。

**[隔離して逆直列化する](README.ja.md#隔離して逆直列化する)** 対策では、別のプロセスで逆直列化し、プロセスのヒープの容量を制限します。`toString()` によるヒープ使用量の増幅で `OutOfMemoryError` が起きても、アプリケーションのプロセスには及びません。

## 参考文献

1. *Java Object Serialization Specification*, section 6.4, *Grammar for the Stream Format*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
3. `com.sun.org.apache.xpath.internal.objects.XString` source (OpenJDK): <https://github.com/openjdk/jdk/blob/master/src/java.xml/share/classes/com/sun/org/apache/xpath/internal/objects/XString.java>
