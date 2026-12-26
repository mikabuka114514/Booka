# Booka 核心业务调用关系与架构风险分析

> 审计基准：`D:\Tally`，分支 `dev/main`，提交 `fe1c337876260dab0d316716933882893a925c82`（与远端默认分支一致）。
> 本文只陈述源码已核实的结构关系与静态推导风险；运行时耗时数据一律见 `PERFORMANCE_BASELINE.md`（当前全部待测）。

---

## 1. 总体架构判断

Booka 当前是典型的**“单模块 + 静态工具类/Manager 为主 + ViewModel 直持 DAO + 一个超大型无障碍宿主 Service 承担解析/决策/弹窗/入库多重职责”**的架构，并处于 **UI 迁移期（XML Activity → Miuix Compose）与账单模型迁移期（`ParsedBill` → `NormalizedTransaction`）叠加状态**。

需要明确的核心结论：

1. **不需要推倒重来，也不应为此引入 DI 框架或大规模多模块拆分**。性能问题的根源不在“缺少新框架”，而在于：
   - 缺少**一次采集、处处复用的页面/账户/规则不可变快照**；
   - **6 层去重机制各自为政**且互相掩盖缺陷；
   - **同一账单在 5 套数据模型之间反复复制转换**；
   - **执行器职责混杂**（Room 查询执行器、自定义 4 线程 `databaseWriteExecutor`、Engine 2 线程池、统一解析单线程、OCR 独立池等之间跨池 `CountDownLatch` 同步等待）。
2. **重构对性能有明确收益，但必须是“窄切口、可回归”的局部重构**：抽离共享页面快照、统一资产账户快照缓存与规则缓存，可以直接减少跨进程 Binder IPC、正则编译、JSON 解析和重复 SQL；相反，把包名/类名整体换血或引入 Clean Architecture 分层重写，回归风险极高而短期性能收益为零。

---

## 2. 模块边界与包依赖耦合证据

### 2.1 包依赖方向（静态引用权重，基于源码中 `com.example.budgetapp.<pkg>` 引用计数近似）

> 该数值为“源码引用出现次数（跨包）”近似权重，用于观察方向性，不等同于精确类数，所有被引用方重复出现均计入。

Top 跨包依赖：

| 权重 | 依赖方向 | 解读 |
| --- | --- | --- |
| 349 | `miuix` → `util` | Compose UI 层大量直接调用工具类（分类、主题、配置、标签等） |
| 284 | `sts_host`（`SelectToSpeakService`）→ `util` | 无障碍 Service 直接依赖大量 `util.autotrack` 工具 |
| 128 | `ui` → `miuix` | 旧 Java Activity（如确认弹窗 `AutoTrackConfirmActivity`）调 Compose 入口 |
| 103 / 52 | `ui` → `util` / `ui` → `database` | Java Activity 直接读工具类与 DAO |
| 102 | `miuix` → `database` | Compose 页面直接拿 `AppDatabase.getDatabase(...).xxxDao()`（如确认页 425 行、报销页 121 行、统计页 449 行） |
| 57 | `util` → `recognition` | `DecisionEngine`（位于 `util/autotrack`）直接依赖 `recognition` 规则包 |
| 47 / 38 / 1 | `util` → `database` 47；`database` → `util` 1；`util` → `root_pkg` 38 | **分层倒置与包级环**：`AppDatabase.getDatabase` 调用 `util.DemoModeManager.isDemoMode`（`AppDatabase.java:710`），而 `DemoModeManager` 在 `util` 反向调用 `AppDatabase.resetInstance`；同时 `util` 大量调用根包 `BackupManager.triggerAutoUploadIfEnabled`（38 处权重），根包 `BackupManager` 又调用 `util`（51） |

### 2.2 主要双向依赖（包级环）

| 包对 | 正向 / 反向引用权重 | 根因 |
| --- | --- | --- |
| `miuix` ↔ `util` | 349 ↔ 17 | `util` 中业务管理器回调 UI / Toast / 弹窗，UI 直接调工具静态方法 |
| `miuix` ↔ `ui` | 45 ↔ 128 | XML 旧 Activity 与 Compose 页互相 startActivity、互相复用工具 Screen |
| `ui` ↔ `util` | 103 ↔ 2 | 较弱反向，仍有反向引用 |
| `root_pkg`（`MyApplication`/`MainActivity`/`BackupManager`）↔ `util` | 51 ↔ 38 | `BackupManager` 调 `util.CategoryManager`/`AssistantConfig`/`AutoAssetManager`，`util` 又调 `BackupManager.triggerAutoUploadIfEnabled` |
| `recognition` ↔ `util` | 3 ↔ 57 | `recognition` 内置规则层反向读取分类树/设置工具 |
| `database` ↔ `util` | 1 ↔ 47 | `AppDatabase` 读 `DemoModeManager`，形成明确数据库层↔工具层环 |
| `viewmodel` ↔ `root_pkg` | 36 ↔ 1（另 `root_pkg`→`database` 75） | `FinanceViewModel` 方法内部调 `BackupManager.triggerAutoUploadIfEnabled`（36 个匹配中的多处），触发网络同步耦合进数据写入方法 |

### 2.3 `SelectToSpeakService` 的“上帝宿主”角色

- 文件规模：**6748 行**、按方法签名正则索引 **122 个方法**。
- 单文件内含：
  - 生命周期与前台/悬浮窗（`setupKeepAliveWindow` 等）；
  - 10 个渠道注册项、20 余个渠道页面 Handler（微信系列 Handler 行跨度合计超过 2400 行：3749–4782、5341–5481、5794–5927、6270–6386 等；支付宝系列 293–334、3413–3672、4829–5279；其他渠道 5294–5340、5640–6664）；
  - 无障碍自定义规则调度（`tryCustomA11yRules` 550–823，**单方法 274 行**）；
  - 统一管道与 OCR 兜底（1348–1730）；
  - 确认弹窗队列、跨来源抑制、加密恢复（2397–2870）；
  - **数据库事务持久化**：10 个 `saveTransactionToDatabase` 重载（参数最多 **24 个**）+ 2 个 `persistTransactionSync` 重载 + `persistTransactionSyncInternal`（3025–3237，212 行，含 AA 分流、查重、合并、资产借贷匹配、资产更新、指纹写入、学习入队、Widget/WebDAV/超级岛副作用）+ 6 个 `saveTransferToDatabase` 重载（3244–3405）。
- 外部耦合面：**19 个外部文件、50 处直接静态引用 `SelectToSpeakService`**（包括 `PaymentNotificationListenerService`、`SmsBillReceiver`、`KeepAliveService`、`MainActivity`、Compose 确认页、转账/编辑页面等）；同时 Service 反向 `sts_host → ui` 引用 23 次（`AutoTrackConfirmState`、`AutoTrackConfirmActivity`、`MinimizedAutoTrackHandle` 等）。

**性能后果**：
1. 任何保存账单的代码路径都要经过 `SelectToSpeakService` 静态方法，即使无障碍服务未开启，JVM 仍需加载该类并触碰大量静态初始化依赖；保存账单的正常业务逻辑与“无障碍事件监听”在部署与生命周期上无法解耦。
2. 改无障碍逻辑极易碰到持久化事务代码，回归半径大；持久化后一串同步/异步副作用散落在 `SelectToSpeakService`、`FinanceViewModel`、`TransactionDedupEngine` 多处，导致**小组件刷新、自动上传、学习记忆的触发口径在不同入口不一致**（例如 `FinanceViewModel.addTransactionWithAssetSync` 与 `persistTransactionSyncInternal` 和 `TransactionDedupEngine.tryMergeAutoDuplicateSync` 各自调用 `updateAllWidgets`/`triggerAutoUploadIfEnabled`，合并分支还会重复触发）。

---

## 3. 数据模型与转换链（五种表示并存）

### 3.1 账单载体模型清单

1. **`ParsedBill`**（778 行，`util/autotrack/ParsedBill.java`）：带 `channel`、`amount`、`type`、`merchant`、`remark`、`account`、`time`、`timePrecision`、`orderId`、`transactionId`、`matchedState`、`strongFieldLabelCount` 等可变大字段。
2. **`NormalizedTransaction`**（491 行，`util/autotrack/NormalizedTransaction.java`）：不可变语义投影（`Status`、`Direction`、`AmountBreakdown`/`Money`、`merchant` 结构体、交易时间结构体、rawText、来源元数据等）。
3. **`DecisionEngine.Decision` / `DecisionInput`**（1300 行内）：决策层结构（金额、方向、分类/二级分类、商户、置信度、候选列表、flowGroupId、exclude 标志等），由 `DecisionInput.fromNormalized` 或 `fromLegacy` 转换。
4. **`TransactionDraft`**（`ai/TransactionDraft`）：AI/本地草稿模型，字段与 `Decision` 大量重叠，带 `aiGenerated`、`userRuleApplied`、`documentStatus`、`categoryFallback` 等标志。
5. **`AutoTrackConfirmItem` + 全局单例 `AutoTrackConfirmState`**（`util/autotrack/AutoTrackConfirmItem.java` 与 `ui/AutoTrackConfirmState`）：传给确认弹窗的载体，以及弹窗期间由 `presentConfirmPopup` 把字段一个个拷贝进去的 `public` 可变单例。

### 3.2 实际转换链 Mermaid 图

```mermaid
flowchart LR
    N[节点树 AccessibilityNodeInfo] -->|collectVisibleNodeTexts / flattenNodes / NodeTextCollector.collectBoth 多轮采集| T[多份 lines / rawText]
    T -->|渠道旧 Handler| D1[旧 Handler 初判 amount/type/note/assetId]
    D1 -->|showConfirmWindow 2300-2347| S1[主线程再次 TransactionStatusResolver + TransactionAmountResolver 复核]
    T -->|统一管道 ParsedBill.Parser.parse 可能1~2次| PB[ParsedBill 模型1]
    PB -->|NormalizedTransactionAdapter.fromParsedBill [主线程 deliverUnifiedBill 前]| NT[NormalizedTransaction 模型2]
    NT -->|buildLocalRef 1244 toLegacyParsedBill| PB2[反向转回 ParsedBill 兼容实例]
    PB2 -->|DecisionEngine.decide DecisionInput.fromLegacy| DE[Decision 模型3]
    DE -->|组装 local TransactionDraft| TD[TransactionDraft 模型4]
    TD -->|prepare / processOne / buildConfirmItem| CI[AutoTrackConfirmItem 模型5a]
    CI -->|presentConfirmPopup 逐字段 reset/复制| GS[全局可变单例 AutoTrackConfirmState 模型5b]
    GS -->|saveDraftToState + 保存按钮组装参数| SQL[(Room Transaction)]
```

**为什么这对性能有实际影响（不是空谈架构形式）**：

- `submitUnifiedParse` 在后台线程解析出 `ParsedBill` 后，回到主线程 `deliverUnifiedBill` 先调 `NormalizedTransactionAdapter.fromParsedBill`（1852 行）构造 `NormalizedTransaction`，**这一步在主线程执行**（含 `AmountBreakdown`、金额 BigDecimal/minorUnits、状态与字段对象创建）。
- 进入 `AutoAccountingEngine.process` 后，`buildLocalRef`（1243–1245）又因为 `DecisionEngine.decide(ctx, ParsedBill, ...)` 的旧签名把 `NormalizedTransaction` **反向转回 `ParsedBill`**（`toLegacyParsedBill`）；虽然 `DecisionEngine` 已提供 `decide(Context, NormalizedTransaction, long)` 重载（`DecisionEngine.java:306`），但 `AutoAccountingEngine.buildLocalRef` **没有调用它，而是先转 legacy `ParsedBill` 再调 `decide(ParsedBill)`（1252 行）**！
- 这是一次**完全多余的“新模型 → 旧模型”逆向转换**，随后 `Decision` 再复制进 `TransactionDraft`（1263–1283 逐字段 set），再在 `prepare`/`buildConfirmItem` 再复制一次，最后 `presentConfirmPopup` 再复制进 `AutoTrackConfirmState`。每次账单识别产生数十个中间对象和多轮字符串 trim/sanitize/canonicalize。
- 低风险高收益改法：**保留 `DecisionEngine.decide(ctx, NormalizedTransaction, now)` 路径，让 `buildLocalRef` 在 `normalized != null` 时直接用新模型决策**，只有 `bill` 单独存在且 `normalized == null` 的旧调用才走兼容转换；同时为每种转换补等价性单测。无需废弃任何模型，直接省掉一轮对象图拷贝。

---

## 4. 多入口汇聚与重复处理架构

### 4.1 自动识别来源与入口

| 来源 | 入口类/方法 | 初始解析线程 | 进入统一引擎方式 | 弹窗路径 |
| --- | --- | --- | --- | --- |
| 主无障碍-渠道 Parser | `SelectToSpeakService.parserRegistry`（`buildParserRegistry` 186–267） | **主线程**（各 Handler 自遍历节点、自提金额/商户/账户/时间） | `postConfirmWindow` → `captureConfirmWindowSnapshot`（主线程再采集一次 `collectCleaned`）→ `handler.post`（多此一举的队列跳转）→ `showConfirmWindow`（**主线程**再跑状态+金额复核）→ `AutoAccountingEngine.processAsync` | `processAsync` 回调 → `handler.post` → `openConfirmPopup` |
| 主无障碍-统一管道 | `tryUnifiedPipeline` / `submitUnifiedParse` | 节点采集**主线程**；`ParsedBill.Parser.parse` 在 `UNIFIED_PARSE_EXECUTOR` 单线程；`fromParsedBill` 在**主线程** | `deliverUnifiedBill` → `AutoAccountingEngine.processAsync` | 同上 |
| 主无障碍-用户/内置自定义规则 | `tryCustomA11yRules`（主线程 `captureSnapshot` 180 节点 + 规则匹配） | **主线程**（状态、金额复核、商户 5 步提取、时间解析都在主线程做，见 601–729 行） | `AutoAccountingEngine.processAsync` | `processAsync` 回调 → `handler.post` → `openConfirmPopup`（810 行） |
| 主无障碍-旧关键词兜底 | `scanAndAnalyze` / `scanAndAnalyzeBounded`（仅未注册渠道且配置了关键词） | **主线程**（每文本节点读 keywords、调 `AutoAssetManager.matchAsset` 跨池等库、`getRootInActiveWindow`） | `findAmountRecursive`（再全树采集两遍文本）→ `postConfirmWindow` → `showConfirmWindow` 统一复核 → `processAsync` | 同上 |
| 无障碍截屏 OCR 兜底 | `ScreenOcrFallback.requestOcrFallback`（独立执行器 + 冷却/退避） | OCR 独立工作线程；`finishUnifiedParse` 的 `onResult` 回主线程做敏感页二次校验、`getRootInActiveWindow` | `deliverUnifiedBill(..., ParsedBill)` → `fromParsedBill` + `processAsync` | 同上 |
| 支付/银行通知监听 | `PaymentNotificationListenerService.onNotificationPosted` | **主线程**同步做方向/状态/金额/商户/收单/账户/时间解析（80–173 行） | `AutoAccountingEngine.processAsync` | 回调在 Engine 线程 `new Handler(main).post` → `openConfirmPopup` |
| 银行短信 | `SmsBillReceiver.onReceive` | `databaseWriteExecutor` 上跑 `SmsBillParser` 过滤 + 解析（占数据库自定义池跑规则解析） | 嵌套再调 `AutoAccountingEngine.processAsync`（跨两层线程池） | 回调再 `new Handler(main).post` → `openConfirmPopup` |
| 小爱 Hook | `XiaoAiBillReceiver` / deeplink `MainActivity` | `XiaoAiBillStore`（后台线程 pop）等 | 部分直接构造 `AutoTrackConfirmItem` → `openConfirmPopup` | `openConfirmPopup` |
| 截图/分享/AI 对话 | `CaptureActivity` / `ScreenshotBubbleWatcher` 点击气泡 / AI 聊天 → `AutoAccountingEngine` | `processAsync`（Engine 2 线程池，图片在 Engine 内做 OCR/AI） | `process` / `processDraftsAsync` | 实时或用户流程分别走 `openConfirmPopup` 或 `AUTO_POSTED`（非实时草稿） |

**重复解析证据总结**：同一份页面文本在一次候选产出到弹窗前，可能经历：
- 主线程节点树遍历：敏感页检测 1 次 + 根窗口打分若干次 + N 个渠道 Handler 各 1 次 `flattenNodes`/`collect` + 统一管道 `collectBoth` 1 次 + 快照采集 `collectCleaned` 1 次（旧 Handler 命中时）+ 用户/内置规则 `captureSnapshot` 最多 2 次（异步回落时）。
- 金额候选扫描：`AmountRules.findAmountCandidates` 在 `ParsedBill.Parser.parse` 内执行 1 次 → `Engine.reconcileDiscountedPageAmount` 又独立算 1 次（`AutoAccountingEngine.java:1197`，**虽然 `ParsedBill.Parser` 第 297 行注释写着“只计算一次候选列表避免重复正则扫描”，跨层后被打破**）；旧 Handler 路径 `showConfirmWindow` 还在主线程调一次不带缓存的 `TransactionAmountResolver.resolve`（2324 行，内部重新扫金额候选）。
- 字段提取：`LabelValueExtractor` 在 `ParsedBill.Parser.parse` 中连续调用 9~11 个提取方法（merchant/store/product/acquirer/instrument/account/remark/orderId/transactionId，每个方法再按标签优先级多次遍历 `lines`）；自定义规则路径又单独执行一遍 `extractMerchantIdentity`、`extractStoreName`、`extractProductTitle`、`MerchantRules.extractFromLines`（687–697 行）再送 Engine 重新加工。
- 分类与账户决策：`DecisionEngine.decide` 一次只能覆盖“本地规则+分类”段；旧 Handler 在进入 Engine 前自己匹配过一次资产（如 `matchWeChatAsset` 等），Engine 内 `DecisionEngine.resolveAsset` 又跑一遍 `AutoAssetManager.matchAsset`，自定义规则也在 `tryCustomA11yRules` 709/715 先调一次 `AutoAssetManager.matchAsset` 再把 `assetIdHint` 交给 Engine。

---

## 5. 无障碍主链路逐步数据流与线程模型

```mermaid
sequenceDiagram
    autonumber
    participant App as 目标支付App
    participant Sys as Android无障碍框架
    participant Main as Booka主线程(Looper)
    participant Parse as booka-unified-parse(单线程)
    participant Eng as auto-accounting-engine(2线程无界队列)
    participant DBW as databaseWriteExecutor(4线程)
    participant Room as Room查询/事务执行器

    App->>Sys: WindowStateChanged / WindowContentChanged
    Sys->>Main: onAccessibilityEvent (notificationTimeout=100ms)
    Note over Main: 过滤包名/开关; 微信窗口事件同步遍历验证节点; postDelayed(80ms或200ms)
    Main->>Main: scanRunnable: pickBestRoot(getWindows+打分) + 敏感页全树检测(2500节点预算)
    Main->>Main: parserRegistry.dispatch (渠道1~12个Handler各自遍历+循环内matches/Pattern.compile)
    alt 旧渠道Handler命中
        Main->>Main: captureConfirmWindowSnapshot再采集整树 + showConfirmWindow再复核状态金额
        Main->>Eng: processAsync(Request) [无界队列入队，不在入队前判重]
    else 旧Parser未命中且text非空
        Main->>Main: collectBoth(最多1200节点/400行) + joinCleaned
        Main->>Parse: submitUnifiedParse(投递即返回true)
        Note over Parse: ParsedBill.Parser.parse; 若valueLines≠rawLines且未识别成功再parse第2次
        Parse->>Main: handler.post(finishUnifiedParse) [无当前Activity类名一致性校验]
        alt 账单有效
            Main->>Main: fromParsedBill在主线程转换为NormalizedTransaction + 同页签名检查
            Main->>Eng: processAsync(Request) [无界队列入队]
        else 账单无效且触发自定义/OCR/补扫
            Main->>Main: hasBillSignal/BankDetailRules或重新pickBestRoot跑tryCustomA11yRules(抓180节点快照)
        end
    end
    Eng->>Eng: claimRecentRequest(此时才判重) + Normalized→Legacy ParsedBill + DecisionEngine.decide
    Eng->>DBW: matchAsset(AutoAssetManager) 投递查询 [CountDownLatch阻塞Eng线程,最多500ms]
    DBW->>Room: getAssetsByTypeSync(0) + getAssetsByTypeSync(1) [同步查询走Room执行器]
    Room-->>DBW: 资产列表
    DBW-->>Eng: latch.countDown [若超时Eng已返回-1丢弃结果]
    Eng->>Room: isPersistedDuplicate [经Room查询线程]
    Eng->>Eng: reserve() SP commit → realtimeConfirm分支release() SP commit
    Eng->>Main: 调用方 callback 再 handler.post → openConfirmPopup
    Main->>Main: promptSig / crossSourceKey(金额+方向120s) / Queue(上限100) → Keystore加密+commit → startActivity
```

### 每一步的线程、重复工作与风险定位

| 步骤 | 所在线程 | 已核实的重复工作/开销 | 关联问题 |
| --- | --- | --- | --- |
| 事件接收与包名过滤 | 主线程 | 每个事件做 `shouldMonitorPackage`；未命中内置集合时 `matchesFinanceToken` 对包名 `toLowerCase`+分段 `substring` 分配字符串，读 `config.getAllowlistPackages()` 与 `A11yRuleRepository.hasEnabledRuleForPackage`；`scanRunnable` 内又做一次完全相同 `shouldMonitorPackage` | PERF-001 / PERF-005 |
| 根节点选择 `pickBestRoot` | 主线程（每次扫描 1 次；异步补扫/OCR 校验多次额外调） | `getWindows()` 遍历所有应用窗口并取 `win.getRoot()`（IPC），每个窗口 `scoreRoot` 再遍历最多 60 节点取 text/desc（最多 60 次 `getChild` IPC/窗口）；后续补扫又重新选一次 root，旧 root 未 recycle | PERF-001、PERF-004 |
| 敏感页检测 `SensitivePageGuard` | 主线程 | 最多 2500 节点，每节点 7 项属性读取（className、isPassword、inputType、viewId、text、desc、hintText）+ `isPasswordOrKeyboardClass` 字符串转小写 + text/desc/hint 各自去空白构 StringBuilder 后对 32 个短语做 `contains`；**任一节点读属性抛异常会返回非空“异常原因”，被上层当成敏感页中止整次扫描**（239–269、285 行） | PERF-001（兼识别漏记副作用） |
| 渠道 Parser 注册表 | 主线程 | 微信注册 preScan + 12 个 parser 回调；未命中页面按注册顺序串行跑：preScan `flattenNodes`（最多 600 节点）、`ignoreWeChatNonBillListPage`（`NodeTextCollector.collect` 遍历）、再往后十余个 Handler 中大量各自 `flattenNodes` 建 `allNodes` 再遍历，或 `collectVisibleNodeTexts` 全树递归；全文件含 `flattenNodes`/`collectVisibleNodeTexts` 的 **28 个业务方法 0 个 recycle** | PERF-001、PERF-004 |
| 渠道内正则 | 主线程 | `content.matches(...)`（`String.matches` 每次隐式编译 Pattern）散布于 3475、3487、4137、4268、4381、4497、4889、4896、5032、5053、5055、5128、5366、5384、5508、5525、5665、5675、5695、6023、6519 等；循环体内显式 `Pattern.compile` 位于 5953、6105、6603；`cleaned.matches(".*\\d.*")` 位于 `MerchantRules.java:181` | PERF-001 |
| 统一管道采集与 parse | 主线程采集/拼接 + 单线程 parse | `collectBoth` 最多访问 1200 节点（每节点 `isVisibleToUser`、text、desc、childCount、child 等 4~5 次 Binder IPC），且 `allSeen`/`textSeen` 用 `HashSet<String>` **把相同文本行去重**（`NodeTextCollector.java:243`），可能影响“标签→下一个值”配对语义（建议回归测试覆盖重复标签页面）；`joinCleaned` 对每行再跑 `OcrLineCleaner.cleanLine` 6~8 次预编译正则替换；`parse` 失败且 `valueLines != rawLines` 时再完整 `parse` 一次（`ParsedBill.Parser` 内 `normalizeLines` 最多把 text 和 valueLines 都规范化一遍） | PERF-005 |
| 自定义规则匹配 | 主线程 | 先 `A11yRuleRepository.loadRules`（有 `cachedRules` 内存缓存，好）但**每次 user/builtin 两次 filter 全列表并新建 List**；**没有先调已有的 `hasEnabledRuleForPackage` 做包名短路**，任何 App 都先 `captureSnapshot`（最多 180 有效文本节点、depth 32，遍历 child 不 recycle）；`matchAndExtract` 每次 filter + sortedWith 全部规则，`testSingleRule` 包名不符也构造 `TestResult(false, "包名不匹配（...）")` 字符串；正则选择器每次 `Pattern.compile`，智能金额循环内 `Regex(...)` | PERF-007 |
| 旧关键词兜底 | 主线程 | 仅在未注册渠道且用户配了关键词时进入（有前置判断，好）；但每个文本节点重复读两次 `KeywordManager.getKeywords`、调 `AutoAssetManager.matchAsset`（跨池 latch 查库）、`getRootInActiveWindow()`（本例之后 recycle），命中后再全树采集两次文本 | PERF-001、PERF-006 |
| 引擎本地决策 | Engine 2 线程 | `NormalizedTransaction`→`ParsedBill` 逆转换；`reconcileDiscountedPageAmount` 重扫金额候选；`DecisionEngine` 每次 decide 自建/移除 `ACTIVE_TREE_SCOPE` 重算 activeTree；`AiCategoryRuleManager.getRules` 每次解析全部规则 JSON；账户循环多次 `matchAsset` 查库 | PERF-006、PERF-010 |
| 指纹去重与入库 | Engine 线程 + 主线程 + `databaseWriteExecutor` + Room | Engine 查 Room 指纹 + reserve/release SP；弹窗队列 dispatch 又查一次 `isDuplicate` + `isPersistedDuplicate`；弹窗按钮主线程又查 `isDuplicateExcludingReservation`；保存事务内第 3 次查 `isPersistedDuplicate` + `TransactionDedupEngine` 又按另一套规则查 `findPotentialDuplicatesSync` 合并 | PERF-002、PERF-003、PERF-009、PERF-021 |

---

## 6. 六层去重/防重机制冲突解剖（全项目最大的逻辑耦合点）

| 层 | 位置 | 键与窗口 | 命中后果 | 与其他层的冲突 |
| --- | --- | --- | --- | --- |
| L1 事件/扫描节流 | `onAccessibilityEvent` / `scanPending`（80/180ms 快渠道，200/500ms 其他） | 单布尔 `scanPending` | 合并扫描频率 | 合理基础节流；但主线程执行慢时无法阻止 Handler 积压后续事件 |
| L2 引擎入队请求去重 | `AutoAccountingEngine.claimRecentRequest`（1165–1178） | `sourceKind + "|" + raw.hashCode()`（或 image hash）+ 可选旧 parsedBill 金额；**30 秒**，**出队后才执行**，且只按 32 位 hashCode 不比原文 | 返回 IGNORED | 同 sourceKind 同 raw 30 秒内第二笔真实固定金额支付被吞；队列无界堆积后出队才判重 |
| L3 跨来源弹窗抑制 | `SelectToSpeakService.buildCrossSourcePromptKey`（1173–1177）+ `openConfirmPopup`（2621–2679） | **`amountCents + "|" + type`（不含包名/商户/单号/visitId）**，**120 秒**，LinkedHashMap 上限 32 | 直接 return，不弹窗、不入队、不落库 | 入队即 `rememberCrossSourcePrompt`，用户取消也不撤销；**掩盖了 L4 签名抖动问题但误杀真实同额交易** |
| L4 同页弹窗签名 | `buildPromptSignature`（1202–1215）+ `isSamePagePromptSuppressed`（1218–1236） | `pkg + visitTag + amount + type + sourceText.hashCode`；`lastPromptSignature` **只存单个最近值** + SP 只存一组，窗口 10 分钟 | 跳过弹窗 | 页面动态文本一变 `textHash` 就变 → 签名失配导致重复入队；A、B 交替时 A 的签名被 B 覆盖；32 位 hash 有碰撞风险 |
| L5 确认内存队列/当前草稿查重 | `openConfirmPopup`（2637–2647）+ `AutoTrackConfirmQueue`（上限 100） | `activeConfirmPromptSignature` 与 `PENDING_CONFIRM_QUEUE.contains(promptSig)`（同样依赖 `textHash` 稳定） | 已存在则跳过，否则入队并 Toast | 动态页面 textHash 抖动时同一笔可占多个队列槽位；派发下一笔前 `dispatchNextPendingConfirmation` 又做一轮指纹检查（2709–2734） |
| L6 指纹闸门 + 落库合并 | `TransactionFingerprintStore`（SP `reserve`/`record` + Room `auto_track_fingerprints` 7 天/15 秒双轨）与 `TransactionDedupEngine.tryMergeAutoDuplicateSync`（±3 分钟同 type 同额） | 指纹层用订单号/秒级时间精确键 + 15s 短窗键（设计本意是防跨通道重复且避免同额误杀）；**`TransactionDedupEngine` 却只按 `type`+`ABS(amount-?)<0.01`+±3min（不比商户/账户/单号）** | 指纹层判重跳过；DedupEngine 层**直接合并进已有账单并跳过本次插入与资产增减** | 指纹层好不容易用精确单号/时间保护住的“同额真实交易”，在弹窗被用户亲手点保存后又被 DedupEngine 的 ±3min 宽匹配合并吞掉（`PERF-003`） |

**关键架构结论**：
- 这套“叠床架屋”的去重之所以平时看着“重复弹窗少”，很大程度上是靠 **L3（120 秒全局限同额）** 强力兜底。因此**绝不能只删 L3 而不改 L4/L5 和 L6**：一旦放开 L3 误杀，L4/L5 的 `textHash` 抖动和签名覆盖问题就会暴露为重复入队与重复弹窗；L6 的 ±3min 合并则必须在保存事务侧收紧为精确证据（订单号/秒级时间指纹或明确的同账户同商户且非用户明确确认新账单）。
- `TransactionFingerprintStore` 本身设计相对严谨（精确键/短窗键分离、单调时钟 elapsedRealtime、跨重启 bootCount、digest 防冲突、Room 同事务写入），应**以它为唯一权威去重底座**，收敛其他重复层，而不是再发明新层。

---

## 7. 执行器与锁模型风险

项目内主要并发执行器并存（未做统一分层）：

| 执行器 | 线程数与队列 | 承载任务 | 风险 |
| --- | --- | --- | --- |
| Android 主线程 | 1 | 所有 Activity/Service 回调、无障碍事件、`scanRunnable` 全部扫描、渠道 Handler 解析、敏感页扫描、`tryCustomA11yRules` 快照匹配、Compose 组合、`persistConfirmationRecovery` 同步加密 `commit`、保存按钮查重 | 多源长任务争用主线程，是卡顿/ANR 最大温床 |
| `AppDatabase.databaseWriteExecutor` | `Executors.newFixedThreadPool(4)`，无界队列（`AppDatabase.java:62-63`） | 34 个文件 95 处引用：既跑 Room 写入/事务，也跑纯 CPU 的 `SmsBillParser` 短信规则解析（`SmsBillReceiver.java:49`）、`AutoAssetManager` 资产查询（110 行）、`TransactionFingerprintStore` 指纹查询（2724 行）、资产快照、批量编辑、ViewModel 写操作、设置页 IO 等 | 非 DB CPU 任务（如 921 条短信规则匹配）占满 4 线程时，真正的账单写库和指纹查询排队延迟；同时代码在这些线程里直接调同步 DAO/`runInTransaction`，与 Room 自身连接池/事务锁争用 |
| Room 默认事务/查询执行器 | Room 内部默认（未显式自定义 `setQueryExecutor`/`setTransactionExecutor`） | 同步 DAO `*Sync()` 由调用线程直接执行（Room 的同步查询在调用线程上跑 SQLite，仅事务由 Room 连接池管理），LiveData 查询由 Room `queryExecutor` 执行并走 `InvalidationTracker` | 在 `databaseWriteExecutor` 上调同步 DAO 时，**SQL 实际在 `databaseWriteExecutor` 线程执行**，而不是再切一次 Room 线程（避免对此误导）；风险在于 4 线程并发读写 SQLite 连接池时，写事务与长查询互相阻塞 |
| `AutoAccountingEngine.EXECUTOR` | `newFixedThreadPool(2)`，无界 `LinkedBlockingQueue`（57 行） | 所有来源 `processAsync` 本地决策、指纹查询，以及图片请求的同步 OCR（`OfflineScreenshotRecognizer`）/云端 AI（`allowAiClassification=true` 时） | 慢图片/AI 任务占满 2 线程会阻塞实时确认弹窗任务；无界队列可堆积含 `imageBytes` 的 Request |
| `UNIFIED_PARSE_EXECUTOR` | `newSingleThreadExecutor`（主无障碍类 93 行） | 统一管道 `ParsedBill.Parser.parse` | 单线程串行保护内存，配合 `unifiedParseInFlight` 只标记一次 skipped；但一旦 parse 慢，所有页面的解析串行排队且补扫逻辑只认包名 |
| `ScreenOcrFallback.EXECUTOR` | 独立执行器（`ScreenOcrFallback.java`） | 无障碍截屏与 OCR 识别 | 独立池避免 OCR 直接堵统一 parse，但结果回 Engine 时又会和主扫描并发 |
| `WebDavAutoSync` 调度器 | 单线程 ScheduledExecutorService（`BackupManager.java:71`） | 自动上传全量查库、JSON 序列化、内存 ZIP、MKCOL/PUT/MOVE/DELETE | 单任务超时可阻塞后续重试；全量上传堆内存峰值高 |
| `WidgetUtils.WIDGET_EXECUTOR` | 单线程池（16 行，6 个经典小组件共用） | 经典小组件 SQL 聚合与 RemoteViews 更新 | 共享串行合理；但 `MiuixSummaryWidgets.kt` 等又另建 `SUMMARY_WIDGET_EXECUTOR` 等静态单线程池 |
| `SmsBillReceiver` / `PaymentNotificationListenerService` | 复用 `databaseWriteExecutor` / `main` + Engine 池 | 短信先占 `databaseWriteExecutor` 解析再异步进 Engine 池，PendingResult 要等 Engine 回调完成才 finish | 广播存活期被拉长；跨两层队列增加端到端弹窗延迟 |

---

## 8. 持久化与备份架构

### 8.1 Room 数据层

- **无 Repository**：UI/ViewModel/Service/Manager 直接调用 `AppDatabase.getDatabase(context).xxxDao()`。DAO 调用散落于 30+ 个类（例如 Compose 确认页 `MiuixAutoTrackConfirmScreen.kt:425-427` 直接查两次 `getAssetsByTypeSync`，与 ViewModel 的 `allAssets` 重复查同一批资产）。
- **自定义 `databaseWriteExecutor` 命名误导**：名字叫“Write”，实际被大量用于读查询、纯规则计算、指纹 SP 读写和 Room `runInTransaction`，与 Room 自带执行器并行存在。
- **索引维护膨胀**：`Transaction` 12 个索引，对高频小事务（自动记账确认保存一笔）每次都要更新多条索引页，WAL 写入量成倍增加。
- **表级 InvalidationTracker 放大**：Room 的 LiveData 以**表**为单位失效（不支持行级精确订阅）。因此任何一张小组件或弹窗查询只要返回 `transactions` 表：
  - 在 A 账本插入一笔，所有活跃的无 `ledgerId` 过滤或复杂查询（`getFilteredTransactionsByLedger` 同时涉及 `transactions` 与 `asset_accounts` 两张表）都会被标记失效重查。
  - 统计页、明细页、首页、保活服务、设置页若同时活跃（多 Activity 返回栈中），每个页多个 LiveData 订阅器同时重跑查询并生成新 List，在主线程依次分发。

### 8.2 WebDAV 同步与本地备份

- 本地手动导出 `MainActivity.exportLauncher` 在裸 `new Thread` 里先 `getAllTransactionsSync()`（全表全列）再调 `BackupManager.exportToZip`；导出 ZIP 内是把 `gson.toJson(data)` 字符串整体写入（`BackupManager.java:230-236`），同样有大字符串峰值。
- 自动上传 `uploadToWebDAV` 把 JSON 字符串→UTF-8 bytes→`ZipOutputStream(ByteArrayOutputStream)`→`toByteArray()` 全留在内存（`3297-3306`），而 `putZipBytesToWebDav` 支持 `setFixedLengthStreamingMode(zipBytes.length)` 说明完全可以改为**流式写入临时文件 ZIP 再按文件长度流式上传**，上传完删除临时文件，把 4 份内存大拷贝降为常量缓冲——这是低风险高收益的明确重构点（需要处理异常清理临时文件）。

---

## 9. 架构问题：是否需要重构、重构收益如何判断

| 候选重构方向 | 是否建议 | 性能收益来源 | 业务风险 |
| --- | --- | --- | --- |
| 抽“单次扫描共享 `PageSnapshot`（纯 Java/Kotlin 数据，不持有 AccessibilityNodeInfo）”，各渠道 Parser 与自定义规则改为消费该快照或在其上建索引 | **强烈建议（P1 核心）** | 直接砍掉每轮扫描 5~15 次重复 Binder IPC 遍历，从机制上消除节点未回收与重复 `getText` | 中：需保证文本顺序、desc/text 分离、坐标/viewId 完整，逐渠道回归准确率。可分两步走：第一步先保留 Handler 签名但加“本轮扫描级缓存的共享行/节点文本列表”，不改变 Handler 判定条件 |
| 账户识别统一到 `AssetAccountRules` + 内存账户快照缓存（DB 账户变更时失效刷新） | **强烈建议（P0/P1）** | 消除 CountDownLatch 跨池阻塞、消除每次 hint 2 次 SQL、消除双向 contains 误配 | 低~中：已有 `AssetAccountRules` 规范且被导入器验证，需用历史账户测试集做对照回归 |
| 去重收敛：以 `TransactionFingerprintStore` 为权威，废除 L3 粗键误杀、修复 L4/L5 稳定键，收紧 L6 `TransactionDedupEngine` 自动合并 | **强烈建议（P0 必修）** | 同时减少无意义 SP commit、重复 SQL 查询与队列堆积 | **高（若单改一层）/ 中低（按联动方案整体改）**：必须成组修改并加“连续两笔同额真实消费 + 跨渠道同一笔”双向回归测试 |
| 把 `SelectToSpeakService` 内的持久化/确认队列抽成独立 Manager（Service 只保留系统回调与无障碍入口），一次性拆开渠道 Handler 到独立类 | **建议渐进做，不作为第一期性能前置条件** | 改善可测试性、减少类加载与耦合；**直接性能收益有限**（JVM 加载 Service 类成本仅在首次，不会每次省很多） | 高（若一次性大搬家）→ 低（若纯剪切方法不改逻辑分小步做） |
| 引入 Hilt/Room Paging 3/多模块 Gradle 拆分 | **暂不建议** | 无直接可预期 CPU/内存收益；Paging 3 改造列表数据源才有收益，但当前首页是日历/月视图而非无限瀑布流，收益面窄 | 高（改动面大、构建配置与 CI 需调整） |
| 统一后台执行器分层（DB 写专用串行/小池 + 解析 CPU 池 + 实时弹窗优先通道） | **建议（P1）** | 消除短信解析/图片 OCR 挤占实时确认任务的队头阻塞 | 低~中：需保证原 `databaseWriteExecutor` 内调 DAO 的事务顺序语义不变（写入操作保持单线程有序即可，比 4 线程并发写 SQLite 更稳） |

**结论**：性能收益最大的架构动作是**“数据快照一次采集 + 规则/账户缓存化 + 去重与队列键统一”**，而不是换框架或分模块。

---

## 10. 文档契约与代码实现漂移清单（高风险维护隐患）

审计中发现 `AGENTS.md` 多处约定与 `fe1c3378` 真实代码不符。如果后续开发者或 AI 按 `AGENTS.md` 描述去“优化”，会直接破坏业务逻辑或做错性能假设：

| 主题 | `AGENTS.md` 中的描述 | 真实源码证据 | 风险 |
| --- | --- | --- | --- |
| 实时自动入账策略 | “`confidence >= 0.85`（且非转账/退款/不计收支/大额 >= 500 元）才静默入账 + 轻提示；0.60–0.85、< 0.60、特殊流转、大额一律直接弹确认窗” | `AutoAccountingEngine.java:529-553`：产品规则注释“自动识别（实时入口：无障碍/截图/短信/小爱等）只负责给出建议，一律弹出确认窗由用户决定是否入账，绝不静默落库”；`realtimeConfirm` 时即使 `AUTO_POST` 也转 `CONFIRM_POPUP`（仅 `!req.realtime` 的非实时草稿/导入路径走 565 行 `AUTO_POSTED`）；`SelectToSpeakService.java:1149` 残留旧常量 `SILENT_AUTO_POST_MAX_AMOUNT = 500d`（注释写“仍进入待确认收件箱人工确认”，且该队列早已下线，属失效死代码/注释） | 极高：若有人按旧文档给实时引擎加“≥0.85 静默入账”，会违反用户“每笔必须保留确认弹窗”的红线。本次优化方案严格以真实代码的“实时一律确认”为保护基线 |
| 待确认队列 | 部分段落提到“仍进入待确认收件箱”，又有段落注明 `PendingAutoTrackStore` 已于 2026-12-18 下线 | 代码中不存在 `PendingAutoTrackStore`，当前弹窗排队队列是 `AutoTrackConfirmQueue`（上限 100，`SelectToSpeakService.PENDING_CONFIRM_QUEUE`）+ `AutoTrackConfirmState` 草稿 | 容易混淆“待确认队列（弹窗排队）”与已下线的“待确认账单（静默入库前暂存）” |
| 资产账户识别 | “资产账户识别统一走 `recognition/AssetAccountRules.java`…禁止无脑双向 contains” | `AssetAccountRules` 仅在 `WeChatAlipayStatementImporter`、`UniversalBookkeepingImporter` 共 4 处被调用；自动记账主决策 `DecisionEngine.resolveAsset` 走 `AutoAssetManager.matchAsset`（`AutoAssetManager.java:133` 正是 `text.contains(asset.name) || asset.name.contains(text)` 双向 contains） | 高：规范未落地到核心链路，按文档以为主链已规范而跳过测试 |
| 支付方式/卡名规范 | 银行卡保留卡名与尾号 `(1234)` 等 | 仅账单导入器使用；`AutoAssetManager` 用双向 contains 匹配 `asset.name` | 支付方式错配风险（如“余额”误配“余额宝”类场景） |
| 导入去重方法 | 提到 `SettingsActivity.isDuplicateTransaction`、`RemarkText.stripOrderNo` | 全仓 Grep `isDuplicateTransaction(` **0 结果**；当前导入去重类为 `util/TransactionImportDedup.java` 的 `Index`（分桶 Map O(1)），SettingsActivity 第 481–489 行调用它 | 文档指引的符号已不存在 |
| 周期记账频率 | `AGENTS.md` 未写频率，但 `RecurringTransactionWorker` 类注释（12 行）写“每天定时检查” | `MyApplication.java:213` 实际 WorkManager 间隔为 `1, TimeUnit.HOURS`（每小时一次） | 注释与实现不一致 |
| `PaymentVisitTracker.markEntryPageSeen` | “命中敏感页/入口页时 `markEntryPageSeen`” | 全仓 Grep 仅 `SelectToSpeakService.java:408` 敏感页分支一处调用；普通收银台确认页（未命中密码/敏感词）不会触发，visitId 依赖 TTL 或敏感页才刷新 | 理解 visitTag 稳定性时若误以为确认页会刷新 visitId，会误判同页抑制窗口 |
