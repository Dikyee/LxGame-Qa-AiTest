<!-- translated-from: README.md @ bc8ca1188ddf -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

基於 [Mika](https://github.com/wangzan101/Mika) 的 Android AI 自動化助手，支援遊戲控制校準、Jev 決策、人工觸控錄製及自然語言回放。

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

**0.1.58** 增加編譯本地視覺匹配、不可變畫面與過期決策保護、側欄遊戲自動化入口，以及可重放屬性測試。特定桌面熱路徑超過100倍加速；整體速度、真實遊戲P95、刪除全倉一半和無界形式化證明均未建立。見[測量及驗證範圍](../LXGAMEQA_ASSURANCE.md)和[本地控制設定](../LXGAMEQA_LOCAL_REALTIME.md)。

## 專案概覽

保留聊天、手機操作、瀏覽器、記憶、檔案和沙箱，增加遊戲專案與觸控存檔。搖桿移動可與跳躍、攻擊重疊。桌面使用提供圖稿的主標識，歡迎頁使用完整圖稿。

設定已隱藏關於 Mika、AI 電話、微信、主動能力、啟動時開啟個人助手及開源授權入口；既有程式與儲存設定保留。原 Mika 應用程式更新已關閉，未設定新更新網址。

## 快速開始

安裝維護者提供的 APK 或自行建置。在設定配置支援工具呼叫的主模型，完成[手機操作設定](../setup-guide.md)，升級後重新啟動 helper 或 Shizuku 對應服務。在遊戲自動化建立專案、選擇遊戲及方向。人工錄製不需要 Jev。

APK 最低為 Android 10 / API 29。手機操作有額外要求：繼承指南建議 Android 12+，獨立背景螢幕焦點建議 Android 14+。沙箱僅限 arm64，實際相容性需裝置驗證。

## 遊戲自動化與 Jev

校準搖桿中心、半徑及按鈕，在「模型 → 決策模式 → Jev」配置自己的介面。`skill` 執行短技能；`move` 保持方向；`adaptive` 逐段觀察及選擇；`realtime` 在移動中更新意圖；`probe` 只觀察。先使用專案的畫面測試，再請求有次數及時間限制的控制。

System One 使用 Bearer 與 `state`；圖像決策需介面支援結構化圖像及多問題，沒有內建金鑰或網關。主模型呼叫 `phone_game_profiles`、`phone_game_run`，Jev 在引擎內判斷，並非獨立的 `jev` 工具。持續決策不保證逐幀速度。詳見[持續控制](../dev/lxgameqa-realtime-control.md)。

## 錄製一次，按名稱回放

在專案頁允許虛擬螢幕回放，填寫唯一名稱和起點。在主螢幕透過浮動控制項錄製人工觸控，停止並儲存。可改名、修改起點、刪除及匯入匯出 JSON；舊存檔及專案開關繼續有效。

在助手虛擬螢幕恢復起點與配置，說「在虛擬螢幕回放該專案的『起點到終點』一次」。AI 查真實 ID 及 `virtualScreenReplay`，再呼叫 `phone_game_replay`。聊天回放使用目前任務的虛擬螢幕，必要時安全開啟遊戲；可先以 `phone_launch_app` 準備起點。設定回放使用錄製尺寸與已記錄密度建立專用虛擬螢幕，提供可單指操作的準備預覽，每輪確認起點後開始。離開頁面不會停止服務，完成後保留螢幕查看結果，按結束釋放；準備與結果查看等待最多五分鐘。新增版面校驗、實際事件進度和本機報告，使用者標記的遊戲結果與輸入送出分開記錄。無需截圖或 Jev，可由通知或設定停止。主螢幕準備後先按 Home 留在背景；不搶占使用者或其他任務的遊戲。手動停止後需在設定重新啟用，`phone_game_stop` 共用停止通道。

最多三指、單條 120 秒／6000 事件；最多十次重複及累計 120 秒。helper 需能讀取唯一直接連接的 Type-B 裝置。`replay_complete` 僅表示输入投遞，`gameplayVerified=false`。見[錄製指南](../LXGAMEQA_RECORDING.md)。

## 遊戲測試用例與 Poco

0.1.56 新增 App 內直接執行、類型參數與具名預設、人工確認的穩定流程範圍，以及有限 Jev 候選錄製接管。確定性模式不發模型請求；截圖及自適應步驟需要明確授權 AI 並共用請求上限。斷言失敗及部分輸入後不自動接管或重跑。參閱[固化流程指南](../LXGAMEQA_SAVED_FLOWS.md)。

0.1.55 新增專案內「遊戲測試」。從錄製建立用例，填寫起點及獨立預期，再讓聊天於任務虛擬螢幕執行已儲存用例。多步驟支援變數、節點點擊、條件等待、錄製技能及有限 Jev 選擇。多輪必須先復位並驗證起點；證據缺失、過期、歧義或未綁定保持未驗證，輸入投遞完成本身不代表測試通過。

Poco 唯讀觀察相容所檢查的 Unity TCP 及 Cocos JS/Creator WebSocket 協定。遊戲測試包須提供唯一的套件、螢幕與任務身分標記，這是接入約定而非 Poco 內建欄位。支援專案知識、持久進度、設定雜湊、獨立斷言、人工結果標記、比較指標及報告證據 ZIP 匯出。中斷不自動恢復按住或續跑。證據可能包含截圖與節點文字，選定狀態會傳送至已設定的決策模型。參閱[測試與 Poco 指南](../LXGAMEQA_GAME_TESTING.md)。

## 從原始碼建置

使用 JDK 17、Android SDK Platform 36、Gradle Wrapper 8.11.1，配置 SDK 路徑後執行：

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS 使用 `./gradlew :app:assemblePerf`。perf 不可除錯，使用本機 debug/test 證書，非上游正式簽章。新機器的證書可能不同，不能假定能保留資料覆蓋安裝。產物在 app/build/outputs/apk/perf/；見[建置指南](../LXGAMEQA_BUILD.md)。

## 驗證與已知限制

0.1.52 APK 源提交為 `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`。選定的 165 項 core、42 項 Android JVM 測試及資源、簽章、對齊和完整性檢查通過，非全倉庫測試。未執行真機、模擬器或遊戲驗證，由使用者驗收。

Jev realtime/probe 與 adaptive 首幀在五秒內有限重試並提供擷取診斷，實際裝置仍可能回傳 `frame_unavailable`；Jev 依賴該觀察通道，虛擬螢幕存檔回放不要求取得畫面。需相同遊戲、Android 使用者和精確邏輯尺寸；原錄製與虛擬螢幕自然旋轉可不同，回放期間旋轉或目標變化會停止。隨機障礙與起點會影響結果。觀察圖片發送至自己的 Jev；存檔不含金鑰、影片或截圖，卸載前先匯出。

## 文件導航

[錄製](../LXGAMEQA_RECORDING.md) · [持續控制](../dev/lxgameqa-realtime-control.md) · [短動作](../dev/lxgameqa-game-automation.md) · [建置](../LXGAMEQA_BUILD.md) · [交付](../LXGAMEQA_RELEASE_0.1.52.md) · [修改歷史](../../LXGAMEQA_CHANGES.md) · [架構](../dev/architecture.md)

模型預設與內建知識清單見英文及簡體中文 README。其餘繼承 Mika 文件的入口說明可能不適用本版。

## 參與貢獻

在[本倉庫](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)報告版本、裝置、Android、請求及實際結果，附件去除憑據和個人資料。保留技術契約或設計遷移，同步測試及文件。生成清單用 `./gradlew updateReadme` 更新，翻譯內容及指紋一併更新。

## 授權與致謝

基於 wangzan101 的 Mika 提交 `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d`（0.1.49／50），非上游官方版本；圖稿由定製方提供。[Apache-2.0](../../LICENSE)、[NOTICE](../../NOTICE)及[第三方授權](../../licenses/THIRD_PARTY_NOTICES.md)保留。為相容性保留 `com.wangzan101.mika` 及包、類別、工具、儲存路徑和協議鍵。現版本為 0.1.54／55。
