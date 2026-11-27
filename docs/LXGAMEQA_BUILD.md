# LxGameQA 构建与开发

对应版本 0.1.53 / versionCode 54。模块为 `core`（Kotlin 核心）和 `app`（Android 宿主）。使用方式见[项目说明](readme/README.zh-CN.md)和[录制回放](LXGAMEQA_RECORDING.md)。

## 环境准备

- JDK 17，Gradle Wrapper 8.11.1，使用仓库的 wrapper。
- Android SDK Platform 36，以及 Android Gradle Plugin 要求的 Build Tools；当前交付环境安装了 Build Tools 36.0.0。
- Kotlin 2.1.20、Android Gradle Plugin 8.7.3，由仓库版本目录管理。
- 网络能访问 Gradle、Google Maven 和 Maven Central 依赖，或具备完整的本地依赖缓存。
- Python 3.10+ 用于翻译检查和 CLI 测试，普通 APK 编译无需单独运行 Python。

设置 `ANDROID_HOME`，或在仓库根创建不提交的 `local.properties`：

```properties
# 替换为本机路径；Windows 可使用正斜杠
sdk.dir=C:/Users/YOUR_USER/AppData/Local/Android/Sdk
```

源码包含沙箱原生程序和运行时，重新生成方式见[沙箱构建说明](../tools/sandbox/README.md)。

## 构建 APK

Windows PowerShell，在仓库根目录执行：

```powershell
# JAVA_HOME 替换为自己的 JDK 17 路径
$env:JAVA_HOME = 'C:\Path\To\jdk-17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat --version
.\gradlew.bat :app:assemblePerf --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux / macOS：

```bash
./gradlew --version
./gradlew :app:assemblePerf --max-workers=1
```

按实际内存调整 worker 数及 Kotlin 内存参数。

| 类型 | 任务 | 签名与用途 |
| --- | --- | --- |
| debug | `:app:assembleDebug` | 可调试，本机 Android debug/test 签名。 |
| perf | `:app:assemblePerf` | 不可调试、可性能采样，使用 debug/test 签名，本地交付所用。 |
| release | `:app:assembleRelease` | 发布构建；当前未提供正式发布签名配置。 |

perf 输出两个独立完整 APK，无需一起安装：

```text
app/build/outputs/apk/perf/app-arm64-v8a-perf.apk
app/build/outputs/apk/perf/app-universal-perf.apk
```

复制并命名交付文件：

```powershell
New-Item -ItemType Directory -Path .\dist -Force | Out-Null
Copy-Item -LiteralPath .\app\build\outputs\apk\perf\app-arm64-v8a-perf.apk -Destination .\dist\LxGameQA-0.1.53-arm64-v8a.apk
Copy-Item -LiteralPath .\app\build\outputs\apk\perf\app-universal-perf.apk -Destination .\dist\LxGameQA-0.1.53-universal.apk
Get-FileHash -Algorithm SHA256 -LiteralPath .\dist\LxGameQA-0.1.53-arm64-v8a.apk
Get-FileHash -Algorithm SHA256 -LiteralPath .\dist\LxGameQA-0.1.53-universal.apk
```

APK 和构建产物不加入 Git 源码历史。安装包、使用说明及校验值可由维护者作为本仓库 Releases 附件发布；应用不会自动拉取这些附件升级。

## 签名与安装

已交付 perf APK 使用既有本地 Android debug/test 证书，非上游正式签名。复制源码不会复制证书；新机器的测试签名与已安装版本不一致时会被 Android 拒绝覆盖安装。

出现签名冲突时先由用户备份并选择安装方案，不擅自卸载。开发中可以用既有并排安装配置：

```powershell
.\gradlew.bat :app:assembleDebug -PdevInstall
```

该包使用 `com.wangzan101.mika.dev`，显示 LxGameQA Dev，单独保存数据。默认应用保持 `com.wangzan101.mika`。

## 测试与文档维护

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
python tools/i18n/translations.py check
```

Linux/macOS 使用相同任务名及 `./gradlew`。部分 core 测试依赖 POSIX 权限、安全目录句柄、Unix 符号链接和 shell；Windows 环境限制应如实报告，在 Linux 完成对应验证，不删除或跳过测试冒充全部通过。

README 修改的相关校验：

```powershell
.\gradlew.bat updateReadme :core:test --tests 'com.wangzan101.mika.core.docs.*' --tests 'com.wangzan101.mika.core.DocsConsistencyTest' --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
.\gradlew.bat :app:testDebugUnitTest --tests '*ReadmePresetsTest' --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

生成块按源代码更新。修改英文 README 正文后，需要同步译文正文与头部源指纹；已有单元测试检查生成内容、指纹、章节和本地图片一致性。

设备测试源码可以编译而不运行：

```powershell
.\gradlew.bat :app:compileDebugAndroidTestKotlin
```

本次交付约定不连接真机或模拟器。启动、图标、触摸权限、映射、实际游戏响应和停止行为由用户验收。已有验证见[0.1.52 交付记录](LXGAMEQA_RELEASE_0.1.52.md)。
