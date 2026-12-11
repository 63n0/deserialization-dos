# Deserialization DoS

[English](README.md)

> [!NOTE]
> **AI の利用について：** このリポジトリは AI を利用して作成しています。ドキュメント、コード、設定の多くは AI コーディングエージェントを使って書かれています。その前提でお読みいただき、誤りを見つけた場合は issue でお知らせください。

**逆直列化に起因するサービス拒否（DoS）** についての知識と、ペイロードの生成器 dsdos をまとめたリポジトリです。対象は、ネイティブの直列化機構や、オブジェクトグラフを復元する直列化ライブラリが、信頼できない入力を復元する過程で起きる CPU・メモリ・スタックの枯渇です。

想定読者は、エンドポイントが影響を受けることを示す必要がある**テスター**と、その原因と対処を理解する必要がある**開発者**です。

> [!IMPORTANT]
> **現状：** 初期段階です。最初の手法として [SerialDOS](docs/techniques/serialdos/README.ja.md) を、Java 向けに記述し、dsdos で生成できます。ラボはまだありません。

## 構成

- **[`docs/`](docs/README.ja.md)**：ドキュメントです。GitHub Pages で <https://63n0.github.io/Deserialization-DoS/ja/> に公開します。
  - `techniques/` が主軸です。手法（例：入れ子のハッシュコレクション）を処理系に依存しない形で一度だけ記述します。そのうえで、成立する処理系とシリアライザ、成立しない場合はその理由をあわせて記述します。
  - `runtimes/` には、処理系の知識（メモリの確保、ハッシュ化、再帰など）と、シリアライザの知識（コールバック、型の検証、複雑性の制限など）を置きます。
- **[`tools/`](tools/README.md)**：ペイロードの生成器 dsdos です。処理系ごとに、その処理系の言語で実装し、共通のコマンドラインを持つ Docker イメージとして提供します。できるのは、ペイロードの生成と、手元での逆直列化（`test`）だけです。ネットワークへの送信は一切行いません。
- **[`labs/`](labs/README.md)**：手法を再現するための、意図的に脆弱なアプリケーションです。実際のフレームワークやミドルウェアで構成し、Docker Compose で動かします。
- **[`examples/`](examples/README.md)**：ドキュメントに書いた測定や対策を再現する、小さなプログラムです。

ドキュメント・dsdos・ラボでは、手法と処理系の組ごとに共通の識別子 `<runtime>/<serializer>/<technique>` を使います（例：`java/jdk/serialdos`）。

## 扱う範囲

扱うもの：

- ネイティブの直列化機構。Java の `ObjectInputStream`、.NET の `BinaryFormatter`、Python の `pickle`、PHP の `unserialize`、Ruby の `Marshal` など
- オブジェクトグラフを復元するサードパーティ製ライブラリ。Kryo、Hessian、XStream、Jackson のポリモーフィック型、SnakeYAML など。各ライブラリに固有の挙動も扱います

扱わないもの：

- データだけを扱う形式（原則）
- ReDoS、XXE、XML パーサー全般の問題
- リモートコード実行のガジェットチェーン
- 既知の脆弱性（CVE）のカタログ

Java から着手し、他の処理系を順次追加します。

## クイックスタート

dsdos で、処理系の手法の一覧、手法の説明、ペイロードの生成、ローカルでのテストを行えます。

```bash
./dsdos java list
./dsdos java generate java/jdk/serialdos --param depth=100 --out serialdos.bin
./dsdos java test java/jdk/serialdos --param depth=26 --timeout 30 --memory 512m
```

ラッパーの実行には Docker が必要です。各イメージは、ラッパーを使わずに単体でも利用できます。コマンドラインは [`tools/README.md`](tools/README.md)、すべての実装が従う仕様は [`tools/SPEC.md`](tools/SPEC.md) を参照してください。

## 責任ある利用

ペイロードとラボは、自身が所有するシステムか、テストの許可を明示的に得たシステムに対してだけ使ってください。ラボは意図的に脆弱に作られているため、手元の環境でのみ動かしてください。

## AI エージェントとの共同作業

このリポジトリで作業する AI コーディングエージェント（と人間）向けの規約は [`AGENTS.md`](AGENTS.md) にあります。

## ライセンス

- コード（dsdos を含む）・ラボ・設定：[MIT](LICENSE)
- `docs/` 以下のドキュメント：[CC BY 4.0](docs/LICENSE)
