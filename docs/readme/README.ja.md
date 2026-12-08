<!-- translated-from: README.md @ a6724307af56 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

[Mika](https://github.com/wangzan101/Mika) を基にした Android AI 自動化アシスタント。ゲーム操作の調整、Jev による判断、手動タッチの記録と自然言語による再生に対応します。

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

## 概要

チャット、端末操作、ブラウザー、記憶、ファイル、サンドボックスを継承し、ゲームごとの記録を追加しています。移動を維持しながらジャンプや攻撃が可能です。ランチャーは提供画像の主マーク、開始画面は全体画像を使用します。

Mika について、AI 通話、WeChat、能動機能、起動時の個人アシスタント、ライセンスの設定項目は非表示です。既存のコードと保存設定は保持します。上流のアプリ更新は無効で、新しい更新 URL は設定していません。

## はじめに

提供 APK をインストールするかソースからビルドします。ツール呼び出し対応の主モデルと[端末操作](../setup-guide.en.md)を設定し、更新後は helper または Shizuku の対応サービスを再起動します。ゲーム自動化でプロジェクト、ゲーム、画面方向を設定します。手動記録に Jev は不要です。

APK の最小 API は 29（Android 10）。端末操作には追加条件があり、継承ガイドは Android 12+、独立したバックグラウンド画面のフォーカスには Android 14+ を推奨します。サンドボックスは arm64 のみです。

## ゲーム操作と Jev

スティックの中心と半径、ボタンを実際の配置に合わせます。モデルの判断モードで自分の Jev 接続を設定します。`skill` は短い動作、`move` は方向保持、`adaptive` は観察と短動作、`realtime` は移動中の判断更新、`probe` は入力なしの観察です。最初にプローブを試し、回数と時間を限定して操作します。

System One は Bearer 認証と `state` を使用します。画像判断には構造化画像と複数質問に対応する接続が必要です。キーやゲートウェイは同梱しません。主モデルが `phone_game_profiles` と `phone_game_run` を使い、Jev は内部で判断します。独立した `jev` ツールではありません。毎フレームの応答は保証しません。[詳細](../dev/lxgameqa-realtime-control.md)。

## 記録して名前で再生

プロジェクトで仮想画面再生を許可し、一意の名前と開始状態を入力します。メイン画面のフローティング操作で手動タッチを記録して保存します。編集、削除、JSON 入出力に対応し、古い記録とプロジェクトの許可も引き続き使えます。

アシスタントの仮想画面で同じ開始状態と配置を準備し、名前で再生を依頼します。AI は実際の ID と `virtualScreenReplay` を確認して `phone_game_replay` を呼びます。チャットでは現在のタスクの仮想画面を使い、必要なら安全にゲームを開きます。先に同じタスクの `phone_launch_app` で開始状態を準備できます。設定からの再生は記録時の寸法と記録済み密度で専用画面を作ります。1本指で準備できるプレビューを表示し、各回の開始位置を確認します。ページを離れても継続し、完了後は画面を確認して閉じます。準備と結果確認は5分で終了します。配置検証、実際のイベント進捗とローカルレポートを追加しました。ユーザーの結果評価と入力送信は別々です。画像や Jev は不要です。通知または設定で停止できます。メイン画面で準備した場合は Home で背景に移してから再生します。他のタスクや利用者のゲームを奪いません。`phone_game_stop` 後の手動停止解除は設定で行います。

最大三点、記録は 120 秒・6000 イベント、再生は十回・合計 120 秒です。唯一の直結 Type-B 機器を helper が読める必要があります。`replay_complete` は入力送信のみ確認し、`gameplayVerified=false` です。[記録ガイド](../LXGAMEQA_RECORDING.md)。

## 保存テストと Poco

0.1.55 ではプロジェクト内にゲームテストを追加しました。記録から開始条件と独立した期待結果を持つケースを保存し、チャットからタスクの仮想画面で実行できます。変数、ノードタップ、条件待機、記録スキル、限定された Jev 選択を組み合わせます。繰り返しにはリセットと開始状態の検証が必要です。欠落、古い、曖昧、未紐付けの証拠は未検証となり、入力完了だけでは合格になりません。

Poco の読み取りは確認済みの Unity TCP と Cocos JS/Creator WebSocket に対応します。ゲーム側にパッケージ・画面・タスクを示す一意な識別ノードが必要です。これは Poco の標準属性ではなく接続契約です。プロジェクト知識、永続進捗、設定ハッシュ、独立検証、人手ラベル、比較指標、証拠付き ZIP 出力を備えます。中断した入力は自動再開しません。証拠には画像やノード文字が含まれ、選択した状態は設定済みの判断モデルに送られます。[テストと Poco のガイド](../LXGAMEQA_GAME_TESTING.md)を参照してください。

## ビルド

JDK 17、Android SDK Platform 36、Gradle Wrapper 8.11.1 と SDK パスを準備します。

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS は `./gradlew :app:assemblePerf`。perf はデバッグ不可で、ローカル debug/test 証明書を使います。上流の正式署名とは異なり、別マシンの署名で既存データを保持した上書きができるとは限りません。出力は app/build/outputs/apk/perf/。[ビルド説明](../LXGAMEQA_BUILD.md)。

## 検証と制限

0.1.52 APK の元コミットは `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`。選択した core JVM 165 件、Android JVM 42 件、リソース、署名、整列、整合性チェックは成功しました。全テストではありません。実機、エミュレーター、実際のゲームは未検証で、利用者が確認します。

Jev realtime/probe と adaptive は初回フレームを最大5秒まで再試行し、取得診断を報告します。実機では引き続き `frame_unavailable` になる場合があります。Jev は観察に依存しますが、仮想画面の記録再生は画像取得を必要としません。同じゲーム、Android ユーザーと正確な論理寸法が必要です。元の記録と仮想画面の自然回転は異なっていてもよく、再生中の回転や対象の変更は停止します。開始状態や乱数で結果は変わります。画像は設定した Jev に送信し、記録にキー、動画、画像は含みません。削除前にエクスポートできます。

## ドキュメント

[記録](../LXGAMEQA_RECORDING.md) · [連続判断](../dev/lxgameqa-realtime-control.md) · [短動作](../dev/lxgameqa-game-automation.md) · [ビルド](../LXGAMEQA_BUILD.md) · [配布記録](../LXGAMEQA_RELEASE_0.1.52.md) · [変更履歴](../../LXGAMEQA_CHANGES.md) · [構造](../dev/architecture.md)

モデルと内蔵知識の一覧は英語・簡体字 README を参照してください。継承した Mika 文書の設定項目は本版と異なる場合があります。

## 貢献

[本リポジトリ](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)に版、端末、Android、依頼、結果を報告し、添付から認証情報と個人情報を除いてください。技術契約を維持するか移行を設計し、テストと文書を更新します。生成一覧は `./gradlew updateReadme`、翻訳本文と指紋は同時に更新します。

## ライセンスと謝辞

wangzan101 の Mika コミット `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d`（0.1.49／50）を基にしたカスタム版です。画像はカスタム化のために提供されました。[Apache-2.0](../../LICENSE)、[NOTICE](../../NOTICE)、[第三者表記](../../licenses/THIRD_PARTY_NOTICES.md)を保持します。互換性のため `com.wangzan101.mika`、パッケージ、クラス、ツール、保存先、プロトコルキーを維持します。現在は 0.1.54／55。
