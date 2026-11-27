# LxGameQA 0.1.52 交付记录

记录 2026-11-27 已构建的安装包。后续文档提交不自动重新生成 APK，不修改这里的 APK 源码编号与校验值。

## 版本与来源

| 项目 | 值 |
| --- | --- |
| 应用名 | LxGameQA |
| versionName / versionCode | 0.1.52 / 53 |
| APK 源码提交 | `6e92a5b512f00123ec1a7207c67ae1714a3f08b3` |
| 本地开发分支 | lxgameqa-branding |
| applicationId / namespace | `com.wangzan101.mika` |
| minSdk / targetSdk / compileSdk | 29 / 35 / 36 |
| 构建环境 | JDK 17.0.10，Gradle Wrapper 8.11.1 |
| 构建类型与签名 | perf，不可调试，既有本地 Android debug/test 证书，非上游正式签名 |

## 修改摘要

- 保留 LxGameQA 品牌、提供的图稿、既有隐藏设置入口和关闭原 Mika 应用更新的配置。
- 保留 Jev Bearer / `state` 修复、短动作及有界持续决策。
- 增加按游戏项目持久保存的人工触摸录制，可命名、填写起点、修改、删除及导入导出 JSON。
- 增加自然语言项目查询和主屏回放工具，无需截图或 Jev。
- 增加前台服务、悬浮控制，以及布局、目标、权限、取消和释放校验。

## 已完成验证

| 检查 | 结果 |
| --- | --- |
| 选定 core JVM 测试 | 165 项通过，零失败、错误及跳过 |
| 选定 Android JVM 测试 | 42 项通过，零失败、错误及跳过 |
| Android 编译和 perf APK 构建 | 完成 |
| 翻译资源检查 | 通过，新增录制资源各语言一致 |
| APK 签名、16KB 页对齐及 CRC | 通过 |
| 应用标签、版本、架构及 APK 内源码短哈希 | 检查通过 |
| 真机、模拟器及实际游戏验证 | 未执行，由用户验收 |

这是本次选定套件和交付检查，不是仓库全部测试的全量结果。

## APK 的 SHA-256

### arm64-v8a

LxGameQA-0.1.52-arm64-v8a.apk，119535876 字节：

```text
f0b675a3afe01326353b1885ff9c7db4c85495418e54f1f4c0034c6d9be2b084
```

### universal

LxGameQA-0.1.52-universal.apk，132132019 字节。内含 arm64-v8a、armeabi-v7a、x86、x86_64 原生库；Linux 沙箱仍仅支持 arm64：

```text
995630c81c307ec6a7bbe08e04e8832202ee5b93fe20a11bddd99a75f9dde7a2
```

公开签名证书 SHA-256：

```text
dad1661cb33d78f839612428ee4184dc47ccc47c6bcc68149b8761149cf568d3
```

仅上述原交付文件适用这些值；其他机器重新构建时需重新计算。

## 已知限制

- 具体设备的采集权限、控件映射、悬浮控制、精度及游戏效果尚未验证。
- 虚拟屏首帧 `frame_unavailable` 仍未修复；主屏录制回放不依赖该通道。
- 录制依赖 helper 读取唯一可识别的 Type-B 直接触摸设备，厂商限制可能阻断。
- 回放要求相同游戏、Android 用户、实际尺寸和旋转，起点需用户准备。
- `replay_complete` 仅确认输入投递，返回 `gameplayVerified=false`，不确认通关。

## 兼容性与版权

保留包标识、类名、技术路径、既有工具和存储协议，以兼容已有配置和 helper。保留 [LICENSE](../LICENSE)、[NOTICE](../NOTICE)、[第三方许可](../licenses/THIRD_PARTY_NOTICES.md)及原作者署名。完整定制历史见[修改记录](../LXGAMEQA_CHANGES.md)。
