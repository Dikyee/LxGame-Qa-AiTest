# LxGameQA distribution

Based on Mika main at commit `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d`.
Original version: 0.1.49, version code 50. Changes dated 2026-11-20.

## Local game performance and assurance (2026-12-09)

- Version 0.1.58 / versionCode 59 starts from clean commit
  `9ddfa3eaf66ca59ff012afd82adf49a0387983c2` on `lxgameqa-branding`.
- Compile local visual templates once per run, cache sampling geometry,
  prune provably nonmatching templates and choose the two highest scores in
  one pass. Preserve thresholds, scope, confirmation and ambiguity handling.
- Reuse feedback matchers and index timing samples. Own RGB/PNG snapshots,
  cache fingerprints and require full content equality after a matching hash.
- Reject duplicate/out-of-order local frames; isolate failing manual-stop
  callbacks; escape and cache the saved-case parameter regex for Android.
- Replace 201 handwritten Shizuku forwarding lines with compiler-generated
  delegation, retaining UID checks, wrapper Binder, reflection constructors,
  destroy transactions and pipe cleanup. Existing AIDL numbers stay unchanged.
- Add direct Game automation access in the chat drawer, generated properties,
  a finite mailbox model check and a non-shipping desktop benchmark source set.
- Inventory 242 fix-like historical commits, with explicit unmapped coverage;
  document proofs, counterexamples, benchmark scope and unresolved assumptions
  in [the assurance guide](docs/LXGAMEQA_ASSURANCE.md).
- Specific desktop matching operations improve about 6–240 times; first-frame
  defensive copying adds cost. No whole-app 100-times, 50-percent repository
  deletion, universal-proof or device P95 claim is made.
- Keep general tasks, persistent memory, recordings, saved tests, Poco/Jev,
  app/protocol/storage identity, user artwork, hidden settings, upstream-update
  blocking, original copyright and third-party attribution.

## Changes

### 0.1.59-files 修改说明（2026-12-15）

- 在 AndroidManifest.xml 中声明所有文件访问权限 `MANAGE_EXTERNAL_STORAGE`。
- 在“设置 > 高级”增加所有文件访问入口，支持中文和英文；Android 11 及以上显示。
- 点击入口打开系统授权页面，返回应用时刷新实际授权状态；系统页面不可用时显示提示。
- 版本号更新为 `0.1.59-files`，versionCode 更新为 60。
- 增加真机测试，验证安装包权限声明及公共 Download 目录中文件的写入、读取和删除。
- 验证结果：Debug 构建通过、12 项 ManifestProvidersTest 通过、1 项小米 14 真机测试通过；
  手动验证授权开启和关闭后，应用状态均正确刷新。
- 真机使用并存包 `com.wangzan101.mika.dev` 验证，原版应用保留；原签名不可用，
  当前本地签名安装包不能直接覆盖手机上的原版应用。

- 0.1.59-files (2026-12-15): added optional all-files access in Settings > Advanced
  on Android 11 and later, with Chinese/English labels and status refreshed on return.
  The entry opens Android special app access settings; the user must enable it there.
  Added the manifest declaration and a device test for shared Download file access.
  Validated debug builds, 12 ManifestProvidersTest checks and one Xiaomi 14 device test;
  manually verified both enabled and disabled status after returning from settings.

- 0.1.57 (2026-12-09): added bounded correlated timing reports with producer frame IDs, action sequences,
  profile revisions and frame/decision/queue/consumption/input times plus optional independent visual feedback.
  Missing evidence stays null; first-scene timing includes consecutive-frame confirmation. Added demand-driven
  guarded RGB frames separate from preview, immediate drain of unselected frames and on-demand cloud encoding.
  Added project-persisted, human-confirmed visual skills with exact goal/geometry scope, ambiguity rejection,
  fresh-frame confirmation and bounded reuse. Familiar scenes use zero Jev requests; unknown scenes release input.
  Optional asynchronous Jev fallback rejects changed/old scenes and is cancelled when a local rule applies again.
  Extended the existing controller with arbitrary joystick vectors and a fourth camera pointer. Kept recording
  protocols and their three-pointer limits. AIDL transaction75 adds condition-based acknowledgement, with both
  standard and Shizuku forwarding; restart the helper after upgrade. Added native teaching and report settings.
  New UI text is Chinese/English; other locales use English for this new section, preserving existing translations.
  Added local routing, stale-frame/goal/geometry/confirmation/ambiguity, async cancellation, vector/camera, release
  and persistence regressions. No device/game performance acceptance; P95 <200ms, task success, thermal and long-run
  targets remain unverified. Existing branding, hidden entries, updates, storage and memory/task paths are retained.
  Usage and boundaries: docs/LXGAMEQA_LOCAL_REALTIME.md.

- 0.1.56 (2026-12-09): added direct saved-case execution in a dedicated foreground virtual-screen
  service; typed parameter validation and named presets; human-confirmed scopes tied to case/game/device/
  layout/recording/parameter hashes; and explicitly saved, bounded Jev takeover before any original input.
  Default direct mode makes no model requests. Assertions and decisions share a request budget.
  Case edits revoke stability confirmation; imports cannot grant trust. Failed assertions and partial
  trajectories never trigger automatic takeover. Existing recordings, branding, hidden settings, licenses,
  applicationId and stop protection are preserved. One universal APK; device testing remains user-owned.

- 0.1.55: added the A–G game-testing workflow: combined guarded frame/Poco observation, typed saved
  cases, independent assertions and bounded evidence, hybrid recorded/node/Jev skill execution,
  project knowledge and persistent checkpoints, verified resets with classified retries, and frozen
  reports with human labels and comparison metrics. Added the per-project testing workspace and ZIP export.
- Poco binding requires a unique game-provided package/display/task marker. Unity TCP and the inspected
  Cocos JS/Creator WebSocket transports are read-only; game-side examples and limits are documented.
- Added shared session ownership for nested test playback without allowing concurrent outside actions;
  partial trajectories are never retried automatically. Kept the manual stop latch, legacy recording format,
  branding, hidden settings, package identity and existing licenses. Updated all UI languages and README translations.

- 0.1.54 (2026-11-30): decoupled Settings playback from the page coroutine; added virtual-screen
  preparation, explicit starting-point confirmation for each Settings repeat and bounded result review.
- Added optional density, task app bounds, game version and user control-layout labels without changing
  version-one archive IDs, paths, package identity or touch timelines. New helper transactions 73–74 read
  exact-task metadata and actual playback progress; existing transaction numbers remain unchanged.
- Added bounded first-frame retries and capture diagnostics for Jev realtime, probe and adaptive modes,
  preserving guarded capture, decision expiry and independent helper touch-release leases.
- Added persistent bounded replay reports and user outcome labels, keeping input delivery distinct from
  game success. Updated twelve UI languages. The single-APK build option is `-PsingleApk`.

- Rebranded Android labels, notifications, UI copy in all supported languages,
  assistant identity, prompts, knowledge descriptions and related test expectations.
- Used the supplied Conscience Studio Illustrator artwork for launcher icons,
  in-app logos, monochrome notifications and the complete welcome-page illustration.
- Replaced the settings About row with a direct Apache-2.0 license entry.
- Added original attribution and a modification notice to the license page.
- Disabled upstream update checks, cached update state, automatic downloads,
  manual APK downloading and update installation. Hidden the corresponding About controls.
- Kept all source-boundary test assertions while filtering candidate lines before
  Windows path canonicalization, avoiding expensive path resolution for every code line.
- Corrected the long-task test fixture to open the phone tool group before its first read,
  preserving its 6000-character observation and context-budget assertions.

## Compatibility and attribution

The application ID and namespace remain `com.wangzan101.mika`. Package and class
names, serialized keys, resource keys, tool and bridge command names, original URLs,
and storage paths such as `Download/Mika` and `Music/Mika` are retained.
`LICENSE`, `NOTICE`, third-party license entries and original copyright notices
remain intact. Attribution appears in the independent license page.

There is no LxGameQA application update endpoint configured. The distribution uses
`UPSTREAM_UPDATES_ENABLED=false` across all build variants. Test fixtures may inject
update availability to continue verifying the existing generic update mechanisms.

## Build

Use the checked-in Gradle Wrapper, JDK 17, and Android SDK Platform 36.
The project's `perf` build type is non-debuggable and uses the local Android test
signing configuration. It produces universal and arm64 APKs. Test signing is not
the original Mika release signing key.

Commands (Windows):

    gradlew.bat -Pkotlin.daemon.jvmargs=-Xmx4g --max-workers=1 updateReadme :core:test :app:testDebugUnitTest
    gradlew.bat -Pkotlin.daemon.jvmargs=-Xmx4g --max-workers=1 :app:assemblePerf :app:compileDebugAndroidTestKotlin

Use `-PupdateSnapshots` only when updating and reviewing expected branding changes.
The legacy system-prompt goldens use `UPDATE_GOLDEN=1`; unset it for final verification.
On this Windows host, the system hosts mappings reverse-resolve loopback to an
unrelated domain. Tests use an isolated JVM hosts file mapping loopback to localhost;
the operating system configuration and application network policy are unchanged.
POSIX permissions, secure directory handles, Unix symlinks and `/bin/sh` require
a Linux test host. Their Windows failures are preserved in the delivery report.
The final build and test results, SHA-256 checksums and installation limitations
are recorded in the delivery report.

## Jev custom endpoint fix (2026-11-27)

- Corrected protocol inference: an arbitrary `/decisions` path no longer means
  Google. Jev model identifiers select System One, which sends Bearer authorization
  and `state`; Google models and the Google versioned endpoint retain their format.
- The connection probe and saved task client now honor the configured protocol
  instead of re-inferring and overriding System One during client creation.
- Legacy encrypted Jev records misidentified as Google are normalized on read,
  preserving the endpoint, model, enabled state and key. New records include
  `protocolVersion=1` so this migration does not override explicit new settings.
- Added regression tests for custom proxy requests, encrypted record recovery,
  explicit protocols, Google compatibility and the Android settings form.
- The reported gateway returned HTTP 200 and `greeting` for both fixed text and
  synthetic structured context probes using Bearer/`state`. Captured credentials
  were kept in memory and are absent from source, APK assets and test fixtures.
- Physical device acceptance is performed by the user. The delivery includes
  local test/build results and manual acceptance steps.

## Game control and recording (2026-11-27)

- Versions 0.1.50 and 0.1.51 added calibrated joystick/button skills, bounded
  Jev skill selection, ongoing movement with decision updates and observation probes.
- Settings entries for AI phone calls, WeChat, proactive capabilities, personal
  assistant startup and open-source licenses are hidden; existing code and settings
  remain. The previously hidden About entry and disabled upstream updates remain.
- Version 0.1.52 adds persistent, project-scoped main-screen touch recordings,
  starting-state descriptions, rename/delete and validated JSON import/export.
- Natural-language tools discover real project/recording IDs and replay stored
  timelines without screenshots or Jev. Capture, replay, cancellation and touch
  release use explicit target, layout, current-user and permission checks.
- The delivered 0.1.52 APKs use source commit
  `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`. Focused core/Android JVM tests
  and artifact checks passed; physical-device and actual-game testing remain
  user acceptance work. Virtual-screen `frame_unavailable` is not fixed.

## Repository documentation (2026-11-27)

- Replaced the upstream promotional README with LxGameQA feature, setup,
  game-control, recording, compatibility and attribution documentation.
- Updated translated README content and retained generated-list/fingerprint
  checks. No test assertions were removed for the documentation change.
- Added portable build instructions and a versioned delivery record with APK
  checksums. The documentation commit does not rebuild the existing APKs.
- Project publication targets `Dikyee/LxGame-Qa-AiTest` main and retains the
  original upstream and customization history. Initial shallow-clone and
  connection failures were repaired by completing the history through the
  user's existing local proxy. The prepared source-snapshot fallback was not
  published. Details are recorded in [the publication note](docs/LXGAMEQA_PUBLICATION.md).
- No APKs, local credentials or signing keys are added to the source repository.

## Virtual-screen recording replay (2026-11-27)

- Version 0.1.53 / versionCode 54 moves saved touch playback to helper-owned
  virtual displays. Manual capture continues on the physical main screen.
- Chat playback borrows the owning task's display and guarded launch flow;
  Settings playback creates a dedicated display using the recording's logical
  pixel dimensions. User foreground games and other tasks are not taken away.
- Version-one archives, normalized touch coordinates, IDs and project replay
  permissions are retained. The physical capture rotation need not equal the
  virtual display's natural rotation; exact logical dimensions are required.
- AIDL transaction 72 explicitly binds long playback to its virtual display.
  Transactions 67–71 retain their numbers; legacy main-screen replay 70 now
  rejects input. Stop, cancellation, target changes and display disposal share
  the virtual-input release path. No screenshot or Jev is required for replay.
- Updated all twelve recording UI languages, tool contracts and translated
  instructions. Added archive compatibility, target-loss and playback monitor
  regression tests. The existing mock game protocol fixture now uses an
  explicit loopback address so Windows hostname canonicalization cannot make
  its local cleartext endpoint look remote.
- Package identifiers, brand artwork, hidden settings, disabled upstream
  updates and original/third-party attribution are unchanged. Device and
  actual-game verification remain user acceptance work.
