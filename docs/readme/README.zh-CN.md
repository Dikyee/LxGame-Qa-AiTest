<!-- translated-from: README.md @ bc8ca1188ddf -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

基于 [Mika](https://github.com/wangzan101/Mika) 二次开发的 Android AI 自动化助手，支持游戏控件校准、Jev 决策、人工触摸录制，以及按游戏项目存档和自然语言调用回放。

[English](../../README.md) · 简体中文 · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

**0.1.58** 增加编译本地视觉匹配、不可变画面与过期决策保护、侧栏游戏自动化入口，以及可重放属性测试。特定桌面热路径超过100倍加速；整体速度、真实游戏P95、删除全仓一半和无界形式化证明均未建立。见[测量及验证范围](../LXGAMEQA_ASSURANCE.md)和[本地控制设置](../LXGAMEQA_LOCAL_REALTIME.md)。

## 项目概览

保留原项目的聊天、手机操作、浏览器、记忆、文件和沙箱架构，增加游戏项目和可复用触摸存档。

| 能力 | 当前行为 |
| --- | --- |
| 自然语言自动化 | 主模型查询工具，执行支持的应用及网页任务。 |
| 连贯游戏动作 | 摇杆移动可与跳跃、攻击重叠，按钮动作不需要中断移动触点。 |
| Jev 决策 | 根据虚拟屏画面选择已校准技能，或在移动期间更新方向和按钮意图。 |
| 人工录制与回放 | 在主屏录制动作，按游戏项目命名存档，再用自然语言在助手虚拟屏回放。 |
| 品牌定制 | 名称与助手身份改为 LxGameQA；桌面使用提供图稿的主标识，欢迎页使用完整图稿。 |

设置首页已隐藏「关于 Mika」「AI 接打电话」「微信」「主动能力」「启动时打开个人助手」「开源许可」入口。既有子系统代码与保存设置保留；版权与许可仍在仓库中可查。

已关闭原 Mika Releases 应用更新检查、下载与安装流程。没有配置 LxGameQA 更新地址，目前手动安装升级。

## 快速开始

1. 安装维护者提供的 APK，或[从源码构建](../LXGAMEQA_BUILD.md)。维护者发布附件后可从本仓库 [Releases](https://github.com/Dikyee/LxGame-Qa-AiTest/releases) 下载。
2. 在「设置 → 模型」配置支持工具调用的主模型，使用自己的服务商地址及凭据。
3. 按[手机操作设置指南](../setup-guide.md)完成配置。升级后重新启动手机操作助手；Shizuku 用户也要重启对应服务。
4. 在「设置 → 游戏自动化」启用功能，创建项目，选择实际游戏并设置方向。
5. 选择校准动作配合 Jev，或人工录制与回放。人工录制不需要 Jev。

APK 最低安装版本为 Android 10 / API 29。手机操作有额外要求：继承的指南建议应用控制使用 Android 12 及以上，独立后台屏焦点使用 Android 14 及以上。内置 Linux 沙箱仅支持 arm64。实际兼容性需设备验证。

## 游戏自动化与 Jev

按实际游戏布局校准摇杆中心、半径和跳跃、攻击按钮。在「设置 → 模型 → 决策模式 → Jev」配置接口，再开启项目对应选项。

| 模式 | 用途 |
| --- | --- |
| `skill` | 完整执行已校准短技能。 |
| `move` | 指定时间内保持移动，可独立按按钮。 |
| `adaptive` | 观察、Jev 选技能、执行，再观察。 |
| `realtime` | 移动期间继续观察，在同一会话中更新意图。 |
| `probe` | 只观察和测量响应，不注入输入。 |

先复制项目的画面测试示例。成功后再请求：「使用该游戏配置，向右移动并越过可见障碍，最多十次决策、十五秒，不确定时停止。」

System One 自定义接口使用 Bearer 鉴权与 `state` 字段。文字探测使用字符串；图像决策要求接口接受结构化图像状态和多个问题，没有内置网关或 API Key。

主模型用 `phone_game_profiles` 查询项目，用 `phone_game_run` 启动模式；Jev 在执行引擎内提供判断，不是名为 `jev` 的独立聊天工具。执行器校验目标、布局、有效期及停止条件，中断时尝试释放触摸。「持续决策」不保证逐帧响应，速度受模型与网络延迟影响，详见[持续控制说明](../dev/lxgameqa-realtime-control.md)。

## 录制一次，按名称回放

1. 打开项目的「操作录制与回放」，允许虚拟屏回放，填写唯一动作名称与起点说明。
2. 在主屏打开游戏并准备起点。通过悬浮控件开始人工录制，等待准备时间后操作，最后停止并保存。
3. 存档重启后可读，支持改名、修改起点、删除、导入导出 JSON；旧存档和项目开关继续有效。
4. 在助手虚拟屏准备相同起点和布局，在聊天中说：「在虚拟屏回放『小鸡冒险』项目中的『起点到终点』一次。」

助手先用 `phone_game_profiles` 获取真实 ID，检查 `virtualScreenReplay`，再调用 `phone_game_replay`。聊天回放复用当前任务虚拟屏，必要时通过原任务安全启动游戏；可先用 `phone_launch_app` 在同一屏准备起点。设置回放使用录制尺寸与已记录的密度创建专用虚拟屏，显示可单指操作的准备预览，每轮均确认起点后开始。离开页面不会停止服务，完成后保留虚拟屏查看结果，点击结束释放；准备和结果查看等待最多五分钟。新增布局信息校验、实际事件进度和本地报告，用户标记的游戏结果与输入投递分别记录。不依赖截图或 Jev；可从通知或游戏自动化设置停止。若在主屏准备起点，先按 Home 将游戏留在后台；不会抢走用户前台游戏或其他任务的游戏。`phone_game_stop` 共用停止通道，手动停止后需在设置重新启用。

单条录制最多三个触点、120 秒、6000 个事件；一次回放最多十次重复，累计动作时间最多 120 秒。helper 必须能读取唯一的直接触摸 Type-B 设备；权限不足或不支持时明确报错。

`replay_complete` 仅确认输入投递，`gameplayVerified=false`，不证明角色到达目标。见[录制回放指南](../LXGAMEQA_RECORDING.md)。

## 游戏测试用例与 Poco

0.1.56 新增 App 内直接运行、类型参数与具名预设、人工确认的稳定流程范围，以及有限 Jev 候选录制接管。确定性模式执行阶段不发模型请求；截图和自适应步骤需要明确授权 AI 并共用请求上限。断言失败及部分输入后不自动接管或重跑。详见[固化流程指南](../LXGAMEQA_SAVED_FLOWS.md)。

0.1.55 新增项目内「游戏测试」。从录制创建用例，填写起点与独立预期，再让聊天在任务虚拟屏运行已保存用例。多步骤支持变量、节点点击、条件等待、录制技能和有界 Jev 选择。多轮必须先复位并验证起点；证据缺失、过期、歧义或未绑定保持未验证，回放投递完成本身不代表测试通过。

Poco 只读观察兼容所检查的 Unity TCP 与 Cocos JS/Creator WebSocket 协议。游戏测试包需要提供唯一的包名、屏幕和任务身份标记，这是接入约定而非 Poco 自带字段。支持项目知识、持久执行进度、配置哈希、独立断言、人工结果标记、比较指标与报告证据 ZIP 导出。中断不自动恢复按住或续跑。测试证据可能包含截图和节点文字，选定状态会发送给已配置决策模型。详见[测试与 Poco 指南](../LXGAMEQA_GAME_TESTING.md)。

## 从源码构建

使用 JDK 17、Android SDK Platform 36 和仓库 Gradle Wrapper 8.11.1。用 `ANDROID_HOME` 或忽略提交的 `local.properties` 设置 SDK 路径。

```powershell
# Windows PowerShell，在仓库根目录执行
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

```bash
# Linux / macOS，在仓库根目录执行
./gradlew :app:assemblePerf -PsingleApk --max-workers=1
```

`perf` 不可调试，使用构建机器的 Android debug/test 证书，与上游正式签名不同。产物在 app/build/outputs/apk/perf/。新机器的测试证书也会不同，不能假定可保留数据覆盖安装。完整命令见[构建说明](../LXGAMEQA_BUILD.md)。

## 验证结果与已知限制

已交付 0.1.52 APK 对应提交 `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`，通过 165 项 core JVM 测试、42 项 Android JVM 测试、资源检查、签名、对齐和完整性校验。这是选定套件，不代表所有仓库测试，见[交付记录](../LXGAMEQA_RELEASE_0.1.52.md)。

- 未做真机、模拟器或实际游戏测试，设备验收由用户完成。
- Jev realtime/probe 与 adaptive 首帧在五秒内有限重试并提供取帧诊断，真实设备仍可能返回 `frame_unavailable`；Jev 依赖观察通道，虚拟屏存档回放不要求取到画面。
- 回放要求游戏、当前 Android 用户和精确逻辑尺寸一致；虚拟屏自然旋转可与物理录制不同，但回放期间旋转、目标或布局变化会停止。
- 随机障碍、时序、起点差异会影响结果，没有通用游戏求解器或本地物理预测器。
- 观察图像发送到你配置的 Jev 接口。私有录制保存触摸与项目数据，不含 API Key、视频或截图；卸载前需保留时先导出。

## 文档导航

| 文档 | 内容 |
| --- | --- |
| [录制回放](../LXGAMEQA_RECORDING.md) | 录制、自然语言调用、导入导出及诊断。 |
| [Jev 持续控制](../dev/lxgameqa-realtime-control.md) | 观察探测、有效期、移动与停止。 |
| [校准短动作](../dev/lxgameqa-game-automation.md) | 控件校准和早期动作实现。 |
| [构建与测试](../LXGAMEQA_BUILD.md) | 环境、命令、签名与产物。 |
| [0.1.52 交付记录](../LXGAMEQA_RELEASE_0.1.52.md) | 源码、结果与校验值。 |
| [定制修改记录](../../LXGAMEQA_CHANGES.md) | 品牌、协议与兼容性处理。 |
| [继承架构](../dev/architecture.md) | 核心循环、工具、Android 宿主、浏览器与沙箱。 |

其他 Mika 文档描述继承能力，其中关于、许可、电话、微信、主动能力和更新的入口说明可能不适用本版。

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

## 参与贡献

在[本仓库](https://github.com/Dikyee/LxGame-Qa-AiTest/issues)反馈定制问题，提供应用版本、手机型号、Android 版本、操作要求与实际结果，附件去除凭据和个人信息。

改变包标识、协议或存储契约前需设计迁移。行为变化同步更新测试和文档。用 `./gradlew updateReadme` 刷新生成块，翻译正文及源指纹一并更新。

## 许可与致谢

基于 **wangzan101** 的 Mika，从提交 `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d`（0.1.49 / versionCode 50）开始定制。本仓库非上游官方发布；品牌图稿由定制方提供。

[Apache-2.0](../../LICENSE) · [原始 NOTICE](../../NOTICE) · [第三方许可](../../licenses/THIRD_PARTY_NOTICES.md)

保留原作者版权、第三方署名及用于兼容的 `com.wangzan101.mika`、类名、包名、工具名、路径和协议键。当前版本：**0.1.58 / versionCode 59**。
