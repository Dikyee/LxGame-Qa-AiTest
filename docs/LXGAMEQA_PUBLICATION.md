# LxGameQA 首次源码发布

发布目标为 Dikyee/LxGame-Qa-AiTest 的 main 分支。本次首次 GitHub 发布保留原始 Mika 历史、本地功能修改和文档提交，包含完整源码、品牌资源、测试及项目说明。

## 发布方式

最初工作仓库以 Mika 提交 `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d` 做浅克隆。直接上传至空仓库时，GitHub 因缺少父提交对象拒绝接收。

后续先补齐提交与目录历史，历史文件对象下载遇到连接超时、连接重置和空响应。排查发现 Windows 已启用本机代理，Git 直连没有使用该设置。对本次 Git 命令使用现有代理后，历史文件对象全部补齐，缺失对象检查为零。

曾准备独立源码快照作为网络失败时的备用方案，但没有成功写入远程分支。最终发布使用完整开发历史，将本地 lxgameqa-branding 推送到远程 main。当前源码及所有原提交保持可追溯，应用代码、资源和许可文件没有因发布排查而变更。

## 版本与可追溯性

- 品牌与功能开发基于 Mika 0.1.49 / versionCode 50。
- 已交付 0.1.52 / versionCode 53 APK 仍对应原本地提交 `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`。
- 项目 README 和构建说明最初整理于本地提交 `69ff21c28eecdb84269a551e3089a6cd1e2eae9f`，本页另记录实际首次发布方式。
- GitHub main 的最新提交为文档提交；这不改变已交付 APK 的源码编号或 SHA-256。
- 原始 [LICENSE](../LICENSE)、[NOTICE](../NOTICE)和[第三方许可](../licenses/THIRD_PARTY_NOTICES.md)保留，上游来源见[修改记录](../LXGAMEQA_CHANGES.md)。

后续基于 GitHub main 正常提交和推送即可。APK 校验记录见[0.1.52 交付记录](LXGAMEQA_RELEASE_0.1.52.md)。

## 网络排查提示

Windows 启用系统代理不代表 Git 会自动使用它。直连超时时，可使用自己已经配置的代理进行临时测试；下面的 PORT 需替换为实际端口：

```powershell
$taskProxy = 'http://127.0.0.1:PORT'
git -c "http.proxy=$taskProxy" ls-remote https://github.com/Dikyee/LxGame-Qa-AiTest.git
```

本次仅在 Git 命令中使用代理参数，系统 DNS、代理配置和 HTTPS 证书校验保持原设置。不要把代理认证信息或 GitHub Token 写入项目文档。
