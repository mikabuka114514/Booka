# Booka 性能优化实施计划（PERFORMANCE_OPTIMIZATION_PLAN）

> 对应审计基准：`dev/main` @ `fe1c337876260dab0d316716933882893a925c82`。
> **本阶段只交付计划，不执行任何代码修改**。后续任何阶段进入编码前，必须获得用户明确授权；任何构建或测试执行也必须获得用户明确授权（遵守用户偏好：未明确要求不构建、不改版本号、不安装真机；并严禁触发历史 GitHub Actions `unit-tests` Job）。

---

## 1. 路线总原则与不可逾越的业务保护红线

### 1.1 优化原则

1. **优先低风险、高收益，不无证据大规模重写**：不引入 Hilt 等新框架，不做全量 Clean Architecture 换血，不为了架构美观拆几十个 Gradle 模块。只做能直接减少 IPC、正则编译、JSON 解析、重复 SQL 与主线程 fsync 的窄切口改造。
2. **按优先级分批独立交付**：每个 P 阶段内再拆成可独立合并、独立回滚的小 PR（或独立本地提交），严禁把“改去重 + 改索引 + 重写渠道 Parser”塞进一个大提交导致无法定位回归。
3. **先补测试护栏，再动热路径**：特别是 PERF-002、PERF-003、PERF-021、PERF-004——当前 940 个纯 JVM 单测几乎没有覆盖 Service 内的去重状态机和事务内合并逻辑，改它们之前必须先写出能复现 Bug 的红灯测试。
4. **不修改数据库用户数据结构（除非专门评审迁移）**：P0/P1 大部分任务不改表结构；唯一涉及索引精简的任务（PERF-012）必须作为独立 Room Migration（v48→v49）批次，附带 schema JSON 导出与 `MigrationTestHelper` 测试，且绝不使用 destructive migration 丢用户数据。
5. **性能收益以实测为准**：每项优化合并前记录基线数据（`PERFORMANCE_BASELINE.md`），合并后使用同设备、同场景、同迭代次数复测，填入对比表；未实测前收益栏一律写 `待验证`。

### 1.2 业务保护硬红线（所有 PR 必须逐条签署核对）

- **必须保留每笔自动识别交易的用户确认弹窗**：严格以当前真实源码为准——实时入口（无障碍、通知、短信、截图/小爱实时识别）一律产出 `CONFIRM_POPUP` 让用户决定，**绝不改成静默入账**（**严禁按 `AGENTS.md` 中已过时的“≥0.85 静默入账”描述去改代码**；非实时用户主动发起的草稿/导入流程保持其原有业务交互，也不在本次性能优化中改变其确认语义）。
- **保护全部支付来源识别**：微信支付、支付宝、拼多多、云闪付、银行卡短信、其他支付应用（抖音/美团/京东/淘宝/通义/银行 App 等）。
- **保护全部关键字段准确率**：商户名称、交易金额（含立减/优惠/折扣后实付与 0 元抵扣禁入规则）、交易时间（含精度）、支付方式/资产账户、自动分类、重复交易去重。
- **绝不因优化导致**：金额错配/被其他规则覆盖、商户名错抓、时间错算、立减优惠丢失、支付方式错配、交易重复入账、交易漏记、规则匹配准确率下降、无障碍服务失效或敏感页信息泄露。
- **回归底线指标**：所有既有黄金集与回放测试（`CategoryGoldenSetEvaluationTest`、`ReplayEvaluationTest` 及金额/状态/时间/立减专项单测）必须 100% 通过；同时新增下文规定的去重/防漏记/回收配对测试 100% 通过。

---

## 2. 优先级阶段定义与任务映射

| 阶段 | 定义 | 包含任务（括号内为解决的 PERF 编号） | 前置依赖 |
| --- | --- | --- | --- |
| **前置护栏（G0）** | 测试护栏与文档事实校准 | 补去重/保存事务/快照回收的可测试抽象与红灯测试；修订 `AGENTS.md` 误导性描述（经授权） | 用户授权写测试与文档 |
| **P0** | 严重问题修复（ANR/崩溃/泄漏/账务数据丢失） | P0-1 保存事务模糊合并治理（PERF-003）；P0-2 跨来源误杀与队列稳定键联动重构（PERF-002 + PERF-021）；P0-3 节点回收、递归封顶与敏感页异常语义/主线程 DB 阻塞治理（PERF-004 + PERF-001/006 的 ANR 红线子集） | G0 |
| **P1** | 明显性能瓶颈（高严重度 CPU/内存/队列/IO） | P1-1 共享页面快照与扫描链路轻量化+路由预筛（PERF-001 剩余主体 + PERF-005）；P1-2 账户识别统一与快照缓存（PERF-006）；P1-3 自定义规则引擎编译与预算（PERF-007）；P1-4 恢复存储与指纹 IO 移出主线程（PERF-008）；P1-5 引擎快慢队列分离与去 reserve 空转（PERF-009）；P1-6 分类规则缓存与去模型逆转换（PERF-010）；P1-7 WebDAV 流式打包与网络栈收敛（PERF-011，开关开启场景） | P0 完成并稳定 |
| **P2** | 高频路径优化（UI/DB 读写/小组件/日志/后台） | P2-1 数据库索引精简与核心 SQL 轻量化+口径对齐（PERF-012，独立 Room 迁移）；P2-2 全表 LiveData 订阅收敛与首页窗口/缓存优化（PERF-013、PERF-014）；P2-3 明细逐行虚拟化与统计页同源聚合（PERF-015）；P2-4 导入规则批处理与索引紧凑化（PERF-016）；P2-5 保活通知合并与冗余悬浮窗清理（PERF-017）；P2-6 后台 Worker/闹钟幂等调度与裸线程收敛（PERF-018）；P2-7 日志追加写/原子替换与开关守卫（PERF-019）；P2-8 小组件统一事件快照刷新（PERF-020） | P0/P1 稳定（P2 内部子任务互相独立可并行排期） |
| **P3** | 架构与代码质量优化 | P3-1 保存/确认值对象 Builder 封装收敛重载与死代码清理（PERF-025、PERF-016 陷阱方法）；P3-2 确认与持久化从 Service 抽离到独立 Manager/Writer 改善可测性；P3-3 冷启动与 Baseline Profile、样式注入去重（PERF-022）；P3-4 外围默认关闭子系统（截图观察器合并 PERF-023、MCP 监听退出与注释 PERF-024）；P3-5 确认无反射后按渠道纯剪切拆分 Handler 文件（结构治理，性能直接收益小） | P1/P2 完成，回归基线完备 |
| **P4** | 长期性能维护和自动化监控 | 建立本地 Macrobenchmark + Baseline Profile 生成与回归流程；建立隔离数据库 SQL `EXPLAIN` 清单与 1k/10k/50k 压测套件；Perfetto/Battery Historian 定期体检；在取得用户授权前**绝不**接入现有 CI 或替换/触发 `unit-tests` 工作流 | 持续进行（方案见 P4） |

---

## 3. 前置护栏 G0：先让高危代码“可测、有测试盯着”

### 任务 G0-1：去重/保存/队列逻辑的可测性拆分与红灯测试（不改行为）

- **解决什么问题**：当前 `openConfirmPopup`、保存事务合并、`AutoTrackConfirmQueue` 去重都绑在 `SelectToSpeakService` 静态方法和 Android Service 实例上，纯 JVM 单测无法覆盖，导致 940 个单测全部绿灯的情况下 `PERF-002/003/021` 三个漏记/吞单问题长期存在。
- **为什么要修改**：不改可测性就直接改去重，等于盲改核心财务安全逻辑；必须把“键生成 + 队列合并 + 抑制决策”抽成不依赖 Android 的纯 Java/Kotlin 类。
- **修改哪些文件**（后续编码阶段执行）：
  - 新增纯逻辑类（位置建议 `app/src/main/java/com/example/budgetapp/util/autotrack/dedup/ConfirmDedupPolicy.kt`）：输入候选字段（包名、金额分、type、商户、订单号、账单时间、visitId、来源文本、当前时间戳），输出决策 `ShowNow(bizKey)` / `MergeIntoActive(bizKey)` / `Enqueue(item)` / `DropExactDuplicate(reason)`；内部维护有界 Map（用传入 `now: Long` 时钟参数而非内部硬调 `System.currentTimeMillis()`，方便测试虚拟时间）。
  - `SelectToSpeakService` 中 `openConfirmPopup` 暂时**先保持原逻辑**（本任务只抽新类+写针对新类期望行为的测试，再在第 2 步替换接入时启用），或者在分支中先把新类接入并在测试环境跑出“现行行为 vs 期望保护行为”的红灯用例证明 PERF-002/003 真实存在。
  - 新增 JVM 测试文件：`app/src/test/java/com/example/budgetapp/dedup/ConfirmDedupPolicyTest.java`、`app/src/androidTest/java/com/example/budgetapp/database/TransactionSaveIsolationTest.java`（仪器测试，使用 `Room.inMemoryDatabaseBuilder` 隔离测试库，**禁止碰真机生产数据库**）。
- **修改前后的行为差异**：纯新增测试与纯函数类（尚未替换生产路径时）行为零变化；接入替换属于下一步 P0-2。
- **是否影响业务功能**：G0 仅加护栏不改线上行为。
- **是否影响兼容性**：不影响（不改数据表、不改 SharedPreferences key 格式；后续如果队列快照内部 JSON 增 `bizKey` 字段需向后兼容解析缺省值）。
- **如何测试**：在隔离测试库复现三个场景并确认红灯（即复现现有缺陷）：①120 秒内同额不同商户两笔只弹一个（漏弹）；②保存 ±3 分钟内同额不同商户两笔后表里只有 1 行（漏记）；③倒计时文本变化导致同单号队列项重复（若被 120s 挡住则证明测试场景模拟了绕过粗键或独立键测试）。
- **如何回滚**：未接入生产或新类无调用，回滚即删除新增测试/类文件，零风险。

### 任务 G0-2：校准 `AGENTS.md` 中危险的过时契约

- **解决什么问题**：`AGENTS.md` 写“≥0.85 静默入账”、“统一走 AssetAccountRules”、“isDuplicateTransaction”、“Java 8”，与真实代码不符（PERF-025）。
- **为什么要修改**：防止后续开发者或 AI 按文档给实时识别加静默入账或改错去重类名。
- **修改哪些文件**：`AGENTS.md`（仅相关段落，不动其他章节）。
- **修改前后的行为差异**：仅文档描述变化，代码运行行为完全不变。
- **是否影响业务功能**：否。**是否影响兼容性**：否。
- **如何测试**：逐条对照 `PERFORMANCE_ARCHITECTURE.md` 第 10 节表格核查文档与源码符号一致（Grep 验证符号存在）。
- **如何回滚**：`git checkout -- AGENTS.md`（需用户授权执行 git 操作）。
- **执行时机**：需用户单独授权修改文档（本阶段审计不改动它）。

---

## 4. P0：严重问题修复

### OPT-P0-1：移除保存事务内的模糊自动合并，消除确认账单被吞与写事务慢查询

- **对应问题**：`PERF-003`（严重）、部分关联 `PERF-012`
- **解决什么问题**：用户点确认保存的真实同额账单被 `TransactionDedupEngine` 在 ±3 分钟内按同 `type`+同金额自动合并进旧记录、跳过插入和资产余额变动，却仍回调 `onSaved` 关窗；同时 `findPotentialDuplicatesSync` SQL 无 `LIMIT` 且索引失配在写事务中扫大量行。
- **为什么要修改**：这直接造成财务账单漏记和账户余额不扣款/不入账（数据丢失），属于最高优先级的账务正确性红线问题；写事务内扫描大量账单行也显著拖慢保存并加剧数据库锁竞争。
- **修改哪些文件**：
  - `app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`（`persistTransactionSyncInternal` 的 3079–3117 事务块：移除自动 `TransactionDedupEngine.tryMergeAutoDuplicateSync` 合并分支，只保留基于 `fingerprint` 的 Room 精确指纹幂等 `isPersistedDuplicate` → 抛 `DuplicateFingerprintException` → 走已有 `onDuplicate` 回调）。
  - `app/src/main/java/com/example/budgetapp/util/TransactionDedupEngine.kt`：把 `tryMergeAutoDuplicateSync` 改名为/收窄为仅供“重复账单清理工具”在用户明确确认合并后调用的方法（或保留原方法名但标 `@Deprecated` 且不再被保存路径调用）；移除其中的 `WidgetUtils.updateAllWidgets` 与 `triggerAutoUploadIfEnabled` 直接副作用（交由统一保存后钩子处理）。
  - `app/src/main/java/com/example/budgetapp/database/TransactionDao.java`：保留 `findPotentialDuplicatesSync` 供手动重复清理工具使用，但为其补 `isSettled = 1` 与候选过滤（或新增 `findManualDedupCandidatesSync` 明确查询），自动保存路径不再调用它。
- **修改前后的行为差异**：
  - **前**：用户在 6 分钟跨度内确认两笔同额同方向账单，第二笔被合并进第一笔、不新增行、不改资产余额，同时弹“已拦截重复账单”Toast 并触发 `onSaved` 关闭确认窗。
  - **后**：用户确认的两笔真实账单（各自指纹不同）都会作为新行插入、各自正确增减一次资产余额，弹窗正常关闭；只有**精确指纹相同**（同一笔跨通道重复提交/重复点击）才走 `onDuplicate` 提示并保证只落库一次。
- **是否影响业务功能**：改变的是“错误自动合并”这一缺陷行为；正常防重复入账能力**不下降**——同一笔的跨通道重复由 `TransactionFingerprintStore` 精确指纹 + PERF-002 队列合并拦住。不删除任何现有手动查重功能，不影响自动分类、资产计算或确认弹窗展示。
- **是否影响兼容性**：**完全兼容**。不改数据库表结构、不改 Room 版本、不改指纹存储格式。所有现有账单数据不受影响。
- **如何测试**：
  1. `androidTest` 隔离内存库测试：
     - 1 分钟内保存两笔金额都是 20 元、分类/商户不同（且无共同订单号）的支出 → 断言表行数 = 2、两笔资产扣款都生效、`onSaved` 各回调一次、无 `onDuplicate`。
     - 同一精确指纹连续提交两次（模拟双击/两通道同时落库）→ 断言表行数只增加 1、资产只变动一次、第二次回调 `onDuplicate`。
  2. 在 1,000 / 10,000 / 50,000 条预置账单下测量保存事务 P95 耗时，确认不再执行 `findPotentialDuplicatesSync`（查询拦截器计数为 0）。
  3. 既有去重相关 JVM 单测全部通过（若某些旧单测断言了“±3min 自动合并”，需先审视该测试是否锁死了错误产品行为并与用户确认更新测试期望——绝不为了让测试过而保留吞单逻辑）。
- **如何回滚**：该改动集中在事务内十余行分支，可通过 `git revert` 单个提交独立回滚；若回滚后仍需防跨通道重复，用 PERF-002 的精确指纹层承担，不动用户已保存的任何账单数据（回滚不会破坏已写入的数据，因为表结构未变）。

---

### OPT-P0-2：联动重构跨来源误杀去重、队列稳定业务键与同页抑制 Map（PERF-002 + PERF-021 必须同一批次交付）

- **对应问题**：`PERF-002`（严重漏记）+ `PERF-021`（被粗键掩盖的队列抖动/重复入队）
- **解决什么问题**：
  - 120 秒 `amountCents|type` 跨来源粗键和入队即记账导致连续真实同额交易被静默丢弃；
  - Engine 出队后才按 `raw.hashCode()` 做 30s 拦截，通知层独立 60s `pkg|title|body` 拦截同模板同额通知；
  - 队列判等依赖含 `sourceText.hashCode()` 的 `promptSig`（倒计时变化即失效），同页抑制只存单值会被 A/B 页覆盖。
- **为什么要修改**：三层粗去重（L2/L3 + 通知本地）都在用粗糙启发式替代精确指纹，牺牲了“不漏记”；而单删粗键会让 `textHash` 抖动立刻变成重复弹窗刷屏。**必须作为一个原子变更同时替换粗键、修好队列业务键，并用统一精确指纹做底。**
- **修改哪些文件**：
  - 新增 `app/src/main/java/com/example/budgetapp/util/autotrack/dedup/ConfirmDedupPolicy.kt`（在 G0 已建基础上实现正式算法）。
  - `app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`：
    - `openConfirmPopup`（2612–2681）：删除 `amountCents|type` 的 `crossSourceKey` 直接 return 丢弃逻辑（及 `rememberCrossSourcePrompt` 入队即记）；把同页抑制改为有界 LRU Map（容量 32、TTL 10 分钟）按稳定 `bizKey` 判断；
    - 队列与 Active 弹窗合并改用 G0 的稳定 `bizKey`；入队命中同 `bizKey` 时静默合并更新字段，不再每次弹 Toast；
    - `deliverUnifiedBill` 与 `openConfirmPopup` 的 `promptSig` 重复计算合并为一次（顺带小优化）。
  - `app/src/main/java/com/example/budgetapp/util/autotrack/AutoTrackConfirmQueue.java`：队列项显式携带 `bizKey` 字段，`contains`/`findByBizKey` 按 `bizKey` 查重合并；反序列化旧恢复快照若无 `bizKey` 字段则按金额+方向+时间等回退构造保证向后兼容。
  - `app/src/main/java/com/example/budgetapp/util/autotrack/AutoTrackConfirmRecoveryStore.java`：快照序列化模型兼容新增字段（Gson 缺省 null 兼容），**版本号不强制打断旧快照恢复**。
  - `app/src/main/java/com/example/budgetapp/automation/AutoAccountingEngine.java`：`claimRecentRequest` 从“worker 出队后按 `raw.hashCode()` 判 30s”改为在 `processAsync` 入队前按 `sourceKind + "|" + raw`（完整字符串 equals，或 hash+equals）判 inflight，不再在出队后误杀已排队的真实同文本新交易；对同 `sourceKind` 完全同文本的拦截窗口从 30s 收紧到“仅在当前有未完成处理/Active 弹窗同键时合并”（具体键规则与队列 `bizKey` 共用一套，绝不在 Engine 里单独维护另一套 30 秒粗规则）。
  - `app/src/main/java/com/example/budgetapp/service/PaymentNotificationListenerService.java`：删除/收敛本地 60s `pkg|title|body` 丢弃逻辑（改为仅对同一 `notification.key` 且 postTime 相差 <2s 的系统重复回调做防抖），跨来源判重统一交给 Engine/指纹层。
- **修改前后的行为差异**：
  - **前**：同金额同方向交易在 120 秒内（无论商户、无论哪个 App、哪怕上一笔取消了弹窗）都可能被静默丢弃；同通知模板 60 秒内第二笔被吞。
  - **后**：
    - 跨通道同时上报**同一笔**（相同订单号，或规范化商户+金额+方向在极短跨源窗口如 ±5~10 秒内同时到达且正在同一确认流程中）→ 合并为一个确认项；
    - 用户在两个不同店/不同 App 各消费 20 元（间隔 5 秒）→ **两笔都正常弹确认窗**；
    - 用户取消了一笔 20 元确认窗，10 秒后又真实支付一笔 20 元 → **正常弹确认窗**（已保存账单的重复拦截交给指纹库，未保存取消过的交易不写入已落库指纹）；
    - 含倒计时刷新的账单页持续触发识别回调 → 屏幕上只保留一个确认弹窗，队列中该交易最多 1 项。
- **是否影响业务功能**：只强化“不错漏真实交易、不重复骚扰弹窗”；所有渠道字段提取规则、金额时间解析逻辑完全不动；**实时识别仍然 100% 弹确认窗，绝不静默入账**。
- **是否影响兼容性**：
  - 不修改数据库表结构与版本；
  - 恢复快照 JSON 增加可选字段 Gson 向后兼容（旧版本 App 读新快照若多未知字段，Gson 默认忽略未知字段也兼容，双向兼容）；
  - `lastPromptSignature` 旧 SP 键可以保留只读迁移或弃用（弃用后重启不再靠单值抑制，改由 Room 已落库指纹兜底已保存交易，未保存交易重启后允许重新弹窗让用户确认——符合“不漏记”原则）。
- **如何测试**（必须全部通过后合入）：
  1. 纯 JVM `ConfirmDedupPolicyTest`（虚拟时钟 `now` 参数驱动，零 Android 依赖，可在本地 JVM 跑）覆盖至少 12 个场景矩阵：
     - 同额同方向不同商户、间隔 2 秒/30 秒/3 分钟 → 各自产出确认项；
     - 同额同商户（不同订单号或时间字段不同）间隔 20 秒 → 两笔都弹；
     - 同一订单号跨来源包（如微信支付完成页 + 银行 App 扣款通知带同单号或同账户关联指纹）→ 合并为 1 项；
     - 用户取消第一笔后 5 秒来第二笔同额 → 弹；
     - 倒计时 60 次文本微变同一账单 → 队列始终只有 1 项；
     - A 页弹窗最小化 → B 页弹窗 → 再回 A 页扫描 → A 不重复刷屏、B 不丢失；
     - 队列容量上限 100 时不同 `bizKey` 不会被同键副本挤掉。
  2. `androidTest` 隔离环境端到端：并发模拟无障碍+通知两路投递同一笔带单号交易与两笔无单号同额交易，验证最终弹窗/队列行为符合预期，且用户确认后落库条数准确、资产只扣一次。
  3. 回归 `TransactionFingerprintStore` 相关既有测试、`AutoTrackFourDefensesTest` 等。
- **如何回滚**：
  - 本变更封装在独立提交中，支持 `git revert` 整体回滚（恢复旧的去重逻辑）；
  - 为降低线上回滚风险，实现时加一个**内部配置开关（默认开启新策略，可在设置调试项或本地 SP 回退旧策略用于紧急 A/B 验证，稳定 2~3 个版本后删除旧路径）**，回滚代码时若 SP 有新增可选字段 Gson 自动忽略，无兼容性残留。

---

### OPT-P0-3：无障碍节点生命周期治理、递归深度封顶与敏感页/主线程阻塞 ANR 红线治理

- **对应问题**：`PERF-004`（严重）+ `PERF-001` 中的敏感页异常误中止与递归崩溃点 + `PERF-006` 中主线程调用 `matchAsset` latch 阻塞的最高危路径（只先切掉主线程阻塞红线，账户缓存重构在 P1-2 做）。
- **解决什么问题**：节点对象大面积不回收、无深度上限递归可触发 `StackOverflowError` 主线程崩溃；`SensitivePageGuard` 把节点瞬时读取异常当敏感页导致漏识别；开启自动资产匹配后主线程循环 `CountDownLatch` 等数据库可卡死。
- **为什么要修改**：消除崩溃路径与长期运行后无障碍节点资源耗尽，保证“后台无障碍服务长期可靠”的底线。
- **修改哪些文件**：
  - `SelectToSpeakService.java`：
    - `scanRunnable`（377–488）、`resumeTrailingScanAfterUnifiedPipeline`（1673–1684）、`finishUnifiedParse` OCR 校验内 root（1510/1611）：所有通过 `pickBestRoot()` 或 `getRootInActiveWindow()` 获取的 root 统一用 `try { ... } finally { safeRecycle(root) }` 管理；
    - `collectVisibleNodeTexts`（359–375）改为**带深度和总访问节点上限的迭代栈遍历**（`maxDepth=32`、`maxVisited=800`、`maxLines=200`），遍历过程不保留节点引用，每次取完需要的 `text` 后立即安全回收临时 child（root 由调用者回收）；迭代消除 `StackOverflowError`；
    - `flattenNodes` / `flattenNodesBounded`：先维持返回 `List<AccessibilityNodeInfo>` 签名以减少一次性改动面，但把所有 28 个调用方法的 `allNodes` 消费包在 **`try { ... } finally { recycleAllExcept(allNodes, rootNode) }`** 中——列表内按对象 identity 去重后，**除了 root 以外的每个子节点统一在方法结束时回收**（绝不提前在递归中回收，避免后续 Handler 读列表时报错）；
    - `tryCustomA11yRules` 内 `AutoAssetManager.matchAsset`（709 行）及 `scanAndAnalyzeBounded`（1981 行）：**主线程禁止调用任何带 `CountDownLatch` 查库的 `matchAsset`**——短期过渡方案：在主线程调用点改为只匹配内存用户规则（不调数据库模糊匹配），资产模糊匹配延后到 Engine 后台线程的 `DecisionEngine` 中统一做（Engine 本来就会做资产决策，主线程提前做既慢又重复）；同时删除 715 行传空字符串 `""` 的无效 `matchAsset` 调用。
  - `SensitivePageGuard.java`：
    - 区分 `GuardResult`：`EXPLICIT_SENSITIVE`（明确 `isPassword=true`、安全键盘/密码输入类名、或已成功读出的敏感词命中）与 `READ_ERROR`（普通子节点 `IllegalStateException`/`SecurityException` 读取失败）与 `CLEAR`；
    - `EXPLICIT_SENSITIVE` 行为完全不变（立即中止、不写任何解析日志、保护密码页）；
    - `READ_ERROR` 策略：**如果是敏感关键词匹配所必需的 text/desc 在含可编辑输入框（`isEditable`）的节点上读取失败，保守起见仍然跳过本次识别（fail-safe 返回“本次暂不处理”状态但不调用 `markEntryPageSeen`、不进入长冷却）**；对于普通非输入控件节点属性读取异常，跳过该子树继续扫描其余节点，不再把整页误判为“敏感页面”而触发 10 秒级访问去抖或写敏感日志。**注意：跳过本次识别（返回暂不扫描）与判定为敏感页必须区分返回值，避免误触 `PaymentVisitTracker.markEntryPageSeen`！**
  - 新建轻量工具类 `util/autotrack/NodeRecycleUtils.java`（`safeRecycle(node)` 内部 try-catch Throwable 防 API 差异抛异常，以及 `recycleChildren(Collection, rootToKeep)`）。
  - `A11yRuleEngine.kt`：`traverse`（91–104）在递归处理完每个 `child` 后 `finally { child.recycle() }`（用 `runCatching` 包裹兼容 API 33+ 废弃标记），因为 `CapturedNode` 只存纯文本不引用节点。
- **修改前后的行为差异**：
  - **前**：节点不回收、深层容器可栈溢出崩溃、节点瞬时读失败被当敏感页跳过长冷却、主线程循环阻塞等 DB。
  - **后**：每个获取的子节点在消费完后被及时回收，root 由最外层 finally 回收；超深容器在深度 32/节点数 800 处安全截断返回已有文本；密码/验证码等显式敏感页拦截行为 100% 不变；瞬时节点失效仅“本次不处理”且不触发敏感页访问冷却，正常账单页下次事件能立即重试。
- **是否影响业务功能**：**不改变任何支付页面的字段提取规则**。需要重点测试的是“子节点统一在 Handler finally 回收”没有发生提前回收——所有字段读取都在 try 块内完成，finally 只在 `postConfirmWindow` 参数已拷贝成 String/int 纯值之后执行（Java String 已是不可变副本，回收节点后 String 内容完全保留）。
- **是否影响兼容性**：完全兼容（不改表、不改规则文件格式；`AccessibilityNodeInfo.recycle()` 在 minSdk 26 有效，API 33+ 已废弃调用也无副作用——对 API 33+ 可用 `Build.VERSION.SDK_INT < 33` 判断或直接调用，官方文档说明 API 33+ `recycle` 已是 no-op，直接调用兼容即可，无需版本分支）。
- **如何测试**：
  1. 静态配对检查脚本：统计修改后所有含 `flattenNodes`/`collectVisibleNodeTexts` 的方法，确保每个都有对应的回收路径。
  2. `androidTest`（API 26~30 模拟器或真机 + API 34 真机各一轮，需用户授权安装测试包）：使用测试辅助构造深层 `AccessibilityNodeInfo` mock/spy 或在隔离测试 App 内渲染深嵌套无文本容器（深度 200），触发无障碍扫描，断言：①无 `StackOverflowError`；②无 `IllegalStateException`（未提前回收）；③字段提取结果与不回收基线完全一致。
  3. `SensitivePageGuard` 单测/插桩测试：模拟节点 `getText()` 抛 `IllegalStateException`（节点已失效），断言不返回 `EXPLICIT_SENSITIVE`；模拟 `isPassword=true` 或类名含密码输入框，断言仍 100% 返回 `EXPLICIT_SENSITIVE` 且不写任何业务解析日志。
  4. 开启 `key_enable_auto_asset=true` 并在数据库繁忙时触发旧关键词/自定义规则扫描：Perfetto 验证主线程不存在 `LockSupport.park` / `CountDownLatch.await` 主线程阻塞。
- **如何回滚**：按子项拆成 3 个小提交：①节点回收与深度封顶；②敏感页结果区分；③主线程 `matchAsset` 调用剥离。每个提交可独立 `git revert` 而不牵连其他修复（特别是节点回收 ③若发现问题，回滚 ①也不影响 P0-1/P0-2 去重修复）。


---

## 5. P1：明显性能瓶颈

> P0 全部合入且回归测试稳定后再启动 P1。P1 内部建议顺序：P1-4 / P1-5 / P1-6（改动边界清晰、风险低、见效快）→ P1-2 / P1-3（规则与账户缓存）→ P1-1（共享快照与主链路瘦身，改动面最大但收益最高）→ P1-7（WebDAV 开启场景）。此处按逻辑依赖顺序编号列出。

### OPT-P1-1：单次共享页面快照 `PageSnapshot` + 全量预编译渠道正则 + 自定义规则前置与账单信号预筛

- **对应问题**：`PERF-001`（剩余主线程多轮遍历与正则编译主体）、`PERF-005`（统一管道无预筛、失败二次 parse、自定义规则被截断延后、异步回投缺页面类名校验）
- **解决什么问题**：同一轮扫描主线程重复遍历节点树 5~10 轮（数千次 Binder IPC）；渠道 Handler 循环内 `String.matches`/`Pattern.compile`；统一管道对非空文本一律 parse 且截断用户自定义规则，失败后最多 parse 两次，结果回主线程无 Activity 类名校验导致跨页迟到弹窗。
- **为什么要修改**：无障碍扫描是本项目最高频的核心链路，主线程 IPC 遍历和正则编译是卡顿、耗电与响应延迟的主来源；路由顺序错位导致用户自定义规则形同虚设。
- **修改哪些文件**：
  - 新增 `app/src/main/java/com/example/budgetapp/util/autotrack/PageSnapshot.java`（不可变纯数据对象）：包含节点条目数组（每项存 `text`、`contentDescription`、`viewId`、`className`、`depth`、父索引、`bounds` 或行序索引），**不持有任何 `AccessibilityNodeInfo` 引用**；同时提供按行文本视图 `rawLines`（text 行序列表）与 `cleanedLines`（清洗后行视图，延迟计算一次后缓存）以及全文拼接缓存 `fullText`（只拼一次）。提供 `PageSnapshot.capture(AccessibilityNodeInfo root)` 工厂：有界迭代 DFS（`maxDepth=32`、`maxVisited=800`、`maxRows=500`），遍历中每读完一个子节点字段立即回收该子节点，root 由调用方回收。
  - `SelectToSpeakService.java`：
    - `scanRunnable`：`pickBestRoot()` 获取 root 后在 `try` 中生成一次 `PageSnapshot` 并在 `finally` 回收 root；把 `snapshot` 传给敏感检测、渠道预筛、统一管道与自定义规则（敏感页检测为最高安全红线，仍在拿到 snapshot 最原始前若干节点时最先判断，或直接在快照上执行不触达任何节点对象——将 `SensitivePageGuard` 改为同时提供 `detectOnSnapshot(PageSnapshot)` 重载，保证检测到密码 hint/text 立即中止后续全部 Parser！**注意：快照采集时必须已经先跑显式密码控件快检或确保快照采集本身不触碰密码内容日志，绝不把密码节点文本写入日志**）；
    - 过渡期**不强行一次性改写全部 23 个渠道 Handler 的签名**：提供双轨接口——先给 `parserRegistry` 增加“按包名 + 轻量行信号快速预筛”层（利用各 Handler 已声明或 `ChannelRegistry` 已有的包名绑定、页面关键词/强特征预检跳过明显不匹配的 Handler），再按优先级分批（微信批、支付宝批、其他渠道批）将 Handler 内部 `flattenNodes`/`collectVisibleNodeTexts` 替换为基于 `snapshot` 的等价遍历（保持 Handler 输出字段与判定谓词不变）；
    - 调整同步路由顺序：`敏感页守卫 → 渠道专属 Parser（包名+轻量预筛后执行）→ 用户自定义规则（仅 `hasEnabledRuleForPackage` 为 true 时跑，基于快照匹配，命中即走确认弹窗）→ 通用统一管道（先做 `channel.hasBillSignal` / `BankDetailRules.isLikelyBankDetailPage` 轻量信号预筛，通过才 `submitUnifiedParse`）→ 旧关键词兜底`；
    - `submitUnifiedParse`：对确需分别看 text/value 的情况，改为在 `ParsedBill.Parser` 内一次抽取候选复用，**不再对整篇 `valueLines` 重跑第二次完整 `parse`**（或仅当 valueLines 中有首轮完全未出现的含数字候选行时才补扫该差集行）；
    - `finishUnifiedParse`：bill 有效准备 `deliverUnifiedBill` 前，加上与 OCR 分支（1508–1537）一致的**当前前台窗口包名 + Activity 类名一致性校验**（若当前窗口类名不可得，则退化为包名一致 + `visitTag` 未变化校验，不满足直接丢弃过期候选）；`resumeTrailingScanAfterUnifiedPipeline` 同样补 `capturedClassName` 比对。
    - 所有 `String.matches` 提取为类顶部 `private static final Pattern`（约 24 处）并改掉循环内 `Pattern.compile`（5953、6105、6603）；`getTextOrDescription`（2195–2203）改为 `CharSequence t = node.getText(); if (t != null) return t.toString();`；删除各 Handler 中 `x.getText() != null ? x.getText().toString()` 的双调写法；`MerchantRules.java:181` 的 `cleaned.matches(".*\\d.*")` 改为预编译 Pattern（`DIGIT_ANY = Pattern.compile("\\d")` 用 `.find()`，语义完全等价且免去全串匹配拷贝）。
  - `NodeTextCollector.java`：提供直接接收 `PageSnapshot` 生成 `Result` 的方法（保留原 `collect(root)` 接口委托以兼容未迁移调用方）。
- **修改前后的行为差异**：
  - **前**：每次扫描主线程重复遍历多轮；非账单页全量 parse 后失败才跑用户规则或 OCR；用户自定义规则被通用管道截断；切页后可能弹迟到的旧页确认窗。
  - **后**：单轮只做一次有界快照采集（节点立即回收）；密码/验证码显式敏感页依旧在解析前 100% 中止；已注册渠道 Parser 优先（不改变渠道专属准确性）→ 用户自定义规则优先于通用泛化解析（修复用户规则被截断）→ 非账单页被信号预筛挡在通用 `parse` 之外；解析完成回主线程时若用户已离开原页面则不弹迟到窗。**所有识别结果仍 100% 经过确认弹窗，绝不静默入账。**
- **是否影响业务功能**：**核心目标是业务识别准确率 100% 不下降**。风险点在于共享快照的行顺序/文本清洗是否与原 `NodeTextCollector`/`flattenNodes` 产出逐字一致——必须用第 7 节测试计划中的“快照 lines 等价测试”保证喂给 Parser 的文本序列与原先一致后才切换。用户自定义规则提前到通用解析之后、渠道专属之前属于修复“规则优先级不合理”（对非专属渠道页面用户规则生效更及时）；如果某页面原本被通用管道准确识别而用户规则写得很宽导致字段略少，可在测试期监测并通过“用户规则匹配后仍需通过基本字段完整性校验（如金额有效）”来兜底。
- **是否影响兼容性**：完全兼容（不改 DB schema、不改用户自定义规则 JSON 格式与文件存储格式、不改动 `ChannelRegistry` 规则定义内容）。无障碍 XML 配置保持不变（保留 `typeWindowContentChanged` 与全部 flags，不砍事件类型）。
- **如何测试**：
  1. 快照等价测试：取 200+ 真实回放节点树（微信/支付宝/拼多多/云闪付/银行/外卖/社交），比较旧 `collectBoth`/`collectVisibleNodeTexts` 输出文本行集合与新 `PageSnapshot` 对应视图，逐一核对差异并保证业务字段一致。
  2. 全量既有单测与回放测试（`ReplayEvaluationTest`、`CategoryGoldenSetEvaluationTest`、渠道字段单测、立减/优惠专项）通过率 100% 且字段准确率不低于基线。
  3. 非账单页预筛测试：美团外卖商家页、高德地图首页、微信聊天页样本验证 `submitUnifiedParse` 调用次数从每次扫描 1~2 次降为 0（或接近 0）。
  4. 跨页一致性测试：投递 parse 后模拟 Activity 类名切换，断言 `deliverUnifiedBill` 不被调用；Activity 未变时正常弹窗。
  5. Perfetto 实测 `scanRunnable` 主线程耗时 P50/P95/P99 与 Binder IPC 次数（填入 `PERFORMANCE_BASELINE.md` 对比表）。
- **如何回滚**：分 4 个独立 PR 交付：PR-A 正则常量预编译与 `getText` 单读（纯等价替换，最低风险）；PR-B `PageSnapshot` 与 `NodeTextCollector`/敏感守卫接入；PR-C 路由顺序与信号预筛 + 跨页类名校验；PR-D 渠道 Handler 分批迁移快照。任何后续 PR 出现回归可独立 revert，不影响前序已稳定的等价优化。

---

### OPT-P1-2：资产账户识别统一接入 `AssetAccountRules` 与账户快照缓存，移除 `CountDownLatch` 查库

- **对应问题**：`PERF-006`（高）
- **解决什么问题**：自动记账主链用旧 `AutoAssetManager` 对整页 rawText 做双向 contains、每次查两次 SQL、按多个 hint 循环 latch 阻塞（500ms 超时丢结果），而规范的 `AssetAccountRules` 只在导入器用。
- **为什么要修改**：同时解决“支付方式识别错配/时准时不准”（准确率）和“跨池阻塞、循环查库、超时丢弃”（性能与稳定性），消除旧双向 contains 误配（如“余额”误配“余额宝”）。
- **修改哪些文件**：
  - `AutoAssetManager.java`：
    - 保留 `isEnabled` 开关语义及用户自定义“包名+关键词→资产”规则优先级（这是用户手动配置的精确规则，优先级应最高）；
    - 把用户规则 `getRules` 改为内存缓存的 `List<AssetRule>`（写规则/批量恢复规则/清缓存时更新，或用 `OnSharedPreferenceChangeListener` 监听失效），去掉每次循环字符串 `split("\\|")`；
    - 新增纯内存匹配接口 `matchAssetBySnapshot(Context ctx, String packageName, String paymentText, List<AssetAccount> snapshotAssets)`：**无 `CountDownLatch`、无 SQL、不在主线程查库**。用户规则仍优先在传入的短支付文本（不是整页 rawText）上做匹配；数据库模糊匹配部分改为内部委托 `AssetAccountRules`（传入已按规范清洗的支付方式文本和 `snapshotAssets` 名称列表）。
  - 新增或扩展账户快照缓存（建议独立小类 `AssetAccountSnapshotCache.java`）：持有不可变 `List<AssetAccount>`（或仅含 id/name/type 的精简 DTO）的 `@Volatile` 引用；首次懒加载在后台线程同步读取；通过 `AppDatabase.getDatabase(ctx).getInvalidationTracker()` 注册 `"asset_accounts"` 表监听自动失效并在后台重载（覆盖新增/编辑/删除/导入/恢复等一切账户变更，不会漏手动清缓存）；提供 `getSnapshotBlockingForWorker()` 供后台 Engine 线程首次冷缓存时读一次 DB。
  - `DecisionEngine.java`：
    - `resolveAsset`（1089–1132）：第 1 步从拿整页 `bill.rawText` 去模糊 contains 改为：先匹配 `bill.account`（已提取的支付方式/账户字段）与短候选片段；第 1.5 步 `profile.lookupHints()` 合并为一个候选集合**一次性**做纯内存匹配（不逐 hint 查库）；账户列表统一从 `AssetAccountSnapshotCache` 获取；开启 `AutoAssetManager` 总开关时才走其规则模糊匹配层，未开启时也可按 `AssetAccountRules` 对已明确提取的 `bill.account` 支付方式字段做规范匹配（**注意边界**：若 `key_enable_auto_asset` 原本控制的是“是否允许模糊猜账户”，默认关闭时保持原有“使用明确匹配/默认资产”行为以避免改变默认用户资产行为——最稳妥做法：**保持总开关默认行为不变，只把开关开启时的实现换成内存快照 + `AssetAccountRules`**，同时把 `bill.account` 明确标签字段的解析匹配按现有优先级理顺。方案评审时明确这一点：不借性能优化偷偷改变默认开关下的账户分配策略，除非用户明确要求）。
    - `resolveFlowAccounts`（1143–1226）：把 `1156/1168/1194/1217` 多次独立查库循环改为基于同一个内存快照的纯函数匹配。
  - `AssetAccountRules.java`：如需复用其逐级匹配逻辑，只新增接收候选列表的重载或公开纯函数辅助方法，不改既有导入器使用的签名和匹配顺序。
- **修改前后的行为差异**：
  - **前**：开启自动资产开关后，每次识别按 hint 多次跨池等库（最多各 500ms），超时就静默回退 -1/默认账户，双向 contains 容易配错账户。
  - **后**：账户列表常驻内存快照（表变更自动刷新），一次匹配全部在内存微秒级完成，无超时随机漂移；匹配遵循规范名/别名/银行全称规范化/卡号尾号逐级规则，不再把“零钱”乱配到“零钱通”或把不同尾号卡合并。用户未开启模糊开关时行为保持原策略（只走明确支付方式/默认账户），但同样彻底消除主线程 DB 等待。
- **是否影响业务功能**：**正向提升支付方式/资产识别稳定性与准确率**（在开关开启场景下）。需严格回归保证明确支付方式（`bill.account`）不被整页无关词覆盖：匹配顺序坚持“用户精确规则 → 明确支付方式字段（account）的规范匹配 → 账户画像提示 → 默认资产”，绝不用整页 rawText 乱扫。
- **是否影响兼容性**：完全兼容，不改表结构、不改 `AutoAssetManager` 的 SP 规则字符串格式（旧规则照常读取）。
- **如何测试**：
  1. 纯 JVM 对照测试：准备 30 个真实感资产名（含微信零钱、微信零钱通、余额宝、支付宝余额、花呗、信用卡分期、招行/工行/平安不同尾号卡）与 200 个支付方式文本，跑 `AssetAccountRules` 匹配断言：零钱 ≠ 零钱通、花呗分期 → 花呗、不同尾号卡不串、组合支付 `零钱&立减金` 正确拆出零钱、纯优惠串（“阿宝专享”）不匹配任何账户。
  2. 新旧差分回归：对基线中 `AutoAssetManager` 能正确匹配的典型样例集验证新实现 100% 仍能匹配正确，对基线中已知误配样例（如“余额”误配“余额宝”）断言修正为正确目标。
  3. 缓存新鲜度测试：开启开关后新增一张银行卡，通过 `InvalidationTracker` 失效后下一次匹配立即能命中新卡。
  4. 压测：DB 繁忙导入 5 万条账单时并发触发 100 次识别，断言 `matchAsset` 平均耗时在微秒~亚毫秒级且无 500ms 超时日志。
- **如何回滚**：改动集中在 `AutoAssetManager` 匹配实现与 `DecisionEngine` 两处调用，可单独 revert；因总开关默认 false，出现问题也可通过关闭开关临时规避，不影响识别弹窗主体流程。

---

### OPT-P1-3：自定义无障碍规则引擎正则编译缓存、时间解析去异常与 ReDoS 预算保护

- **对应问题**：`PERF-007`（高）与 `PERF-004` 在 `A11yRuleEngine` 侧的残余子节点回收（在 P0-3 已完成）
- **解决什么问题**：每次匹配编译规则正则、智能金额循环 `Regex(...)`、时间解析 9 次 `SimpleDateFormat` 抛异常试错、规则每次 filter+sortedWith 且比较器重算 specificity、包名不符构造中文失败原因字符串、外层无 `hasEnabledRuleForPackage` 短路先抓快照、用户正则直接跑全文无 ReDoS 预算。
- **为什么要修改**：自定义规则是核心扩展能力，当前实现以“编辑器调试预览”成本运行在实时匹配路径上，规则稍多或正则复杂即明显拖慢识别并存在正则回溯卡死风险。
- **修改哪些文件**：
  - `A11yRuleEngine.kt`：
    - 定义 `CompiledRule` 内部缓存条目：按规则 `id` + 规则内容 hash（或规则库全局 `rulesRevision`）缓存预编译的 `Pattern`（`selector.value` 正则与 `selector.extractRegex`）、预计算的 `specificity`、按优先级排好序的不可变规则列表。`matchAndExtract` 使用已排序列表直接遍历；`testSingleRule` 第一行先做包名检查（不符直接快速返回，不拼接 `StringBuilder` 中文失败描述——编辑器测试详情所需的详细说明拆到 `explainSingleRuleForEditor` 方法中专门给 UI 调用）。
    - `extractSmartAmount` 把 `raw.matches(Regex(".*\\.[0-9]{2}$"))` 改为零正则字符判断（检查末尾 `.` 后恰好两位数字）或预编译常量 Pattern（字符判断最快且无编译开销，等价性单测覆盖）。
    - `parseTimeMillis`：先按文本特征快速预检（长度小于 4、或不含 `:`/`-`/`/`/`.`/`年`/`月`/`日` 中适用字符则跳过对应格式），用预编译的 `ThreadLocal<SimpleDateFormat>`（Worker 线程内复用实例，避免每次创建 Calendar/DateFormatSymbols）或 `java.time` `DateTimeFormatter` 预构建数组解析；确保同一 pattern 的解析结果与原 `SimpleDateFormat(..., isLenient=false)` **完全一致**（若换 `DateTimeFormatter` 需逐格式差分测试，为求绝对零差异可用 ThreadLocal 复用 `SimpleDateFormat` + 先做长度/分隔符快速过滤避免大部分异常抛出——保留原 `SimpleDateFormat` 类型和格式串就保证了结果 100% 相同！）。
    - ReDoS 保护：把 `TimeRules` 中现成的 `BoundedCharSequence`（或抽成共用内部工具类）应用到 `MODE_REGEX` 的用户正则匹配：限制输入长度上限（如 8192 字符）与最大匹配步数/时间预算（如 20~50ms 超时保护，超时记一条调试日志并跳过该条正则，绝不卡死主线程）。**仅对正则选择器加预算保护，普通字符串包含/锚点匹配不受影响。**
  - `SelectToSpeakService.java`（`tryCustomA11yRules`）：方法开头先调现成的 `A11yRuleRepository.hasEnabledRuleForPackage(context, packageName)` O(1) 短路；若当前包没有启用规则直接 `return false`（**不抓快照、不 filter 列表、不读时间解析器**）。有规则时才抓快照（复用 P1-1 的 `PageSnapshot` 直接构建 CapturedNode 列表，避免二次遍历无障碍节点）。
  - `A11yRuleRepository.kt`：维护单调递增的 `rulesRevision`（每次 `saveRules`/覆盖更新 `cachedRules` 时自增），供 Engine 的编译缓存做 key；在 App 后台初始化时预热一次 `loadRules` 避免主线程首次加载触发默认 JSON 写盘。
- **修改前后的行为差异**：
  - **前**：未配规则 App 也抓快照 filter；配了规则每次编译正则、抛异常试时间格式；恶意/复杂正则可长时间卡匹配线程。
  - **后**：无规则包 0 开销直接跳过；有规则包复用编译好的 Pattern 和预排序列表，时间解析正常格式无异常开销；异常正则超预算安全判不匹配并继续其他规则。
- **是否影响业务功能**：**所有规则匹配语义保持不变**——正则表达式文本本身不变，锚点/selector 优先级不变，`specificity` 计算公式不变（只是预计算一次复用），时间 9 个格式字符串原样保留（仅预过滤不可能匹配的文本和复用 `SimpleDateFormat` 实例，结果完全等价）。唯一新行为是“极端回溯正则在 50ms 预算处截断判负”——这是保护应用不被卡死的必要安全网，正常正则匹配耗时都在微秒级不受影响。
- **是否影响兼容性**：兼容现有规则 JSON 文件与用户配置（不增加必填字段，不改字段含义）。
- **如何测试**：
  1. 差分测试：生成 1,000 组随机规则配置（覆盖全部 selector 模式和字段类型）与样本快照，对比优化前后 `matchAndExtract` 返回的字段 Map **完全一致**。
  2. 时间解析等价测试：对 `2026-12-26 15:30`、`2026/12/26 08:05`、`2026年12月26日 15:30`、`12-26 09:00` 等数十种格式输入断言解析出的 epochMillis 与原版逐一相等，且长非日期文本不再产生 `ParseException` 堆栈（通过自定义计数或 Profiler 验证）。
  3. 预编译性能基准：50/200 条规则连续匹配 10,000 次测均值与 P95（`PERFORMANCE_TEST_PLAN.md` S07）。
  4. ReDoS 测试：配置 `(a+)+$` 正则匹配 5,000 个 `a` 后跟一个 `!` 的文本，断言在 100ms 内安全返回且不阻塞后续规则匹配。
- **如何回滚**：编译缓存与预筛逻辑集中在 `A11yRuleEngine` 与 `tryCustomA11yRules` 开头几行，可独立 revert；即使回滚也不会影响数据库或规则文件数据。

---

### OPT-P1-4：确认恢复快照与指纹存储移出主线程 Keystore/`commit()`，消除重复指纹构建与锁内 fsync

- **对应问题**：`PERF-008`（高）
- **解决什么问题**：弹窗入队、present、`ON_PAUSE`、关闭会话、保存按钮点击都在主线程执行 Gson + Keystore AES-GCM + SP `commit()`（fsync）；`TransactionFingerprintStore` 在全局 `LOCK` 内 `commit()` 且每次查 `BOOT_COUNT` Binder IPC，与主线程保存预查抢锁；同一笔指纹构建 3 次。
- **为什么要修改**：磁盘 fsync 与 Keystore IPC 耗时不可控，放在主线程（尤其 `ON_PAUSE` 生命周期同步回调和保存点击）是弹窗卡顿与切换卡顿的直接原因。
- **修改哪些文件**：
  - `AutoTrackConfirmRecoveryStore.java`：
    - `save(Context, Snapshot)` 改为非阻塞接口：主线程仅递增 `pendingVersion` 并把不可变快照引用放入 `@Volatile latestSnapshot`，投递到**专用单线程执行器 `recoveryExecutor`**；
    - `recoveryExecutor` 循环取最新版本写盘（自动合并掉连续多次更新，只写最新版），先计算序列化后内容哈希，与上次已写哈希相同则跳过；Keystore 加密与文件写入全部在该后台线程执行；
    - 持久化从 SP `putString().commit()` 改为写入独立私有文件（如 `filesDir/confirm_recovery.bin`，格式 `[version][base64(iv+cipher)]`），使用 **`AtomicFile`（`android.util.AtomicFile` 或 `androidx.core.util.AtomicFile`，内部 `.tmp` 写入 + `fsync` + 原子 rename 备份回滚）**——`AtomicFile` 自带 `startWrite()`/`finishWrite()`/`failWrite()` 保证写一半断电也不损坏旧文件；迁移首次启动若发现旧 SP 中还有未恢复的密文快照则先读取旧 SP 迁移到文件并清除旧 SP 键（保证历史未恢复草稿不丢）。
    - `load` 改为提供同步后台读取方法 `loadSyncOnWorker()`（供初始化/恢复后台任务调用）与回调接口，主线程恢复入口不再在 `synchronized(PENDING_CONFIRM_LOCK)` 里直接跑解密 Gson。
  - `SelectToSpeakService.java`：
    - `persistConfirmationRecovery` / `persistConfirmationRecoveryFromActivity` 改为非阻塞投递最新内存状态快照到上述后台队列（保留方法签名兼容现有调用点！这样 `MiuixAutoTrackConfirmScreen.kt` 的 `ON_PAUSE` 和保存按钮调用点即使暂时不改也不会卡主线程——外层非阻塞化是最安全的一步）；
    - `restoreConfirmationRecovery` 改异步：启动后台读取并解密恢复，完成后在主线程把恢复的项合入 `AutoTrackConfirmQueue`（保留现有 `AutoTrackConfirmQueue.restore` 的**合并而非清空**语义，避免异步恢复期间新产生的弹窗被旧快照覆盖！合并时按稳定 `bizKey`/指纹去重）。
  - `TransactionFingerprintStore.java`：
    - `putAndCommit` 拆分为锁内只更新内存字符串和生成新值、锁外由**专用单线程 `fingerprintIoExecutor`** 串行执行 SP `commit()`（保证顺序写盘不颠倒新旧值；若需要确保落盘完成才标记已保存，在非实时 `record` 关键路径可同步等待一次 worker Future，但实时弹窗路径和释放预留不需要同步等 fsync）；
    - `currentBootCount` 加内存缓存（缓存当前开机计数，结合 `elapsedRealtime` 判断已跨重启时重读，或每 60 秒最多读一次 `Settings.Global.getInt`，进程内缓存使每次指纹操作不再发 `BOOT_COUNT` Binder IPC）；
    - 为 HMAC `Mac` 实例提供 `ThreadLocal` 复用（每次使用前 `init(cachedKey)` 重置状态——`Mac` 非线程安全但 ThreadLocal 每线程一个实例即可安全复用，避免每次 `Mac.getInstance` 分配与 Keystore provider 查找开销）。
  - 指纹复用：`AutoTrackConfirmItem` 增加可空的 `fingerprint` 透传字段（或在 `presentConfirmPopup` 检查 `AutoTrackConfirmState` 是否已携带 Engine 构建好的 `fp`）：Engine `processOne` 已构建 `fp`，把它直接塞进 `AutoTrackConfirmItem` 与 `AutoTrackConfirmState`，`presentConfirmPopup` 不再重新 `build`（2796 行）；Compose 保存按钮（`MiuixAutoTrackConfirmScreen.kt:1295-1321`）缓存首次构建的 `fp`，只有当用户修改了金额/商户/订单号/时间等指纹关键字段时才标记 `fpDirty = true` 重新 build。
  - 主线程保存按钮查重（`MiuixAutoTrackConfirmScreen.kt:1202-1208` 与 `1323-1329` 的 `isDuplicateExcludingReservation`）移至后台：onClick 在主线程只做原子防连点布尔检查（`savingInProgress.getAndSet(true)`，重复点击直接忽略）和 `saveDraftToState`，然后立即把“`isDuplicateExcludingReservation` SP 复核 + 数据库写事务”作为一个整体任务投递到 `databaseWriteExecutor` 顺序执行（保持“先 SP 复核排除自占位 → 再进 Room 事务查指纹”的**原有两层检查顺序完全不变**！）。复核未通过时投递主线程 `onDuplicate` 回调（提示“该笔账单已由其他通道保存”并关闭草稿），通过并提交后走 `onCommitted` + `onSaved`。
- **修改前后的行为差异**：
  - **前**：每次弹窗状态切换和点击保存主线程都做 Keystore 加解密和文件 fsync；保存前主线程抢全局锁查 SP 和 BOOT_COUNT。
  - **后**：主线程零 Keystore 操作、零 `commit()`、零 `BOOT_COUNT` IPC；快照写盘在后台合并为“只写最新状态”；查重逻辑一步不少（两层 SP+Room 检查全部保留，只是挪到后台按顺序做），双击按钮由内存 CAS 防连点拦截，跨通道重复保存由后台 `onDuplicate` 正常拦截提示。
- **是否影响业务功能**：不改变任何业务校验规则，两层防重完全保留；用户点击保存后的 UI 反馈（按钮 loading/置灰 → 成功关闭 / 失败保留草稿 Toast）保持原有体验（防止用户在后台保存完成前 100ms 内连点导致误判，按钮在结果回调前保持 loading 即可）。
- **是否影响兼容性**：
  - 恢复快照从旧 SP 键迁到 `AtomicFile` 文件时**必须做一次性无损迁移**（先读旧 SP 密文写到新文件成功后，再 `apply` 删除旧 SP 键；若文件已存在则优先读文件），确保用户升级 App 前如果恰好有待确认恢复草稿，升级后照样恢复。
  - 指纹 SP 键值序列化格式完全不变，只改变 commit 的执行线程，旧进程退出时 `SharedPreferences` 自身的内存 map 是最新的，配合 worker 串行 commit 无数据丢失。
- **如何测试**：
  1. 升级迁移测试：预置旧 SP `KEY_SNAPSHOT` 密文快照（模拟旧版本遗留待恢复项），触发迁移后启动恢复，断言草稿完整恢复到队列且字段无误，再次重启不重复恢复已消费草稿。
  2. 进程崩溃恢复测试：加入 3 笔草稿后延迟 500ms（等待后台写盘完成）模拟强杀进程再启动，断言 3 笔按顺序恢复；模拟“加入第 4 笔后 50ms 内立即杀进程”记录是否有丢失窗口（预期极端 kill 才可能丢最后一笔未落盘修改，且账单尚未入库所以不丢已记数据，需评估可接受度——若要求连 50ms 都不能丢，可在 `Activity.onStop` 时投递高优先级立即写任务并尽量缩短窗口）。
  3. 并发防重测试：同一笔由两个确认窗（或连续点击两次保存）在 10ms 内同时触发保存 → 后台顺序执行“SP 排除自占位复核 + Room 事务查指纹”，断言最终**只入库 1 条、资产只扣 1 次**，第二次走 `onDuplicate`。
  4. Perfetto trace：验证主线程从 `openConfirmPopup` 到弹窗首帧、从点击保存到 `startActivity`/关窗全链路无 `Cipher.doFinal`（AndroidKeyStore）、`SharedPreferencesImpl.commit` 调用；检查 `LOCK`  monitor contention 不再出现在主线程。
- **如何回滚**：`AutoTrackConfirmRecoveryStore` 保留读取旧 SP 兼容代码（至少保留两个版本周期），回滚时把 `persistConfirmationRecovery` 的开关切回同步 `save` 旧实现（保留新旧两套实现通过一个布尔开关切换，上线观察 1~2 个版本无问题后再删旧路径），不会丢失已写入新文件或旧 SP 的草稿（回滚切换时若新文件有最新快照需先同步回写一次再切，回滚说明中写清该操作顺序）。

---

### OPT-P1-5：自动记账引擎快慢队列隔离、入队前预去重与实时分支去掉 `reserve`→`release` 空转

- **对应问题**：`PERF-009`（高）
- **解决什么问题**：2 线程无界队列把实时弹窗任务和慢图片 OCR（ML Kit 最长 10s await）/AI 任务混排导致队头阻塞；去重在出队后才做导致队列堆积含大图 `byte[]` 的对象；实时弹窗候选先做两次 SP commit 的 reserve/release 再立刻丢弃预留。
- **为什么要修改**：直接保障“用户付完款实时确认弹窗秒出”的核心体验，并消除实时路径大量无意义 fsync 和大图内存滞留。
- **修改哪些文件**：
  - `AutoAccountingEngine.java`：
    - 将单一 `EXECUTOR` 拆为两个明确的内部池：
      - `REALTIME_EXECUTOR`：固定 2 线程（有界队列容量如 64 + `CallerRuns`? 注意 `CallerRuns` 会把慢任务跑回调用者主线程上造成卡顿！**不要用 `CallerRunsPolicy`**，采用 `ThreadPoolExecutor` 队列满时直接丢弃最旧未处理项或触发拒绝回调走安全降级——最稳妥用有界 `LinkedBlockingQueue(128)` + 自定义 `RejectedExecutionHandler`：记录日志并执行一个轻量的失败/降级通知回调，绝不把任务抛回调用方线程执行）。`REALTIME_EXECUTOR` **只接收纯文本类实时请求**（`imageBytes == null` 且 `raw` 非空的实时自动识别）。
      - `BACKGROUND_EXECUTOR`：固定 2 线程有界队列（容量如 32，满时回调告知用户“处理任务繁忙请稍后再试”），专门处理图片 OCR、图片文字提取、云端 AI 分类（`allowAiClassification == true`）、非实时批量草稿。
      - 若某实时请求本身携带图片（如用户手动截图立即识别）：用户主动截图属于用户交互路径，可投一个独立的有界截图池或带优先级处理，避免把两张图片同时 `Tasks.await` 时把另外两个纯文本实时请求卡死。
    - **入队前预去重**：在 `processAsync`/`processDraftsAsync` 投递前调用 `claimRecentRequest`（使用内存 `ConcurrentHashMap<String, Long>` 存 key 与过期时间，定期清理过期项，容量上限如 256，超限时清理最旧）——在投递线程（调用方）内先原子 `putIfAbsent` 占位判重，未过期重复 key 直接丢弃不进入任何队列；任务执行完毕（或失败后）按策略保留短冷却（如 2~5 秒，而不是粗暴 30 秒同文本拦截）防止同页瞬间回调连发。注意键生成与 P0-2 的稳定 `bizKey`/精确订单号策略对齐：带订单号按订单号，无订单号仅对“极短时间窗口（例如 2~3 秒内）完全相同的重复回调”合并，避免拦截连续真实消费。
    - 去掉实时确认弹窗分支的 `reserve()`/`releaseQuietly()`：把 `reserve` 移到真正执行非实时自动落库（`persist`）的分支内，实时确认弹窗只做只读的 `isPersistedDuplicate`（Room 精确指纹查询，防已保存账单再弹一次）检查，不占用 SP 写锁不写盘。
    - 图片请求处理：不在 `Request` 中长期存大 `byte[]`——在投递入口若收到 `Bitmap`/`Uri`/文件路径，尽量传轻量引用（`contentUri` 字符串或文件绝对路径），worker 线程开始处理时才 decode（用后及时 `bitmap.recycle()`）；若调用方只能传 `byte[]`，入队前限制队列中携带图片字节任务总数上限（例如最多同时排队 4 个图片任务），超出直接返回明确失败结果给用户。
    - OCR 超时预算：`OfflineScreenshotRecognizer` 单次 `extractTextBlocking` 保持现有内部优先级，但设置合理的整体预算控制（例如对单次 ML Kit `Tasks.await` 超时保留原逻辑以免误伤慢机识别准确率，主要靠“快慢队列物理隔离”解决实时被拖死问题，不贸然缩短 OCR 超时导致低端机大截图识别不完整——**这点注意：保护识别准确率优先于缩短超时**！）。
- **修改前后的行为差异**：
  - **前**：2 个慢图片任务把 Engine 全部线程占满 10 秒时，实时付款确认窗跟着卡 10 秒；实时每次识别写两次 SP 再删掉；队列里堆很多重复请求和大图字节。
  - **后**：慢图片/AI 任务在独立后台池跑，实时纯文本请求在专用池立即执行，弹窗延迟不再受图片 OCR 影响；实时路径不再写 SP 预留/释放，减少 2 次 fsync；重复回调在入队前就被拦掉。
- **是否影响业务功能**：所有实时识别**仍走确认弹窗**；图片 OCR 本身的识别模型、超时上限和字段解析逻辑均不压缩、不改变，保障 OCR 准确率不下降。非实时草稿处理吞吐在极端并发下由有界队列约束（超出时明确回调失败，用户可重试，比原来无限排队半小时后弹旧窗体验更好）。
- **是否影响兼容性**：不涉及任何持久化格式变化；仅内部 Java 线程池结构调整，完全向后兼容。
- **如何测试**：
  1. 快慢隔离压测：注入 2 个耗时 3~5 秒的后台图片/桩任务同时执行时，立刻连续提交 10 个实时文本请求，断言 10 个实时请求全部在 <300ms（目标参考值，按实机基线调整）内返回 `CONFIRM_POPUP`，不受后台任务阻塞。
  2. 队列内存测试：提交 50 个相同图片 `byte[]` 请求，断言去重后队列/处理中同一请求最多 1~2 份，大图字节不在队列堆积（Heap Dump 验证 `byte[]` 大对象实例数受控）。
  3. 指纹行为测试：实时路径执行后用 SP 文件检查器确认无新的预留写入/删除序列化产生，同时已落库指纹的 `isPersistedDuplicate` 仍能正确拦截已保存过的账单。
  4. 回归引擎 `AutoAccountingPolicyTest` 及实时确认测试。
- **如何回滚**：执行器定义与 `processOne` reserve 位置均在 `AutoAccountingEngine` 内，保留原 `EXECUTOR` 字段注释或小开关可在紧急时切回单池模式（仅用于应急回滚，验证稳定后清理）。

---

### OPT-P1-6：分类规则/分类树版本化缓存与去模型逆转换（`NormalizedTransaction` 直接决策）

- **对应问题**：`PERF-010`（高）与 `PERFORMANCE_ARCHITECTURE.md` 第 3 节指出的 `NormalizedTransaction`→`ParsedBill` 逆转换
- **解决什么问题**：`AiCategoryRuleManager.getRules` 每次全量 JSON 反序列化无缓存，`findMatchingRule` 收集排序，单笔决策调两次；分类树每次实时 decide 重建；`buildLocalRef` 把已标准化的 `NormalizedTransaction` 又转回旧 `ParsedBill` 再决策。
- **为什么要修改**：分类是每次识别与批量导入必经路径，规则多、账单量大时重复 JSON 解析成本呈 O(N×M) 放大；消除逆转换可直接减少中间对象分配而不改变任何规则。
- **修改哪些文件**：
  - `AiCategoryRuleManager.java`：
    - 增加不可变规则列表缓存与 `rulesRevision`：`static volatile CachedRules`（持有 `version` 与已按 `compareForMatch` 预排序的 `List<CategoryRule>` 不可变副本）。通过 `prefs.registerOnSharedPreferenceChangeListener` 监听 `KEY_RULES_JSON`（以及规则启用相关 key）变更后把缓存标脏——**监听方式覆盖所有写入入口**（包括 `BackupManager` 恢复直接写 SP 的情况）。
    - 预排序：缓存构建时排一次序（排序比较器与现有 `findMatchingRule` 排序逻辑完全一致，确保同优先级同 scope 顺序 tie-break 也完全一致——若原 `Collections.sort` 是稳定排序，预排序时用同一个 Comparator 对同样初始列表排序即可保证结果顺序完全相同）；`findMatchingRule` 遍历预排序列表，对通过 `enabled` 与分类启用/二级分类有效性检查的第一条规则**立即返回**（单次遍历 O(R)，不建 `matched` 临时 List、不排序）。需要特别注意原代码中“二级分类有效性循环 `getSubCategories` 检查”是在取排序后候选时判断还是只针对第一名判断——仔细读原代码 245–265 行保持**逐字等价的筛选与短路顺序**（把 `getSubCategories` 列表在单次匹配中按 parent 缓存一次，避免循环重复读 SP）。
  - `DecisionEngine.java`：
    - 在 `decideInternal` 开始处对本次 `DecisionInput` 的 `userRuleSubject` 只规范化一次存局部变量复用（供 `matchUserRuleChoice` 与 `resolveCategory` 使用）；在单次 `decideInternal` 作用域内缓存已查到的 `findMatchingRule` 结果，避免 570/582 行和 851 行对同一主体重复查两次用户规则列表（缓存仅存在于单次 `decide` 局部变量或 `ACTIVE_TREE_SCOPE` 上下文对象里，不跨账单缓存，避免上下文 key 不同带来的误判）。
    - `activeTree` 分类树缓存：将当前启用分类集合的版本号（通过分类偏好 SP listener 维护 `categoryTreeVersion`）与构建出的只读 `activeTree` 关联缓存，跨 `decide` 复用（替换每次新建并 remove 的 ThreadLocal 树重建），同时保留 `ACTIVE_TREE_SCOPE` 显式作用域接口兼容批量导入逻辑。
  - `AutoAccountingEngine.java`（`buildLocalRef` 1235–1289）与 `DecisionEngine`：
    - 当 `normalized != null`（或 Request 已有 `NormalizedTransaction`）时，**直接调用现有的 `DecisionEngine.decide(Context, NormalizedTransaction, long)` 重载（`DecisionEngine.java:306`）**，不再先 `toLegacyParsedBill` 转回 `ParsedBill` 再调 `decide(ParsedBill)`；
    - `reconcileDiscountedPageAmount`（1191–1233）增加前置条件：仅当金额来源非强标签确定（如 `strongFieldLabelCount == 0` 或 `NormalizedTransaction` 标记了金额需对账/来源为裸文本 OCR）时才重新调 `AmountRules.findAmountCandidates` 对账；带明确“实付/支付金额”标签解析出的金额不重复被裸文本重扫覆盖（用优惠对账回放集确认不丢失原本靠对账修正的边界案例——若回放显示对账在某些无标签页面必要，则严格限制为“仅无强字段标签时才对账”）。
- **修改前后的行为差异**：
  - **前**：每识别一笔账单都解析两遍全量用户规则 JSON、重建分类树、可能重扫金额候选并做模型逆向拷贝。
  - **后**：用户规则和分类树在内存中缓存复用（写规则/改分类开关立即失效刷新），单笔只查必要次数；已有 `NormalizedTransaction` 直接进入 `DecisionEngine` 新模型决策分支，省掉一轮对象图逆向构造。输出字段（分类、二级分类、置信度、账户）与优化前保持一致（除开已证实的旧冗余中间态）。
- **是否影响业务功能**：只优化匹配与缓存实现，**不改变分类优先级层级**（用户规则 > 商户记忆 > 平台显式 > 内置层规则 > 默认兜底的相对顺序按代码实际顺序保持原样，逐行对照原 `resolveCategory` 链不调整顺序）；不改动自动分类的启用状态与用户记忆（`MerchantCategoryMemory`）功能。
- **是否影响兼容性**：完全兼容（规则 SP JSON 格式、分类 SP 格式不变）。
- **如何测试**：
  1. **随机差分测试（最重要）**：构造随机规则集（1k 组不同 scope/priority/enabled/分类名，含重复优先级平局样例）与随机输入商户/备注，同时跑旧版 `findMatchingRule`（保留旧方法为 `findMatchingRuleLegacyForTest` 仅测试用或测试分支副本）与新版缓存 `findMatchingRule`，断言返回的规则对象 id/分类/二级分类 **10,000/10,000 完全相同**（专门检验平局排序是否真的一致）。
  2. 缓存失效测试：通过 `upsertRule`、直接 SP 修改（模拟导入恢复）、切换分类开关、禁用二级分类四种途径修改后，下一次匹配立即反映新值。
  3. 模型决策等价测试：对 200 条 `NormalizedTransaction` 样本分别调用 `decide(ctx, toLegacyParsedBill(nt), now)` 与 `decide(ctx, nt, now)`，断言输出的分类、金额、方向、商户、账户、置信度、flow 字段**全部相等**；若有细微差异字段，查明原因并保证选用与线上原行为完全一致的分支。
  4. 批量分类性能测试：在隔离环境对 10,000 条导入账单预演分类测总耗时（`PERFORMANCE_TEST_PLAN.md` S05/S07）。
- **如何回滚**：缓存层与 `buildLocalRef` 直调新模型各自独立成提交，出现分类回归可单独回滚对应提交而不影响其他 P1 项；缓存回滚只删 `getRules` 缓存读取即可秒回旧逻辑。

---

### OPT-P1-7：WebDAV 自动同步流式临时文件打包、统一 OkHttp 连接与重试复用（开关开启场景）

- **对应问题**：`PERF-011`（高，默认关闭，开启后触发）
- **解决什么问题**：每次上传全量表物化 + JSON String/byte[]/内存 ZIP/toByteArray 四份拷贝大堆峰值，计划明细 N+1 查询，每次 MKCOL，HttpURLConnection 与 OkHttp 两套网络栈，MOVE 不支持时全量双次 PUT，失败重试重新全量打包。
- **为什么要修改**：开启 WebDAV 自动同步的重度用户（往往也是账单量最大、最依赖自动记账核心价值的用户）在 5 万条账单下每次记账都承受数百 MB 内存峰值冲击与大量重复上行流量和耗电，存在 OOM 与杀后台风险。
- **修改哪些文件**：
  - `BackupManager.java`：
    - `uploadToWebDAV` / 自动上传执行链改为**流式写临时 ZIP 文件**：在 `cacheDir/webdav_tmp/` 下创建唯一临时文件 `upload_<ts>_<rand>.zip`，用 `BufferedOutputStream(FileOutputStream)`（缓冲 64KB）包裹 `ZipOutputStream`，Gson 使用 `JsonWriter` 包装 `OutputStreamWriter` **直接流式序列化到 zip 流**（或者如果现有导出 JSON 结构是按多个 key 分别对应不同对象列表，仍可用流式 `JsonWriter.beginObject()` 按原有 key 名逐个写出 key 和数组元素，**保持最终 zip 内 JSON 文件内容与字段结构与原 `gson.toJson(data)` 逐字段等价**！）。
    - 上传到 OkHttp `RequestBody`：使用 `okhttp3.RequestBody` 基于 `File` 的 `asRequestBody("application/zip".toMediaType())`（OkHttp 内部用 `contentLength` 固定长度流式读取文件并复用连接池发送，不在内存生成 byte[]）。上传结束后在 `finally` 中删除临时 zip 文件。
    - **统一 OkHttpClient**：MKCOL、PUT、MOVE、DELETE、状态探测全部改用一个共享 `OkHttpClient`（设置合理的 connectTimeout 10s、writeTimeout 60s（大文件慢网上传，原 5s 读超时对慢网 PUT 偏紧容易误超时重传，按实测调为合理值）、readTimeout 30s）。检查现有 `WebDavClient`（若项目已有该类）优先复用它的 OkHttp 实例与鉴权头构造方式，避免重复写 Basic Auth 编码。
    - **MKCOL 去重与 MOVE 能力记忆**：在 `webdav_prefs` 记录 `last_verified_dir_hash` 和 `server_supports_move` 枚举（UNKNOWN / YES / NO）：目录验证成功一次后，后续上传只要目录配置不变就直接 PUT；若 PUT 返回 409 Conflict（父目录不存在）再补做 MKCOL 并重试一次 PUT。MOVE 返回 405/501 时记录 `NO`，后续直接 PUT 正式文件（对明确不支持 MOVE 的服务器不再每次先 PUT `.tmp` 失败/成功后又 PUT 一次）；对支持 MOVE 的服务器保留 `.tmp` + MOVE 原子替换保障远端旧备份安全。
    - **失败重试复用已打包临时文件**：15s/60s 重试时，如果本地未发生新的数据变更（用内存递增 `dataDirtyGeneration` 计数器与上传开始时的快照对比），直接复用该临时 zip 文件重传网络，不重新查库/序列化/压缩；仅当期间有新变更时才重新打包最新快照；任务最终成功或彻底放弃（重试次数耗尽）时删除临时文件（并在 App 启动时清理超过 24 小时的孤儿临时 zip，防异常强杀残留占满磁盘）。
  - `database/SavingPlanDao.java`（确认真实 DAO 类名后添加）：增加 `@Query("SELECT * FROM saving_plan_entries") List<SavingPlanEntry> getAllEntriesSync()`；`populateV9Data` 改为一次查出全部明细后在内存按 `planId` `groupBy` 挂到各 `SavingPlan`（消除 N+1）。
  - 自动同步触发点整合：保留 `triggerAutoUploadIfEnabled` 现有方法签名和 3s 防抖、15s/60s 重试、`webdav_sync_dirty` 脏标记补传语义（AGENTS 规范要求保留的同步保障全部保留，不因优化破坏同步可靠性）。
- **修改前后的行为差异**：
  - **前**：全量内存字符串与多份 byte[] 同栈驻留；每次 MKCOL；双网络栈各握手一次；不支持 MOVE 传两份 zip；每次重试重新查库压缩。
  - **后**：内存中只用固定小缓冲流式写 zip 文件再流式上传，堆峰值不随账单数暴涨；同一 OkHttp 连接池复用 TLS 连接；已验证目录不再每次 MKCOL；不支持 MOVE 的服务器只传 1 次；数据未变时网络重试直接复用已压好的 zip 文件。**备份 zip 内 JSON 结构、字段和恢复逻辑 100% 不变。**
- **是否影响业务功能**：不改变自动同步开关逻辑、防抖/重试触发条件和备份覆盖范围（原本导出的所有表与设置一个不少）；上传成功后 `webdav_last_backup_time` 时间戳照常更新，失败仍静默记录不打扰用户（AGENTS 要求）。
- **是否影响兼容性**：**100% 兼容**——只要保证 zip 内 JSON 字段名、数组结构、`version`/格式标记与原导出完全一致，旧版本 App 下载新 zip 能正常恢复，新版本 App 下载旧 zip 也照常恢复（`importFromZip` 代码一行不用改）。临时文件在 `cacheDir` 私有目录，不涉及外部存储权限。
- **如何测试**：
  1. **备份字节级/结构级等价测试**：对同一内存数据库快照分别生成旧版导出 zip 与新版流式导出 zip，解压后用 Gson `JsonParser` 解析两份 JSON 断言为**深度相等（Deep Equals）的 JSON 树**（排除仅导出时间戳类的已知可变字段并逐一核对字段清单）。
  2. WebDAV 协议模拟测试（用 JDK 自带 `com.sun.net.httpserver.HttpServer` 在测试环境起本地 WebDAV 模拟服务，零新增第三方测试依赖；或用局域网真实测试 NAS）覆盖 4 种服务行为：①标准支持 MKCOL/PUT/MOVE/DELETE；②MOVE 返回 405 不支持移动；③首次 PUT 模拟网络断流/500，第二次重试成功（断言第二次未重新查库打包、直接复用 zip 文件）；④PUT 返回 409 触发补发 MKCOL 后成功。
  3. 内存峰值对比：在隔离环境预置 1,000 / 10,000 / 50,000 条账单（含真实长度备注），Profiler Memory 记录整个打包+上传过程的 PSS 与 Java Heap 峰值及 GC 次数，与基线对比填入 `PERFORMANCE_BASELINE.md`。
  4. 端到端恢复测试：下载上传后的 zip 到另一个全新的隔离测试数据库执行恢复，核对 22 个表相关记录数、账单金额总和与资产余额与源库完全一致。
- **如何回滚**：`uploadToWebDAV` 流式打包与旧 `gson.toJson` 内存打包可通过内部方法开关切换保留一个版本（默认流式，紧急时切回旧打包临时救急），网络客户端切换与 `populateV9Data` 批量查询各自独立提交可单独 revert；临时 zip 文件不影响任何已上传成功的远端历史备份。


---

## 6. P2：高频路径优化

> P2 各子项相互独立，可在 P0/P1 核心链路稳定后按用户痛点（用户反馈列表卡、记账慢、耗电或小组件滞后）挑选排期，**每个子任务独立 PR、独立测试、独立回滚**。

### OPT-P2-1：数据库冗余索引精简（Room 正式迁移）与核心 SQL 轻量化、口径对齐

- **对应问题**：`PERF-012`（高）
- **解决什么问题**：`transactions` 12 个索引中低选择度单列索引（`type`、`isSettled`、`ledgerId`）与复合索引前导重叠造成每次写库写放大；多条重 SQL 带无意义 `LEFT JOIN` 或多 OR/`LIKE '%kw%'` 在日期区间逐行扫描；`KeepAliveService` 用的 `getTotalAmountByTypeLive` 漏掉 `includeInTotal` 过滤导致与小组件/首页数字不一致。
- **为什么要修改**：直接降低每次记账写入/更新/删除的磁盘页维护成本，加速首页/明细/资金流水查询，并修正常驻通知与小组件数字打架的问题。
- **修改哪些文件**：
  - `database/Transaction.java`（索引 `@Index` 列表）、`database/AppDatabase.java`（数据库版本 **48 → 49** 与 `MIGRATION_48_49` 对象，**先取得用户明确批准升数据库版本再实施**）、`app/schemas/com.example.budgetapp.database.AppDatabase/49.json`（编译时 Room 自动导出的 schema JSON 纳入跟踪）。
  - `database/TransactionDao.java`：
    - 新增不带 `LEFT JOIN` 的普通明细查询方法（供 `assetName` 参数为 null 的普通浏览/关键词场景使用；保留原方法供按资产名筛选场景或修复 JOIN 投影）；
    - 为统计/环比场景复用轻量 `getSettledTransactionsByRangeAndLedgerLive`（已存在，见 223–227 行）替代统计页上一周期调 `getFilteredTransactionsByLedgerSync` 的重 SQL；
    - 修正 `getTotalAmountByTypeLive` 使其与 `getTotalAmountByTypeSync`/`getTotalAmountByTypeAndLedgerLive` 一样带上 `ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)` 过滤（并核对 `excludeFromBudget`/`excludeFromStats` 过滤是否与首页今日支出一致——先看首页今日汇总用的是哪个 DAO 方法，保持口径严格一致）。
  - `service/KeepAliveService.kt`（改用它统一后的口径查询）。
- **索引精简的具体候选与强制前置步骤**（**严禁未经 EXPLAIN 验证直接删索引**）：
  1. 全仓提取 `TransactionDao` 及 `@Query` 中所有查询 `transactions` 表的 SQL，连同代码拼接的动态条件枚举出所有真实查询形态；
  2. 在隔离数据库填充 50,000 条贴近真实分布的数据（见 `PERFORMANCE_TEST_PLAN.md` 第 5.1 节），对每一条 SQL 跑 `EXPLAIN QUERY PLAN` 记录使用了哪个索引；
  3. 高置信冗余候选（以 EXPLAIN 结果为准最终确认）：
     - **单列 `ledgerId`**：已有复合索引 `(ledgerId, date)` 前导列即 `ledgerId`，功能完全被覆盖；
     - **单列 `isSettled`**：已有 `(isSettled, date)` 和 `(isSettled, type, date)` 两个前导为 `isSettled` 的复合索引；
     - **单列 `type`**：仅 3 个值选择度极低，且已有 `(isSettled, type, date)`；
     - **单列 `date`**：若存在不带 `isSettled` 或 `ledgerId` 的纯 `WHERE date` 查询且 EXPLAIN 仍在用单列 `date` 索引则**保留**；若全部日期查询都被 `(isSettled,date)`/`(ledgerId,date)` 等覆盖再考虑移除。
  4. `MIGRATION_48_49` 只做 `DROP INDEX IF EXISTS <确认冗余的索引名>` 与必要的 `CREATE INDEX IF NOT EXISTS`（**不做删表重建表、不动任何一行用户数据、不改任何列名或列类型**！SQLite 的 `DROP INDEX` 只删除索引 B-tree，**不会删除主表数据**）。
- **修改前后的行为差异**：
  - **前**：每次 insert/update/delete 维护全部 12 棵索引树；关键词浏览多走 LEFT JOIN；常驻通知今日支出与小组件不一致。
  - **后**：写入需维护的索引数量减少（如从 12 降到 9~10 个，精确数字按 EXPLAIN 结论定），保存/删除事务更快、DB/WAL 体积增长更慢；普通明细浏览不再多余 JOIN 资产表；常驻通知、经典小组件、首页三者今日数字口径统一。
- **是否影响业务功能**：查询返回的**行集合与业务过滤语义完全不变**（删冗余索引不改变查询结果，只改变查询速度；普通无 `assetName` 查询去掉 `LEFT JOIN` 时确保 SELECT 列与排序完全等价——`asset_accounts.id` 是主键一对一 JOIN，不会增加或减少行数，因此去掉无过滤作用的 LEFT JOIN 结果行完全一致）。修正 `getTotalAmountByTypeLive` 口径会让以前算进了“不计入总账本”的保活通知数字变成与首页一致（属修正缺陷，需在发版说明提示）。
- **是否影响兼容性**：
  - 数据库版本从 48 升到 49，用户升级安装新版本时 Room 自动执行 `MIGRATION_48_49`（只删多余索引，毫秒~数秒级完成，历史数据 **100% 保留**）。
  - **降级兼容注意**：用户如果从 v49 降级回 v48 旧包，旧包 Room 版本 48 会因版本低于当前库 49 触发 Room 的降级路径（项目 `AppDatabase` 配置了 `fallbackToDestructiveMigration` 降级重建！`AppDatabase.java:732-733` 已核实存在降级破坏重建）。**这是重大兼容性风险点：任何数据库版本升级都必须极其慎重，充分验证后再发布，并提醒用户升级 v49 后不要降级回旧版。** 因此即便只是删索引升版本也要作为重大变更审慎对待（若担心降级清库，也可把“不加索引的 SQL 轻量化与 `LEFT JOIN` 拆分”先做，这些**不需要改数据库版本号**！把“拆 SQL + 修口径”与“删索引升版本”拆成两个独立步骤：先做零迁移风险的 SQL 拆分，索引删除单独评审版本升级必要性——这是更安全稳妥的建议路线！）。
- **如何测试**：
  1. 若做索引迁移：编写 `AppDatabaseMigration48To49Test`（参照现有 4 个迁移测试使用 `MigrationTestHelper`），在 48 schema 库中填入多表关联数据、资产、指纹、预算、标签后执行迁移到 49，断言所有数据逐表行数和字段值 100% 一致，且 `PRAGMA index_list('transactions')` 返回的索引集合符合预期。
  2. 全部核心 SQL 在删索引后再次跑 `EXPLAIN QUERY PLAN`，确认无核心查询从 `SEARCH` 退化为全表 `SCAN`（尤其是低频业务查询：报销列表、自动续费、AA 账本、批量清理）。
  3. 1k/10k/50k 插入、更新、删除事务耗时对比测试（`PERFORMANCE_TEST_PLAN.md` S05）。
  4. 口径测试：创建两个账本 A（`includeInTotal=1`）与 B（`includeInTotal=0`），各记一笔今日支出，断言保活通知、首页总账本与经典小组件显示的今日支出都只包含 A 的金额。
- **如何回滚**：
  - SQL 拆分与口径修正代码可直接 `git revert`，不触及数据库版本；
  - **已发布到用户手机并执行过 48→49 迁移后，代码回滚必须把数据库版本号和迁移策略考虑在内**（不能在用户已升到 49 后简单把 AppDatabase version 改回 48 而不处理降级破坏重建——若回滚代码发布新版，应发布 **version 50（`MIGRATION_49_50` 重建回原有索引）** 来升序回退索引结构，保护用户数据不触发 destructive migration！这条回滚纪律写进实施规范强制执行）。

---

### OPT-P2-2：收敛全表 LiveData 订阅与优化首页订阅窗口/年缓存失效

- **对应问题**：`PERF-013`（中）、`PERF-014`（中）
- **解决什么问题**：`SettingsActivity`、`MiuixReimbursementClaimsActivity`、`BudgetHistoryActivity` 等订阅无上限全表 LiveData，任意写入触发全表重查与对象驻留；首页 `MiuixRecordTabScreen` 订阅约 7.3 个月宽窗 `SELECT *` 且任意写入清空年视图缓存；同文件有 550 行未实例化的死类 `class MiuixRecordPage`。
- **为什么要修改**：直接减少 Room 表级失效导致的全表/大窗口重查、主线程大 List 分发与内存驻留，提升记账后主界面响应速度。
- **修改哪些文件**：
  - `ui/SettingsActivity.java`（541 行全表 `observe` 段）：查明 `allTransactions` 字段的使用点后，改为用户触发对应功能时在后台一次性查询，或替换为具体需要的轻量 `COUNT`/`SUM` LiveData。
  - `miuix/MiuixReimbursementClaimsActivity.kt`（121 行）：把 `getAllTransactions()` 全表 LiveData 换成带报销状态/类型限定的 DAO LiveData（**先通读该页 100~220 行内存 filter 条件**，确保 SQL 条件 + 页面剩余 filter 组合后的列表与旧版完全一致）。
  - `ui/BudgetHistoryActivity.java`（70 行）：若只展示历史月预算执行汇总，改月度 `SUM` 聚合查询。
  - `database/TransactionDao.java`（补充专用轻量投影查询与月汇总查询，不修改表结构）、`viewmodel/FinanceViewModel.java`（对应 ViewModel 包装）、`miuix/record/MiuixRecordPage.kt`：
    - 在活跃函数 `MiuixRecordTabScreen`（750 行起，860–887 行）中收窄订阅窗口至与 `anchorMonth` ±2 判断阈值匹配的合理预取范围（例如锚点月前后各 2 个月网格范围，跨出时更新 `anchorMonth` 触发滑窗），并对返回结果构造首页专用轻量投影（先精确 grep 所有读取的字段列齐清单），或保持 `Transaction` 但仅查询需要字段映射；
    - 年视图刷新不再由月视图宽窗 `LaunchedEffect(transactions)` 每次粗暴清空 `invalidateRecordYearMonthsCache()`：改为年视图独立订阅当前查看年份的月度聚合 SQL（`SUM ... GROUP BY`），或仅在变更影响当前查看年份时失效对应年缓存；对 `produceState` 上游增加内容去重；
    - 将组合期间修改 `anchorMonth` 的逻辑移入 `LaunchedEffect(month)`（避免组合内写 state 触发额外重组）；
    - 删除 138–703 行未实例化的死类 `class MiuixRecordPage`（先确认无反射引用）。
- **修改前后的行为差异**：
  - **前**：打开过设置/报销页后每次记账都后台全表重查并刷新观察者列表；首页任何变动重查 7.3 个月全列数据并重算年缓存；组合内改状态多一次重组。
  - **后**：设置/报销/预算历史页只查各自关心的数据，无关账单变动不触发全表重查；首页查询列更少、窗口更聚焦，年视图有独立准确的更新机制不再频繁清空重算；删除 550 行死代码消除维护混淆。
- **是否影响业务功能**：所有页面**显示的列表内容、排序、金额汇总、日历标记必须与修改前完全一致**（这是硬性验收条件）。设置页若把全表实时订阅改为进入页面/点击时查询，仅“停留在设置页同时另一通道后台入账时设置页某个隐藏统计数字不自动跳变”这一细微时机差异可接受（进入页面或触发操作时必查最新数据）。
- **是否影响兼容性**：不修改任何表结构、不需要数据库迁移、不影响备份格式，100% 兼容。
- **如何测试**：
  1. 数据等价对照测试：为设置/报销/预算历史页准备包含多状态（报销中/已报销/部分报销、转账、不计统计、跨账本、不同年份）的测试集，断言修改前后页面对应列表的 `id` 集合与顺序 100% 相同。
  2. 首页显示等价测试：对 1,000 条混合账单对比修改前后 `RecordCalendarLedger` 每日收支标记、月汇总、列表行字段完全一致；翻月（前后 5 个月）无闪烁空白、锚点滑窗正常。
  3. 查询计数测试：用 DAO 查询拦截器统计“报销页/设置页打开时，向另一无关模块插入 1 笔账单”触发的全表 `SELECT *` 次数（优化后应为 0 次或仅为限定的单行/聚合查询）。
  4. Macrobenchmark 首页切年视图与明细页耗时对比（授权后实测）。
- **如何回滚**：每个页面/首页拆成独立小提交，任何页面出现列表显示差异可单独 revert 该页面提交，互不影响。

---

### OPT-P2-3：明细列表逐行虚拟化与统计页同源订阅/按需聚合

- **对应问题**：`PERF-015`（中，含明细非逐项虚拟化新实证）
- **解决什么问题**：明细列表按天卡片 Column 一次性组合整天所有行导致单日账单多的时候滚动卡顿；明细预加载 3 页带 `LEFT JOIN` 订阅导致资产变动触发多页重查；统计页“本期 LiveData + 上期一次性非 LiveData 查询”导致修改上期账单后环比不更新，且预加载页重复跑 `aggregate` 与 `RecurringExpenseDetector.detect`。
- **为什么要修改**：明细与统计是用户最高频浏览的页面，逐行虚拟化和查询去重直接改善滑动帧率与切页响应；统一环比数据源同时修复统计页数据刷新不一致。
- **修改哪些文件**：
  - `miuix/details/MiuixDetailsPage.kt`（801–884 行列表区）：
    - 新增私有密封类/数据类 `DetailListItem`（`Header(day, label)` 与 `TxRow(tx, positionInDay, totalInDay)`，提供稳定 `key`：`"h_"+epochDay` 与 `"tx_"+tx.id`）；
    - 在 `remember(groupedByDay)` 中把分组结果扁平化为 `List<DetailListItem>`；
    - `LazyColumn` 改为 `items(items = flatList, key = { it.key })`（`import androidx.compose.foundation.lazy.items`），每一项独立渲染；`DetailsTransactionRow` 外层包裹与当前一致的圆角/内边距容器，按 `positionInDay`（0 且 total=1 → 四角圆角；0 → 仅上方圆角；last → 仅下方圆角；中间 → 无圆角）与底部间距/分割线规则**像素级还原**当前整张 `Card` 内的视觉效果（把原 `Card` 改为每行带分组背景样式或连续背景，确保 Miuix 暗色 `#242424` 卡片质感完全一致）。
    - 普通浏览（`assetName == null`）调用 OPT-P2-1 新增的不带 `LEFT JOIN` 查询（保留 `beyondViewportPageCount` 预加载保证翻页不闪）。
  - `miuix/stats/MiuixStatsPage.kt`（421–504 行）：
    - 上一周期 `prevTx` 改用**与当前期完全相同的 ViewModel 方法** `viewModel.getSettledTransactionsByRangeLive(prevRange[0], prevRange[1])` 订阅 LiveData：已核实该方法（`FinanceViewModel.java:300-306`）内部通过 `switchMap(effectiveLedgerId)` 调用轻量 `getSettledTransactionsByRangeAndLedgerLive`（带 `isSettled=1`、`includeInTotal`/账本过滤且无 `LEFT JOIN`/无 LIKE），因此上一期与当前期（433 行同样调用 `viewModel.getSettledTransactionsByRangeLive`）**SQL 口径、账本过滤和生命周期自动 100% 同源一致**，且都比原来的 `getFilteredTransactionsByLedgerSync` 更轻量、能随数据库修改自动刷新；
    - `recurringCandidates` 仅在当前选中页（`page == state.currentPage`）且对应展示区域开启/可见时计算；`snapshot` 聚合继续 `Dispatchers.Default` 计算并对连续发射做 `distinctUntilChanged` 防重复。
- **修改前后的行为差异**：
  - **前**：滑到单日 200 笔的卡片一次性组合 200 行；改一笔资产余额明细 3 页重查；改上一期账单统计环比不变；预加载页也全量算周期消费检测。
  - **后**：滚动时只组合屏幕上可见的十几行账单（真正懒加载回收）；普通明细浏览不再因资产余额更新而全量重查；修改上一期账单后环比实时同步更新；周期消费检测只在当前可见需要时算一次。统计汇总数字公式不变（输入数据同源同口径）。
- **是否影响业务功能**：列表显示与点击交互完全保留；统计页环比修复为正确实时刷新（修正旧版不刷新缺陷）。视觉上必须确保逐行渲染与原版“大卡片包裹”外观无肉眼可见差异（重点看圆角拼接处和分割线颜色/边距）。
- **是否影响兼容性**：无数据库结构或存储格式变化，100% 兼容。
- **如何测试**：
  1. 单日高密度滚动基准（Macrobenchmark）：构造单日 200 笔 + 连续 60 天每天 50 笔数据，对比扁平化前后快速 `fling` 的 jank 率与 P95/P99 帧耗时。
  2. 视觉与交互回归：逐像素对比（或截图人工评审）多笔/单笔/1 笔/跨日交界处的圆角与分割线样式；点击任意行仍弹出详情/进入编辑（按原交互，AGENTS 偏好要求记账页点击账单先弹详情弹窗，保持原回调 `onClick = { onTransactionClick(tx) }` 不变）。
  3. 统计口径一致性测试：确认 `prev` 与 `page` 使用的 ViewModel 方法对指定账本/`includeInTotal` 过滤一致；修改一笔上一期账单金额，验证统计页环比自动更新；聚合结果数值与原版手工计算结果一致。
  4. 查询拦截器统计一次记账触发明细页 `SELECT` 次数（确认不再因无关资产表更新触发 3 页重查）。
- **如何回滚**：明细扁平化渲染和统计页订阅各自独立提交；视觉若有问题单独 revert 明细渲染提交即可恢复原大 Card 列表。

---

### OPT-P2-4：导入/恢复规则批处理写入与查重索引紧凑化

- **对应问题**：`PERF-016`（中）
- **解决什么问题**：恢复循环 N 次 `AutoAssetManager.addRule` 造成 O(N²) Set 拷贝和 N 次 SP `apply()`；`TransactionImportDedup.Entry` 持有完整 `Transaction` 实体导致全量 List 预载驻留；0 调用的一次性 `isDuplicate(tx, list)` 每次全量重建索引是陷阱死代码。
- **为什么要修改**：大备份恢复与大账单导入耗时和内存峰值直接受这些 O(N²)/全量实体驻留影响；批处理改动极小、收益确定、风险极低。
- **修改哪些文件**：
  - `util/AutoAssetManager.java`：新增 `public static void addRulesBatch(Context context, Collection<AssetRule> rules)`（合并到现有 Set，一次 `apply()`；空集合直接 return），原 `addRule` 改为调用 `addRulesBatch` 保持兼容。
  - `BackupManager.java`：把 3052、3493、3907 三处循环改为先收集 `List<AssetRule>` 再调用一次 `addRulesBatch`（保持“合并已有规则”与忽略非法字符串的语义不变）。
  - `util/TransactionImportDedup.java`：
    - `Entry` 改为只存比对的散字段（不再存 `Transaction tx` 强引用），`matchesFields` 比较散字段；
    - 新增支持流式喂入的 DAO 游标/分批查询接口（或在导入入口使用 DAO 流式 `Cursor` 遍历分批构造紧凑字段送入 `Index.add(...)`，避免先 `getAllTransactionsSync()` 创建 5 万个完整实体）；
    - 删除 0 调用的 `public static boolean isDuplicate(Transaction, List)` 一次性全量重建索引陷阱方法（先再次确认全仓 0 引用）。
  - 调用 `TransactionImportDedup` 的导入入口（`SettingsActivity` 481–489 附近、`BackupManager` 导入去重调用点）。
- **修改前后的行为差异**：恢复后规则 Set 内容完全相同（`apply` 次数从 N 降为 1）；导入查重判定结果（重复/不重复）与旧 `Index` **100% 一致**；大账本导入建索引时内存不再同时驻留完整旧实体 List 和 `Index` 内的实体引用。
- **是否影响业务功能**：不影响（批量 Set 合并语义与逐个 add 完全等价，去重匹配字段与比较阈值 `amount±0.01`、单号优先逻辑逐行保持不变）。
- **是否影响兼容性**：规则 SP `StringSet` 格式完全不变；无数据库迁移。
- **如何测试**：
  1. 差分测试：用 1,000 个随机 `Transaction`（含相同 date|type 桶碰撞、有/无单号、备注带“订单号 xxx”剥离等价）分别用旧 `Index` 和新紧凑 `Index` 判定 10,000 个候选账单是否重复，断言两者判定结果 **100% 一致**。
  2. 规则批量恢复测试：恢复 500 条规则与逐个 `addRule` 结果 Set 完全相等，且 `SharedPreferences.Editor.apply()` 仅调用 1 次（用计数包装 SP 断言）。
  3. 1k/10k/50k 账单导入预演与正式导入压测对比耗时与峰值内存。
- **如何回滚**：极小改动独立提交，直接 revert 即可恢复原方法。

---

### OPT-P2-5：保活前台服务通知合并刷新、口径统一与冗余 1×1 悬浮窗清理

- **对应问题**：`PERF-017`（中）
- **解决什么问题**：`KeepAliveService` 重复 `startForeground`/重建 RemoteViews、双 `observeForever` 今日 SUM 在任意表变动重查重发通知；无障碍服务额外常驻无业务用途的 1×1 透明 `TYPE_APPLICATION_OVERLAY`（`keepAliveView`）。
- **为什么要修改**：消除通知栏频繁刷新闪动与 Binder/RemoteViews 开销，去掉常驻多余窗口（用户没给悬浮窗权限时也没必要强依赖它），统一通知数字口径。提升保活稳定性而不靠多余轮询。
- **修改哪些文件**：
  - `service/KeepAliveService.kt`：
    - 增加 `isForegroundStarted` 标志：`onCreate` 调一次 `startInForeground()` 后标记 true，后续 `onStartCommand`/`applyUiState` 只调统一的 `requestNotificationRefresh()`（通过 `NotificationManager.notify` 更新，内容未变不调用 `notify`）。
    - 计算通知关键展示字段签名（如 `text/状态 + 今日支出 + 今日收入 + 配色模式`），与 `lastRenderedSignature` 相同则直接跳过 `buildNotification` 和 `notify`；统一 300ms 防抖合并短时间多次刷新请求。
    - `AccessibilityManager.getEnabledAccessibilityServiceList` 无障碍运行状态在内存缓存 2~3 秒（或监听 `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` 变更主动失效），避免每次构建通知都做一次 Binder IPC。
    - 监听屏幕/时间广播时只在跨天（记录 `boundDay` 对比 `LocalDate.now()`）或无障碍状态变化时刷新数据；日期区间 LiveData 用 `switchMap(dayFlow)` 确保跨午夜自动切到新一天区间；`onDestroy` 保持完整注销。
  - `SelectToSpeakService.java`：删除 `keepAliveView` 成员（102 行）、`setupKeepAliveWindow`（2872–2887）及其调用点、onUnbind/onDestroy 移除逻辑（6666–6667）；Manifest 中 `SelectToSpeakService` 的 `foregroundServiceType="dataSync"` 声明若已无前台服务代码对应，保留声明不影响系统但建议核实是否需一并清理（保守起见先只清理代码窗口，Manifest 属性留待验证无碍后单独清理，不在本次强改）。
  - `TransactionDao.java`：`getTotalAmountByTypeLive` 口径与 PERF-012 协调统一（如 PERF-012 尚未做，本任务单独补上 `includeInTotal` 过滤并与首页口径核对）。
- **修改前后的行为差异**：
  - **前**：一次启动/前后台切换多次 `startForeground` 和构建通知，记一笔历史账也刷新通知，通知数字可能和小组件不一致，且多挂一个 1×1 透明悬浮窗。
  - **后**：只有通知内容真变了才刷新通知栏，今日数字与首页/小组件完全一致；无障碍服务少挂一个无用 Overlay 窗口，减少系统窗口管理负担。常驻前台服务保活能力保持完整（`onCreate` 依然第一时间 `startForeground` 满足 Android 前台服务启动时限要求，**绝不因优化延迟首次 `startForeground` 导致 `ForegroundServiceDidNotStartInTimeException`**）。
- **是否影响业务功能**：保活前台服务继续运行，无障碍服务照常监听识别；清理的 `keepAliveView` 已 Grep 确认 7 处引用全在自身创建与销毁代码中，无任何业务引用。通知外观布局（`RemoteViews` 布局资源）不变。
- **是否影响兼容性**：不修改表结构与配置格式；移除 Overlay 创建后用户在“无障碍设置”里少依赖一项悬浮窗权限（如果用户没授予悬浮窗权限，以前 `setupKeepAliveWindow` 本来就不添加，现在完全不添加，行为一致）。
- **如何测试**：
  1. 生命周期测试：反复冷启动、切后台、切前台、灭屏/亮屏 30 次，用插桩计数确认 `startForeground` 仅初始调用一次，且每次启动后 `dumpsys activity services io.github.poorka.booka` 显示服务 `isForeground=true`（防止出现未按时进入前台崩溃）。
  2. 刷新计数测试：修改一笔 3 年前历史账单，确认今日数字不变且 `NotificationManager.notify` 调用次数为 0；修改一笔今日账单确认通知数字更新一次且与首页一致。
  3. 窗口检查：`adb shell dumpsys window windows`（用户授权真机测试时）确认 Booka 进程不再持有 1×1 的 Overlay 窗口，且无障碍服务 `dumpsys accessibility` 中连接状态正常、连续运行 24 小时未被系统解绑。
- **如何回滚**：通知逻辑和 Overlay 移除分两个提交；若个别 ROM 反馈去掉 Overlay 后保活变差，单独 revert Overlay 移除提交即可恢复，不影响通知合并优化。

---

### OPT-P2-6：后台周期 Worker 与闹钟幂等调度、按业务存在性门控与裸线程收敛

- **对应问题**：`PERF-018`（中）
- **解决什么问题**：3 个周期 Worker 每次启动 `UPDATE` 重排写 WM DB；1h 周期记账无规则空跑写事务并与 `onResume` 裸线程重复触发；计息闹钟每次启动重设 `RTC_WAKEUP`；高频路径裸 `new Thread`。
- **为什么要修改**：消除无业务产出的后台进程拉起、空写事务与重复系统调度写库，直接降低待机耗电与后台资源占用，同时完全保留周期记账、计息与资产提醒的真实业务功能。
- **修改哪些文件**：
  - `MyApplication.java`（151–247 初始化块）：
    - 引入一次性迁移标记（如 SP `keepalive_worker_policy_v2_done`）：升级后首次启动对旧 Worker 做一次清理/按当前设置重排（保证旧版本错误参数被刷新），此后统一用 `ExistingPeriodicWorkPolicy.KEEP` 排入周期 Worker；后续用户真正修改设置开关/频率时通过统一的 `WorkerScheduleManager` 显式 `UPDATE`。
    - 周期记账 Worker 排入前先检查是否存在启用的周期规则/待结算预生成账单（用只读 count 查询在后台执行器查，不为查询开写事务）：不存在时不排（若已存在旧周期 Worker 则 `cancelUniqueWork` 停掉）；存在才 `KEEP` 排入。在周期规则创建/启用/删除处同步调用该方法刷新门控（新建规则立即生效，不依赖重启 App）。
    - 计息闹钟调度检查：`DailyInterestService.scheduleAlarm` 内部先检查 SP 中已记录的闹钟目标参数（启用状态+账户利率存在标记+目标时间），参数未变且闹钟已经设过则不重复调 `setRepeating`；无计息资产时不设置闹钟。
  - `util/RecurringTransactionManager.java`（194–221）：
    - 拆成两步：先在事务外用只读查询 `getPendingActivationTransactionsSync(now)`（纯 SELECT 走现有 `isSettled` 或 `scheduledExecuteTime` 索引，确认 EXPLAIN 命中索引）检查是否为空；**为空直接返回 0，不开 `runInTransaction` 写事务**；非空才进入 `runInTransaction` 内再次复核并逐条激活与更新资产（保留 `ACTIVATION_LOCK` 防并发）。
  - `MainActivity.java`（324–330）：`onResume` 激活检查加 `lastActivationCheckMs` 内存节流（距上次检查 < 10 分钟跳过；新建规则或跨天时强制检查一次），并把裸 `new Thread` 改为投递到统一后台执行器。
  - `SettingsActivity.java`（13 处裸 `new Thread`）等高频入口：挑选非特殊并发顺序依赖的裸 `new Thread` 替换为具名缓存线程池（避免到处创建匿名 `Thread-123`），保持原有执行顺序与回调线程（确保 UI 回调 post 主线程）不变。不盲目机械替换全部 53 处。
- **修改前后的行为差异**：
  - **前**：每次冷启动都写 3 次 WM DB 重排 Worker；无周期规则用户每小时空开一次写事务；频繁切前后台反复触发激活查询；计息闹钟每次启动重设。
  - **后**：配置未变时启动对 WM DB 零写入；无周期规则时周期记账 Worker 不存在或不被空跑；空查询不再拿写锁；`onResume` 10 分钟内不重复查询；闹钟只在状态变化时重设。**有规则时周期账单依然按时生成、计息依然每天执行，业务结果不变。**
- **是否影响业务功能**：周期记账本身按“天/周/月”粒度计算应执行日期，系统 Doze 延迟几分钟~几十分钟本就存在，改为存在性门控不影响任何到期账单的生成；计息按自然日补算逻辑（含 `<0.004` 累积逻辑）保持不变，用户利息一分不少。无障碍服务监听与弹窗不受任何影响。
- **是否影响兼容性**：不改数据库表结构与版本；一次性迁移标记放在普通 SP（默认值 false 对老用户平滑执行一次清理后写 true）。不新增或取消 Android 权限。
- **如何测试**：
  1. WorkManager 幂等测试（`androidTest`）：无周期规则账号冷启动两次，`RecurringTransactionWorker` 不在已排 WorkInfo 中；新建一条周期规则后该 Worker 出现；连续触发两次 App 启动初始化，`WorkInfo.generation` 不变（证明未发生多余 `UPDATE`）。
  2. 空事务测试：无待激活账单时调 `RecurringTransactionManager` 激活，查询拦截器/事务回调统计 `beginTransaction` 写事务次数为 0；插入一条到期预生成账单后调用一次，验证账单激活、资产更新只执行一次（重复调用幂等）。
  3. 计息幂等测试：有计息资产时连续 3 次调用启动调度，`AlarmManager` 设置次数只发生 1 次；次日闹钟触发后核对计息金额与旧算法逐分计算结果一致。
  4. Battery Historian 8 小时静置对比（授权真机测试后执行，结果填 `PERFORMANCE_BASELINE.md`）。
- **如何回滚**：每个调度点独立小提交，支持单独 revert；因调度更改都幂等，回滚代码后下一次冷启动通过一次性清理标记或手动重新排程即可恢复旧调度，不损坏任何已生成的账单数据。

---

### OPT-P2-7：日志中心增量追加写、原子替换、去主线程读盘与开关严格守卫

- **对应问题**：`PERF-019`（中）
- **解决什么问题**：`saveLogsToDiskNow` 每次全量重写最多 2500 条 JSONL 且先 `delete()` 再 `rename`（非原子）；`scanRunnable` 在日志开启时于主线程 `loadLogsIfNeeded` 同步解析 JSON；节点树每节点 text/desc 各跑 8 次正则脱敏；`handleAlipayHiddenRootOcrFallback` 在开关关闭时也调 `addLog` 触发写盘。
- **为什么要修改**：日志中心本应是辅助排障工具，不应在开启时让应用更卡、主线程读盘、磁盘疯狂重写并冒日志文件损坏丢失风险。
- **修改哪些文件**：
  - `util/AutoTrackLogManager.java`：
    - `addLog`（无障碍业务日志入口）：方法首行检查 `isLogEnabled()`，开关关闭直接 `return`（不加入内存列表、不 `scheduleSave`）；logcat 捕获路径保留独立开关守卫（`isLogcatCaptureEnabled`）与业务日志互不混淆。
    - 持久化改为**专用单线程执行器增量追加写**：记录已落盘游标 `lastPersistedSeq`（给每条 `LogEntry` 分配单调递增 `seq` 序号），每次 `flush` 只把内存 `logs` 中 `seq > lastPersistedSeq` 的新增条目写成 JSONL 行以 `FileOutputStream(file, true)` 追加写入（worker 内执行，不碰主线程）。
    - 文件大小超过阈值（如 8MB）时在 worker 内做压缩轮转：把最近 N 条写入 `.tmp` 后通过 `AtomicFile` 或 `Files.move(..., REPLACE_EXISTING)` 原子替换原文件（**删除 `file.delete()` 再 rename 的旧写法**），或者切分新段文件保留最近 2 段。提供后台 `clearLogsOnDisk()` 在用户在 UI 清空日志时同步截断文件并重置 `lastPersistedSeq`，保证重进 App 不会把已清空日志读回来。
    - `loadLogsIfNeeded` 改为异步加载接口（或仅限日志查看页在 `Dispatchers.IO`/后台线程调用），历史文件解析不在主线程执行。
  - `SelectToSpeakService.java`：
    - 删除 `scanRunnable`（423 行）中的 `AutoTrackLogManager.loadLogsIfNeeded(...)` 调用（扫描抓新日志只需要往内存缓冲追加，完全不需要为了写新日志先读旧日志文件）；
    - `collectNodeTreeLines` / `logNodeTreeSnapshot`（825–901）：先拼接好整块节点的原始 text/desc 行文本，再**对整块字符串调用一次 `LogRedactor.redact` 返回脱敏结果**（不修改 `LogRedactor.redact` 内部 8 步顺序保证 100% 脱敏等价），把 2400 次 redact 调用降为每个快照块 1 次（或少数几块），消除主线程大量正则分配；
    - 确认 `handleAlipayHiddenRootOcrFallback`（302/311 行）加上开关守卫后自动受控（内层守卫统一兜底，外层也可加 `if (AutoTrackLogManager.isLogEnabled(this))` 提前减少字符串构造）。
- **修改前后的行为差异**：
  - **前**：开关关闭时特定兜底路径也会写盘；开启时每 1.5s 全量重写多 MB 文件、先删后改名易丢日志、主线程读 JSON 和上万次正则替换。
  - **后**：开关关闭时业务日志路径零写入零写盘；开启时主线程只做轻量内存文本收集（脱敏在 worker 落盘或快照块一次完成——把脱敏也放到 worker 落盘前做更好！这样主线程连脱敏 CPU 都不花：内存列表存原文仅在私有受保护内存，落盘和展示导出时统一脱敏；不过为安全起见即便内存也建议脱敏，折中采用“主线程只拼纯字符串，worker 落盘前统一做脱敏”，而内存查看页展示时也调脱敏输出，确保任何出口都不泄露敏感号码）。综合考虑**安全性与性能**：把脱敏放在**后台 worker 落盘前与 UI 读取展示前**两个统一出口执行，主线程快照采集只拼接 StringBuilder 不跑正则——主线程成本降至最低，同时所有对外可见/落盘的文本 100% 经过 `LogRedactor.redact` 脱敏（要求所有读取 `logs` 的 getter 返回脱敏后的副本，且禁止外部直接拿未脱敏内部列表引用）。实施时审计 `AutoTrackLogManager.getLogs` 的所有调用方，确保返回的是脱敏后的防御性拷贝！
- **是否影响业务功能**：只涉及诊断日志，不触碰自动记账任何逻辑；日志内容字段格式（JSONL 各字段 key）保持兼容，旧日志文件能继续读取，新写入行也能被原解析器解析（`seq` 可选字段不加进 JSON 避免影响旧解析器——游标只存在内存由文件字节偏移量或最后一条 seq 内存跟踪即可）。
- **是否影响兼容性**：日志文件仍是 JSONL 格式，旧行和新行结构一致，兼容旧日志查看页解析；进程强杀最多丢最后一批未 flush 的诊断日志，不影响账单和指纹数据。
- **如何测试**：
  1. 开关关闭测试：关闭所有日志开关，触发支付宝隐藏根 OCR 兜底路径，断言 `logs` 列表长度不变且 `app_logs.jsonl` 文件不存在或大小/mtime 不变。
  2. 脱敏安全测试：构造含手机号、身份证、银行卡号、长数字订单号的节点树生成快照，分别检查：①后台写盘后读出的每一行文件文本不含完整敏感号码；②UI `getLogs` 返回列表不含完整敏感号码；与旧版逐节点脱敏结果对比（所有号码位置均正确打码）。
  3. 崩溃安全与原子性测试：写入中途 kill 进程（测试沙箱），验证磁盘上的日志文件要么完整旧版要么完整新版，绝不出现半个 JSON 或文件消失；清空日志后重启验证文件与内存均已清空。
  4. IO 写入量对比：模拟 500 次扫描，统计 `app_logs.jsonl` 所在文件总写入字节数（优化后应为增量追加大小，对比旧版全量重写减少一个数量级以上）。
- **如何回滚**：日志模块完全独立，单独 revert 即可；新格式仍是相同 JSONL，回滚旧代码可直接读取新日志文件无需数据迁移。

---

### OPT-P2-8：小组件统一事件驱动快照刷新（覆盖全部 18 个组件）与去重查询

- **对应问题**：`PERF-020`（中）
- **解决什么问题**：12 个 Miuix 小组件不在 `WidgetUtils.updateAllWidgets` 刷新范围，记账后最长 30 分钟才更新；经典 6 个组件各自查重复的 SUM SQL；多处分散调用 `updateAllWidgets` 缺少防抖合并。
- **为什么要修改**：让小组件“记账即更新”且不是靠增加轮询频率实现；补齐 Miuix 组件后，保留 30min 周期仅做兜底，整体反而更省电更实时。
- **修改哪些文件**：
  - 新增 `widget/WidgetUpdateCoordinator.kt`（或在 `WidgetUtils.java` 扩展）：
    - 暴露 `fun requestUpdate(context: Context)`：内部用 `@Volatile pendingGeneration` + `WidgetUtils.WIDGET_EXECUTOR` 单线程做 **300ms 合并防抖**（多次调用只执行最后一次刷新）；
    - 刷新任务开头先通过 `AppWidgetManager.getInstance(context)` 查询全部 18 个 provider 的 `getAppWidgetIds`，**所有 provider 的实例数组全为空则立即 return**（用户桌面没放小组件时零 SQL 零广播）；
    - 有实例时先查一次共享公共快照 `WidgetSummarySnapshot`（今日收入、今日支出、本月支出、月预算、预算剩余、包含的账本范围——与 `includeInTotal` 过滤统一口径），传给所有需要这些公共字段的经典与 Miuix 组件；特殊组件（模板/报销/特定资产）按需执行各自的专用查询；
    - 统一复用 `WidgetUtils.WIDGET_EXECUTOR` 单线程执行（合并掉 `MiuixSummaryWidgets.kt` 等文件额外的静态 Executor 以减少常驻线程数，确保 `goAsync` 的 `pendingResult.finish()` 在 finally 中被调用——若 Coordinator 直接调用内部渲染方法则不必走广播 `onUpdate`/`goAsync`，**不走广播直接在 Coordinator 后台线程查询并调用 `AppWidgetManager.updateAppWidget(ids, views)` 最干净**：省掉一轮 Intent 广播分发和 Manifest Receiver 冷启动开销！系统主动添加组件或周期更新走 `onUpdate` 时，内部委托给同一个渲染函数）。
  - 12 个 Miuix 小组件类与 6 个经典小组件类：把“查询数据 + 构建 RemoteViews + `updateAppWidget`”抽成内部渲染函数（支持传入共享快照参数，参数为 null 时自行查询以保持系统 `onUpdate` 独立可用）；保留原 `onUpdate` 入口兼容系统调用。
  - 触发点收敛：把 `FinanceViewModel` 各处、`persistTransactionSyncInternal` 及其后处理、`TransactionDedupEngine` 等分散直接调 `updateAllWidgets` 的位置统一改为调 `WidgetUpdateCoordinator.requestUpdate(context)`（保证新增、编辑、删除、撤销、批量操作、资产余额/预算变动全部覆盖触发）。
  - **所有 `widget_info` XML 的 `updatePeriodMillis` 保持原值（30 分钟/1 小时）不动**——不缩短（避免增加周期唤醒）、也不清零（保留跨午夜/漏事件兜底；由于有事件即时刷新，平时周期更新到时发现内容未变也会快速完成）。
- **修改前后的行为差异**：
  - **前**：经典组件记账即刷但各自重复查 SQL，Miuix 12 个组件最长 30 分钟不刷新；桌面无组件时仍可能向 6 个类逐个广播（尽管类内 `getAppWidgetIds` 空跳过）。
  - **后**：桌面有任一小组件时，记账/删除/改预算后 0.5~1 秒内所有相关组件（包括全部 12 个 Miuix 组件）同步更新为正确数字；一次刷新只算一轮公共聚合查询；桌面无组件时不执行任何小组件 SQL。
- **是否影响业务功能**：只增强桌面组件数据及时性与一致性，不改记账业务本身；小组件点击跳转（快速记账、打开对应 Tab）PendingIntent 行为保持不变。
- **是否影响兼容性**：不改小组件 provider 类名、authority、布局 XML 资源 ID 和 XML 元数据，用户已放到桌面上的小组件升级后完全无需重新添加。
- **如何测试**：
  1. 18 组件全覆盖测试：在测试设备桌面（或测试 `AppWidgetHost`）添加全部 18 种组件，执行新增支出、删除、修改金额、撤销、资产互转、修改月预算，断言 18 个组件都在 2 秒内更新到正确值（特别验证 12 个 Miuix 组件不再等 30 分钟）。
  2. 空实例零查询测试：移除桌面所有小组件后记账 10 笔，查询拦截器确认没有任何小组件专用 SQL 被执行。
  3. SQL 合并计数：桌面同时放置 5 个都展示今日支出的组件，记账 1 笔后统计“今日 SUM 查询”执行次数（优化前约 5+ 次，优化后 = 1 次共享快照查询）。
  4. 跨午夜测试（修改系统时间或注入时钟测试）：验证跨天后小组件日期口径切换正常（保留的 `updatePeriodMillis` 兜底与 `DATE_CHANGED` 行为配合正常）。
- **如何回滚**：`WidgetUpdateCoordinator` 独立封装，回滚该提交即可恢复原 `WidgetUtils.updateAllWidgets` 广播方式，桌面小组件布局和 provider 声明未变，无残留兼容问题。

---

## 7. P3：架构和代码质量优化

> P3 的目标是把已验证有效的优化固化成“改不坏”的结构，进一步降低维护成本。**只有 P3-1（值对象/Builder）和 P3-4（外围小修）有一定直接防错/微收益，其余主要是可维护性收益，不以直接性能提升为宣传点，严禁夸大。**

### OPT-P3-1：用不可变值对象 + Builder 收敛 24 参数重载并清理已证实死代码

- **对应问题**：`PERF-025`（低，含死代码、连续 4 个 `Runnable` 顺序隐患）、`PERF-016` 陷阱方法清理
- **解决什么问题**：10 个 `saveTransactionToDatabase`、6 个 `saveTransferToDatabase`、11 个 `showConfirmWindow` 重载出现连续多个 `String` 和连续 4 个 `Runnable` 位置参数，传错顺序编译器不报错；`startForegroundNotification` 死方法、`SILENT_AUTO_POST_MAX_AMOUNT` 死常量残留。
- **为什么要修改**：性能优化期间会有多处新代码调用保存/弹窗接口，若继续用 24 个位置参数传递极易把回调顺序写反导致“未保存却记指纹”或“保存成功不记指纹”，引发新的严重数据问题。
- **修改哪些文件**：
  - 新增 `util/autotrack/TransactionSaveCommand.java`（不可变对象 + Builder，字段包含全部保存参数，四个回调用具名 Builder 方法 `.onSaved(...) .onFailed(...) .onDuplicate(...) .onCommitted(...)`，Builder 默认值与现有核心重载默认参数一一对应）。
  - `SelectToSpeakService.java`：
    - 内部保留唯一核心保存实现（例如 `saveTransactionInternalAsync(TransactionSaveCommand cmd)`，内部执行与当前最终重载完全相同的逻辑）；
    - 现有 10 个 `saveTransactionToDatabase` 重载**保留签名不变**（外部 19 个调用文件完全不用改），但内部全部改为 `new TransactionSaveCommand.Builder(...)...build()` 委托到核心方法——编译器验证委托无遗漏后，彻底消除后续内部逻辑分叉；
    - 同理收敛 `saveTransferToDatabase` 和 `showConfirmWindow` 的重载为薄委托；
    - 删除死代码：`startForegroundNotification` 死方法（先确认无反射及 channel 常量其他引用）、`SILENT_AUTO_POST_MAX_AMOUNT` 常量与旧注释、0 调用调试树打印方法（3673–3715、4783–4825 附近确认无调用后删）、`MiuixRecordPage.kt` 中已计划删除的 132–703 死类（若 P2-2 已删则此处跳过）。删除前统一全仓 grep `Class.forName` / `getDeclaredMethod` / Xposed Hook 字符串确认无反射引用（特别检查 `app/src/main/java/com/example/budgetapp/xposed/` 目录是否 Hook 了 `SelectToSpeakService` 的任何私有方法——**如果发现 Xposed 模块通过反射 Hook 或调用本类方法，被 Hook/被调的方法签名一个都不能动！**）。
- **修改前后的行为差异**：运行时所有旧调用入口委托到同一实现，字段值、默认值、回调触发时机和线程（主线程 post 或后台直接 run）与旧重载**100% 一致**；代码层面消除了重复签名分叉和参数错位风险。
- **是否影响业务功能**：只要委托映射和回调执行线程保持一致，业务行为零变化。
- **是否影响兼容性**：外部公开静态方法签名全部保留，二进制/源码完全向后兼容（对 Xposed 反射兼容也最好）。
- **如何测试**：
  1. 反射/Hook 审计脚本：grep 全仓字符串 `"SelectToSpeakService"` 附近是否有方法名字符串（`getDeclaredMethod("...")`、`hookMethod`），列出受保护方法签名白名单。
  2. 委托等价测试：对每个保留的旧重载传入特征参数值（每个 String 传不同标记如 `"P1","P2"...`），Mock/拦截核心方法或直接在隔离测试库执行保存，验证核心方法收到的每一个字段与旧重载原默认补参值一一对应，四个回调各自在预期时机触发。
  3. 编译检查（授权后本地执行 `.\build.cmd` 或编译任务）与既有单测。
- **如何回滚**：每个方法族收敛一个独立提交，可直接 revert 恢复原重载方法体。

---

### OPT-P3-2：将确认队列、持久化写入与账户/分类副作用收敛到独立 Manager（脱离 Service 静态上帝类）

- **对应问题**：`PERF-025` 与 `PERFORMANCE_ARCHITECTURE.md` 架构风险（Service 承载数据库写事务、UI 直接调 Service 静态方法）
- **解决什么问题**：`persistTransactionSyncInternal`（212 行事务+学习+标签+小组件+WebDAV+通知）写在无障碍 Service 里，导致非无障碍入口（短信、通知、AI、手动确认）也要依赖 `SelectToSpeakService` 静态类，耦合重且难写隔离测试。
- **为什么要修改**：提升可测试性与可维护性，让数据库写入压测和事务测试可以直接在 `androidTest` 中针对独立 Writer 类运行而无需拉起无障碍服务。**注意：这是结构性整理，直接运行时性能收益很小，主要收益是降低后续优化难度与回归风险，因此排在 P3 且要求纯移动不改逻辑。**
- **修改哪些文件**：
  - 新增 `transaction/AutoTrackTransactionWriter.java`（普通类，构造接收 `AppDatabase`/`Context`）：把 `persistTransactionSync` / `persistTransactionSyncInternal` 及保存后的统一副作用钩子（商户记忆、标签使用记录、向量学习入队、Widget Coordinator 刷新、WebDAV 触发、超级岛通知）原样移入，对外暴露 `saveSync(TransactionSaveCommand cmd)` 同步方法与 `saveAsync(cmd)` 投递 `databaseWriteExecutor` 方法。
  - `SelectToSpeakService.java` 中原 `persistTransactionSync` 等方法改为**一行静态委托**到 `AutoTrackTransactionWriter`（外部 19 个调用 Service 静态保存方法的文件可暂时不改，后续逐个改为注入/直接调用 Writer），`openConfirmPopup` 以外的保存静态方法同理保留兼容委托。
  - 后续再把 `openConfirmPopup`/`presentConfirmPopup` 的队列和状态管理抽成 `AutoTrackConfirmCoordinator`（纯 Java 管理队列与状态，通过接口回调 Android 窗口启动），Service 仅负责系统无障碍事件与生命周期。
- **修改前后的行为差异**：事务 SQL、资产扣减规则、回调顺序、副作用调用顺序与原代码完全一致（逐行纯剪切移动，不改一行逻辑）。
- **是否影响业务功能**：纯委托移动，业务功能不变；特别注意所有副作用原本是在事务内还是事务提交后执行——**保持原有的执行先后顺序**（比如原本 `onCommitted` 在事务提交后调用，移动后仍在事务提交后执行）。
- **是否影响兼容性**：不改数据表、不改 SP 格式；公开委托方法签名保留。
- **如何测试**：把 `PERFORMANCE_TEST_PLAN.md` 中的保存事务隔离测试（同额多笔、并发防重、资产余额一致性、失败回滚）直接针对新的 `AutoTrackTransactionWriter` 跑，覆盖普通/退款/负债/借贷/多账本/AA 分支；对比移动前后同一测试序列的数据库最终快照。
- **如何回滚**：纯移动提交 revert 即可恢复原位置代码。

---

### OPT-P3-3：冷启动主线程减负与 Baseline Profile 正式生成

- **对应问题**：`PERF-022`（低）
- **解决什么问题**：规则热更新覆盖包在 `onCreate` 主线程读 JSON 解析并合并写回；`ScreenshotBubbleWatcher.cleanupLegacyNotification` 未走延迟；`baseline-prof.txt` 仅 59 行类级规则覆盖不到 Compose 热点；`MiuixViewStyler.applyToActivity` 可能重复全树注入。
- **为什么要修改**：降低冷启动 TTID/TTFD 和首次 Compose 确认弹窗显示耗时。
- **修改哪些文件**：`MyApplication.java`、`recognition/RecognitionRulePackUpdater.kt`（提供后台线程 `applySavedOverrideAsync` 并在内存中通过 volatile 引用原子替换覆盖词集与规则列表，写回持久化文件在后台合并执行）、`capture/ScreenshotBubbleWatcher.kt`（清理通知逻辑纳入 `sync` 开关分支或 IdleHandler 延迟）、`util/MiuixViewStyler.kt`（根 View 打主题版本 tag，已处理且主题未变时跳过重复全树遍历）、新增 `:benchmark` 模块生成正式 `baseline-prof.txt`（详见 `PERFORMANCE_TEST_PLAN.md` 6.3 节）。
- **修改前后的行为差异**：冷启动主线程在已下载规则覆盖包的情况下不再同步读+解析+写回规则 JSON；Baseline Profile 从 59 行手写类规则扩充为真机采集的热点方法/类 Profile 打入 Release 包，提升首次启动与弹窗代码的 AOT 执行比例。
- **是否影响业务功能**：规则覆盖包定位是“内置规则的补充/兜底”，后台加载完成前先用内置默认规则保底，加载完成后原子替换 `volatile` 引用，用户侧无感；已覆盖的词表语义与原来完全一致。
- **是否影响兼容性**：无数据格式变化；Baseline Profile 文件由 Android Gradle Plugin 标准打包，Android 7+ 系统 ART 原生支持（低版本忽略也不会出错），Release 包分发方式完全不变。
- **如何测试**：Macrobenchmark `StartupTimingMetric`（Cold，20 次迭代）对比 `CompilationMode.None` 与带 Baseline Profile 的 `CompilationMode.Partial(BaselineProfileMode.Require)` 的 TTID/TTFD；Perfetto 验证启动主线程无规则 JSON IO；回放测试确认热更新覆盖规则在后台加载完成后正确参与匹配。
- **如何回滚**：`MyApplication` 初始化顺序调整可单独 revert；`baseline-prof.txt` 是纯数据文件，回滚或缩小 profile 文件不影响功能正确性。

---

### OPT-P3-4：外围默认关闭子系统小修（截图气泡事件合并与 MCP 无异常轮询）

- **对应问题**：`PERF-023`（低，截图气泡默认关）、`PERF-024`（低，MCP 默认关）
- **解决什么问题**：截图气泡开启时全图库变更无合并协程查询；MCP 开启时每秒一次 `SoTimeout` 异常轮询且类注释写“只读”与实际写工具不符。
- **为什么要修改**：小改动消除开启这些可选功能时的无意义后台开销和文档误导；同时顺带核查 MCP 写工具是否复用统一资产/去重事务（数据安全核查）。
- **修改哪些文件**：`capture/ScreenshotBubbleWatcher.kt`（改用 `Channel.CONFLATED` 单消费者协程合并图片变更事件，非 rowId 集合 URI 查询加宽松 60s 时间预筛，`looksLikeScreenshot` 小写局部复用）；`mcp/McpLocalServer.java`（去掉 `setSoTimeout(1000)` 改为纯阻塞 `accept()`，在 `stop()` 中置 `running=false` 并 `serverSocket.close()` 唤醒退出；`RejectedExecutionException` 回写 HTTP 503 JSON-RPC 错误并关闭 socket；修正类注释说明写工具及权限开关）。
- **修改前后的行为差异**：关闭状态下两者本来就不运行，行为完全不变；开启后截图气泡在批量图片变更时只处理最新一次合并事件，MCP 空闲时线程挂起在 `accept()` 零 CPU 周期唤醒。
- **是否影响业务功能**：不影响主记账流程；截图气泡真实截图不漏弹；MCP 启停与查询接口正常工作。
- **是否影响兼容性**：MCP 监听端口、HTTP/JSON-RPC 协议与 token 校验方式完全不变；截图气泡偏好 key 不变。
- **如何测试**：截图气泡连续存 20 张普通照片 + 3 张截图测试查询次数与气泡准确性；MCP 连续 20 次 start/stop 重启端口测试与 50 并发请求测试（PERF-023/024 验证节）。额外审查 `McpTransactionWriter.java` 确认写账单是否同步更新资产余额、去重指纹与自动同步触发（若发现绕过统一持久化导致余额不同步，单独作为 Bug 报告给用户确认后修复，不在本性能小修中偷偷改业务行为）。
- **如何回滚**：两个文件各自独立提交，revert 即恢复原实现。

---

### OPT-P3-5：按渠道纯剪切拆分 `SelectToSpeakService` 超大 Handler 群（结构治理，放最后）

- **对应问题**：`PERF-025`（低）与上帝类维护成本
- **解决什么问题**：`SelectToSpeakService` 6748 行中渠道 Handler 群占 3000 余行，认知负担重，导致每次性能改动都面对超大文件。
- **为什么要修改**：降低代码维护与评审难度，**必须放在 P0–P2 全部稳定、快照与测试护栏齐备之后**，纯剪切移动不改一行解析规则逻辑，对运行时性能收益预期很小（主要减少首次类加载的方法验证元数据与提升可维护性），不为性能指标服务。
- **修改哪些文件**：新建 `com/example/budgetapp/autotrack/wechat/WeChatPageHandlers.java`、`alipay/AlipayPageHandlers.java` 等渠道 Handler 包（注意：**保留原 `SelectToSpeakService` 的 public static 方法委托壳**，以兼容任何外部对 `SelectToSpeakService.handleXxx` 的调用或 Xposed 反射 Hook）；`buildParserRegistry` 注册项指向迁移后的实现。
- **修改前后的行为差异**：方法体逐字剪切移动、参数与返回值不变，解析行为 100% 一致。
- **是否影响业务功能**：纯代码位置移动，逻辑不变。是否影响兼容性：若保留原静态委托签名则完全兼容。
- **如何测试**：Xposed 反射引用审计 + 全量回放黄金集对比拆分前后每个样本输出 100% 一致 + 授权后本地编译验证。
- **如何回滚**：按渠道分提交，每次只拆一个渠道（如先拆淘宝/抖省省小渠道验证模式，再拆京东/美团，最后拆微信/支付宝），单渠道出问题单独 revert。

---

## 8. P4：长期性能维护和自动化监控（方案）

P4 属于持续机制建设，**不涉及修改现有 CI 工作流**。所有自动化脚本只放在本地开发环境或独立目录手动执行，是否执行由用户决定：

1. **本地性能回归手册与一键脚本（仅本地脚本，不触发 GitHub Actions）**：
   - 在仓库外或项目工具目录提供文档化命令清单（不自动运行）：
     - 本地 JVM 基准与回放准确率校验命令（`.\build.cmd :app:testDebugUnitTest --tests ...` 指定类）；
     - 隔离设备 Macrobenchmark 运行命令与结果 JSON 收集脚本（解析 Macrobenchmark 输出的 `benchmarkData.json` 提取 `timeToInitialDisplayMs`、`frameDurationCpuMs` 等指标生成 Markdown 对比表）；
     - Perfetto trace 采集脚本模板（预设 20 秒时长、`sched`/`freq`/`view`/`am`/`binder_driver` atrace 类别），配 Perfetto SQL 查询模板直接算出 `scanRunnable`、弹窗首帧和 SP commit 的主线程耗时统计。
   - **明确纪律**：绝不修改 `.github/workflows/android-ci.yml`、`autotrack-v2-tests.yml` 或 `pages.yml`；绝不通过脚本调用 GitHub API 触发 `workflow_dispatch`；绝不重跑用户指定的历史 `unit-tests` Job。性能门禁只在本地授权运行时由人工看报告判断，不做云端自动卡 PR 门禁（云 runner 性能噪声大，做硬门禁容易误伤）。
2. **Baseline Profile 持续更新机制**：
   - 每当首页结构、底部导航、确认弹窗首屏布局或核心解析入口发生重大变化时，在本地真机重跑一次 `BaselineProfileGenerator` 更新 `baseline-prof.txt`（保持 `profileinstaller` 打包），并在 PR 中附上更新前后 Macrobenchmark 启动对比结果。
3. **数据库性能护栏清单（测试代码层，非 CI）**：
   - 维护一个 `DaoQueryPlanCatalog` 测试类，列出核心 20~30 条 DAO SQL 的基准 `EXPLAIN` 期望（如“必须走索引 SEARCH 且不得出现对 `transactions` 全表 `SCAN`”），在本地运行 `androidTest` 指定测试类即可检查是否误写全表扫 SQL；配合 1k/10k/50k 压测类作为大版本发布前手动验收清单。
4. **线上可观测性（轻量、默认关闭或极低频、绝不采集敏感账单明文）**：
   - 若要长期监控真实用户卡顿，建议使用系统级 `ApplicationExitInfo`（Android 11+ 查询 ANR 历史，无敏感信息，只在用户主动反馈问题时导出诊断）与本地匿名性能计数器（如记录最近 50 次 `scanRunnable` 耗时和 Engine 队列深度的滑动统计，仅保留数值和包名类别，不记录金额/商户/文本原文；用户点击“导出性能诊断”时才生成报告）。
   - 严禁在诊断统计中落盘原始账单金额、卡号、商户隐私文本（配合现有 `LogRedactor` 规范执行）。
5. **文档与契约同步纪律**：
   - 建立“代码行为变更时同步更新 `AGENTS.md`”的检查清单（尤其是涉及静默/确认策略、去重键、包名匹配、资产规则的改动），杜绝再次出现“文档写 ≥0.85 静默入账而代码早改为全确认”这种危险漂移。

---

## 9. 业务保护专项验证矩阵（每个 P 阶段发布前的准出标准）

| 保护领域 | 专项测试场景 | 准出标准（硬性） | 适用阶段 |
| --- | --- | --- | --- |
| 确认弹窗保留 | 遍历全部实时来源（无障碍渠道 Parser、统一管道、自定义规则、OCR 兜底、支付通知、银行短信、小爱实时）投递候选 | **100% 走 `CONFIRM_POPUP` 弹确认窗**，无任何路径未经确认直接写 `transactions` 表 | P0/P1/P2/P3 每次提交 |
| 不漏记-真实同额多笔 | 5 笔相同金额相同方向（不同商户/不同时间秒）间隔 5~20 秒连续发生 | 5 笔**全部弹出**确认窗（或排队依次弹出供确认），一笔不少 | P0-2 及以后 |
| 不漏记-取消后再付 | 第 1 笔确认窗点取消，10 秒内又付一笔同额 | 第 2 笔正常弹窗 | P0-2 及以后 |
| 不漏记-用户确认落库 | 同分钟同店同额两笔无单号账单，用户分别点击两次保存 | 数据库新增 **2 行**，资产余额变动 **2 次** | P0-1 及以后 |
| 不重记-跨通道同报 | 同一笔订单号相同的交易由无障碍和通知在 2 秒内同时上报 | 队列合并为 **1 个**确认项，用户确认一次只落 **1 行**、资产只变 **1 次** | P0-2 及以后 |
| 不重记-防连点与重试 | 保存按钮快速点击 5 次；保存请求因网络/超时误判重试 | 最终落库 **1 行**，指纹正确记录，资产只变一次 | P1-4 及以后 |
| 微信识别 | 支付成功页、账单详情页、转账、红包/立减金组合支付、已全额退款账单回放集 | 商户/金额/时间/立减优惠/支付方式准确率 = **基线 100%** | 全部阶段 |
| 支付宝识别 | 账单详情、支付成功、组合支付 `&`、优惠抵扣、花呗分期、余额宝/余额区分回放集 | 字段准确率 = **基线 100%**，0 元立减抵扣不误入 | 全部阶段 |
| 拼多多/云闪付/其他渠道 | 拼多多订单/支付、云闪付详情、抖音/美团/京东/淘宝/银行详情回放集 | 字段准确率 = **基线 100%** | 全部阶段 |
| 银行卡短信识别 | 主流银行（工行/招行/建行/农行/中行/交行/平安/浦发等）扣款/入账短信模板集 | 识别金额、方向、账户尾号准确率不低于基线 | 涉及 Engine/队列改动时 |
| 敏感页保护 | 密码输入页、验证码页、含安全键盘 hint 的页面 | 立即中止，**0 条**业务节点文本写入日志，**0 次**正则解析入账 | 全部阶段 |
| 无障碍服务长期可用 | 连续模拟 5 万次窗口事件 + 24 小时低频浸泡 | 服务绑定存活、节点回收配对正确、扫描成功率不衰减 | P0/P1/P4 |

---

## 10. 全局回滚策略、分支纪律与版本号纪律

### 10.1 分支与提交纪律（遵守项目规则）

- 当前仓库 `dev/main` 是远端默认分支，仓库存在多个并行会话工作树（`D:\Tally\.agents\worktrees\...`）。后续执行任何编码优化前：
  1. 必须先确认当前会话是否拥有主工作区操作权，避免与其他正在运行会话冲突（遵守 `AGENTS.md` 多会话规则：不修改正在运行会话的工作区、不切分支、不 stash）。
  2. 建议在独立功能分支或经用户批准的独立 worktree 中开发每个优化任务（分支名如 `perf/p0-save-merge-fix`），每完成一个可验证小步提交一个 commit，**commit 信息用中文**（例如 `fix(自动记账): 移除确认保存事务内模糊合并避免同额账单被吞`）。
  3. **不主动向上游或其他仓库发起 PR**；本地提交、推送或合回 `dev/main` 必须严格按用户明确指令执行。
  4. **不主动修改 `versionName`/`versionCode`**：按项目约定，版本号由 GitHub 发布工作流管理（`versionName` 现值 `4.4.4.1`，`versionCode` 现值 125，除数据库 Room `version` 仅在用户批准索引迁移时从 48 升 49 外，App 版本号不动）。本地不 commit `build.cmd` 与 `gradle.properties` 的本机改动，不打印/不提交 `keystore.properties` 与 `booka-release.jks`。
  5. 数据库 Room 版本若升过（例如 v49 索引精简），发布给用户后**代码回滚必须升新版本号加回迁 Migration（如 49→50 恢复索引）**，严禁直接降 Room version 触发破坏性降级清库。

### 10.2 分级回滚策略（按数据风险区分）

| 变更类型 | 代表任务 | 代码回滚难度与方式 | 回滚时数据安全性 |
| --- | --- | --- | --- |
| 纯算法/缓存/正则预编译/队列策略（无 schema 变更） | P1-1/2/3/6、P2-3/4/5/6/7/8 | 极低：单提交 `git revert` 即可 | 完全安全（表结构与 SP 格式未变，Gson 新增可选字段旧代码自动忽略） |
| 涉及 SP→文件存储迁移的改动 | P1-4（恢复快照改 `AtomicFile`） | 低：保留双读兼容一个版本期（读时先读新文件、无则读旧 SP；或回滚开关先同步回写） | 安全（回滚切换前先做一次快照回写同步，不丢待恢复草稿） |
| 仅数据库版本升级（索引精简） | P2-1 的 Migration 48→49 部分 | **特殊纪律：不在用户升级后降 Room version**；回滚索引结构必须发新升序迁移（如 49→50 恢复索引） | 遵循此纪律则用户数据 100% 安全；直接降 Room version 会触发 `fallbackToDestructiveMigration` 清库，**严禁这么做** |
| 架构纯剪切委托移动 | P3-1/2/5 | 低~中：按小步独立提交 revert，避免多步纠缠 | 安全（不改业务逻辑和数据） |

### 10.3 灰度与验证节奏建议

- 每个 P 阶段的变更合并前，先在本地完成该任务要求的全部 JVM 测试（用户授权执行）；
- 涉及去重、持久化、快照回收的改动（P0-1、P0-2、P0-3、P1-4）**强烈建议在测试沙箱/用户明确授权的测试设备上先跑 24~48 小时连续模拟使用与压力测试**，确认无漏记、无重复、无异常 ANR 后再广泛交付；
- 每次合并后在 `PERFORMANCE_BASELINE.md` 回填真实测量数据；如果某项优化实测“性能收益不明显但代码更复杂”，应果断回滚保持代码简洁（不为了保留优化成果而硬留复杂代码）。
