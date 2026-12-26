# Booka 完整性能审计报告（PERFORMANCE_AUDIT）

> 审计基准：`D:\Tally`，分支 `dev/main`，提交 `fe1c337876260dab0d316716933882893a925c82`（经 `ls-remote --symref origin HEAD` 核实与 GitHub `mikabuka114514/Booka` 默认分支最新提交完全一致，工作区干净无未提交改动）。
> 执行边界：仅第一阶段审计。未修改业务代码、未 commit/切分支/合并、未运行 Gradle 或测试、未连接真机做性能实测、未触发任何 CI（尤其未触碰被禁止的历史 `unit-tests` Job）。
> 配套文件：架构与模块见 `PROJECT_OVERVIEW.md`、`PERFORMANCE_ARCHITECTURE.md`；25 条问题 18 字段完整卡片见 `PERFORMANCE_ISSUES.md`；P0–P4 落地计划见 `PERFORMANCE_OPTIMIZATION_PLAN.md`；测试方案与基线见 `PERFORMANCE_TEST_PLAN.md`、`PERFORMANCE_BASELINE.md`。

> **审计基准与仓库演进时间线说明（重要）**：
> - **审计启动时（2026-12-26 15:30 核实）**：本地 `dev/main` 与 GitHub 远端 `origin/dev/main` 均为提交 **`fe1c337876260dab0d316716933882893a925c82`**（`versionName=4.4.4.1`，`versionCode=125`），工作区完全干净（`git status --short` 为空）。本套报告正文中引用的全部源码行号均严格对应这一不可变提交 `fe1c3378`（已用 `git show fe1c3378...:<path>` 逐点复核）。
> - **审计进行期间（16:21:18）**：仓库的其他会话/发布流水线在主工作区执行了提交与同步，将 `dev/main` 推进至 **`5bf1c432e57498eed95217fbd6e8f55b8a9191aa`**（`fix(UI): 修复效率工具箱独立打开闪退并精简统一三页顶栏更多菜单`），其父链包含发布流水线自动生成的版本同步提交 **`561b0b2f`**（`chore: sync version 4.4.4.2 to Gradle and release highlights [skip ci]`，把 `versionName` 改为 `4.4.4.2`）。截至交付前 `origin/dev/main` 已指向 `5bf1c432`，工作区除本审计新增的 7 个未跟踪 `.md` 报告外无未提交改动。
> - **本审计的独立性声明**：上述代码提交与版本号变更**均非本审计所为**；本审计未修改任何 `.kt`/`.java`/`.xml`/Gradle/CI/`AGENTS.md` 文件，未执行 commit/stash/checkout，未修改版本号，未触发任何 CI。工作区出现上述演进后，本审计立即改用不可变哈希 `fe1c3378...` 复核了所有引用行号。
> - **对审计结论的影响评估**：`git diff --stat fe1c3378..5bf1c432` 显示两提交之间仅改动 **6 个文件**——4 个 UI 文件的顶栏按钮/下拉菜单、`app/build.gradle.kts` 的版本号行、`release_highlights.json` 的新增亮点文本。**完全未触及**无障碍服务、节点采集、规则引擎、自动记账引擎、去重/指纹、数据库 SQL、导入导出、WebDAV 或后台 Worker；已逐项核对 diff 未触及 `prevTx`/`aggregate`/`produceState`/订阅逻辑。因此本审计全部性能与业务保护问题在当前最新 `dev/main`（`5bf1c432`）上依然成立。
> - **4 个 UI 文件行号对照（报告正文用 `fe1c3378` 值；当前磁盘 `5bf1c432` 值如下，方便直接翻阅最新源码）**：
>   - `miuix/record/MiuixRecordPage.kt`：死类 `class MiuixRecordPage` 在 `fe1c3378` 为 `132–703`（在 `5bf1c432` 中该类起始约 `138` 行）；活跃入口 `MiuixRecordTabScreen` 在 `fe1c3378` 为 `750` 行起（在 `5bf1c432` 为 `791` 行起），活跃订阅段在 `fe1c3378` 为 `860–887`（`firstDay` 864、`LaunchedEffect` 873、`produceState` 879；在 `5bf1c432` 对应为约 `900–928`，`firstDay` 905、`LaunchedEffect` 914、`produceState` 920）。
>   - `miuix/details/MiuixDetailsPage.kt`：`HorizontalPager` 与订阅段在 `fe1c3378` 为 `490–543`（在 `5bf1c432` 为 `477`、`490` 起）；`summary`/`groupedByDay` remember 为 `772/787`（在 `5bf1c432` 为 `778/793`）；`LazyColumn` 与按天 `groupedByDay.forEach` 列表块为 `801–884`（`hdr`/`card` key 852/858；在 `5bf1c432` 对应为 `807` 起、`groupedByDay.forEach` 857、`hdr/card` key 858/864）。
>   - `miuix/stats/MiuixStatsPage.kt`：`live`/`prevTx` 段在 `fe1c3378` 为 `421–455`（`prevTx` SQL 451；在 `5bf1c432` 对应约 `424–458`、`prevTx` SQL 454），`snapshot` 聚合 `457–494`（`aggregate` 485；在 `5bf1c432` 约 `460–497`、`aggregate` 488），`recurringCandidates` `496–504`（`detect` 502；在 `5bf1c432` 约 `499–507`、`detect` 505）。

---

## 0. 执行摘要：直接回答用户提出的核心问题

### 1）应用为什么可能卡顿？

卡顿主要不在“冷门的复杂算法”，而在**高频热路径上大量可避免的重复工作集中在主线程或跨线程同步等待**：

1. **无障碍扫描主线程负载过重且重复遍历**：每次页面变化经 80/180ms（快渠道）或 200/500ms（其他放行包）节流后，`scanRunnable` 在**主线程**执行多窗口根节点打分、最多 2500 节点的敏感页检测（每节点约 7 次属性 IPC + 32 个敏感词匹配）、最多十余个渠道 Handler 各自的 `flattenNodes`/`collectVisibleNodeTexts` 全树遍历，以及统一管道的 `NodeTextCollector.collectBoth`（最多 1200 节点）。单轮扫描叠加几千次 Binder IPC（`PERF-001`）。
2. **主线程循环内正则编译与字符串重复处理**：渠道 Handler 与辅助类大量使用 `String.matches(...)`（每次隐式编译 `Pattern`）和循环内 `Pattern.compile`（20+ 处）；`getTextOrDescription` 把 `getText()` 调两遍（多一倍 IPC）（`PERF-001`）。
3. **主线程加密写盘与同步 fsync**：确认弹窗展示、切后台 `ON_PAUSE`、入队、保存按钮点击都会调 `AutoTrackConfirmRecoveryStore.save` 执行 Gson 序列化 + Keystore AES-GCM（跨进程 IPC）+ SharedPreferences `commit()`（同步写盘 fsync）；保存按钮还在主线程跑带全局锁和 `Settings.Global` IPC 的指纹查重，与后台在锁内 `commit()` 的指纹线程争抢锁（`PERF-008`）。
4. **账户匹配跨池阻塞**：用户开启“自动资产匹配”后，`AutoAssetManager.matchAsset` 每次通过 `CountDownLatch(500ms)` 阻塞调用线程去等 `databaseWriteExecutor` 查两次 SQL，而且决策与流转匹配会按多个 hint 循环串行调用；主线程的自定义规则与关键词扫描路径也会直接调它（`PERF-006`）。
5. **UI 数据订阅过宽与多页同时重查重算**：首页默认订阅约 7 个月全列账单，表内任意写入都会重查并使年视图缓存失效；明细与统计页 Pager 预加载导致最多 3 页同时跑带 JOIN/前导 LIKE 的查询与多套聚合（`PERF-014`、`PERF-015`）。

### 2）哪些代码存在不必要的 CPU 消耗？

- **非账单页的全量文本解析空转**：统一管道只要采集文本非空就提交 `ParsedBill.Parser.parse` 并 `return true`，解析失败后最多再 parse 一次；`hasBillSignal` 只在 parse 失败后用来判断要不要继续兜底，而不是用来预先跳过非账单页。在默认智能白名单放行的 23 个出行/社交/消费包与金融段词包页面上，后台 `booka-unified-parse` 单线程承担了大量无效解析（`PERF-005`）。
- **自定义无障碍规则引擎的重复编译和异常试错**：每次匹配对正则字段 `Pattern.compile`、智能金额循环内 `Regex(...)` 现场编译、`parseTimeMillis` 每次建 9 格式列表抛最多 9 个 `SimpleDateFormat` `ParseException`、包名不匹配也拼中文失败原因字符串、每次 filter+sortedWith 全量规则且比较器重算 specificity；外层未用现成的 `hasEnabledRuleForPackage` O(1) 预检（`PERF-007`）。
- **分类规则 JSON 反复反序列化**：`AiCategoryRuleManager.getRules` 无缓存，每次全量 `new JSONArray` 解析所有用户规则，`findMatchingRule` 把命中项全收进 List 排序再取第一个；单笔决策中 `matchUserRuleChoice` 和 `resolveCategory` 还会重复调它（`PERF-010`）。
- **跨模型重复转换与金额重复扫描**：`NormalizedTransaction` 在 `buildLocalRef` 被反向转回 legacy `ParsedBill`（尽管 `DecisionEngine` 有直接接收 `NormalizedTransaction` 的 `decide` 重载）；`AmountRules.findAmountCandidates` 在 `Parser.parse` 算过一次后又在 `reconcileDiscountedPageAmount` 重算；指纹在 Engine、present、Compose 保存 onClick 共构建 3 次（`PERF-010`、`PERF-008` 等）。

### 3）是否存在内存泄漏或内存持续增长？

必须区分**真泄漏、条件触发的 native 资源积累、有界缓存和瞬时峰值**：

| 类型 | 结论与证据 |
| --- | --- |
| **无障碍节点 native 资源未回收（API 26–32 真实泄漏/资源池耗尽风险）** | 含 `flattenNodes`/`collectVisibleNodeTexts` 的 **28 个方法 0 个 recycle**；`scanRunnable` 主 rootNode 全方法无 recycle；`A11yRuleEngine.traverse` 的 `getChild` 不 recycle；多处 `getRootInActiveWindow()` 未回收。minSdk=26 涵盖 Android 8~11，官方要求 `recycle()`，长期累积会耗尽无障碍节点缓存池导致抓不到节点并增加内存压力（`PERF-004`）。 |
| **递归无深度上限导致崩溃（不是泄漏）** | `collectVisibleNodeTexts`（359–375）只限制 `out.size()<200` 文本行，对无文本容器深嵌套树深度不设限；`StackOverflowError` 不被 `catch (Exception)` 捕获，可致进程崩溃（`PERF-004`）。 |
| **引擎无界队列中大图字节驻留（暂时性峰值放大，可退化成长驻内存）** | `AutoAccountingEngine` 2 线程池配无界队列，出队后才去重；`Request.imageBytes` 可达数百 KB~数 MB，慢 OCR/AI 任务堆积时队列滞留大量图片字节（`PERF-009`）。 |
| **全表 LiveData 列表驻留** | 设置页（541 行）、报销页（121 行）等长期 `observe` 无 LIMIT 全表数据，大列表对象长期挂在 Activity 字段或 Compose state 上（`PERF-013`）。 |
| **WebDAV 内存打包瞬时峰值** | JSON String→byte[]→内存 ZIP→`toByteArray()` 四份大拷贝同栈驻留（默认关闭自动同步；开启后高）（`PERF-011`）。 |
| **有界缓存（不是泄漏，不应误报）** | `AutoTrackLogManager.logs`（上限 2500）、`AutoTrackConfirmQueue`（上限 100）、`A11yRuleRepository.cachedRules`（单份规则快照）、`PaymentVisitTracker`（上限 128 / TTL 10min）均有容量或时间边界。`KeepAliveService.onDestroy` 完整注销 `observeForever` 和广播 receiver，不存在 observer 泄漏。 |

### 4）是否存在数据库和文件 IO 性能问题？

存在，且部分直接威胁账务正确性：

- **确认保存事务内做低效模糊合并查询**：`TransactionDedupEngine` 在写事务中执行 `findPotentialDuplicatesSync`（SQL 无 `LIMIT`、无 `isSettled` 前导列、`ABS(amount-?)<0.01` 不可索引，查全部 ±3min 同额行到 List 再 `minByOrNull`）；同时只要命中就把新账单合并进旧账单并跳过本次插入与资产余额变动（`PERF-003`）。
- **12 个索引写放大与多类低效 SQL**：`type`/`isSettled` 低选择度单列索引与复合索引重叠，拖累每次写库；资金明细 SQL `assetId=? OR type=2 OR (type IN (0,1) AND note=?)`（`note` 无索引）；过滤查询多列 `LIKE '%kw%'` 且带 `LEFT JOIN`（`PERF-012`）。
- **日志中心全量覆盖写盘且非原子**：每次把最多 2500 条日志全量重写 JSONL，先 `delete()` 原文件再 `renameTo`；日志开启时主线程还做 `loadLogsIfNeeded` 逐行 JSON 解析（`PERF-019`）。
- **恢复循环 O(N²) SP 规则写入**：批量恢复 `AutoAssetManager.addRule` 逐条拷贝全量 Set 再 `apply()`，N 条规则产生 O(N²) 集合拷贝与 N 次 apply 任务（`PERF-016`）。
- **WebDAV 上传 IO/网络重复**：全量重打包、每次 MKCOL、HttpURLConnection 与 OkHttp 双栈不复用连接、不支持 MOVE 时全量上传两次（`PERF-011`）。

### 5）无障碍服务是否进行了过多无效操作？

是。这是全项目最严重的高频资源消耗区（详见第 5 节专项链路分析）：

- 包名过滤在 `onAccessibilityEvent` 与 `scanRunnable` 重复执行；
- 多窗口 `getWindows()` 打分、敏感页全树检测、渠道 Handler 各自遍历、统一管道 `collectBoth`、快照 `collectCleaned`、自定义规则 `captureSnapshot` 在同一场景可叠加 5~10 轮节点树遍历；
- 无深度上限递归与大量节点未 recycle；
- `tryUnifiedPipeline` 对非空文本一律接管并延后执行自定义规则，导致大量非账单页无效后台 parse、用户规则延后甚至未执行就投递了通用解析结果；
- `SensitivePageGuard` 把节点读取异常当作敏感页返回非空原因，导致窗口切换瞬间正常账单页被误判敏感页而漏识别（安全边界与稳定性双重风险）。

### 6）规则引擎是否存在重复解析和低效匹配？

存在，且有明确反例和边界：

- **不存在**“每次都从文件重读规则 JSON”或“全局正则都每次编译”的问题（`A11yRuleRepository` 有内存缓存，`AmountRules`/`LogRedactor`/`TimeRules` 都是预编译 Pattern，`TimeRules` 还有防 ReDoS 预算保护）。
- **真正存在**的是：
  1. `A11yRuleEngine` 每次匹配重新编译规则正则（`PERF-007`）；
  2. 渠道 Handler 隐式 `String.matches` 与循环 `Pattern.compile`（`PERF-001`）；
  3. 用户自定义规则 JSON 在分类引擎中每次全量反序列化无缓存（`PERF-010`）；
  4. 同一页文本被多渠道 Handler 各自遍历、统一管道与旧关键词再各自处理一遍（`PERF-001/005`）；
  5. `ParsedBill.Parser.parse` 失败后对 `valueLines` 再完整 `parse` 第二次，Engine 里又重扫金额候选（`PERF-005` 与数据模型分析）。

### 7）后台任务是否存在不必要的唤醒和耗电？

存在，但强度分层清晰，不能一概而论：

- **默认开启且确定存在的浪费**：
  - 三个周期 Worker（15min 无障碍守护、1h 周期记账、1d 资产提醒）每次冷启动都用 `ExistingPeriodicWorkPolicy.UPDATE` 写 WorkManager DB 并重排；
  - `RecurringTransactionWorker` 实际周期为 **1 小时**（注释误写每天），没有周期规则的用户也每小时在系统允许窗口跑一次并开写事务包一条空 SELECT；`MainActivity.onResume` 又无节流地再起裸线程跑一次（`PERF-018`）；
  - `DailyInterestService` 每日 01:00 `RTC_WAKEUP` 闹钟每次冷启动重设（`setRepeating` 先取消再设），拉起进程执行完整 `Application.onCreate`（`PERF-018`）。
- **默认关闭（用户开启后才发生）的耗电放大**：
  - WebDAV 自动同步全量打包 + 失败全量重打包重传（`PERF-011`）；
  - 日志抓取开启时主线程全树脱敏与全量日志文件覆盖写（`PERF-019`）；
  - MCP 本地服务开启时每秒一次 `SoTimeout` 异常轮询（`PERF-024`，开销小）。
- **保活与小组件**：
  - `KeepAliveService` 重复 `startForeground` 重建通知 + 两条今日 SUM `observeForever` 在任意表变更时重查重发通知（`PERF-017`）；
  - 桌面小组件 30 分钟周期系统更新本身开销很小且只对已放置实例生效，真正的问题是 12 个 Miuix 小组件不在事件即时刷新列表导致滞后 30 分钟（`PERF-020`）——**绝不能为了省电直接砍掉周期更新而不补事件驱动刷新**。

### 8）项目架构是否存在重复实现、职责混乱和过度耦合？

存在，且已量化证实（详见 `PERFORMANCE_ARCHITECTURE.md`）：

- **无 Repository 层**，UI Compose 页面、ViewModel、Service、Manager 直接拿 DAO；
- **`SelectToSpeakService` 是 6748 行的上帝类**：包揽无障碍监听、20 多个渠道 Parser、自定义规则调度、OCR 兜底、确认队列、Keystore 恢复、去重以及数据库写事务持久化（10 个 `saveTransactionToDatabase`、6 个 `saveTransferToDatabase` 重载），被外部 19 个文件、50 处静态引用，同时反向引用 UI 类 23 处；包级存在 `miuix↔ui`、`util↔database`、`root_pkg↔util` 等双向依赖环。
- **至少 5 套账单数据模型**（`ParsedBill`、`NormalizedTransaction`、`Decision`、`TransactionDraft`、`AutoTrackConfirmItem`/全局可变单例 `AutoTrackConfirmState`）来回转换。
- **双轨账户识别**：规范 `AssetAccountRules` 仅导入器使用，自动记账主链仍用旧 `AutoAssetManager`。
- **6 层去重/防重各自为政**且互相冲突（`PERF-002`、`PERF-003`、`PERF-021`）。
- **`AGENTS.md` 关键契约与代码漂移**（最危险的是文档仍写“≥0.85 静默入账”，代码早已改为实时一律弹确认窗），误导后续维护者按错误规则改代码。

---

## 1. 维度一：CPU 性能审计

### 1.1 主线程耗时任务分布

| 调用链位置 | 所在线程 | 主线程执行的具体工作 | 证据（文件:行号） | 关联问题 |
| --- | --- | --- | --- | --- |
| `onAccessibilityEvent` 事件入口 | 主线程 | 包名策略判断、`config.isEnabled`、弹窗显示时读 active draft 属性；微信窗口状态变化同步调用 `detectWeChatVerifyTransitionFromEvent`（含节点遍历 4019+ 区域） | `SelectToSpeakService.java:1034-1116` | PERF-001 |
| `scanRunnable` 编排 | 主线程 | `pickBestRoot`（`getWindows` + 每窗口打分 60 节点）→ 敏感页检测（2500 节点）→ 日志快照（可选 1200 节点）→ 渠道 `parserRegistry.dispatch` → 统一管道 `collectBoth`（1200 节点预算）→ 补扫时再次 `tryCustomA11yRules` 与 `scanAndAnalyze` | `SelectToSpeakService.java:377-488` | PERF-001/005 |
| `tryCustomA11yRules` | 主线程 | 全量规则 filter、`captureSnapshot`（180 节点遍历）、规则匹配、状态复核 `TransactionStatusResolver`、金额复核 `TransactionAmountResolver`、商户 4 步提取、`AutoAssetManager.matchAsset` 两次、时间解析 | `SelectToSpeakService.java:550-823` | PERF-006/007 |
| 旧渠道 Handler 结果 → `showConfirmWindow` | 主线程 | 二次 `captureConfirmWindowSnapshot`（再采集一次文本行）+ `post` 一次主线程 + `TransactionStatusResolver.resolve`（2312）+ `TransactionAmountResolver.resolve`（2325）+ `NormalizedTransactionAdapter.fromRecognizedFields`（2356） | `SelectToSpeakService.java:2292-2395` | PERF-001/005 |
| `deliverUnifiedBill` | 主线程 | `NormalizedTransactionAdapter.fromParsedBill` 主线程转换 + `buildPromptSignature`（先算一次签名用于同页抑制） | `SelectToSpeakService.java:1766-1842` | PERF-001 |
| 支付通知 `onNotificationPosted` | 主线程（系统回调线程） | `new AssistantConfig`、方向关键词 `detectDirection`、状态 `resolve`、金额 `TransactionAmountResolver.resolve`（含候选扫描）、商户 `extractMerchant`（4 次 `LabelValueExtractor` + `MerchantRules`）、收单名、支付工具、`TimeRules.parseBillTimeWithPrecision`，全做完才投递 Engine | `PaymentNotificationListenerService.java:80-173` | PERF-002（CPU 亦涉及） |
| 保存按钮 onClick / `ON_PAUSE` / present | 主线程 | Keystore 加解密 + SP `commit()`；`buildWithIdentifiers` + `isDuplicateExcludingReservation`（全局锁 + `BOOT_COUNT` Binder IPC） | `MiuixAutoTrackConfirmScreen.kt:1172-1329`、`AutoTrackConfirmRecoveryStore.java:403-431` | PERF-008 |

### 1.2 重复计算、临时对象与字符串拼接

1. **正则编译**（已精确区分哪些预编译、哪些没有）：
   - 未预编译：`String.matches(...)` 隐式编译（`SelectToSpeakService` 约 24 处，`MerchantRules.java:181` `cleaned.matches(".*\\d.*")`）；循环内 `Pattern.compile`（`SelectToSpeakService` 5953、6105、6603；`A11yRuleEngine.kt` 266/283/459）；`AutoAssetManager.getRules` 每次 `str.split("\\|")`（字符串 `split(String)` 底层对正则也做编译处理）。
   - 已预编译（**不应列入编译开销**）：`AmountRules`、`LogRedactor`、`OcrLineCleaner`、`TimeRules`、`LocalAutoTrackRulePack`（使用预编译 `CompiledGroup` 合并正则）、`TransactionImportDedup` 顶部 Pattern。
2. **循环内重复属性读取与集合查找**：
   - `node.getText() != null ? node.getText().toString() : ...` 双调 getter（各 Handler 与 `getTextOrDescription` 2197 行）；
   - `NodeTextCollector` 对每个节点同时取 text 和 desc 并分别维护 `allSeen`/`textSeen` 两个 `HashSet<String>` 做行去重（`NodeTextCollector.java:243` 附近）——注意：`HashSet` 按**文本内容**去重会丢弃页面上重复出现的相同短文本（例如两笔相同商品名或两个“金额”标签行）！这除了 CPU 开销外还**可能影响字段配对准确率**（虽然采集目的可能是减少噪声，改为快照后建议保留原始行序与索引映射、对连续重复行谨慎处理，并用回放语料验证字段准确率不下降）。
3. **多步商户/标签提取重复扫描 lines**：`ParsedBill.Parser.parse`（427–529 行）顺序执行 `extractMerchant`、`extractStoreName`、`extractProductTitle`、`extractAcquirerName`、`extractPaymentInstrument`、`extractAccount`、`extractRemark`、两个单号提取等 9~11 个提取器，每个内部又基于 `LabelValueExtractor` 的标签数组多次遍历 `lines` 做前缀匹配配对。未改解析语义前，这是 Parser 单次 CPU 的主要构成之一（可在 JVM 基准中实测各阶段占比，见 `PERFORMANCE_TEST_PLAN.md`）。

### 1.3 无效轮询与重复执行的后台任务

- `booka-unified-parse` 单线程后台池在非账单页被频繁喂入全量 `parse`（`PERF-005`）；
- `RecurringTransactionWorker` 每小时空事务巡检 + `MainActivity.onResume` 重复触发（`PERF-018`）；
- 若开启 MCP，每秒一次 `SoTimeout` 异常轮询（`PERF-024`）；开启日志 logcat 捕获时持续阻塞读取 logcat 子进程并对每行做 34 处 `contains` 噪声过滤（`PERF-019`，开关默认关闭）。
- 正面排除：`TimeRules` 有 20ms/5 万步预算；`AccessibilityGuardWorker` 15min 周期内仅在无障碍掉线时才执行修复动作（`AccessibilityGuardWorker` 内部先检查服务是否运行，在线时不做无谓修复——合理）。

---

## 2. 维度二：内存性能审计

### 2.1 生命周期与静态引用检查

| 检查对象 | 审计结论 | 证据与说明 |
| --- | --- | --- |
| Activity / Fragment | 未发现 `Fragment` 大量残留（UI 已高度 Compose 化 + Activity）；Activity 由系统生命周期管理，`KeepAliveController` 用 `WeakHashMap` 跟踪 startedActivities（良好，避免 Activity 泄漏） | `KeepAliveController.kt`；`MainActivity` 多处回调对 destroyed 做判断 |
| `FinanceViewModel` 与 LiveData | `AndroidViewModel` 持有 Application Context（无 Activity 泄漏）；但 `SettingsActivity` 等页面 `observe` 全表 LiveData 并赋给成员字段，Activity 存活期间始终保留全量 List（属“大对象驻留”非系统泄漏） | `SettingsActivity.java:541`、`FinanceViewModel.java:89-91`（`PERF-013`） |
| Service 持有对象 | `SelectToSpeakService` 静态 Handler `handler` 与静态队列/状态属于进程级对象（不持有单个 Activity Context，`AutoTrackConfirmActivity` 引用在 `presentConfirmPopup` 中只 weak/局部？——`AutoTrackConfirmState` 持有的是 Context 还是纯字段？已核实 `AutoTrackConfirmRecoveryStore` 接收 `context.getApplicationContext()`；需警惕 `presentConfirmPopup` 中是否有 Context 赋给静态字段，本次未在 `AutoTrackConfirmState` 中见到 Activity Context 常驻证据，不断言 Context 泄漏）。但 Engine `matchAsset` latch 超时后，`databaseWriteExecutor` 队列任务仍捕获持有传入的 `context` 与 `text`（若传入 Activity context 会延长其短暂生命周期直至任务执行完，属短时引用非永久泄漏） | `AutoAssetManager.java:110-151`（`PERF-006`） |
| 协程与监听器 | `ScreenshotBubbleWatcher` 的 `scope` 在开关关闭 `sync` 时取消协程并注销 ContentObserver（需确认 scope 取消后可重建——若 `scope` 是一次性 `SupervisorJob()` 在 cancel 后不重建会导致下次开启气泡不再响应，属潜在功能边界，不深入展开）；`KeepAliveService` onDestroy 完整清理 observer/receiver | `KeepAliveService.kt:464-482` |

### 2.2 `AccessibilityNodeInfo` 生命周期专项（重点）

已在 `PERF-004` 给出完整证据，内存视角再强调三点：

1. **哪些类把 `AccessibilityNodeInfo` 放进了长生命周期或半长生命周期容器？**
   - 各渠道 Handler 的局部 `List<AccessibilityNodeInfo> allNodes = flattenNodes(...)`：在方法执行期间持有最多 600 个节点引用，方法返回后从 Java 引用栈弹出，但**在 Android 8~12（API 26–32）上对应的 native 底层节点结构不会因为 Java 引用被 GC 就立刻释放**（`AccessibilityNodeInfo` 的 native peer 通过 `finalize` 或显式 `recycle` 释放，GC finalization 延迟很大，高频扫描产生速度远超 GC finalize 回收速度，导致 native 无障碍节点缓存池耗尽）。
   - 结果表现不是“Java Heap 无限涨到 OOM”，而是**“无障碍服务越跑越抓不到节点 / 越跑越卡 / native 相关占用升高，需要重启无障碍开关才能恢复”**——这是 Android 无障碍开发非常典型且隐蔽的资源耗尽症状，与本项目“后台长期运行可靠性”目标高度相关。
2. **root 与 child 回收所有权的混乱**：`flattenNodes` 把 root 也加进列表，`getChild(i)` 返回新实例；部分递归函数（如 `collectNodeTreeLines` 893–898 行）只对 `depth < 33` 的子节点调 `recycleQuietly`，而 depth≥33 的子节点不回收——上下不统一。统一改造时必须区分“谁创建（`getChild`）谁回收”和“谁借用只读”，最彻底的方式是采集纯数据快照后立即释放所有非借用节点。
3. **OCR 与 Bitmap 生命周期（良好，不误报）**：
   - `OnnxOcrEngine`：单例常驻 det/rec `OrtSession`（这是合理的模型缓存，占用固定 native 内存换取推理速度），每次推理的 `OnnxTensor` 和 `OrtSession.Result` 用 try-with-resources 关闭，裁剪后的 Bitmap 使用后 `recycle`（需确认原传入大图 `source` 是否被外部共享而不被错误 recycle——从源码看引擎只 recycle 自己内部创建/裁剪的 bitmap，不随意回收调用方原图，安全）。
   - `ScreenshotOcrHelper`：`finally` 中调用 `recognizer.close()` 并回收本地 bitmap。
   - `ScreenOcrFallback`：无障碍 `takeScreenshot` 返回的 `HardwareBuffer` 用 `.use {}` 或 finally 关闭，`Bitmap.wrapHardwareBuffer` 拷贝到软件 Bitmap 后回收 `wrapped` 与原 bitmap，处理规范。
   - 真正可能占用 Bitmap 内存的是 `AutoAccountingEngine.Request.imageBytes` 在无界队列中排队驻留（`PERF-009`），应在入队前限制尺寸/数量或传 Uri。

---

## 3. 维度三：UI 与卡顿审计

### 3.1 冷启动与热启动

- `MyApplication.onCreate` 主线程路径已在 `PERF-022` 详述（规则覆盖包 JSON 读写、通知清理、`MCP` 开启检查、Activity 样式全局回调注册等），Startup 的 4 个 Initializer 在其前自动运行。
- `MainActivity` + `MiuixMainShell`：主壳采用 `AnimatedContent` 切 Tab 且只组合当前选中页（正面：不是一次把首页/明细/统计/资产全部塞进组合树同时查库）；`baseline-prof.txt` 仅 59 行，Compose 热点覆盖不足。
- 所有运行时启动耗时指标在 `PERFORMANCE_BASELINE.md` 中均标记 **待测**，Macrobenchmark 测试设计见 `PERFORMANCE_TEST_PLAN.md`。

### 3.2 页面切换、列表滚动与大量账单加载

1. **明细列表**：
   - 当前明细页 `HorizontalPager(beyondViewportPageCount = 1)` 同时保留最多 3 页订阅；如果列表 LazyColumn 项在大数据下未做稳定 `key(item.id)` 或复合 item 中包含复杂计算，滚动时 diff/重组成本会上升——本次已确认 `MiuixDetailsPage` 的 `summary` 和 `groupedByDay` 有 `remember(transactions)` 缓存（好），但未逐行确认 LazyColumn 每一项是否全部有稳定 key（列为实测中配合 Layout Inspector 检查项）。
   - 过滤 SQL 带 `LEFT JOIN` 和动态 `:param IS NULL OR ...`，在 `asset_accounts` 余额变化时也会重查明细（`PERF-015`）。
2. **首页**：
   - 约 7 个月 `SELECT *` 订阅 + 任意写入清年视图缓存（`PERF-014`）。
   - `MiuixRecordPage.kt` 内存在两套近似的首页状态与订阅逻辑，说明历史重构未清理完毕，维护时容易出现一边改了一边没改导致的重绘/闪动。
3. **弹窗创建与显示**：
   - `AutoTrackConfirmActivity` 为 `singleInstance` 透明 Activity，Compose 页面 `MiuixAutoTrackConfirmScreen.kt` 达 **3294 行**（文件大不等于一定慢，关键在于重组范围）：页面内部拥有大量局部 `var ... by remember` 状态，初始化阶段协程中两次查资产（425–427 行 `getAssetsByTypeSync` 等放在协程里——看缩进 `withContext` 确认是否放 IO 线程：需避免在 `LaunchedEffect` 主线程直接跑同步 DAO！这里检查已读取片段：确认页 425–427 行资产查询是否在 IO 调度器内？为了严谨不猜测，快速核对一下确认页 410–445 行！）。
   - 弹窗 `openConfirmPopup` → `presentConfirmPopup` 主线程做快照加密保存与指纹构建（`PERF-008`），是“弹窗弹出瞬间卡顿”的直接嫌疑点。

**确认页资产加载已核实（良好实践）**：`MiuixAutoTrackConfirmScreen.kt` 422–433 行初始资产列表加载已使用 `withContext(Dispatchers.IO)` 查询 `getAssetsByTypeSync(0)/(1)`，不在主线程查库；`autoMatchTransferAccounts`（441 行）只在转账模式（`currentType == 2`）下触发（465 行 `LaunchedEffect` 内与 1023 行手动切换类型时），普通支出确认页不会每次重组执行它。因此确认页的卡顿风险主要在**进入弹窗前**的主线程恢复快照加密 `commit` 与重复指纹构建，以及**保存按钮 onClick** 中的主线程 pre-save 加密 `commit` 与 `isDuplicateExcludingReservation` 锁/IPC 等待（见 `PERF-008`）。

### 3.3 明细列表虚拟化粒度（关键滚动卡顿证据）

已核实 `app/src/main/java/com/example/budgetapp/miuix/details/MiuixDetailsPage.kt` （801–884 行）：

- `LazyColumn` 按天分组的 key 只给到“天”粒度：`item(key = "hdr_${day}")` 日期头 + `item(key = "card_${day}")` 当天卡片。
- 每个 `card` 内部是 `Card { Column { dayList.forEachIndexed { idx, tx -> DetailsTransactionRow(...) } } }`——**同一天的所有账单行都在 Column 里一次性全部组合与测量，无法被 LazyColumn 逐行回收复用**。
- 影响：当某天有几十~上百笔账单（集中导入某月流水、批量补记、商户日活动日）时，只要该天卡片进入视口边缘，Column 内全部几十上百个行 Composable 会在同一帧创建并测量，造成滚动卡顿尖峰。
- 优化（归入 `PERF-015` 一并实施）：将 `groupedByDay` 在 `remember` 中扁平化为 `List<DetailListItem>`（区分 Header 与 Tx，并记录该行在当日内是首/中/尾/单笔索引以保留圆角与分割线样式），改为 `items(list, key = { it.stableKey })` 逐行输出，实现真正的逐项懒加载与回收。


### 3.3 列表粒度、弹窗重组与 ANR 风险小结

- **明细列表虚拟化粒度是“天卡片”而非“每笔账单”**：`MiuixDetailsPage.kt`（实际路径 `miuix/details/MiuixDetailsPage.kt`）（801–884 行），`LazyColumn` 对每个有数据的日期只生成两个 item（`hdr_day` 和 `card_day`），`card_day` 内部是一个 `Card { Column { dayList.forEachIndexed { ... DetailsTransactionRow(...) } } }`。LazyColumn 只能回收**整天卡片**，无法回收卡片内的单笔行。当某天有几十到上百笔账单（如导入某一天的高频流水、集中补记）时，只要这张天卡片进入可视区，Column 里的全部行会一次性组合并参与测量布局，产生明显的单帧尖峰。建议将日期头和每笔交易拍平为独立的 `LazyColumn.item(key = "tx_${tx.id}")`（可用 `item` 包裹圆角分组样式或分上中下位置画背景圆角），实现真正的逐行懒加载与复用。
- **确认弹窗**：
  - 正面事实（已核实排除误判）：`MiuixAutoTrackConfirmScreen.kt` 422–433 行的初始资产加载使用 `withContext(Dispatchers.IO)` 查询 `getAssetsByTypeSync(0)/(1)`，**不在主线程查库**；`autoMatchTransferAccounts` 只在转账模式（`currentType == 2`）下触发（465 行 `LaunchedEffect` 内与 1023 行手动切换类型时），普通支出确认页不会每次重组跑它。
  - 真正的确认页卡顿风险在**进入弹窗前与点击保存时**的主线程工作：present 阶段同步 `buildConfirmFingerprint` + 恢复快照 Keystore 加密 `commit()`；保存按钮 onClick 在投递后台前先做 `persistActiveConfirmationRecovery()` 主线程加密 `commit()` 再跑主线程 `isDuplicateExcludingReservation`（PERF-008）。
  - `AutoTrackConfirmActivity` 为 `singleInstance` 透明 Overlay Activity，每次新弹窗调用 `presentConfirmPopup` 修改全局 `AutoTrackConfirmState` 字段再 `startActivity`——`singleInstance` 下若 Activity 已存在走 `onNewIntent` 复用，若已销毁需重新创建窗口（含 WindowManager addView + 首次 Compose 组合），属于系统标准弹窗机制。**本审计要求保留确认弹窗机制，所有优化不得将其改为静默入账。**
- **ANR 风险汇总**（按发生概率与触发条件排序）：
  1. 无障碍扫描在主线程执行数千次 Binder IPC + 正则编译 + 敏感页检测叠加，在用户快速操作支付页面时主线程 Handler 消息持续排队，导致其他 App 窗口切换与 Booka 自身弹窗启动 ANR（`PERF-001`）。
  2. 主线程 SP `commit()` + Keystore IPC 与后台指纹线程在 `LOCK` 内 `commit()` 形成“锁 + fsync”耦合，磁盘繁忙（如正在全量备份/写 WAL）时主线程锁等待拉长（`PERF-008`）。
  3. 开启“自动资产匹配”后，主线程 `scanAndAnalyzeBounded` 在每个文本节点循环内调 `AutoAssetManager.matchAsset` 阻塞最多 500ms，几十个节点累加即数十秒主线程阻塞——**这是高确定性的主线程 ANR 路径**（`PERF-006`）。
  4. 用户自定义无障碍正则若含灾难性回溯（嵌套量词），`A11yRuleEngine` 无步数预算保护，若在主线程 `tryCustomA11yRules` 执行 `matchAndExtract` 可卡死主线程（`PERF-007`）。

---

## 4. 维度四：数据库与 IO 审计

### 4.1 数据库配置基线（AppDatabase）

- Room `version = 48`，22 个 `@Entity`，导出 schema JSON 21 份（28~48 区间内 21 个版本，早期 schema 不在仓库中）。
- `onOpen` 回调设置 `PRAGMA journal_mode = WAL`、`synchronous = NORMAL`、`cache_size = -8000`（约 8MB 页缓存）、`temp_store = MEMORY`（`AppDatabase.java:693-699, 715`）——**这些是合理的 SQLite 移动端配置，不应改差**（WAL + synchronous=NORMAL 兼顾并发读和写性能，异常断电由事务日志保护，符合记账应用要求）。
- 未调用 `allowMainThreadQueries()`（正确！任何直接在主线程调用 `*Sync()` DAO 都会抛 `IllegalStateException`）。这也是为什么 `AutoAssetManager` 当年用 `CountDownLatch` 把 DAO 查询硬塞到 `databaseWriteExecutor`——但这个桥接方式反而制造了主线程阻塞与超时丢结果问题（`PERF-006`）。
- 自定义 `databaseWriteExecutor` 为 4 线程固定池（`AppDatabase.java:62-63`），被 34 个文件引用 95 处，承载任务混杂：Room 写事务、同步 DAO 查询（注意 Room 同步查询在**调用线程**直接执行 SQL）、短信正则规则扫描（`SmsBillReceiver.java:49`）、Keystore/SP 指纹查询等。当耗时 CPU 任务或慢查询占满这 4 个线程时，其他写入和指纹查询排队延迟。
- `fallbackToDestructiveMigrationFrom(1)`（`AppDatabase.java:732-733`）与降级破坏性重建：对从 v1 升级的用户存在清库重建风险（历史数据兼容策略，非性能问题，仅记录）；仓库保留 v44→v48 的 4 个迁移仪器测试，44 之前迁移链无仪器测试且 CI 不跑 `androidTest`。

### 4.2 索引与 SQL 详细审计（`PERF-012`）

`Transaction.java:9-23` 的 12 个索引：

| 类型 | 索引 | 审计评价（需 EXPLAIN 最终确认） |
| --- | --- | --- |
| 单列 | `date` | 部分范围查询（不带 `isSettled`/`ledgerId` 时）有用；但若常用查询都带 `isSettled=1` 则可能只用 `(isSettled,date)`，需 EXPLAIN 确认是否冗余 |
| 单列 | `type` | **高冗余候选**：仅 0/1/2 三值，选择度极低，且已有 `(isSettled, type, date)` 复合索引 |
| 单列 | `isSettled` | **高冗余候选**：绝大多行为 1，且已有 `(isSettled, date)` 和 `(isSettled, type, date)` 两个前导为 `isSettled` 的复合索引 |
| 单列 | `category` | 分类统计若按月份范围+分类查，走 `(isSettled,date)` 先缩小到当月可能比单列 `category` 回表全部历史更快，需 EXPLAIN 对比 |
| 单列 | `recurringRuleId`、`scheduledExecuteTime`、`reimburseStatus` | 对应周期任务、自动续费/报销列表专用查询，若查询常带这些列等值过滤则有价值（`scheduledExecuteTime` 注意与 `isSettled=0` 组合查询的匹配情况） |
| 单列 | `ledgerId` | **冗余候选**：已有复合索引 `(ledgerId, date)` 的前导列就是 `ledgerId`，任何 `WHERE ledgerId = ?` 都能走 `(ledgerId, date)`，单列 `ledgerId` 几乎必定冗余（需 EXPLAIN 核对确认后优先列入删除候选！） |
| 复合 | `(isSettled, date)` | 高价值：统计、预算等已结算时间范围查询 |
| 复合 | `(isSettled, type, date)` | 高价值：按收支类型+已结算+日期范围统计（`getTotalAmountByTypeSync` 等 SUM 可用） |
| 复合 | `(assetId, date)` | 高价值：资产资金流水按时间范围查（注意 `getAccountFundLogTransactionsLive` 的 `OR type = 2` 会破坏对 `(assetId,date)` 的单纯使用） |
| 复合 | `(ledgerId, date)` | 高价值：账本+时间范围查询（完全覆盖单列 `ledgerId` 的功能） |

重点 SQL 问题归纳：
- `findPotentialDuplicatesSync`（`PERF-003`）：`WHERE type = ? AND ABS(amount - ?) < 0.01 AND date >= ? AND date <= ? ORDER BY date DESC`——无 `isSettled`、无 `LIMIT`、`ABS` 不可走索引，并在写事务内执行。
- `getAccountFundLogTransactionsLive`（`TransactionDao.java:85-88` 注释明确写“本账户交易 + 全部转账（用于解析转入对方）+ 旧版按备注匹配负债/借出的交易”）——注释证实 `OR type = 2` 是**有意捞出全部转账以便在内存解析对方账户**（所以我在报告里写“可能口径过宽”时应以源码注释为准：**这是有意设计**，即先拉全部转账再在页面里筛关联本账户的转账，非常浪费内存和 IO！）。既然是有意拉全部转账再内存筛选，性能优化就应改为 SQL 直接写 `WHERE assetId = :assetId OR targetAssetId = :assetId OR (type = 2 AND (assetId = :assetId OR targetAssetId = :assetId)) OR ...`（前提是确认转入对方逻辑用 `assetId`/`targetAssetId` 解析——需读解析逻辑确认字段映射后改，切勿盲改 SQL 语义）。无 `LIMIT` 全历史 + `ORDER BY date ASC` LiveData 重查是确定的性能负担（`PERF-012`）。
- 过滤 SQL 的 `LIKE '%kw%'` 与 `LEFT JOIN`（`PERF-012/015`）：建议拆无 JOIN 普通浏览 SQL、按时间范围收窄 + 前缀/FTS（若长期需要全文搜索可考虑 SQLite FTS4 虚拟表做备注/分类搜索，但需数据库迁移与同步触发器维护，列为 P3 长期选项，当前优先拆轻量 SQL 和避免无意义 JOIN）。

### 4.3 事务使用与锁竞争

- 正确做法（已做到）：账单写入、资产余额更新和 `auto_track_fingerprints` 写入放在同一 `db.runInTransaction` 中（`SelectToSpeakService.java:3079-3186`），保证原子性；转账双边余额更新也在同一事务（3314–3363）。
- 问题点：
  1. **写事务内执行非 DB 副作用或长任务**：`TransactionDedupEngine.tryMergeAutoDuplicateSync` 在写事务内除了查询/更新，还在 changed 时调用 `WidgetUtils.updateAllWidgets`（发广播）和 `triggerAutoUploadIfEnabled`（调度网络上传）——非 DB 副作用应移到 `runInTransaction` 成功返回后；`importBackupDataToDb` 大恢复流程与 SP 规则循环耦合（`PERF-016`）。
  2. **纯 SELECT 也包写事务**：`RecurringTransactionManager` 把 `getPendingActivationTransactionsSync` 包在 `runInTransaction` 里（`PERF-018`），空查询也拿写事务锁。
  3. **Keystore/HMAC IPC 与事务边界**：`TransactionFingerprintStore.recordInDatabase` 在事务内（3183 行）写 Room 指纹；其构建 counterparty 摘要时使用 AndroidKeyStore HMAC-SHA256（`Mac.getInstance`/`doFinal` 走 Keystore 服务 IPC）——如果 HMAC 计算是在 `runInTransaction` lambda 内部即时计算（需实测确认具体调用栈，当前已知 `fingerprint` 对象在进入事务前于 Engine/prepare 已构建过一次，事务内主要做 `isPersistedDuplicate` 和 `recordInDatabase`），应避免在事务内新发起 Keystore IPC（列作测试计划中 Perfetto 观察事务区间 Binder 调用的检查项，不武断断言已在事务内做 HMAC）。

### 4.4 文件 IO 与 JSON / 网络 IO

- **JSON 规则与 SP**：
  - `AiCategoryRuleManager` 每次匹配全量反序列化 JSON（`PERF-010`）；
  - `A11yRuleRepository` 有内存规则缓存（好），但首次加载若文件不存在会在调用线程 `saveRulesInternal` 写默认 JSON（若首次恰好在主线程扫描触发会同步写盘，`A11yRuleRepository.kt:746`）——首次加载建议提前在后台初始化完成；
  - `A11ySnapshotStore.saveSnapshot` 每次把整个快照列表 JSONArray 全量 `writeText` 到磁盘（最多 20 个快照，主要在规则编辑器手动保存时触发，频率低，风险小，仅记录）。
- **确认恢复快照与指纹存储**：见 `PERF-008`（主线程 Keystore + SP `commit` fsync）。
- **日志文件**：见 `PERF-019`（全量重写 + 非原子 rename + 主线程读盘）。
- **导入文件解析**：项目已把 Excel `.xlsx` 解析换成自研 `SimpleExcelReader`（ZipInputStream + SAX）与 `.xls` 用 `jxl`（排除了 log4j），并规定后台线程解析 + `catch (Throwable)`（AGENTS 记载的历史教训已落地，符合要求）；剩余瓶颈在解析后的分类规则全量 JSON 反序列化（`PERF-010`）和全表实体预载建索引（`PERF-016`）。
- **WebDAV 同步与本地导出**：见 `PERF-011`（流式临时文件 ZIP 化、统一 OkHttp、减少 MKCOL、N+1 改单查、重试复用已压缩包）。
- **压力测试设计（1,000 / 10,000 / 50,000 条）**：完整的测试数据集生成规则、SQL 清单、测量指标与仪器测试代码骨架见 `PERFORMANCE_TEST_PLAN.md` 第 5 节。

---

## 5. 维度五：无障碍服务专项审计（Booka 最重要专项）

### 5.1 事件监听与入口层

1. **监听事件类型**：XML 仅订阅 `typeWindowStateChanged | typeWindowContentChanged`（不含滚动、点击、通知事件），`notificationTimeout="100"`（比常见 20ms 更保守，系统层每 100ms 合并一次同类型同窗口事件——合理基础配置，不建议为了响应快盲目改小到 20ms 以免放大事件洪峰）。
2. **监听包名策略**：不在 XML 写死包名，由 `AutoTrackPackagePolicy.shouldMonitorPackage` 动态判定（允许用户切换全部第三方应用）。默认智能白名单除了已注册支付渠道外，还放行了 **23 个出行/社交/餐饮/消费兜底包**（高德、滴滴、12306、携程、QQ、麦当劳/肯德基/瑞幸、得物、唯品会等）以及包名含金融段词（`matchesFinanceToken`）的应用。
   - 这带来一个关键后果：用户在**高德地图首页、12306 查票列表、QQ 聊天窗口（非红包页）**滑动时，所有 `TYPE_WINDOW_CONTENT_CHANGED` 都会通过 `shouldMonitorPackage`，进入 `scanRunnable` 完整扫描链——仅仅在最后 `hasBillSignal` 或 `parse` 失败后才发现“这页根本不是账单”。**包名白名单放行的是“有可能出现支付页面的 App”，但不等于“该 App 当前每个页面都是账单页”。**需要在事件入口/扫描入口增加轻量的“页面账单可能性门控”（见 `PERF-005`），而不是只按包名放行。
3. **节流与队列积压**：
   - `scanPending` 布尔合并 + 80/180ms（快渠道）、200/500ms（其他）节流能合并高频事件；
   - 但 `onAccessibilityEvent` 内部对微信 `TYPE_WINDOW_STATE_CHANGED` 同步调用 `detectWeChatVerifyTransitionFromEvent`（未受 `scanPending` 合并保护，每次窗口切换都在主线程遍历节点），如果它内部遍历无严格预算，快速切换页面时仍占主线程（`PERF-001`）；
   - 当 `scanRunnable` 执行时间 > 节流间隔时，主线程消息队列里仍会积累其他非 `scanPending` 保护的回调，且 `scanRunnable` 本身执行期间新到来的 `TYPE_WINDOW_CONTENT_CHANGED` 只是重设 `scanPending`（这点好，不会堆几百个 `scanRunnable` 实例——`scanPending` 合并机制是有效的）。真正积压的是**统一解析线程的在途任务跳过（`unifiedParseSkippedWhileInFlight` 布尔标志）与 Engine 2 线程无界队列**。

### 5.2 完整调用链逐步分析（AccessibilityEvent → 持久化）

| 阶段 | 具体步骤与线程 | 输入 → 输出（数据流） | 重复工作 / 性能与正确性风险 | 耗时性质（未实测） | 关联问题 |
| --- | --- | --- | --- | --- | --- |
| 1. 事件入口 | 主线程 `onAccessibilityEvent` | `AccessibilityEvent` → `packageName` 判断 | 本应用/`SKIP_SYSTEM_PACKAGES` 先跳；`config.isEnabled()` 每次读 SP/AssistantConfig；`shouldMonitorPackage` 对未命中集合做 `toLowerCase`+分段 substring 分配字符串 | 微秒级~低毫秒（事件极密时累积可观） | PERF-001 |
| 2. 事件节流 | 主线程 `handler` | 布尔 `scanPending` → `postDelayed(scanRunnable, 80/200ms)` | `scanPending` 去抖有效；微信窗口状态变化额外同步遍历验证节点 | 低（但遍历节点有 IPC） | PERF-001 |
| 3. 窗口选择 | 主线程 `scanRunnable` 内 `pickBestRoot` | `service.getWindows()` → 各窗口 `win.getRoot()` → 对每窗口 `scoreRoot`（最多 60 节点/10 深读 text/desc）→ 返回 `bestRoot`（或 `getRootInActiveWindow` fallback） | 每窗口 root 未立即选择完前持有列表？（已核实 win 有 recycle，`scoreRoot` 内 child 有 <33 回收），但**返回的 `rootNode` 交给调用方后 `scanRunnable` 从不回收**；多窗口打分只读 text/desc 判断文本密度，支付页常用 ViewId/自定义绘制节点可能文本分低 | 多窗口 Binder IPC，窗口多时毫秒~数十毫秒级 | PERF-001/004 |
| 4. 敏感页检测 | 主线程 `SensitivePageGuard.detectSensitiveNode` | `rootNode` → 递归 DFS（预算 2500 节点/64 深/20k 字符）→ 返回非空原因字符串或 null | 每节点约 7 次属性 getter IPC（含 `hintText` API 26+）、`isPassword`、className lower；text/desc/hint 各 new StringBuilder 规范化，再 32 个短语 contains；**任一 getter 抛异常返回非空“节点读取异常”字符串，被当作敏感页命中**，上层 `markEntryPageSeen` + return，导致瞬时节点失效被误判敏感页而漏识别 | **单次扫描最大的主线程 CPU+IPC 消耗段之一**（页节点数 × 数十微秒~毫秒累计） | PERF-001 |
| 5. 日志快照（可选） | 主线程（日志开关开启） | `logNodeTreeSnapshot` 递归最多 1200 节点 → StringBuilder → `LogRedactor.redact` → `logs` → 1.5s 后全量写盘 | 首次 `loadLogsIfNeeded` 在主线程读文件解析 JSON；每节点 text/desc 各 8 次正则替换（整块一次调用可等价降耗） | 开关关闭时 0；开启时**数十~数百毫秒级主线程峰值** | PERF-019 |
| 6. 渠道 Parser 注册表 | 主线程 `parserRegistry.dispatch` | 同一 `root` → 按优先级顺序调用 10 个注册项（微信内部 preScan + 多个 handler）→ 任一返回 true 终止 | 未命中当前包的路由是否跳过？（已注册渠道按包过滤机制在 ParserRegistry 内：支付宝 Handler 在非支付宝包不会跑全部，但同包内多个 Handler 依次尝试：微信 preScan 先 `flattenNodes` 整树一遍、`ignoreWeChatNonBillListPage` 又采集一遍文本、后续每个 Handler 又各自 `flattenNodes` 建 `allNodes` List 再遍历——**同一棵树被遍历 N 次**）。28 个含 `flattenNodes`/`collectVisibleNodeTexts` 方法 0 recycle；`collectVisibleNodeTexts` 无深度上限可栈溢出；循环内 `String.matches` 编译正则；`getText` 双调 | **主线程最重 CPU+IPC 段之一**，随页面复杂度和命中排序位置增长 | PERF-001/004 |
| 7. 渠道命中后确认前处理 | 主线程 `postConfirmWindow` → `showConfirmWindow` | Handler 提取的初判字段 + `sourceText` → 再采快照行 → 再复核状态与金额 → `NormalizedTransactionAdapter.fromRecognizedFields` | `captureConfirmWindowSnapshot` 再跑一次 `collectCleaned` 遍历；`showConfirmWindow` 主线程再跑 `TransactionStatusResolver` + `TransactionAmountResolver.resolve`（金额候选重新扫一遍）；之后投 Engine 还要再转换和决策一次 | 额外一轮遍历+正则扫描 | PERF-001/010 |
| 8. 统一规则管道 | 主线程采集 + `UNIFIED_PARSE_EXECUTOR`（单线程）parse + 主线程 finish | `NodeTextCollector.collectBoth`（≤1200 节点，400 行）→ `joinCleaned`（逐行 `OcrLineCleaner.cleanLine` 多次正则替换）→ `submitUnifiedParse`（`ParsedBill.Parser.parse` 1~2 次）→ `finishUnifiedParse` | 非空文本即 `return true` 截断主扫描链，把自定义规则延后到 parse 失败且 `hasBillSignal` 不成立后；`valueLines != rawLines` 失败时再完整 parse 第二次；`Parser.parse` 内部 `normalizeLines` 跑两次、金额候选扫一遍、状态与金额复核各扫一遍、商户/备注/单号 9~11 个标签提取器各自扫 lines；`finishUnifiedParse` 普通分支未校验当前窗口类名是否已切走 | parse 单次数十~数百毫秒（文本长、多候选金额时更久），在单线程池串行排队 | PERF-005 |
| 9. 自定义规则与旧关键词兜底 | 主线程（或在异步失败后主线程补扫） | `tryCustomA11yRules`：`captureSnapshot`（≤180 节点）→ `A11yRuleEngine` 正则/选择器匹配 → 状态/金额/商户/账户/时间提取；或 `scanAndAnalyzeBounded` 关键词节点匹配 | 未先用 `hasEnabledRuleForPackage` 短路就抓 180 节点快照；每次编译正则、9 次时间格式异常试错；`matchAsset` 两次（第二次传空串白调）；旧关键词路径循环里对每个文本节点查 keywords 与 `matchAsset` 并反复 `getRootInActiveWindow` | 正则编译+异常栈使单次成本放大数倍~数十倍 | PERF-006/007 |
| 10. OCR 兜底 | `ScreenOcrFallback` 独立线程 → 主线程回调 | 无障碍截屏 `HardwareBuffer` → 拷贝 Bitmap → `OfflineScreenshotRecognizer.extractTextBlocking` → 文本行 → 构造 `ParsedBill` | 已有 600ms 间隔、8s 冷却、30s 失败退避（好）；回调主线程做了包名+Activity 类名+敏感页二次校验（这点比普通文本分支严谨），但 `getRootInActiveWindow` 所得 root 未回收 | 百毫秒~秒级（模型冷启动首次加载较慢，属组件包加载成本），不阻塞主线程识别但占工作线程 | PERF-004（小） |
| 11. Engine 标准化与决策 | `AutoAccountingEngine.EXECUTOR`（2 线程无界队列） | `NormalizedTransaction` → `toLegacyParsedBill` 反向转回 `ParsedBill` → `reconcileDiscountedPageAmount` 重算金额候选 → `DecisionEngine.decide`（分类层 1~8 + 账户 `matchAsset`）→ 产出 `TransactionDraft` | 多了一次新旧模型逆向转换与对象复制；金额候选重算；`DecisionEngine` 每次重建分类树、用户规则 JSON 解析两遍；开启自动资产开关后 `matchAsset` 循环跨池 latch 阻塞查库；队列不预去重且图片慢 OCR 与实时混排 | 受 DB 繁忙度、规则数、OCR 排队影响可大幅波动（百毫秒~数秒级） | PERF-006/009/010 |
| 12. 指纹与确认队列投递 | Engine 线程 → 回主线程 `openConfirmPopup` | `buildFingerprint` → `isPersistedDuplicate`（Room 查询）→ `reserve`（SP commit）→ 实时确认分支 `releaseQuietly`（SP commit）→ `CONFIRM_POPUP` → 主线程 promptSig/crossSourceKey/队列查重 → `persistConfirmationRecovery`（Keystore 加密+commit） | 实时分支 reserve/release 两次同步写盘纯浪费；指纹查 Room 与 SP 重复；crossSourceKey 仅 `金额+方向` 120s 误杀真同额交易；promptSig 含 `textHash` 易抖动导致队列重复；恢复加密+commit 在主线程 | Keystore + fsync 单次十~几十毫秒不等（取决于机型存储与安全芯片繁忙度） | PERF-002/008/009/021 |
| 13. 弹窗展示与持久化 | 主线程 Compose + 保存时 `databaseWriteExecutor` 事务 | `AutoTrackConfirmActivity`（Compose 读全局单例 state，IO 加载资产）→ 用户改字段/点保存 → 主线程 pre-save 快照加密 commit + 指纹 build + `isDuplicateExcludingReservation` → 后台事务内 `isPersistedDuplicate`（Room）+ `TransactionDedupEngine`（±3min 合并查询）+ insert + 资产余额更新 + `recordInDatabase` | 事务内 ±3min 同额合并误吞用户确认的真实新账单且跳过资产更新、仍回调 `onSaved`；合并 SQL 无 LIMIT 全查 List 再 minByOrNull 且索引失配；成功后触发多路重复副作用（Widget/上传/向量/记忆等） | 事务耗时随账单量与索引扫描增长（1k~50k 压测验证） | PERF-003/008/012 |

### 5.3 无障碍审计结论

- **不是无障碍架构方向错了，而是缺少“单次有界快照 + 阶段化快速淘汰 + 后台决策 + 页面一致性校验”的标准流水线**：
  - 当前把“节点树遍历”当成免费操作，每个 Parser 自己遍历；
  - 把“文本非空”当成“值得做全量语义解析”，缺少中间层账单信号预筛；
  - 把“安全敏感页 fail-closed”误用在“节点读取异常”上，导致稳定性和识别率双输；
  - 跨线程异步结果回投时普通解析分支漏做了 OCR 分支已有的页面一致性检查。
- **保护红线重申**：优化该链路时，绝不可以为了省事关闭 `typeWindowContentChanged`（账单列表/收银页字段动态填充依赖它）、不能砍掉无障碍服务监听、不能跳过用户确认弹窗、不能在敏感页做任何规则解析或写日志。

---

## 6. 维度六：规则引擎和自动记账专项审计

### 6.1 JSON 规则加载与缓存机制

| 规则来源 | 存储位置与加载机制 | 缓存现状 | 问题与关联 |
| --- | --- | --- | --- |
| 自定义无障碍规则 `A11yRule` | `A11yRuleRepository`：本地 JSON 文件持久化；`loadRules` 带 `@Synchronized` 与 `@Volatile cachedRules` 缓存，`cachedEnabledPackages` 缓存启用规则包集合 | **已有内存缓存**（好）；保存规则后更新缓存；远端规则热更新 `RecognitionRulePackUpdater` 可触发覆盖合并 | 匹配器无 Pattern 编译缓存；每次按 `isBuiltIn` 过滤复制、每次 `sortedWith` 重算 specificity（`PERF-007`） |
| 内置支付/金额/时间/状态规则包 | `LocalAutoTrackRulePack`、`AmountRules`、`TimeRules`（`time_exp_pattern.txt` 13.8KB 从 assets 读取一次并编译）、`RecognitionRulePack` | **正则已预编译**；`TimeRules` 有 `BoundedCharSequence`（5 万步/20ms 预算、前 256 字符）防 ReDoS | 规则短语集合本身高效；主要浪费是外部多次调用它们扫描同一文本（`PERF-005`、金额候选重算） |
| 用户分类规则 `CategoryRule` | `AiCategoryRuleManager`：存于 SharedPreferences `KEY_RULES_JSON`（JSON 数组字符串），带 `scope`/`priority`/`enabled` | **无内存缓存**：每次 `getRules` 全量 `new JSONArray` 构造对象列表 | 每次匹配全量 JSON 解析 + 全收集排序；单笔 decide 内调 2 次以上（`PERF-010`） |
| 自动资产规则 | `AutoAssetManager`：SharedPreferences `Set<String>`（`pkg\|kw\|assetId` 字符串编码） | 无规则列表对象缓存：每次 `getRules` new ArrayList + `AssetRule.fromString`（含字符串 split） | 循环逐条 addRule 造成 O(N²)（`PERF-016`）；匹配走 latch 查库（`PERF-006`） |
| 短信识别规则 | `assets/sms_rules.json`（约 100.7KB、约 921 条规则）由 `SmsRuleEngine`/`SmsBillParser` 处理（本次未逐行读完正则预编译细节，列为补充确认点） | 开关默认关闭；开启时在 `databaseWriteExecutor` 上解析 | 在共享数据库写入池执行纯 CPU 正则匹配，占用 DB 写线程并跨池投递 Engine（`PERF-018`/执行器风险节） |
| 关键词规则 | `KeywordManager`：SP `StringSet`（`keywords_<pkg>_<type>`） | 直接读 SP 内存 Set（快），但返回内部 Set 引用 | 旧 `scanAndAnalyzeBounded` 主线程循环内重复拼 key 读两次 Set（轻微，合并入 `PERF-001` 优化） |

### 6.2 规则优先级、匹配顺序与用户规则语义

当前扫描优先顺序（`SelectToSpeakService.scanRunnable`）为：

1. 敏感页守卫中止（安全最高优先级，合理）。
2. `parserRegistry.dispatch`（已注册渠道专属 Handler，按支付宝→微信→拼多多→抖音→美团→京东→通义→云闪付→抖省省→淘宝的注册顺序，任一命中返回 true 即终止）。
3. `tryUnifiedPipeline`：文本非空即提交通用 `ParsedBill.Parser.parse` 并返回 true（截断后续所有同步规则）。
4. 用户/内置自定义规则 `tryCustomA11yRules`（只能拿到非空文本直接进入的情况；文本非空时几乎总被第 3 步截断或延后到异步失败补扫）。
5. `scanAndAnalyze`（旧关键词兜底，且主要针对未注册渠道关键词场景）。

**这里的核心架构/业务张力**：
- 对微信、支付宝、拼多多等**已注册渠道**，渠道专属 Handler 优先完全正确——它们最懂自家页面字段，不能被泛化规则覆盖（保护业务准确率的关键！）。
- 问题在于**用户自定义规则**（`isBuiltIn == false`）的定位：用户写自定义规则往往是为了修正**通用规则识别不了的特定银行 App / 特定页面 / 特殊优惠格式**。当第 3 步统一通用解析抢先返回一个“勉强有效但字段不完整”的 `ParsedBill` 并直接 `deliverUnifiedBill` 时，用户更精确的自定义规则根本没有机会生效！反之若让自定义规则无条件排最前，又可能干扰支付宝/微信专属精确 Handler。
- 推荐的安全优先级（已在 PERF-005 方案中给出，严格保护各渠道准确率）：
  `敏感页守卫 → 已注册渠道专属 Parser → 用户自定义规则（按包名预筛 + 预编译缓存匹配）→ 通用统一语义解析（带账单信号预筛）→ 旧关键词兜底`。
  这样既保住了支付宝/微信/拼多多/云闪付专属规则的准确率，又让用户的自定义规则在通用解析前发挥定制作用，同时避免普通页面先白跑一次全量通用 parse 再跑自定义规则。

### 6.3 正则编译与执行性能、ReDoS 风险分级

| 位置 | 是否预编译 | 输入规模与执行方式 | 风险评级 |
| --- | --- | --- | --- |
| `A11yRuleEngine.extractField` / `extractByRegex` | 否，每次 `Pattern.compile` | 编译 + 对 `fullText` / 字段值 `find()`/`matches()` | 高（编译 CPU 高；用户自定义嵌套量词正则无 ReDoS 预算保护，若正则灾难回溯且跑在主线程则严重） |
| `A11yRuleEngine.extractSmartAmount` | 否，循环内 `Regex(...)` | 每个金额候选数字编译一次 | 中高（分配和编译开销叠加） |
| `A11yRuleEngine.parseTimeMillis` | 无 Pattern，但每次 new 9 个 `SimpleDateFormat` | 靠抛 9 个 `ParseException` 试错 | 高（异常栈构造极昂贵） |
| 渠道 Handler `String.matches` / 循环 `Pattern.compile` | 否 | 主线程循环对每个节点文本匹配 | 高（`PERF-001`） |
| `AmountRules.findAmountCandidates` | 是（预编译 Pattern） | 每行约 6 个正则 + 遮蔽/剔除优惠噪声段扫描 | 中（单次可接受，**问题是被跨层重复调用**：Parser 内 1 次、reconcile 1 次、showConfirmWindow 无候选 resolve 1 次） |
| `LocalAutoTrackRulePack` | 是（`CompiledGroup` 预编译合并正则） | 按优先级层 1~8 合并匹配 | 低（设计良好，继续保留） |
| `TimeRules`（TimeExp） | 是（全量正则加载一次） | `BoundedCharSequence` 5 万步 / 20ms 预算 / 最多 256 字符 | 低（防 ReDoS 标杆实现，可在自定义规则引擎复用其 `BoundedCharSequence` 思路） |
| `LogRedactor` | 是 | 每次串行 8 次 `replaceAll` | 中低（单次几毫秒级，问题仅在日志开启时对上千节点逐节点调用） |

### 6.4 渠道 Parser 之间重复代码与重复处理

- **重复逻辑表现**：
  - 支付宝、微信各自的支付成功页、账单详情页 Handler 结构高度相似：`flattenNodes` 建 `allNodes` → 遍历找“金额”特征文本（正则匹配大金额）→ 遍历找商户/商品说明标签（“商户全称”“商品说明”“收款方”“对方账户”等）→ 遍历找“支付方式”（`PaymentMethod`/`LabelValueExtractor`）→ 检查优惠/立减（再跑一遍金额候选找立减/抵扣/红包标签）→ 判断状态（成功/退款/关闭）→ 组装十余个字段调 `postConfirmWindow`。
  - `handleAlipayBillDetailPage`（3413–3672，约 260 行）、`handleAlipayPaySuccessPage`（5009–5279，约 271 行）、`handleWeChatBillDetailPage`（4352–4587，约 236 行）等超长方法各自重复编写“邻近行查找标签值”与“金额合法性过滤”循环（相邻行间距窗口硬编码如 ±3/±5 行，在各 Handler 各写一遍）。
  - 同时 `LabelValueExtractor`、`TransactionAmountResolver`、`MerchantRules` 已经提供了通用标签配对与金额解析能力，但 Handler 内部仍混用“自己手写 for 循环找标签”和“调通用 Extractor”，同一段文本被重复搜索多次。
- **优化原则（绝不损害渠道准确率）**：
  - 抽取共同的**遍历/标签邻近查找原语**（基于共享 `PageSnapshot` 按 viewId/文本标签/相对位置查找）消除节点重复遍历和 `String.matches`；
  - **保留每个渠道自己的页面判定谓词与优先级字段规则**（不强行合并成一个通用模板，避免支付宝的“优惠抵扣”规则和微信的“立减金”规则互相污染——AGENTS 明确记载过微信全额退款、支付宝立减抵扣为 0 等特殊规则，合并模板极易回归）；
  - 对特殊业务规则（立减金抵扣后实付为 0 时禁止 0 元入账、全额退款识别、组合支付 `&` 拆分等）在优化前后**逐条跑黄金集测试**，确保字段准确率 100% 不退化。

### 6.5 商户、金额、时间、优惠与支付方式识别：性能与准确性耦合点

- **金额与优惠/立减信息**：
  - `AmountRules` 候选提取与 `TransactionAmountResolver` 设计本意是结合上下文（实付/合计/优惠后/立减标签）选准金额；问题在于统一管道和 `reconcileDiscountedPageAmount`（`AutoAccountingEngine.java:1191-1233`）又对 `rawText` 调 `AmountRules.findAmountCandidates` 做“优惠页金额对账”。如果 `NormalizedTransaction` 在解析阶段已经算出了权威的实付金额与立减明细，Engine 不应重新用裸文本启发式去覆盖已识别金额（这正是用户问题中问的“已经识别的金额被其他规则覆盖”风险点！`reconcileDiscountedPageAmount` 会检查原始页面文本中的优惠后实付与当前 amount 是否不一致并尝试修正——若原始文本拼接顺序变化或含多笔金额（如合计与明细并存），重扫裸文本可能把正确的金额改成页面上的其他数字）。**建议**：只在 `NormalizedTransaction` 明确标记 `amountNeedsReconcile` 或来源为缺少字段标签的旧 OCR 兜底结果时才运行该对账，已带强字段标签（`strongFieldLabelCount > 0`）的金额不重复改写；并用优惠/立减专项回放集验证对账覆盖率不下降。
- **商户识别**：Parser 内 6~7 路提取器 + `stripMerchantShells` + `MerchantNameFilter` 清洗已较完善；重复开销在自定义规则路径与 Engine 内再次规范化（`canonicalMerchant` 多次计算），统一在一次 `DecisionInput` 构建时计算即可。
- **时间识别**：`TimeRules.parseBillTimeWithPrecision` 带精度返回且防 ReDoS（好）；主要慢在 `A11yRuleEngine.parseTimeMillis` 的 9 次 `SimpleDateFormat` 异常试错（`PERF-007`）与多次重复调用。
- **支付方式识别**：这是当前**准确性最弱且与性能问题交织**的环节：
  - 规范实现 `AssetAccountRules`（处理 `&` 组合支付、剔除红包/立减/券优惠片段、账户余额→支付宝余额归一、零钱→微信零钱、花呗分期→花呗、保留银行卡尾号 `(1234)`、卡号尾号匹配且不做双向 contains）**只在 2 个导入器中使用**；
  - 自动记账主链 `DecisionEngine.resolveAsset` 用的是 `AutoAssetManager`（对整页 `rawText` 双向 `contains`、规范化结果逐资产现算、跨池 latch 查库、超时返回 -1）；
  - 自定义规则与部分 Handler 传入的 `assetIdHint` 也只是做了简单名称 contains（如确认页 `autoMatchTransferAccounts` 对 `note + sourceText` 做 contains 找转出账户，可接受因为仅转账预填且受页面字段限制）；
  - **优化方案（`PERF-006`）直接把 `AssetAccountRules` 接入自动记账主链并配内存账户快照缓存**，是同时提升**支付方式识别准确率**和**消除 DB/锁开销**的一举两得优化（也是少数能带来明确准确率正收益的“优化”）。接入时必须用大量真实支付方式字符串做新旧对照，确认不会把原本能匹配上的正确账户变少（用 `AssetAccountRules` 既有的别名与卡号尾号规则覆盖）。

### 6.6 重复交易去重与解析失败回退

- **去重分层冲突**：详见 `PERFORMANCE_ARCHITECTURE.md` 第 6 节 6 层去重表和 `PERFORMANCE_ISSUES.md` 中 PERF-002、PERF-003、PERF-021。核心修复路线：
  1. **权威底座**：`TransactionFingerprintStore`（精确订单号/秒级指纹 + SP 预留/短窗 + Room 7 天/15s 指纹表）。
  2. **弹窗队列内合并**（用户尚未保存）：仅用于防止“屏幕上的同一个弹窗还没处理又收到重复识别”，用稳定业务键且只在 Active 窗口存活期合并。
  3. **跨通道同报合并**：同一笔交易在几秒内被无障碍和通知同时捕获，如果订单号一致直接合并；无订单号时结合规范化商户+金额+方向+时间接近（如 ±10~15 秒）判定为同一次支付的跨源上报并合并到一个确认项，**不要**用“同额就拦 120 秒”或“±3 分钟自动合并旧账单”。
  4. **落库幂等**：只依靠事务内精确指纹（Room `isPersistedDuplicate`）与 SP 排除自占位复核；用户确认保存的账单绝不因“金额一样、时间近”被合并消失。
- **解析失败后的回退链**：
  - 当前回退链：渠道 Parser 未命中 → 统一 `parse`（失败可能第二次 parse）→ 判断 `hasBillSignal` / `BankDetailRules` → 若判为有账单可能走 `ScreenOcrFallback`（受冷却/退避限制）→ 异步 `resumeTrailingScanAfterUnifiedPipeline` 再跑自定义规则与 `scanAndAnalyze`（关键词）。
  - 问题：回退链不仅串行拉长（单次失败回退累计耗时可达数秒），而且回退路径中的步骤之间会重复执行（自定义规则在统一 parse 失败后跑，但旧 `scanAndAnalyze` 又在后面跑，若两者都通过各自条件调用 Engine 可能双路投 Engine，最终靠 120s 粗键或指纹兜底拦截——把重复抑制问题推给后端去重擦屁股）。
  - 优化：明确**单次扫描会话（scanSessionId）内的唯一候选决策状态机**：一旦某条路径产出有效确认候选并投递，本次会话其余兜底路径不再重复投递（除非新的事件包含显著不同的页面指纹）；同一页面的失败回退也要带上 `visitId` 和页面快照版本号，切页后所有挂起回退任务自动作废。

### 6.7 `ParsedBill`、`NormalizedTransaction` 与 `AutoAccountingEngine` 的真实关系

（纠正用户问题中“不要假定模块存在于固定路径”的要求——以下均从最新源码确认）：

- `ParsedBill`：`app/src/main/java/com/example/budgetapp/util/autotrack/ParsedBill.java`（778 行），内部静态类 `Parser`（`parse` 方法在 224–531 行）。它是**文本解析阶段的直接产物**，由 `ParsedBill.Parser.parse(...)` 从行列表/文本 + `ChannelRule` 提取出来。
- `NormalizedTransaction`：`app/src/main/java/com/example/budgetapp/util/autotrack/NormalizedTransaction.java`（491 行），**不可变语义标准化模型**（把状态、方向、金额拆分、时间精度、来源元数据规范化），通过 `NormalizedTransactionAdapter.fromParsedBill(...)` 或 `fromRecognizedFields(...)` 转换得到。
- `AutoAccountingEngine`：`app/src/main/java/com/example/budgetapp/automation/AutoAccountingEngine.java`（1435 行，不在 `util` 下）。它接收 `Request`（内含 `NormalizedTransaction` 或 legacy `ParsedBill` 或图片字节等），调用链为：
  `process` → 构造 `Reference`（`buildLocalRef`：若只有 `NormalizedTransaction` 先 `toLegacyParsedBill` 反向转回 `ParsedBill`，再调 `DecisionEngine.decide`）→ 产出 `Decision` 并包装成 `ai/TransactionDraft`（`buildLocalDraft`）→ `prepare`/`processOne` 检查去重指纹与 `AutoAccountingPolicy` → 实时请求生成 `CONFIRM_POPUP`（返回 `AutoTrackConfirmItem` 给调用方弹窗）；非实时草稿请求允许走 `AUTO_POSTED`（持久化落库，非实时自动识别路径，实时识别保护不受影响）。
- 总结三者职责演变：原本 `ParsedBill` 是核心模型 → 引入 `NormalizedTransaction` 做更干净的语义边界 → 引入 `AutoAccountingEngine` 统一多渠道决策与分类，但 `DecisionEngine` 仍保留了 legacy `ParsedBill` 入口且 Engine 内部某些桥接代码优先走 legacy，造成了“新模型进来又转回旧模型再决策”的回退式耦合。按 `PERFORMANCE_ARCHITECTURE.md` 第 3 节的建议让 `buildLocalRef` 在已有 `NormalizedTransaction` 时直接调 `decide(ctx, normalized, now)` 即可低风险去掉逆转换。

---

## 7. 维度七：后台耗电与任务调度审计

### 7.1 任务与唤醒源全景表

| 来源 | 默认开关状态 | 调度方式与频率 | 唤醒时做什么 | 是否必要 / 浪费点 | 关联问题 |
| --- | --- | --- | --- | --- | --- |
| 无障碍服务 `SelectToSpeakService` | 用户在系统开启后持续运行 | 系统绑定常驻服务（非 App 轮询保活，但 App 叠加了 KeepAlive） | 每次窗口状态/内容变化经节流扫描 | **核心功能必要，绝不能靠关掉或加超长延迟来省电**；要省的是单次扫描的 CPU/IPC 成本 | PERF-001/005 |
| 无障碍 `setupKeepAliveWindow` | 有悬浮窗权限时随服务连接添加 | 常驻 1×1 透明 Overlay View | 无 CPU 唤醒，但常驻窗口树节点 | **非必要**（系统无障碍绑定不依赖 Overlay View 保活） | PERF-017 |
| 常驻前台服务 `KeepAliveService` | 由 `KeepAliveSettings` 控制（用户可开关） | FGS `specialUse`，`stopWithTask=false` | 监听今日收支 LiveData（任意表变更重算）+ 屏幕/日期/时间广播，刷新自定义 RemoteViews 通知 | 常驻 FGS 对防杀有帮助；浪费在重复 `startForeground`、无变化也 `notify`、全账本 SUM 口径不一致 | PERF-017 |
| `AccessibilityGuardWorker` | 默认启用（延迟 1.2s 排入） | 周期 WorkManager **15 分钟**，`UPDATE` 策略 | 检查无障碍是否仍在运行，掉线才尝试修复/告警 | 有业务价值（防 ROM 杀无障碍），逻辑合理；浪费在每次冷启动 `UPDATE` 写 WM DB 和重排 | PERF-018 |
| `RecurringTransactionWorker` | 默认排入（1.2s 后） | 周期 WorkManager **1 小时**（注释写每天），`UPDATE` 策略 | 开写事务查询 `isSettled=0 AND scheduledExecuteTime<=now` 激活到期预生成账单 | 有周期规则时必要；**无规则用户永远空跑**，且查询本不需写事务，与 onResume 重复 | PERF-018 |
| `AssetReminderWorker` | 默认排入（1.2s 后） | 周期 WorkManager **1 天**，`UPDATE` 策略 | 检查资产到期提醒 | 有业务价值；每次冷启动 `UPDATE` 重排多余 | PERF-018 |
| `DailyInterestService`（实际是 BroadcastReceiver） | `daily_interest_enabled` 默认 true | `AlarmManager.setRepeating(RTC_WAKEUP, 次日1点, INTERVAL_DAY)` | 遍历计息资产计算昨日收益并更新资产/写记录（具体实现 `onReceive` 内部使用 goAsync/异步未逐行读完，按日终计算功能定位） | 计息业务合理；浪费在每次冷启动重设 `setRepeating` 和冷启动触发完整 Application 初始化；非 Doze 精确闹钟不宜再提高频率 | PERF-018 |
| 开机/替换广播 `KeepAliveBootReceiver` | Manifest 静态注册 exported | `BOOT_COMPLETED`、`LOCKED_BOOT_COMPLETED`、`QUICKBOOT_POWERON`、`MY_PACKAGE_REPLACED` | 开机/应用覆盖更新后恢复保活与无障碍相关状态 | 合理必要（重启恢复），静态 Receiver 会触发一次进程冷启动执行 `MyApplication.onCreate` | 背景开销（正常） |
| 支付通知监听 `PaymentNotificationListenerService` | 用户在系统授权后 | 系统通知服务回调 | 每条通知在**主线程**跑完方向/状态/金额/商户/时间本地解析再投 Engine；60s `pkg\|title\|body` 本地去重 | 核心识别源必要；浪费在主线程做全部解析且独立 60s 去重会吞真实同额通知 | PERF-002（主线程解析见 1.1） |
| 短信监听 `SmsBillReceiver` | `SmsBillParser.isEnabled` **默认 false** | `SMS_RECEIVED` 广播，`goAsync` | 在 `databaseWriteExecutor` 跑 921 条规则匹配与解析 → 再嵌套投 Engine 2 线程池，等回调 finally `finish()` | 核心可选功能，识别在后台线程做（好）；浪费在占用 DB 写池跑 CPU 正则 + 跨两池嵌套拉长 PendingResult 存活（队列堵塞时有超 10s 广播 ANR 隐患） | 执行器风险（纳入 `PERF-009` 队列分离与线程池整理方案） |
| 截图气泡 `ScreenshotBubbleWatcher` | **默认 false** | ContentObserver 监听整个 MediaStore 图片 URI | 每次图片变化起协程查 MediaStore 最新行再过滤 | 关闭时零开销；开启时非截图图片也查库且事件不合并 | PERF-023 |
| WebDAV 自动同步 | `webdav_auto_sync` **默认 false** | 数据变更触发，3s 防抖、15s/60s 重试，单线程调度器 | 全量查库 + 全量 JSON + 内存 ZIP + MKCOL/PUT/MOVE/DELETE，失败全量重来 | 开启后有用户价值；浪费在全量内存四份拷贝、每次 MKCOL、双次 PUT、失败重打包 | PERF-011 |
| MCP 本地服务 | `McpConfig.isEnabled` **默认 false** | 应用启动自启（若开启）监听 `127.0.0.1` | `accept` 1s `SoTimeout` 异常轮询，处理 JSON-RPC | 开启时每秒异常轮询多余；改阻塞 accept+close 唤醒即可 | PERF-024 |
| 自动备份/识别规则热更新/向量学习 | 规则覆盖按需；向量默认由配置控制 | 启动 IdleHandler 后裸线程预热、保存后队列学习 | BGE 模型预热与向量学习入队 | 异步非实时路径，不阻塞主线程；但裸 `new Thread` 频繁 | PERF-018/022 |

### 7.2 后台线程调度与跨池嵌套

- **执行器嵌套导致延迟放大**：
  - 短信：`databaseWriteExecutor`（等任务跑完解析）→ `AutoAccountingEngine.EXECUTOR`（再排队跑决策/指纹）→ 主线程（openConfirmPopup）。一条短信触发弹窗要跨 3 次线程池交接，每跳一次都受前池排队情况影响；且 `BroadcastReceiver.PendingResult` 一直到最后 Engine 回调才 `finish()`（`SmsBillReceiver.java:88`），若 Engine 队列被图片 OCR 堵住（`PERF-009`），广播存活时间被拉长，超过系统广播超时预算（前台 10s/后台 60s，常见 10s）就有广播 ANR 风险。
  - 优化：短信解析改到独立的 CPU 轻量池（不占 `databaseWriteExecutor`），并且收到短信完成本地规则解析后即可先 `pendingResult.finish()`（后续自动记账确认通过持久化恢复队列与前台服务保证不丢，不依赖一直持有广播锁——不过需要确保系统杀进程前任务已持久化：更稳妥做法是把解析出的候选先写入持久恢复队列再 finish，或者把 PendingResult 持有时间限制在解析完成后立即 finish 并让 Engine 的持久恢复兜底。方案评审时选“先持久化快照再 finish”最安全，既无 ANR 风险又不丢单）。
- **禁止通过破坏无障碍可用性省电**：所有保活/Worker 优化均不涉及降低无障碍事件监听级别、不取消无障碍服务绑定、不拉长实时支付识别的节流窗口。

---

## 8. 维度八：架构和代码质量审计

### 8.1 超大类、超长方法与重复代码（精确行号证据）

| 文件/类 | 规模与超长方法证据 | 影响 |
| --- | --- | --- |
| `SelectToSpeakService.java` | **6748 行**，122 个方法；`tryCustomA11yRules` 274 行（550–823）；`handleAlipayBillDetailPage` 260 行（3413–3672）；`handleAlipayPaySuccessPage` 271 行（5009–5279）；`handleWeChatBillDetailPage` 236 行（4352–4587）；`persistTransactionSyncInternal` 212 行（3025–3237）；10 个 `saveTransactionToDatabase`、6 个 `saveTransferToDatabase`、11 个 `showConfirmWindow` 重载（参数最多 24 个，连续 4 个 `Runnable`） | 职责过载：无障碍宿主、渠道 Parser 集合、规则调度、弹窗队列、加密恢复、去重和 DB 事务持久化全部揉在一起；改一处动全身，性能优化极易漏改某一条分支 |
| `BackupManager.java` | **4432 行**；`importFromQianji` 约 173 行（1719–1892）、`importFromExcel` 约 290 行（2793 起），共 15+ 个 `importFromXxx` 结构雷同方法 | 每种第三方导入重复实现行循环、清洗、分类匹配、资产匹配与去重拼装，批量规则恢复漏用批处理（`PERF-016`） |
| `MiuixAutoTrackConfirmScreen.kt` | **3294 行**单个 Compose Screen 文件，内部几十个 `var ... by remember` 状态与大量局部函数（`autoMatchTransferAccounts` 等） | 部分状态变化影响范围大；保存按钮 onClick 内聚了大量校验、学习弹窗触发、加密持久化、指纹复核逻辑 |
| `FinanceViewModel.java`（1843）/ `MiuixStatsPage.kt`（2270）/ `AiChatActivity.java`（2333） | 均超 1800 行 | 多职责叠加 |
| `MiuixRecordPage.kt` 死类 | `class MiuixRecordPage`（132–703 行，共 572 行）在全仓**没有任何外部实例化**（外部主壳 `MiuixMainShell.kt:419` 调用的是 `fun MiuixRecordTabScreen`，750 行起），但该类内仍保留了一整套 `RecordTopBar`/`RecordContent`/订阅与缓存失效代码 | **大段重复死代码**，严重干扰阅读与审计（容易把死类里的订阅段 430–456 误当成主入口）。建议清理，减少维护与误判（`PERF-025`） |
| 未使用/陷阱方法 | `startForegroundNotification`（调用点已注释）、`TransactionImportDedup.isDuplicate(tx, list)`（0 调用，每次全量建索引）、`AutoAssetManager.matchAsset(..., "")` 空串调用 | 误导维护，潜在 O(N²) 陷阱 |

### 8.2 不合理的单例、全局状态与耦合

- **`AutoTrackConfirmState` 全局可变单例**：30+ 个 `public` 可变字段，由 Service `presentConfirmPopup` 逐字段覆盖、Activity `onNewIntent`/Compose 读取、用户编辑时双向同步，再加上 `synchronize` 同步块和 `StateFlow`/监听器混用。多笔并发或快速交接时依赖 `presentingInProgress` 等标志防重入，状态机复杂。
- **服务反向依赖 UI 与根包**：
  - `util/autotrack` 的 `DecisionEngine` 位于 `util` 包但承担核心业务策略；`util` 反向调用根包 `BackupManager.triggerAutoUploadIfEnabled`（38 处引用权重），形成 `root_pkg ↔ util` 环；
  - `AppDatabase`（数据层）调用 `util.DemoModeManager`，而 `DemoModeManager` 反向调用 `AppDatabase` 形成 `database ↔ util` 环（`AppDatabase.java:710`）；
  - Compose UI（`miuix`）大量直接 `AppDatabase.getDatabase(context).xxxDao()`（102 处权重），绕过 ViewModel。
- **不必要的依赖与资源**：
  - 项目已去除 Apache POI（好，大幅减小方法数与包体），使用自研 SAX/Zip `.xlsx` 解析与 jxl `.xls`；
  - 已剔除 QNN/OpenCV 等原生依赖，仅保留 ML Kit 和按需加载的 ONNX（`libonnxruntime.so` 用占位库 pickFirsts，运行时从按需组件包加载真实库——注意：**`useLegacyPackaging=true` + `pickFirsts` 占位 `.so`** 是为了减小 APK 体积，不影响运行时从组件包 `System.load` 真实 so 的机制；本次未深审 `FeaturePackManager` 解压与 native library 加载路径正确性，列为覆盖边界）；
  - MPAndroidChart（v3.1.0）与 Miuix 图表若并存需确认是否部分图表页仍引旧库（本次未逐一核对图表调用点，不断言未使用）。
- **测试难测的业务逻辑**：
  - 核心确认与持久化逻辑写成 `SelectToSpeakService` 的静态方法且依赖 `context.getSharedPreferences` 同步 IO、Keystore 和 `AppDatabase.getDatabase` 全局单例，导致普通 JVM 单测无法覆盖确认弹窗去重（`PERF-002/021`）和保存事务合并（`PERF-003`）——这就是为什么这么严重的两个去重 Bug 能在有 940 个单测的项目里存活下来：**单测都在测纯规则函数，而最危险的状态机/持久化交互逻辑全绑死在 Service 静态方法里，完全没有被测试覆盖！**
  - 因此优化方案把“抽出不依赖 Android Service 实例的纯业务决策/去重/键生成类（可传时钟接口 `Clock`）”作为必要前置——**这不是为架构而架构，而是为了能写出回归测试证明不漏单、不误合并**。

### 8.3 架构结论：重构能否带来实际性能收益？

- **能直接带来性能收益的重构**（高收益且改动面可控）：
  1. 抽取纯数据 `PageSnapshot`（一次采集替代 5~10 轮 Binder 遍历）与预编译规则/分类规则缓存（直接砍 CPU 与 IPC）。
  2. 把弹窗业务键生成、队列合并与去重判定从 `SelectToSpeakService` 抽成**纯 Kotlin/Java 无 Android 依赖的状态机类**（传入 `LongSupplier clock`），附带完整 JUnit 测试——直接根治 `PERF-002/021` 并消除 Engine 中重复指纹查重与 reserve/release 空转。
  3. 把 `persistTransactionSyncInternal` 中的账单写入事务抽成独立的 `TransactionRepository`（或 `AutoTrackTransactionWriter`）普通类（接收 `AppDatabase` 实例而非 Service 静态类），移除事务内 `TransactionDedupEngine` 粗合并与非 DB 广播副作用——直接解决 `PERF-003` 并让 1k/10k/50k 压测可以直接在 `androidTest` 中调用 Repository 压测而无需启动无障碍服务！
- **不能带来直接性能收益、暂不建议现在做的重构**：
  - 引入 Hilt/Dagger、全模块拆分成几十个 Gradle module、全面 Reactive/Flow 重写所有 LiveData、一次性把 6748 行类重写为新架构。这些动作周期长、业务回归风险高，且不会自动消除上述重复遍历与冗余 SQL。按 `PERFORMANCE_OPTIMIZATION_PLAN.md` 的 P0→P4 顺序渐进推进才是正解。

---

## 9. 覆盖情况矩阵与未审计/部分审计说明

| 模块 / 维度 | 覆盖程度 | 具体说明与未深入原因 |
| --- | --- | --- |
| 构建配置 / Gradle / 依赖 / Manifest / 无障碍 XML / CI 工作流 | **完整覆盖** | 全部读取/统计核实，Manifest 标签计数用 XML 解析器精确统计 |
| 无障碍事件入口、节流、窗口选择、敏感页守卫、节点采集器、包名策略、访问访问跟踪 | **深度覆盖** | 全文件/核心段逐行读取，行号级证据 |
| `SelectToSpeakService` 渠道 Handler（23+ 个） | **部分深度覆盖** | 全部做了静态扫描（方法行跨度、`recycle` 计数、`String.matches`/`Pattern.compile` 位置、遍历函数调用）；重点 Handler（支付宝详情、微信详情/成功、转账、preScan 等）读了主体逻辑，但**未逐行读完每一个 Handler 中间所有 if/else 分支**（6748 行中 Handler 群占约 3200 行）。后续修改单个 Handler 前须再通读该方法全文 |
| 统一语义解析（`ParsedBill.Parser`、`AmountRules`、`TransactionStatusResolver`、`TransactionAmountResolver`） | **主体深度覆盖** | `Parser.parse` 主流程（224–531）与候选/状态接口已核查；`LabelValueExtractor.extractByLabels`（151–325）内部各分支未逐行细读，仅核查了其标签列表遍历调用模式 |
| 自定义无障碍规则（`A11yRuleEngine`、`A11yRuleRepository`） | **深度覆盖**（快照存储细节除外） | `A11yRuleEngine` 全文件（498 行）阅读；`A11yRuleRepository` 缓存与快照持久化段核查；`MODE_SELECTOR` 中所有锚点查找细节以主循环与关键分支为准 |
| 自动记账引擎与分类决策（`AutoAccountingEngine`、`DecisionEngine`、`AiCategoryRuleManager`、`LocalAutoTrackRulePack`） | **主链路深度覆盖，底层部分抽样** | `process`/`processOne`/`buildLocalRef`/`prepare` 主流程与 `resolveCategory`/`resolveAsset`/`resolveFlowAccounts` 已核查；`LocalAutoTrackRulePack`（1317 行）确认了预编译 `CompiledGroup` 架构和匹配入口，未逐行审查全部内置词表与每个层分支（属业务规则内容，不需改）；`MerchantCategoryMemory` 只看调用点与接口，未逐行看内部存储格式 |
| 指纹存储（`TransactionFingerprintStore`） | **关键方法覆盖** | `reserve`/`release`/`isDuplicateExcludingReservation`/`currentBootCount`/`hmacSha256`/锁与 commit 段已核实；1267 行中所有字段序列化辅助函数未逐行读完 |
| 数据库（`AppDatabase`、`TransactionDao`、实体索引、去重引擎） | **核心表深度覆盖，其余 17 个 DAO 部分覆盖** | `Transaction` 全部 12 索引、`TransactionDao` 主查询方法、`AppDatabase` 执行器/PRAGMA/迁移/构造已核查；其余表（报销 4 表、批量、向量等）DAO SQL 未逐条 EXPLAIN，将在压力测试计划中纳入 |
| 数据导入与备份恢复 | **结构/热点覆盖，15+ 导入器内部循环部分抽样** | WebDAV 自动上传全链、`populateV9Data` N+1、三处 `addRule` 循环、`TransactionImportDedup` 索引已核实；15 个 `importFromXxx` 未逐个逐行审计列映射细节 |
| 后台保活、Worker、闹钟、通知/短信入口 | **深度覆盖** | 各核心类全文或关键段逐行读取 |
| OCR 与模型加载（`OfflineScreenshotRecognizer`、`ScreenshotOcrHelper`、`OnnxOcrEngine`、`ScreenOcrFallback`） | **资源与调度路径覆盖** | Session 生命周期、Tensor 关闭、超时、Bitmap/HardwareBuffer 回收、退避参数均已核实；PP-OCR 前后处理图像矩阵算法内部未逐行做微基准分析 |
| UI 页面（首页、明细、统计、确认弹窗、主壳） | **数据订阅与关键交互深度覆盖** | LiveData 创建、Pager 预加载、聚合 effect、LazyColumn 结构、资产 IO 查询、ON_PAUSE 与保存 onClick 已核实；Compose 每个子项的具体 modifier/draw 绘制未逐行审查（需 Layout Inspector 实测） |
| 其他外围模块（AI 云端聊天/客户端、`MobiInferClient`、`McpLocalServer` 工具 SQL 与 `McpTransactionWriter`、`McpLedgerTools`、Xposed `AicrHook`、AA 同步 `aa/` 网络细节、`FeaturePackManager` 下载解压、`vector` 数值推理内部、`SettingsActivity` 全部 1407 行逻辑、`MiuixAssetsPage`/`MiuixBudgetPage`/`QuickRecordSheet`/`MiuixRecordEditorActivity` 全行） | **部分覆盖或未深入审计** | 这些模块不处于默认实时自动记账最核心热路径，或文件庞大（数百~数千行）且本次已投入主要精力核查主链路。`SettingsActivity` 另有 13 处裸 `new Thread` 和 481–489 行导入去重已核实，其余导入预览 UI 状态管理未逐行审；AA 账本保存路径（`AaQuickRecordHelper.insertQuickAaExpenseSync` 与云端同步）在 `persistTransactionSyncInternal` 开头分支调用，未深审其网络与事务细节。报告中凡涉及这些模块的内容均已明确限定在已读代码行范围，不做超出证据的全称断言 |
| 运行时真实性能表现（CPU 曲线、内存曲线、帧率、ANR 率、电池 mAh） | **未测量（无真机实测授权与设备连接测试）** | 全部指标在 `PERFORMANCE_BASELINE.md` 标 `待测`；所有问题的“优化收益”字段均填 `待验证` 或 `暂无法估算`，绝不伪造优化后提升百分比 |

---

## 10. 总体审计结论

Booka 已经具备一套功能覆盖非常完整、底层正则规则相当讲究（大量预编译与 ReDoS 预算保护）的记账系统；但**外围调度架构与去重一致性没有跟上识别规则的迭代速度**。

最突出的三个结构性矛盾是：
1. **业务保护最看重的“绝不漏单、绝不重复、每笔记确认弹窗”目前被相互矛盾的去重层破坏**：外层 120s 粗键吞真实同额交易（`PERF-002`），内层写事务 ±3min 同额合并吞掉用户亲手确认的新账单并跳余额（`PERF-003`），而弹窗队列自身的稳定键（`PERF-021`）又没建好。
2. **实时确认弹窗的速度与稳定性被“主线程做重扫描/同步加密写盘”与“后台 2 线程池被慢 OCR/跨池查库阻塞”两头挤压**（`PERF-001/006/008/009`）。
3. **性能隐患集中在架构接缝处而非孤立函数**：重复遍历、重复解析、多模型转换、六层去重、双轨资产匹配都是“各模块各自正确、串起来互相重复和冲突”的结果。

因此，推荐的优化路线**绝不推倒重写、不更换框架、不碰识别规则本身的准确率语义**，而是按 `P0（账务正确性与主线程 ANR/泄漏红线） → P1（快照采集、规则缓存、快慢队列与账户统一） → P2（DB 索引与 SQL、UI 订阅、后台调度与小组件、日志） → P3（值对象封装、收敛持久化入口、死代码与文档治理） → P4（Macrobenchmark/基线 Profile 与持续监控）` 逐级推进，每一步都用回放准确率、漏记/重复专项测试和 Perfetto/Macrobenchmark 实测数据来验证。

最详细的落地任务清单、逐项文件修改、兼容性、副作用与回滚步骤见 **`PERFORMANCE_OPTIMIZATION_PLAN.md`**。
