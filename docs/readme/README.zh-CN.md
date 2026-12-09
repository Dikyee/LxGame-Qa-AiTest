<!-- translated-from: README.md @ 2edbe665d104 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

基于 [Mika](https://github.com/wangzan101/Mika) 二次开发的 Android 手游自动化测试助手。用自然语言下达任务，把人工操作录成可复用流程，再在助手的虚拟屏执行测试。

**[下载 0.1.58 APK](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58)**

[English](../../README.md) · 简体中文 · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

## 能做什么

- 用自然语言执行任务，保存项目知识和长期记忆。
- 人工操作录制一次，按游戏项目存档，在虚拟屏回放。
- 保存测试用例，配置参数、起点和独立的预期结果。
- 在熟悉场景复用本地视觉规则，连续移动并同时跳跃、攻击。
- 按需接入 Jev 决策或 Poco 游戏节点观察。

保留聊天、手机操作、浏览器、文件和沙箱能力。应用名称和图标使用 LxGameQA 品牌；部分设置入口已隐藏，具体记录见定制历史。已关闭原 Mika 应用更新，目前从本仓库下载安装新版本。

## 快速开始

1. 从[版本页](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58)下载 **LxGameQA-0.1.58-universal.apk** 并安装。
2. 在「设置 → 模型」填写自己的主模型接口和密钥。
3. 按[手机操作指南](../setup-guide.md)完成配置。升级后重新启动手机操作助手；使用 Shizuku 时也重启对应服务。
4. 从聊天侧栏或设置打开「游戏自动化」，创建项目，选择游戏并设置屏幕方向。
5. 先跑一段短录制或已保存用例，再按需要启用本地规则或 Jev。

最低安装版本为 Android 10。手机操作有额外设备要求，继承指南建议 Android 12 及以上；独立后台屏焦点建议 Android 14 及以上。内置 Linux 沙箱仅支持 arm64。实际设备兼容性仍需你测试。

## 怎么使用

**录制回放：**在主屏准备起点，录制人工操作后停止并保存，开启项目的虚拟屏回放。在助手屏准备相同起点和布局，然后说：「在虚拟屏回放『小鸡冒险』项目中的『起点到终点』一次。」也可以从项目页面开始回放，通过设置或通知停止。

**固化用例：**保存起点条件与预期结果，在 App 内直接运行，或说：「运行已保存的『第一关』用例，给我测试报告。」确定性步骤在执行期间不请求模型，视觉和自适应步骤需允许 AI。回放完成只代表操作已投递，预期结果得到验证才代表用例通过。

**本地控制：**先校准控件，再为熟悉场景示教并确认视觉规则，之后由本地匹配控制连续移动和按钮。这是复用你教过的模板，目前不具备通用游戏模型的自主学习能力。

**Jev / Poco：**Jev 可选，在「模型 → 决策模式」配置。先测试观察，再执行有时间和次数限制的操作。System One 自定义接口使用 Bearer 鉴权与 `state` 字段。Poco 需要支持接入的游戏测试包及文档规定的身份绑定，没有内置接口密钥。选定观察会发送到你配置的决策服务；导出证据可能含截图和节点文字。

## 0.1.58 改了什么

- 熟悉画面的匹配更快，减少重复扫描。
- 忽略过期、重复画面，拒绝过时的云端操作指令。
- 防止截图数据被意外修改，停止时单个异常不会阻断其他运行。
- 聊天侧栏可直接进入「游戏自动化」。
- 精简助手转发代码，增加可复现的属性测试与不变量检查。

本版延续了虚拟屏回放、游戏用例、Poco、参数预设和本地连续控制。见[易读版更新记录](../LXGAMEQA_RELEASE_0.1.58.md)。桌面基准证明部分匹配路径有大幅提速，尚不能认定整个 App 快了 100 倍或真实游戏响应 P95 低于 200ms。

## 从源码构建

准备 JDK 17、Android SDK Platform 36，使用仓库自带 Gradle Wrapper，设置 SDK 路径后运行：

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS 改用 `./gradlew`。产物在 app/build/outputs/apk/perf/。perf 包不可调试，使用构建机器的 Android debug/test 证书。换签名可能无法覆盖升级，见[构建说明](../LXGAMEQA_BUILD.md)。

## 验证与限制

0.1.58 已通过构建、资源、签名、对齐及 APK 完整性检查。相关测试通过：**核心 259 项 + Android 宿主 JVM 94 项**。完整套件仍有**核心 53 项、Android 宿主 84 项失败**，属于既有失败，但可能影响对应功能，不能视为全部功能验证通过。

未进行真机、模拟器或实际游戏测试，设备验收由你完成。实际设备仍可能取帧失败；随机障碍、时序和起点变化会影响游戏结果。停止和布局检查继续生效。卸载前需要保留录制时请先导出。

只发布一个通用 APK：版本 **0.1.58 / versionCode 59**，applicationId **com.wangzan101.mika**，本地 Android 测试签名，支持 arm64-v8a、armeabi-v7a、x86、x86_64。完整测量与证明范围见[验证报告](../LXGAMEQA_ASSURANCE.md)。

## 详细文档

- [录制与回放](../LXGAMEQA_RECORDING.md)
- [固化流程与参数预设](../LXGAMEQA_SAVED_FLOWS.md)
- [游戏测试与 Poco](../LXGAMEQA_GAME_TESTING.md)
- [本地连续控制](../LXGAMEQA_LOCAL_REALTIME.md)
- [Jev 持续控制](../dev/lxgameqa-realtime-control.md)
- [定制历史](../../LXGAMEQA_CHANGES.md)与[原有架构](../dev/architecture.md)

<details>
<summary>继承的内置知识与模型服务商预设</summary>

<!-- generated:knowledge:start -->
<!-- 这一段由 ./gradlew updateReadme 生成，不要手改 -->
| 类别 | 内置 |
|---|---|
| **App** | 阿里巴巴、支付宝、Android 设置、百度、百家号、哔哩哔哩、BOSS直聘、Chrome、得到、大众点评、抖音、飞书、Gmail、京东、即刻、快手、领英、美团、美团外卖、拼多多、QQ、QQ邮箱、QQ音乐、淘宝、Telegram、今日头条、Uber、Uber Eats、微信、微博、WhatsApp、X、闲鱼、小黑盒、小红书、知乎 |
| **网站** | 铁路12306、1688、Amazon、百度搜索、哔哩哔哩、Google Calendar、携程旅行、大众点评、豆瓣、抖音、GitHub、Instagram、京东、Gmail、Google Maps、美团、淘宝网、Telegram、百度贴吧、百度热搜、微博、搜狗微信、WhatsApp、小红书、小宇宙、QQ音乐、YouTube、知乎、BOSS直聘 |
| **通用做法**（技能） | 改 LxGameQA 自己的设置、把内容整理成文字、处理 PDF 文档、查清一件事、消息与邮件、写技能 |
<!-- generated:knowledge:end -->

<!-- generated:providers:start -->
<!-- 这一段由 ./gradlew updateReadme 生成，不要手改 -->
内置 DeepSeek、通义千问、Kimi、智谱、智谱 Coding Plan、硅基流动、火山方舟、MiniMax、阶跃星辰、腾讯混元、百度千帆、OpenRouter、OpenCode Go、Anthropic、Gemini、OpenAI、xAI、Mistral、Groq、Ollama、LM Studio 等服务商预设；其他服务商选「自定义」，OpenAI 兼容、Anthropic、Gemini、OpenAI Responses 接口都能接。
<!-- generated:providers:end -->

</details>

## 许可与反馈

原项目 Mika 作者为 **wangzan101**，本仓库为二次开发版本。[Apache-2.0](../../LICENSE)、[NOTICE](../../NOTICE)和[第三方许可](../../licenses/THIRD_PARTY_NOTICES.md)均保留。包名、类名、工具名、协议键和存储路径中的 Mika 标识用于兼容已有数据和功能。品牌图稿由用户提供。

在 [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues) 提交版本、手机与 Android 版本、操作步骤和实际结果，去掉密钥及个人信息。功能改动同步更新相关测试和文档；用 `./gradlew updateReadme` 刷新生成清单并同步翻译。
