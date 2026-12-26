# Booka 性能基线（PERFORMANCE_BASELINE）

> **最重要的诚实声明**：
> 本次审计为**第一阶段（静态源码审计 + 方案制定）**。审计过程中：
> - **未连接任何真机执行测试**，未运行 Profiler、Perfetto、Macrobenchmark、Battery Historian、`dumpsys meminfo`、`dumpsys batterystats` 或 `EXPLAIN QUERY PLAN`；
> - **未执行任何 Gradle 构建、单元测试、仪器测试或 benchmark**（严格遵守用户纪律与项目多会话约束）；
> - 未触发任何 GitHub Actions 工作流（尤其未触碰被禁止的历史 `unit-tests` Job）。
>
> 因此，本文件中**所有运行时性能指标（启动毫秒、帧率/卡顿率、内存 MB、CPU %、耗电 mAh、SQL 查询毫秒）一律标记为 `待测`，没有任何编造的数值**。下方提供的数字仅有两类：①**源码中静态写死的配置参数基线**（可精确复核，代表“设计上限/默认参数”，不等于实测耗时）；②**历史遗留构建/测试日志的文件事实**（仅作旁证，明确标注时间与非当前 HEAD 属性）。

---

## 1. 基线测量环境档案（待实测时填写）

所有后续性能对比实验必须使用**同一台基准机**、**同一系统版本**并记录以下环境信息，禁止拿不同手机或不同 ROM 的数字做前后对比：

| 环境字段 | 本次状态 | 实测时填写 |
| --- | --- | --- |
| 测试设备型号 / SoC / 内存容量 | 未连接测试设备 | 待填（建议至少 2 台：①中端机如骁龙 7 系/天玑 8 系 + 8GB RAM；②旗舰机如骁龙 8 Gen2+ 对照） |
| Android 版本 / API Level / ROM | 未连接测试设备 | 待填（**必须覆盖一台 Android 10~12（API 29–32）设备验证无障碍节点 recycle 效果，另加一台 HyperOS / ColorOS Android 14~15 设备**） |
| 被测版本号 / commit | `4.4.4.1` (versionCode 125) @ `fe1c337876260dab0d316716933882893a925c82` | 每次基线/回归测量填写 commit hash |
| 构建变体 | 源码配置 `release`（`minifyEnabled=true`、`shrinkResources=true`、arm64-v8a） | 启动/滑动/弹窗测试**必须用 Release 包**（关闭系统开发者选项的“不保留活动”等干扰项；若测 Debug 需单独注明，不能与 Release 对比） |
| 编译状态 | 当前 APK 的 AOT/Profile 状态未实测 | `cmd package compile --reset <pkg>`（强制未预编译基线）/ `BaselineProfileMode.Require` / ` speed` 分开测 |
| 电量与温控 | 未实测 | 电量 50%~80%、拔掉 USB（测电池真实功耗）或固定功耗供电（测 trace）、机身温度 < 35°C、关闭省电模式（另做一组“省电模式”对照） |
| 屏幕刷新率与分辨率 | 未实测 | 记录刷新率（60/120Hz）与分辨率（影响 jank 判定阈值） |
| 测试账单规模 | 当前真机用户库未读取（保护隐私） | 使用隔离测试库预置 **1,000 / 10,000 / 50,000** 条合成账单（严禁删除或污染用户真实数据） |

---

## 2. 运行时性能指标基线表（当前全部 `待测`）

### 2.1 启动、页面切换与列表流畅度

| 指标 | 测试条件 / 工具 | 当前基线值 | 建议目标（非实测，仅作验收参考） | 关联问题 |
| --- | --- | --- | --- | --- |
| 冷启动 TTID（首帧/首内容） | Macrobenchmark `StartupTimingMetric`，`StartupMode.COLD`，迭代 ≥20 次取 P50/P95 | **待测** | 以实测 P95 为基线，优化后 P50/P95 均下降 ≥15% | PERF-022 |
| 冷启动 TTFD（完全可交互） | Macrobenchmark `StartupTimingMetric`（TTFD 报告）或手动 `ReportFullyDrawn` 埋点 | **待测** | P50/P95 相对基线下降 ≥15% | PERF-022 |
| 热启动恢复耗时 | `StartupMode.WARM` / `HOT` Macrobenchmark | **待测** | 以实测 P95 为准 | PERF-022 |
| 主界面 Tab 切换耗时（首页↔明细↔统计↔资产） | Macrobenchmark `FrameTimingMetric` 统计切 Tab 后首帧与稳定帧、导航 trace | **待测** | 页面切换无 >100ms 主线程长帧 | PERF-013/014/015 |
| 明细列表滚动流畅度（50k 账单） | Macrobenchmark `FrameTimingMetric` 模拟 `swipe`；记录 jank 帧占比（>16.6ms / >刷新周期帧比例，以及 SlowUI Thread 耗时 P90/P95/P99） | **待测** | 滚动 jank 率 < 5%（目标值需按设备刷新率校准） | PERF-013/014/015 |
| 统计页首次加载与切月耗时 | 自定义计时埋点（区间查询返回 → `StatsAggregator.aggregate` 完成 → UI 绘制） | **待测** | 切月 P95 相对基线下降 ≥30% | PERF-015 |
| 自动记账确认弹窗端到端延迟 | 从最后一批有效 `TYPE_WINDOW_CONTENT_CHANGED` 事件时间戳 → `AutoTrackConfirmActivity` 首帧绘制（Perfetto + 日志埋点关联 visitId） | **待测** | 中位数 < 400ms，P95 < 800ms（不含用户点击密码等手动步骤） | PERF-001/005/006/009/010 |
| 弹窗保存点击响应延迟 | 点击“记一笔”按钮 → 弹窗关闭/下一笔弹出首帧（Perfetto 主线程 `Message` trace） | **待测** | P95 < 150ms（主线程无 SP commit / Keystore / 指纹锁等待） | PERF-003/008 |
| 弹窗 `ON_PAUSE` / 最小化切换卡顿 | 点击最小化/切后台 trace 主线程最长消息 | **待测** | 主线程单次消息 < 16ms，无 Keystore 加密与 fsync | PERF-008 |

### 2.2 内存与 GC 指标基线（全部 `待测`）

| 指标 | 测试条件 / 工具 | 当前基线值 | 关联问题 |
| --- | --- | --- | --- |
| 冷启动后首页稳定 Java Heap / PSS | `dumpsys meminfo <pkg>`（静置 10 秒后采样，取 5 次均值） | **待测** | PERF-013/014 |
| 首页连续加载 1 万/5 万条账单后的 Retained Size | Android Studio Profiler Memory Heap Dump，查 `Transaction` 实例总数与 Shallow/Retained Size | **待测** | PERF-013/014 |
| 无障碍连续扫描 5,000 次后的 Java Heap 与 Native Heap | 注入/模拟页面事件流（隔离测试环境驱动，非真实骚扰支付 App），前后采样 `dumpsys meminfo` 与 LeakCanary/Profiler Leak 检查 | **待测** | PERF-004 |
| 无障碍 `AccessibilityNodeInfo` 未回收泄漏对象数 | API 29/30 测试机 Heap Dump 统计 `android.view.accessibility.AccessibilityNodeInfo` 实例数（与当前屏幕节点数对比） | **待测**（静态已证实 28 个方法零 recycle，见第 3 节） | PERF-004 |
| 实时确认高峰分配速率（Allocation Rate） | Perfetto / Profiler Allocation Tracking 统计 60 秒高频识别期间分配字节/s 与 GC 次数（区分 Young Gen GC 暂停） | **待测** | PERF-001/007/010 |
| 1k / 10k / 50k 账单下 WebDAV 自动打包上传峰值 PSS | 开启 WebDAV 测试账号，触发自动上传，Memory Profiler 连续采样 `onUpload` 期间峰值 PSS 与 GC 暂停 | **待测**（默认关闭 WebDAV 时此场景不适用） | PERF-011 |
| 长时间后台保活 24 小时内存增长曲线 | 无障碍开启、每 10 分钟模拟一次页面变化，每 1 小时采一次 `dumpsys meminfo` PSS（Java/Native/Graphics 分项） | **待测** | PERF-004/017/019 |

### 2.3 无障碍、规则匹配与 OCR 局部性能指标（全部 `待测`）

| 指标 | 测试条件 / 工具 | 当前基线值 | 关联问题 |
| --- | --- | --- | --- |
| 单次 `scanRunnable` 主线程执行耗时（P50 / P95 / P99） | 场景：微信账单详情页/支付成功页、支付宝账单详情页、拼多多订单详情、非账单首页（美团/高德）各 500 次事件流回放；Perfetto 跟踪 `scanRunnable` runnable 耗时 | **待测** | PERF-001 |
| 单次扫描 Binder IPC 次数与 `getText` 调用次数 | Perfetto Binder 追踪 + `AccessibilityNodeInfo` 包装代理计数器（测试插桩） | **待测**（静态：单次扫描叠加多轮 600~2500 节点遍历） | PERF-001/005 |
| `ParsedBill.Parser.parse` 单次耗时（P50/P95/P99） | 纯 JVM 微基准（无需 Context 的 `parse(ChannelRule, String, long)` 重载）：标准成功页、账单详情页、4000 字混杂噪声页，每类预热 2,000 次后测 20,000 次 | **待测** | PERF-005/007 |
| 非账单页每分钟触发的 `parse` 次数 | 美团/高德/微信聊天等放行包界面停留 5 分钟，统计 `submitUnifiedParse` 调用次数与执行次数 | **待测** | PERF-005 |
| `A11yRuleEngine` 自定义规则匹配单次耗时 | 构造 50 / 200 条自定义规则（含正则与锚点），对匹配页与非匹配包页面测单次耗时（含快照遍历需仪器环境） | **待测** | PERF-007 |
| `DecisionEngine.decide` 单次耗时（开启自动资产开关 vs 默认关闭） | 含 100 条用户分类规则 + 20 个资产账户，分别测纯分类与 `resolveAsset` 耗时分布 | **待测** | PERF-006/010 |
| `AiCategoryRuleManager.getRules` 单次 JSON 解析耗时（50/200/500 条规则） | JVM/仪器微基准直接调用并计时 | **待测** | PERF-010 |
| 规则 ReDoS 最坏耗时 | 对用户正则引擎投喂经典嵌套量词恶意输入 `(a+)+$` 匹配长非 a 串，测试在预算内返回时间 | **待测**（静态已知当前 `A11yRuleEngine` 无预算保护） | PERF-007 |
| OCR 单次耗时（PP-OCRv6 Small ONNX / ML Kit 兜底） | 同一组 20 张真实支付截图样本（1080p 原图与裁剪后区域），预热 5 次后测 30 次，分别记录 ONNX det+rec 与 ML Kit 端到端耗时 | **待测** | PERF-009（ONNX 模型本身速度为参照基线） |
| 多通道并发时弹窗 P95 延迟 | 同时开启无障碍+通知监听，模拟一笔交易多通道同时到达及交错两笔同额交易，测弹窗延迟与弹窗次数 | **待测** | PERF-002/009/021 |

### 2.4 数据库与 IO 指标基线（全部 `待测`）

> **所有数据库压测必须在隔离测试库（`Room.inMemoryDatabaseBuilder` 或测试专属命名的数据库文件）中进行，绝对禁止对用户真实 `budget_database` 执行清表/灌数据。**

| 场景（1,000 / 10,000 / 50,000 条） | 测量内容 | 当前基线值（1k / 10k / 50k） | 关联问题 |
| --- | --- | --- | --- |
| 单条插入事务（含资产读取与余额更新、指纹写入） | 仪器测试逐条计时，取 P50/P95/P99（模拟确认保存全链） | **待测** / **待测** / **待测** | PERF-003/012 |
| 批量插入 1,000 条（单事务 vs 分批事务） | 模拟账单导入写库 | **待测** / **待测** / **待测** | PERF-016 |
| 单条更新（金额或分类修改）与删除事务 | 模拟编辑与撤销删除 | **待测** / **待测** / **待测** | PERF-012 |
| 首页 7 个月宽窗查询返回行数与耗时 | 数据均匀分布近 3 年，统计 `getTransactionsByRangeAndLedgerLive` 单次查询行数与 SQL 时间 | **待测** / **待测** / **待测**（静态：行数 ≈ 总量的 ~19%~25% 落在 7 个月，若近期数据密集则接近大半） | PERF-014 |
| 明细页关键词筛选（带/不带 `LEFT JOIN`） | `keyword="咖啡"` 查近 1 年区间，测 `getFilteredTransactionsByLedgerSync` 耗时与 EXPLAIN 计划 | **待测** / **待测** / **待测** | PERF-012/015 |
| `findPotentialDuplicatesSync` 耗时与返回行数 | `type=0, amount=20.00` 在 ±3min 窗口（另设包含历史密集同额数据的分布），记录 SQL 耗时与返回 List 大小 | **待测** / **待测** / **待测** | PERF-003/012 |
| 资金明细 `getAccountFundLogTransactionsLive` 全量查询 | 模拟资金明细页加载，统计返回行数与耗时 | **待测** / **待测** / **待测** | PERF-012/013 |
| 重复导出/导入（预演 + 正式导入）耗时与内存峰值 | 生成 1k/10k/50k 标准 Excel/CSV 账单文件导入，记录解析耗时、预演耗时、写库耗时与峰值 PSS | **待测** / **待测** / **待测** | PERF-010/016 |
| 自动资产规则恢复 N=100 / 500 / 1000 条 | 计时 `importBackupDataToDb` 规则恢复段与 SP `apply` 调用次数 | **待测**（静态 `apply` 次数 = N，优化后应为 1） | PERF-016 |

### 2.5 后台耗电与电池指标基线（全部 `待测`）

| 指标 | 测试方法（Battery Historian / `dumpsys batterystats` / Perfetto power rails） | 当前基线值 | 关联问题 |
| --- | --- | --- | --- |
| 夜间/静置 8 小时后台进程唤醒次数（`job`/`alarm`/`wake_lock`） | 开启无障碍、默认其他开关，adb 模拟灭屏并 `dumpsys deviceidle force-idle`（另设自然 Doze 对照组），8 小时后导出 `bugreport.zip` 用 Battery Historian 分析 | **待测** | PERF-017/018 |
| 后台期间 WorkManager 周期任务执行次数（特别是 1h 周期记账的空跑次数） | `adb shell dumpsys jobscheduler` 过滤包名 + 应用内测试埋点 | **待测** | PERF-018 |
| 后台期间 AlarmManager 唤醒触发次数（特别是 `RTC_WAKEUP` 计息闹钟） | `dumpsys alarm` + batterystats 中 `WakeLock` / `AlarmManager` 标签统计 | **待测** | PERF-018 |
| 支付识别模拟连续 100 笔（含非账单页干扰）的 CPU 时间与耗电量 | 支持功率轨（power rails，如 Pixel 系列）机型用 Perfetto `android.power` 采样，或 batterystats `Estimated power use (mAh)` | **待测** | PERF-001/005/007 |
| 开启无障碍日志抓取后的额外耗电与闪存写入量 | 开关开/关各跑 30 分钟相同事件流，对比 CPU time 与写入块设备字节数 | **待测** | PERF-019 |
| 开启 WebDAV 自动同步后每记一笔账的额外耗电 | 开启 WebDAV 测试服务器自动同步，模拟每小时 5 笔记账，记录 mAh 消耗 | **待测**（默认关闭） | PERF-011 |

---

## 3. 已核实的静态配置与代码参数基线（非运行时测量值）

以下参数全部直接来自当前 `fe1c3378` 源码，可作为后续优化改参后的精确对照基准：

| 参数项 | 当前值 | 源码位置 |
| --- | --- | --- |
| minSdk / targetSdk / compileSdk | 26 / 36 / 37 | `app/build.gradle.kts:39,43-44` |
| `transactions` 表索引总数 | **12 个**（8 单列 + 4 复合） | `database/Transaction.java:9-23` |
| Room 数据库版本 / 实体数 / 自定义写池大小 | v48 / 22 个实体 / `newFixedThreadPool(4)`（被 34 个文件 95 处引用） | `AppDatabase.java:14-20, 62-63` |
| SQLite PRAGMA 设置 | WAL 模式、`synchronous=NORMAL`、`cache_size=-8000`（8MB）、`temp_store=MEMORY` | `AppDatabase.java:693-699, 715` |
| 无障碍事件类型 | `typeWindowStateChanged\|typeWindowContentChanged` | `res/xml/accessibility_service_config.xml` |
| 无障碍 flags / `notificationTimeout` | `flagDefault\|flagIncludeNotImportantViews\|flagRetrieveInteractiveWindows\|flagReportViewIds` / `100ms` | 同上 |
| 无障碍扫描防抖 / 最小间隔 | 快渠道（ChannelRegistry + tongyi）：`80ms` 防抖 / `180ms` 最小间隔；其他放行包：`200ms` / `500ms` | `SelectToSpeakService.java:134-138`；`AutoTrackPackagePolicy.java:190-194` |
| `SensitivePageGuard` 预算 | 最多 2,500 节点 / 64 层 / 20,000 字符，敏感短语 32 个 | `SensitivePageGuard.java:26-44` |
| `NodeTextCollector.collectBoth` 预算 | 最多访问 1,200 节点 / 收集 400 行 / 深度 64 | `NodeTextCollector.java`（collect 常量） |
| `collectVisibleNodeTexts` 上限 | 仅 `out.size() < 200`（**无深度上限、无访问节点上限**） | `SelectToSpeakService.java:359-375` |
| `flattenNodesBounded` 上限 | 30 深 / 600 节点 | `SelectToSpeakService.java:3722-3743` |
| `A11yRuleEngine` 快照预算 | 180 个有效文本节点 / 32 深（`traverse` 计数上限 180） | `A11yRuleEngine.kt:59-79` |
| `AutoAccountingEngine` 线程池 | 固定 **2** 线程 + 无界 `LinkedBlockingQueue` | `AutoAccountingEngine.java:57-63` |
| `UNIFIED_PARSE_EXECUTOR` | 单线程池；在途时跳过的请求只记布尔标志 `unifiedParseSkippedWhileInFlight` | `SelectToSpeakService.java:93-98, 1395-1449` |
| ML Kit 兜底 `Tasks.await` 超时 | **10 秒** | `OfflineScreenshotRecognizer`（`ScreenshotOcrHelper` 调用链） |
| `ScreenOcrFallback` 节流/冷却/退避 | 600ms 最小间隔 / 8s 同页冷却 / 30s 失败退避（含持久化退避） | `ScreenOcrFallback.java` |
| 跨来源弹窗抑制（PERF-002） | 键 = `amountCents\|type`；窗口 = **120,000ms（120s）**；Map 上限 32；入队即记录 | `SelectToSpeakService.java:1154-1158, 1173-1177` |
| 同页弹窗签名窗口（PERF-021） | **10 分钟**；仅保存单个最近签名（内存+SP） | `SelectToSpeakService.java:1158-1236` |
| Engine 请求去重（PERF-002） | `sourceKind + "|" + raw.hashCode()`（或图片 hash）；窗口 **30 秒**；出队后才判重 | `AutoAccountingEngine.java:1157-1179` |
| 通知本地去重（PERF-002） | `pkg\|title\|body`；窗口 **60 秒** | `PaymentNotificationListenerService.java:43, 131-133` |
| 模糊合并 `TransactionDedupEngine` | `dedup_protection_enabled` 默认 **true**；自动窗口 `dedup_auto_window_minutes` 默认 **3 分钟**（±3min = 6min 跨度） | `TransactionDedupEngine.kt:52-73` |
| 确认内存队列上限 | `DEFAULT_MAX_ITEMS = 100` | `AutoTrackConfirmQueue.java:15` |
| 恢复加密快照写盘方式 | Keystore AES-GCM + SharedPreferences `commit()`（同步 fsync） | `AutoTrackConfirmRecoveryStore.java:415-425` |
| `AutoAssetManager.matchAsset` 开关默认值与 latch 超时 | `key_enable_auto_asset` 默认 **false**；开启后 latch 最长等待 **500ms**，每次查 type 0 和 type 1 两次 SQL | `AutoAssetManager.java:55, 93, 116-120, 155` |
| `AutoTrackLogManager` 上限与写盘防抖 | `MAX_LOGS = 2500` 条；`scheduleSave` 1.5s 防抖；全量 JSONL 重写 | `AutoTrackLogManager.java:146, 597-637` |
| 桌面小组件数量与刷新覆盖 | 共 **18** 个（6 经典 + 12 Miuix）；`updateAllWidgets` 只刷 **6** 个经典组件 | `AndroidManifest.xml`；`WidgetUtils.java:23-47` |
| `widget_info` 周期设置 | 16 个 `1800000`ms、1 个 `3600000`ms、1 个 `0` | `res/xml/*widget_info.xml` |
| 周期 WorkManager | 无障碍守护 15min；周期记账 **1h**（注释写每天）；资产提醒 1d；全部 `ExistingPeriodicWorkPolicy.UPDATE` | `MyApplication.java:162, 213, 230` |
| 计息闹钟 | `RTC_WAKEUP` 次日 01:00、`INTERVAL_DAY`，开关默认 true，每次冷启动重设 | `DailyInterestService.java:235-240`；`MyApplication.java:176-189` |
| MCP 本地服务 | 默认关闭；`127.0.0.1`；`SoTimeout=1000ms`；线程池 2~12 / 队列 32 / `AbortPolicy` | `McpLocalServer.java:85, 144-164` |
| 裸 `new Thread` 使用点 | **53 处 / 24 个文件** | 全仓 Grep 计数 |
| `baseline-prof.txt` 规模 | **59 行**手写规则 | `app/src/main/baseline-prof.txt` |

---

## 4. SQL 查询计划基线（`EXPLAIN QUERY PLAN` 当前全部 `待测`）

> 静态推导出的“可能无法走某索引”只是假设，必须按下方格式在隔离数据库（填充 50,000 条账单并执行 `ANALYZE` 与不执行 `ANALYZE` 两组）运行 `EXPLAIN QUERY PLAN` 后填入真实计划树，**严禁把推导当实测写入**。

| 查询名称（DAO 方法） | SQL 摘要 | 当前 EXPLAIN 输出（实测填入） | 期望确认点 |
| --- | --- | --- | --- |
| `findPotentialDuplicatesSync` | `WHERE type=? AND ABS(amount-?)<0.01 AND date>=? AND date<=? ORDER BY date DESC` | **待测** | 观察 `SEARCH` 还是 `SCAN`，用了哪个索引，是否出现 `USE TEMP B-TREE FOR ORDER BY` |
| `getFilteredTransactionsByLedger`（无关键词仅日期+账本） | 多列 `:param IS NULL OR ...` + `LEFT JOIN asset_accounts` | **待测** | 观察日期/账本索引是否生效，以及 `asset_accounts` 是否发生 `SCAN`/PK 查找 |
| `getFilteredTransactionsByLedger`（带 `keyword`） | 多列 `LIKE '%kw%'` + `LEFT JOIN` | **待测** | 验证是否全区间扫描逐行 LIKE，行数×耗时曲线 |
| `getTransactionsByLedgerLive`（首页/全账本） | `WHERE ledgerId... ORDER BY date DESC` | **待测** | 是否走 `(ledgerId, date)` 或临时排序树 |
| `getAccountFundLogTransactionsLive` | `assetId=? OR type=2 OR (type IN (0,1) AND note=?)` | **待测** | 是否 `MULTI-INDEX OR` 或全表 `SCAN`、临时 B-TREE 排序 |
| `getPendingActivationTransactionsSync` | `WHERE isSettled=0 AND scheduledExecuteTime<=?` | **待测** | 走 `isSettled` 还是 `scheduledExecuteTime` 索引，扫描行数占比 |
| `getMonthsWithDataSync` | `strftime('%Y-%m', date/1000, ...)` | **待测** | 验证是否 `SCAN transactions` 全表函数计算 |
| `AutoTrackFingerprintDao` 指纹查重 | 按 `requestKey` / 精确键查询 | **待测** | 确认走主键/唯一索引 `SEARCH` |

---

## 5. 历史日志与现有测试证据旁证（非本次运行、非性能基线）

以下事实来自对仓库根目录**既有文件**的只读查看，**不能代表当前 HEAD `fe1c3378` 的测试状态或性能表现**：

| 证据文件 | 文件修改时间 | 文件尾部/内容可见事实 | 局限说明 |
| --- | --- | --- | --- |
| `test-all.log` | 2026-12-20 03:44 | 执行了 `:app:testDebugUnitTest` 等任务，`BUILD SUCCESSFUL in 11s` | 早于当前 HEAD 6 天，只是构建任务耗时（且含缓存命中），非运行时性能指标 |
| `test-all-fix.log` | 2026-12-23 00:47 | 执行了 `:app:testDebugUnitTest`，`BUILD SUCCESSFUL in 8s` | 早于当前 HEAD 3 天，非当前代码验证结果 |
| `build-release-20261223-fix.log` | 2026-12-23 10:22 | `:app:assembleRelease` `BUILD SUCCESSFUL in 2m 41s`；出现多条 `WARNING: R8: An error occurred when parsing kotlin metadata` | 只是历史打包耗时与 R8 元数据解析警告，不能推断当前 HEAD 打包时长或运行性能 |
| `app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml` | 2026-12-26 12:31 | 合并后包含 AndroidX Startup 4 个 Initializer（WorkManager / EmojiCompat / ProcessLifecycle / ProfileInstaller） | 构建时间早于当前 HEAD（15:30）约 3 小时，仅用于确认 AndroidX Startup 默认合并机制，正式基线应以重新构建的 Release 包为准 |

当前 HEAD 的单元测试通过率：**未在本次运行，待授权后本地实测**。
当前 HEAD 的仪器测试（`androidTest`）通过率：**未运行**（且现有 4 个迁移测试从未在 CI 中执行过）。

---

## 6. 优化前后基线回填模板（供第二阶段以后实测使用）

每一轮优化在出具报告时，必须复制并填写下表，附上原始 trace 文件名与测试次数，**没有数据的列一律保留 `待测`**：

| 指标（测试场景 + 规模） | 基线 commit `fe1c3378`（P50 / P95 / P99） | 优化后 commit（P50 / P95 / P99） | 变化率 | 测试次数/方差 | 证据文件（trace/报告路径） | 结论（有效/无效/回退） |
| --- | --- | --- | --- | --- | --- | --- |
| 冷启动 TTID (Cold, Release) | 待测 | 待测 | — | — | — | — |
| 首页切明细/统计 Tab 帧耗时 P95 | 待测 | 待测 | — | — | — | — |
| 5 万条账单列表滑动 jank 率 | 待测 | 待测 | — | — | — | — |
| 确认弹窗端到端延迟 P50 / P95 | 待测 | 待测 | — | — | — | — |
| 保存按钮点击主线程最长消息 | 待测 | 待测 | — | — | — | — |
| `scanRunnable` 主线程耗时 P95 | 待测 | 待测 | — | — | — | — |
| 单次扫描 Binder IPC 调用次数 | 待测 | 待测 | — | — | — | — |
| `ParsedBill.Parser.parse` 纯 JVM 均值 | 待测 | 待测 | — | — | — | — |
| 自定义规则 200 条匹配耗时均值 | 待测 | 待测 | — | — | — | — |
| 5 万次扫描后 Native Heap 增量 | 待测 | 待测 | — | — | — | — |
| 50k 账单单条插入事务 P95 | 待测 | 待测 | — | — | — | — |
| 50k 账单明细关键词查询 P95 | 待测 | 待测 | — | — | — | — |
| WebDAV 50k 上传峰值 PSS（开启场景） | 待测 | 待测 | — | — | — | — |
| 后台静置 8h Job/Alarm 唤醒次数 | 待测 | 待测 | — | — | — | — |
| **业务准确率护栏** | **基线值** | **优化后必须 = 基线（或更高）** | — | — | — | — |
| 微信/支付宝/拼多多/云闪付/银行回放字段准确率（商户/金额/时间/优惠/支付） | 待测（需先跑一遍基线回放统计准确率作为基准！） | **不得低于基线** | — | — | — | — |
| 连续两笔同额真实交易弹窗覆盖率（目标：100% 弹窗） | 待测（静态已知 PERF-002/003 存在漏弹风险） | **必须 100% 弹窗** | — | — | — | — |
| 跨通道同一笔交易最终落库条数（目标：用户确认一次只落 1 条） | 待测 | **必须 = 1 条** | — | — | — | — |
| 敏感页（密码/验证码）拦截率（目标：100% 中止且无日志） | 待测 | **必须 100%** | — | — | — | — |
