<!-- translated-from: README.md @ 2edbe665d104 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

Mika を基にした Android ゲームテスト支援アプリ。自然言語のタスク、手動操作の記録、仮想画面での再生に対応します。

[Mika](https://github.com/wangzan101/Mika) · [APK 0.1.58](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58) · [English](../../README.md) · [简体中文](README.zh-CN.md)

## 機能

永続的な記憶、プロジェクト別の記録、パラメーター付きテスト、教えた視覚ルールのローカル再利用、連続的な移動とボタン操作に対応。Jev 判断と Poco 観察は任意です。チャット、端末操作、ブラウザー、ファイル、サンドボックスを維持します。LxGameQA のブランドを使用し、一部設定を非表示にしています。Mika の自動更新は無効で、手動更新です。

## はじめに

リリースから universal APK を取得し、自分の主モデル接続とキーを設定します。端末操作設定後、更新時は helper と使用中の Shizuku サービスを再起動します。ゲーム自動化でプロジェクト、ゲーム、方向を選び、短い記録から試します。最小 Android 10。端末操作には追加条件があり、ガイドは Android 12+、独立した背景画面フォーカスには Android 14+ を推奨。Linux サンドボックスは arm64 のみです。

[Phone setup](../setup-guide.en.md)

## 使い方

メイン画面で開始状態を準備して操作を記録・保存し、仮想画面再生を許可します。助手画面で同じ開始状態と配置を用意し、名前で再生を依頼できます。プロジェクト画面から実行し、設定や通知で停止も可能です。開始条件と独立した期待結果を保存したケースは直接またはチャットから実行できます。確定的なステップは実行中にモデルを呼ばず、視覚・適応ステップには AI 許可が必要。入力配信の完了だけではテスト合格になりません。

ローカル制御は操作調整と視覚ルールの教示・確認が必要で、汎用学習モデルではありません。Jev は判断モードで設定し、観察を試してから回数・時間を制限します。System One は Bearer と `state` を使用。Poco には対応テストビルドと識別情報の連携が必要です。キーは同梱せず、選択した観察は設定したサービスへ送ります。証拠に画像やノード文字が含まれる場合があります。

## 0.1.58 の変更

既知画面の照合を高速化し、古い・重複したフレームと期限切れクラウド指示を拒否。画像の変更と停止時の例外を保護し、サイドバー入口、転送コード整理、再現可能なテストを追加しました。仮想再生、保存ケース、Poco、プリセット、ローカル制御を継続します。部分的なデスクトップ速度はアプリ全体100倍や実ゲーム P95 200ms 未満を証明しません。

[0.1.58](../LXGAMEQA_RELEASE_0.1.58.md)

## ソースからビルド

JDK 17、Android SDK Platform 36、付属 Gradle Wrapper を使います。出力は app/build/outputs/apk/perf/。perf はデバッグ不可で、ビルド端末の Android debug/test 証明書を使用。異なる署名では上書き更新できない場合があります。

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew` · [Build](../LXGAMEQA_BUILD.md)

## 検証と制限

0.1.58 のビルド、リソース、署名、整列、整合性を確認。関連 JVM 検査は core 259 + Android 宿主 94 件成功。全体には既存の core 53、Android 宿主 84 件の失敗があり、関連機能への影響はあり得ます。実機・エミュレーター・ゲーム検証はユーザーが行います。画像取得失敗、ランダム要素、開始状態の差は結果に影響します。停止・配置検査は保持し、削除前に記録をエクスポートします。universal APK は 0.1.58 / code 59、com.wangzan101.mika、ローカルテスト署名、arm64-v8a / armeabi-v7a / x86 / x86_64 対応。

[Assurance](../LXGAMEQA_ASSURANCE.md)

## ドキュメント

操作と技術の詳細は以下の文書を参照。知識・接続先プリセットの生成リストは英語または簡体字中国語の README にあります。

- [Recording / replay](../LXGAMEQA_RECORDING.md)
- [Saved flows](../LXGAMEQA_SAVED_FLOWS.md)
- [Tests / Poco](../LXGAMEQA_GAME_TESTING.md)
- [Local control](../LXGAMEQA_LOCAL_REALTIME.md)
- [Jev](../dev/lxgameqa-realtime-control.md)
- [History](../../LXGAMEQA_CHANGES.md) / [Architecture](../dev/architecture.md)

## ライセンスと報告

原著者 wangzan101 の Mika に基づき、Apache-2.0、NOTICE、第三者の表記を保持します。互換性のためパッケージ、クラス、ツール、プロトコル、保存パスの Mika 名を維持。画像はユーザー提供です。報告にはバージョン、端末・OS、手順、結果を含め、キーや個人情報を除きます。変更とともにテスト、文書、生成リストと翻訳を更新します。

[LICENSE](../../LICENSE) · [NOTICE](../../NOTICE) · [Third-party notices](../../licenses/THIRD_PARTY_NOTICES.md) · [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)

`./gradlew updateReadme`
