# 游戏自动化性能与不变量验证

基线：`9ddfa3eaf66ca59ff012afd82adf49a0387983c2`，`lxgameqa-branding`，0.1.57 / 58。本次为 0.1.58 / 59。目标是加速熟悉场景的本地控制，减少人工维护代码，并把可识别的历史缺陷固化为可重放属性。仍保留通用任务、聊天、持久记忆、录制、虚拟屏回放、固化测试、Poco 和 Jev。

## 实现

- 视觉模板在启动一次控制运行时编译为原始整数数组；按目标提前筛选，缓存采样坐标，单遍选出前两名。失配模板按严格上界提前退出。匹配得分、阈值和 0.03 歧义判据不变。
- 独立反馈区域复用编译模板，反馈计时按序号索引，替代每次扫描最多 1800 条样本。保存的报告结构和缺失值语义不变。
- RGB 和 PNG 快照拥有自己的数组；公开数组为副本，哈希延迟计算并缓存。哈希只作快速排除，相等时还比较完整内容和尺寸。
- 重复或乱序的生产者时间戳不会产生本地匹配动作，失配仍重置稳定确认。有效帧的新鲜度、游戏身份、人工确认、输入租约和取消保护继续保留。
- Shizuku 的 AIDL 方法改由 Kotlin 接口委托生成；保留公开反射构造器、外层 Binder、销毁事务拦截、内层 UID 鉴权和返回音频管道的关闭。AIDL 文件和事务编号未改。
- 人工停止通知遍历全部运行，一个回调异常不会阻止其余控制释放。
- 用例参数正则转义右花括号并复用编译结果，避免 Android 正则兼容性问题；替换保持一次性字面值语义。
- 聊天侧栏增加「游戏自动化」直接入口，进入已有项目工作区；录制、用例、本地技能和性能记录的操作方式不变。主聊天和其他功能继续可用。

## 可重放属性和历史修复

`Properties.check` 是不新增下载依赖的确定性生成器，默认种子 `1282950977`（`0x4c784741`）。发生失败会打印属性名、种子、样本序号和反例；支持最多 256 次尝试的贪心缩减。缩减结果不保证全局最小。测试只生成虚构数据，不使用用户 API Key 或游戏资料。

```powershell
.\gradlew.bat :core:test --tests '*.game.*' --tests '*.decision.*' --tests '*.testing.*' -PpropertySeed=12345
.\gradlew.bat :app:testDebugUnitTest --tests '*.Game*' --tests '*.DecisionMigrationPropertyTest' --tests '*.FrameFreshness*' --tests '*.DisplayFrameGeometry*' --tests '*.ShizukuDelegationTest'
```

| 缺陷/契约 | 属性测试 | 补充的既有回归 |
| --- | --- | --- |
| 自定义 Jev 被识别为 Google，错误的 Key Header | SystemOnePropertyTest | DecisionConfigTest / DecisionSettingsTest |
| Jev 使用 input 而非 state，问题批量请求失真 | SystemOnePropertyTest | SystemOneBatchDecisionTest |
| 旧加密 Jev 迁移丢失状态或覆盖新显式协议 | DecisionMigrationPropertyTest | DecisionSettingsTest |
| Poco-only state 应为字符串，节点抽样不得宣称完整 | GameCasePropertyTest | GameTestToolsTest / GameTestRunnerTest |
| 参数占位符 Android 正则不兼容或递归/转义替换 | GameCasePropertyTest / RegexPortabilityTest | GameTestReuseTest |
| 主屏回放和跨用户/未拥有虚拟屏输入 | GameReplayRoutePropertyTest / GameRecorderPropertyTest | GameReplayRouteTest / GamePlaybackMonitorTest |
| 录制的旋转、SYN_REPORT 和指针生命周期 | GameRecorderPropertyTest / GameInvariantPropertyTest | GameRecordingTest / GameTimelineTest |
| 重复帧和启动前帧被当作新观察 | GameInvariantPropertyTest / FrameFreshnessPropertyTest | FrameFreshnessTest / GameRealtimeTest |
| 旋转后逻辑尺寸或预览比例不一致 | DisplayFrameGeometryPropertyTest | DisplayFrameGeometryTest |
| 同哈希异画面触发旧云端动作 | GameInvariantPropertyTest / GameAsyncDecisionPropertyTest | 本次构造的碰撞反例 |
| 数组外部改写使快照和缓存指纹失效 | GameInvariantPropertyTest | 本次可变数组反例 |
| 未确认、目标/尺寸不符和歧义规则误执行 | GameInvariantPropertyTest | GameLocalRealtimeTest |
| 云端结果过期或被本地场景恢复替代 | GameAsyncDecisionPropertyTest | GameLocalRealtimeTest |
| 旧命令、过期命令、关闭会话续约 | GameInvariantPropertyTest / GameMailboxModelCheckTest | GameControlTest |
| 连续多指释放、输入失败和目标丢失 | GameInvariantPropertyTest | GameControlTest |
| 停止闭锁、某停止回调异常阻断其他运行 | GameAndroidInvariantPropertyTest | GameRunControlsTest |
| 非所有者释放、嵌套运行争用 | GameAndroidInvariantPropertyTest | GameSessionGateTest |
| 输入确认被当成游戏成功，缺失耗时记为零 | GameInvariantPropertyTest | GameTestRunnerTest / GameLocalRealtimeTest |
| 反馈必须是输入后的独立观察 | GameInvariantPropertyTest | GameLocalRealtimeTest |
| Shizuku 遗漏新 AIDL 转发或返回内层 Binder | ShizukuDelegationTest（完整方法集合契约） | APK 编译与委托字节码检查 |
| 固化用例起始条件、失败断言、部分输入禁止接管 | 既有定向回归；尚未新增生成属性 | GameTestRunnerTest / GameTestReuseTest |
| 设置页退出中断回放、首帧重试、配置变更 | 既有定向回归；设备层仍需验收 | GamePlaybackMonitorTest / GameTestStoreTest |
| Windows loopback、文档/长任务测试夹具修正 | 既有定向回归；不改变生产网络策略 | DecisionSettingsTest / ReadmePresetsTest / 长任务与文档测试 |

完整可达 Git 历史有 1142 个提交。按显式 fix/repair/修复标题筛出 **242 个候选修复提交**，其中 173 个在当时改过测试。逐项源码/测试路径在 `LXGAMEQA_HISTORICAL_FIX_CATALOG.json`。标题筛选不是完整 Bug 清单，同一提交可能修多个 Bug，也可能只改测试或翻译；不能据此宣称“所有历史 Bug 均已转为属性测试”。清单显式保留未做语义映射的项，本次表格覆盖游戏控制及其关联的重点缺陷。

## 隐含不变量：范围、证明与反例

### 失配提前退出的数学论证

固定 N=256、D=N×3×255。完整分数 S=min(1−E/D,(N−M)/N)，E 是所有像素三通道绝对误差之和，M 是最大通道误差超过 32 的像素数。处理任意前缀时 e≤E、m≤M，因为剩余贡献非负。因此 S≤min(1−e/D,(N−m)/N)。此前缀上界严格小于阈值 t 时，完整评分必不匹配；等于阈值时继续，避免漏掉边界命中。

整数 E 的最大值为 195840，精确落在 Long 范围内；N 是 2 的幂，计数比例可精确表示。浮点减法/除法在该非负有限域内保持单调。生成测试用原算法的完整评分对照缓存、提前退出和紧邻阈值，包含尺寸变化。数学论证针对有效 256 样本模板和该评分函数，不证明其能够理解真实游戏语义。

### 单遍前两名的归纳论证

扫描 k 个已达到各自阈值的候选后，best 是其中最大得分，second 是去掉选中 best 后的最大得分。新增候选大于 best 时旧 best 成为 second；否则只可能提升 second。由 k=0 的空集合开始，归纳到所有候选，得到与稳定降序列表相同的前两名得分和同分首项；随后仍用原有严格小于 0.03 的歧义规则。该论证假定得分有限且非负，配置和 RGB 校验提供这个前提。

### 有界穷举与工程属性

| 不变量 | 证据及边界 |
| --- | --- |
| Mailbox 只有一个待消费命令；高水位不回退；拒绝不改状态；关闭不可恢复 | `GameMailboxModelCheckTest` 穷举序号 1…3、wrong-owner、expired、take、close 的全部 11 个可达抽象状态和 77 条转移，并对照真实实现。只证明这个有限抽象；生成长轨迹补充更大输入空间，不能替代任意时钟/并发证明。 |
| 每个动作来自严格递增的帧 | 时间戳高水位逻辑与生成属性；真实帧生产者、时钟来源由 Android 负责。 |
| 视觉快照不可被调用方数组改写 | 防御复制和生成碰撞/变异测试。第三方库内部内存安全不在证明范围。 |
| 云端动作绑定原始帧，不按返回时刻重标时间 | 有效源帧寿命、完整内容比较、生成异步调度和旧回归。模型返回正确性未证明。 |
| 截图不能跨越启动边界或未授权目标 | 纯时间戳/用户/路由属性及既有访问检查；实际 Binder/Surface 行为需设备验收。 |
| 租约到期、取消、输入失败后必须尝试释放 | 生成触摸轨迹和异常路径。释放成功取决于注入器和系统；released=false 保持可见。 |
| 已停控制不被 AI 解锁，其他所有者不能抢占 | 停止闭锁与所有权属性。全部线程交错尚未做无界并发证明。 |
| 旧录制最多三指，实时控制最多四指；UP 带齐当时所有指针 | 独立指针模型与生成测试。Android MotionEvent 和游戏接受输入仍需运行验证。 |
| 缺失反馈不能替代游戏成功；报告/队列容量有界 | 生成计时、保留量和缺失值属性；用例断言仍是独立通道。 |
| Shizuku 和内置助手具有相同 AIDL 方法契约 | 编译器委托、完整反射方法集合和构造器检查；销毁拦截及权限门继续使用原实现。 |
| 物理游戏响应 P95<200ms、任务成功率不降、低温稳定运行 | **未验证**。桌面微基准和模拟时钟不能证明这些目标。 |

发现并修复了三个反例：①数组 `[n,31,…]` 与 `[n+1,0,…]` 可有相同 contentHashCode；旧实现仅比较哈希便可能接受旧云端判断。②稳定确认后的重复时间戳能再次返回匹配。③一个人工停止回调抛异常会中断其余回调。还发现“快照不可变”的原注释只是一项约定，构造和公开数组都能被改写；本次用防御复制建立实现边界。上述都纳入可重放测试。

项目/技能中其他 List 仍有 Kotlin 只读接口不等于深度不可变的约定；未宣称全仓内存对象均不可变。生产者真实时钟、Android 用户身份、Binder 生存期和硬件输入也依赖平台前提，不能在 JVM 中形式化证明所有条件。

### Z3 可复现证明义务

`tools/assurance/prove_game_invariants.py` 在隔离的 Z3 4.13.4 环境中检查 **4 个 UNSAT 证明义务及 1 个 SAT 反例**：失配提前退出、前两名更新归纳步、Java 32位哈希碰撞族，以及本地命令不得超过帧/会话截止时间。每项导出 SMT-LIB、证明文本和 SHA-256，再在新求解器中重放。碰撞反例为 `[0,31]` 与 `[1,0]` 的不同数组前缀。

在隔离 Python 环境中安装 `tools/assurance/requirements.txt`，运行：

```powershell
python tools/assurance/prove_game_invariants.py --out <证据目录>
```

证明针对显式数学模型，依赖 Z3 的正确性；没有把整个 Kotlin 程序自动翻译为模型，也没有使用独立可信内核检查全部证明。评分证明使用精确整数/有理数；IEEE-754 边界由单调性分析及对照测试补充。Long 截止时间证明要求时钟非负、单调，且离最大值至少 60000ms。真实 Binder、屏幕合成、线程交错和游戏行为不在证明范围。未知求解结果会报失败，不能当作证明通过。求解器和基准代码都不进入 APK。

## 性能证据及复现

```powershell
.\gradlew.bat :core:gamePerformanceCheck -PbenchmarkOutput=game-performance.json
```

基准源集 `gamePerformance` 保存基线评分/选择函数，只用于开发机执行，**不进入 APK**。先预热 10 轮，再交替测量 15 轮，输出每批平均每操作纳秒和完整批次列表；P95 是批平均值的分位数，不能当作逐操作或端到端 P95。使用固定 640×360 合成 RGB 和最多 32 条规则，无真实游戏、GPU、Binder 或网络测量。

首轮本机结果：32 条失配模板约 **102.5×**；31 条失配加 1 条命中约 **83.6×**；32 条无关目标约 **240.1×**；单条精确匹配约 **6.0×**。同一不可变帧的重复指纹查询因缓存避免 O(像素数) 扫描，约 29746×；这是重复查询，首次指纹仍为 O(像素数)。防御复制加首次指纹约为原仅指纹操作的 **1.92 倍耗时**，并非所有路径都变快。实际批次、耗时和 JVM 信息随交付报告保存。

本次没有移除访问/目标校验、降低原云端截图分辨率、跳过失败断言，或用定时心跳替代新鲜观察。性能收益主要来自重复坐标计算、临时集合、Regex 和无效模板扫描的消除。真实收益受模板数量、命中率、画面复制、平台调用和触摸节拍影响。

## 精简口径和未达成项

基线按 Git 跟踪的源码扩展名统计：生产源码 1173 个文件、196458 行；测试 1045 个文件、148801 行；工具/构建/示例 58 个文件、10495 行。资源、文档、第三方二进制和生成构建目录不计作生产代码。未发现完全相同的生产文件，不能把测试、隐藏功能、许可证或二进制删掉来凑比例。

人工维护的 Shizuku 转发文件 **277→76 行，减少 201 行/72.6%**。方法转发改由编译器生成，并非移除接口功能；APK 仍包含相应委托方法。最终生产源码净减少 **145 行/0.0738%**；测试净增加 648 行，工具/构建/示例净增加 214 行，全部统计源码合计净增加 717 行。**没有删除全仓一半，也没有证明删除一半仍能保留全部功能**。完整分组统计随交付保存。

新增 23 个 JUnit 检查，其中 20 个生成属性每个种子运行 25030 个样本，另有缩减器自测、有限模型检查和 AIDL 方法集合检查。

## 完整回归的实际结果

修改前核心套件：4157 项、56 失败、5 跳过；首次优化后：4170 项、同样 56 失败、5 跳过，失败名称集合完全相同。修复参数正则、游戏工具风险清单和提示词大小快照后，最终完整核心套件为 **4172 项、53 失败、5 跳过**。相比基线没有新增失败，原有三项失败已消失。不能把完整套件报告成全部通过。

完整 Android 宿主 JVM 套件为 3059 项、84 失败、5 跳过；基线生产代码使用相同的数值 loopback/有界等待测试夹具复核，为 3051 项、同样 84 失败、5 跳过，失败名称集合完全相同。测试夹具改动保留代理、重定向和失败清理断言，不修改生产网络策略。剩余失败涉及本机 POSIX、符号链接和既有环境契约，保留原测试及错误证据。

相关游戏、决策、帧新鲜度、尺寸、委托、文档与下载夹具回归独立运行并通过。3980 条资源、12 种 UI 语言的资源键和占位符检查通过。精确的测试计数、完整失败集、基线比较、基准原始批次和数学模型证据随交付保存；相关回归通过不能替代全部平台功能验收。

设备验收由用户完成。本版尚不能声称整个 APK 快 100 倍、所有历史 Bug 已转换、所有隐含不变量已证明或真实游戏 P95 达标。报告分别列出已实现、有限模型验证、生成属性和仍待验证的范围。
