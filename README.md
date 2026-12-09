<p align="center"><img src="docs/media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

An Android AI automation assistant based on [Mika](https://github.com/wangzan101/Mika), with calibrated game controls, Jev decisions, and project-scoped recording and natural-language replay of manual touch actions.

English · [简体中文](docs/readme/README.zh-CN.md) · [繁體中文](docs/readme/README.zh-Hant.md) · [日本語](docs/readme/README.ja.md) · [한국어](docs/readme/README.ko.md) · [Español](docs/readme/README.es.md) · [Türkçe](docs/readme/README.tr.md)

Version **0.1.58** adds compiled local visual matching, immutable frame and stale-decision safeguards, a direct Game automation workspace entry, and generated property checks. Specific desktop hot paths exceed 100×; whole-app speed, real-game P95, half-code removal and universal proof are not established. See [measurements and verification scope](docs/LXGAMEQA_ASSURANCE.md) and [local control setup](docs/LXGAMEQA_LOCAL_REALTIME.md).

## Overview

LxGameQA retains Mika's chat, phone-control, browser, memory, file and sandbox architecture and adds game projects and reusable touch recordings.

| Capability | Behavior |
| --- | --- |
| Natural-language automation | The main model discovers tools and operates supported apps and web pages. |
| Calibrated game controls | Joystick movement can overlap with jumping or attacking without releasing the movement pointer between actions. |
| Jev decisions | Select calibrated skills or update movement and button intentions while observing the game's virtual screen. |
| Recording and replay | Record manual actions on the main screen, save them under a game project, and replay by name on the assistant virtual display. |
| Branding | LxGameQA labels and assistant identity, the supplied main mark as the launcher icon, and the full artwork on the welcome screen. |

The settings entries for About Mika, AI phone calls, WeChat, proactive capabilities, opening the personal assistant at startup, and open-source licenses are hidden. Existing subsystem code and saved settings are retained. Licensing remains documented in the repository.

Upstream Mika application update checks, downloads and installation are disabled. No LxGameQA update endpoint is configured; upgrades are manual.

## Quick start

1. Install a maintainer-provided APK or [build from source](docs/LXGAMEQA_BUILD.md). [Releases](https://github.com/Dikyee/LxGame-Qa-AiTest/releases) is the distribution location when release assets have been published.
2. In Settings → Model, configure a main model that supports tool calls with your own endpoint and credentials.
3. Follow [phone-control setup](docs/setup-guide.en.md). After upgrading, restart the phone helper; Shizuku users must restart its corresponding service too.
4. In Settings → Game automation, enable the feature, create a project, select the installed game and set its orientation.
5. Choose calibrated controls with Jev or manual recording and replay. Manual recording does not require Jev.

The APK declares Android 10 / API 29 as its installation minimum. Phone-control features have additional OS and device requirements; the inherited setup guide recommends Android 12+ for app control and Android 14+ for independent background-screen focus. The bundled Linux sandbox is arm64-only. Actual device compatibility requires testing.

## Game automation and Jev

Calibrate the joystick center and radius and any jump/attack buttons against the actual game layout. Configure Jev in Settings → Model → Decision mode → Jev, then enable the corresponding project options.

| Mode | Purpose |
| --- | --- |
| `skill` | Execute a complete calibrated short skill. |
| `move` | Hold a direction for the requested duration with optional independent buttons. |
| `adaptive` | Observe, let Jev select a short skill, execute it and observe again. |
| `realtime` | Continue observing during movement; update intentions in the same control session. |
| `probe` | Observe and measure responses without injecting input. |

Start with the project's copied observation-test example. After it succeeds, request bounded control: “Use this game's configuration, move right and jump over visible obstacles, make at most ten decisions in fifteen seconds, and stop if uncertain.”

System One custom endpoints use Bearer authorization and a `state` body field. Text probes use string state; image decisions require an endpoint accepting structured image state and multiple questions. No gateway address or API key is bundled.

The main model uses `phone_game_profiles` and `phone_game_run`; Jev supplies decisions inside the game engine. Jev is not a separate chat tool named `jev`. The executor validates the target, layout, command expiry and stop conditions and attempts to release touches on interruption. “Realtime” means an ongoing feedback session, not guaranteed frame-by-frame latency. See [continuous-control details](docs/dev/lxgameqa-realtime-control.md).

## Record once, replay by name

1. Open a project's “Operation recording and replay” page, allow virtual-screen replay, and enter a unique action name and starting-state description.
2. Open the game for recording and prepare the starting point yourself. Tap Start recording, wait for the preparation interval, then perform your actions.
3. Tap Stop and save. Recordings survive app restarts and support renaming, starting-state edits, deletion and JSON import/export.
4. Prepare the same starting point, logical dimensions and control layout on the assistant display. Say: “Replay ‘start to finish’ from the ‘Chicken Adventure’ project once on the virtual screen.”

The assistant queries `phone_game_profiles` for actual IDs, checks `virtualScreenReplay`, then calls `phone_game_replay`. Chat playback reuses the task's virtual display, safely opening the game there if needed. You may first use `phone_launch_app` in the same task to prepare the starting state. Settings playback creates a dedicated virtual display with the recorded dimensions and density, shows a preparation preview, and requires starting-point confirmation before each repeat. Leaving the page keeps the service running. Completion keeps the display for result inspection until you close it; preparation and review time out after five minutes. Optional layout metadata detects known density or app-bound mismatches and warns about missing fields or a changed game version. Actual helper event counts, timing and release are saved in bounded replay reports; user game-outcome labels remain distinct from input delivery. It needs neither screenshots nor Jev; stop from the notification or Game automation settings. If preparing on the main screen, press Home and leave the game in the background before replaying. User foreground games and other tasks are never forcibly moved. Old archives and project permissions remain valid. `phone_game_stop` uses the common stop channel; after a manual stop, re-enable game control in settings.

Limits: three touch pointers, 120 seconds and 6,000 events per recording; ten repeats and 120 seconds of combined action time per replay. Capture requires helper access to a unique directly attached Type-B touchscreen. Unsupported hardware or insufficient permission produces an explicit error.

`replay_complete` confirms input timeline delivery, with `gameplayVerified=false`; it does not prove the character reached the goal. See [the recording guide](docs/LXGAMEQA_RECORDING.md).

## Saved game tests and Poco

Version 0.1.56 adds direct case execution without chat, typed parameters and reusable presets, human-confirmed stable scopes, and bounded Jev takeover of explicitly saved candidate recordings. Deterministic execution makes zero model requests; Visual and Adaptive steps require explicit AI permission and share a request cap. Failed assertions and partial input never trigger automatic recovery. See [the saved-flow guide](docs/LXGAMEQA_SAVED_FLOWS.md).

Version 0.1.55 adds a per-project Game testing workspace. Save a recording-based case with a starting condition and independent expected result, then ask chat to run the saved case on its virtual display. Multi-step plans support variables, node taps, conditional waits, recorded skills and bounded Jev selection. Repeated rounds require a reset and verified start. Missing, stale, ambiguous or unbound evidence stays unverified; completing replay does not itself pass a test.

Read-only Poco observation supports the inspected Unity TCP and Cocos JS/Creator WebSocket protocols. The game test build must expose a unique package/display/task identity marker; it is an integration contract, not a built-in Poco property. Project knowledge, persistent progress, frozen configuration hashes, independent assertions, human outcome labels, comparison summaries and report/evidence ZIP export are included. Interrupted runs never resume held inputs automatically. Test evidence can contain screenshots and node text, and selected state is sent to your configured decision model. See [the testing and Poco guide](docs/LXGAMEQA_GAME_TESTING.md) for setup, game-side examples, natural-language commands and limits.

## Build from source

Use JDK 17, Android SDK Platform 36 and the checked-in Gradle Wrapper 8.11.1. Set `ANDROID_HOME` or the SDK path in the ignored `local.properties` file.

```powershell
# Windows PowerShell, from the repository root
.\gradlew.bat :app:assemblePerf -PsingleApk --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

```bash
# Linux / macOS, from the repository root
./gradlew :app:assemblePerf -PsingleApk --max-workers=1
```

The `perf` variant is non-debuggable and uses the build machine's Android debug/test certificate. It is not signed with the upstream release key. APKs are under app/build/outputs/apk/perf/. A new machine's test certificate will differ from the previous delivery, so do not assume it can overwrite an installed APK while preserving data. See [build and test instructions](docs/LXGAMEQA_BUILD.md).

## Verification and known limits

The delivered 0.1.52 APKs were built from commit `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`. Focused verification passed 165 core JVM tests and 42 Android JVM tests, resource checks, APK signatures, alignment and archive integrity. These are selected suites, not all repository tests. See [the delivery record](docs/LXGAMEQA_RELEASE_0.1.52.md).

- No physical-device, emulator or actual-game tests were performed; device acceptance is performed by the user.
- Jev realtime/probe and adaptive modes now retry the first frame within a five-second limit and report capture diagnostics. Actual devices may still return `frame_unavailable`; retries preserve guarded capture and never extend input leases. Virtual-screen recorded replay does not require a captured frame.
- Replay requires matching game, current Android user and exact logical dimensions. A virtual display's natural rotation may differ from the original capture; changes to the playback target, dimensions or rotation stop input.
- Random obstacles, timing and a different starting state can change results. There is no universal game solver or local physics predictor.
- Observations go to your configured Jev endpoint. Private recordings contain touch/project data, not API keys, video or screenshots. Export recordings before uninstalling if you want to keep them.

## Documentation

| Guide | Scope |
| --- | --- |
| [Recording and replay](docs/LXGAMEQA_RECORDING.md) | Setup, natural-language calls, import/export and diagnostic codes. |
| [Continuous Jev control](docs/dev/lxgameqa-realtime-control.md) | Observation probes, command expiry, movement and stopping. |
| [Calibrated short actions](docs/dev/lxgameqa-game-automation.md) | Control calibration and earlier action behavior. |
| [Build and tests](docs/LXGAMEQA_BUILD.md) | Toolchain, commands, signing and APK outputs. |
| [0.1.52 delivery](docs/LXGAMEQA_RELEASE_0.1.52.md) | Source revision, results and checksums. |
| [Customization history](LXGAMEQA_CHANGES.md) | Branding, protocol fixes and compatibility decisions. |
| [Inherited architecture](docs/dev/architecture.md) | Core loop, tools, Android host, browser and sandbox. |

Remaining Mika docs describe inherited features. Their About, license, calls, WeChat, proactive and update entry instructions may not apply to this customized settings UI.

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

## Contributing

Report customization issues in [this repository](https://github.com/Dikyee/LxGame-Qa-AiTest/issues), including app version, phone model, Android version, request and actual result. Remove credentials and personal information from attachments.

Preserve package, protocol and storage contracts unless a migration is designed. Update relevant tests and documentation with behavior changes. Refresh generated README blocks using `./gradlew updateReadme`; update translated text and source fingerprints together.

## License and attribution

Based on Mika by **wangzan101**, starting at commit `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d` (0.1.49 / versionCode 50). This is a customized distribution, not an official upstream release. Branding artwork was supplied for the customization.

[Apache-2.0](LICENSE) · [Original NOTICE](NOTICE) · [Third-party notices](licenses/THIRD_PARTY_NOTICES.md)

Original copyrights and third-party attribution are retained. `com.wangzan101.mika`, package/class names, existing tool names, storage paths and protocol keys remain for compatibility. Current app version: **0.1.58 / versionCode 59**.
