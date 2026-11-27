<!-- translated-from: README.md @ 1255f4722ae2 -->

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

プロジェクトでメイン画面再生を許可し、一意の名前と開始状態を記入します。ゲームの開始位置を自分で準備し、記録開始後の準備時間を待って操作し、停止して保存します。再起動後も残り、名前・開始状態の編集、削除、JSON 入出力が可能です。

同じ開始位置と配置に戻して「このプロジェクトの『開始から終了』を一回再生」と依頼します。AI は実際の ID を取得して `phone_game_replay` を呼びます。画像や Jev は不要で、カウントダウンと停止ボタンを表示します。`phone_game_stop` 後の手動停止解除は設定で行います。

最大三点、記録は 120 秒・6000 イベント、再生は十回・合計 120 秒。唯一の直結 Type-B タッチ機器を helper が読める必要があります。`replay_complete` は入力送信の確認であり、`gameplayVerified=false` です。[記録ガイド](../LXGAMEQA_RECORDING.md)。

## ビルド

JDK 17、Android SDK Platform 36、Gradle Wrapper 8.11.1 と SDK パスを準備します。

```powershell
.\gradlew.bat :app:assemblePerf --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS は `./gradlew :app:assemblePerf`。perf はデバッグ不可で、ローカル debug/test 証明書を使います。上流の正式署名とは異なり、別マシンの署名で既存データを保持した上書きができるとは限りません。出力は app/build/outputs/apk/perf/。[ビルド説明](../LXGAMEQA_BUILD.md)。

## 検証と制限

0.1.52 APK の元コミットは `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`。選択した core JVM 165 件、Android JVM 42 件、リソース、署名、整列、整合性チェックは成功しました。全テストではありません。実機、エミュレーター、実際のゲームは未検証で、利用者が確認します。

仮想画面の `frame_unavailable` は未解決です。Jev はその経路を使い、メイン画面再生は別経路です。同じゲーム、Android ユーザー、寸法、回転が必要です。ランダム障害や開始位置で結果が変わり、汎用ゲーム解法はありません。観察画像は設定した Jev 接続に送信します。記録にキー、動画、画像は含まず、削除前にエクスポートできます。

## ドキュメント

[記録](../LXGAMEQA_RECORDING.md) · [連続判断](../dev/lxgameqa-realtime-control.md) · [短動作](../dev/lxgameqa-game-automation.md) · [ビルド](../LXGAMEQA_BUILD.md) · [配布記録](../LXGAMEQA_RELEASE_0.1.52.md) · [変更履歴](../../LXGAMEQA_CHANGES.md) · [構造](../dev/architecture.md)

モデルと内蔵知識の一覧は英語・簡体字 README を参照してください。継承した Mika 文書の設定項目は本版と異なる場合があります。

## 貢献

[本リポジトリ](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)に版、端末、Android、依頼、結果を報告し、添付から認証情報と個人情報を除いてください。技術契約を維持するか移行を設計し、テストと文書を更新します。生成一覧は `./gradlew updateReadme`、翻訳本文と指紋は同時に更新します。

## ライセンスと謝辞

wangzan101 の Mika コミット `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d`（0.1.49／50）を基にしたカスタム版です。画像はカスタム化のために提供されました。[Apache-2.0](../../LICENSE)、[NOTICE](../../NOTICE)、[第三者表記](../../licenses/THIRD_PARTY_NOTICES.md)を保持します。互換性のため `com.wangzan101.mika`、パッケージ、クラス、ツール、保存先、プロトコルキーを維持します。現在は 0.1.52／53。
