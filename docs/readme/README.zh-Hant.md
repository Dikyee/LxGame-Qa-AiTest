<!-- translated-from: README.md @ 2edbe665d104 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

基於 Mika 的 Android 手遊自動化測試助手，支援自然語言任務、操作錄製和虛擬螢幕回放。

[Mika](https://github.com/wangzan101/Mika) · [APK 0.1.58](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58) · [English](../../README.md) · [简体中文](README.zh-CN.md)

## 能做什麼

支援持久記憶、按專案保存錄製、帶參數的測試案例、本機視覺規則與連續多指操作；可選 Jev 決策或 Poco 觀察。保留聊天、手機控制、瀏覽器、檔案及沙箱。品牌為 LxGameQA，部分設定入口隱藏，原 Mika 更新已關閉，請手動升級。

## 快速開始

下載版本頁的通用 APK。設定自己的主模型介面和金鑰，完成手機控制設定。升級後重新啟動 helper 與使用中的 Shizuku 服務。在遊戲自動化建立專案、選擇遊戲和方向，先測試短錄製。最低安裝版本 Android 10；手機控制另有條件，指南建議 Android 12+，獨立背景螢幕焦點建議 Android 14+。Linux 沙箱僅 arm64。

[Phone setup](../setup-guide.en.md)

## 使用方式

在主螢幕準備起點並錄製、保存操作，允許虛擬螢幕回放。在助手螢幕準備同樣起點與配置，用名稱要求回放；也可在專案頁啟動，從設定或通知停止。保存案例的起點與獨立預期，可直接執行或由聊天呼叫。確定性步驟執行時不請求模型，視覺及自適應步驟需允許 AI。輸入送達不等於遊戲測試通過。

本機控制需校準並示教、確認視覺規則，並非通用學習模型。Jev 在模型的決策模式配置，先探測觀察再有限控制；System One 用 Bearer 與 `state`。Poco 需要相容遊戲測試包及身分綁定，無內建密鑰。選定觀察送往設定的服務；證據匯出可能包含截圖和節點文字。

## 0.1.58 更新

加速熟悉畫面匹配；忽略舊畫面與重複幀、拒絕過時雲端指令；保護影像資料並隔離停止異常；新增聊天側欄入口，精簡助手轉發與加入可重現測試。延續虛擬回放、案例、Poco、參數預設及本機控制。局部桌面加速不能證明整個 App 快 100 倍或真實遊戲 P95 小於 200ms。

[0.1.58](../LXGAMEQA_RELEASE_0.1.58.md)

## 從原始碼建置

使用 JDK 17、Android SDK Platform 36 及倉庫 Gradle Wrapper。輸出在 app/build/outputs/apk/perf/。perf 不可偵錯，使用建置機 Android debug/test 簽章；更換簽章可能無法覆蓋升級。

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew` · [Build](../LXGAMEQA_BUILD.md)

## 驗證與限制

0.1.58 已通過建置、資源、簽章、對齊及完整性檢查，相關 JVM 檢查為核心 259 + Android 宿主 94 項通過。完整套件仍有核心 53、Android 宿主 84 項既有失敗，可能影響相關功能。未做真機、模擬器或遊戲測試，由使用者驗收。擷取失敗、隨機障礙或起點改變仍會影響結果，停止及配置檢查保留。卸載前先匯出錄製。通用 APK 版本 0.1.58 / code 59，applicationId com.wangzan101.mika，本機測試簽章，支援 arm64-v8a、armeabi-v7a、x86、x86_64。

[Assurance](../LXGAMEQA_ASSURANCE.md)

## 詳細文件

操作與技術詳情見下列文件；內建知識與模型預設清單見英文或簡體中文首頁。

- [Recording / replay](../LXGAMEQA_RECORDING.md)
- [Saved flows](../LXGAMEQA_SAVED_FLOWS.md)
- [Tests / Poco](../LXGAMEQA_GAME_TESTING.md)
- [Local control](../LXGAMEQA_LOCAL_REALTIME.md)
- [Jev](../dev/lxgameqa-realtime-control.md)
- [History](../../LXGAMEQA_CHANGES.md) / [Architecture](../dev/architecture.md)

## 授權與回饋

Mika 作者 wangzan101，保留 Apache-2.0、NOTICE 及第三方署名。包名、類名、工具、協定鍵與路徑保留 Mika 標識以相容。圖稿由使用者提供。回饋需版本、手機系統、步驟與結果，移除金鑰及個資；改動同步測試和文件，生成清單及翻譯一起更新。

[LICENSE](../../LICENSE) · [NOTICE](../../NOTICE) · [Third-party notices](../../licenses/THIRD_PARTY_NOTICES.md) · [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)

`./gradlew updateReadme`
