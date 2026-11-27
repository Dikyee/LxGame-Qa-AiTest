# LxGameQA 首次源码发布

发布目标为 Dikyee/LxGame-Qa-AiTest 的 main 分支。本次首次 GitHub 发布使用当前完整源码树作为初始提交，包含已有功能、品牌资源、测试和项目文档。

## 发布方式

最初工作仓库以 Mika 提交 `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d` 做浅克隆。直接上传至空仓库时，GitHub 因缺少父提交对象拒绝接收。

后续已补齐提交与目录历史，但历史文件对象取回连续遇到连接超时、连接重置和空响应。当前源码树的文件对象则已经完整，因此首次发布建立独立、无父提交的 main，以完整当前源码快照上传。

原开发分支 lxgameqa-branding 及其提交继续保留在本地，GitHub main 不包含这些早期提交链。发布没有变更应用代码、资源或许可文件；main 的初始源码树与原开发分支发布时的源码树一致。

## 版本与可追溯性

- 品牌与功能开发基于 Mika 0.1.49 / versionCode 50。
- 已交付 0.1.52 / versionCode 53 APK 仍对应原本地提交 `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`。
- 项目 README 和构建说明最初整理于本地提交 `69ff21c28eecdb84269a551e3089a6cd1e2eae9f`，本页另记录实际首次发布方式。
- 首次发布提交会有独立哈希；这不改变已交付 APK 的源码编号或 SHA-256。
- 原始 [LICENSE](../LICENSE)、[NOTICE](../NOTICE)和[第三方许可](../licenses/THIRD_PARTY_NOTICES.md)保留，上游来源见[修改记录](../LXGAMEQA_CHANGES.md)。

后续基于 GitHub main 正常提交和推送即可。APK 校验记录见[0.1.52 交付记录](LXGAMEQA_RELEASE_0.1.52.md)。
