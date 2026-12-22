# Deserialization DoS

[English](README.md)

> [!NOTE]
> **AI の利用について：** このリポジトリは AI を利用して作成しています。ドキュメント、コード、設定の多くは AI コーディングエージェントを使って作成しています。その前提でお読みいただき、誤りを見つけた場合は issue でお知らせください。

**逆直列化に起因するサービス拒否 (DoS)** についての知識と、ペイロードの生成器 dsdos をまとめたリポジトリです。対象は、ネイティブの直列化機構や、オブジェクトグラフを復元する直列化ライブラリが、信頼できない入力からオブジェクトを再構築する過程で起きる CPU・メモリ・スタックの枯渇です。

想定読者は、エンドポイントが影響を受けることを示す必要がある**テスタ**と、その原因と対処を理解する必要がある**開発者**です。

> [!IMPORTANT]
> **現状：** 初期段階です。最初の手法として [SerialDOS](docs/techniques/serialdos/README.ja.md) を Java 向けに記述しており、dsdos でそのペイロードを生成できます。ラボはまだありません。

## 構成

- **[`docs/`](docs/README.ja.md)**：ドキュメント。GitHub Pages で <https://63n0.github.io/deserialization-dos/ja/> に公開する
  - `techniques/` が主軸である。手法 (例：入れ子になったハッシュベースのコレクション) を処理系に依存しない形で一度だけ記述し、成立する処理系とシリアライザ、成立しない場合はその理由も併せて記述する
  - `runtimes/` には、処理系の知識 (メモリ割り当て、ハッシュ、再帰など) と、シリアライザの知識 (逆直列化で実行されるメソッド、型の検証、複雑さの制限など) を置く
- **[`tools/`](tools/README.md)**：ペイロードの生成器 dsdos。処理系ごとに、その処理系の言語で実装し、共通のコマンドラインを持つ Docker イメージとして提供する。できるのはペイロードの生成と手元での逆直列化 (`test`) だけで、ネットワークへの送信は一切行わない
- **[`labs/`](labs/README.md)**：手法を再現するための、意図的に脆弱なアプリケーション。実際のフレームワークやミドルウェアで構成し、Docker Compose で動かす
- **[`examples/`](examples/README.md)**：ドキュメントに記載した測定や対策を再現する、小さなプログラム

処理系・シリアライザ・手法の組は、共通の識別子 `<runtime>/<serializer>/<technique>` で表します (例：`java/jdk/serialdos`)。ドキュメント・dsdos・ラボで同じ識別子を使います。

## 扱う範囲

扱うもの：

- ネイティブの直列化機構。Java の `ObjectInputStream`、.NET の `BinaryFormatter`、Python の `pickle`、PHP の `unserialize`、Ruby の `Marshal` など
- オブジェクトグラフを復元するサードパーティ製ライブラリ。Kryo、Hessian、XStream、Jackson のポリモーフィック型、SnakeYAML など。各ライブラリに固有の挙動も扱う

扱わないもの：

- データだけを扱う形式 (原則)
- 正規表現によるサービス拒否 (ReDoS)、XML 外部実体 (XXE) 攻撃、XML パーサ全般の問題
- リモートコード実行のガジェットチェーン
- 既知の脆弱性 (CVE) のカタログ

Java から着手し、ほかの処理系を順次追加します。

## クイックスタート

dsdos で、処理系の手法の一覧、手法の説明、ペイロードの生成、ローカルでのテストを行えます。

```bash
./dsdos java list
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26 --timeout 30 --memory 512m
```

ラッパーの実行には Docker が必要です。各イメージは、ラッパーを使わずに単体でも利用できます。コマンドラインは [`tools/README.md`](tools/README.md)、全ての実装が従う仕様は [`tools/SPEC.md`](tools/SPEC.md) を参照してください。

## 責任ある利用

ペイロードとラボは、自身が所有するシステムか、テストの許可を明示的に得たシステムに対してだけ使ってください。ラボは意図的に脆弱に作られているため、手元の環境でのみ動かしてください。

## AI エージェントとの共同作業

このリポジトリで作業する AI コーディングエージェント (と人間) 向けの規約は [`AGENTS.md`](AGENTS.md) にあります。

## ライセンス

- コード (dsdos を含む) ・ラボ・設定：[MIT](LICENSE)
- `docs/` 以下のドキュメント：[CC BY 4.0](docs/LICENSE)
