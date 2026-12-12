---
title: Java の jdk における Turtles all the way down
linkTitle: jdk
source-commit: cac1af78f4fd
---

識別子：`java/jdk/turtles`

このページでは、Java に組み込まれたシリアライザ `jdk` (`java.io.ObjectInputStream`) で Turtles all the way down を実現します。ノードのクラス、参照の循環の組み立て方、増幅、`StackOverflowError` の扱いは処理系だけで決まります。[Java における Turtles all the way down](README.ja.md) で説明しています。

## 実現方法

`jdk` でのペイロードは、[Java における Turtles all the way down](README.ja.md#循環の組み立て) の参照の循環です。ハッシュに基づくコレクションの下に循環を置き、`java.io.ObjectOutputStream` で書き出します。クラスパスのほかのクラスは要りません。

[要件](../README.ja.md#要件)は次のように満たされます。

- **循環**：ストリームの文法は、オブジェクトの要素やフィールドを読む前に、オブジェクトへハンドルを割り当てる[[1]](#参考文献)。したがって、コレクションの要素は、コレクションの最後の要素が読まれる前からコレクション自身を指せる
- **child-recursive なメソッド**：[ノードのクラス](README.ja.md#ノード)の `hashCode()`
- **トランポリン**：ハッシュに基づくコレクションの `readObject` メソッド。全ての要素 (又はキー) をハッシュテーブルに入れるので、要素の `hashCode()` を呼ぶ

### トランポリン

トランポリンは [jdk における SerialDOS](../../serialdos/java/jdk.ja.md#トランポリン) と同じです。`java.util` のハッシュに基づく Set と Map の `readObject` メソッドと、ハッシュに基づく Set や Map をフィールドに持つクラスがトランポリンになります。例えば `HashSet`、`HashMap`、`ConcurrentHashMap` です。dsdos はノードとトランポリンのクラスを選べます ([dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkturtles))。Java 21 で試したところ、dsdos が選べる 36 通りの組み合わせの全てが `StackOverflowError` で終わりました。

トランポリンは、参照の循環の外側に置く必要があります。`ObjectInputStream` は参照を深さ優先で復元し、循環上の各コレクションを、完全に読み終えてから上のコレクションに渡します。したがって、循環上の各コレクションは、循環を閉じる参照を読む前に次のコレクションのハッシュ値を求め、ハッシュ計算は終わります。トランポリンは、循環を閉じる参照を読んだ後で、最後に最初のコレクションのハッシュ値を求めます。Java 21 で試したところ、次の2つのペイロードはエラーなく逆直列化されました。1つは `HashSet` を参照する `ArrayList` を参照する `HashSet`、もう1つは自分自身を参照する `HashSet` です。どちらもトランポリン自身が循環上にあり、トランポリンが要素のハッシュ値を求める時点で、トランポリンはまだ空です。

### ペイロードの書き出し

[Java における Turtles all the way down](README.ja.md#循環の組み立て) のグラフは、`new ObjectOutputStream(out).writeObject(root)` で書き出します。自分自身を参照するコレクションは1回だけ書き出され、コレクションの要素は自身への後方参照になります。`HashSet` の下の `ArrayList` ではストリームは 112 バイト、`HashSet` の下の `HashSet` では 79 バイトです。Dietrich らの論文のペイロードは `HashMap` のキーにした `ArrayList` で[[3]](#参考文献)、同じ `ArrayList` の循環で 144 バイトです。

[増幅](README.ja.md#増幅)では、循環上の最初のコレクションが、次のコレクションより前に、同じ `Integer` への多数の参照からなる List を受け取ります。`Integer` は1回だけ書き出され、2回目からは後方参照になるので、要素1つでストリームは 5 バイト増えます。[トランポリン](#トランポリン)は要素のハッシュ値を求めるので、ペイロードが増幅するのは `hashCode()` です。`toString()` を呼ぶトランポリンはありません。

## 再現

dsdos はペイロードを生成し、子プロセスで試します。次のコマンドは、最小のペイロードの生成と、最小のペイロード、論文のペイロード、ほかのクラス、長い循環、増幅を試験します。

```bash
./dsdos java generate java/jdk/turtles --out turtles.bin
./dsdos java test java/jdk/turtles
./dsdos java test java/jdk/turtles --param trampoline=hashmap
./dsdos java test java/jdk/turtles --param node=linkedlist --param trampoline=hashtable
./dsdos java test java/jdk/turtles --param depth=100
./dsdos java test java/jdk/turtles --param count=100000
```

dsdos のパラメータは [dsdos for Java](../../../../tools/java/README.md#parameters-of-javajdkturtles) で説明しています。`node` と `trampoline` は[実現方法](#実現方法)で述べたクラスを選びます。`depth` は循環上のコレクションの数、`count` は[増幅](#ペイロードの書き出し)のために循環の前に置く List の要素数です。[`examples/java/stack-overflow-handling`](../../../../examples/java/stack-overflow-handling/README.md) は、アプリケーションがよく使う方法で `readObject` を呼び、同じペイロードを逆直列化します。

## 影響

重い要素がなければ、`readObject` は数ミリ秒のうちに `StackOverflowError` を投げます。循環を長くしても時間とメモリは増えず、結果はアプリケーションのエラーの扱いで決まります ([スタック上限でのエラーを扱う](README.ja.md#スタック上限でのエラーを扱う)を参照)。重い要素があると、時間は List の要素数と再帰の深さの積に比例して延び、エラーは数秒後に起きます。

### 観測結果

結果は全て、ラッパの既定の設定で `test` を実行したものです。コンテナは2 CPU (Intel Xeon) とメモリ 2 GiB に制限し、ヒープの上限は 512 MiB、スタックの大きさは既定のままです。逆直列化するプロセスの常駐メモリのピークは 45 MiB 未満でした。時間は JVM の起動を含まない `readObject` の前後で測ったもので、エラーの生成を含みます。参照数は、直列化のフィルタが `maxrefs` のために数える値です。

OpenJDK 21.0.13 (Temurin) で、`HashSet` のトランポリンの下に `ArrayList` 又は `HashSet` の循環を置いた結果です。

| ノード | 深さ | ペイロード (バイト) | 参照数 | 結果 | 時間 (ms) |
|---|---:|---:|---:|---|---:|
| `ArrayList` | 1 | 112 | 5 | `StackOverflowError` | 23～32 |
| `ArrayList` | 10 | 265 | 14 | `StackOverflowError` | 24 |
| `ArrayList` | 100 | 1,795 | 104 | `StackOverflowError` | 27 |
| `HashSet` | 1 | 79 | 4 | `StackOverflowError` | 31 |

ほかの版でも、深さ 1 と 100 の `ArrayList` と `HashSet` の循環で同じ結果になり、14～51 ms 掛かりました。試した版は Java 8u514、11.0.33、17.0.21、25.0.5 です。Java 21 でノードとトランポリンのクラスの 36 通りの組み合わせを試したところ、時間は 23～41 ms でした。ペイロードが最も大きいのは `ConcurrentHashMap` のトランポリンで、1,054～1,172 バイトでした。`ConcurrentHashMap` の直列化形式は、互換性のためにセグメントとロックを持ちます。

重い要素がある場合の結果です。OpenJDK 21.0.13 (Temurin) で、`HashSet` のトランポリンの下に深さ 1 の `ArrayList` の循環を置きました。

| List の要素数 | ペイロード (バイト) | 結果 | 時間 (ms) |
|---:|---:|---|---:|
| 0 | 112 | `StackOverflowError` | 24 |
| 1,000 | 5,201 | `StackOverflowError` | 44～45 |
| 10,000 | 50,201 | `StackOverflowError` | 134～139 |
| 100,000 | 500,201 | `StackOverflowError` | 980～982 |
| 1,000,000 | 5,000,201 | `StackOverflowError` | 13,638～13,675 |

List が時間の大半を占めるようになると、時間は List の要素数に比例して延びました。同じ処理系で、要素数 100 万の List を1回ハッシュ計算する時間は約 0.9 ms だったので、自分自身への参照は List のハッシュ計算の時間を約 15,000 倍にしました。

## 対策

`jdk` では、信頼できないデータを逆直列化しなければ Turtles all the way down は止まり、クラスの許可リストもノード又はトランポリンを受け付けなければ止めます。深さの制限で止めるには、普通の入れ子のデータも拒否する値にする必要があります。フィルタは参照の循環を拒否できません。参照数と配列の制限は要素数の多い List による増幅を抑えますが、SerialDOS のグラフによる増幅は抑えません。`StackOverflowError` の捕捉は、どちらの増幅も抑えません。処理系に関わる対策、特に `StackOverflowError` の扱いは、[Java における Turtles all the way down](README.ja.md#対策) で検討します。

### 信頼できないデータを逆直列化しない

[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#信頼できないデータを逆直列化しない) と同じく、信頼できない入力に `ObjectInputStream` を使わないことは、ペイロードの形に左右されない唯一の対策です。

### クラスを制限する

[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#クラスを制限する) と同じく、`ObjectInputFilter` の許可リストでペイロードを止められるのは、ノードとトランポリンの組み合わせを1つも受け付けない場合だけです。SerialDOS を通す許可リストは、Turtles all the way down のペイロードも通します。1つのクラスがノードとトランポリンを兼ねることもあります。Java 21 で、自分自身を参照する `HashSet` を `HashSet` のルートの下に置いて試しました。許可リスト `java.util.HashSet;java.util.Map$Entry;!*` はペイロードを通し、逆直列化は `StackOverflowError` で終わりました。

### グラフの大きさを制限する

`maxrefs` ではペイロードは止まらず、`maxdepth` で止まるのは 2 のときだけです。フィルタは循環を閉じる参照を、参照を保持するコレクションの1段下に数えます。したがって、最小のペイロードは入れ子が3段で、参照は4つです。Java 21 で試したところ、`maxdepth=3;maxrefs=5` は深さ 1 のペイロードを通し、`maxrefs=4` は `HashSet` のノードのペイロードを通しました。`maxdepth=2` は `java/jdk/turtles` の全てのペイロードを拒否しました。ただし、ルートの中のコレクションがほかのコレクションを参照するストリームも、全て拒否します。例えば、値が数値の List である Map も拒否されます。

循環上のコレクションが多いほど入れ子は深くなり、$k$ 個のコレクションによる循環の入れ子は深さ $k + 2$ に達します。攻撃者にはコレクション1つで足りるので、深さの制限の下に収まる短い循環を、深さの制限では止められません。最小のペイロードは 79 バイトと 112 バイトなので、ストリームの大きさの制限でも止まりません。

要素数の多い List による[増幅](#ペイロードの書き出し)は、`maxrefs` と `maxarray` で抑えられます。各要素が参照であり、`ArrayList` は配列の長さをフィルタで検査するからです。Java 21 で要素数 10,000 の List を試しました。

- `maxrefs=1000` と `maxarray=1000` は、どちらも 30 ms 以内にペイロードを拒否した
- `maxrefs=100000` はペイロードを通し、逆直列化は 138 ms 後に `StackOverflowError` で終わった

重い要素が SerialDOS のグラフなら、ペイロードは参照数と配列の制限の下に収まります。[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#グラフの大きさを制限する) が自分自身を参照するコレクションについて示しています。

### jdk では使えない対策

手法の対策のうち1つは、`jdk` では適用できません。

**[循環を拒否する](../README.ja.md#循環を拒否する)** ことは、フィルタではできません。`ObjectInputStream` は、再構築中のオブジェクトへの後方参照も含め、後方参照を必ず解決します。フィルタはクラスなしで呼ばれることがあり[[2]](#参考文献)、[jdk における SerialDOS](../../serialdos/java/jdk.ja.md#jdk-では使えない対策) のとおり、`ObjectInputStream` は後方参照ごとにクラスなしでフィルタを呼びます。フィルタには、循環を閉じる後方参照と、完成したオブジェクト又はクラス記述子への後方参照を区別できません。

### 処理系による対策

手法の対策のうち4つは、`jdk` ではなく処理系又はアプリケーションのクラスに関わるので、[Java における Turtles all the way down](README.ja.md#対策) で検討します。

**[child-recursive なメソッドを循環から守る](README.ja.md#child-recursive-なメソッドを循環から守る)** と、アプリケーション独自のクラスはノードにならなくなります。標準のコレクションには適用できないので、印で守れるのは、フィルタが標準のコレクションも拒否する場合だけです。

**[同一性で比較するハッシュテーブルを使う](README.ja.md#同一性で比較するハッシュテーブルを使う)** と、`IdentityHashMap` を使ったアプリケーション独自のフィールドはトランポリンにならなくなります。ただし、`java.util` のハッシュに基づくコレクションは変わりません。

**[スタック上限でのエラーを扱う](README.ja.md#スタック上限でのエラーを扱う)** 対策では、`readObject` の周りで `StackOverflowError` を捕捉し、重い要素のないペイロードを、スレッドを終わらせない拒否された入力にします。重い要素があるペイロードの処理はエラーより前にあるので、捕捉では抑えられません。

**[時間を制限する](README.ja.md#時間を制限する)** 対策では、別のプロセスで重い要素があるペイロードを抑えます。重い要素がなければ、逆直列化は数ミリ秒で終わります。

## 参考文献

1. *Java Object Serialization Specification*, section 6.4, *Grammar for the Stream Format*: <https://docs.oracle.com/en/java/javase/21/docs/specs/serialization/protocol.html>
2. `java.io.ObjectInputFilter` (Java SE API): <https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/io/ObjectInputFilter.html>
3. Jens Dietrich et al., *Evil Pickles: DoS Attacks Based on Object-Graph Engineering*, ECOOP 2017, section 2.2: <https://doi.org/10.4230/LIPIcs.ECOOP.2017.10>
