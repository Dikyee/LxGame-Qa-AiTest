<p align="center"><img src="docs/media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

An Android game-testing assistant based on [Mika](https://github.com/wangzan101/Mika). Describe a task, record reusable actions, and run tests on the assistant's virtual screen.

**[下载 APK / 中文使用说明](docs/readme/README.zh-CN.md)** · [APK release](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58)

English · [简体中文](docs/readme/README.zh-CN.md) · [繁體中文](docs/readme/README.zh-Hant.md) · [日本語](docs/readme/README.ja.md) · [한국어](docs/readme/README.ko.md) · [Español](docs/readme/README.es.md) · [Türkçe](docs/readme/README.tr.md)

## What it does

- Natural-language tasks with persistent project knowledge and memory.
- Record manual touches once, save them by project, and replay on a virtual screen.
- Save test cases with parameters, starting conditions and independent expected results.
- Reuse taught visual rules locally; keep movement active while pressing other buttons.
- Optionally use Jev for decisions or Poco for game-node observation.

Chat, phone control, browser, files and sandbox features are retained. The app uses LxGameQA branding and the supplied artwork. Selected settings entries are hidden; details remain in the customization history. Upstream Mika app updates are disabled; install updates manually from this repository.

## Quick start

1. Download **LxGameQA-0.1.58-universal.apk** from the [release page](https://github.com/Dikyee/LxGame-Qa-AiTest/releases/tag/v0.1.58) and install it.
2. Configure your main model in Settings → Model using your own endpoint and key.
3. Complete [phone-control setup](docs/setup-guide.en.md). After upgrading, restart the phone helper and the corresponding Shizuku service if used.
4. Open Game automation from the chat sidebar or Settings, create a project, select the game and set its orientation.
5. Start with a short recording or saved test, then add local rules or Jev when needed.

Minimum installation version: Android 10. Phone control has additional device requirements; the inherited guide recommends Android 12+ and Android 14+ for independent background-screen focus. The bundled Linux sandbox supports arm64 only. Device compatibility still needs user testing.

## How to use it

**Record and replay:** prepare the starting point on the main screen, record manual actions, then stop and save. Enable virtual-screen replay for the project. Prepare the same starting state and layout on the assistant screen, then say: “Replay ‘start to finish’ from the ‘Chicken Adventure’ project once on the virtual screen.” You can also start replay from the project page and stop it from settings or the notification.

**Saved tests:** create a case with a starting condition and expected result. Run it directly in the app, or ask: “Run the saved ‘level one’ case and show the report.” Deterministic steps make no model requests during execution. Visual/adaptive steps require AI permission. Replay completion confirms input delivery; a test passes only when its expected result is verified.

**Local control:** calibrate the controls and teach/confirm visual rules for a familiar scene. The app then matches those rules locally and applies continuous movement and button actions. This is taught template reuse, not a universally trained game-playing model.

**Jev / Poco:** Jev is optional and is configured under Model → Decision mode. Test observation before enabling bounded control. Custom System One endpoints use Bearer authorization and a `state` field. Poco requires a compatible game test build and the documented identity-binding integration. No credentials are bundled. Selected observations are sent to your configured decision service; exported evidence may contain screenshots and node text.

## Changes in 0.1.58

- Faster matching of familiar visual scenes, with less repeated scanning.
- Ignore stale/duplicate frames and reject outdated cloud decisions.
- Protect captured images from accidental changes; isolate errors during stopping.
- Add a direct Game automation entry in the chat sidebar.
- Simplify helper forwarding and add repeatable property and invariant checks.

These changes build on virtual-screen replay, saved tests, Poco, parameter presets and local continuous control. See the [plain-language release record](docs/LXGAMEQA_RELEASE_0.1.58.md). Desktop benchmarks show large gains in specific matching paths; whole-app 100× speed or real-game P95 below 200 ms has not been established.

## Build from source

Use JDK 17, Android SDK Platform 36 and the checked-in Gradle Wrapper. Set your SDK path, then run:

```powershell
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

On Linux/macOS use `./gradlew` instead. Outputs are under app/build/outputs/apk/perf/. The non-debuggable perf APK uses the build machine's Android debug/test certificate. A different certificate may prevent an in-place upgrade. See [build instructions](docs/LXGAMEQA_BUILD.md).

## Verification and limits

The 0.1.58 APK passed build, resources, signature, alignment and archive checks. Related checks passed: **259 core + 94 Android-host JVM checks**. Full suites still have **53 core and 84 Android-host failures**; they are existing failures, but may affect the associated features. Full-suite success is not claimed.

No physical-device, emulator or actual-game tests were performed. Device acceptance is performed by the user. Capture can still fail on a device; game timing, random obstacles and changed starting states can affect outcomes. Stop conditions and layout checks remain active. Export recordings before uninstalling if you need to preserve them.

The release contains one universal APK: version **0.1.58 / code 59**, applicationId **com.wangzan101.mika**, local Android test signature; arm64-v8a, armeabi-v7a, x86 and x86_64. Full measurements and proof scope are in the [assurance report](docs/LXGAMEQA_ASSURANCE.md).

## Documentation

- [Recording and replay](docs/LXGAMEQA_RECORDING.md)
- [Saved reusable flows](docs/LXGAMEQA_SAVED_FLOWS.md)
- [Game tests and Poco](docs/LXGAMEQA_GAME_TESTING.md)
- [Local continuous control](docs/LXGAMEQA_LOCAL_REALTIME.md)
- [Jev continuous control](docs/dev/lxgameqa-realtime-control.md)
- [Customization history](LXGAMEQA_CHANGES.md) and [inherited architecture](docs/dev/architecture.md)

<details>
<summary>Inherited knowledge and model-provider presets</summary>

<!-- generated:knowledge:start -->
<!-- Generated by ./gradlew updateReadme; do not edit by hand -->
| Category | Built in |
|---|---|
| **Apps** | 阿里巴巴, 支付宝, Android 设置, 百度, 百家号, 哔哩哔哩, BOSS直聘, Chrome, 得到, 大众点评, 抖音, 飞书, Gmail, 京东, 即刻, 快手, 领英, 美团, 美团外卖, 拼多多, QQ, QQ邮箱, QQ音乐, 淘宝, Telegram, 今日头条, Uber, Uber Eats, 微信, 微博, WhatsApp, X, 闲鱼, 小黑盒, 小红书, 知乎 |
| **Websites** | 铁路12306, 1688, Amazon, 百度搜索, 哔哩哔哩, Google Calendar, 携程旅行, 大众点评, 豆瓣, 抖音, GitHub, Instagram, 京东, Gmail, Google Maps, 美团, 淘宝网, Telegram, 百度贴吧, 百度热搜, 微博, 搜狗微信, WhatsApp, 小红书, 小宇宙, QQ音乐, YouTube, 知乎, BOSS直聘 |
| **How-to skills** | 改 LxGameQA 自己的设置, 把内容整理成文字, 处理 PDF 文档, 查清一件事, 消息与邮件, 写技能 |
<!-- generated:knowledge:end -->

<!-- generated:providers:start -->
<!-- Generated by ./gradlew updateReadme; do not edit by hand -->
Presets for DeepSeek, 通义千问, Kimi, 智谱, 智谱 Coding Plan, 硅基流动, 火山方舟, MiniMax, 阶跃星辰, 腾讯混元, 百度千帆, OpenRouter, OpenCode Go, Anthropic, Gemini, OpenAI, xAI, Mistral, Groq, Ollama, LM Studio and more; for any other provider pick Custom (自定义), which takes any OpenAI-compatible, Anthropic, Gemini or OpenAI Responses endpoint.
<!-- generated:providers:end -->

</details>

## License and feedback

Based on Mika by **wangzan101**; this is a customized distribution. [Apache-2.0](LICENSE), [NOTICE](NOTICE) and [third-party notices](licenses/THIRD_PARTY_NOTICES.md) are retained. Package/class names, tool names, protocol keys and storage paths retain Mika identifiers for compatibility. Branding artwork was supplied by the user.

Report issues with app version, phone/Android version, steps and actual result in [Issues](https://github.com/Dikyee/LxGame-Qa-AiTest/issues). Remove keys and personal information. Behavior changes should update the relevant tests and docs; use `./gradlew updateReadme` to refresh generated lists and update translations together.
