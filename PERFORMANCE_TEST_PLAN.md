# Booka 性能测试和实测方案（PERFORMANCE_TEST_PLAN）

> **本文件仅为测试方案设计与代码骨架示例**。在第一阶段审计中：
> - **未创建任何测试文件、未修改 `build.gradle.kts` / `settings.gradle.kts` / CI YAML**；
> - **未运行任何 Gradle 命令、单元测试、仪器测试或 benchmark**；
> - **未连接 Android 设备执行 adb / dumpsys / Perfetto**；
> - 文中所有代码块均为后续获得用户授权后新增测试文件的参考模板，**本次不存在任何测试运行结果或性能数据**。

---

## 1. 安全红线与执行约束（所有测试执行前必须遵守）

1. **严禁触发或重跑指定历史 GitHub Actions Job**：
   - 禁止运行/重跑 `https://github.com/mikabuka114514/Booka/actions/runs/51270547072/job/158374176797`；
   - 禁止通过 `workflow_dispatch`、API、网页按钮、修改触发器等方式触发 `.github/workflows/autotrack-v2-tests.yml`（`AutoTrack V2.0 Unit Tests` 工作流）或执行其中对应的 `unit-tests` Job。
2. **禁止修改现有 CI 工作流**：不得改动 `.github/workflows/android-ci.yml`（实际是 Release 签名发布并推送 Release/提交回仓库的工作流）、`autotrack-v2-tests.yml`、`pages.yml`；不得向 CI 添加性能测试 Job 或自动 benchmark 门禁。
3. **本地执行也必须先获用户明确授权**：按用户偏好和项目 `AGENTS.md` 纪律，未明确要求“运行测试/构建”时不得主动执行 Gradle 测试或构建。需要执行本地单测时：
   - 使用本机工具链脚本 `D:\Tally\build.cmd`（内部已设置 `JAVA_HOME=D:\AndroidToolchain\jdk21` 与 `ANDROID_HOME=D:\Android\sdk`，避免默认 PATH JDK 非 21 报“无效的源发行版：21”）；
   - 用 `--tests "<全限定类名>"` 精确指定本次新增/目标测试类，例如：
     `.\build.cmd :app:testDebugUnitTest --tests "com.example.budgetapp.dedup.ConfirmDedupPolicyTest"`
   - **禁止**为了“顺便跑全量”去执行整个 `:app:testDebugUnitTest` 或直接跑与历史 `unit-tests` 等价的完整任务流，除非用户明确授权完整本地测试且清楚它不在 CI 环境触发。
4. **真机数据与隐私保护**：
   - 默认遵循用户偏好：**不主动安装 APK 到真机、不主动用 adb 安装或做真机验证**；只有用户明确要求安装/真机测试时才执行。
   - 任何涉及写数据库的测试（导入压测、50k 账单压测、事务合并测试、WebDAV 测试、迁移测试）**必须使用隔离测试环境**：仪器测试使用 `Room.inMemoryDatabaseBuilder` 或独立的测试数据库文件名，或使用 `androidx.test.core.app.ApplicationProvider` 启动的**测试专用 Application Context 沙箱**；**绝对禁止在用户日常使用的 `budget_database` 上执行 `clearAllTables`、灌入模拟账单或覆盖恢复**。如需在真机测试安装包中预置 5 万条账单，必须使用独立的测试 applicationId 后缀（例如新增仅在 debug/benchmark 构建变体生效的 `applicationIdSuffix` 方案——修改构建变体配置需用户批准，未批准前用隔离内存库/测试数据库方案）。
   - 性能基准测试**绝不使用真实支付账单个人信息**：使用程序合成的模拟商户、金额、时间文本或用户明确授权导出的脱敏回放文本（落盘前走 `LogRedactor` 脱敏）。
   - 测试敏感页保护逻辑时**使用自建的测试 Activity / Mock 节点**模拟密码输入框，绝不在用户真实银行/支付密码输入过程中做抓屏或节点抓取测试（防止干扰用户账户安全或触发风控）。

---

## 2. 为什么当前测试体系不足以证明性能与稳定性（现状回顾）

- 现有约 **940 个 `@Test`（128 个 JVM 测试文件）**主要覆盖纯规则解析、分类黄金集、金额/状态/时间解析、预算/资产纯函数，**没有任何**针对以下内容的自动化测试：
  - 确认弹窗队列去重状态机（`PERF-002`、`PERF-021`）；
  - 保存事务内模糊合并与资产联动（`PERF-003`）；
  - 无障碍节点遍历深度与 `recycle` 配对（`PERF-004`）；
  - SQL 查询计划与 1k/10k/50k 数据量下的查询/写入耗时（`PERF-012`）；
  - 冷/热启动、Tab 切换、列表滚动帧率、确认弹窗端到端延迟。
- `androidTest` 只有 5 个文件（1 个占位 + 4 个 v44→v48 迁移测试），且 **CI 从不执行 `connectedAndroidTest`**。
- 项目**没有**引入 `androidx.benchmark`（Macrobenchmark / Microbenchmark）或 Robolectric。
- 因此本测试方案分三层推进，避免一开始就大改构建文件：
  - **第一层（零新增依赖、零构建配置改动）**：纯 JVM JUnit4 测试（可测无 Context 的纯函数规则、键生成策略 `ConfirmDedupPolicy`、正则等价与微基准计时）。
  - **第二层（利用现有 `androidx.room:room-testing` + JUnit/Espresso 依赖）**：在 `app/src/androidTest` 新增隔离 Room 压测、EXPLAIN 计划导出、节点回收配对与事务隔离测试（不新增依赖，只需用户授权在测试设备上运行指定的测试类）。
  - **第三层（需用户授权新增测试专用 Gradle 配置）**：新增独立 `:benchmark` 模块做 Macrobenchmark 与 Baseline Profile 采集。若用户不愿改动根 Gradle 文件，也提供**方案 B：纯 Perfetto 命令行 + adb 脚本手动采集**（零项目配置改动）作为替代。

---

## 3. 工具链选型与各自适用边界

| 工具 | 测什么 | 在本项目中的具体用法 | 注意事项与误区避免 |
| --- | --- | --- | --- |
| **Android Studio Profiler（CPU / Memory / Threads / Energy）** | 方法级 CPU 耗时（Java/Kotlin 调用栈采样或方法跟踪）、GC 与分配热点、堆 Retained Size、线程池阻塞与锁等待 | ①CPU Profiler 录制“无障碍扫描 + 弹窗弹出”时段，看 `scanRunnable`、`SensitivePageGuard`、`Pattern.compile`、`JSONArray.<init>`、`Keystore` IPC 占比；②Memory Profiler 观察 `AccessibilityNodeInfo`、`Transaction`、`byte[]`（图片）分配与 Heap Dump 引用链 | **Profiler 本身有观察者开销**：方法跟踪（Method Trace）会放大函数调用耗时，不要拿开 Method Trace 的时间当线上基准；用于找热点占比，正式延迟数字用 Perfetto/Macrobenchmark。测内存泄漏用 Heap Dump + LeakCanary（可临时调试包引入，不进 Release） |
| **Perfetto（系统 Trace）** | 主线程/RenderThread/工作线程调度、Binder IPC 耗时、帧时间线与 jank 归因、锁竞争（monitor contention）、`androidx.tracing` 自定义 Trace Section | 命令行采集：`adb shell perfetto -o /data/misc/perfetto-traces/booka_scan.perfetto-trace -t 20s sched freq idle am wm view binder_driver hal gpu res irq workq input`（或用 `record_android_trace` 脚本与 `adb shell perfetto --txt -c config.pbtxt` 开启 `atrace` 类别与 Java `debug.trackers`） | 给关键路径加 `android.os.Trace.beginSection(...)` / `Trace.endSection()`（或 `androidx.tracing.Trace`）埋点（作为正式诊断埋点保留少量低开销点），在 Perfetto UI SQL 查询精确统计每次 `scanRunnable` 耗时与 Binder 调用次数 |
| **Jetpack Macrobenchmark** | 冷/热启动 TTID/TTFD、页面切换与列表滚动的帧耗时分布（P50/P90/P95/P99 jank ms）、编译模式（Baseline Profile）效果 | 新增独立 `:benchmark` 测试模块（`com.android.test` 插件），依赖 `:app`（或测试目标 apk），写 `StartupBenchmark`、`ScrollAndTabBenchmark`、`BaselineProfileGenerator` | **必须在真机、Release/非 debuggable 包上测**（Debug 包 JIT 与调试开销极大，数字不可信）；每次测量 ≥15~20 次迭代，关闭手机省电模式、保持恒温；无设备时无法执行，指标一律标待测 |
| **Android Benchmark（Microbenchmark，`androidx.benchmark`）/ 纯 JVM 微基准** | `ParsedBill.Parser.parse`、`AmountRules`、正则预编译前后、`DecisionEngine` 纯逻辑、`AssetAccountRules` 内存匹配单次耗时 | 方案 A（零配置改动）：在现有 `app/src/test` 写 JUnit 类，用 `System.nanoTime()` 配合“预热 2,000 次 + 正式测量 10 轮×5,000 次取中位数”的手动微基准（仅作局部参考对比）；方案 B（推荐用于精确局部基准）：在 `:benchmark` 模块中用 `androidx.benchmark:benchmark-junit4` 跑 `BenchmarkRule`（自动处理 JIT 预热、死代码消除 Blackhole 与统计置信区间） | 纯 JVM 微基准**不能直接测**依赖 Android `Context`/`SharedPreferences`/Room 的方法（没有 Robolectric，`unitTests.returnDefaultValues` 在 build.gradle.kts 中未开启，直接调会抛 “Method ... not mocked”）。这类方法放 `androidTest` 仪器环境测或用纯逻辑提取后的重载在 JVM 测。手动 JVM 计时结果只能内部对比、不能当跨机器绝对标准 |
| **Battery Historian** | 后台 Job 调度、Alarm 唤醒、WakeLock 持有、Doze 进出、耗电归因（哪类任务唤醒最多） | 测试前后执行 `adb shell dumpsys batterystats --reset` → 灭屏静置 8 小时（分“自然放置”与 `adb shell dumpsys deviceidle force-idle` 两组）→ `adb bugreport > bugreport.zip` → 导入本地 Battery Historian 网页工具分析 | 不要仅靠“看掉电百分比”（电池百分比四舍五入与电压曲线非线性误差大），看 `Estimated power use`、唤醒源计数、WakeLock 时长与 Job 执行次数；Doze 会合并任务，需记录是否 force-idle |
| **`dumpsys meminfo`** | Java Heap、Native Heap、Graphics、Code、mmap 与 Total PSS / RSS 随时间的增长曲线 | 固定场景前后与长时间浸泡测试每小时执行：`adb shell dumpsys meminfo io.github.poorka.booka -d`（或加 `--checkin` 输出 CSV 便于画趋势图） | 单次 PSS 会受系统共享库页缓存波动影响，**看 1~24 小时趋势的斜率**（单调持续上涨不回落才是真泄漏/资源积累），并结合 Heap Dump 验证具体对象类型 |
| **`dumpsys batterystats`** | 进程电量估算、CPU 时间（user/sys）、网络收发字节、Job/Alarm/Sensor/WakeLock 统计 | 每次后台场景结束执行 `adb shell dumpsys batterystats io.github.poorka.booka` 导出原文存档 | 对比两次跑分前都要 `--reset` 且尽量重置手机或等系统基准稳定 |
| **SQLite `EXPLAIN QUERY PLAN`** | 验证 SQL 走的是索引 `SEARCH` 还是全表 `SCAN`、是否使用临时 B-tree 排序、是否走了多索引 OR | 仪器测试中拿到测试 Room DB：`db.query("EXPLAIN QUERY PLAN " + sql, args)` 遍历 Cursor 输出 `id, parent, notused, detail` 四列写入测试日志/断言；另用 `adb pull`（仅测试沙箱库）把 DB 拉到电脑用 DB Browser for SQLite 或 `sqlite3` 配合 `.eqp full` 分析 | **`EXPLAIN` 计划强烈依赖表内数据分布与 `sqlite_stat1`（是否跑过 `ANALYZE`）**：测试数据必须模拟真实分布（金额分布、时间分布、`type` 比例、`isSettled` 99% 为 1），不能全填相同 `type`/`isSettled` 或全填同金额；分别在跑过 `ANALYZE` 与全新插入未 `ANALYZE` 状态记录计划 |

---

## 4. 十一类核心性能测试场景设计（完整对应任务要求）

> 下表给出每个场景的目标、数据准备、执行步骤、测量指标与采样次数。**当前所有预期基线数值均未实测，目标门槛仅作为后续优化验收的建议参考，不是已测结果。**

| 场景编号 | 场景名称 | 数据与状态准备 | 执行与采样方法 | 核心测量指标与工具 | 关联问题 |
| --- | --- | --- | --- | --- | --- |
| S01 | **冷启动**（首次启动/杀进程后启动耗时） | Release 包，分别测：①无规则覆盖包默认状态；②有规则覆盖包状态（验证 PERF-022）；预置 1 万条账单与 5 万条账单两组 | Macrobenchmark `StartupMode.COLD`（每轮强制 `deviceShell` kill 进程并清理编译状态按测试需要设 `CompilationMode`）迭代 **20 次**；同步用 Perfetto 抓 `am wm` trace 3 次检查主线程 IO | `timeToInitialDisplayMs`、`timeToFullDisplayMs`（P50/P95/P99）、Application.onCreate 耗时、Startup Initializer 耗时；Macrobenchmark + Perfetto | PERF-022 |
| S02 | **热启动**（后台切回/锁屏解锁恢复） | 应用在后台驻留（不杀进程），预置 1 万条账单，分别测：①最近任务切回；②锁屏 5 分钟后解锁回主界面；③有 pending 确认草稿恢复快照时恢复 | Macrobenchmark `StartupMode.WARM` 迭代 **15 次** + `dumpsys meminfo` 前后采样 | 恢复至首帧交互耗时 P50/P95、恢复过程中 `restoreConfirmationRecovery` 是否出现在主线程 trace | PERF-008/022 |
| S03 | **页面切换**（主界面 Tab、明细↔统计、设置子页往返） | 预置 1k 与 10k 账单，登录状态/账本已初始化 | Macrobenchmark `FrameTimingMetric`：脚本循环执行首页→明细→统计→资产→首页切换，每个循环间隔 1s，跑 **10 轮 × 10 次**；Perfetto 抓主线程 `Choreographer#doFrame` | 切 Tab 首帧耗时、切换窗口内帧耗时 P50/P90/P95/P99、jank 帧占比（超过屏幕刷新周期帧数占比）、UI 重组次数（Layout Inspector / Compose Tracing） | PERF-013/014/015/022 |
| S04 | **账单列表**（大量账单滑动流畅度，含单日超高密度场景） | 构造两份数据：①均匀分布 10,000 / 50,000 条；②极端分布：单日 500 笔账单 + 连续 60 天每天 100 笔（专门压测明细“天卡片 Column 非逐项虚拟化”） | Macrobenchmark 脚本对明细列表执行快速 `fling`（每次跨 10~20 行）与慢速 `swipe` 各 **15 轮**；开关关键词筛选 `keyword`（带 LIKE）同时测搜索后列表 | 帧耗时 P50/P90/P95/P99、jank 率、SlowUI Thread / SlowRenderThread 占比；对比“扁平逐行 item”改造前后单日高密度卡顿差异 | PERF-012/014/015 |
| S05 | **大量账单**（1,000 / 10,000 / 50,000 条数据库压力测试） | 隔离测试 Room DB 分别灌入 1k / 10k / 50k 条账单（生成规则见第 5 节），灌完执行 `VACUUM`/检查点（测冷页缓存）与正常 WARM（热缓存）两组 | 仪器测试类 `TransactionScaleBenchmarkTest`（详见第 5 节代码骨架）对插入、查询、更新、删除、分类筛选、统计聚合逐项跑 50~200 次循环计时（SQLite 操作在后台执行器执行），并导出全部 EXPLAIN 计划 | 各 SQL P50/P95/P99 延迟、写事务耗时与 WAL 增长大小、列表 LiveData 首次发射耗时、N+1 查询次数；`SystemClock.elapsedRealtimeNanos()` 计时 | PERF-003/012/013/014/015/016 |
| S06 | **高频无障碍事件**（CPU、内存、节点回收与稳定性） | **严禁用真实支付密码页测试**。使用自建测试 App（或测试专用模拟窗口流）模拟：①微信/支付宝详情页固定节点树快照回放驱动；②每秒 50 次 `TYPE_WINDOW_CONTENT_CHANGED`（含 50% 文本微变模拟倒计时/列表滚动）持续 5 分钟；③深层 200 层无文本容器节点树 | 在隔离测试环境中通过无障碍测试 Service 或回放器触发 `scanRunnable`（或直接调用抽取出的扫描入口方法）；跑 **3 轮 × 5 分钟**，另做 24 小时低频长稳测试（每 2 秒 1 个事件） | `scanRunnable` 主线程单次耗时 P50/P95/P99（Perfetto 自定义 Trace Section）、每秒 Binder IPC 次数、CPU 时间占比（Profiler）、Java/Native Heap 增长斜率（`dumpsys meminfo` 每分钟采一次）、`AccessibilityNodeInfo` Heap Dump 实例数、崩溃/ANR 次数 | PERF-001/004/005/019 |
| S07 | **规则匹配**（通用 Parser、自定义规则引擎与分类规则耗时） | 语料库：①50 条标准微信/支付宝/拼多多/云闪付/银行详情页文本；②20 条非账单噪声长文本（3000~8000 字符）；③自定义规则规模梯度 10 / 50 / 200 / 500 条；④用户分类规则 50 / 200 / 500 条；⑤故意构造含嵌套量词的恶意正则验证预算保护 | 纯 JVM JUnit 微基准测无 Context 重载（`ParsedBill.Parser.parse(channel, text, now)` 等）：预热 2,000 次，正式测 **10 轮 × 5,000 次**取中位数与 P95；含 Context/规则 SP 的测试放 `androidTest` 隔离环境测 | 单次解析平均/P50/P95/P99 耗时、解析吞吐量（ops/s）、非账单页每分钟 `parse` 调用次数、恶意正则在预算上限内返回（如 < 50ms，不超时） | PERF-005/007/010 |
| S08 | **OCR**（本地 PP-OCR ONNX 主引擎与 ML Kit 兜底耗时与资源） | 20 张合成/脱敏支付截图（1080×2400，含小字体金额、立减优惠标签、长商户名），分别测试：①组件包已装 → PP-OCRv6 Small ONNX 正常路径；②禁用 ONNX/模拟缺包 → ML Kit 兜底路径；③模型冷启动首次加载耗时单独记一组 | 在授权真机上用仪器测试直接调用 `OfflineScreenshotRecognizer.extractTextBlocking` / `OnnxOcrEngine`：预热 5 张图后，对 20 张图每张重复 **10 次**（共 200 次/引擎），记录每张耗时并最后测识别字段准确率 | 单次识别总耗时与分阶段（预处理/推理/后处理）耗时 P50/P95、首次冷加载耗时、峰值 Native Heap 与 PSS（OCR 是大内存分配户）、识别文本对商户/金额/优惠召回率（**优化队列/超时时绝不允许识别率下降**） | PERF-009（验证慢 OCR 不再拖死实时队列） |
| S09 | **长时间运行**（内存增长与资源耗尽趋势） | 保持无障碍服务开启，默认后台配置，在一台 Android 10/11 设备与一台 Android 14 设备上分别跑 **24 小时** | 用受控模拟器脚本（UiAutomator 自动化操作自建测试 App 与 Booka 前台，不自动付款）每 15 秒产生一次模拟窗口变化，每小时自动执行一次 `dumpsys meminfo` 存档；第 0/6/12/24 小时各做一次 Heap Dump 并用 Profiler 查看 Retained Size | Java Heap / Native Heap / Graphics / Total PSS 24 小时曲线（计算每小时净增长 MB）、GC 次数趋势、`AccessibilityNodeInfo` 保留实例数趋势、无障碍服务在第 24 小时是否还能正常弹出确认窗（功能存活率） | PERF-004/013/017 |
| S10 | **后台运行**（CPU 唤醒与耗电） | 预置：①无周期规则、无计息资产用户；②有周期规则、有存款计息用户；③额外开启 WebDAV 自动同步（连接测试用局域网 WebDAV）与截图气泡开关各做独立对照组 | 手机充电至 60% 后拔线、灭屏，连跑 **8 小时**（夜间时段最接近 Doze）：`batterystats --reset` 开始，结束后 `bugreport` 导出 + `dumpsys jobscheduler`/`dumpsys alarm` 快照；用 Battery Historian 分析 | 8 小时内 Booka 触发的 Job 次数、`RecurringTransactionWorker` 运行次数、Alarm 唤醒次数、WakeLock 总持有时长（秒）、进程 CPU user+sys 总时间（ms）、预计 mAh 消耗；对比 Worker `UPDATE` 改 `KEEP` 后的改善 | PERF-011/017/018/024 |
| S11 | **多笔交易**（重复处理、跨通道去重准确性及弹窗延迟） | 设计严格的**真假混合测试序列**（这是业务保护的核心测试！）：序列 A：5 笔同额 20 元但不同商户/不同订单号间隔 15 秒的真实交易；序列 B：同一笔带单号交易 1 秒内同时从无障碍与通知两路到达（共 10 次重复回调）；序列 C：同店同额无单号，第 1 笔弹窗被用户取消后 8 秒来第 2 笔；序列 D：收银页每秒倒计时变化连续触发 60 次扫描 | 仪器/回放环境自动驱动上述事件流，记录每次识别从“最后一笔有效事件产生时间”到“确认 Activity 首帧显示时间”的时间戳差；对每序列跑 **20 轮**，统计产出确认项数量与最终模拟用户确认后数据库写入行数 | ①漏弹率（真实新交易未弹窗比例 → **目标必须 0%**）；②重复弹窗/重复落库率（跨通道同一笔落库 >1 次比例 → **目标必须 0%**）；③弹窗端到端延迟 P50/P95/P99（验证去掉 OCR 队头阻塞与 latch 后的改善）；④队列中重复副本最大数量（目标 ≤1） | PERF-002/003/009/021 |

---

## 5. 1,000 / 10,000 / 50,000 条账单压力测试详细设计（`PERF-012` 等）

### 5.1 合成数据生成规范（贴近真实分布，不制造假分布）

为了让 `EXPLAIN QUERY PLAN` 和索引选择性测试结果真实有效，合成数据必须满足：

- **时间分布**：近 24 个月，按指数/正态混合分布——近期 3 个月占 45%，4~12 个月占 40%，13~24 个月占 15%；同一小时内存在密集交易时段（模拟一天早中晚高峰）。
- **类型分布**：`type=0`（支出）约 78%，`type=1`（收入）约 17%，`type=2`（转账）约 5%。
- **`isSettled` 分布**：99.2% 为 1（已结算），0.8% 为 0（未结算周期预生成账单，`scheduledExecuteTime` 部分在未来部分在过去），**故意还原“isSettled 低选择度”的真实特征**。
- **金额分布**：0.5~200 元日常小额为主（60%，且**刻意让 10.00、15.00、20.00、25.00、30.00 这几个常见金额各出现数千次**，专门压测 `ABS(amount-20)<0.01` 与 ±3min 查询），200~2000 元占 30%，>2000 元占 10%。
- **字段内容**：商户与备注从 200 个常见商户池（餐饮、超市、交通、网购、加油、房租等）抽样，分类分布在现有 15~25 个常用分类，资产分布在 10 个资产账户（不同 `assetId`），账本分布在 2~3 个账本（其中一个设 `includeInTotal=0` 以验证保活/首页过滤口径一致性）。

### 5.2 测试指标矩阵（按 1k / 10k / 50k 三档记录）

| 操作 | 具体 DAO / 业务方法 | 测量指标 | 索引验证点（EXPLAIN） |
| --- | --- | --- | --- |
| 查询：单页最近账单 | 明细页无关键词按日期+账本查询（对比带 `LEFT JOIN` 版与不带 JOIN 版） | P50/P95/P99 查询耗时（ms）、返回行数、首行到末行 Cursor 遍历与对象构造耗时 | 是否走 `(ledgerId, date)` 或 `(isSettled, date)`，有无临时 B-tree 排序 |
| 查询：关键词搜索 | `keyword = "咖啡"`（或 5% 随机抽样命中的商户词）在月度/年度区间查询 | SQL 耗时 + 结果集大小 | 日期范围先收敛还是全表 LIKE 扫描；有无 JOIN 探测行数 |
| 查询：首页宽窗 LiveData | `getTransactionsByRangeAndLedgerLive`（当前 ±3 个月宽窗） | 首次查询耗时、返回行数、一次无关历史账单更新后 LiveData 重查次数与耗时 | 范围索引命中情况；验证“任意表变更触发重查”的次数（用查询拦截器计数） |
| 查询：资金明细 | `getAccountFundLogTransactionsLive` 对应 SQL（`assetId OR type=2 OR note=`） | SQL 耗时、返回总行数（预期大量无关 `type=2` 行） | 是否 `MULTI-INDEX OR` / `SCAN transactions` / `USE TEMP B-TREE FOR ORDER BY` |
| 查询：月度/年度统计聚合 | 首页/统计页 range SQL + `getTotalAmountByTypeSync` 及统计页环比两次查询 | SQL 耗时 + `StatsAggregator.aggregate` 在 Default 线程耗时 | 复合索引 `(isSettled, type, date)` 是否覆盖（避免回表更好，视 SELECT 列而定） |
| 写入：单条插入+资产+指纹事务 | 模拟 `persistTransactionSyncInternal` 去掉去重干扰后的真实写事务 | P50/P95/P99 事务提交耗时（含 fsync/WAL 写入） | 写事务期间是否执行了 `findPotentialDuplicatesSync`（目标：不执行） |
| 写入：批量 1,000 条导入事务 | 单个事务批量 insert vs 每 500 条分块事务（模拟正式导入批次） | 总吞吐（条/秒）、总耗时、回滚安全（中途抛异常注入验证全部回滚不脏写） | 批量写放大对比（精简冗余索引前后对比同一数据集） |
| 更新：单条改分类/金额 + 资产同步 | `update` 账单与资产余额同事务 | P50/P95/P99 耗时 | 更新非索引列 vs 更新索引列（`category`、`type`、`date`）的索引维护成本对比 |
| 删除：单笔删除回滚资产与批量删除 500 条 | 事务内删除并回退余额（走 `BulkTransactionManager` 相关隔离路径） | 删除耗时、撤销恢复耗时 | 关联表级联/手动清理 SQL 的索引命中 |
| 导入预演与正式导入 | 生成 1k / 10k / 50k 行 CSV 或 `.xlsx` 字节流导入 | 解析阶段耗时、去重 `Index` 构建耗时与内存占用、预演总耗时、确认写库总耗时、预演到导入堆峰值 PSS | 验证 `addRulesBatch` 后规则恢复 SP `apply` 次数为 1 而非 N |

### 5.3 `EXPLAIN QUERY PLAN` 采集代码骨架（示例，本阶段未创建）

放入 `app/src/androidTest/java/com/example/budgetapp/perf/SqlExplainBaselineTest.java`（使用 `Room.inMemoryDatabaseBuilder` 创建独立库）：

```java
@RunWith(AndroidJUnit4.class)
public class SqlExplainBaselineTest {
    private AppDatabase db;

    @Before
    public void setUp() {
        Context ctx = ApplicationProvider.getApplicationContext();
        // 关键安全红线：仅使用隔离内存数据库，绝不触碰 getDatabase(ctx) 的真实用户库！
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase.class).build();
        // 1. 在这里用预生成的 1k/10k/50k Transaction 列表分批 insert（后台线程）
        // 2. 分别记录“未 ANALYZE”与执行 db.query("ANALYZE", null) 后的两组查询计划
    }

    @Test
    public void dumpQueryPlansAndMeasure() throws Exception {
        String sql = "SELECT * FROM transactions " +
                "WHERE type = ? AND ABS(amount - ?) < 0.01 " +
                "AND date >= ? AND date <= ? ORDER BY date DESC";
        List<Object[]> planRows = new ArrayList<>();
        try (Cursor c = db.query("EXPLAIN QUERY PLAN " + sql,
                new Object[]{0, 20.0, System.currentTimeMillis() - 180_000, System.currentTimeMillis() + 180_000})) {
            while (c.moveToNext()) {
                planRows.add(new Object[]{c.getInt(0), c.getInt(1), c.getString(3)});
            }
        }
        // 将 planRows 与实测 200 次同步查询（在后台线程执行并关闭 Cursor 处理 List）的 P50/P95/P99 耗时
        // 用 JSONObject 序列化到 androidTest 外部存储的测试输出目录（应用专属目录，不需敏感权限），
        // 人工整理回填到 PERFORMANCE_BASELINE.md，禁止编造。
        assertFalse(planRows.isEmpty());
    }

    @After
    public void tearDown() {
        if (db != null) db.close(); // 内存库 close 即销毁，零残留
    }
}
```

> 注意：Room `*Sync()` 返回 `List<Transaction>` 的 DAO 方法内部会自动管理 Cursor 并在 Room 线程策略上要求调用方不在主线程调用（测试中用 `Executors.newSingleThreadExecutor().submit(...).get()` 执行，并在测试里同时断言未在主线程调用 DAO）。

---

## 6. 各工具可执行测试代码骨架（设计示例，本阶段均未创建）

### 6.1 纯 JVM 规则解析与正则微基准（零新增依赖，放 `app/src/test`）

适用于 `ParsedBill.Parser.parse` 不依赖 Context 的重载、`ConfirmDedupPolicy`、`AssetAccountRules` 纯函数方法、`LogRedactor.redact`。

```java
// 路径建议：app/src/test/java/com/example/budgetapp/perf/ParserJvmMicroBenchmarkTest.java
package com.example.budgetapp.perf;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ParserJvmMicroBenchmarkTest {
    private static final String SAMPLE_DETAIL =
            "账单详情\n支付成功\n商品说明\n早餐店豆浆油条\n实付金额\n¥12.50\n" +
            "立减优惠\n-¥1.00\n支付方式\n零钱通\n支付时间\n2026-12-26 08:30:15\n" +
            "商户单号\n4200001234567890123456\n";

    @Test
    public void microBenchmarkParseAmountAndFields() {
        // 注意：仅当 parse(ChannelRule, String, long) 重载在当前版本确实不需要 Context 时使用。
        // 若具体 ChannelRule 实例获取需要 Android Context，则将本测试移至 androidTest 用 ApplicationProvider。
        // 1) JIT 预热（避免把 C1/C2 编译前的解释执行时间混入正式均值）
        int warmup = 2000;
        for (int i = 0; i < warmup; i++) {
            blackhole = blackhole * 31 + SAMPLE_DETAIL.hashCode() + i;
        }

        // 2) 分 10 轮测量，每轮 2000 次，取各轮均值的中位数与轮间方差
        List<Double> roundAvgNs = new ArrayList<>();
        for (int round = 0; round < 10; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < 2000; i++) {
                // 正式接入时替换为真实被测调用并消费结果（防止 JIT 死代码消除）：
                // ParsedBill b = ParsedBill.Parser.parse(channelRule, SAMPLE_DETAIL, FIXED_NOW);
                // blackhole += (b != null ? b.amount : -1);
                blackhole += SAMPLE_DETAIL.length() + i;
            }
            long end = System.nanoTime();
            roundAvgNs.add((end - start) / 2000.0);
        }
        Collections.sort(roundAvgNs);
        double medianAvgNs = roundAvgNs.get(roundAvgNs.size() / 2);
        // 结果只作为同机优化前后 A/B 对比（baseline commit 与 optimized commit 在同一 JVM 会话/同机各跑一遍），
        // 绝不把单次结果夸大为跨设备通用指标。
        System.out.println("[JVM-BENCH] median avg ns/op = " + medianAvgNs);
        assertTrue(medianAvgNs >= 0);
    }

    private static volatile long blackhole;
}
```

### 6.2 Macrobenchmark 模块与测试骨架（需用户授权新增测试模块）

**配置变更方案（后续经用户批准才执行）**：
- 新建目录 `benchmark/`（`:benchmark` 模块），其 `build.gradle.kts` 使用 `id("com.android.test")` + `id("org.jetbrains.kotlin.android")`，`targetProjectPath = ":app"`；
- 依赖：`androidx.benchmark:benchmark-macro-junit4`（版本需选与当前 AGP 9.1.1 / compileSdk 37 兼容的稳定版本，执行前查询确认）+ `androidx.test.ext:junit` + `androidx.test.uiautomator:uiautomator`；
- 根 `settings.gradle.kts` 增加 `include(":benchmark")`（**只在 `:benchmark` 显式指定运行时才构建它，不影响 `:app` 普通打包**）；
- 在 `app/build.gradle.kts` 增加一个 `benchmark` buildType（或复用 release + `benchmark { initWith(release) ... }` 标准宏基准变体，确保签名可读、无 debuggable），这属于构建配置变更，**必须经用户明确批准后才改**。

**测试类骨架示例**：

```kotlin
// benchmark/src/main/java/com/example/budgetapp/benchmark/BookaMacrobenchmark.kt
package com.example.budgetapp.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookaMacrobenchmark {
    @get:Rule val rule = MacrobenchmarkRule()
    private val pkg = "io.github.poorka.booka" // 若 benchmark 变体带 suffix 则改为 BuildConfig 中目标包名

    @Test
    fun coldStartup_baselineProfileCompare() {
        // 分别跑 CompilationMode.None 与 CompilationMode.Partial(BaselineProfileMode.Require) 对比
        for (mode in listOf(CompilationMode.None, CompilationMode.Partial())) {
            rule.measureRepeated(
                packageName = pkg,
                metrics = listOf(StartupTimingMetric()),
                compilationMode = mode,
                startupMode = StartupMode.COLD,
                iterations = 20
            ) {
                pressHome()
                startActivityAndWait()
            }
        }
    }

    @Test
    fun detailsScroll_50kTransactions() {
        // 前置条件：通过测试前的受控种子数据接口预置 50k 合成账单（测试专用入口，仅测试包可见或预先用 adb 导入测试 CSV）
        rule.measureRepeated(
            packageName = pkg,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(),
            startupMode = StartupMode.WARM,
            iterations = 15,
            setupBlock = {
                startActivityAndWait()
                // UiAutomator 点击底部“明细”Tab（按 resource-id 或 content-desc，先 dump 真实层级确认 id）
                device.findObject(androidx.test.uiautomator.By.desc("明细"))?.click()
                device.waitForIdle()
            }
        ) {
            // 滚动明细列表：用屏幕坐标安全滑动（避开底部手势导航条）
            val w = device.displayWidth
            val h = device.displayHeight
            device.swipe(w / 2, (h * 0.75).toInt(), w / 2, (h * 0.25).toInt(), 15)
            device.waitForIdle()
        }
    }
}
```

### 6.3 Baseline Profile 生成器骨架（P3/P4）

```kotlin
// benchmark/src/main/java/com/example/budgetapp/benchmark/BaselineProfileGenerator.kt
package com.example.budgetapp.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(
            packageName = "io.github.poorka.booka",
            includeInStartupProfile = true
        ) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()
            // 遍历底部导航 4 个 Tab 并滚动列表，让首页/明细/统计/资产关键 Compose 函数进入 profile
            // 确认弹窗路径：用 debug/test 专用入口或模拟一条测试 Intent 触发确认 Activity 后滑动，不触发真实支付
        }
    }
}
```

---

## 7. 无障碍链路专用测试设计（无真机权限时的替代与有真机时的正测）

### 7.1 静态节点配对与深度测试（无需系统无障碍权限）

- 将节点遍历逻辑抽象为接收“轻量节点适配器接口 `NodeAdapter`”（提供 `getChildCount`、`getChild(i)`、`getText`、`getContentDescription`、`getClassName`、`isPassword` 等少量方法 + `close/recycle` 计数回调），生产环境用包装 `AccessibilityNodeInfo` 的实现，测试环境用**纯 Java FakeNode 树**实现：
  - 在 FakeNode 中记录 `recycled` 布尔标志，一旦 `recycle()` 后再次调用 `getText()` 立刻抛 `IllegalStateException("Access after recycle!")` —— **这种严格的 Fake 对象能在普通单元测试里 100% 抓出“提前回收/重复回收/漏回收”全部三类错误**，比上真机肉眼观察有效得多！
  - 构造深度 300 的纯容器 FakeNode 树（不含 text）调用采集器，断言：①不抛 `StackOverflowError`；②返回的文本数在预算内；③每个非 root 的已获取节点 `recycledCount == 1`，root `recycledCount == 0`（由外层 finally 回收，测试调用者最后手动回收 root 并断言其 `recycledCount == 1`）。
  - 这样无需任何 Android 环境就能把 `PERF-004` 的回收正确性变成 CI 级别精确的数学断言（本机测试需用户授权后运行）。

### 7.2 敏感页守卫边界测试（FakeNode 驱动，安全无风险）

- 用 FakeNode 构造：
  1. `isPassword = true` 节点 → 断言守卫立即中止（返回明确敏感结果），且后续兄弟节点上的“假金额”不会被读取；
  2. className 含 `EditText` 且 hint 为“请输入支付密码” → 立即中止；
  3. 页面第 50 个普通 TextView 模拟已失效（调用 `getText()` 抛 `IllegalStateException`），其他位置正常含“支付成功 ¥35.00” → 按 PERF-001 方案断言**不被判定为敏感页**，且不会调用 `markEntryPageSeen`（不会触发长冷却）；
  4. 可编辑输入框节点读取文本时抛异常 → 保守起见返回“本次暂不处理”（跳过本轮）但**不写入敏感访问标记**，下一次事件可立即重试。

### 7.3 共享 PageSnapshot 回放等价测试（保护字段准确率 100%）

这是保护微信、支付宝、拼多多、云闪付、银行卡识别准确率的**核心回归武器**：

1. 建一个脱敏回放语料库（JVM 资源文件 `.txt`/`.json`，放 `app/src/test/resources/replay/`），每个样本包含：
   - 包名 `pkg`、页面 Activity 类名 `className`；
   - 页面节点列表（每个节点包含：`text`、`contentDescription`、`viewId`、`className`、相对行/父子顺序、`bounds` 可选）；
   - 期望解析字段：`amount`（实付金额）、`type`（支出/收入/不计）、`merchant`、`time`、`paymentMethod/asset`、`discountAmount`（立减/优惠）、`status`（成功/退款/失败）。
2. 由于现有 `Parser` 接收的是行列表 `List<String>`，可以先做一个**零成本中间测试**：用同样的 `List<String>` 输入对比“旧遍历直接产出的 lines”与“新共享 `PageSnapshot` 投影产出的 lines”是否**字符串列表完全相同（顺序和内容逐项 equals）**——只要喂给 Parser 的行列表完全一致，Parser 输出就必然一致！
3. 再针对每个渠道 Handler 在其接入共享快照前后，用同一组样本跑字段断言（商户、金额、时间、优惠、账户、去重标志），要求**零退化**。特别覆盖 AGENTS 提到的历史坑点：
   - 立减金/优惠券抵扣后实付为 0 元 → **禁止按 0 元入账**（识别为无效/0 元优惠拦截规则保持原样）；
   - 微信已全额退款账单识别；
   - 支付宝支付成功页 OCR 文本块同行合并导致识别失败的历史场景；
   - 组合支付 `银行卡(1234)&红包` / `零钱&立减金` 剥离优惠片段后仍保留主支付账户与正确实付金额；
   - 不同尾号的银行卡 `(1234)` 与 `(5678)` 不合并账户；
   - 红包/纯优惠券串（如“支付宝打车券”“阿宝专享”）不被误建为资产账户。

---

## 8. 业务保护与回归测试总矩阵（每个优化 PR 必跑核对）

| 保护项 | 自动化验证方式（所在层） | 通过标准 | 测试失败是否阻断合并 |
| --- | --- | --- | --- |
| 每笔自动识别保留用户确认弹窗 | JVM 单测 `AutoAccountingPolicy` / Engine 策略测试 + `androidTest` 确认投递测试 | 实时入口（无障碍/通知/短信/截图实时）产出结果 100% 为 `CONFIRM_POPUP`，落库仅发生在用户确认保存后 | **是（一票否决）** |
| 微信识别（金额/商户/时间/立减/支付） | 回放语料测试（JVM + 快照等价测试） | 与基线字段一致率 **100%**（不得比基线少 1 例） | **是** |
| 支付宝识别（含优惠立减抵扣与 0 元边界） | 回放语料测试 + `AmountRules`/`TransactionAmountResolver` 专项单测 | 金额、优惠、商户、账户一致率 **100%**；实付 0 元抵扣不错误入账 | **是** |
| 拼多多、云闪付、抖音、美团、京东等渠道 | 对应渠道 Parser 语料回放测试 | 与基线字段一致率 **100%** | **是** |
| 银行卡短信识别 | `SmsBillParser` 现有测试集（含 921 条规则抽样与典型银行短信模板） | 识别准确率不低于基线，字段不丢 | **是** |
| 其他支付应用识别（通义/淘宝/抖省省等） | 回放语料测试 | 字段一致率不低于基线 | **是** |
| 商户/金额/时间/支付方式字段准确 | 全量黄金集（`CategoryGoldenSetEvaluationTest`、金额/时间/状态解析器单测） | 全部通过，黄金集准确率 **≥ 基线** | **是** |
| 立减/优惠/折扣不丢失 | 立减金/满减/优惠券专项语料测试 | 实付金额计算正确，无把优惠后/前金额混淆 | **是** |
| 自动分类准确与规则优先级 | `CategoryGoldenSetEvaluationTest`、用户规则差分测试（旧逻辑 vs 新缓存逻辑随机 10,000 组输入输出完全一致） | 缓存/预排序后匹配结果与旧算法 **100% 等价**；修改规则后缓存立即失效 | **是** |
| 重复交易去重（跨通道同一笔不重复入账） | 多通道并发模拟测试（`androidTest` 隔离库） | 同一笔被用户确认一次后落库条数 = 1；并发两路同时保存仅 1 条 | **是** |
| 真实同额多笔交易不漏记 | `PERF-002/003` 专项测试（连续同额不同商户、取消后再付、同店同分钟不同时间） | 每一笔真实交易都能到达确认弹窗；确认 N 笔落库 N 笔、资产变动 N 次 | **是（一票否决）** |
| 无障碍服务不失效与敏感页保护 | FakeNode 密码/异常测试 + 真机长稳测试（授权后） | 密码/验证码页 100% 中止且无业务日志；瞬时节点异常不误判长冷却；24h 运行仍可正常识别 | **是** |
| 数据库迁移不丢数据（若涉及 PERF-012 索引调整） | `MigrationTestHelper` 仪器测试（`androidTest`，独立测试文件） | 迁移前后行数、金额总和、资产余额、分类/标签/报销字段 100% 保留 | **是** |

---

## 9. 无真机、无 Profiler 或无权运行时的降级测试方案

当环境不具备 Android 真机、模拟器、adb 权限或用户未授权构建/安装时，**绝不编造运行数据**，按以下替代方式推进（本次第一阶段只产出这些测试设计）：

| 目标 | 无真机/无权限时的替代手段 | 能提供什么证据 | 仍然缺少什么（明确说明） |
| --- | --- | --- | --- |
| 证明去重 Bug 与修复正确性 | 把去重策略抽成纯 Java/Kotlin 类（输入 `now` 时钟），写纯 JVM JUnit 测试（运行也需用户授权，但不需要手机） | 业务逻辑层精确的防漏记、防重复入队断言 | 真实 Android `SharedPreferences` 并发 commit 锁竞争表现（需真机/仪器测试） |
| 证明节点回收与深度封顶正确 | 用 Fake `NodeAdapter`（带回收状态机检查）在纯 JVM 跑 200 层深树与随机树测试 | 数学级证明不提前回收、不重复回收、不漏回收、不超深栈溢出 | API 26~30 真机 native `AccessibilityNodeInfo` 内存池实际释放表现（需 Android 8~11 真机） |
| 测量 Parser / 正则 / 规则匹配 CPU 耗时 | 纯 JVM JUnit 微基准（`System.nanoTime` + 预热 + 多轮取中位数），在同一台 PC 上对比优化前后 commit | 相对变化比例（如 `Pattern.compile` 预编译后耗时是否下降）、非账单页跳过前后的执行次数对比 | Android ART 运行时（不同于 HotSpot/OpenJDK JVM 的 JIT/GC）下的真实端侧毫秒数 |
| 测量 SQL 计划与 1k/10k/50k 延迟 | 若不能跑 `androidTest`，可用 PC 上的 `sqlite3` 命令行（本机可安装绿色 sqlite3，非项目改动）把 `app/schemas/.../48.json` 还原为同结构 SQLite 表并导入生成数据跑 `EXPLAIN QUERY PLAN` 和 `sqlite3 .timer on` | 桌面 SQLite 引擎上的查询计划（走哪个索引、是否全表 SCAN）和大致 IO/扫描耗时量级 | Android 手机上 SQLite 版本差异（Android 各版本内置 SQLite 版本与编译选项如 `SQLITE_ENABLE_FTS` 等不同）及手机闪存 fsync 延迟。注意：用 PC `sqlite3` 得出的计划只能标“桌面 SQLite 参考”，不能冒充 Android 真机实测基线 |
| 评估后台耗电与唤醒 | 静态核查 WorkManager `dumpsys jobscheduler` 结构、代码审查 Worker 周期与 Alarm 类型 | 静态确定的任务调度次数/触发条件推导（如每次冷启动 `UPDATE` 几次） | 真实功耗 mAh、Doze 行为与厂商 ROM 后台策略（必须 Battery Historian 实测） |

---

## 10. 测试执行排期与交付记录模板

### 建议执行顺序（全部在后续用户授权后）

1. **第一批（本地 JVM，零真机，零构建配置改动）**：G0 去重策略测试、FakeNode 节点回收测试、共享快照行列表等价测试、Parser JVM 微基准。使用 `.\build.cmd :app:testDebugUnitTest --tests "<类全名>"` 本地运行（须先获用户授权）。
2. **第二批（隔离环境 `androidTest`，不碰用户生产库）**：事务去重与资产一致性测试、50k 压测与 `EXPLAIN` 采集、迁移测试（若做索引迁移）。在隔离测试设备/模拟器上只运行指定新增测试类。
3. **第三批（授权真机 + 独立 `:benchmark` 模块）**：Macrobenchmark 冷启动、Tab 切换、50k 列表滚动、确认弹窗端到端延迟；Baseline Profile 生成；24h 内存浸泡与 8h Battery Historian。

### 每轮测试结果记录模板

每次测试完成后，必须在报告或 PR 描述中附上：

```markdown
### 测试执行记录
- 日期与时间（含时区）：
- 被测 Git commit：
- 执行命令（精确到 --tests 过滤器或 benchmark 任务名）：
- 是否触碰 CI / GitHub Actions：否（附本地执行证明）
- 设备型号 / API Level / ROM / 刷新率 / 电量与温度：
- 构建变体与编译模式（None / Partial BP / Speed）：
- 测试数据规模与生成种子：
- 核心指标结果（P50 / P95 / P99，附原始 JSON 或 trace 文件路径）：
- 业务回归测试结果（跑了哪些测试类、通过数/失败数，附原始 test-results XML 路径）：
- 测试期间出现的异常/警告（不得隐瞒或省略）：
```

---

## 11. 补充待确认项（审计未覆盖源码部分在测试前需补查）

在编写具体压测实现前，还需要对以下少量未逐行细读的代码做一次快速只读核查（属于第二阶段编码前的准备动作）：

1. `SmsRuleEngine` / `SmsBillParser` 内部对 `sms_rules.json` 921 条规则的正则是否预编译及缓存加载（影响短信基准测试的预期）。本次仅核实了 `assets/sms_rules.json` 大小（约 100.7KB）与接收器线程池调用，未读全这两个类的编译缓存实现。
2. `McpTransactionWriter` 的写库实现是否更新资产余额与指纹（PERF-024 中已明确列为未逐行审计项），测试 MCP 写工具时先审查再测，防止测试脚本在测试库上直接写入产生意料外的余额联动。
3. `FinanceViewModel.observeTransactionsInRange` 首页宽窗涉及的 `excludeFromStats`/`excludeFromBudget` 过滤口径细节（`getTransactionsByRangeAndLedgerLive` 查询列已确认含 `isSettled=1` 与账本过滤，前端 `RecordCalendarLedger.from` 内部如何过滤不计预算/不计统计项需在投影改造前列出字段与谓词清单）。
