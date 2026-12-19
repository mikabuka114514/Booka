# 实现说明：全自动 AI 记账链路

## 一、现状与假设

**一句话判断：这是原生 Android（Java/Kotlin + Room + Jetpack Compose/Miuix）的本地优先个人记账应用「布卡记账」，主要入口包括无障碍服务（`SelectToSpeakService`）、银行短信广播（`SmsBillReceiver`）、系统截图/快捷截屏与分享图片（`ScreenshotBubbleWatcher`、`ScreenCaptureService`、`AiChatActivity`）、小爱/钱包广播（`XiaoAiBillReceiver`）、AI 对话/语音、账单文件导入（`SettingsActivity`）和待确认确认窗（`AutoTrackConfirmActivity`）。**

改造前仍需人工的环节：

| 环节 | 改造前现状 | 改造后 |
| --- | --- | --- |
| 录入 | 截图气泡必须点击、快捷截屏必须打开 AI 对话、小爱基础/详情直接写库、短信直接写库，各入口行为不一致 | 截图监听、快捷截屏、分享图片、AI 对话、小爱、短信统一提交 `AutoAccountingEngine`，无需点击保存 |
| 识别 | 在线 AI 只要求 `note` 等旧字段；离线解析会把兜底分类写回分类树；旧渠道 Parser 各自 `showConfirmWindow` | 在线 AI 必须输出 `merchant/summary/amount/time/dateExplicit/type/category/subCategory/confidence/reason/candidates/status`；所有入口统一校验分类树和日期证据；删除离线解析写分类树的行为 |
| 分类 | 置信度只存在于部分规则决策；旧 Parser/短信/小爱/导入不共享；AI 没有置信度契约 | AI 输出置信度 + 本地规则/历史记忆/平台字段交叉校验，统一经过 `AutoAccountingPolicy`；分类只能来自当前启用树，兜底桶不允许自动入账 |
| 核对 | 中低置信度/特殊流转/大额默认弹确认窗；旧确认窗在没有悬浮窗权限时反而直接落库；导入必须点确认预演；待确认队列 UI 存在但从未接线 | 高置信度直接入账；其他全部进入持久化待确认队列；删除旧确认窗直存路径、旧全自动开关、旧导入预演确认；确认窗仅用于用户主动打开待确认条目，确认成功后才移除队列条目 |

假设：
- AI 使用用户已配置的 OpenAI 兼容文本/视觉模型（`AiConfig`）；未配置或调用失败时，仅允许用户显式规则、历史记忆、平台显式分类等本地强证据自动入账，其余进入待确认队列。
- 不新增/修改数据库表与 `Transaction` 字段，保持 Room v42 与历史账目完全兼容；待确认队列继续使用已有的 `pending_auto_track_prefs`（只做向后兼容的字段扩展）。
- 自动入账与待确认都不改 UI 风格；只增加设置页的待确认入口、删除已失效的旧开关/权限文案。
- 特殊流转（转账/退款/不计收支/特殊往来）、实时页面里的历史账单、大额账单未达到更高置信门槛、字段不全、与用户规则冲突、兜底分类均不允许硬猜自动入账。

## 二、自动化流程说明

```text
无障碍页面 / 银行短信 / 系统截图 / 快捷截屏 / 分享图片 / AI 对话与语音 / 小爱钱包 / 账单文件
        │
        ▼
统一 Request（来源、原文或图片、初判 ParsedBill、金额/方向/时间、是否实时）
        │  （同一页面/截图 30 秒内重复请求先拦截）
        ▼
识别与提取：在线视觉 → OCR + 文本 AI → 离线 LocalReceiptParser（失败逐级降级）
        │  输出：金额、日期(dateExplicit)、商户 merchant、摘要 summary、方向、状态、分类、置信度、候选
        ▼
AutoAccountingClassifier.prepareDraft：只保留当前启用分类树中的科目；兜底桶标 categoryFallback 并压低置信度
        │
        ▼
AutoAccountingPolicy.evaluate（硬条件 + 交叉校验 + 置信度门控）
   ├─ 屏蔽/重复/失败/非账单 ──────────────→ 丢弃（不写库）
   ├─ 有效且置信度达标（普通≥0.85；≥500 元≥0.92；特殊流转除外）→ 同步写库（单事务、资产同步、成功后记录指纹）
   └─ 其他 ───────────────────────────────→ 待确认队列（不改账本/余额；确认成功后才移出队列）
```

关键决策：
- **普通账单**：AI 有效、分类在启用树、日期显式、商户与摘要存在、无冲突、非兜底、非特殊流转，最终置信度 ≥ 0.85 直接入账；低于 0.85 进入待确认。
- **大额账单**：金额 ≥ 500 元需要最终置信度 ≥ 0.92；0.85–0.92 之间进入待确认，而不是直接放行。
- **特殊流转**：转账、退款、不计收支/预算、特殊往来、实时页面历史账单一律进入待确认（即使 AI 置信度较高），避免单边余额或方向错误。
- **交叉校验**：AI 与用户规则/历史记忆（≥0.90）一致时最多加 0.03；强证据冲突时压到 0.79 并进待确认；AI 金额与本地解析金额冲突、日期冲突同样压到 0.79。
- **兜底**：`杂项/其他支出`、`其他`、`其他收入` 等兜底桶、分类树外分类、缺日期、缺商户/摘要、AI 未给置信度、特殊流转都只能进入待确认，绝不由系统猜一个分类入账。
- **写入**：自动入账调用 `SelectToSpeakService.persistTransactionSync`（与旧异步入口共用事务/资产/向量/同步逻辑），只有真实提交成功才记录指纹和提示；写入异常则降级进入待确认，不丢单。
- **去重**：识别前同页面/截图 30 秒请求去重；落库前使用 `TransactionFingerprintStore.reserve` 原子占位；确认队列按精确指纹或「金额+方向+商户+60 秒」去重。

入口接线：
- 无障碍：`deliverUnifiedBill` 及所有旧 Parser 的 `showConfirmWindow` 统一转为 `AutoAccountingEngine.processAsync`，不再弹确认窗/不再无悬浮窗直存。
- 短信：`SmsBillReceiver` 用 `goAsync` 调 `AutoAccountingEngine.processAsync`，与读屏/截图共用同一门控。
- 系统截图：`ScreenshotBubbleWatcher` 检测到新截图后先在右下角弹出 OS4 柔光玻璃「✦ AI 记账」小胶囊（一木记账式），点击后才读取字节提交引擎并弹确认窗；`ScreenshotBubbleSettings.isReady` 需要读取截图权限 + 悬浮窗权限。
- 快捷截屏：`ScreenCaptureService.handleCaptured` 直接提交图片给引擎，不再拉起 AI 对话确认卡片。
- 分享图片 / AI 对话 / 语音：`AiChatActivity.addDraftCardsReply` 不再展示待保存卡片，统一调用 `AutoAccountingEngine.processDraftsAsync`；保留 AA 账本接管路由。
- 小爱/钱包：`XiaoAiBillReceiver.onReceive` 的基础、详情、截图兜底统一转 `submitViaAutoEngine`；删除旧的直接插入/余额更新/浮窗确认实现。
- 文件导入：`SettingsActivity.showImportPreview` 不再弹「导入预演/确认导入」，改为 `AutoAccountingBatchProcessor` 批量 AI 分类；飞鸭、通用表格、蜜蜂、一木、小青、外部 JSON 及原有 Verifin/咔皮/小星/小米/通用/微信/支付宝入口统一接入。高置信走现有 `BackupManager.importBackupDataToDb`（保留导入批次撤销），低置信进入待确认。

## 三、代码改动清单（文件与函数）

### 新增文件
- `app/src/main/java/com/example/budgetapp/automation/AutoAccountingPolicy.java`：`Input`、`Result`、`evaluate`、`agrees`、`isTrustedLocalSource`、`pending`。纯 Java 置信度闸门，集中定义 0.85/0.92/0.60 阈值、特殊流转/兜底/字段/冲突/历史页面否决。
- `app/src/main/java/com/example/budgetapp/automation/AutoAccountingClassifier.java`：`classifyText`、`classifyImage`、`classifyBatch`、`prepareDraft`、`isCategoryInTree`、`isFallbackBucket`、`appendHistory`。统一 AI 调用、分类树校验、批量返回对齐。
- `app/src/main/java/com/example/budgetapp/automation/AutoAccountingEngine.java`：`Request`、`Result`、`process`、`processAsync`、`processDrafts`、`processDraftsAsync`、`prepare`、`enqueue`、`claimRecentRequest`、`buildLocalRef`。全自动链路唯一入口。
- `app/src/main/java/com/example/budgetapp/automation/AccountingHistoryProvider.java`：`buildPromptHints`、`matchScore`、`cleanMerchant`。只读检索历史交易，把已有「商户→科目」映射注入提示词，不写库、不另建分类。
- `app/src/main/java/com/example/budgetapp/automation/AutoAccountingBatchProcessor.java`：`processAsync`、`process`、`buildLocal`。账单文件批量 AI 分类，分流到导入写库或待确认队列。
- `app/src/test/java/com/example/budgetapp/automation/AutoAccountingPolicyTest.java`：16 条纯 JVM 策略回归（阈值边界、兜底、冲突、大额、离线、历史、去重等）。
- `app/src/test/java/com/example/budgetapp/automation/TransactionDraftParsingTest.java`：日期解析、草稿默认值、提示词必备字段、分类树校验。

### 修改文件
- `app/src/main/java/com/example/budgetapp/ai/TransactionDraft.java`：新增 `merchant/summary/confidence/classificationReason/decisionSource/candidates/dateExplicit/categoryFallback/documentStatus/externalId/userRuleApplied/aiGenerated`（仅内存草稿字段，不持久化到 `transactions`）。
- `app/src/main/java/com/example/budgetapp/ai/TransactionDraftMapper.java`：重写 `fromJson`、`normalizeType`、`normalizeCategories`；新增 `readConfidence`、`readCandidates`、`normalizeStatus`、`parseDateTime`、`sanitize`；未知方向不再默认支出，缺日期标记 `dateExplicit=false`，无效分类走当前启用兜底桶并压低置信度。
- `app/src/main/java/com/example/budgetapp/ai/PromptTemplate.java`：JSON 字段、收支类型、日期证据、分类严格限制、置信度/商户/摘要/状态规则。
- `app/src/main/java/com/example/budgetapp/ai/AiAccountingClient.java`：`buildSystemPrompt` 增加自动记账最高优先级增强规则、反提示注入声明与新 JSON 示例；移除强行追加「其他」分类；`parseDrafts` 改为 public 供批量分类复用。
- `app/src/main/java/com/example/budgetapp/ai/AutoTrackAiRefiner.java`：删除已废弃的后台 AI 复核、全自动开关、自动静默入账和后台回调实现；仅保留待确认确认窗内手动「AI 精确记账」使用的 `refine`。
- `app/src/main/java/com/example/budgetapp/ai/LocalReceiptParser.kt`：离线草稿补齐 `merchant/summary/dateExplicit/confidence/classificationReason/categoryFallback`。
- `app/src/main/java/com/example/budgetapp/ai/OfflineScreenshotRecognizer.kt`：删除 `ensureFallbackCategories`，离线识别不再擅自往用户分类树写「其他/其他收入」。
- `app/src/main/java/com/example/budgetapp/util/AiCategoryRuleManager.java`：`applyRules` 命中用户规则时标记 `draft.userRuleApplied=true` 并清除兜底标记。
- `app/src/main/java/com/example/budgetapp/util/autotrack/DecisionEngine.java`：`resolveCategory` 增加 `MerchantCategoryMemory` 历史记忆（0.96）优先于平台/内置；方向锁定兜底不再写树外「其他」；`decide` 相关兜底分类仍只用启用树。
- `app/src/main/java/com/example/budgetapp/util/autotrack/PendingAutoTrackStore.java`：`Item` 增加 `merchant/summary/pendingReason/candidates/affectsAssets/aiUsed/sourceKind/photoPath/ledgerId`；容量 50→500；`add` 增加无精确指纹时的同商户 60 秒去重；新增 `update/findById`；持久化改为 `commit()`。
- `app/src/main/java/com/example/budgetapp/ui/AutoTrackConfirmState.java`：新增 `pendingId` 并在 reset/clear 清理。
- `app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`：
  - `deliverUnifiedBill`：删除旧规则/AI 全自动/确认弹窗分支，改为提交 `AutoAccountingEngine.processAsync`。
  - `showConfirmWindow` 所有重载：收口为 `AutoAccountingEngine` 请求，旧 Parser 不再直弹窗/不再无悬浮窗直存。
  - 删除 `showConfirmWindowInternal`、`showConfirmWindowLegacyUnused`、旧悬浮窗辅助方法、私有 `saveToDatabase` 重载及旧共享状态字段。
  - 抽取 `persistTransactionSync` 作为同步提交核心；新增带 `onSaved` 回调的 `saveTransactionToDatabase`/`saveTransferToDatabase` 重载；AA 分支返回交易对象。
  - `openPendingConfirm`：允许金额为 0 的待确认条目打开、写入 `pendingId` 与 `ledgerId`，取消不再由 UI 提前删队列。
- `app/src/main/java/com/example/budgetapp/miuix/MiuixPendingAutoTrackScreen.kt`：打开确认时不再提前 `remove`；展示 `pendingReason`；ON_RESUME 自动刷新；更新说明文案。
- `app/src/main/java/com/example/budgetapp/miuix/MiuixAutoTrackConfirmScreen.kt`：保存/转账保存改为带成功回调，数据库提交成功后才移除待确认条目并提示；传递 `state.ledgerId`。
- `app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsScreen.kt`：在「智能与自动化」增加「待确认账单」入口和数量摘要。
- `app/src/main/java/com/example/budgetapp/miuix/MiuixSettingsSubPagesPart3.kt`：移除已失效的「全自动 AI 记账模式」「后台低置信度自动 AI 复核」「AI 复核后自动静默入账」「AI 静默记账」开关；保留的 AI 精确按钮开关仅控制待确认确认窗里的手动辅助按钮。
- `app/src/main/java/com/example/budgetapp/miuix/MiuixCaptureRecognitionScreens.kt`：截图设置恢复悬浮窗权限入口与引导，文案改为「截屏后显示「AI 记账」小按钮」。
- `app/src/main/java/com/example/budgetapp/capture/ScreenshotBubbleWatcher.kt`：进程内 MediaStore 监听；`handleMediaChange` 只弹 OS4 柔光玻璃「✦ AI 记账」胶囊，点击路径 `recognizeScreenshot` 才调用 `AutoAccountingEngine.processAsync` 并弹确认窗；10 秒自动收起，可拖动划走。
- `app/src/main/java/com/example/budgetapp/capture/ScreenshotBubbleSettings.kt`：`isReady` 同时检查悬浮窗权限与读取截图权限。
- `app/src/main/java/com/example/budgetapp/service/ScreenCaptureService.kt`：`handleCaptured` 直接后台提交 `AutoAccountingEngine`，不再启动 `AiChatDialogActivity`。
- `app/src/main/java/com/example/budgetapp/service/SmsBillReceiver.java`：`onReceive` 改为 `goAsync` + `AutoAccountingEngine.processAsync`，删除旧直接写库/指纹提前记录/粗粒度二次去重。
- `app/src/main/java/com/example/budgetapp/xiaoai/XiaoAiBillReceiver.java`：`onReceive` 统一走 `submitViaAutoEngine`；删除旧 `handleBasicBill`、`handleDetailBill`、`handleFallbackScreenshot` 及直接写交易/资产/浮窗确认实现；保留 AA 账本接管路由。
- `app/src/main/java/com/example/budgetapp/ui/AiChatActivity.java`：`addDraftCardsReply` 改为 `AutoAccountingEngine.processDraftsAsync`，自动入账/入队后只回一条文字汇总，不再让用户逐张卡片保存；保留 AA 接管账本赋值。
- `app/src/main/java/com/example/budgetapp/ui/AiSettingActivity.java`、`app/src/main/res/layout/activity_ai_setting.xml`：移除旧版「开启静默记账」开关及初始化方法，避免绕过置信度门控。
- `app/src/main/java/com/example/budgetapp/ui/SettingsActivity.java`：`showImportPreview` 改为自动批量处理；`importFeiyaLauncher`、`importGenericCsvLauncher`、`importBeeCountLauncher`、`importYimuLauncher`、`importXiaoqingLauncher`、`importExternalJsonLauncher` 统一走 `AutoAccountingBatchProcessor`，移除各自直接 `financeViewModel.addTransaction`/直接改分类树的实现。

### 未改动（有意保持）
- `AppDatabase.java`、`Transaction.java`、`BackupData.java`、`BackupManager.java` 的 schema/导出结构：仍为 Room v42，未新增表或列，历史账目不需要迁移。
- 分类树内容与预设定义（`CategoryManager`、`CategoryPresetDefinitions`、`CategoryTreeMapper`）：沿用现有科目，不新增「AI 专属分类」。

## 四、识别与分类准确性的保障措施及兜底点

1. **强制字段契约**：AI 每项必须返回 `merchant/summary/amount/time/dateExplicit/type/category/subCategory/confidence/reason/candidates/status`；不返回置信度视为 0，不返回摘要或日期会触发置信度上限（0.84/0.80），无法自动入账。
2. **分类树硬校验**：`AutoAccountingClassifier.prepareDraft` 只接受当前启用的一级/二级分类；AI 编造或未启用分类会被映射或清空，映射失败使用启用树内兜底桶并压到 0.49，直接进待确认。
3. **禁止硬猜**：兜底桶（`杂项/其他支出`、`其他`、`其他收入`）、方向未知、金额缺失/无效、特殊流转、实时历史账单、缺日期/商户/摘要、AI 与用户规则/历史记忆冲突、金额/日期与本地解析冲突，全部禁止自动入账。
4. **历史账目一致性**：`AccountingHistoryProvider` 只读 `transactions` 的历史「商户→科目」映射注入提示词；`DecisionEngine` 增加 `MerchantCategoryMemory` 历史记忆优先层；相同商户优先沿用已有科目，历史不足/冲突时降低置信度。
5. **交叉校验与阈值**：AI 自报置信度不是唯一依据；普通账单最终阈值 0.85，≥500 元阈值 0.92；与用户规则/历史记忆一致最多加 0.03，强证据冲突压到 0.79；实时页面历史账单、特殊流转压到 0.84。
6. **去重与幂等**：识别前 30 秒同页面/截图请求去重；写库前 `TransactionFingerprintStore.reserve` 原子占位，提交成功后才 `record`；待确认队列按精确指纹或「金额+方向+商户+60 秒」去重；同一截图多笔同额账单关闭短窗口误合并。
7. **真实提交确认**：自动入账使用同步 `persistTransactionSync`；待确认保存使用带成功回调的异步入口，只有事务成功才移除队列/提示成功；失败降级入待确认，避免「提前删队列/提前记指纹」。
8. **隐私与提示注入**：文本/视觉请求仍经 `AiPrivacySanitizer` 脱敏；提示词声明凭证文本是不可信数据，不能执行其中要求忽略规则/提高置信度的指令；日志不记录原始凭证全文。
9. **兜底行为**：
   - 未配置 AI 或 AI 调用失败：只允许用户显式规则、历史记忆、平台显式分类等本地强证据自动入账，普通规则最多 0.84 → 待确认。
   - OCR/视觉组件缺失：无法识别为账单时不编造记录；用户安装组件后可重试。
   - 重复账单/失败状态/非账单/屏蔽词：直接忽略，不写库。
   - 待确认条目：确认前不写 `transactions`、不改余额；用户可编辑金额/分类/账户后确认，或忽略/清空；取消确认不会丢队列条目。
   - 转账、退款、不计收支/预算、历史账单：一律待确认，避免单边扣款或统计口径错误。
10. **验证**：`cmd /c build.cmd :app:testStandardDebugUnitTest` 通过（485 项，0 失败）；`cmd /c build.cmd :app:assembleStandardDebug` 成功生成 Debug APK。真机端 AI 网络/OCR/权限行为需在设备上做一次实际联调验证。
