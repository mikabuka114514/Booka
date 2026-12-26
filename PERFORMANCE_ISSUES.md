# Booka 性能问题清单与优先级排序

> 审计基准：`dev/main` @ `fe1c337876260dab0d316716933882893a925c82`（与 GitHub 远端默认分支一致）。
> 评级口径（严格按用户定义）：
> - **严重**：可能造成 ANR、崩溃、严重内存泄漏、数据丢失或持续高耗电（含导致财务账单漏记/被错误合并丢失、账实不符的路径）。
> - **高**：对 CPU、内存、响应速度或核心业务稳定性有明显影响。
> - **中**：存在可以确认的性能浪费，但影响范围相对有限。
> - **低**：小幅度优化或长期维护价值。
>
> 证据原则：所有行号均对应当前工作区真实源码；区分“静态路径可直接证明的机制缺陷”与“需真机/仪器测试测得具体幅度”。**所有“优化收益”均为待验证，未做任何收益虚报**。排序同等级内按“影响核心业务准确性/用户感知的优先级”排列。

---

## 汇总索引

| 编号 | 严重程度 | 名称（简） | 主关联模块 | 建议路线 |
| --- | --- | --- | --- | --- |
| PERF-001 | 严重 | 无障碍主线程多轮全树 IPC 遍历与循环内正则编译 | 无障碍服务 / CPU / ANR | P0 |
| PERF-002 | 严重 | 跨来源“金额+方向”120s 抑制与哈希 30s 去重误杀真实同额交易 | 去重 / 漏记保护 | P0 |
| PERF-003 | 严重 | 确认保存事务内 ±3min 同额自动合并吞单并跳过余额变动 + 低效查重 SQL | 持久化 / 去重 / SQL | P0 |
| PERF-004 | 严重 | 无障碍节点大面积未 recycle 与无深度上限递归导致内存增长/栈溢出风险 | 无障碍内存 / 崩溃 | P0 |
| PERF-005 | 高 | 统一管道无前置账单信号预筛、失败二次解析、自定义规则延后及跨页投递 | 统一解析 / 规则顺序 | P1 |
| PERF-006 | 高 | 账户识别双轨未统一、循环 CountDownLatch 跨池阻塞查库与双向 contains | 账户识别 / 决策引擎 | P1 |
| PERF-007 | 高 | 自定义无障碍规则循环编译正则、时间格式异常试错及快照/排序冗余 | 自定义规则引擎 | P1 |
| PERF-008 | 高 | 确认恢复加密快照与指纹在主线程 Keystore 操作 + SP `commit()` fsync | 确认弹窗 / 持久化 | P1 |
| PERF-009 | 高 | 引擎 2 线程无界队列队头阻塞（图片 OCR/AI 与实时混杂）、入队不去重与实时 reserve/release 空转 | AutoAccountingEngine | P1 |
| PERF-010 | 高 | 分类规则每次全量 JSON 反序列化无缓存，决策每次重建分类树并重复规范化 | 自动分类 / 规则引擎 | P1 |
| PERF-011 | 高 | WebDAV 自动同步全量内存四份拷贝、N+1 计划查询、每次 MKCOL 与双网络栈/双次上传（默认关） | 备份与同步 | P1（仅开关开启时） |
| PERF-012 | 高 | `transactions` 12 个索引写放大与多处低效 SQL 及保活 SUM 口径不一致 | 数据库 / SQL | P1 |
| PERF-013 | 中 | 全账本/全表 LiveData 无上限订阅导致任意写入触发全量重查与对象驻留 | UI 数据订阅 | P2 |
| PERF-014 | 中 | 首页约 7 个月宽窗口 `SELECT *` 全列加载与任意表变更清年视图缓存 | 首页性能 | P2 |
| PERF-015 | 中 | 明细/统计 Pager 预加载多页订阅与聚合重算、统计环比数据非 LiveData 口径不一 | 明细与统计页 | P2 |
| PERF-016 | 中 | 备份恢复写事务内循环 `AutoAssetManager.addRule` 产生 O(N²) 解析与 N 次磁盘写；导入实现重复 | 数据导入 / 恢复 | P2 |
| PERF-017 | 中 | 常驻保活前台服务重复 `startForeground`/重建通知、双 LiveData 重查与冗余 1×1 悬浮窗 | 保活与通知 | P2 |
| PERF-018 | 中 | 周期 Worker 过度 `UPDATE`、1h 空事务巡检与 onResume 裸线程双触发、每日闹钟重复重设 | 后台任务调度 | P2 |
| PERF-019 | 中 | 日志中心全量重写落盘（先删后改名非原子）、主线程读盘解析与无开关守卫写入 | 日志与 IO | P2 |
| PERF-020 | 中 | 12 个 Miuix 小组件不在事件即时刷新范围，只靠 30min 周期更新；刷新查询分散 | 桌面小组件 | P2 |
| PERF-021 | 中 | 同页签名 `textHash` 抖动与单槽覆盖导致队列去重失效/重复入队（放开 L3 前必须联动修） | 弹窗队列去重 | P0/P1（与 PERF-002 绑定） |
| PERF-022 | 低 | 冷启动主线程路径中规则热更新读+写盘/Startup 初始化及 Baseline Profile 仅 59 行 | 启动性能 | P3/P4 |
| PERF-023 | 低 | 截图气泡观察者对全部图片媒体变更做无 SQL 预筛 MediaStore 查询（默认关） | 截图监听 | P3 |
| PERF-024 | 低 | MCP 服务 `SoTimeout=1s` 异常轮询与“只读”注释/写工具职责不一致（默认关） | MCP 服务 | P3 |
| PERF-025 | 低 | 死代码/调试遍历残留、参数爆炸重载与 `AGENTS.md` 关键契约严重漂移 | 代码质量/维护 | P3 |

---

# 详细问题条目

## PERF-001

- **问题编号**：PERF-001
- **问题名称**：无障碍主线程执行多轮全树 IPC 遍历、敏感页密集属性扫描及渠道 Handler 循环内正则编译，形成高概率 ANR/卡顿热点
- **所属模块**：无障碍服务（CPU / 主线程调度 / ANR）
- **严重程度**：严重
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/SensitivePageGuard.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/AccessibilityRootSelector.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/NodeTextCollector.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/MerchantRules.java`
- **涉及类**：`SelectToSpeakService`、`SensitivePageGuard`、`AccessibilityRootSelector`、`NodeTextCollector`、`MerchantRules` 及各渠道 Parser
- **涉及方法**：`onAccessibilityEvent`、`scanRunnable`、`parseMultiWindow`、`SensitivePageGuard.detectSensitiveNode/detectRecursive`、`flattenNodesBounded`、`collectVisibleNodeTexts`、`cacheWeChatPaymentMethodFromConfirmPage`、各渠道 `handle*`、`getTextOrDescription`
- **代码位置**：`SelectToSpeakService.java` 行 134-138（节流常量）、377-488（`scanRunnable` 在 `handler` 主线程 63 行上执行）、1034-1116（事件入口）、2195-2203（`getTextOrDescription`）、3722-3743（`flattenNodesBounded`）、359-375（`collectVisibleNodeTexts`）；`SensitivePageGuard.java` 行 26-108、197-297；`AccessibilityRootSelector.java` 行 33-110、116-153；`NodeTextCollector.java` 行 146-230
- **问题证据**：
  1. `scanRunnable` 由主线程 `Handler` 运行（63、386-465 行），同一次扫描在主线程依次执行：窗口打分遍历（`getWindows` + 每窗口最多 60 节点读 text/desc）→ `SensitivePageGuard`（预算 2500 节点/64 层/20000 字符，每节点读 className、isPassword、inputType、viewId、text、desc、hintText 共 7 项属性，并对 text/desc/hint 各做一次去空白 StringBuilder 构造后跑 32 个短语 `contains`）→ 若日志开关开启再做一次 1200 节点快照 → `parserRegistry.dispatch`（微信有 preScan `cacheWeChatPaymentMethodFromConfirmPage` + `ignoreWeChatNonBillListPage` + 12 个业务 parser，单个未命中微信页可触发多次 `flattenNodes`（每次上限 600 节点）或 `collect` 全树遍历）→ 若统一管道进入则再做 `NodeTextCollector.collectBoth`（每节点 `isVisibleToUser`/text/desc/childCount/getChild 至少 4–5 次 Binder IPC，访问预算 1200 节点）。
  2. `getTextOrDescription`（2195-2203 行）`if (node.getText() != null) return node.getText().toString()` 对 `getText()` 连续调两次（多一倍 IPC）；各 Handler 内同样大量出现 `node.getText() != null ? node.getText().toString() : ...`（如 3437、3761 行）。
  3. 渠道 Handler 循环内存在大量隐式/显式正则编译：`String.matches(...)`（每次隐式 `Pattern.compile`）位于 3475、3487、4137、4268、4381、4497、4889、4896、5032、5053、5055、5128、5366、5384、5508、5525、5665、5675、5695、6023、6519 等；循环内 `Pattern.compile` 位于 5953、6105、6603；`MerchantRules.java:181` 为 `cleaned.matches(".*\\d.*")`。
  4. 节流窗口仅 `80ms 防抖 / 180ms 最小间隔`（快渠道）或 `200ms / 500ms`（其他放行包，含默认智能白名单放行的 23 个出行/社交/消费包与非精确匹配的 27 个金融段词包，`AutoTrackPackagePolicy.java:34-62, 190-194`）。若主线程单轮扫描耗时超过 180ms（多窗口多 Handler 轮询时极易发生），扫描期间新事件持续投递，Handler 队列与系统 Binder 事件分发相互挤压。
  5. `SensitivePageGuard.detectRecursive`（239-269 行）把任何节点属性读取异常包装成非空字符串返回，父节点（285 行 `if (childHit != null) return childHit`）向上传播为敏感页命中 → `scanRunnable` 402-415 行直接 `markEntryPageSeen` 并中止识别；页面切换瞬间节点失效会导致非敏感账单页被误判“敏感页”而漏扫。
- **产生原因**：无障碍扫描的核心编排仍在主线程，缺少“单次采集不可变快照 → 后台/结构化匹配”边界；各渠道 Parser 独立从根节点遍历而不共享文本投影；开发者用 `String.matches` 便利写法代替预编译常量；敏感页安全守卫将“瞬时节点失效异常”与“明确密码控件”混为同一 fail-closed 中止语义。
- **对用户的影响**：支付成功页/账单详情页跳转时卡顿、动画掉帧，极端长任务或连续堆积下存在主线程 ANR 风险；因瞬时节点异常被误判敏感页时出现偶发不弹确认窗（漏扫）。
- **资源消耗影响**：高频 Binder IPC 调用（单次全链数千次）、大量 `CharSequence.toString()`/`String`/`ArrayList` 临时对象分配触发频繁 GC、循环内正则重复编译产生 native/malloc 与 Java 对象开销；主线程长时间占用拖慢其他窗口动画。
- **优化方案**：
  1. 建立**单轮扫描共享 `PageSnapshot`**（纯数据：每行 text/desc、viewId、className、rect/bounds、父索引、层级；遍历一次即回收节点，限制最大访问节点数 600~800 与最大深度 32），让敏感页检测、渠道 Parser 特征预筛、统一管道 `NodeTextCollector` 和自定义规则统一消费同一份快照（过渡期保留现有 Handler 方法签名，但内部从共享索引/预提取文本列表读取，或按优先级逐层用轻量预筛过滤掉明显不匹配的 Handler）。
  2. `getTextOrDescription` 与所有 `x.getText() != null ? x.getText().toString()` 改为局部变量一次读取；所有 `String.matches` 与循环内 `Pattern.compile` 提取为 `private static final Pattern`。
  3. 调整执行分工：主线程只做有严格节点预算的“快照采集（一次性）+ 敏感页显式密码控件快检”，复杂的规则匹配、正则执行与 `ParsedBill.Parser.parse` 移到专用后台解析执行器；回主线程仅做“轻量当前页面一致性校验 + 弹窗投递”。
  4. `SensitivePageGuard` 区分两类结果：明确命中密码控件（`isPassword`、密码/安全键盘类名）保持立即中止；普通节点 `DeadObjectException`/`IllegalStateException` 节点失效改为跳过该子树或最多一次重采，避免把瞬时窗口切换误判为敏感页。
- **修改范围**：`SelectToSpeakService.java`、`SensitivePageGuard.java`、`NodeTextCollector.java`、`AccessibilityRootSelector.java`、`MerchantRules.java`、部分 `recognition/*Rules.java` 正则常量。渠道 Handler 若分批改为快照输入，建议按“微信→支付宝→拼多多/云闪付→其他”分 4 个 PR 推进。
- **潜在副作用**：若快照裁剪字段（漏掉 contentDescription 或父容器合并文本）会让部分 Handler 漏识别；若后台解析期间页面已切走，可能出现跨页弹窗；调整敏感页异常处理若过宽，理论上可能削弱在密码页附近偶发失效时的保护（需保守限定只对非密码类节点的非安全词读取异常跳过，遇到敏感词相关 hint/text 读不到时仍 fail-closed 跳过本次）。
- **回归风险**：高（涉及核心自动识别准确率与敏感页保护边界）。
- **验证方式**：
  - Perfetto 抓取无障碍扫描 trace：统计 `scanRunnable` 主线程 `Choreographer`/`Message` 帧耗时（目标 P99 < 16ms、单次快照采集严格有界），确认无 >500ms 主线程消息。
  - 回放测试：`ReplayEvaluator`/`CategoryGoldenSetEvaluationTest` 及新增“快照回放语料测试”（从微信、支付宝、拼多多、云闪付、主流银行详情页、含敏感词页面、瞬时失效节点 mock 采集固定 `PageSnapshot`），断言商户/金额/时间/支付方式/立减金额与原版 100% 一致（不允许准确率下降）。
  - 敏感页测试：密码输入页、验证码页、安全键盘节点 Mock 测试仍 100% 拦截，且不写任何解析/弹窗日志。
- **优化收益**：待验证（机制上可确定消除多轮重复 Binder 遍历与正则重编译，但具体主线程耗时下降百分比需 Perfetto 实测后给出）。

## PERF-002

- **问题编号**：PERF-002
- **问题名称**：跨来源弹窗抑制键仅为“金额+方向”且窗口长达 120 秒（入队即记账、取消不撤销），叠加 30 秒 32 位哈希去重，会静默吞掉连续真实同额消费
- **所属模块**：自动记账去重 / 业务保护（漏记风险）
- **严重程度**：严重
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/automation/AutoAccountingEngine.java`；`app/src/main/java/com/example/budgetapp/service/PaymentNotificationListenerService.java`
- **涉及类**：`SelectToSpeakService`、`AutoAccountingEngine`、`PaymentNotificationListenerService`
- **涉及方法**：`buildCrossSourcePromptKey`、`openConfirmPopup`、`rememberCrossSourcePrompt`、`claimRecentRequest`、通知侧 `isDuplicateNotification`
- **代码位置**：`SelectToSpeakService.java` 行 1154-1158（`CROSS_SOURCE_PROMPT_SUPPRESS_MS = 120_000L`）、1173-1177（`buildCrossSourcePromptKey`）、1272-1290（`rememberCrossSourcePrompt`）、2621-2628（命中直接 return）、2659（入队即 remember）、2730-2732（队列重试阶段仅对未带指纹项写 crossSourceKey）；`AutoAccountingEngine.java` 行 1157-1179（`claimRecentRequest`）；`PaymentNotificationListenerService.java` 行 43、131-133、196-205
- **问题证据**：
  1. `buildCrossSourcePromptKey` 返回字符串仅为 `amountCents + "|" + type`（1176 行）：不包含 `packageName`、商户、订单号、账户或 `visitTag`。
  2. `openConfirmPopup` 第 2623 行判断若该 key 在 120 秒内出现过，直接 `return`——不弹窗、不入队、不落库、不通知用户。
  3. `rememberCrossSourcePrompt` 在 `openConfirmPopup` 第 2659 行**刚把项放入待弹队列时就立即记录**（用户还没看到弹窗，甚至随后取消弹窗也不删除该 key）。于是一个被最小化/取消的 20 元支出，会导致接下来 2 分钟内任何来源（微信、支付宝、银行卡短信、另一个 App）所有真实的 20 元支出全部静默丢弃。
  4. `PaymentVisitTracker` 类注释（14-15 行）明确声明其设计目标之一是“连续两笔同额真实消费不被 10 分钟同页抑制误拦”，但 L3 的 120s `amountCents|type` 键直接违背该设计目标。
  5. `AutoAccountingEngine.claimRecentRequest`（1165-1178 行）：对非指纹/非普通 request 分支使用 `sourceKind + "|" + raw.hashCode()`（或图片 hashCode）作为 `recentRequestTimes` 的 key，30 秒窗口且只比对 32 位整型 `hashCode`（未比对字符串相等）；相同 `sourceKind` 30 秒内产生完全同文本的两笔真实订单（如便利店连续扫码两笔 10 元、公交/地铁连续扣款）会被当重复请求直接 `ignored`。
  6. `PaymentNotificationListenerService` 第 43、132 行本地 `recentMap` 按 `pkg|title|body` 做 60 秒去重：同一商家两笔相同模板金额的支付通知（如固定套餐 15 元，两分钟内各买一次），第二条通知在本地 60 秒内被直接丢弃，连确认弹窗都看不到。
- **产生原因**：为了压制多通道（无障碍+通知+OCR）同时上报同一笔交易的重复弹窗，采用了粗粒度全局金额键做“一刀切”拦截，而没有把“跨通道同一笔”交给已有的精确指纹（`TransactionFingerprintStore` 的订单号键/秒级时间窗键）与队列合并层处理；通知层又自行实现一套独立去重。
- **对用户的影响**：用户明确付款后**确认弹窗不出现、账单不入库**（漏记），或者用户已取消某笔弹窗后，后续真实同额交易全部被静默拦截，直接导致账务缺失与资产余额不准。属于核心财务数据丢失风险。
- **资源消耗影响**：除误杀外，三处独立去重表（`crossSourcePromptTimes`、`recentRequestTimes`、通知 `recentMap`）各自维护锁、Map 和清理扫描（`trimCrossSourcePromptMap` 每次 `remember` 遍历全表迭代器删除过期项），属于重复 CPU 与内存维护。
- **优化方案**：
  1. **废弃 `amountCents + "|" + type` 作为丢弃依据**：`openConfirmPopup` 不再因该粗键直接 `return`。跨通道同一笔的判重统一收敛到 `TransactionFingerprintStore` 的精确指纹（有订单号按订单号；无订单号按“来源商户规范化 + 金额 + 方向 + 秒级时间窗口/指纹”判断），且只有**已确认入账（已持久化指纹）或正在展示的同一精确指纹**才抑制。
  2. 将 `rememberCrossSourcePrompt` 的记账时机从“入队时”改为“确认保存成功（指纹已落库）时”，取消/关闭弹窗不得写入持久去重；对于“正在排队/展示中”的同一交易，仅在**精确指纹或稳定业务键（订单号，或金额+方向+精确来源包+规范化商户+±10 秒）**相同时合并队列项，绝不只按金额合并。
  3. `claimRecentRequest` 改为按完整 `requestKey`（`sourceKind` + 完整 canonical raw 字符串而非 `hashCode()`，或先比 hash 再 `equals`）判断，且把判重上移到 `processAsync` 入队前；对明确带订单号/精确秒的账单优先用指纹，不单纯用 30 秒同文本拦截（公交连续两次同文案扣款间隔若 >10 秒且商户/时间戳不同应放行）。
  4. 移除 `PaymentNotificationListenerService` 独立的 60 秒 `pkg|title|body` 丢弃逻辑（或仅做 2~3 秒同通知 key/postTime 防抖），把跨通道判重交给统一 `AutoAccountingEngine` / `TransactionFingerprintStore` 一层，保证不同时间真实同额通知都能到达确认弹窗。
- **修改范围**：`SelectToSpeakService.java`、`AutoAccountingEngine.java`、`PaymentNotificationListenerService.java`、`TransactionFingerprintStore`（若需补充按指纹查询当前 pending/active 的方法，仅新增查询方法不改表结构）。**必须与 PERF-021 同批修改**（放开粗键后，队列内去重必须能接住真实重复触发，否则会抖动入队）。
- **潜在副作用**：放开粗粒度 120s 拦截后，如果队列内去重签名（`promptSig`）包含动态 `textHash` 而不稳定，同一页面静止停留期间可能重复入队/重复弹窗——因此必须配套把队列判等改为稳定业务键（金额+方向+规范化商户+订单号或精确时间桶+来源包），并把“已保存指纹”查询前移；改完后需要重点验证“多通道同报一笔只弹一次”没有退化。
- **回归风险**：中高（集中在去重边界，而非字段解析）。只要坚持“只有精确指纹/稳定业务键相同才合并，绝不按金额合并”，不会导致字段识别准确率下降；且每笔真实新交易依然弹确认窗，不引入任何静默入账。
- **验证方式**：
  - 新增 JVM/仪器单元测试（模拟时钟）：①同额同方向间隔 5 秒的两笔不同真实交易（无订单号，商户相同、时间秒数不同）→ 两次都产出确认项；②同额但不同来源包（微信 20 元与支付宝 20 元，商户不同）→ 两次都弹窗；③一笔账单同时由无障碍与通知上报（订单号相同/时间接近且商户相同）→ 队列中仅 1 项；④第 1 笔弹窗被用户取消后，5 秒后又一笔同额交易 → 正常弹窗。
  - 回归既有测试：`TransactionFingerprintStore`、`AutoTrackFourDefensesTest`、回放测试集。
- **优化收益**：待验证（直接消除已证实的漏记路径；同时减少多份重复 Map 维护，运行时 CPU 收益幅度待实测）。

## PERF-003

- **问题编号**：PERF-003
- **问题名称**：用户确认保存后，事务内 `TransactionDedupEngine` 按 ±3 分钟同额粗匹配合并旧账单并跳过资产余额更新；底层查重 SQL 无法有效利用索引，在写事务内扫描大量行
- **所属模块**：数据库持久化 / 交易去重 / 业务保护（数据丢失与账实不符）
- **严重程度**：严重
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/util/TransactionDedupEngine.kt`；`app/src/main/java/com/example/budgetapp/database/TransactionDao.java`
- **涉及类**：`SelectToSpeakService`、`TransactionDedupEngine`、`TransactionDao`
- **涉及方法**：`persistTransactionSyncInternal`、`TransactionDedupEngine.tryMergeAutoDuplicateSync`、`TransactionDao.findPotentialDuplicatesSync`
- **代码位置**：`SelectToSpeakService.java` 行 3079-3117（事务内合并分支，3107–3117 命中合并后 `return`）；`TransactionDedupEngine.kt` 行 52-73（默认开关与窗口）、132-172（`tryMergeAutoDuplicateSync` 与 `mergeCandidateInto`）、250-270 附近（`mergeCandidateInto` 更新备注/标签/分摊等）；`TransactionDao.java` 行 323-327（`findPotentialDuplicatesSync` SQL）、索引定义见 `Transaction.java:9-23`
- **问题证据**：
  1. `TransactionDedupEngine` 的 `dedup_protection_enabled` **默认 `true`**（52–56 行），`dedup_auto_window_minutes` **默认 3 分钟**（68–73 行），查询条件为 `ts - windowMs` 到 `ts + windowMs`（前后各 3 分钟，总跨度 **6 分钟**）。
  2. SQL（`TransactionDao.java:323-327`）：`SELECT * FROM transactions WHERE type = :type AND ABS(amount - :amount) < 0.01 AND date >= :startMs AND date <= :endMs ORDER BY date DESC`——**既没有 `LIMIT`（把 ±3 分钟内所有同额账单全部查出并实例化为 List），也不带 `isSettled` 条件，更不比商户、账户、分类或订单号**；随后 Kotlin 第 154 行 `matches.minByOrNull { abs(it.date - ts) }` 又遍历整个 List 找时间差最小者。
  3. `tryMergeAutoDuplicateSync` 选中最近一条候选后执行 `mergeCandidateInto`（更新已有记录的 `remark`/标签/来源等）并返回 `existingDup.id`（`TransactionDedupEngine.kt` 145–160 行）。
  4. `SelectToSpeakService.persistTransactionSyncInternal` 在 Room `runInTransaction` 内（3107 行）调用它：若返回 `existingDupId > 0`，第 3110–3117 行执行 `t.id = existingDupId`、记录指纹后 **直接 `return`**，**不会执行 3119 行之后的 `insertAndReturnId` 和资产余额增减代码**。返回的 `t`（非 null，id 为旧账单 id）一路返回给 `saveTransactionToDatabase`（2986 行 `if (saved != null)` 成立），于是照常执行 `onCommitted` 并把 **`onSaved` 投递到主线程**（2992 行）——确认弹窗按“保存成功”路径关闭并清理草稿。同时 `tryMergeAutoDuplicateSync` 内部在 163–168 行另行弹出了一个去重提示（`"已拦截重复账单（¥%.2f）"`），造成“去重拦截提示与保存成功关窗同时发生”的矛盾体验；若 `changed` 为 true 还在事务内 158–159 行多触发了一次小组件刷新和 WebDAV 上传调度（外层成功后 3222/3227 行又触发一次）。
  5. 索引失配：`Transaction` 的组合索引是 `(isSettled, type, date)`（`Transaction.java:18`），而 `findPotentialDuplicatesSync` 的 WHERE **不含 `isSettled`**，`ABS(amount - :amount)` 也无法走 B-tree 范围扫描，SQLite 只能退用单列低选择度索引 `index_transactions_type`（`type` 只有收入 1/支出 0/转账 2 三个取值）或 `date` 索引，扫描大量同类型账单并在写事务中逐行算 `ABS`（具体选中哪个索引需用 EXPLAIN QUERY PLAN 实测确认）；在 50,000 条账单下该区间过滤与 List 物化都发生在写事务持锁期间。
- **产生原因**：试图用一条独立于指纹体系的“时间接近 + 金额相同 = 重复”启发式规则兜底重复入账，但该启发式把用户已经亲手在确认弹窗里点击“保存”的新账单也拿来合并；SQL 编写时没有对齐复合索引前导列。
- **对用户的影响**：用户在 6 分钟跨度内真实发生两笔同额消费（如两杯同价奶茶、两次地铁同票价、两笔相同面额充值），第二笔在确认弹窗点保存后**被悄悄合并进第一笔，新账单没有新增、资产账户没有二次扣款/入账**，但 UI 提示保存成功。这是直接的资金数据丢失与账实不符，比性能问题本身严重得多。
- **资源消耗影响**：每次确认保存都在写事务中执行低索引效率的范围查询；若发生合并，`tryMergeAutoDuplicateSync` 内部在事务已开启的情况下还各自触发一次 `WidgetUtils.updateAllWidgets` 和 `triggerAutoUploadIfEnabled`（`TransactionDedupEngine.kt` 提交后副作用处），外层成功路径又触发一次，造成小组件广播与 WebDAV 调度重复入队。
- **优化方案**：
  1. **取消“仅按金额+时间窗”自动合并已确认账单**：`persistTransactionSyncInternal` 只对 `auto_track_fingerprints`（`TransactionFingerprintStore.isPersistedDuplicate` 在事务内已做精确指纹校验，3182 行也有 `recordInDatabase` 保证同事务幂等）做幂等拒绝。`TransactionDedupEngine` 的模糊合并（±3min）仅保留给“用户主动在重复账单清理工具里手动选择合并”，不再在保存事务自动执行。
  2. 若保留“跨通道防重复保存”的业务诉求，只允许在**存在强唯一标识**（非空且非未知的订单号 `orderId`/`transactionId` 相同，或指纹 `requestKey` 精确匹配）时拦截重复，且命中重复时必须回调 `onDuplicate`（或提示“疑似已记过该单号”），**绝不静默 `onSaved` 并跳过余额变动**。
  3. 为自动合并彻底移除出保存热路径后，`findPotentialDuplicatesSync` 若仍被“重复账单清理页”使用，应改为走 `isSettled = 1 AND type = :type AND date BETWEEN :startMs AND :endMs` 或专用复合索引 `(type, date)`（注意 `type,date` 与现有 `isSettled,type,date` 的替代关系，需先 EXPLAIN 再决定增删索引），并加 `merchant/category` 过滤条件缩小候选集（作为手动清理工具的候选项列出，由用户确认而非自动合并）。
  4. 清除 `tryMergeAutoDuplicateSync` 内部与外层调用方重复触发的 `updateAllWidgets`/`triggerAutoUploadIfEnabled` 副作用，统一由事务提交后的单一钩子触发。
- **修改范围**：`SelectToSpeakService.java`（3079–3117 段）、`TransactionDedupEngine.kt`（`tryMergeAutoDuplicateSync` 仅保留给手动工具或收紧为强证据）、`TransactionDao.java`（仅调整仍被调用的查询 SQL，不改表结构与索引版本——索引精简另在 PERF-012 以独立数据库迁移方案提出）。
- **潜在副作用**：之前依赖自动模糊合并“挡住漏网重复通知/重复无障碍识别”的场景，现在完全依赖 `TransactionFingerprintStore` 精确指纹与 PERF-002 的稳定队列合并。因此必须与 PERF-002 联调，确保同一笔跨通道识别（同单号或秒级时间+商户指纹一致）仍会被指纹层正确拦截，不会把重复弹窗直接变成重复账单。
- **回归风险**：中（改动持久化核心分支，但方向是“减少隐式合并、回归指纹精确判重”，逻辑更清晰；风险点是历史无订单号跨通道账单可能从“合并”变成“弹两次确认窗”——但因为仍由用户确认，不会自动错账，用户取消其一即可，且指纹 15s 精确窗能拦绝大多数跨通道瞬时同报）。
- **验证方式**：
  - 仪器测试（`androidTest` 隔离内存数据库，严禁碰真机用户库）：插入一笔 `amount=20, type=0` 并落指纹，1 分钟后用新指纹保存另一笔 `amount=20, type=0`（不同 note）→ 断言新行 `id != oldId` 且表行数 +1、资产余额扣减两次；同一指纹重复调用保存 → 断言仅插入一次且余额只变动一次。
  - 在 1k / 10k / 50k 条预置账单数据库上执行保存路径基准，并用 `EXPLAIN QUERY PLAN` 验证保存事务内不再出现 `SCAN transactions USING INDEX index_transactions_type`。
- **优化收益**：待验证（数据正确性收益为代码逻辑层面确定修复；SQL 耗时下降幅度需仪器压测实测）。

## PERF-004

- **问题编号**：PERF-004
- **问题名称**：无障碍节点 `AccessibilityNodeInfo` 在 28 个扫描方法中零回收、根节点无 finally 回收，且 `collectVisibleNodeTexts` 递归无深度上限，`scanRunnable` 不捕获 Error，存在 native 资源泄漏与栈溢出崩溃路径
- **所属模块**：无障碍服务（内存管理 / 稳定性 / 崩溃）
- **严重程度**：严重
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/a11y/A11yRuleEngine.kt`
- **涉及类**：`SelectToSpeakService`、`A11yRuleEngine`
- **涉及方法**：`scanRunnable`、`resumeTrailingScanAfterUnifiedPipeline`、`finishUnifiedParse`（OCR 回调内 root）、`collectVisibleNodeTexts`、`flattenNodes`（重载）、`flattenNodesBounded`、28 个渠道/辅助方法、`A11yRuleEngine.traverse`
- **代码位置**：`SelectToSpeakService.java` 行 359-375（`collectVisibleNodeTexts` 无深度参数）、386（`rootNode` 获取至 488 行结束 `recycle` 次数为 0）、484（仅 `catch (Exception e)`）、1673-1684（`resumeTrailingScanAfterUnifiedPipeline` 内 root 未回收）、1510 与 1611 行（`getRootInActiveWindow()` 所得 `currentRoot` 未回收）、1937-1945（部分遍历只 `recycleQuietly` 子节点且跳过 depth≥33）、3413–6664 的渠道 Handler 群；`A11yRuleEngine.kt` 行 91-104
- **问题证据**：
  1. 用 Python 对 `SelectToSpeakService.java` 全部包含 `flattenNodes(` 或 `collectVisibleNodeTexts(` 调用的方法体做静态计数：**共 28 个方法，其中包含 `recycle` 调用的方法数为 0**。包括每次微信扫描都会跑的 preScan `cacheWeChatPaymentMethodFromConfirmPage`（4064–4184）以及 23 个业务 Handler（如 `handleAlipayBillDetailPage` 3413–3672、`handleWeChatBillDetailPage` 4352–4587、`handleAlipayPaySuccessPage` 5009–5279 等）。
  2. `flattenNodesBounded`（3722–3743）和重载 `flattenNodes` 会把入参 `node` 本身也加进 `List<AccessibilityNodeInfo>`，调用方随后对 `allNodes` 逐项 `node.getText()` 读取，用完列表既不逐个 `recycle()`，也没有统一回收容器；`collectVisibleNodeTexts`（359–375）每个 `child = node.getChild(i)` 递归后均无 `recycle`（只有 366 行注释“child 由下一层递归回收”，但递归体实际并未回收！）。
  3. `scanRunnable` 在 386 行通过 `pickBestRoot()` 获取 `rootNode`（`AccessibilityRootSelector.pickBestRoot` 的 Javadoc 与实现明确把返回 root 的所有权交给调用方，`getRoot()`/`getRootInActiveWindow()` 每次都返回一个新的 Binder 代理对象），但 377–488 行整个方法没有任何 `rootNode.recycle()`（包括异常路径与早退 return 路径，如 394、410 行 `return` 都不回收）。
  4. `collectVisibleNodeTexts` 的唯一上限是 `out.size() < 200`（360 行）——如果页面存在大量无文本的嵌套容器（WebView 布局容器、RecyclerView 空壳层级），`out.size()` 一直不增长，递归深度没有限制；`StackOverflowError` 继承自 `Error` 而非 `Exception`，`scanRunnable` 484 行的 `catch (Exception e)` 无法捕获，会直接在主线程抛出导致**进程崩溃**。
  5. `A11yRuleEngine.traverse`（59–106 行）虽然统计了 `visited` 上限 180，但每次 `val child = node.getChild(i)` 之后只把 child 传给递归并加入 `visited` 集合，函数返回前既不回收 child 也不回收收集列表中的快照来源节点（`traverse` 在 97–103 行只缓存 `CapturedNode` 纯数据，却漏了 `child.recycle()`），每次 `captureSnapshot` 泄漏最多 180 个节点句柄。
  6. minSdk 为 **26**（`app/build.gradle.kts:43`）：在 Android 8.0~11（API 26–30）上，`AccessibilityNodeInfo` 底层持有 native `AccessibilityNodeInfo` 结构体引用，官方要求及时 `recycle()`，否则大量未回收节点会耗尽无障碍连接缓存池，表现为“无障碍跑着跑着突然抓不到节点/卡顿加剧”，直到 GC finalizer 或系统回收才恢复；即便在 API 33+ `recycle()` 已废弃为空操作，不回收依旧导致 Java 侧 `List` 和 `CharSequence` 存活时间延长，且深度无上限递归在所有 API 级别都存在栈溢出风险。
- **产生原因**：早期手写递归遍历把节点缓存进集合供多轮字段提取使用，依赖 GC 清理引用而忽视了 Android 无障碍节点的显式释放契约；部分注释（如 366 行）误以为下层会回收，实际没有实现；异常分支用 `return` 跳过了统一清理。
- **对用户的影响**：无障碍服务长期开启后（数小时~数天），在 Android 8~12 机型上出现识别逐渐失灵、节点获取失败、服务内存/native 内存持续上涨，需重启手机或重开无障碍恢复；深层容器页面存在触发 `StackOverflowError` 导致应用直接崩溃的隐患。
- **资源消耗影响**：native `AccessibilityNodeInfo` 对象与 Binder 引用累积，Java 堆中 `ArrayList<AccessibilityNodeInfo>` 峰值常驻直至方法返回；每次扫描创建数百个代理对象增加 GC 与 Binder 句柄压力。
- **优化方案**：
  1. **先统一 root 生命周期**：在 `scanRunnable`（以及 `resumeTrailingScanAfterUnifiedPipeline`、OCR 校验回调 1510/1611 行）使用 `AccessibilityNodeInfo root = pickBestRoot(); try { ... } finally { AccessibilityNodeInfoUtils.safeRecycle(root); }` 单点负责回收 root；`flattenNodes` 类方法约定**不拥有 root 所有权、不修改 root 生命周期**，只回收它们自己通过 `getChild()` 新获得的子节点。
  2. 用显式迭代栈（`Deque<AccessibilityNodeInfo>` + 深度记录）替代无深度上限的递归 `collectVisibleNodeTexts`，硬性限制 `maxDepth = 32`、`maxVisitedNodes = 800`，并对每个出栈且非 root 的节点立即 `recycle()`（注意：若把 child 存进列表供后面多轮使用，则列表消费完后统一 `for (node : list) safeRecycle(node)`，绝不能边用边回收）。
  3. 所有将节点存入 `List<AccessibilityNodeInfo> allNodes` 的 Handler，用 try-finally 在方法结束统一回收该列表中全部节点（含 root 时若调用方传入的是同一个 root，需先去重/约定不重复回收——Android 的 `AccessibilityNodeInfo.recycle()` 在 API 26–32 上重复调用可能抛 IllegalStateException，因此统一封装幂等 `safeRecycle`：内部 catch 或只回收非 root 且按 identity 去重后的节点）。**更推荐**：直接让 `flattenNodesBounded` 返回纯文本/视图 ID 快照 DTO 而非 `AccessibilityNodeInfo`，Handler 不再长期持有节点对象。
  4. 修正 `A11yRuleEngine.traverse`：递归遍历子节点时在 `finally` 中回收 `child`（因为 `CapturedNode` 只存纯数据，不需要保留节点引用）；确认 `A11yRuleEngine.captureSnapshot(root)` 由调用方负责 root 的回收。
  5. `scanRunnable` 最外层兜底 `catch (Throwable t)` 记录异常并防止崩溃（在确保回收后），但根本修复是靠深度上限保证不发生栈溢出，不能依赖吞 `StackOverflowError`。
- **修改范围**：`SelectToSpeakService.java`、`A11yRuleEngine.kt`（及小工具 `SafeNodeUtils` 若新增）。无需改解析规则本身。
- **潜在副作用**：最大副作用是**“提前回收了后面还要读的节点”**——如果子节点对象被放进 `allNodes` 列表稍后遍历，却在父层递归返回时立刻 `recycle()`，后续读取 `allNodes.get(i).getText()` 在 API 26–32 会抛 `IllegalStateException: Cannot perform this action on a not sealed instance` 或返回 null 导致识别全丢！因此必须坚持：**快照采集阶段读完所有需要的字段到纯 Java DTO 后立即回收；或者在列表统一消费完之后再统一 finally 回收**。过渡期内对只读标量的工具方法可安全回收，对 `flattenNodes` 列表法务必在整个 Handler 结束后回收。
- **回归风险**：中高（Android 8~11 回收时机错误会直接表现为识别不到字段，必须真机/模拟器覆盖 API 26/28/30/34）。
- **验证方式**：
  - 单元测试：Mock 节点或 Robolectric/仪器 `AccessibilityNodeInfo` 包装器统计 `getChild` 与 `recycle` 配对计数（每个非 root 获取节点恰好回收一次，root 由调用方回收一次）。
  - 深链压力测试：构造深度 200、纯空文本容器节点的 mock 树调用 `collectVisibleNodeTexts` / 快照采集，验证在深度 32 截断并正常返回、不抛 `StackOverflowError`。
  - 真机长时间运行（Android 10 与 Android 14 各一台）：连续模拟 5000 次 `TYPE_WINDOW_CONTENT_CHANGED` 扫描，观察 `dumpsys meminfo` Native Heap、Java Heap 与无障碍 `getRootInActiveWindow()` 成功率，验证不随次数单调增长。
- **优化收益**：待验证（节点配对回收后消除 native 泄漏为确定性收益；内存降幅与长时间稳定性需在目标系统实测）。

## PERF-005

- **问题编号**：PERF-005
- **问题名称**：统一管道对非账单页无前置信号预筛即执行全量文本解析且失败最多解析两次；用户/内置自定义规则被异步链路延后，结果回投缺少页面类名一致性校验
- **所属模块**：统一规则管道 / 规则优先级 / 后台 CPU
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/ParsedBill.java`
- **涉及类**：`SelectToSpeakService`、`ParsedBill.Parser`、`NodeTextCollector`
- **涉及方法**：`tryUnifiedPipeline`、`submitUnifiedParse`、`finishUnifiedParse`、`resumeTrailingScanAfterUnifiedPipeline`、`ChannelRouter.route`、`ChannelRule.hasBillSignal`
- **代码位置**：`SelectToSpeakService.java` 行 465-483（管道先后次序）、1348-1389（`tryUnifiedPipeline`）、1395-1449（`submitUnifiedParse`）、1452-1556（`finishUnifiedParse`）、1663-1688（`resumeTrailingScanAfterUnifiedPipeline`）；`ParsedBill.java` 行 224-531（`Parser.parse` 主体）
- **问题证据**：
  1. `tryUnifiedPipeline`（1361–1383）：只要 `NodeTextCollector.collectBoth` 提取并 `joinCleaned` 后的 `text` 非空（仅排除微信聊天消息流/主 Tab 两种特殊情况），就调用 `submitUnifiedParse` 并 `return true`。`scanRunnable` 465 行看到 `tryUnifiedPipeline(...)` 返回 true **立刻 `return`**（467 行），根本执行不到后面的 `tryCustomA11yRules`（472/478 行）和 `scanAndAnalyze`（483 行）。
  2. 用户/内置自定义规则能否执行，取决于后台解析失败后 `finishUnifiedParse`（1475–1477）判断 `channel.hasBillSignal(text)` 或 `BankDetailRules.isLikelyBankDetailPage(text)` 为 false 后，再投递 `resumeTrailingScanAfterUnifiedPipeline` 才补上——也就是说，**用户精心配置的自定义无障碍规则被排在“全量通用文本正则解析跑完且失败之后”才执行**，平白增加了 `parse` 耗时（单次几十~数百 ms，未实测）+ 两次跨线程 `Handler.post` 延迟。
  3. `submitUnifiedParse` 第 1415–1418 行：第一次 `parse(channel, text, now)` 结果 `amount <= 0 || isInvalidAmountToken` 且 `valueLines != rawLines` 时，**再对同一页面调用第二次完整 `parse(channel, valueLines.join..., now)`**。每次 `parse` 都会跑完整套 `normalizeLines`（2 次）、逐行状态词匹配、`AmountRules.findAmountCandidates`（每行 6 个左右正则）、商户 7 路提取器、`TimeRules.parseBillTimeWithPrecision` 等（`ParsedBill.java:224-531`）。
  4. `ChannelRule.hasBillSignal(text)`（判断页面有无账单状态词/成功态强短语，比全文金额+商户+时间提取便宜得多）在 `tryUnifiedPipeline` 提交解析**之前**没有被用作预筛，而是直到解析失败后的 1475 行才用来决定要不要继续兜底。
  5. `finishUnifiedParse` 第 1460–1467 行：只要后台算出的 `bill` 有效就直接调用 `deliverUnifiedBill` → 主线程 `fromParsedBill` → 投 Engine → 弹窗，**全程没有比对 `activePkg` 和 `capturedClassName` 与当前屏幕前台窗口是否一致**。对比 OCR 分支（1508–1537 行）反而认真做了 `capturedPkg.equals(livePkg)` 与 `capturedClassName.equals(liveClassName)` 校验并二次检查敏感页——说明普通文本解析分支漏写了这层页面一致性保护。用户在解析耗时内退出支付详情页回到桌面/其他 App，旧页面账单仍可能弹到当前页面上。
  6. 补扫 `resumeTrailingScanAfterUnifiedPipeline`（1673–1684）只比对了 `activePkg.equals(expectedPackage)`（1675 行），**没有比对 `capturedClassName`**，同 App 内已从账单详情页跳到首页，只要包名相同仍会拿新首页再抓一次 `pickBestRoot` 并执行用户规则和 `scanAndAnalyze`；且该处重新 `pickBestRoot` 的 `root` 也未回收（1681–1683）。
- **产生原因**：架构演进从“关键词/自定义规则优先”逐步叠加“统一语义解析优先”，但没调整外层短路顺序：为了让统一管道接管全部页面，用“文本非空即返回 true”截断了主扫描链，再用异步失败回调补跑旧链路；跨线程回调只补齐了 OCR 分支的页面校验，漏了普通解析分支。
- **对用户的影响**：
  - 非账单普通页面（尤其是智能白名单放行的美团、高德、QQ、12306、银行 App 非详情页）每次停留都触发一次甚至两次全量正则解析，后台 CPU 长期空转耗电；在解析执行器繁忙时（`unifiedParseSkippedWhileInFlight` 只记录一个布尔标志）还可能漏掉真正需要的补扫。
  - 用户自定义无障碍规则响应变慢（延后几百毫秒到秒级），且部分被统一管道“误识别成功但字段不准”的页面会**抢先弹出不准确结果**，用户配置的精确自定义规则反而没有执行机会（违背“用户规则优先”原则）。
  - 离开账单页后弹出“迟到”的确认窗。
- **资源消耗影响**：`UNIFIED_PARSE_EXECUTOR` 单线程在非账单页高频消耗 CPU；每次失败最多两次 `ParsedBill.Parser.parse` 产生大量临时 `List<String>`、`Pattern` Matcher 和正则匹配对象；异步来回 post 增加 Handler Message 数量。
- **优化方案**：
  1. 调整优先级顺序，把 `hasEnabledRuleForPackage` + 轻量自定义规则匹配放在全量通用 `parse` 之前（利用 PERF-001 的共享快照，自定义规则在快照上匹配成本极低），或至少先检查页面是否具备账单信号：
     - 在投递 `submitUnifiedParse` 之前先做**廉价的账单信号预筛**（复用 `ChannelRule.hasBillSignal(text)` 与 `BankDetailRules.isLikelyBankDetailPage(text)`、以及精确金额/状态强短语快速索引）；明显非账单页（无成功态、无账单字段标签、非已注册账单 Activity 特征）直接走自定义规则/关键词分支，不投 `parse`。
     - 若页面包名命中已启用的用户自定义规则（用现成的 `A11yRuleRepository.hasEnabledRuleForPackage` O(1) 判断），优先执行自定义规则；只有自定义规则未命中时才进入统一通用解析。仍严格保持最终统一走确认弹窗。
  2. `valueLines` 与 `rawLines` 二次完整 `parse` 合并：第一次 `parse` 内部已计算候选行（text 和 value 标签行），改进为只在 `valueLines` 相对 `rawLines` 确实包含未参与首轮金额/状态匹配的新增候选行时才重跑，或把两套行的候选抽取放在一次 `parse` 内完成，禁止整篇重跑两次全套提取器。
  3. `finishUnifiedParse` 主线程消费结果前增加与 OCR 分支一致的页面校验：当前活动根节点包名 == `activePkg` 且当前窗口类名（来自 `onAccessibilityEvent` 最近缓存或轻量读取根节点 className）与 `capturedClassName` 一致（若窗口类名为空兜底退化为包名+visitId 一致性检查），不一致则丢弃过期结果；`resumeTrailingScanAfterUnifiedPipeline` 同样补 `capturedClassName` 比对并回收 `root`。
  4. 自定义规则投递条件去重：`customRuleCooldowns` 清理阈值放宽并按 LRU/时间有界（当前 659 行只在 size>64 时全表迭代清理）。
- **修改范围**：`SelectToSpeakService.java`（`scanRunnable`、`tryUnifiedPipeline`、`submitUnifiedParse`、`finishUnifiedParse`、`resumeTrailingScanAfterUnifiedPipeline`），必要时在 `ParsedBill.Parser` 增加一个只解析候选行的轻量入口（不改既有公开签名行为）。不改 `ChannelRegistry` 规则内容。
- **潜在副作用**：如果账单信号预筛过严（例如漏掉没有任何成功词但用户想记的银行详情页，或自定义规则依赖非标准账单页文本），会导致部分页面不再进入统一解析而漏弹窗；自定义规则提前后，若某用户为“非金额类标签页”写了宽松规则，可能抢先于更准确的专用渠道 Parser 弹窗（因此排序建议为：**已注册渠道专属 Handler > 用户自定义规则 > 通用统一解析 > 旧关键词兜底**，而非把用户规则放到渠道专属 Handler 之前——这样既不干扰银行/微信/支付宝专属精确规则，又修复了通用管道截断用户规则的问题）。
- **回归风险**：中高（涉及解析路由顺序）。严格固定顺序“渠道专属 Parser → 用户自定义规则 → 通用统一解析 → 内置补充/旧关键词”，确保每个 Parser 只负责接管自己擅长的页面。
- **验证方式**：
  - 回放集对比：使用既有 128 个单测中的回放/黄金集（`ReplayEvaluationTest`、`CategoryGoldenSetEvaluationTest`）并新增“非账单页语料集”（微信聊天列表、电商首页、外卖商家列表、银行 App 首页、地图/打车列表页）统计每秒后台 parse 调用次数，目标非账单页 parse 次数趋近于 0。
  - 自定义规则路由测试：在已启用自定义规则的包名 + 含账单文本页面上，验证自定义规则先执行且命中时不再重复进入统一 `parse`。
  - 跨页测试：模拟投递 parse 后立刻把模拟前台窗口切换到另一个 Activity，验证 `finishUnifiedParse` 不弹窗。
- **优化收益**：待验证（减少非账单页无效 parse 次数可由计数器直接验证，CPU 百分比需 Profiler/Perfetto 实测）。

## PERF-006

- **问题编号**：PERF-006
- **问题名称**：资产账户识别存在新旧两套实现且自动记账主链仍走旧版：每次匹配跨线程池 `CountDownLatch(500ms)` 阻塞查 2 次 SQL，按多个 hint 循环重复查库，超时静默丢弃结果并使用双向 contains 误配
- **所属模块**：资产账户识别 / 规则引擎 / 数据库 IO
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/example/budgetapp/util/AutoAssetManager.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/DecisionEngine.java`；`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/recognition/AssetAccountRules.java`
- **涉及类**：`AutoAssetManager`、`DecisionEngine`、`AssetAccountRules`、`SelectToSpeakService`
- **涉及方法**：`AutoAssetManager.matchAsset` / `getRules`、`DecisionEngine.resolveAsset` / `resolveFlowAccounts`、`SelectToSpeakService.tryCustomA11yRules` / `scanAndAnalyzeBounded`
- **代码位置**：`AutoAssetManager.java` 行 35–45（规则 `str.split("\\|")`）、55–61（总开关默认 false）、63–72（`getRules` 每次解析 SP StringSet）、74–160（`matchAsset`）、108–120（`CountDownLatch.await(500ms)` + 往 `AppDatabase.databaseWriteExecutor` 提交两次 `getAssetsByTypeSync`）、133（双向 contains）、138（逐资产 `canonicalizeBankText`）；`DecisionEngine.java` 行 1089–1132（`resolveAsset`）、1143–1226（`resolveFlowAccounts`）；`SelectToSpeakService.java` 行 709、715（`tryCustomA11yRules` 内连调两次，第二次参数 `""`）、1979–1981（`scanAndAnalyzeBounded` 循环内调用）、1990 与 2090 附近（`getRootInActiveWindow`）；`AssetAccountRules` 调用点全仓仅 4 处
- **问题证据**：
  1. **跨线程池阻塞与循环查库**：`AutoAssetManager.matchAsset` 第 106–120 行向共享 4 线程池 `AppDatabase.databaseWriteExecutor` 提交一个任务，任务内再调 `db.assetAccountDao().getAssetsByTypeSync(0)` 和 `getAssetsByTypeSync(1)` 两次 SQL 查询，调用线程用 `CountDownLatch.await(500, TimeUnit.MILLISECONDS)` 阻塞等待。
  2. **主决策链高频循环调用**：`DecisionEngine.resolveAsset`（1098 行）先对整页 `bill.rawText` 调一次 `matchAsset`；随后在 1112–1116 行对 `profile.lookupHints()` **每个 hint 循环调用一次完整的 `matchAsset`**（若一个 profile 有 4 个 hint 且都未匹配，仅这里就串行执行 4 次“投递→SQL×2→CountDownLatch 唤醒”）。流转账户 `resolveFlowAccounts`（1156、1168、1194–1200 循环 3–4 个 hint、1217）最多再串行调用 6~10 次 `matchAsset`。
  3. **超时静默丢弃结果**：如果 `databaseWriteExecutor` 正忙于备份、导入或其他账单事务，某个 hint 的查询在 500ms 内未完成，`await` 返回 false，`matchAsset` 返回 `-1`（未命中）；而传入该任务内部的可变数组 `matchedId[0]` 在稍后查询完成时才被赋值，调用方早已带着 `-1` 继续往下走并缓存到 `Decision.assetId`。这造成**资产匹配结果随系统繁忙程度随机漂移**（有时识别对、有时变成默认账户/-1）。同时超时后后台任务持有 Activity/Service 传入的 `ctx` 与 `text` 继续执行完两次 SQL 与遍历，做无用功。
  4. **开关前提与主线程阻塞路径（边界已核实）**：`AutoAssetManager.matchAsset` 第 93 行第一行就是 `if (!isEnabled(context)) return -1;`，而 `isEnabled`（53–56 行）读 `key_enable_auto_asset` **默认为 false**。因此**在默认配置下，`DecisionEngine.resolveAsset` 与 `resolveFlowAccounts` 调用 `matchAsset` 都会在入口立即返回 -1，不执行 latch 查库**（这一点如实写明，不夸大默认状态开销）；真正触发上述跨池阻塞查库的前提是**用户在设置中开启“自动资产匹配”开关**。一旦开启：`SelectToSpeakService.tryCustomA11yRules` 709 行在**主线程**调 `matchAsset`；`scanAndAnalyzeBounded`（1981 行）在**主线程文本节点循环内**对每个文本节点调一次 `matchAsset`（循环内 1968/1974 行还重复读两次 `KeywordManager.getKeywords`）——在主线程单次最长阻塞 500ms，整页多个节点叠加可卡死主线程；后台 `DecisionEngine` 路径则在 `AutoAccountingEngine` 的 2 线程池内反复跨池阻塞，导致弹窗延迟大幅波动。
  5. **双向 contains 误配与规范未落地**：`AutoAssetManager.java:133` 匹配条件为 `text.contains(asset.name) || asset.name.contains(text)`，第 138 行又对每个 `asset.name` 现场做 `canonicalizeBankText`（规范化结果没有缓存）。例如资产名“银行卡”或短别名很容易在整页 `bill.rawText`（1098 行传的是**整页全文**）里被 `contains` 命中任意一笔账单的账户；而 `AGENTS.md` 明确禁止“无脑双向 contains（「余额」会误配「余额宝」）”，规定走 `AssetAccountRules`（规范名→原始名→别名→银行全称规范化→卡号尾号逐级匹配），但全仓 `AssetAccountRules.` 只在 `WeChatAlipayStatementImporter` 与 `UniversalBookkeepingImporter` 共 4 处出现，自动记账链路完全没有调用它。
  6. **无效调用**：`tryCustomA11yRules` 第 715 行 `AutoAssetManager.matchAsset(context, packageName, "")` 传入空字符串，而 `matchAsset` 第 94 行 `if (text == null || text.isEmpty()) return -1` 必定返回 -1——这是每次自定义规则匹配都白调一次的死逻辑。
- **产生原因**：资产匹配早期实现依赖后台查询数据库账户列表，用 `CountDownLatch` 桥接同步/异步；后续制定的 `AssetAccountRules` 规范只落地到了文件导入器，没有替换自动记账主链；`key_enable_auto_asset` 默认关闭掩盖了该模块既慢又不准的问题，一旦开启便同时触发性能阻塞与匹配误配。
- **对用户的影响**：开启自动资产匹配后：①支付方式/扣款账户识别时准时不准，容易配到无关账户或回退默认账户（资产余额记错账户）；②主线程路径（自定义规则、旧关键词兜底）出现最高数百毫秒级卡顿；③多 hint 循环串行查库显著拖慢确认弹窗出现时间。默认关闭该开关时主要问题是“账户匹配实际上没走规范规则导致识别能力缺失/回退默认”，而非默认卡顿。
- **资源消耗影响**：开启开关后每次决策产生 O(hint数 × 2) 条同步 SQL 查询、跨池线程切换与锁唤醒，超时任务仍在后台空跑；`String.split("\\|")` 每次 `getRules` 隐式编译正则并重建整个规则对象列表。
- **优化方案**：
  1. 将资产列表做成**内存只读快照缓存**（`List<AssetSnapshot>`，仅缓存 `id/name/type/remark` 等匹配必需字段的不可变对象），在账户增删改/导入/恢复完成后统一失效并后台预加载（首次未加载完成时在后台线程一次性同步读取，**禁止任何路径在主线程 `CountDownLatch` 等数据库**）。
  2. 账户匹配全面改为**一次获取账户快照 + 纯内存规则匹配**：主链 `DecisionEngine.resolveAsset` 与 `resolveFlowAccounts` 统一改用 `AssetAccountRules`（将 `bill.account`/`rawText` 先按规范清洗/候选提取，再用 `findExistingAssetIndex` 对内存 `knownNames` 匹配），删除逐 hint 反复查库循环；把 `profile.lookupHints()` 合并成一次候选列表匹配而不是每个 hint 一次完整流程。无法匹配时回退到已提取支付方式文本交给确认弹窗让用户选，而不是拿整页 `rawText` 做双向 contains。
  3. 保留 `AutoAssetManager` 中的“包名+关键词→资产”用户自定义规则能力，但把规则列表也缓存在内存（`Set<String>` 变更监听或写时更新缓存），匹配时只对已提取的支付方式短文本做精确/前缀规则匹配；删除 `tryCustomA11yRules:715` 传空串的无效调用；`scanAndAnalyzeBounded` 在循环外只读一次 `getKeywords` 集合。
- **修改范围**：`AutoAssetManager.java`（增加内存缓存与批量匹配入口，移除或隔离 latch 路径）、`DecisionEngine.java`（`resolveAsset`、`resolveFlowAccounts`）、`AssetAccountRules.java`（如需暴露适配 PaymentMethod 的纯函数重载，保持向后兼容）、`SelectToSpeakService.java`（709/715、1981 行调用处）、账户 DAO/ViewModel 变更点（增加缓存失效通知，或利用 Room `InvalidationTracker` 监听 `asset_accounts` 表自动失效——推荐用 Room `InvalidationTracker` 或 DAO Flow/LiveData 观察者自动维护缓存新鲜度，避免漏掉失效点）。
- **潜在副作用**：内存缓存若失效通知遗漏会出现“新建了银行卡但短时间匹配不到新卡”——因此必须挂 `AppDatabase.getDatabase(ctx).invalidationTracker()` 对 `"asset_accounts"` 表的监听自动失效，不能靠人工在每个改账户的地方手动清缓存（容易漏）。规则匹配语义从双向 contains 换成 `AssetAccountRules` 后，原本被旧版“误打误撞双向 contains”匹配上的个别非标准写法可能变化（大多数是修正误配，少数历史脏别名需确认别名表覆盖）。
- **回归风险**：中（支付方式匹配正确性属于重点保护项，必须用规则对照表回归，不能凭感觉替换）。
- **验证方式**：
  - 单元测试（纯 JVM，`AssetAccountRules` 已有测试基础）：构造典型资产列表（微信零钱、微信零钱通、余额宝、支付宝余额、花呗、招行储蓄卡(1234)、招行信用卡(1234)、平安信用卡(5678) 等），对支付方式文本“零钱”“零钱通”“花呗分期”“招商银行储蓄卡(1234)”“余额”等断言匹配到正确账户且不串号；验证纯内存匹配单次耗时为微秒级（JUnit 循环 10000 次测均值与 P99，作为局部基准而非真机指标）。
  - 开启 `key_enable_auto_asset` 后跑后台 DB 繁忙压测（导入 1 万条同时识别一笔）：验证主线程零数据库等待、无 CountDownLatch 超时导致的随机回退。
  - 既有测试：`AssetAccountRulesTest`、`AutoTrack` 账户相关单测全部保持通过。
- **优化收益**：待验证（开启自动资产开关场景下消除 SQL 循环与 500ms 阻塞为结构性确定收益，具体毫秒数待实测）。

## PERF-007

- **问题编号**：PERF-007
- **问题名称**：自定义无障碍规则引擎每次匹配编译正则、循环内 `Regex(...)` 构造与 9 次 `SimpleDateFormat` 异常试错；快照采集不回收子节点且未用包名预检短路
- **所属模块**：自定义无障碍规则引擎（CPU / 内存）
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/example/budgetapp/a11y/A11yRuleEngine.kt`；`app/src/main/java/com/example/budgetapp/a11y/A11yRuleRepository.kt`；`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`
- **涉及类**：`A11yRuleEngine`、`A11yRuleRepository`、`SelectToSpeakService`
- **涉及方法**：`matchAndExtract`、`testSingleRule`、`extractField`、`extractByRegex`、`parseTimeMillis`、`extractSmartAmount`、`captureSnapshot`、`traverse`、`A11yRuleRepository.loadRules`；`SelectToSpeakService.tryCustomA11yRules`
- **代码位置**：`A11yRuleEngine.kt` 行 59–106（`traverse`）、59–79（`captureSnapshot`）、117–141（`matchAndExtract`）、157–201（`testSingleRule`）、264–274（`extractField` 中 `Pattern.compile(selector.value)`）、278–296（`extractByRegex` 中 `Pattern.compile(regex)`）、301–330（`parseTimeMillis`）、454–464（`raw.matches(Regex(".*\\.[0-9]{2}$"))`）；`A11yRuleRepository.kt` 行 728–735（已有 `hasEnabledRuleForPackage`）、739–749（`loadRules`）；`SelectToSpeakService.java` 行 555–579（`tryCustomA11yRules` 开头）、659–662（cooldowns 清理）
- **问题证据**：
  1. `A11yRuleEngine` **没有 `Pattern` 缓存**：`extractField` 266 行每次字段提取 `Pattern.compile(selector.value)`；`extractByRegex` 283 行每次 `Pattern.compile(regex)`。一条规则匹配 amount、remark、asset、time 四个字段若都配了正则或值匹配正则，每次命中尝试都会编译 4~10 个 `java.util.regex.Pattern`。
  2. `extractSmartAmount` 在候选数字循环中执行 `raw.matches(Regex(".*\\.[0-9]{2}$"))`（459 行）：对每个候选金额字符串现场构造 Kotlin `Regex`（底层再次编译 Java `Pattern`），即使第一个候选不匹配也继续逐个编译正则。
  3. `parseTimeMillis`（301–329 行）每次调用都新建一个包含 9 种日期格式字符串的 `listOf(...)`，然后依次 `SimpleDateFormat(pattern, Locale.getDefault()).apply { isLenient = false }.parse(text)` 靠捕获 `ParseException` 试错；若文本不符合任何格式会抛出并构造 **9 个异常对象（含完整堆栈填充 `fillInStackTrace`）**，纯文本含数字时非常昂贵；`SimpleDateFormat` 实例本身创建也涉及 Calendar/DateFormatSymbols 分配。
  4. `matchAndExtract`（119–121 行）每次调用对所有规则做 `filter { it.enabled }` + `sortedWith(compareByDescending { computeRuleSpecificity(it) })`——`computeRuleSpecificity` 是多次字符串/列表计算的纯函数，却在比较器里每次比较都重算（排序 O(R log R) 次重复计算 specificity）；若规则数 R 较多，比较器反复调用 `computeRuleSpecificity` 开销成倍放大。
  5. `testSingleRule`（171–173 行）在检查包名前，先 `rule.selectors.mapNotNull { selector... }`（**把规则所有字段的所有 selector 遍历一遍**）拼中文描述 `append("包名不匹配（需要 ")`；即使该规则根本不属于当前 App 包名，也照常执行这段字符串拼接并返回 `TestResult` 对象，外层再统一循环调用一次 `testSingleRule` 再把通过的组装新列表返回。
  6. `traverse`（91–104 行）`val child = node.getChild(i)` 递归后未 `child.recycle()`（与 PERF-004 同一根源，在规则引擎侧单独列出）。
  7. `SelectToSpeakService.tryCustomA11yRules`（556–579 行）每次被调用都执行 `A11yRuleRepository.loadRules(context).filter { it.isBuiltIn && ... }`（全量复制过滤）**之后才**判断当前包是否有规则，并且**先调 `A11yRuleEngine.captureSnapshot(root)`（最多遍历 180 个节点，在调用线程即主线程）再进入 `matchAndExtract`**；已有的 O(1) 包名预检函数 `A11yRuleRepository.hasEnabledRuleForPackage`（内部读 `cachedEnabledPackages`）在同项目 `AutoTrackPackagePolicy.java:154` 已被使用，唯独这个真正匹配规则的入口没用上。结果：`scanRunnable` 每轮扫描用户规则跑一遍（有 `fullText.isNotBlank` 才跑，560 行外层传入的是非空才进，但用户规则没命中/未配置时内置规则 477 行仍会无条件跑——477 行对 `isBuiltIn=true` 的检查没有前置包名判断，直接 `tryCustomA11yRules` → `captureSnapshot` 180 节点！）。核实 476–480 行：`if (tryCustomA11yRules(root, packageName, false)) return;` ——内置规则那一路 `userOnly=false`，过滤条件是 `!r.isBuiltIn`（564 行：即 `userOnly=false` 时匹配**所有非内置用户规则**），且 `captureSnapshot` 在 `matchAndExtract` 前无条件执行（572 行）！所以非内置规则这一路每次也都抓快照。
  8. `A11yRuleEngine` 的 `MODE_REGEX`（用户自定义 `extractRegex` 与 `selector.value` 正则）直接作用于 `fullText`（整页拼接文本可达数千字符）且使用无步数/时间预算的 `Pattern.matcher(text).find()`，未像 `TimeRules` 的 `BoundedCharSequence` 那样做 ReDoS 步数保护。若用户配置了嵌套量词正则（如 `(a+)+$`）遇到长不匹配文本，后台或主线程都可能卡死。
- **产生原因**：规则引擎以“编辑器调试预览”的代码路径直接复用到了实时高频热路径（`matchAndExtract` 与 `testSingleRule` 共用测试逻辑）；未把编译后的 Pattern、格式化器、规则优先级做成不可变编译产物缓存；节点快照与包名过滤顺序颠倒。
- **对用户的影响**：自定义规则匹配延迟增加（正则编译 + 快照遍历 + 时间格式异常试错），规则多或正则不当时可造成主线程/解析线程长时间卡顿甚至因用户正则 ReDoS 假死；节点句柄泄漏加剧无障碍不稳定（见 PERF-004）。
- **资源消耗影响**：每次匹配分配多个 `Pattern`（含 native 编译树 `Pattern.compile` 调用 `Pattern.compile` native 结构）、多个 `SimpleDateFormat` 及大量 `ParseException` 堆栈、`TestResult` 与中文 reason 字符串；180 个节点快照遍历带来大量 Binder IPC。
- **优化方案**：
  1. 引入不可变 **`CompiledA11yRule` 编译缓存**（`ConcurrentHashMap<规则内容哈希或版本号, CompiledRule>`）：在规则加载/保存时一次性编译 `Pattern`（`selector.value`、`extractRegex`）、预计算 `specificity`、预编译/预构建规则匹配器，`loadRules` 的版本变更时整体失效缓存。不要在每次 `testSingleRule` 内 `Pattern.compile`。
  2. `extractSmartAmount` 的小数判断改为预编译常量 `Pattern DECIMAL_TAIL = Pattern.compile("\\d+\\.\\d{2}$")` 或纯字符判断（检查末尾 `.` 后两位是否数字，零正则分配）。
  3. `parseTimeMillis` 改为预编译的 `ThreadLocal` 或按预排序格式列表缓存的解析器（工作线程内复用实例避免每次 `new SimpleDateFormat`；或优先用无异常的 `java.time` `DateTimeFormatter` 解析并做长度/数字特征快速预判——长度不足 4 位或无分隔符的直接跳过对应格式，杜绝抛 9 个异常）。
  4. `tryCustomA11yRules` 进入时**第一行**先做 `if (!A11yRuleRepository.hasEnabledRuleForPackage(context, packageName)) return false;`（O(1) 短路，当前包没有自定义/启用规则时绝不抓 180 节点快照、不复制规则列表）；然后对 `loadRules` 按包名（`targetPackage == packageName || isBuiltIn`）与 `enabled` 预先分桶索引（按包名 Map 缓存），避免每次全量 filter。
  5. `testSingleRule` 把包名匹配检查放在方法第一行（包名不符直接返回或外层直接跳过），且内部判断不构造人类可读失败原因字符串（为调试编辑器单独保留 `explainTestSingleRule` 方法即可，热路径只做 boolean 快速短路）。
  6. 用户 `MODE_REGEX` 与 `extractRegex` 匹配改用带步数/长度上限的 `BoundedCharSequence`（参照 `TimeRules` 现成实现，限制最多输入 4096 字符、正则步数上限）或超时保护；`traverse` 回收所有 `getChild` 节点。
- **修改范围**：`A11yRuleEngine.kt`、`A11yRuleRepository.kt`（增加按包分桶缓存与编译版本号）、`SelectToSpeakService.java`（`tryCustomA11yRules` 前缀短路）。
- **潜在副作用**：缓存 Pattern 需确保规则编辑保存后立即失效（用单调递增的 `rulesRevision` 做缓存 key 即可）；预分桶后需保证内置规则（`targetPackage` 为空）对所有包仍生效；`BoundedCharSequence` 限制最大字符数后，极长自定义正则需要定位的超长文本尾部可能被截断（4096 上限远高于单页关键字段长度，需测试确认）。
- **回归风险**：低~中（不改匹配语义和正则表达式本身，仅改缓存、短路和异常规避；时间格式改用预编译解析器时需逐一核对 9 个 pattern 的解析结果一致）。
- **验证方式**：
  - 纯 JVM 微基准（JUnit 内循环，不依赖 Android Context 的重载）：对同一条含 `extractRegex` 的规则连续执行 `matchAndExtract` 10000 次，对比优化前后平均耗时与分配对象量（用 JUnit 断言或输出基准报告，人工评审记录，不作 CI 硬门禁防抖动）。
  - 正则等价回归：把现有 9 种 `parseTimeMillis` 测试输入跑遍，断言解析出的 epochMillis 与优化前完全一致；对恶意嵌套量词正则测试验证在预算内安全返回 false。
  - 验证未配置自定义规则的包调用 `tryCustomA11yRules` 时 `captureSnapshot` 调用次数为 0。
- **优化收益**：待验证（消除循环正则编译和 9 次异常栈构造属确定机制优化，具体耗时比例需基准测试实测）。

## PERF-008

- **问题编号**：PERF-008
- **问题名称**：确认弹窗恢复加密快照与去重指纹在主线程频繁执行 Keystore 加解密和 `SharedPreferences.commit()` 同步 fsync，且同一笔确认流程重复构建 3 次指纹
- **所属模块**：确认弹窗 / 持久化恢复 / SharedPreferences 锁
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/example/budgetapp/util/autotrack/AutoTrackConfirmRecoveryStore.java`；`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/miuix/MiuixAutoTrackConfirmScreen.kt`；`app/src/main/java/com/example/budgetapp/MainActivity.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/TransactionFingerprintStore.java`
- **涉及类**：`AutoTrackConfirmRecoveryStore`、`SelectToSpeakService`、`MiuixAutoTrackConfirmScreen`、`MainActivity`、`TransactionFingerprintStore`
- **涉及方法**：`AutoTrackConfirmRecoveryStore.save` / `load`、`persistConfirmationRecovery` / `persistConfirmationRecoveryFromActivity` / `persistActiveConfirmationRecovery`、`openConfirmPopup` / `presentConfirmPopup` / `dispatchNextPendingConfirmation` / `dismissAutoTrackSession`、`TransactionFingerprintStore.putAndCommit` / `reserve` / `releaseQuietly` / `isDuplicateExcludingReservation` / `currentBootCount`
- **代码位置**：`AutoTrackConfirmRecoveryStore.java` 行 403–431（`save`）、433–503（`load`）、526–532（Keystore AES-GCM `Cipher.getInstance` + `doFinal`）；`SelectToSpeakService.java` 行 2448–2488（同步封装与 `restoreConfirmationRecovery`）、2612–2681（入队分支主线程 `persistConfirmationRecovery`，2657 行）、2746（队列丢弃项分支主线程 persist）、2796–2815（`presentConfirmPopup` 构建指纹 + `persistConfirmationRecovery`）、2856（`dismissAutoTrackSession` 主线程 persist）；`MiuixAutoTrackConfirmScreen.kt` 行 525–530（`ON_PAUSE` 主线程持久化）、1172、1293、1370（保存点击与失败回调路径）、1202–1208 与 1323–1329（保存 onClick 主线程 `isDuplicateExcludingReservation`）；`MainActivity.java` 行 215–220（`onPostResume` 调 `restorePendingConfirmations`）；`TransactionFingerprintStore.java` 行 527–536、729–735（`currentBootCount` 每次 `Settings.Global.getInt`）、966–1000（HMAC 与 Keystore）
- **问题证据**：
  1. `AutoTrackConfirmRecoveryStore.save`（415–425 行）每次执行：`GSON.toJson(snapshot)`（快照含列表、字段字符串）→ AES/GCM 加密（每次新建 Cipher 实例、`init` 密钥句柄、`doFinal`——密钥 `SecretKey` 对象有缓存，但 AndroidKeyStore 的非对称/对称密钥操作仍需通过 Keystore Binder IPC 在系统安全服务中执行）→ 对密文 Base64 后调用 **`prefs.edit().putString(KEY_SNAPSHOT, encoded).commit()`**（同步写 XML 到磁盘并 fsync，空快照走 `remove().commit()`，同样 fsync）。空快照与重复写同一内容都没有去重跳过逻辑。
  2. 这些 `save` 全部发生在**主线程**：
     - 队列满/丢弃分支（`SelectToSpeakService.java:2746`）；
     - `openConfirmPopup` 入队时（2657 行，每次入队一笔新账单都做一次完整加密+fsync）；
     - `presentConfirmPopup` 展示弹窗时（2815 行）；
     - `dismissAutoTrackSession` 关闭会话时（2856 行，若还有排队项，紧接着 `dispatchNextPendingConfirmation` → `presentConfirmPopup` 又 save 一次，单次“关旧弹新”连续两次全量快照加密+fsync）；
     - Compose 页面 `LifecycleEventObserver` 的 `ON_PAUSE`（`MiuixAutoTrackConfirmScreen.kt:528`）：**用户每切一下确认窗、回到支付页或锁屏，`ON_PAUSE` 都在主线程跑一次加密+fsync**（`ON_PAUSE` 位于 Activity 生命周期切换的关键同步路径上，慢会直接卡住下一个 Activity 的启动显示）；
     - 用户在保存按钮 onClick（主线程 1293 行）点保存时，在投递数据库任务**之前**先 `persistActiveConfirmationRecovery()`（再一次加密+commit）；若入库回调失败又在主线程回调里 persist 一次（1232/1370 行）。
  3. `MainActivity.onPostResume`（219 行）每次主界面 resume 调 `restorePendingConfirmations` → 主线程调 `restoreConfirmationRecovery` → 在全局锁 `synchronized (PENDING_CONFIRM_LOCK)` 内执行 `AutoTrackConfirmRecoveryStore.load(context)`（虽然 `load` 在加密文件不存在时快速返回 null，但只要之前保存过非空快照且尚未被后续空快照 `remove()` 清掉，就会做 Base64 解码 + Keystore 解密 + Gson 反序列化）。
  4. 指纹存储层 `TransactionFingerprintStore`：所有 `putAndCommit` / `removeAndCommit` 都在全局 `synchronized (LOCK)` 内执行 **`prefs.edit()...commit()`**（256–258 行等），把“fsync 磁盘阻塞时间”也包在全局监视器锁里；而主线程保存按钮 onClick 同时调用 `isDuplicateExcludingReservation`（`synchronized (LOCK)`）与 `currentBootCount`（729–735 行每次查 `Settings.Global.getInt`——一次跨进程 Binder IPC 到 system_server 读 SettingsProvider！）和指纹字符串解析。后台 `Engine` 在做 reserve/release 或 `record` 时如果正持有 `LOCK` 做 `commit()` fsync，主线程保存按钮就会卡在 `synchronized (LOCK)` 上，形成典型的“主线程被后台磁盘 fsync 间接卡死”。
  5. **指纹重复构建**：同一次识别在 `AutoAccountingEngine.processOne`（`buildFingerprint`）已构建过一次指纹；`presentConfirmPopup`（2796 行）拿到 `req` 后**重新 `TransactionFingerprintStore.build(...)` 构建一次**（内含金额换算、商户规范化、`SHA-256` 或摘要计算）；Compose 保存按钮 onClick（`MiuixAutoTrackConfirmScreen.kt:1295-1321`）又第三次 `buildWithIdentifiers(...)` 重新规范化商户并重算。三次构建对于用户没改字段的场景结果完全相同。
  6. 恢复策略注释声称使用 `commit()` 是为了“进程立即被杀也不丢待确认队列”——这个可靠性目标值得保留，但实现成“每次状态微变都在主线程 commit 整份快照”，用错了持久化粒度与执行线程。
- **产生原因**：把“崩溃恢复一致性”等价于“所有调用点同步主线程 commit”；缺少 dirty 检查与合并去抖；指纹对象在层间没有透传导致重复计算；Keystore HMAC（`hmacSha256`）和 `Settings.Global` 读取放在高频查重函数里。
- **对用户的影响**：弹窗出现前、连续两笔弹窗交接、用户把弹窗切到后台再切回、点击“记一笔”保存的瞬间，都可能出现可见卡顿（几十~几百毫秒，具体取决于闪存 fsync 速度与 Keystore 服务繁忙度）；极端情况下主线程被 `LOCK` 内的后台 commit 卡住触发 ANR。同时因 `persistConfirmationRecovery` 在 `openConfirmPopup` 入队时已执行，对“同一笔”的重复触发也会重复加密写盘。
- **资源消耗影响**：大量 Keystore Binder IPC、AES-GCM Cipher 分配、Gson 序列化/反序列化、SP XML 全量重写 + fsync 磁盘 IO、`Settings.Global.getInt` Binder IPC；同一把 `PENDING_CONFIRM_LOCK` 与指纹 `LOCK` 在高并发下锁竞争加剧。
- **优化方案**：
  1. **恢复存储改为“内存即时更新 + 后台专用单线程串行原子文件落盘（或后台 SP commit 合并去抖）”**：
     - 新建专用单线程 `recoveryStoreExecutor`（或复用低优先级 IO 线程，与 `databaseWriteExecutor` 解耦以免被事务堵塞）。
     - `save(snapshot)` 在主线程只做**轻量不可变快照拷贝并递增 `stateVersion`**，立即返回，投递到 `recoveryStoreExecutor`；worker 内先检查 `version` 是否已过期（只写最新版，天然合并掉 0.5 秒内连续的 ON_PAUSE/开关窗写盘），仅当快照内容哈希与上次已写内容不同才加密写盘。
     - 持久化目标改为 `filesDir` 下的私有文件 `confirm_recovery.json.enc`，用**写 `.tmp` + flush/fsync + `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`** 原子替换（比 SP 全文件 XML 序列化更干净，也不污染默认 prefs），把 Keystore 加解密与文件 fsync 全部移到后台线程。首次启动恢复由后台异步读入后再回调更新 UI（或用现成的 SP 版本号快速检查是否存在快照，存在时才后台 load）。对于“用户点保存后 App 立即被强杀”的极端窗口，可在确认“保存事务已提交”后通过后台任务优先队列立即清快照（落库事务本身已持久化，账单不会丢，快照只是用来恢复未确认的弹窗，因此丢失“最后一次取消快照”的风险极低，需测试验证恢复语义）。
  2. 避免无变化重复写：比较内存中上次序列化的明文 JSON hash 或快照版本号，内容未变直接跳过加密与 IO（例如连续 `present` 同一项、`ON_PAUSE` 时内容未改）。
  3. **指纹复用与瘦身**：
     - `AutoTrackConfirmItem` 透传 Engine 已经构建好的 `Fingerprint`（或保存 `fingerprintKey` 字符串），`presentConfirmPopup` 仅在用户修改了金额/商户/订单号等指纹相关字段后才重新 build；Compose 保存按钮复用初始指纹并在 onValueChange 改金额/订单号时标记 dirty 重算，不再每次点击都 build 三遍。
     - `currentBootCount` 在进程内做缓存（BOOT_COUNT 在一次开机内不变，配合 `SystemClock.elapsedRealtime()` 单调时钟已可保证重启失效——现有代码本来就是 elapsedRealtime + bootCount，重启后 `elapsedRealtime` 归零本身就会使旧时间戳 `now - saved > window` 失效或异常，缓存 bootCount 每秒/每 N 分钟最多读一次 Binder 即可）。
     - 将 `TransactionFingerprintStore` 的 `LOCK` 内 `commit()` 改为：锁内只更新内存状态并生成最新待序列化字符串 → 释放锁 → 由单线程 IO 执行器合并写盘，把 fsync 移出 `LOCK`。对于 `isDuplicateExcludingReservation`（527–536 行，查的是 SP 的精确/短窗口表并排除本弹窗 `reservedAt` 自占位，与事务内查 Room `auto_track_fingerprints` 的 `isPersistedDuplicate` **查的是两套存储，作用不同，不能简单删除以免漏拦并发保存中的跨通道项**）：**把它从主线程保存 onClick 中移出，放到保存任务投递到 `databaseWriteExecutor`（或专用串行保存执行器）后的第一步执行**，并在后台原子完成“复核 SP 排除自占位 → 若通过则继续写库/在事务内查 Room 指纹”，主线程 onClick 只做一次内存防连点标记（按钮置灰/禁用）后立刻返回，任何后台判重不通过再走已有的 `onDuplicate` 主线程回调提示“该笔账单已由其他通道保存，已跳过重复入账”（`MiuixAutoTrackConfirmScreen.kt:1374-1376` 已具备该 UI 分支）。
- **修改范围**：`AutoTrackConfirmRecoveryStore.java`、`SelectToSpeakService.java`（持久化/恢复封装，2448–2488 行）、`MiuixAutoTrackConfirmScreen.kt`（移除保存 onClick 主线程 `isDuplicateExcludingReservation` 与多余 pre-save 加密 commit；`ON_PAUSE` 调轻量内存快照提交）、`MainActivity.java`（恢复改为触发异步恢复或仅在有待恢复标记时调度）、`TransactionFingerprintStore.java`（bootCount 缓存与锁内 commit 瘦身）。
- **潜在副作用**：异步落盘后，若用户刚把确认窗切到后台，App 进程在几毫秒内被系统强杀，最后一次快照可能尚未写入磁盘，导致重进 App 后恢复的是上一版快照（影响：少恢复最近一次文本框未保存的临时修改或队列最新状态）。缓解：快照每次状态变化立即更新**内存队列**（同进程内不因旋转/配置变化丢失），落盘 debounce 窗口控制在 200~300ms，并在 Activity `onStop` 投递高优先级立即写（仍在后台线程跑，只与下一个 Activity onCreate 并发）。把主线程 `isDuplicateExcludingReservation` 预查移到后台保存任务首步后，SP 排除自占位复核与 Room 事务内指纹拦截仍全部保留，两层查重语义均不变；需确保后台复核不通过后投递的是 `onDuplicate`（而非 `onFailed`）回调，并逐分支核对普通保存（`saveTransactionToDatabase` 2978 行重载）与转账保存（`saveTransferToDatabase` 3308 行重载）都已把 `onDuplicate` 接到 Compose 的对应回调分支（已核实普通保存 `2978-2999` 与转账 `3398-3401` 均支持 `onDuplicate`，Compose 在 1236/1374 行已处理）。
- **回归风险**：中高（涉及防丢数据恢复承诺与防重复入账门禁，必须靠测试证明可靠性不回退）。
- **验证方式**：
  - 恢复一致性测试：模拟添加 3 个待确认草稿 → 立即模拟进程重启（清静态队列并重新初始化）→ 后台恢复完成后断言 3 个草稿完整恢复且顺序/金额/备注不丢；再测试“保存成功落库后清空快照，重启不再恢复该草稿”。
  - 主线程阻塞测试：Perfetto 跟踪点击保存到弹窗关闭的 trace，确认主线程无 `SharedPreferencesImpl$EditorImpl.commit`、`Cipher.doFinal`（Keystore IPC）或 `Settings.Global.getInt` 调用。
  - 并发重复测试：后台高速 `record` 指纹同时主线程点击保存，验证主线程无 >16ms 锁等待，且重复保存仍被事务内指纹拦截并走 `onDuplicate`。
- **优化收益**：待验证（消除主线程 Keystore IPC 与同步 fsync 为确定机制收益，具体帧耗时改善需 Perfetto 实测）。

## PERF-009

- **问题编号**：PERF-009
- **问题名称**：自动记账引擎 2 线程固定池无界队列把实时确认请求与耗时图片 OCR/AI 请求混排，入队前不去重且大图字节驻留队列，实时确认分支还执行无效的指纹 `reserve`→`release` 两次同步 `commit`
- **所属模块**：自动记账统一引擎（线程调度 / 内存 / 队列延迟）
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/example/budgetapp/automation/AutoAccountingEngine.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/TransactionFingerprintStore.java`
- **涉及类**：`AutoAccountingEngine`、`TransactionFingerprintStore`、`OfflineScreenshotRecognizer`
- **涉及方法**：`processAsync`、`processDraftsAsync`、`process`、`processOne`、`prepare`、`claimRecentRequest`、`TransactionFingerprintStore.reserve` / `releaseQuietly`
- **代码位置**：`AutoAccountingEngine.java` 行 57-63（2 线程池与队列）、76（`byte[] imageBytes`）、166-219（`process` 内 claim 去重与图片 OCR）、518-552（`processOne` 中 `reserve`、实时分支 `releaseQuietly`）、1157-1179（`claimRecentRequest`）；`TransactionFingerprintStore.java`（`reserve`/`release` 内的 `putAndCommit`）
- **问题证据**：
  1. `AutoAccountingEngine` 核心线程池为 `Executors.newFixedThreadPool(2)`（57 行），底层是**无容量上限的 `LinkedBlockingQueue`**（默认 `Integer.MAX_VALUE`）。`processAsync` / `processDraftsAsync` 只是简单 `EXECUTOR.execute(...)` 投递。
  2. 去重函数 `claimRecentRequest` 是在工作线程执行 `process` **从队列取出任务之后**才调用（166 行），入队侧没有任何去重或队列长度上限：上游（如无主线程修复前的多轮扫描/通知轰炸）短时间投递 200 个任务，这 200 个 `Request` 对象全部进入无界队列，出队后才发现重复被丢弃。
  3. `Request` 持有 `public byte[] imageBytes`（76 行）——图片原始字节可能为几百 KB 到数 MB；图片请求入队后若排在慢任务后面，这些大图 `byte[]` 会在队列中长期驻留 Java 堆，且无法被 GC 回收，造成明显堆峰值与 GC 压力。
  4. 实时无障碍/通知/短信文本请求（要求几十~几百毫秒内弹出确认窗）与非实时图片/AI 请求共用同一 2 线程池：非实时图片任务在 `process` 内若需要 OCR（raw 为空或走图片分支）会**同步执行** `OfflineScreenshotRecognizer.extractTextBlocking`（203 行——内部依次尝试 HyperAI、PP-OCR ONNX 或 ML Kit `Tasks.await(..., 10, TimeUnit.SECONDS)` 最长阻塞 10 秒）；若 `allowAiClassification` 为 true（非实时草稿等入口）还会在该工作线程同步发起网络 AI 分类请求。一旦有两个慢图片/网络任务同时占用 2 个核心线程，后续所有实时弹窗任务在队列中排队等待，用户付款后迟迟看不到确认弹窗（核心业务可用性问题）。
  5. `processOne`（518–541 行）对**即将走确认弹窗**的请求仍执行：先 `TransactionFingerprintStore.isPersistedDuplicate` 查询 Room 指纹表（耗时一次 SQL）→ 调用 `reserve` 写 SP 预留（锁内 `putAndCommit` fsync，并解析序列化字符串）→ 发现 `realtimeConfirm` 为 true（529–536 行逻辑强制实时确认）后立刻 `releaseQuietly`（再次在锁内解析 SP 字符串、`putAndCommit` 写盘删除预留）→ 构建 `AutoTrackConfirmItem` 返回。也就是说，**每次实时弹窗候选都会做两次全局锁内的 SP 全量字符串解析与同步磁盘 commit，随后又把写入的数据立刻删掉**！
- **产生原因**：所有来源统一塞进同一个“通用处理”入口未做快慢分离与优先级队列；早期为“引擎自动落库（AUTO_POST）”设计的 reserve/release 防并发重机制在后来“实时一律改弹确认窗”后仍留在实时分支执行；去重放在 worker 内是为了方便但没考虑队列堆积。
- **对用户的影响**：连续扫码支付、边聊天边弹通知、或刚保存了一张截图又发生一笔实时支付时，确认弹窗延迟不可控（极端情况下被慢 OCR/AI 任务阻塞数秒至十秒）；大批量导入/图片批处理时内存占用升高、GC 卡顿；高频触发下后台大量无效 fsync 耗电。
- **资源消耗影响**：无界队列内存占用线性增长；大图 byte[] 堆驻留引发 GC；实时分支每次候选 2 次 SP `commit()`（含 XML 全量写盘 fsync）+ 1 次 Room 查询 + 多次 `synchronized(LOCK)` 锁竞争。
- **优化方案**：
  1. **快慢队列分离**：
     - 实时文本/通知/无障碍确认请求走专用高优先级执行器（例如单线程或 2 线程的实时轻量解析池，只跑无网络、无同步图片 OCR 的纯文本 `DecisionEngine` 与指纹判断）；图片 OCR / 网络 AI 分类 / 批量草稿放独立的有界执行器（如 2 线程有界队列，满时拒绝/合并并给用户明确反馈，绝不无限堆积 `imageBytes`）。或者用单个有优先级的 `ThreadPoolExecutor`（优先级阻塞队列）让实时请求插队，且严格禁止慢网络/同步 10s OCR 跑在实时线程里（推荐前者，物理隔离最简单可靠）。
     - 图片字节在进入队列前先做降采样/限制大小或只传 contentUri/filePath 由 worker 惰性读取解码，不在 `Request` 中保留原图全尺寸 `byte[]`（若必须传 byte[]，入队前校验队列深度上限）。
  2. **入队前预去重**：在 `processAsync` 投递前就在锁内执行轻量的 `claimRecentRequest`（或同时记录 inflight key），队列内只保留未处理的唯一 key；`process` 结束后释放 inflight 标记。这样重复触发根本不进队列，无需携带大对象排队。
  3. **去掉实时弹窗分支的 reserve/release 空转**：将 `reserve()` 从公共 `processOne` 中移到“确定执行非实时自动落库分支”（`!realtimeConfirm` 且允许 AUTO_POST）时才调用；实时确认弹窗分支只做轻量的只读 `isDuplicate` 检查（甚至只检查精确指纹是否存在），然后直接 `buildConfirmItem` 交给确认队列，不再 reserve→release。
  4. 图片 OCR 本身设置合理的端到端超时（例如 3~5s 总预算，避免 ML Kit `Tasks.await` 单独 10s 叠加 ONNX 尝试把总耗时拉得很长）。
- **修改范围**：`AutoAccountingEngine.java`（队列拆分或优先级、入队去重、图片加载与超时、`processOne` reserve 位置），`OfflineScreenshotRecognizer`（超时参数可选收紧，不改默认识别准确率）。
- **潜在副作用**：物理拆池后，非实时草稿任务比原来更晚处理完（后台批处理吞吐略降是预期行为，换来实时弹窗不被堵）；去掉实时 `reserve` 后，同一笔实时弹窗在“用户还没点保存”期间不会写 SP 预留——这本来就没有必要，跨通道并发防重已由弹窗队列合并和保存时的精确指纹/Room 事务判重负责（见 PERF-002/008 联动方案），需通过并发测试确认。
- **回归风险**：中（调度层改动，不改变任何识别规则与阈值；实时仍全部弹窗，不会静默入账）。
- **验证方式**：
  - 压力场景：先同时提交 2 个带大图且模拟慢 OCR（桩注入延迟 3s 或禁用 ONNX 强制 ML Kit）的非实时请求，再立刻提交 5 个实时无障碍文本请求，测量从 `processAsync` 到收到 `CONFIRM_POPUP` 回调的耗时（Perfetto / `SystemClock.elapsedRealtime` 日志埋点）——优化后实时请求不应排在 OCR 后面等待数秒。
  - 队列内存检查：投递 100 个重复图片任务，验证入队去重生效且队列中不会堆积 100 份 `imageBytes`（`dumpsys meminfo` 观察）。
  - 验证 `AutoAccountingPolicyTest` 等引擎策略单测通过，实时请求 100% 返回 `CONFIRM_POPUP`。
- **优化收益**：待验证（消除实时路径 2 次 SP commit 为确定性收益；弹窗延迟尾部分位改善幅度需专项测试实测）。

## PERF-010

- **问题编号**：PERF-010
- **问题名称**：用户分类规则每次匹配都从 SharedPreferences 读取并全量 JSON 反序列化无缓存，命中收集后全排序；`DecisionEngine` 每次独立决策重建分类树并重复规范化商户
- **所属模块**：自动分类 / 规则引擎（CPU 与对象分配）
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/example/budgetapp/util/AiCategoryRuleManager.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/DecisionEngine.java`；`app/src/main/java/com/example/budgetapp/recognition/DefaultCategoryRules.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/MerchantCategoryMemory.java`
- **涉及类**：`AiCategoryRuleManager`、`DecisionEngine`、`DefaultCategoryRules`、`MerchantCategoryMemory`
- **涉及方法**：`AiCategoryRuleManager.getRules` / `findMatchingRule` / `applyRules`、`DecisionEngine.decideInternal` / `resolveCategory` / `matchUserRuleChoice` / `buildSubject` / `userRuleSubject`、`DefaultCategoryRules.buildActiveTree`、`MerchantCategoryMemory.lookup`
- **代码位置**：`AiCategoryRuleManager.java` 行 32-48（`getRules` 每次 `new JSONArray`）、237-269（`findMatchingRule` 收集全部匹配再 `Collections.sort` 并循环 `getSubCategories`）；`DecisionEngine.java` 行 322-351（`ACTIVE_TREE_SCOPE` 每次 decide 创建并 remove）、340（`activeTree()` 每次构建）、548-556（`userRuleSubject` 规范化）、558-592（`matchUserRuleChoice` 内 570/582 行调 `findMatchingRule`）、810-870（`resolveCategory` 813 行再规范化、`851` 再 `findMatchingRule`、`865/868` 两次 `lookup`）
- **问题证据**：
  1. `AiCategoryRuleManager.getRules`（32-46 行）**没有任何内存缓存**：每次调用都 `sp.getString(KEY_RULES_JSON, "[]")` 然后 `new JSONArray(rulesJson)` 遍历每个 `JSONObject` 解析构造 `CategoryRule` 对象列表。
  2. `findMatchingRule`（237-269 行）每次执行：先读当前启用分类列表（`CategoryManager.getExpenseCategories`/`getIncomeCategories` 等）→ 调 `getRules(context)` **全量反序列化 JSON** → 遍历所有规则找 `compareForMatch` 条件匹配项放进 `matched` ArrayList → `Collections.sort(matched, ...)` → 取 `matched.get(0)`，随后对部分规则循环 `CategoryManager.getSubCategories` 检查二级分类有效性。其实只需要“单次遍历按比较器找最优的一个规则”（O(R) 无需排序），或者保存时预排好序后缓存列表直接顺序找第一个命中。
  3. 单笔交易决策路径中 `findMatchingRule` 至少被调用两次：`DecisionEngine.matchUserRuleChoice`（570 或 582 行，仅按关键词主体匹配层）与 `resolveCategory`（851 行）各调一次（若走特定分支可能更多）——意味着**同一笔账单要把整个用户规则 JSON 解析两遍**！批量导入/重分类调用 `classifyImported` 时按每笔账单叠加，N 条账单 × M 条规则 → `O(N × M)` 的 JSON 解析与对象创建。若用户有 200 条规则，处理 10,000 条导入账单会产生 200 万次以上的 `CategoryRule` 对象构造和 2 万次全量 JSONArray 解析！
  4. `DecisionEngine` 的分类树缓存 `ACTIVE_TREE_SCOPE` 是 ThreadLocal，但 `decide` 每次调用都在 finally `ACTIVE_TREE_SCOPE.remove()`（349 行），因此**每一笔账单都重新执行一次 `DefaultCategoryRules.buildActiveTree(context, active)`**（重新遍历分类层级、构建子分类 Map 树结构），下一笔再建一遍。`classifyImported`（322–332 行）外层有 scope 复用保护（好），但 `AutoAccountingEngine` 每笔实时调 `decide` 时无外层 scope，逐笔重建。
  5. 商户规范化重复执行：`userRuleSubject`（553 行）调 `MerchantNameFilter.canonicalMerchant`（或等价规范化），`resolveCategory` 813 行又做一次 `canonicalizeForMatch`；`MerchantCategoryMemory.lookup`（865、868 行）对 `lookupMerchants` 最多连续两次做带 SP 读取/清洗的查询。
- **产生原因**：用户规则数量预期较小时直接“每次读 SP JSON 最简单”，未设置“写时失效”的缓存；`ACTIVE_TREE_SCOPE` 设计只覆盖显式开启的批处理作用域，实时单笔决策没有跨笔共享只读树；新旧分类层级叠加时多次走不同规则匹配入口造成重复查询。
- **对用户的影响**：用户自定义规则较多时，自动识别弹窗分类计算变慢；批量导入银行/微信/支付宝账单并开启自动分类预演或导入时，分类阶段耗时呈超线性放大，导入界面进度条卡顿或长时间等待；高频规则解析产生大量短命对象导致 GC 抖动。
- **资源消耗影响**：大量 `JSONArray`/`JSONObject`/`CategoryRule` 重复分配、字符串解析 CPU、分类树 HashMap/ArrayList 每单重建开销、`CategoryManager` 列表读取开销。
- **优化方案**：
  1. 给 `AiCategoryRuleManager` 增加**带版本失效的不可变规则缓存**：维护 `@Volatile private static List<CategoryRule> cachedRules` 与 `@Volatile private static long rulesVersion`；所有修改规则的方法（`upsertRule`、删除、导入恢复、开关切换）在写 SP 后递增版本（或用 `SharedPreferences.OnSharedPreferenceChangeListener` 监听 KEY_RULES_JSON 自动失效，覆盖所有写入路径，含外部 `putString`）。匹配时直接使用缓存的不可变 List，按 `priority` 降序、`scope` 宽度预先排好序保存（保存/构建缓存时排一次序），查找时单次循环取第一个匹配项立即返回，删除 `matched` 临时列表和每次 `Collections.sort`。
  2. 合并单笔决策中重复的分类规则匹配：`matchUserRuleChoice` 与 `resolveCategory` 不要各自调一次 `findMatchingRule`——在 `decideInternal` 开始时计算一次 `RuleMatch bestUserRule = AiCategoryRuleManager.findMatchingRule(...)`，后续各层按需读取该结果（或确保 `findMatchingRule` 缓存结果在单次 decide 内复用），保持各层优先级语义完全不变。
  3. 分类树 `activeTree` 同样改为按“启用分类集合版本”缓存的不可变树（同样通过 `SharedPreferences.OnSharedPreferenceChangeListener` 监听分类开关与列表变更失效），使实时 `decide` 跨账单复用同一棵只读树，不再每次新建/销毁 ThreadLocal Map。商户规范化结果在 `DecisionInput` 构建时算一次存为局部变量传递。
  4. 二级分类有效性检查中 `CategoryManager.getSubCategories` 的返回结果在单次规则匹配/缓存构建时预取，避免循环内反复读 SP/JSON。
- **修改范围**：`AiCategoryRuleManager.java`、`DecisionEngine.java`、`DefaultCategoryRules.java`（仅提供带版本缓存的获取方式，不改分类优先级规则和匹配正则）。
- **潜在副作用**：缓存失效监听漏掉某种修改路径（例如 `BackupManager` 直接 `sp.edit().putString(KEY_RULES_JSON, ...)` 恢复规则）会导致新规则不生效——用 `OnSharedPreferenceChangeListener` 注册在 Application 级 prefs 单例上可覆盖**所有**通过该 SharedPreferences 实例的写入，比手动在几十个地方清缓存可靠。预排序后规则匹配顺序必须与现在 `compareForMatch` 排序后的 `matched.get(0)` 完全一致（比较器完全同一套即可保证）。
- **回归风险**：中低（只改缓存与查找算法，不改规则内容、优先级权重和分类兜底顺序）。
- **验证方式**：
  - 纯 JVM 测试（需 Context 的部分用仪器测试或注入规则列表的纯函数重载）：构造 500 条用户规则，连续匹配 5000 笔账单，测量总耗时与 `CategoryRule` 分配情况；修改规则后立即匹配验证新规则即时生效（缓存正确失效）；对比随机生成的 1000 组 (text, rules) 输入下优化前后 `findMatchingRule` 返回值 100% 相同（差分测试）。
  - 导入性能测试：用 1k / 10k 条账单在隔离环境实测预演分类总耗时（本次仅制定测试方案不执行）。
- **优化收益**：待验证（消除重复 JSON 反序列化与排序为确定性机制收益，具体毫秒数由基准实测）。

## PERF-011

- **问题编号**：PERF-011
- **问题名称**：WebDAV 自动同步每次全量物化所有数据表并产生 JSON String、byte[]、ByteArrayOutputStream 四份大数据内存拷贝；计划明细 N+1 查询、每次 MKCOL 探测、PUT 与 MOVE 分属两套网络栈且不支持 MOVE 时上传两次全量包
- **所属模块**：数据备份与 WebDAV 自动同步（内存峰值 / 网络 IO / 耗电）
- **严重程度**：高（注：`webdav_auto_sync` 与 `webdav_dirty` 需用户开启 WebDAV 自动同步后才触发，默认关闭；开启后每次记账变更即触发）
- **所在文件**：`app/src/main/java/com/example/budgetapp/BackupManager.java`；`app/src/main/java/com/example/budgetapp/util/SecretStore.java`
- **涉及类**：`BackupManager`、`SecretStore`、`WebDavClient`（上传链混合使用 `HttpURLConnection` 与 `OkHttpClient`）
- **涉及方法**：`triggerAutoUploadIfEnabled`、`scheduleAutoUpload`、`executeAutoUpload`、`uploadToWebDAV`、`populateV9Data`、`putZipBytesToWebDav`、WebDAV `mkcol` / `move` 私有方法
- **代码位置**：`BackupManager.java` 行 3600–3830（自动同步状态机、`flushPendingAutoUploadIfNeeded`、密码 `SecretStore.getSecret` 调用点 3772）、3816–3835（全量 `getAllTransactionsSync` 等物化）、3250–3330（`uploadToWebDAV` 全量查询、`populateV9Data`、Gson 转 String、`ZipOutputStream` 内存压缩、MKCOL、PUT `.tmp` 与 MOVE 分支）、3340–3400（`putZipBytesToWebDav` 用 `HttpURLConnection`）、3393–3412（`populateV9Data` 循环 `getEntriesSync(plan.id)`）
- **问题证据**：
  1. **全量表物化 + N+1**：每次触发上传都重新查全部核心表（`getAllTransactionsSync` 全字段全量账单 + 资产、目标、预算、周期规则、模板、快照、存钱计划、报销单等十余张表，`data.transactions` 包含完整字段）。`populateV9Data`（3399–3405 行）对每个 `SavingPlan` 循环执行 `savingPlanDao.getEntriesSync(plan.id)`——典型 N+1 查询（有 P 个存钱计划就多执行 P 次 SQL 往返，可一次 `SELECT * FROM saving_plan_entries` 后在内存 groupBy 或一次 join 查询完成）。
  2. **四份全量大数据拷贝驻留同一方法栈**：`String json = gson.toJson(data)`（整个账本 JSON 字符串在 Java 堆中为 UTF-16 char[]，1 个中文/ASCII 字符占 2 字节；5 万条账单 JSON 若 25MB 文本，仅 `char[]` 就约 50MB）→ `byte[] raw = json.getBytes(StandardCharsets.UTF_8)`（又分配 25MB byte[]）→ `ZipOutputStream` 写入 `ByteArrayOutputStream baos`（内部 byte[] 扩容多次倍增，峰值还可能保留旧数组）→ `byte[] zipBytes = baos.toByteArray()`（**再完整复制一份**压缩后 byte[]）。上传返回后局部变量才出栈可被 GC 回收——每次上传期间堆中同时存在：全部实体对象列表 + Gson String + raw byte[] + baos 内部 byte[] + zipBytes，在 50,000 条账单规模下瞬时堆峰值极易达到数百 MB（Manifest **未设置 `android:largeHeap`**），低配 4GB/6GB 内存手机极易触发 OOM 或严重 GC 抖动。
  3. **每次 MKCOL**：上传前无条件发一次 `MKCOL` 创建远端目录请求（连接超时 5 秒，读取/响应开销），目录平时早已存在（服务器返回 405 属常态，代码忽略，但每次上传多一次 HTTP 往返）。
  4. **两套网络栈与连接不复用**：PUT 文件用原生 `HttpURLConnection`（`putZipBytesToWebDav`），而 MOVE 重命名用 `OkHttpClient`（两者 TLS 配置/连接池完全独立，`HttpURLConnection` 未与 OkHttp 共享连接池），每次上传都是新建 TCP + TLS 握手，不能复用 KEEP-ALIVE 连接，上传完 MOVE 又换一次新连接。
  5. **不支持 MOVE 时双次全量上传**：首选流程是 `PUT file.tmp` → `MOVE file.tmp → file.zip`。若服务器不支持 MOVE（返回 501/405 等），代码在已经完整 PUT 上传了 `.tmp` 之后，**又执行一次 `putZipBytesToWebDav` 把同样大小的 zip 完整上传一遍到正式路径，最后再 DELETE `.tmp`**——上行流量和时间直接翻倍。
  6. 每次上传成功后保存时间戳、失败触发 15s/60s 两次全量重试（重试时**重新全量查库 + 重新全量 JSON 序列化 + 重新压缩**，不是复用已生成的 zip 包重传网络）。
- **产生原因**：早期同步实现为图省事全部基于内存 byte[] 和全量 Gson 导出；自动同步功能后续在手动备份基础上直接加防抖与重试，未做增量/差量同步或流式落盘；网络调用混用了不同时期写的两套工具方法。
- **对用户的影响**：开启自动同步且账单较多（尤其 1 万~10 万条）时，每次记一笔账 3 秒后后台都会发生一次全量打包上传，出现短时发热、掉电加快、后台内存飙升（可能挤占系统给其他后台进程的内存预算，间接影响无障碍/通知服务存活）；网络差时同一包反复全量上传耗电耗流量。
- **资源消耗影响**：数百 MB 级瞬时堆峰值、多次大数组分配复制触发 GC、大量 CPU gzip 压缩（重复重试重复压缩）、每次 MKCOL + 2 次新 TLS 连接（异常时共 4 次）及失败重试 3 倍全量流量。
- **优化方案**：
  1. **流式临时文件 ZIP 上传**：将备份 ZIP 流式写入应用私有缓存文件（如 `cacheDir/webdav_backup_<ts>.zip.tmp`，`FileOutputStream` → `ZipOutputStream` 直接 `gson.toJson(data, writer)` 用流式 `JsonWriter` 逐表逐对象写出，不生成整份 `json` 字符串），写完获取 `file.length()`，使用 OkHttp `RequestBody`（基于文件的 `asRequestBody()` 流式发送）以固定长度上传。上传完成（无论成功失败）`finally` 删除临时文件。把 4 份内存拷贝降为 8KB~64KB 固定缓冲流，堆峰值从 O(账本大小) 降到 O(常量)。
  2. **复用单一 OkHttpClient 连接池**完成 MKCOL/PUT/MOVE/DELETE；OkHttp 自带连接复用、超时统一与 TLS 配置，避免 `HttpURLConnection` 与 OkHttp 切换。
  3. **消除每次 MKCOL 与双次 PUT**：
     - 在本地 SP 记录“已成功校验远端目录存在的标记 + 账号/根目录哈希”，仅首次配置或目录变更或 PUT 返回 409（父目录不存在）时才补发 MKCOL。
     - 不支持 MOVE 的服务器做能力缓存（记住该 WebDAV 服务器支持 PUT+MOVE 还是仅 PUT）：对不支持 MOVE 的服务器直接 PUT 正式文件名（或 PUT 到一个永久覆盖的 `latest` 名称），不要先传 `.tmp` 再原样传一遍。
  4. **修复 `populateV9Data` N+1**：DAO 增加 `getAllEntriesSync()`（一次查全表）后在内存按 `planId` 分组挂到对应 `SavingPlan`，1 次 SQL 替代 P 次 SQL。
  5. **重试复用本地已打包 zip 文件 + 增量合并判断**：若数据在上传失败后没有再次变更（用 `dirtyGeneration` 版本号判断），15s/60s 重试直接重传同一个临时 zip 文件（重试完再删），不重新查库压缩；若期间有新数据写入则按既有 dirty 机制调度下一次最新快照。进一步（P3 长期）可考虑只打包自上次成功同步后变更的增量记录（需服务端合并支持，非本期必需）。
  6. `SecretStore.getSecret`（Keystore 解密 WebDAV 密码）放在同一后台上传线程缓存本次执行内引用，避免一次上传链多次调用解密（当前已主要在后台线程，保留）。
- **修改范围**：`BackupManager.java`（`uploadToWebDAV`、自动上传重试/文件缓存逻辑、`populateV9Data`）、`SavingPlanDao.java`（增加一个查询全表条目的 `@Query` 方法）、WebDAV 私有请求方法改为 OkHttp（或复用现有 `WebDavClient`）。**不改备份 ZIP 内的 JSON 格式、字段名和版本号**，保证恢复端 `importFromZip` 完全兼容！
- **潜在副作用**：写本地临时 zip 文件占用 flash IO 和磁盘空间（100MB 级备份约几十 MB zip，移动闪存可承受，上传后必须 `finally` 清理防堆积）；直接 PUT 正式文件名在“不支持 MOVE 的服务器”上传中途失败时可能损坏远端旧备份（原方案先传 tmp 本来是为原子性，但它在失败兜底时本就已经做了直接 PUT 正式文件这一不原子操作——为更安全可建议不支持 MOVE 的服务器上传备用文件名 `booka_latest_put.zip` 供恢复优先选用，或者保持 tmp 但把失败兜底改为“若 tmp 已完整 PUT 成功，则改用服务端 COPY 或下载校验而非重传”，方案评审时按主流 NAS WebDAV 支持 MOVE 的实际情况选最简单可靠分支）。必须确保格式向后兼容不变。
- **回归风险**：中（备份与恢复属数据安全敏感路径，格式绝不能变，重点测 WebDAV 各种返回码下的行为与恢复 100% 还原）。
- **验证方式**：
  - 搭本地测试 WebDAV 服务（测试环境独立容器/局域网 NAS 测试账号，严禁动用户真实生产 WebDAV）：
    ①支持 MKCOL+PUT+MOVE+DELETE 的标准服务；
    ②模拟不支持 MOVE（MOVE 返回 405）的服务；
    ③模拟 PUT 首次超时、第二次成功的服务。
    用 WireMock/MockWebServer（若加测试依赖需用户批准；也可用测试源码自带 `com.sun.net.httpserver.HttpServer` 在 JVM 单测起本地 HTTP Server，**零新增依赖**，只需注意 Java 模块访问）验证请求序列、重试次数、MOVE 失败不重传全量（优化后）。
  - 内存峰值对比：在隔离测试库填充 1,000 / 10,000 / 50,000 条模拟账单（字段长度模拟真实备注），触发打包上传时用 `Debug.getPss()` / Profiler Memory 记录峰值与 GC 次数，对比优化前后（结果填入 `PERFORMANCE_BASELINE.md`，未测前标待测）。
  - 恢复兼容性测试：上传产物下载后用现有 `importFromZip` 恢复到全新隔离测试库，核对账单数、金额总和、资产余额与源库 100% 一致。
- **优化收益**：待验证（消除 4 份全量内存拷贝为确定性结构性改善，具体 PSS 峰值降低与上传耗时缩短需实测）。

## PERF-012

- **问题编号**：PERF-012
- **问题名称**：`transactions` 表维护 12 个索引造成显著写放大，多处核心 SQL 无法有效利用索引（无 `isSettled` 前导列、`OR` 组合、`note` 无索引、`LIKE '%...%'` 前导通配），且保活服务今日收支 SQL 漏了 `includeInTotal` 账本过滤导致口径不一致
- **所属模块**：数据库（索引设计 / SQL 效率 / 查询口径）
- **严重程度**：高
- **所在文件**：`app/src/main/java/com/example/budgetapp/database/Transaction.java`；`app/src/main/java/com/example/budgetapp/database/TransactionDao.java`；`app/src/main/java/com/example/budgetapp/service/KeepAliveService.kt`
- **涉及类**：`Transaction`（Room 实体）、`TransactionDao`、`KeepAliveService`
- **涉及方法**：`findPotentialDuplicatesSync`、`getAccountFundLogTransactionsLive`、`getFilteredTransactions` / `getFilteredTransactionsByLedger`（及 Sync/Live 变体）、`getTotalAmountByTypeLive`、`getMonthsWithDataSync`；`KeepAliveService.observeTransactions`
- **代码位置**：`Transaction.java` 行 9-23（12 个索引定义）；`TransactionDao.java` 行 85-118（资金明细、过滤查询）、130-131（`getTotalAmountByTypeLive` 无账本过滤，对比 121 行 Sync 版与 258–262 行 `getTotalAmountByTypeAndLedgerLive` 有 `ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)`）、146（`strftime` 月份提取）、210–214（`getTransactionsByLedgerLive` 无 LIMIT）、230–256（`getFilteredTransactionsByLedger` 带 LEFT JOIN 与前导 LIKE）、323–327（`findPotentialDuplicatesSync`）
- **问题证据**：
  1. **12 个索引清单**（`Transaction.java:9-23`）：
     - 8 个单列索引：`date`、`type`、`category`、`isSettled`、`recurringRuleId`、`scheduledExecuteTime`、`ledgerId`、`reimburseStatus`；
     - 4 个复合索引：`(isSettled, date)`、`(isSettled, type, date)`、`(assetId, date)`、`(ledgerId, date)`。
     其中 `type` 只有 3 个取值（收入/支出/转账）、`isSettled` 绝大多数行为 1——**低选择度单列索引与复合索引高度重叠**：例如已有 `(isSettled, date)` 和 `(isSettled, type, date)`，单列 `isSettled` 索引几乎完全冗余；单列 `type` 索引在绝大多数查询中都因选择度太低而不被优化器选用，或即便选用也需回表大量行。但每插入或更新一条账单，Room/SQLite 都要维护全部 12 棵 B-tree 索引页 + WAL 日志，写放大约为主表数据本身的数倍。
  2. **资金明细查询** `getAccountFundLogTransactionsLive`（`TransactionDao.java:85-88`）：
     `WHERE assetId = :assetId OR type = 2 OR (type IN (0, 1) AND note = :accountName) ORDER BY date ASC, id ASC`——
     - 多个 `OR` 混合非索引字段 `note`（`note` 没有索引），`assetId` 条件甚至**没有用 `assetId` 索引的有效约束收敛全查询**（`type = 2` 无资产约束会捞出全库所有转账！看看账户资金明细逻辑本意：某账户明细里 `OR type = 2` 不加 `assetId/targetAssetId` 限制，会把**所有账户之间的互转**都捞出来，既慢又可能口径过宽——不改动业务口径只做性能提示，但这 SQL 必然扫描大量行）；
     - 无时间范围、无 `LIMIT`、全历史 `ORDER BY date ASC` 通过 LiveData 订阅，表一变动就全量重算排序并生成全量对象列表。
  3. **关键词/资产筛选 SQL**（`getFilteredTransactions` 96–118 与 `getFilteredTransactionsByLedger` 230–256）：
     - `category LIKE '%' || :keyword || '%'`、`subCategory LIKE ...`、`note LIKE ...`、`remark LIKE ...` 多列 OR + 前导通配 `%`，任何 B-tree 索引都用不上，日期区间内逐行 LIKE 字符串扫描；
     - 同时 `LEFT JOIN asset_accounts a ON a.id = transactions.assetId`（用于 `assetName` 过滤），**当 `assetName` 参数为 null（普通关键词搜索）时仍然带着 `LEFT JOIN`**——意味着关键词搜索也逐行对 `asset_accounts` 做外连接探测（虽然 10~30 个资产的主键 JOIN 是 PK lookup，但乘以几万行日期范围扫描就是几万次额外表查找；需 EXPLAIN 验证 SQLite 是否裁剪无用 JOIN）。`excludeFromStats` 等过滤条件再加多列 OR，复合索引利用率低。
  4. `getMonthsWithDataSync`（146 行）用 `strftime('%Y-%m', date/1000, 'unixepoch', 'localtime')` 函数对全表做函数计算，无法走 `date` 索引（通常用于“有数据的月份”标记，若无 `includeInTotal` 条件则全表算 `strftime`）。
  5. **保活服务口径不一致**：`KeepAliveService`（`observeForever` 两处今日收入/支出 SUM）调用的 `getTotalAmountByTypeLive`（`TransactionDao.java:130`）SQL 只过滤 `type` 和 `date` 范围，**没有 `includeInTotal` 过滤，也没有排除 `excludeFromStats`？**（核对 130 行与 121 行 Sync 版：121 行 `getTotalAmountByTypeSync` 也没有 excludeFromStats 过滤或按 AGENTS `BudgetMath` 口径，两者差别在 `ledgerId IN (SELECT id FROM ledgers WHERE includeInTotal = 1)`——Sync 版 121 行有这句，Live 版 130 行没有这句！）结果：**常驻通知显示的“今日支出”与小组件/首页总账本口径不一致**（例如某账本设为“不计入总账本”，Miuix 小组件/首页不算它，常驻通知却把它算进去了）。
- **产生原因**：历史上每次遇到慢查询就加一条 `@Index`（单列表索引与复合索引叠加）而没有清理低选择度冗余索引；SQL 为兼容多场景在一个方法里堆叠可选 `OR :param IS NULL` 和全功能 `LEFT JOIN`，导致常用路径（不带关键词、不带资产过滤）也背上最重 SQL。
- **对用户的影响**：账单越多（1 万~10 万条），每次记账保存、修改、删除的写事务越慢、数据库文件和 WAL 越大；资金明细页、关键词搜索页加载慢且输入搜索时掉帧；桌面小组件与保活通知显示的数字不一致影响信任。
- **资源消耗影响**：写入时 12 个索引的 B-tree 页读写和 WAL fsync 放大；全表函数扫描与多列 LIKE 逐行 CPU 消耗；LiveData 重查产生大量 Cursor/Transaction 对象；频繁全量重查触发数据库文件页缓存（当前 `cache_size` 设置为 `-8000` 即 8MB）击穿后频繁读盘。
- **优化方案**：
  1. **索引精简（必须通过一次正式的 Room Migration + 导出 schema 48→49，绝不在无迁移下改实体）**：
     - 先用 `EXPLAIN QUERY PLAN` 对 App 内所有高频查询（首页按日期+账本、明细页过滤、统计按类型+日期+账本、周期任务按 `isSettled, scheduledExecuteTime`、指纹查重）逐一核查实际用到的索引，确认哪些索引从未被任何核心 SQL 命中。
     - 预期可移除的低效索引候选（须 EXPLAIN 验证后定夺）：单列 `type`（被 `(isSettled,type,date)` 覆盖或选择度过低）、单列 `isSettled`（被 `(isSettled,date)` 与 `(isSettled,type,date)` 前导覆盖）。谨慎对待其他业务单列索引（`reimburseStatus`、`recurringRuleId`、`scheduledExecuteTime`、`category`、`ledgerId`）——若各自有高频等值查询在用则保留。
     - 为常用过滤补高价值复合索引（同样需 EXPLAIN 支撑，例如 `(ledgerId, isSettled, date)` 当前只有 `(ledgerId, date)` 单列/组合前缀与 `(isSettled, date)`，对“指定账本+已结算+时间段”查询 `(ledgerId, date)` 已可良好工作，不要盲目加重复索引）。**索引优化第一原则：用查询计划说话，只删明确冗余、不臆测添加。**
  2. **拆分重 SQL 为按场景专用的轻量 SQL**：
     - 普通关键词搜索（`assetName == null`）走**不带 `LEFT JOIN`** 的专用 DAO 查询；
     - 时间范围有界时优先走 `(isSettled, date)` 或 `(ledgerId, date)` 前导范围，让 SQLite 先用日期索引把行集缩小到当月/当年，再对结果集算 LIKE（避免全表扫 LIKE）——确保 SQL WHERE 把 `date BETWEEN :start AND :end` 放在最前且参数非 null 分支简化（对于固定模式拆成 `searchByDateRangeWithKeyword` 与 `searchAllWithKeyword` 两个明确 SQL，而不是一个 SQL 里堆 7 个 `:param IS NULL OR ...`）。
     - `getAccountFundLogTransactionsLive`：核查 `OR type = 2` 是否应限定 `assetId = :assetId OR targetAssetId = :assetId`（这同时是业务正确性核对点，需与产品/测试确认资金明细页展示逻辑，不在性能改动里擅自改业务口径）；性能上至少增加必要的时间范围分页（如 LiveData 按年/季度或 LIMIT 分批）并为 `note` 关联资产明细的场景提供明确查询。
  3. **修正口径不一致**：`KeepAliveService` 的今日收支 LiveData 改为调用已有的带 `includeInTotal` 过滤的 `getTotalAmountByTypeAndLedgerLive`（与 Sync 版/小组件统一口径；是否含 `excludeFromStats` 字段按 `AGENTS` 预算/统计分离约定确认与首页保持一致）。
  4. `findPotentialDuplicatesSync` 按 PERF-003 从自动保存热路径移除。
- **修改范围**：`Transaction.java`（索引注解，配合新数据库版本 Migration）、`AppDatabase.java`（版本号提升与 `MIGRATION_x_y` 执行 `DROP INDEX`/`CREATE INDEX`，**必须写迁移且用 `MigrationTestHelper` 验证老数据 100% 保留**；本次审计阶段只写方案不改代码）、`TransactionDao.java`（拆轻量 SQL、修正口径）、`KeepAliveService.kt`、`app/schemas/`（导出 schema JSON）。
- **潜在副作用**：
  - **删索引风险**：如果某个低频但重要的页面（如报销列表、自动续费扫描）正依赖某个准备删掉的单列索引（如 `reimburseStatus`、`recurringRuleId`），删错会让该页全表扫。因此**必须全仓 grep 所有 DAO SQL 中引用对应列的查询并逐个 EXPLAIN，确认所有查询在删除冗余索引后仍走其他索引或扫描代价可接受**。
  - **数据库升级成本**：删除/新建索引在大表（5 万条）上执行 Migration 需要重写索引 B-tree，耗时数秒级，属于一次性升级成本（应在 IO 线程的迁移回调中执行，Android Room 迁移本身就在后台执行器运行）。
  - 保活通知加上 `includeInTotal` 过滤后，之前看着“包含所有账本”的通知数字会变成“仅计入总账本的账本”，与首页对齐（这是修正不一致，需在更新说明中告知用户）。
- **回归风险**：中（主要是迁移安全性和删索引后的漏网慢查询；资金明细 SQL 若调整 `OR type=2` 有业务口径风险，建议性能优化阶段先不动该 WHERE 业务语义，只做分页/时间范围限制方案评审）。
- **验证方式**：
  - 仪器测试 + `MigrationTestHelper`：新增 `AppDatabaseMigration48To49Test`，预填覆盖旧索引查询的数据 → 跑迁移 → 校验行数/字段/资产/索引列表符合预期。严禁在未授权情况下在真机生产库执行。
  - `EXPLAIN QUERY PLAN` 报告集（写入 `PERFORMANCE_BASELINE.md` 附录）：对优化前后 20 条核心 SQL 导出查询计划（要求无 `SCAN transactions` 全表扫、避免 `USE TEMP B-TREE FOR ORDER BY` 大范围排序）。
  - 压测基准：1,000 / 10,000 / 50,000 条账单下分别测单条插入、批量 100 条插入、单条更新（带资产余额）、列表页 LiveData 首次加载耗时与 P95/P99。
- **优化收益**：待验证（索引缩减对写入放大为确定性机制收益，幅度需压测与 `EXPLAIN` 实测）。

## PERF-013

- **问题编号**：PERF-013
- **问题名称**：多处 UI/页面长期订阅无时间上限、无 `LIMIT` 的全账本或全表 `LiveData<List<Transaction>>`，任意账单变动即触发全量重查并在大内存中驻留完整对象列表
- **所属模块**：UI 数据订阅与内存（Room LiveData）
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/database/TransactionDao.java`；`app/src/main/java/com/example/budgetapp/viewmodel/FinanceViewModel.java`；`app/src/main/java/com/example/budgetapp/ui/SettingsActivity.java`；`app/src/main/java/com/example/budgetapp/ui/BudgetHistoryActivity.java`；`app/src/main/java/com/example/budgetapp/miuix/MiuixReimbursementClaimsActivity.kt`
- **涉及类**：`FinanceViewModel`、`SettingsActivity`、`BudgetHistoryActivity`、`MiuixReimbursementClaimsActivity`
- **涉及方法**：`TransactionDao.getTransactionsByLedgerLive` / `getAllTransactions`、`FinanceViewModel.allTransactions`（或构造器内初始化块）、各页面 `observe` / `observeAsState`
- **代码位置**：`TransactionDao.java` 行 210–214（`getTransactionsByLedgerLive` `SELECT * ... WHERE ledgerId... ORDER BY date DESC` 无 LIMIT）、27 附近（`getAllTransactions`）；`FinanceViewModel.java` 行 89-91（`allTransactions` 包装）；`SettingsActivity.java` 行 541（observe 赋给字段长期持有）；`BudgetHistoryActivity.java` 行 70；`MiuixReimbursementClaimsActivity.kt` 行 121（`remember { db.transactionDao().getAllTransactions() }`）
- **问题证据**：
  1. `SettingsActivity` 第 541 行把 `allTransactions`（全账本全历史 `SELECT * ORDER BY date DESC`）设为观察者并赋给 Activity 成员字段——只要用户打开过“设置”页（常驻 Activity 返回栈），以后**每记一笔账或改一笔账单，Room InvalidationTracker 就会重新执行一次全表 SELECT 查询**，把全部账单构造成 `List<Transaction>` 发给 `SettingsActivity`（而设置页仅在某些场景使用列表，日常打开设置开关根本不需要全量账单在内存里实时刷新）。
  2. `MiuixReimbursementClaimsActivity.kt:121` 直接 `remember { db.transactionDao().getAllTransactions() }` 订阅全表 LiveData（未按报销状态/时间过滤），任何非报销账单变动也触发全表重查并刷新 Compose `observeAsState`。
  3. `getTransactionsByLedgerLive` 对单个账本订阅全历史全部字段（含 `photoPath`、`remark`、`tags`、`location` 等所有列），`ORDER BY date DESC` 因为 `ledgerId` 索引为 `(ledgerId, date)` 排序可走索引但全量行数无上限；`BudgetHistoryActivity` 若只需要预算月份汇总却仍订阅全量交易列表，等于把月度聚合下推到内存反复做。
  4. 多个页面各自持有独立 LiveData 引用（非共享的单一数据源），在后台 Activity 仍处 `STARTED` 时（如设置页上打开了子 Activity，或主界面回退栈中多页保留），多个全表订阅器并存，一次写入触发多份全表重查与多份全量 List 同时在堆中存活（CPU 重查 + 峰值内存倍增）。
- **产生原因**：没有引入 Paging 3 或投影/汇总 SQL 分层，开发者图方便直接复用 `getAllTransactions` / `allTransactions` 然后在页面内存里 filter/find。
- **对用户的影响**：账单量大后，从后台切回设置页或报销页、或在有订阅页驻留时记一笔账，后台数据库重查耗时增长，主线程接收并 diff/分发大 List 导致 UI 卡顿；多页驻留时内存占用随账单数线性增长。
- **资源消耗影响**：O(全表行数) 的 Cursor 遍历、字段读取、对象分配；大 List 长生命周期持有于 Activity/Compose 状态中；重复无效查询耗电。
- **优化方案**：
  1. **逐处审计订阅者的真实数据需求，禁止用全表 LiveData 满足局部筛选**：
     - `SettingsActivity`：确认 `allTransactions` 字段具体在哪些回调/按钮点击时使用（如导出或查某汇总）。如果只是偶尔用一次，移除 541 行的持续 `observe`，改为点击对应功能时在后台线程一次性 `get...Sync` 查询并显示进度；如果必须实时显示某个数字，换成专门的 `COUNT(*)` / `SUM` 聚合 LiveData（只回传 1 个标量而非全表对象）。
     - `MiuixReimbursementClaimsActivity`：报销管理真正关心的是 `reimburseStatus`/`pendingReimburse` 相关或 `type=1` 的报销候选账单——改用已有的带 `reimburseStatus` 条件的 DAO LiveData 或限定时间窗/状态的查询（先核对页面列表过滤逻辑，保证显示条目与现状一致），或换成分页加载。
     - `BudgetHistoryActivity`：历史月份预算执行情况改用 `SUM(amount) GROUP BY` 月度汇总查询（SQLite 一次聚合返回 N 个月的几十个标量），不在内存持有全历史账单 List。
  2. 若某列表确实需要浏览全量历史账单（如资金明细长列表），引入带 `LIMIT/OFFSET` 的分批加载（或后续评估 Room Paging 3 `PagingSource`，按需分页而不一次把 5 万行装进内存）。
  3. 合并同一页面重复订阅同一数据的 LiveData（在 ViewModel 层用 `distinctUntilChanged` / `switchMap` 共享单一上游）。
- **修改范围**：`TransactionDao.java`（补充聚合/条件限定查询）、`SettingsActivity.java`、`BudgetHistoryActivity.java`、`MiuixReimbursementClaimsActivity.kt`，必要时 `FinanceViewModel.java`。**不改表结构，不需要数据库迁移**。
- **潜在副作用**：改成分页或专用查询后，如果排序/过滤条件与原 `ORDER BY date DESC` + 页面内 filter 不完全等价，可能造成页面显示条目缺失或顺序改变；把“实时 LiveData”改为“点击时一次性查询”后，数据变更期间页面展示的旧数字不会自动刷新（对设置页非核心展示可接受，需保留手动进入页面时刷新）。
- **回归风险**：中低（每个页面独立小改，可单页验证回滚）。
- **验证方式**：
  - 代码审查对照：逐页比对新旧过滤/排序条件在测试数据集上的结果列表（页面显示的条数、id 集合、顺序完全一致）。
  - 仪器测试：插入 10,000 条账单，在设置页/报销页打开状态下于另一账本插入 1 笔无关账单，用 Room `QueryInterceptor` 或测试数据库回调统计执行的 SELECT 次数及返回行数，验证不再全表重查。
  - Profiler Memory 观察页面打开/驻留时的 Java Heap 与 retained size。
- **优化收益**：待验证（消除每次写入的全表重查与驻留对象数为可计数验证，具体内存 MB 数待 Profiler 实测）。

## PERF-014

- **问题编号**：PERF-014
- **问题名称**：首页默认订阅以锚点月为中心前后各 3 个月（约 7 个月跨度）的 `SELECT *` 全列账单 LiveData，任何 transactions 表变动都重查全部宽窗口数据并使年视图缓存失效；文件内存在两套重复的状态与订阅逻辑
- **所属模块**：首页 UI / Room 查询与缓存
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/miuix/record/MiuixRecordPage.kt`；`app/src/main/java/com/example/budgetapp/viewmodel/FinanceViewModel.java`；`app/src/main/java/com/example/budgetapp/database/TransactionDao.java`
- **涉及类**：`MiuixRecordPage`（Compose 函数与内部状态类）、`FinanceViewModel`、`RecordCalendarLedger`
- **涉及方法**：首页 `observeTransactionsInRange` 订阅与 `LaunchedEffect(transactions)` 缓存失效逻辑、年视图数据加载缓存（`invalidateRecordYearMonthsCache`）、`MiuixRecordTabState`
- **代码位置**：`app/src/main/java/com/example/budgetapp/miuix/record/MiuixRecordPage.kt`（以下均为 `fe1c3378` 行号）行 132–703（未实例化的死类 `class MiuixRecordPage`）与 750 行起（当前活跃函数 `MiuixRecordTabScreen`）；死类内订阅段 430–456、`monthlyBudgets` 474–480；活跃订阅段 860–887（`anchorMonth` 与 `firstDay` 860–871、`LaunchedEffect(transactions)` 873–878、`produceState` 879–887）、活跃 `monthlyBudgets` 897 行起
- **问题证据**：
  1. **活跃入口已确认**：外部主壳 `MiuixMainShell.kt:419` 调用的是 `MiuixRecordTabScreen`（750 行起），其订阅代码位于 `MiuixRecordPage.kt` 860–887 行；同文件 132–703 行的 `class MiuixRecordPage` 虽然内部也有一套几乎一样的 `RecordContent` 订阅（430–456 行），但**全仓没有任何外部构造实例化**（0 外部调用，属于 572 行重复死类，归入 PERF-025 清理）。
  2. 活跃订阅（864–871 行）以锚点月为中心订阅 `firstDay = monthGridStart(anchorMonth.minusMonths(3))` 到 `endDay`（`plusMonths(3)` 月末日历网格结束）——跨度约 **7.2~7.5 个月（约 217~230 天）**，查询是 `SELECT *`（全字段，含 `remark`、`location` 等首页日历不需要的列）。
  3. **SQL 本身质量良好（如实说明，避免误判慢 SQL）**：`FinanceViewModel.observeTransactionsInRange`（1418–1424 行）通过 `switchMap(effectiveLedgerId)` 调 `getTransactionsByRangeAndLedgerLive`，其 SQL（`TransactionDao.java:223-227`）包含 `isSettled = 1`、时间范围和 `includeInTotal`/指定账本过滤，可走 `(isSettled, date)` 或 `(ledgerId, date)` 复合索引范围扫描；LiveData 创建也已用 `remember(firstDay, endDay, zone)` 包裹，不会因普通重组重复建查询。
  4. 真正的问题是 **Room 表级 InvalidationTracker 放大 + 年缓存一刀切清除 + 重复计算**：`transactions` 表内**任何一行**写入（哪怕改的是 3 年前的账单）都会触发这 7.3 个月宽窗 SQL 重查并返回新的 `ArrayList` 实例；随后 `LaunchedEffect(transactions)`（873–878 行，以 List 引用相等性为 key）每次触发都调用 `invalidateRecordYearMonthsCache()` 并 `state.yearDataRevision++`——**即使用户停留在月视图，年视图缓存也被清空失效**；同时 `produceState`（879–887）每次都在 `Dispatchers.Default` 重新执行 `RecordCalendarLedger.from(transactions, zone)` 计算整个 7.3 个月窗口的日历账本（放后台线程计算是对的，但触发次数和范围过大）。
  5. 此外 861–863 行在组合期间直接修改 `anchorMonth` 状态（`if (MONTHS.between... !in -2..2) anchorMonth = month`），跨大月跳转时会触发一次额外重组。
- **产生原因**：为了月份翻页预取而不断加宽订阅窗口，用整行实体直接驱动 UI 派生状态，缺少按天汇总投影或按窄窗口订阅 + 缓存拼接的机制；年视图与月视图共用一个 `transactions` 派生失效源，年视图本身另有查询却也在表变更时粗粒度清缓存。
- **对用户的影响**：账单多且历史久（几万条）时，每次记一笔账，首页都会在后台重查并实例化 7 个月全部账单对象；主线程收到新 List 后触发日历/列表派生重算和重组；频繁切换月/年视图时年缓存频繁失效重查，切换卡顿概率增加。
- **资源消耗影响**：每次任意表写入触发 7 个月全列行读取与 Java/Kotlin 对象构造；大量 `Transaction` 对象生命周期短暂反复分配，加剧主线程分发和 GC 压力；年视图汇总重复查询。
- **优化方案**：
  1. **按 UI 需求做列投影（轻量 DTO）**：先 grep 活跃 `MiuixRecordTabScreen` 及其下游组件实际读取的 `Transaction` 字段（先精确列全字段清单，防止漏 `tags`/`reimbursedAmount`/`targetAssetId` 等角标字段），在 DAO 新增专用投影查询替代 `SELECT *`；并把默认宽窗从 ±3 个月收窄为 ±1~2 个月（保留相邻月翻页预取，锚点跨出 ±2 范围时再滑窗扩展——当前 861 行已有 ±2 月判断逻辑可复用，把 SQL 窗口与之对齐而不是固定 ±3~±4 网格边界）。
  2. **精细化年视图刷新与去抖**：让年视图使用独立的 12 个月 `SUM ... GROUP BY 月份` 聚合 LiveData（返回 12 行汇总而非全量账单，由 Room 自己维护失效），不再因月视图宽窗 `transactions` 引用变化就一刀切 `invalidateRecordYearMonthsCache()` 和 `yearDataRevision++`；若暂保留现有缓存方式，至少对 `transactions` 派生结果做 `distinctUntilChanged`（比较日历摘要值而非引用）并为年视图只在**查看年视图或变更涉及该年份**时更新。
  3. **删除未实例化的死类 `class MiuixRecordPage`**（138–703 行，先确认无反射引用），彻底消除文件内两套重复代码导致后续修一处漏一处的隐患（与 PERF-025 协同）。
- **修改范围**：`MiuixRecordPage.kt`、`TransactionDao.java`（如需投影/年汇总 SQL）、`FinanceViewModel.java`（对应的 LiveData 获取方法）。
- **潜在副作用**：精简 DTO 字段后如果遗漏了详情预览或某个角标使用的字段（如 `tags`、`reimbursedAmount`、`targetAssetId`），UI 会显示默认值（`0` 或空串）导致展示缺漏——必须先精确列出首页所有读取字段清单，一个不能漏；缩小订阅窗口 ±3 到 ±1 后快速连续滑动翻月时预加载边界变小，需在滑动停稳时再触发窗口滑移以保证翻页流畅不闪空。
- **回归风险**：中（首页是用户第一眼看到的页面，字段缺漏或翻月闪烁直接影响体验）。
- **验证方式**：
  - 首页字段清单核对与 UI 对比测试：填充不同状态（退款、报销、不计预算、转账、多币种、跨账本）账单，断言首页日历每日收支标记、当日列表项、月汇总与修改前截图/数据一致。
  - Room 查询日志计数：在首页静置状态修改一笔 2 年前的历史账单，验证年视图不会重算全部 12 个月且首页不重查无关大列表；对比单页重组次数（Compose Layout Inspector / Recomposition Counter）。
- **优化收益**：待验证（减少行数、列数和对象分配可由查询返回行数直接验证，具体帧时间改善需 Macrobenchmark 实测）。

## PERF-015

- **问题编号**：PERF-015
- **问题名称**：明细列表按“天卡片”一次性组合整天账单（非逐行虚拟化）且多页预加载重查带 JOIN 查询；统计页多页重复聚合与“当前期 LiveData + 上一期非 LiveData”口径刷新不一致
- **所属模块**：明细页与统计页（UI / 数据库查询 / 内存聚合）
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/miuix/details/MiuixDetailsPage.kt`；`app/src/main/java/com/example/budgetapp/miuix/stats/MiuixStatsPage.kt`；`app/src/main/java/com/example/budgetapp/database/TransactionDao.java`
- **涉及类**：`MiuixDetailsPage`、`MiuixStatsPage`、`StatsAggregator`、`RecurringExpenseDetector`、`FinanceViewModel`
- **涉及方法**：明细页 `HorizontalPager` 内 LiveData 订阅、`remember(transactions)` summary/groupBy；统计页 `getSettledTransactionsByRangeLive` observe、`prevTx` `produceState`、`snapshot` produceState（`StatsAggregator.aggregate`）、`recurringCandidates` produceState（`RecurringExpenseDetector.detect`）
- **代码位置**：`app/src/main/java/com/example/budgetapp/miuix/details/MiuixDetailsPage.kt`（`fe1c3378` 行号）490–543（`HorizontalPager` 490 与 `live` 订阅 503–524，其中 `beyondViewportPageCount = 1` 使最多 3 页同时组合）、772 与 787（`summary` 与 `groupedByDay` 的 `remember`）、801–884（`LazyColumn` 801 与 `groupedByDay.forEach` 851–884，`hdr`/`card` key 在 852/858）；`app/src/main/java/com/example/budgetapp/miuix/stats/MiuixStatsPage.kt`（`fe1c3378` 行号）421–455（当前期 `live` 432 与上一期 `prevTx` 440–455，SQL 在 451）、457–494（`snapshot` 聚合，`aggregate` 在 485）、496–504（`recurringCandidates`，`detect` 在 502）
- **问题证据**：
  1. 明细页 `HorizontalPager(beyondViewportPageCount = 1)` 使当前页左右各预加载一页，**最多同时有 3 页在组合中**。每页订阅 `getFilteredTransactions` / `getFilteredTransactionsByLedger`（带 `LEFT JOIN asset_accounts` 与 `LIKE` 可选分支的查询）。只要 `transactions` 或 `asset_accounts`（连 `asset_accounts` 余额变动都会触发该 JOIN 查询失效重查！）发生任何变更，**3 个 SQL 同时重查**，各自返回完整 List，再各自执行 `remember(transactions)` 里的汇总与分组计算。用户只是改了一笔账或资产余额变化，`asset_accounts` 表更新就把 3 个明细页的 LEFT JOIN 查询全部唤醒重查。
  2. 统计页（`MiuixStatsPage.kt`）对每个预加载页同时执行：
     - 当前期 `getSettledTransactionsByRangeLive`（LiveData，会自动响应 `transactions` 表变化）；
     - 上一周期 `prevTx` 用 `produceState` 启动协程在 IO 线程调 `getFilteredTransactionsByLedgerSync(prevRange..., null, null, null, null, null, lid)`（**带 `LEFT JOIN` 与 6 个 `IS NULL` 参数分支的重 SQL**，虽然放在 `Dispatchers.IO` 执行值得肯定，但查询本身比当前期的轻量 range 查询重）；且 `produceState` 的 key 是 `(prevRange[0], prevRange[1], effectiveLedgerId, refreshTick)`——**不包含数据库变更**，除非外部 `refreshTick` 变化，否则上一期数据不会随 Room 自动更新。于是用户修改/删除了一笔“上一周期”的账单时，当前期数据自动刷新，**环比上一期却还是旧值**，出现同屏本期与环比口径不一致！
     - `snapshot` produceState 依赖 `(pageTxOrNull, prevTx, ...)`，任意一个到达/更新就触发一次 `StatsAggregator.aggregate`（在 `Dispatchers.Default` 执行，好，但执行频次高）；`recurringCandidates` produceState 又在每次 `pageTx` 或 `prevTx` 变化时执行 `RecurringExpenseDetector.detect(pageTx + prevTx.orEmpty())`（把两期全量账单拼成新 List 再做商户分组、日期间隔规律分析，**即使当前查看的页面/标签页根本不需要展示“周期消费候选”也会预计算**）。预加载的其他页也在做同样两套计算。
  3. **明细列表虚拟化粒度是“天”而不是“笔”（滚动卡顿新实证）**：`miuix/details/MiuixDetailsPage.kt`（851–884 行）中 `LazyColumn` 每天只生成 `item(key="hdr_${day.toEpochDay()}")`（852 行）和 `item(key="card_${day.toEpochDay()}")`（858 行）两项，而 `card` 内部是 `Card { Column { dayList.forEachIndexed { idx, tx -> DetailsTransactionRow(...) } } }`——**同一天的全部账单行都在一张 Card 的 Column 里一次性组合并参与测量**，不受 LazyColumn 单项回收机制管理。当某一天有几十~几百条账单（如批量导入或集中补记）时，滑到该天卡片会在单帧内创建和布局全部行；且 `Card` 整体高度过高也会降低懒加载滚动平滑度。建议改为把每日 header 和每笔账单拍平成独立 `LazyColumn.item(key="tx_${tx.id}")`（用条目在当日列表中的 index 决定圆角/分隔线位置保持现有视觉样式完全一致）。
- **产生原因**：为避免 Pager 翻页闪烁，预加载页同时常驻订阅；统计页上一周期数据因为封装在协程一次性查询而没走 LiveData，与当前期双数据源生命周期不一致；周期消费检测（RecurringExpenseDetector）未按“当前是否需要展示该卡片/按需计算”懒触发。
- **对用户的影响**：明细页在记账或修改资产后刷新延迟变长；统计页翻月/翻年时多个预加载页并发查库与聚合，CPU 瞬时占用冲高导致动画掉帧；上一期修改账单后环比统计不更新（数据一致性问题）。
- **资源消耗影响**：3 页并发 SQL（含 JOIN）与列表分配；每期多次 `StatsAggregator.aggregate` 和 `RecurringExpenseDetector.detect` 重计算（分组、排序、日期差分析）；`pageTx + prevTx` 每次拼接生成新 ArrayList。
- **优化方案**：
  0. **明细逐行虚拟化**：将 `groupedByDay` 扁平化为 `List<DetailListItem>`（`sealed`/类型区分 Header 与 Transaction 行，在 `remember(groupedByDay)` 中计算），用 `items(items, key = { ... })` 每项独立渲染，视觉布局（圆角、间距、分割线）按 `positionInDay`（首/中/尾/单笔）精确还原。
  1. **统一当前期与上一期数据源**：上一周期 `prevRange` 也改用轻量的 `getSettledTransactionsByRangeAndLedgerLive`（或同口径 range LiveData，**不要调带 `LEFT JOIN` 和 6 个 null 参数的 `getFilteredTransactionsByLedgerSync`**）+ `observeAsState` 订阅，保证本期和环比同源同生命周期、口径自动一致；或者若不想多订阅 LiveData，在 `transactions` 变化通知下统一刷新（推荐直接用 range LiveData，代码更简单且 SQL 更轻）。
  2. **按需计算非首屏重组件**：`recurringCandidates`（周期消费检测）只在对应卡片/功能区实际可见或被展开时才计算（把计算移入 `remember(visibleTab, showRecurringSection, ...)` 按需分支，或单独 Composable 内部 `produceState` 并加 `LaunchedEffect` 可见性门控）；只在当前正在展示的 `page == state.currentPage` 页面跑 `RecurringExpenseDetector.detect` 等非必要派生计算，预加载页只算基础 `snapshot`。
  3. 明细页 JOIN 解耦：不带 `assetName` 过滤条件的普通浏览（99% 的翻页场景）使用**不 JOIN `asset_accounts` 的查询**（只需过滤 `transactions` 表本身的字段），避免改一次资产余额触发 3 页明细 SQL 全部重查；确实按资产名筛选时才走带 JOIN 的 SQL。
  4. 汇总派生（summary、groupBy）继续在 `remember` 或 ViewModel 层按 `distinctUntilChanged` 合并计算，预加载页超过 2 页时可用页面可见性降低订阅优先级（但需保留 `beyondViewportPageCount` 防闪烁收益的前提下先去掉 JOIN 和多跑的非必要 detector，风险最低）。
- **修改范围**：`MiuixDetailsPage.kt`、`MiuixStatsPage.kt`、必要时 `FinanceViewModel.java` / `TransactionDao.java`（复用或新增不带 JOIN 的 range/filter 查询方法）。
- **潜在副作用**：移除预加载页的非必要 `RecurringExpenseDetector` 计算后，快速滑到某页瞬间周期消费卡片可能需要几十毫秒从 null 变为有值（可用骨架占位或保留 `snapshot` 同步显示，周期消费候选本就非首屏主内容，影响很小）；不带 JOIN 的普通查询需保证返回 `Transaction` 字段与带 JOIN 查询完全一致（都是 `t.*` 列，只是不 join 资产表，需核对 SELECT 子句投影一致）。
- **回归风险**：低~中（只改查询触发和计算时机，统计聚合公式本身不改，保证聚合输入不变即可保证输出一致）。
- **验证方式**：
  - 滚动基准测试：构造“单日 200 笔账单 + 连续 30 天每天 50 笔”的数据集，Macrobenchmark `FrameTimingMetric` 测试明细页连续滚动 jank 率与最大帧耗时（优化后单日 200 笔进入视口不应一次性组合全部 200 行）。
  - 视觉回归：对比修改前后每日卡片首/中/尾行圆角、分割线位置、点击跳转与顶部合计数字完全一致。
  - 数据一致性测试：修改一笔上一周期账单金额后，验证 `prevTx` 自动更新且环比涨跌数字同步变化。
  - 聚合结果等价测试：对相同输入数据集比较优化前后 `StatsAggregator.aggregate` 的各项汇总数值完全一致。
  - 用 Room 查询拦截器统计一次“记一笔账”期间明细页和统计页分别触发了几次 `SELECT` 及平均耗时。
- **优化收益**：待验证（减少重查次数和聚合次数可直接由计数断言证明，具体耗时需实测）。

## PERF-016

- **问题编号**：PERF-016
- **问题名称**：账单/规则批量恢复与导入循环逐条调用 `AutoAssetManager.addRule` 造成 O(N²) 集合拷贝与 N 次 `apply()` 写入队列膨胀；15 个以上 `importFromXxx` 方法结构高度重复，导入查重预载全表实体对象
- **所属模块**：数据导入与备份恢复（CPU / SP IO / 代码重复）
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/BackupManager.java`；`app/src/main/java/com/example/budgetapp/util/AutoAssetManager.java`；`app/src/main/java/com/example/budgetapp/util/TransactionImportDedup.java`
- **涉及类**：`BackupManager`、`AutoAssetManager`、`TransactionImportDedup`、`SettingsActivity`
- **涉及方法**：`importBackupDataToDb`（`3899` 起）、`restoreAllData`/`populateV9Data` 恢复分支（`3489-3495`）、CSV 规则导入（`3046-3053`）、`importFromQianji`（1719–1892）、`importFromExcel`（2793–3086）等 15 个 `importFromXxx`、`TransactionImportDedup.Index`
- **代码位置**：`AutoAssetManager.java` 行 63–79（`getRules` 解析、`addRule` 每次拷贝 Set 再 apply）；`BackupManager.java` 行 3046–3056、3489–3495、3902–3912（三处循环逐个 `AutoAssetManager.addRule`）、1719–1892 等多个 `importFromXxx`、导入前 `getAllTransactionsSync()` 全量预载处
- **问题证据**：
  1. `AutoAssetManager.addRule`（74–79 行）每次执行：
     ```java
     Set<String> set = new HashSet<>(prefs.getStringSet(KEY_RULES, new HashSet<>()));
     set.add(rule.toString());
     prefs.edit().putStringSet(KEY_RULES, set).apply();
     ```
     在 `BackupManager` 恢复自动资产规则的循环中（3903–3908、3490–3494 及 3052），若备份里有 **N 条规则**，第 `k` 次调用都会把前面 `k-1` 条规则字符串重新装入新的 `HashSet` 再交给 `SharedPreferences` 序列化——累计 **O(N²) 次字符串哈希与集合插入/序列化工作**。
  2. 每次 `apply()` 除了更新内存 Map，都会向 Android `SharedPreferencesImpl` 的 `QueuedWork` 提交一个异步落盘任务并注册 `QueuedWork` 等待句柄（虽然底层连续写入会被合并，避免夸大为 N 次 fsync，但 N 个任务入队与 `Activity` 生命周期 `QueuedWork` 等待统计开销是真实存在的），同时备份恢复若在包含数据库写操作的整个导入流程中执行这些非 DB 的 SP 序列化，会拉长整体导入耗时。
  3. 同样的问题模式也存在于 `CategoryManager.saveExpenseCategories` 类循环（若恢复分类时逐条增删）和 `importFromQianji` 等循环内部的字符串解析（未逐行全审各导入器，仅确认 `importFromQianji` 方法跨度 1719–1892 约 173 行、`importFromExcel` 2793 起约 290 行，结构为“逐行解析 → 分类映射 → 资产查找/创建 → 重复判断”手工复制 15 份）。
  4. 导入去重 `TransactionImportDedup.Index`（`TransactionImportDedup.java:49-117`）的分桶算法是好的（`byDateType` HashMap 分桶 + `byOrderNo` 表，平均 O(1) 查询，非 O(M×N)，这里如实肯定），但内部类 `Entry` 持有 `final Transaction tx` 完整实体引用（120–127 行），并额外构造 `strippedRemark`（正则剥离单号）与 `bucketKey = tx.date + "|" + tx.type`（新 String）——构建 `Index` 前需先 `getAllTransactionsSync()` 把全库账单完整物化为 `List<Transaction>` 并让 `Index` 全程持有这些实体引用，大账本导入时堆内存同时驻留全部旧账单实体与待导入解析结果。此外 134–138 行保留了 `public static boolean isDuplicate(Transaction newTx, List<Transaction> existingList)` 一次性静态方法（内部每次 `new Index(existingList)` 全量重建索引并逐条跑 `stripOrderNo` 正则），**全仓 Grep 当前调用次数为 0**（属于高危陷阱型死代码，若后续被误放进导入循环即退化为 O(M×N) 每次全量重建索引）。
- **产生原因**：缺少批处理写入 API（`addRulesBatch`），单条便捷接口被直接放进批量循环；历史导入器按平台逐个累加，缺少统一的“解析行 → 标准化 Row → 批处理去重/分类/入库”管道；预演与确认分两个阶段执行时分别构建查重上下文。
- **对用户的影响**：导入大型第三方账单或完整备份（含大量自动资产规则、数千~数万条账单）时耗时显著增长、进度卡顿；恢复过程中 CPU 与内存占用冲高。
- **资源消耗影响**：O(N²) 临时 HashSet 分配、N 次 SP 序列化与 queued work 任务、全量 `Transaction` 实体预载与重复构建索引。
- **优化方案**：
  1. 给 `AutoAssetManager` 新增 `addRulesBatch(Context, Collection<AssetRule>)`（或 `replaceRules`）：一次性读现有 `Set<String>` 到可变 `HashSet`，把所有合法规则 `rule.toString()` 一次性 `addAll`，**只调一次 `prefs.edit().putStringSet(...).apply()`**。把 `BackupManager` 三处循环全部改为先收集列表再调用一次批量接口（校验行为与原逐个添加完全等价：重复规则去重语义 HashSet 不变、空规则忽略规则一致）。
  2. 导入查重索引紧凑化与陷阱清理：`Entry` 改为只存比对所需的紧凑字段（`long date; int type; double amount; int assetId; String category; String subCategory; String note; String strippedRemark; String orderNo;`，`bucketKey` 复用规范化后的稳定字符串），不再持有整个 `Transaction` 实体引用，外部从 DAO 游标分批 `add` 喂入 `Index`（避免先 `getAllTransactionsSync()` 一次性物化全库 List）；删除当前 0 调用的 `public static isDuplicate(Transaction, List)` 一次性全量重建索引陷阱方法（若保留工具用途则标 `@Deprecated` 并注明严禁在循环中调用）。
  3. 中长期（P3，不阻塞性能主线）：逐步收敛 15 个 `importFromXxx` 的公共部分（编码/CSV 行读取、列映射提取、金额清洗、时间解析、`TransactionImportDedup` 去重收集）到共享管道，各平台只保留“列名映射表 + 平台特有字段提取器”，减少后续修复重复 bug 时改漏一处的概率（这是可维护性收益，性能收益主要来自上面第 1、2 条）。
- **修改范围**：`AutoAssetManager.java`（新增批量方法，保留原 `addRule` 委托给批量方法兼容旧调用）、`BackupManager.java`（三处循环改批量调用 + 导入索引复用）。
- **潜在副作用**：批量替换规则 Set 时必须保留原有的“与已存在规则合并”而非“清空替换”语义（除非恢复流程本身明确要先清空，原 `addRule` 是合并，因此批量方法也要合并到现有 Set，不能误清空用户原有规则）；预演结果复用需防止用户修改导入选项（如去重开关、账本选择、日期筛选）后仍拿旧预演结果——只有选项 key 完全相同时才允许复用缓存预演结果。
- **回归风险**：低（批量 Set 合并且 `addRule` 原接口保留，行为可单元测试精确比对）。
- **验证方式**：
  - 纯 JVM/仪器测试：构造含 1,000 条规则的备份恢复，断言恢复后的 `KEY_RULES` 集合与逐个调用旧 `addRule` 后的集合**逐元素完全相等**，并断言 `SharedPreferences.Editor.apply()` 调用次数为 1（可用测试 SP 包装类计数）。
  - 导入回归：导入微信/支付宝/随手记/一木等样例 CSV/Excel 文件各 1 次，核对导入条数、跳过重复条数、分类和备注与旧逻辑一致。
- **优化收益**：待验证（消除 O(N²) 拷贝与 N 次 apply 为确定性收益，具体导入耗时降幅需实测）。

## PERF-017

- **问题编号**：PERF-017
- **问题名称**：常驻保活前台服务多次重复构建通知并调用 `startForeground`、持有两条今日收支 SUM LiveData `observeForever`（每次表变动重算且口径与小组件不一致）；无障碍服务额外常驻 1×1 透明悬浮窗
- **所属模块**：保活与后台通知 / 无障碍服务窗口
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/service/KeepAliveService.kt`；`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/database/TransactionDao.java`
- **涉及类**：`KeepAliveService`、`ShizukuManager`、`SelectToSpeakService`
- **涉及方法**：`KeepAliveService.onCreate` / `onStartCommand` / `startInForeground` / `buildNotification` / `observeForever` 观察者 / `applyUiState`；`SelectToSpeakService.setupKeepAliveWindow`
- **代码位置**：`KeepAliveService`（Kotlin 文件，`KeepAliveService.kt` 行 74–82 广播注册、90 行 `onCreate` 调 `startInForeground`、116 行 `onStartCommand` 又调 `startInForeground`、131 行又 `refreshForCurrentDay`、195 行前后台状态切换调 `startInForeground`、271–283 行两个 `observeForever` 与 80ms 防抖 notify、299–317 行屏幕/日期广播触发刷新、319–400 行 `buildNotification`、464–482 行 `onDestroy` 清理）；`SelectToSpeakService.java` 行 2872–2887（`setupKeepAliveWindow` 添加 `TYPE_APPLICATION_OVERLAY` 1×1 窗口，6665–6693 在销毁/解绑时移除）；`AndroidManifest.xml:723-735`（无障碍服务声明 `foregroundServiceType="dataSync"`，但 `SelectToSpeakService.java:1024-1026` 注释掉了 `startForegroundNotification` 调用）
- **问题证据**：
  1. **重复 `startForeground` 与重复通知构建**：`KeepAliveService` 在 `onCreate` 调一次 `startInForeground()`；系统每次投递 `onStartCommand` 时又调一次 `startInForeground()` 再 `refreshForCurrentDay()`；应用前后台切换 `applyUiState` 时又调一次 `startInForeground()`。每次 `startInForeground` 都完整执行 `buildNotification()`：内部调用 `ShizukuManager.isAccessibilityRunning`（`ShizukuManager.isAccessibilityRunning` 通过 `AccessibilityManager.getEnabledAccessibilityServiceList` 查询，是一次 Binder IPC 到 system_server，而非执行 shell 命令）、读多个 SP 键、`MiuixViewStyler.resolvePalette` 取色、创建 `RemoteViews` 并设置 `DecoratedCustomViewStyle`（`KeepAliveService.kt` 365–390 行，与该类顶部注释 34–36 行声称“不再使用 DecoratedCustomViewStyle 自定义双栏布局”不一致）并 `NotificationManager.notify`。系统对同一 id 的 `startForeground` 重复调用会更新通知，`notify` 也会重复触发通知栏刷新，连续启动/回前台一次可连发 3 个相同或相似通知。
  2. `KeepAliveService` 用 `observeForever` 订阅了两个今日收入/支出 SUM LiveData（基于 `getTotalAmountByTypeLive`），**任何一笔历史账单变动（哪怕改的是 3 年前的一单）都会让 Room 重跑这两条 SUM SQL**（SQL 本身 `date >= startOfDay AND date < endOfDay` 有索引可筛，但 Room 表级失效照样重查两条聚合 SQL），然后 80ms 防抖后 `notify` 刷新通知栏——即用户每记一笔昨天的账，常驻保活通知都会闪烁重发一次。如 PERF-012 所述，该 LiveData 版 SQL 还没有过滤 `includeInTotal` 账本，与小组件显示数字可能不一致。
  3. 监听 `ACTION_SCREEN_ON`、`DATE_CHANGED`、`TIME_CHANGED`、`TIMEZONE_CHANGED` 广播（`TIME_CHANGED` 在自动校时/手动改时间/时区同步时会收到系统广播）每次广播都触发通知刷新逻辑（onDestroy 中注销 receiver 和 observer 的清理逻辑是完整的，464–482 行，不存在 observer 泄漏——这点如实肯定）。
  4. `SelectToSpeakService.setupKeepAliveWindow`（2872–2887 行）在无障碍服务连接且拥有悬浮窗权限时，向 `WindowManager` 添加一个 `1×1` 像素、`TYPE_APPLICATION_OVERLAY`、透明的 View 常驻屏幕，直到 `onUnbind`/`onDestroy` 才移除。**无障碍服务本身由 Android 系统无障碍框架通过独立绑定机制维持高优先级存活，系统不依赖一个 1px Overlay 窗口保活**；反而这个窗口常驻一个 WindowManager 窗口槽位、多一层 Surface/View 遍历参与窗口树（对无障碍 `getWindows()` 过滤和系统窗口合成都是多余节点，且要求用户授予“显示在其他应用上层”权限才能创建）。
  5. Manifest 中 `SelectToSpeakService` 声明了 `android:foregroundServiceType="dataSync"`（Manifest:728 附近），但代码里 `startForegroundNotification` 已被注释掉——声明与实际行为不符（残留的 manifest 属性无害但易引起后续维护困惑，可作为清理项）。
- **产生原因**：常驻通知同时兼顾“前台服务卡片”“今日收支小部件”“无障碍存活指示器”三种角色，不同状态变化各自触发整通知重建；保活方案历史上叠加了 FGS + 电池白名单 + Shizuku + Overlay 1px 窗口多种手段，后加的替代了前面的但没清理旧的。
- **对用户的影响**：开关屏幕、改时间、回前台、每记一笔账时通知栏保活卡片频繁刷新（部分机型 MIUI/HyperOS 可能出现通知栏图标闪烁或状态栏轻微掉帧）；无障碍开启时多一个不可见悬浮窗参与系统窗口合成；数字与小组件偶尔不一致引起困惑。
- **资源消耗影响**：每次刷新一次 AccessibilityManager Binder IPC、若干 SP 读取、RemoteViews Parcel 构建、跨进程 `NotificationManager.notify` IPC 与 SystemUI 重绘通知卡片；两条 SUM SQL 无效重查；常驻 WindowManager 窗口管理开销。
- **优化方案**：
  1. `KeepAliveService` 通知刷新统一收口为单一“脏标记合并刷新函数”（带 300~500ms 防抖，距离上次内容未变化则直接跳过 `notify`）：先计算新通知的关键展示字段签名（状态文本、今日支出/收入格式化字符串、颜色状态），与 `lastRenderedSignature` 相同则**完全不发 `notify`**；`startForeground(id, notification)` 只在服务尚未进入前台状态时调一次（用 `isForegroundStarted` 标志或 onCreate 一次），后续更新只走 `NotificationManager.notify`（且仅在内容真变了时）。
  2. `KeepAliveService` 的今日收支订阅改用带 `includeInTotal` 过滤的统一 DAO（修正口径），并移除冗余的 `onCreate` + `onStartCommand` 双 `startInForeground`；监听屏幕/日期广播只在当天确实跨过日期边界时重查（记录当前已绑定 `dayKey`，`DATE_CHANGED`/`TIME_SET` 回调里先检查 `LocalDate.now() != boundDay` 或跨午夜边界才重算今日数据，普通 `SCREEN_ON` 只检查无障碍状态缓存变化）。
  3. `AccessibilityManager.getEnabledAccessibilityServiceList` 的结果在服务内做轻量缓存（例如 2~3 秒缓存或监听系统无障碍设置变更 `ContentObserver` `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` 失效缓存），避免每次 buildNotification 都跨进程查一次；不要改无障碍服务本身的保活。
  4. 移除 `SelectToSpeakService.setupKeepAliveWindow` 添加的 1×1 Overlay 窗口（已用全仓 Grep 核实成员 `keepAliveView` 共 7 处出现：102 行声明、2873–2886 创建添加、6666–6667 解绑/销毁时移除置空，**无任何其他业务引用**，不承担弹窗锚点作用）。
- **修改范围**：`KeepAliveService.kt`、`SelectToSpeakService.java`（`setupKeepAliveWindow` 与成员引用）、`TransactionDao.java`（如需调整 `getTotalAmountByTypeLive` 口径，与 PERF-012 合并处理）。
- **潜在副作用**：保留 `startForeground` 仅一次是 Android 标准做法，无副作用；若误删仍在被其他功能使用的 Overlay View 会影响该功能（所以方案明确要求先 grep 引用确认）；当日数据改为仅在跨天时重订阅日期参数时，跨午夜第一次打开需确保 LiveData 区间已更新（用 `switchMap(dayFlow)` 管理日期区间即可保证跨午夜自动切到新一天区间）。
- **回归风险**：低~中（常驻通知显示逻辑属 UI 外围，不动无障碍扫描与自动识别本体）。
- **验证方式**：
  - 功能验证：杀掉 App 后台再打开、开关屏幕 20 次、记录一笔历史账单和一笔今日账单，观察通知栏：今日数字与小组件/首页总账本完全一致，历史账单变动不引起通知闪烁，`startForeground` 每次生命周期只调用一次（插桩计数或 dumpsys activity services 查看 `isForeground` 状态正常）。
  - 确认无障碍服务在移除 1px Overlay 后连续运行 24 小时未被系统回收（结合 AccessibilityGuardWorker 与系统设置状态核验）。
- **优化收益**：待验证（减少重复 Binder IPC、通知刷新次数与无效 SQL 可通过计数器直接测量）。

## PERF-018

- **问题编号**：PERF-018
- **问题名称**：后台周期任务与闹钟过度调度：多个 WorkManager 每次冷启动 `UPDATE` 重排、周期记账每 1 小时巡检一次且与 `MainActivity.onResume` 裸线程双触发、计息闹钟每天凌晨 `RTC_WAKEUP` 且每次启动重设
- **所属模块**：后台任务调度 / 电池与 CPU 唤醒
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/MyApplication.java`；`app/src/main/java/com/example/budgetapp/MainActivity.java`；`app/src/main/java/com/example/budgetapp/service/AccessibilityGuardWorker.java`；`app/src/main/java/com/example/budgetapp/service/DailyInterestService.java`；`app/src/main/java/com/example/budgetapp/service/RecurringTransactionWorker.java`；`app/src/main/java/com/example/budgetapp/util/RecurringTransactionManager.java`
- **涉及类**：`MyApplication`、`RecurringTransactionWorker`、`RecurringTransactionManager`、`MainActivity`、`DailyInterestService`、`AccessibilityGuardWorker`、`AssetReminderWorker`
- **涉及方法**：`MyApplication` 延迟初始化块（IdleHandler + 1200ms `postDelayed`）、`RecurringTransactionManager.activatePendingTransactions` / `activatePendingTransactionsSync`、`MainActivity.onResume`、`DailyInterestService.scheduleAlarm` / `onReceive`
- **代码位置**：`MyApplication.java` 行 151–190（延迟 1.2s 初始化：注册 15min 无障碍守护 Worker、新裸线程向量预热、查存款账户后 `DailyInterestService.scheduleAlarm`）、204–247（`RecurringTransactionWorker` 每 **1 小时** `ExistingPeriodicWorkPolicy.UPDATE`；`AssetReminderWorker` 每 1 天 `UPDATE`）；`RecurringTransactionWorker`（类注释写“每天定时”与 1h 实际不符）；`RecurringTransactionManager.java` 行 194–221（`db.runInTransaction` 包住查询 `getPendingActivationTransactionsSync`，SQL `WHERE isSettled = 0 AND scheduledExecuteTime <= :currentTime`）；`MainActivity.java` 行 324–330（`onResume` 每次裸 `new Thread` 再调同一激活方法）；`DailyInterestService.java` 行 155–158（利息 <0.004 continue）与 235–240（`AlarmManager.setRepeating(AlarmManager.RTC_WAKEUP, next1Am, INTERVAL_DAY, ...)`）
- **问题证据**：
  1. **1 小时周期巡检 + `UPDATE` 策略**：`RecurringTransactionWorker` 以 `1, TimeUnit.HOURS` 排入周期 WorkManager（注释却写“每天定时检查”），且无论用户有没有设置任何周期规则或待生效预生成账单，都会在系统允许的执行窗口唤醒 Booka 进程跑一次任务；每次运行都开启一个 **Room 写事务 `db.runInTransaction`**（`RecurringTransactionManager.java:194`）去执行一条纯 SELECT 查询，空结果时也白拿一次 SQLite 写事务开销。
  2. **双入口重复激活**：除了 Worker 每小时一次，`MainActivity.onResume`（324–330 行）每次用户切回主界面都额外 `new Thread` 执行一遍激活逻辑（虽有 `ACTIVATION_LOCK` 串行锁防并发双激活——锁保护是好的——但没有“距上次检查不足 N 分钟则跳过”的节流，频繁切前后台会反复建线程、开事务查 SQL）。
  3. **`ExistingPeriodicWorkPolicy.UPDATE` 滥用**：无障碍守护（15 分钟）、周期记账（1h）、资产提醒（1d）三个周期 Worker 全部使用 `ExistingPeriodicWorkPolicy.UPDATE`。`UPDATE` 会递增 WorkSpec `generation` 并更新 WorkManager 数据库行、重排系统调度（比 `KEEP` 多写 WM 的 Room DB 和 JobScheduler 调度）；每次冷启动 1.2 秒后都无条件写一遍 `androidx.work.workdb` 并重排，即便用户完全没改设置。
  4. **计息闹钟重设**：`DailyInterestService` 开关 `daily_interest_enabled` 默认 true；只要有利率 `>0` 的资产，每次冷启动 1.2s 后都重设 `AlarmManager.setRepeating(RTC_WAKEUP, ..., INTERVAL_DAY)`（`setRepeating` 隐式取消旧 PendingIntent 再重设，写一次系统 AlarmManagerService）。`RTC_WAKEUP` 在凌晨参与系统唤醒维护窗口（Doze 下会被系统合并到维护窗口执行，非精确准点），且 `DailyInterestService` **类名以 Service 结尾但实际是 `BroadcastReceiver`**，被闹钟拉起时触发完整 `MyApplication.onCreate`。利息 `<0.004` 不推进 `lastDate` 累积收益的算法逻辑是合理的。
  5. 全局裸 `new Thread(` 共 **53 处、分布在 24 个文件**（`SettingsActivity` 13、`AiChatActivity` 7、`MainActivity` 5、`MyApplication` 3 等），无统一执行器复用，每次新建 OS 线程涉及栈分配与调度开销。
  6. 客观边界：WorkManager/JobScheduler 对周期任务有系统最小间隔合并与 Doze 限制，**不会**严格准点每 15/60 分钟唤醒；这里指出的是“无业务空跑、每次启动 UPDATE 写 WM 库、onResume 无节流重触发、RTC_WAKEUP 每次重设”这些确定的无效工作。
- **产生原因**：为防厂商 ROM 杀后台丢任务，每次启动都用 `UPDATE` 强刷 Worker；周期任务缺少“是否存在对应业务数据”的前置判断；历史代码惯用裸 `new Thread`。
- **对用户的影响**：没有周期账单的用户也在后台承担空进程拉起/DB 空事务，增加待机耗电与发热；冷启动后 1.2s 集中写 WM 数据库。
- **资源消耗影响**：JobScheduler/Alarm 唤醒与进程冷启动（连带 `MyApplication.onCreate` 全部初始化）、WM DB 写入、多余裸线程创建与 SQLite 写事务开销。
- **优化方案**：
  1. 周期 Worker 改为 `ExistingPeriodicWorkPolicy.KEEP`（首次升级时用一次性 SP 标记清理历史错误参数后，后续配置未变一律 KEEP，只有用户真正改设置才 UPDATE）。
  2. 按业务存在性门控：无启用的周期规则/待结算周期预生成账单时不排 `RecurringTransactionWorker`（新建/启用规则时立即 enqueue）；`RecurringTransactionManager` 把只读查询放在 `runInTransaction` 之外先做，空结果直接 return，非空才进写事务复核激活；`MainActivity.onResume` 加 10 分钟内存节流（复用统一后台执行器，不 `new Thread`）。
  3. `DailyInterestService.scheduleAlarm` 加幂等判断：闹钟已存在且目标参数未变时不重设；保持 `setRepeating` 每日一次的节奏（不要改成更高频轮询，也不要改为跳过用户应得收益），BootReceiver/守护只在闹钟被系统清除时补偿重排。
  4. 优先把 `MainActivity`、`SettingsActivity` 中的重复裸 `new Thread` 收敛到共享命名执行器（保持原执行语义，不盲目一次性替换全部 53 处）。
- **修改范围**：`MyApplication.java`、`RecurringTransactionWorker`、`RecurringTransactionManager.java`、`MainActivity.java`、`DailyInterestService.java`。
- **潜在副作用**：`KEEP` 下旧版本错误参数不会被覆盖（故需一次性迁移标记）；周期任务按业务门控时需保证新建规则后立即调度，不能只靠下次重启；`RTC_WAKEUP` 闹钟不能为省电直接关掉，只能去重设置，否则会少发用户预期的利息入账。
- **回归风险**：低~中（后台日粒度/小时粒度任务对分钟级延迟不敏感，不影响实时识别与无障碍可用性）。
- **验证方式**：
  - 仪器测试 `WorkManager.getWorkInfos()`：连续两次模拟启动后 Worker `generation` 不变；无周期规则时 Worker 未排入，新建规则后出现；无待激活项时 `runInTransaction` 调用次数为 0。
  - `dumpsys batterystats` + Battery Historian 观察静置 8 小时的 Job 次数、Alarm 次数与 wake_lock 持有（本次无实测，标待测）。
- **优化收益**：待验证（消除空跑和重复 UPDATE 可计数验证；具体耗电改善需 Battery Historian 实测）。

## PERF-019

- **问题编号**：PERF-019
- **问题名称**：日志与诊断模块存在全量 JSONL 重写放大（先删原文件再 rename 非原子）、主线程首次同步读盘解析 JSON、日志开启时每次扫描全树大量正则脱敏，以及个别无开关守卫的 `addLog` 写入
- **所属模块**：日志诊断 / 磁盘 IO / 主线程阻塞
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/util/AutoTrackLogManager.java`；`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/LogRedactor.java`
- **涉及类**：`AutoTrackLogManager`、`SelectToSpeakService`、`LogRedactor`
- **涉及方法**：`loadLogsIfNeeded`、`saveLogsToDiskNow`、`scheduleSave`、`addLog` / `addEntryInternal`、`logNodeTreeSnapshot` / `collectNodeTreeLines`、`LogRedactor.redact`
- **代码位置**：`AutoTrackLogManager.java` 行 146（`MAX_LOGS = 2500`）、214/506/519（logcat 与无障碍日志开关默认 false）、540–590（`loadLogsIfNeeded` 逐行 `new JSONObject`）、597–602（1.5s 防抖 `scheduleSave`）、604–637（`saveLogsToDiskNow` 全量序列化 + `file.delete()` 后 `tmp.renameTo(file)`）、644–688（`addLog`/`addEntryInternal` 内部不检查 `isLogEnabled`）、340–395（`isVendorNoiseLine` 约 34 处 `contains`）；`SelectToSpeakService.java` 行 421–427（日志开启时 `scanRunnable` 主线程 `loadLogsIfNeeded` + `logNodeTreeSnapshot` + 落盘调度）、825–901（`collectNodeTreeLines` 上限 1200 节点/1200 行，text/desc 各调 `LogRedactor.redact`）、`handleAlipayHiddenRootOcrFallback` 内 302、311 行直接 `addLog`（无开关守卫）；`LogRedactor.java`（每次 redact 串行做约 8 次预编译正则 `replaceAll`）
- **问题证据**：
  1. **全量重写放大 + 非原子替换**：`saveLogsToDiskNow` 每次把最多 2500 条日志（单条节点快照可达上千行）全部拼成 JSONL 写 `.tmp`，随后先 `file.delete()` 再 `tmp.renameTo(file)`。手动先删目标文件破坏了 rename 的原子性——若重命名失败或中途断电/进程被杀，旧日志已删、新文件未就位，导致日志全丢。同时每次保存都是 O(全部日志大小) 的全量重写，日志开启时配合 1.5s 防抖持续触发，写盘字节数被放大了数十~上百倍。
  2. **主线程同步读盘**：`scanRunnable` 第 423 行（日志开关开启时）在**主线程**调用 `loadLogsIfNeeded`：首次同步读 `app_logs.jsonl` 并对最多 2500 行逐个 `new JSONObject(line)` 解析，直接阻塞主线程；而扫描抓取新日志根本不需要先读历史磁盘日志（历史日志只有打开日志查看页才需要）。
  3. **扫描期大量正则脱敏**：`LogRedactor` 的 Pattern 已 `static final` 预编译（正确，无重复编译问题），但每次 `redact` 串行执行约 8 次 `matcher().replaceAll()`（每次都生成新中间 String）；`collectNodeTreeLines` 对每节点 text/desc 各调一次，1200 节点即约 2400 次 `redact` ≈ **19,200 次正则全文扫描**，都在**主线程扫描中**完成。
  4. **无开关守卫写入**：`AutoTrackLogManager.addLog` / `addEntryInternal` 本身不检查 `isLogEnabled()`（无条件写静态 `logs` 并 `scheduleSave` 1.5s 后全量写盘）；`handleAlipayHiddenRootOcrFallback` 的 302、311 行直接调用 `addLog`（虽有 15s 冷却，但**日志开关关闭时也会写内存日志并触发 `app_logs.jsonl` 全量写盘**）。
  5. 边界说明（避免误判泄漏）：`logs` 静态列表有 2500 上限、`packages` 集合大小有限，属于**有界缓存而非无限内存泄漏**；两个主开关默认关闭，因此默认状态影响小，开启日志时为高影响——综合评“中”。
- **产生原因**：早期为完整复盘方便采用全量 JSONL 快照覆盖写；`file.delete()`+`renameTo` 旧式替换写法；新加兜底分支调用日志接口时漏包开关判断。
- **对用户的影响**：开启日志排查问题时，应用本身反而更卡（主线程脱敏/读盘、磁盘频繁重写），干扰复现与测量（观察者效应）；极端情况下日志文件意外清空丢失排查依据。
- **资源消耗影响**：高频全量闪存写入（损耗闪存寿命、增加 IO 等待与功耗）、主线程上万次正则匹配与字符串分配、偶发主线程大文件 JSON 解析。
- **优化方案**：
  1. 改为**后台单线程增量追加日志文件**（`FileOutputStream(file, true)` 只写新增游标后的日志行），内存继续保留 2500 条环形上限供 UI 展示；文件超过阈值（如 5MB）时在后台做压缩轮转，必须替换文件时走 `AtomicFile` / `Files.move(..., REPLACE_EXISTING, ATOMIC_MOVE)` 原子替换，**禁止先 delete 目标文件**。
  2. **删除 `scanRunnable` 中的 `loadLogsIfNeeded` 主线程调用**；历史日志只在用户进入日志查看页时由后台 IO 线程异步加载。
  3. 脱敏降频且保持 100% 等价：**不改 `LogRedactor.redact` 内部 8 步串行替换顺序**（避免重叠匹配区域语义改变），而是在 `collectNodeTreeLines` 中先把整块原始节点文本拼好，**对整块字符串调用一次 `LogRedactor.redact`**（或对每个拼接好的大节点块调用一次），把 2400 次调用降为每块 1 次——既防跨节点拆分号码绕过正则，又保持脱敏结果一致，开销骤降。
  4. 区分入口加开关守卫：无障碍业务调试日志的 `addLog` 入口首行检查 `isLogEnabled()`（关闭直接 return，不构造 detail、不脱敏）；logcat 捕获循环继续走自己的 `isLogcatCaptureEnabled` 守卫；消除开关关闭时的无意义写盘。
- **修改范围**：`AutoTrackLogManager.java`、`SelectToSpeakService.java`（日志调用与快照构建段）、UI 清空日志接口对接后台截断文件。
- **潜在副作用**：增量追加后，用户在 UI 删除/清空日志时需同步调用后台截断/重写方法，否则下次重进 App 会从磁盘旧文件把已删日志加载回来（必须把清空操作接到文件截断上）；追加写模式下进程在强杀瞬间最后几百毫秒未落盘的日志可能丢失（仅影响诊断日志，不影响账单数据，可接受）。
- **回归风险**：低（仅改诊断日志链路，不动识别/确认/入库；重点保证脱敏不泄漏卡号手机号）。
- **验证方式**：
  - 开关开启模拟 300 次扫描，Perfetto 对比 `scanRunnable` 主线程耗时与磁盘写入总字节数；开关关闭调用支付宝隐藏根兜底验证 `app_logs.jsonl` 不被创建/修改。
  - 模拟写盘中 kill 进程，验证原子替换后日志文件可正常解析不损坏；`LogRedactor` 既有脱敏测试全通过。
- **优化收益**：待验证（消除全量重写与主线程读盘为确定机制收益，具体毫秒与 IO 字节数需实测）。

## PERF-020

- **问题编号**：PERF-020
- **问题名称**：12 个 Miuix 新桌面小组件不在记账后即时刷新列表中（`WidgetUtils.updateAllWidgets` 只刷 6 个经典组件），只能等系统 30 分钟 `updatePeriodMillis` 周期更新；若直接调长/清零周期省电反而导致不更新
- **所属模块**：桌面小组件 / 事件刷新与轮询平衡
- **严重程度**：中
- **所在文件**：`app/src/main/java/com/example/budgetapp/widget/WidgetUtils.java`；`app/src/main/java/com/example/budgetapp/widget/MiuixSummaryWidgets.kt`；`app/src/main/java/com/example/budgetapp/widget/MiuixQuickSpendWidget.kt` 等 12 个 Miuix 组件类；`app/src/main/res/xml/` 下 18 个 `widget_info` XML；`app/src/main/AndroidManifest.xml`（828–995 行 12 个 provider）
- **涉及类**：`WidgetUtils`、12 个 `Miuix*Widget` Provider、6 个经典 `*Widget` Provider、`MiuixWidgetEngine`
- **涉及方法**：`WidgetUtils.updateAllWidgets`、各小组件 `onUpdate` / `onAppWidgetOptionsChanged`；`MiuixWidgetEngine.loadTodaySummarySnapshot` 等加载器
- **代码位置**：`WidgetUtils.java` 行 23–47（`updateAllWidgets` 仅列出 6 个经典组件类）；`AndroidManifest.xml` 行 828–995（12 个 Miuix provider）；18 个 `widget_info` XML（16 个 `updatePeriodMillis="1800000"`（30 分钟），1 个还款/续费组件 `3600000`，1 个记账模板组件 `0`）；`MiuixSummaryWidgets.kt` 行 12（静态 `SUMMARY_WIDGET_EXECUTOR`）、28–60（`goAsync` 后加载快照并循环 ids 更新 RemoteViews）
- **问题证据**：
  1. 全仓 Grep 确认：`WidgetUtils.updateAllWidgets` 只向 6 个经典组件类发 `ACTION_APPWIDGET_UPDATE`；**12 个 Miuix 小组件类在全仓代码中除自身定义与 `MiuixWidgetPickerActivity` 预览引用外，没有任何地方对它们显式刷新或发更新广播**。
  2. Miuix 小组件只能由系统 `updatePeriodMillis`（30 分钟/1 小时）或用户拖入桌面/调整尺寸（`onAppWidgetOptionsChanged`）触发 `onUpdate`。因此记账后 Miuix 小组件**最长 30 分钟不更新**，而经典小组件即时更新。
  3. **省电陷阱**：Android `updatePeriodMillis` **只对桌面实际放置了实例的小组件才周期广播**（未放置实例的 provider 不会被周期唤醒），30min 周期本身成本极低。若为了“省电”盲目把 Miuix 组件的 `updatePeriodMillis` 清零而不补事件刷新，它们将**永远不自动更新**；反之也不应缩短周期（如改 5 分钟）去轮询。
  4. 经典组件各自在 `onUpdate` 里独立查 SQL（今日收入、今日支出、本月支出、预算等多条 SUM 查询，均复用 `WidgetUtils.WIDGET_EXECUTOR` 单线程串行执行，这点是好的），一次记账触发 N 个组件各自重复查一遍今日/月度汇总；同时 Miuix 组件另建了 `SUMMARY_WIDGET_EXECUTOR` 等静态单线程池，与 `WidgetUtils.WIDGET_EXECUTOR` 互不共享，线程常驻不关闭。
  5. `MiuixWidgetEngine.applyFrostedBackdrop`（474–477 行）当前只是隐藏模糊底图、设置普通 drawable 背景（不现场跑高斯模糊生成大图），Canvas 绘制的进度条/圆环 Bitmap 尺寸很小（如 480×22，约 42KB），不存在 RemoteViews 1MB Binder 超限风险（如实记录排除误判）。
- **产生原因**：新增 Miuix 小组件只实现了标准 `AppWidgetProvider` 回调，遗漏接入应用内的记账后统一刷新机制；各组件独立查询缺少跨组件共享快照。
- **对用户的影响**：桌面放 Miuix 小组件时记账后数字迟迟不更新，误导用户以为未保存而重复记账；多组件同时摆放时一次记账产生多轮重复聚合 SQL。
- **资源消耗影响**：N 个组件重复执行聚合 SQL 与构建 RemoteViews；多套静态 Executor 线程驻留。30 分钟周期本身非主要耗电源。
- **优化方案**：
  1. 建立统一的 `WidgetUpdateCoordinator`（复用 `WidgetUtils.WIDGET_EXECUTOR` 单线程）：所有账单/资产/预算变更提交后统一调它（收敛目前 `FinanceViewModel`、`persistTransactionSyncInternal`、`TransactionDedupEngine` 等多处分散的 `updateAllWidgets` 调用），内部做 300~500ms 防抖合并；先检查桌面是否有任何小组件实例（无实例直接 return），有实例则一次查询共享摘要快照（今日收支、本月支出/预算等公共字段），再分发给**12 个 Miuix 组件 + 6 个经典组件**中桌面已安装的实例使用。
  2. **保留 30 分钟 `updatePeriodMillis` 作为跨午夜与兜底刷新**（不缩短、不清零），日常及时性完全由事件驱动的 Coordinator 保障；消除 `updateAllWidgets` 只含 6 个组件的遗漏。
  3. 特殊数据组件（模板快捷入口、报销等）保留各自专用查询但同样经 Coordinator 统一调度；合并各文件重复的静态 `ExecutorService` 到小组件共享单线程池；同一 provider 多实例循环时复用快照与小 Bitmap。
- **修改范围**：`WidgetUtils.java`（或新增 `WidgetUpdateCoordinator`）、12 个 Miuix 组件与 6 个经典组件的渲染入口（增加可传入预取快照的内部方法，保留原 `onUpdate` 兼容系统调用）、账单/资产/预算变更后的统一触发点。不改任何布局 XML。
- **潜在副作用**：统一快照只包含公共字段，特殊组件若错用公共快照会显示错误数据（所以特殊组件保留专用查询）；触发点收敛时必须保证新增、删除、撤销、编辑、批量操作和资产调整都接入（最稳妥是挂接在统一数据库变更通知或所有提交尾部，不要只挂在“新增”）。
- **回归风险**：中低（只影响桌面组件刷新时效和后台查询次数，不碰记账主流程）。
- **验证方式**：
  - 放置全部 18 种小组件，执行新增/删除/修改/撤销/转账/切账本，断言 18 个小组件都在 1~2 秒内刷新为正确值（特别是 12 个 Miuix 组件不依赖 30 分钟周期也能秒级更新）。
  - 用查询拦截器统计一次记账触发的小组件 SQL 条数（验证重复今日 SUM 查询被合并，且桌面无组件实例时 SQL 次数为 0）。
- **优化收益**：待验证（修复刷新滞后与减少 SQL 次数可计数证明；具体耗时收益待实测）。

## PERF-021

- **问题编号**：PERF-021
- **问题名称**：同页弹窗签名包含易抖动的 `sourceText.hashCode()` 且只保存单个最新签名，页面动态文本变化会导致签名失效、同一笔反复入队并弹 Toast；该隐患当前被 PERF-002 的 120s 粗键压制，修 PERF-002 时若不联动修复将立刻爆发
- **所属模块**：确认弹窗队列与签名抑制（去重稳定性 / 联动回归保护）
- **严重程度**：中（当前被 PERF-002 部分掩盖，但 A/B 页交替覆盖单槽签名已可触发；与 PERF-002 绑定在 P0/P1 同步修复）
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/AutoTrackConfirmQueue.java`；`app/src/main/java/com/example/budgetapp/util/autotrack/PaymentVisitTracker.java`
- **涉及类**：`SelectToSpeakService`、`AutoTrackConfirmQueue`、`PaymentVisitTracker`
- **涉及方法**：`buildPromptSignature` / `isSamePagePromptSuppressed` / `rememberPromptSignature`、`openConfirmPopup`、`AutoTrackConfirmQueue.contains`、`markEntryPageSeen`
- **代码位置**：`SelectToSpeakService.java` 行 1158–1236（`promptSig` 构建、单槽 `lastPromptSignature` 与 SP 单组持久化比对，1204–1214 含 `sourceText.hashCode()`）、2619–2657（`openConfirmPopup` 比对 `activeConfirmPromptSignature` 与队列 `contains(promptSig)` 及入队 Toast 分支）；`AutoTrackConfirmQueue.java`（`DEFAULT_MAX_ITEMS = 100`）；`PaymentVisitTracker.java`（`markEntryPageSeen` 全仓仅在 `SelectToSpeakService:408` 敏感页分支被调用）
- **问题证据**：
  1. `buildPromptSignature` 的 key 包含 `sourceText.hashCode()`（32 位哈希，1212 行）。页面上任何动态文本变化（收银台倒计时 `04:59`→`04:58`、优惠角标轮播、光标/占位提示刷新）都会改变 `sourceText`，导致**同一笔交易的 `promptSig` 不断改变**。
  2. 队列与弹窗判等都依赖 `promptSig.equals(...)`：比较 `activeConfirmPromptSignature`、`PENDING_CONFIRM_QUEUE.contains(promptSig)`（按字符串 equals）——动态文本一变，这些查重**全部失效**，同一笔账单会往上限 100 条的队列里塞入大量副本（每次入队还触发 Toast 提示），关掉当前弹窗后这些副本接连弹出，甚至挤满队列触发 2746 行满队列丢弃逻辑把后面真正的其他交易丢掉。
  3. `isSamePagePromptSuppressed` 只保存**单个** `lastPromptSignature`（内存单字段 + SP 只持久化最后一组）：页面 A 弹窗被 B 覆盖后，再回到 A 时 A 的 10 分钟同页抑制已失效，A 页面再次扫描可能重新弹窗。
  4. `PaymentVisitTracker.markEntryPageSeen`（刷新 visitId）全仓只在敏感页分支调用，普通收银确认页不刷新，因此 `visitTag` 不能区分在同一页面连续发起的两笔同额交易，而 `textHash` 又随页面动态元素抖动。
  5. **关键耦合**：当前之所以日常不容易爆发“倒计时导致重复入队刷屏”，是因为 `openConfirmPopup` 前面的 `crossSourceKey`（金额+方向 120 秒）在第 2623 行先把第二笔直接 return 掉了——**PERF-002 的粗键正在替 L4/L5 的签名抖动兜底**。只删粗键不改签名，用户立刻遭遇队列膨胀与连续重复弹窗；只改签名不改粗键，则 PERF-002 的真实同额漏记照旧存在。
- **产生原因**：用“整页原始文本哈希”充当“一笔交易的稳定身份”，混淆了页面展示装饰文本与交易业务属性；同页签名用单值而非有界 Map。
- **对用户的影响**：特定动态页面重复弹窗/队列被垃圾副本塞满丢单；且严重阻碍 PERF-002 的正确修复。
- **资源消耗影响**：签名抖动期间同一笔反复进入 Engine 决策、查指纹、入队、弹 Toast、执行主线程 Keystore 加密恢复快照 `commit`（联动 PERF-008 放大卡顿与耗电）。
- **优化方案**：
  1. 队列与弹窗合并改用**稳定业务键 `bizKey`**：
     - 有可靠订单号/交易单号：`bizKey = sourcePackage + "|" + orderId + "|" + amountCents + "|" + type`；
     - 无订单号但有精确账单交易时间：优先使用页面上印出的交易时间字段（不受倒计时影响）+ 金额分 + 方向 + 规范化商户 + 支付方式账户：`bizKey = type + "|" + amountCents + "|" + merchantCanonical + "|" + account + "|" + billTimeField`（注意只把**解析自业务字段**的 time 纳入，不用页面任意位置数字）；
     - 无订单号也无可靠账单时间时：`bizKey = sourcePackage + "|" + visitId + "|" + type + "|" + amountCents + "|" + merchantCanonical`。
  2. **合并边界严格保护真实新交易**：正在展示的同一个 Active 弹窗期间（窗口未关闭）相同 `bizKey` 只合并入队一次、不重复 Toast、不重写恢复快照；**当上一弹窗已经被用户保存或关闭后**，新候选不再仅凭分钟级 `bizKey` 静默丢弃，而是交由 `TransactionFingerprintStore` 的精确指纹（同单号/短窗精确指纹）判断是否已落库——无订单号且同分钟同店同额但用户确实又付了一笔的场景，**宁可多弹一次确认窗让用户选，也不静默吞掉**（这与 PERF-002 保护原则完全一致）。
  3. `lastPromptSignatures` 从单槽改为有界 LRU Map（容量 32、TTL 10 分钟，key 用上述稳定业务键），A/B 页交替互不覆盖；持久化 SP 仅在后台合并写最近少量签名（或直接依赖内存 Map + Room 指纹表，重启后不持久化未保存签名以保不漏记）。
  4. `AutoTrackConfirmQueue` 查重按 `bizKey` 判断并合并同键项字段（保留信息更全的项），清理 `promptSig` 残留字段引用避免两套键混用。
- **修改范围**：`SelectToSpeakService.java`（签名与队列判等、抑制 Map）、`AutoTrackConfirmQueue.java`（按 `bizKey` 存取查重）、`PaymentVisitTracker.java`（如需在非密码收银确认入口调用 `markEntryPageSeen`，必须先过敏感页守卫）。
- **潜在副作用**：见上——无订单号且账单时间只到分钟时，同店同分钟同额两笔真实消费理论上会共享 `bizKey`，因此**展示中（Active 窗口存活期）合并是安全的，关闭弹窗后的新候选绝不能仅凭该粗业务键静默吞掉**，必须落到指纹或让用户确认。这条保护原则写死进测试断言。
- **回归风险**：中高（涉及弹窗去重平衡，必须与 PERF-002 作为同一个不可分割的变更交付和验证）。
- **验证方式**：
  - 纯逻辑单测：同一页面文本只改倒计时数字，`bizKey` 不变；同店 20 元第 1 笔弹窗关闭后 30 秒来第 2 笔（无订单号）→ 仍弹确认窗；有订单号的两笔不同订单→都弹；同订单号从无障碍+通知同时上报→队列只有 1 项。
  - 60 次倒计时抖动回调压测：队列中同交易副本数恒为 1，Toast 不刷屏，关闭当前窗后不连发同交易弹窗。
- **优化收益**：待验证（消除签名抖动导致的重复入队为确定机制收益，减少的后台无效处理次数可直接计数）。

## PERF-022

- **问题编号**：PERF-022
- **问题名称**：冷启动主线程路径含规则热更新覆盖包读盘解析与规则写回、Startup Initializer 及全局 Activity 样式注入；内置 Baseline Profile 仅 59 行类级规则，Compose 热点覆盖有限
- **所属模块**：应用冷启动（CPU / IO / 启动配置）
- **严重程度**：低（具体启动耗时待实测；未安装规则覆盖包时第 1 点开销极小，不夸大严重度）
- **所在文件**：`app/src/main/java/com/example/budgetapp/MyApplication.java`；`app/src/main/java/com/example/budgetapp/recognition/RecognitionRulePackUpdater.kt`；`app/src/main/baseline-prof.txt`；`app/build.gradle.kts`
- **涉及类**：`MyApplication`、`RecognitionRulePackUpdater`、`MiuixViewStyler`、AndroidX Startup Initializers
- **涉及方法**：`MyApplication.onCreate`（`applySavedOverride`、MCP 自启检查、`ThemeConfig.ensureMiuixMode`、`cleanupLegacyNotification`/`ScreenshotBubbleWatcher.sync`、全局 `registerActivityLifecycleCallbacks`）、`RecognitionRulePackUpdater.getOverrideFile` / `readOverrideJson` / `applySavedOverride`
- **代码位置**：`MyApplication.java` 行 46–158（`onCreate`；50 行 `applySavedOverride`、70 行主题、73–74 通知清理/同步、106–147 全局 Activity 回调、151–190 IdleHandler+1.2s 延迟任务）；`RecognitionRulePackUpdater.kt` 行 42–48（`getOverrideFile` 会 `mkdirs`）、63–72（`readOverrideJson` 读盘+`JSONObject`）、77–81（`applySavedOverride` 调 `A11yRuleRepository.applyBuiltInOverlayFromJson`）；`app/src/main/baseline-prof.txt`（59 行）；合并 Release Manifest（2026-12-26 12:31 构建产物）`InitializationProvider` 含 `WorkManagerInitializer`、`EmojiCompatInitializer`、`ProcessLifecycleInitializer`、`ProfileInstallerInitializer`
- **问题证据**：
  1. `MyApplication.onCreate` 主线程同步执行 `RecognitionRulePackUpdater.applySavedOverride`：若用户曾在线更新识别规则覆盖包（`filesDir/rules/recognition_rules_override.json` 存在且 >2B），主线程同步 `mkdirs` 检查、`readText` 读全文件、`JSONObject` 解析，并调用 `applyBuiltInOverlayFromJson`（把覆盖规则应用到规则库，按规则仓库存储机制涉及规则持久化写入）。未下载覆盖包的用户此处只有一次文件存在性检查（成本极小，如实说明）。
  2. 主线程 `onCreate` 还同步做通知旧渠道清理、`ScreenshotBubbleWatcher.sync`（截图气泡默认 false，但 `cleanupLegacyNotification` 在 sync 前单独跑）、`ThemeConfig.ensureMiuixMode`。全局 `ActivityLifecycleCallbacks` 在每个非 Main/非确认 Activity `onActivityStarted` 都跑 `MiuixViewStyler.applyToActivity`（遍历 View 树改样式）。
  3. AndroidX Startup 在 `Application.onCreate` 之前初始化 WorkManager、EmojiCompat、ProcessLifecycle、ProfileInstaller（合并 Manifest 已核实）。
  4. `baseline-prof.txt` 只有 **59 行**手写规则（主要是几个入口类/ViewModel/DB 类的类级声明），几乎未覆盖 Compose Runtime 重组/布局引擎与项目 Compose 页面（如 `MiuixRecordPageKt`、`MiuixAutoTrackConfirmScreenKt` 等编译生成的海量函数）——首屏和首次弹窗热点代码大多未能提前 AOT。已有依赖 `profileinstaller`（`build.gradle.kts:260`）。
  5. 正面措施（如实记录）：向量预热、WorkManager 排程、计息闹钟已延后到 `IdleHandler + 1200ms`；Manifest 主动 `tools:node="remove"` 移除了 `ai.onnxruntime.TelemetryInitializer`（省去 ONNX 遥测初始化开销）。
- **产生原因**：热更新规则应用被当作启动同步前置步骤；Baseline Profile 手工编写少量类名而非真机采集生成。
- **对用户的影响**：冷启动首帧与首屏可交互时间可能变长（尤其是安装过规则覆盖包的用户），首次弹出确认 Compose 弹窗加载偏慢。具体毫秒数全部待测。
- **资源消耗影响**：启动期主线程文件 IO 与 JSON 解析/写回、Compose/协程代码 JIT 解释执行开销。
- **优化方案**：
  1. 规则覆盖包改**后台线程预载 + 原子替换内存快照**（内置规则先行保底，覆盖包就绪后更新 volatile 快照引用；规则文件写回持久化也只合并一次写盘，不在主线程同步做）。
  2. `ScreenshotBubbleWatcher.cleanupLegacyNotification` 和 `sync` 放入 IdleHandler 延迟任务，并在开关关闭时跳过非必要 Observer/通知查询；`ThemeConfig.ensureMiuixMode` 值已正确时不写 SP。
  3. 通过新增独立 `:benchmark` 测试模块运行 `BaselineProfileRule` 生成真实 `baseline-prof.txt`：覆盖冷启动进首页、首页切明细/统计/资产 Tab、自动记账确认弹窗弹出与滑动，产物打包进 Release APK（**不修改业务逻辑、不接入 CI**）。
  4. `MiuixViewStyler.applyToActivity` 给根 View 打“当前主题版本已处理”tag，主题未变时跳过重复全树 View 遍历改样式。
- **修改范围**：`MyApplication.java`、`RecognitionRulePackUpdater.kt`、`MiuixViewStyler.kt`；Baseline Profile 部分仅新增 `:benchmark` 测试源码模块（执行需用户授权）。
- **潜在副作用**：覆盖规则后台异步就绪前，启动后最初极短时间内的首次识别先用内置默认规则（覆盖包本身定位是补充/兜底，内置规则保底不影响基本识别，且就绪后原子替换无并发撕裂）；Baseline Profile 在 Debug 包无效，必须用 Release/Benchmark 包测试。
- **回归风险**：低（不改业务逻辑，仅调整初始化时机与 AOT 配置）。
- **验证方式**：Macrobenchmark `StartupTimingMetric`（Cold，`CompilationMode.Partial(BaselineProfileMode.Require)` vs `None`）测 P50/P95；Perfetto 验证启动期主线程无规则 JSON 读盘/写盘。
- **优化收益**：待验证（必须实测，不虚报数字）。

## PERF-023

- **问题编号**：PERF-023
- **问题名称**：截图气泡观察器监听全部图片媒体库变更，查询 `selection=null` 不预筛时间且每次变更新建协程查 MediaStore（默认关闭）
- **所属模块**：截图监听（媒体库 IPC）
- **严重程度**：低（`screenshot_ai_bubble_enabled` 默认 `false`）
- **所在文件**：`app/src/main/java/com/example/budgetapp/capture/ScreenshotBubbleWatcher.kt`；`app/src/main/java/com/example/budgetapp/capture/ScreenshotBubbleSettings.kt`
- **涉及类**：`ScreenshotBubbleWatcher`、`ScreenshotBubbleSettings`
- **涉及方法**：`sync`（Observer 注册）、`onChange` / `handleMediaChange`、`resolveScreenshotCandidate`、`queryRow`、`looksLikeScreenshot`、`markCandidateIfNew`
- **代码位置**：`ScreenshotBubbleSettings.kt:23-24`（默认 false）；`ScreenshotBubbleWatcher.kt:138-152`（注册 `EXTERNAL_CONTENT_URI`，`notifyForDescendants=true`）、175–186（每次回调 `scope.launch`）、199–206、233–255（`contentResolver.query(uri, projection, null, null, "DATE_ADDED DESC, _ID DESC")` 第 235 行 `selection=null`，先 `moveToFirst` 取首行后在 253–254 行 Java 层判断时间与截图路径）、264–279（每次调用 `lowercase(Locale.ROOT)` 分配新字符串）、281–291
- **问题证据**：监听器挂在整个图片媒体库上（任何 App 保存照片、表情包、云相册同步都会触发回调），`selection=null` 不做 SQL 预筛，每次回调创建新协程发起一次跨进程 MediaStore 查询取最新一行后再做文件名/路径字符串匹配，没有并发事件合并；非 rowId 集合变更每次查全表最新一条。默认关闭所以不影响默认用户。
- **产生原因**：厂商截图命名/目录差异大，开发者选择在应用层匹配名称；缺少 ContentObserver 事件合并与并发限流。
- **对用户的影响**：开启气泡的用户批量保存图片时后台有额外 MediaProvider 查询与协程开销；普通非截图图片被白查一次。
- **资源消耗影响**：批量图片变更时的多协程并发 IPC 查询、CursorWindow 分配与路径小写字符串创建。
- **优化方案**：把每次回调直接 `scope.launch` 改为投递到 `Channel.CONFLATED`（或 150ms debounce）由单消费者协程处理最新事件；非具体 rowId 的集合变更查询加宽松时间预筛（如最近 60 秒，保证不漏截图），具体 rowId URI 查询保持原样精确查询；`looksLikeScreenshot` 的 `name`/`path` 小写结果存局部变量复用。
- **修改范围**：`ScreenshotBubbleWatcher.kt`（协程消费方式与宽松 selection）。
- **潜在副作用**：硬时间过滤若设太窄（如 5 秒）或误滤 `DATE_ADDED` 可能漏掉部分 ROM 延迟入库的截图——所以采用 60 秒宽松预筛 + CONFLATED 合并，绝不漏新截图。
- **回归风险**：低（开关默认关闭，截图气泡点击后才识别且仍需确认）。
- **验证方式**：开启开关，连续快速保存 20 张普通照片 + 3 张截图，统计 MediaStore `query` 次数（从约 23 次降为合并后的极少次）并确认 3 张截图都弹气泡、普通照片不弹。
- **优化收益**：待验证（查询次数减少可计数验证，整体耗电收益极小暂无法估算）。

## PERF-024

- **问题编号**：PERF-024
- **问题名称**：本地 MCP 服务用 1 秒 `SoTimeout` 异常轮询 `accept()`（每秒构造一次 `SocketTimeoutException`），且类注释“工具全部只读”与实际写工具能力不一致（默认关闭）
- **所属模块**：MCP 本地服务（线程调度 / 职责一致性）
- **严重程度**：低（`McpConfig.isEnabled` 默认 false，关闭时不启动，零开销）
- **所在文件**：`app/src/main/java/com/example/budgetapp/mcp/McpLocalServer.java`
- **涉及类**：`McpLocalServer`、`McpConfig`、`McpTransactionWriter`（写工具实现类，本次未逐行审计其内部 SQL）
- **涉及方法**：`accept` 监听循环（`setSoTimeout` / 捕获 `SocketTimeoutException`）、`buildTools(boolean writeEnabled)`、服务停止逻辑
- **代码位置**：`McpLocalServer.java` 行 59–61（注释“工具全部只读”）、85（`ss.setSoTimeout(1000)`）、97–98（`INSTRUCTIONS` 含 `update_transaction`/`add_transaction`/`delete_transaction`）、144–164（`127.0.0.1` 绑定、accept 循环捕获超时异常继续、线程池 2~12 队列 32 `AbortPolicy`）、965（`buildTools(boolean writeEnabled)`）
- **问题证据**：
  1. 为每秒检查 `running` 标志退出而设置 `setSoTimeout(1000)`，通过抛异常再 catch 实现轮询，每秒构造一次 `SocketTimeoutException`（带完整堆栈填充），服务开启时空闲也在每秒做一次无效唤醒和异常构造。
  2. 客户端池队列 32 + `AbortPolicy`：突发高并发超出 44 个任务时抛 `RejectedExecutionException`，若 accept 层未妥善回写错误响应并关闭 socket，客户端会空等读取超时。
  3. 类注释声称“工具全部只读”，但 `INSTRUCTIONS` 和 `buildTools` 实际提供写账单工具（配套 `McpTransactionWriter` 存在）：文档与实际能力不一致，且写工具若绕过统一事务持久化层直接改库可能漏资产余额/同步副作用（本次未逐行审计 `McpTransactionWriter` 内部 SQL，列为需补审项而非断言已发生错误）。
- **产生原因**：用阻塞 `ServerSocket` + 超时异常做简单退出机制；后续加写工具未同步类注释与安全边界说明。
- **对用户的影响**：默认关闭无影响；开启时空闲每秒一次异常开销极小，高并发工具调用可能遇到无响应拒绝。
- **资源消耗影响**：开启时每秒一次异常栈构造与唤醒；多余线程池核心线程空闲常驻（2 个核心线程）。
- **优化方案**：改为标准阻塞 `accept()`（不设 `SoTimeout`），在 `stop()` 中先置 `running=false` 再主动 `serverSocket.close()`，让 `accept()` 立即抛 `SocketException` 正常退出——彻底消除每秒轮询且代码更简单；`stop()` 后清理 socket 引用防重复绑定；捕获 `RejectedExecutionException` 时给客户端明确返回 HTTP 503 JSON-RPC 错误并 `finally` 关闭 socket；修正类注释并核查 `McpTransactionWriter` 是否复用统一资产同步事务。
- **修改范围**：`McpLocalServer.java`（监听退出、拒绝处理、注释）。
- **潜在副作用**：`stop()` 后立刻重新 `start()` 需确保旧 ServerSocket 已 close 且 `SO_REUSEADDR` 正常，避免端口短暂占用（通过循环重启测试验证）。
- **回归风险**：低（默认关闭子系统）。
- **验证方式**：连续 20 次 start→查询→stop→立即 start，验证无 `BindException`、无残留监听线程；Perfetto 确认开启空闲时无每秒异常唤醒 CPU 活动。
- **优化收益**：待验证（消除每秒唤醒可计数；整体省电幅度极小暂无法估算）。

## PERF-025

- **问题编号**：PERF-025
- **问题名称**：上帝类中残留死代码/调试递归与参数爆炸式重载（连续 4 个 `Runnable` 位置参数），且 `AGENTS.md` 核心架构约定与真实代码多处严重漂移，给性能优化带来高误判风险
- **所属模块**：代码质量 / 架构可维护性（重构安全前提）
- **严重程度**：低（死代码经 R8 裁剪后运行时开销极小，主要风险是诱导后续维护者做错优化或传错参数导致业务 Bug）
- **所在文件**：`app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`；`app/src/main/java/com/example/budgetapp/util/AutoAssetManager.java`；`app/src/main/java/com/example/budgetapp/recognition/AssetAccountRules.java`；`AGENTS.md`
- **涉及类**：`SelectToSpeakService`、`AutoAssetManager`、`AssetAccountRules`
- **涉及方法**：`startForegroundNotification`（死方法）、未调用调试树打印递归（3673–3715、4783–4825 附近）、11 个 `showConfirmWindow` 重载、10 个 `saveTransactionToDatabase` 重载、6 个 `saveTransferToDatabase` 重载
- **代码位置**：`SelectToSpeakService.java` 行 1149（`SILENT_AUTO_POST_MAX_AMOUNT = 500d` 残留常量及“待确认收件箱”过时注释）、2292–2395（11 个 `showConfirmWindow` 重载）、2889–2910（`startForegroundNotification` 无调用死方法，1025 调用点已注释）、2913–3005（10 个 `saveTransactionToDatabase` 重载，2978 行签名含连续 4 个 `Runnable onSaved, Runnable onFailed, Runnable onDuplicate, Runnable onCommitted`）、3244–3308（6 个 `saveTransferToDatabase` 重载）；`AGENTS.md`（漂移对照见 `PERFORMANCE_ARCHITECTURE.md` 第 10 节）
- **问题证据**：
  1. **位置参数爆炸与回调顺序隐患**：`saveTransactionToDatabase` 最多 24 个位置参数，其中 `onSaved, onFailed, onDuplicate, onCommitted` **连续 4 个同类型 `Runnable`**（2978 行）挨着传——任何一个调用点把 `onDuplicate` 和 `onCommitted` 或 `onFailed` 写反顺序，Java 编译器**完全不会报错**，后果就是“保存成功走了失败回调/指纹不记录”或“重复被拦截却执行了已提交指纹记录”（后者尤其危险：重复账单没保存却把指纹标成已记录，导致后续真实账单被误拦截漏记）。`showConfirmWindow` 11 个重载也有连续十余个 `String` 参数挨着传。
  2. **死代码与旧常量**：`startForegroundNotification` 唯一调用点已注释但方法保留；`SILENT_AUTO_POST_MAX_AMOUNT` 注释仍写“进入待确认收件箱”（该队列早已下线）；`keepAliveView` 1×1 透明悬浮窗无业务用途（PERF-017）；`TransactionImportDedup.isDuplicate(tx, list)` 0 调用且每次全量建索引（PERF-016）。
  3. **`AGENTS.md` 与代码严重漂移**：
     - 文档写“`confidence >= 0.85` 静默入账”，代码 `AutoAccountingEngine.java:529-553` 实际**实时一律 `CONFIRM_POPUP`，绝不静默落库**；
     - 文档写“资产识别统一走 `AssetAccountRules`、禁止双向 contains”，代码主决策链走 `AutoAssetManager`（仅导入器 4 处调 `AssetAccountRules`）；
     - 文档写 `SettingsActivity.isDuplicateTransaction`，代码 0 匹配（已改为 `TransactionImportDedup`）；
     - 文档写 `markEntryPageSeen` 在入口页调用，代码只在敏感页分支调用；
     - 文档写“使用 Java 8 特性”，`app/build.gradle.kts:163-171` 实际配置 Java **21**（`VERSION_21` / `JVM_21`）。
  4. **572 行完整死类（132–703）残留**：`MiuixRecordPage.kt` 中 `class MiuixRecordPage`（138–703 行，含完整 `RecordTopBar`/`RecordContent`/订阅逻辑）经全仓 Grep 核实**没有任何外部构造调用**（外部主壳 `MiuixMainShell.kt:419` 调用的是 750 行起的顶层函数 `MiuixRecordTabScreen`），属于纯重复死代码，严重误导维护与代码阅读。
  5. 客观肯定：核心底层规则（`LocalAutoTrackRulePack` 预编译 `CompiledGroup`、`AmountRules` 预编译 Pattern、`TimeRules` 的 `BoundedCharSequence` 预算、`TransactionImportDedup` 分桶索引、OCR session 常驻与 `ScreenOcrFallback` 退避）已经有不少良好优化；当前主要债务集中在**外围调度链、多轨并行实现与文档滞后**，不需要推倒重写。
- **产生原因**：长期兼容旧签名层层包委托、上线前将实时策略改为强制确认但未同步清理旧常量与文档；规范制定后只在部分模块落地。
- **对用户的影响**：直接性能开销很小，但按错误 `AGENTS.md` 描述进行后续“优化”极易误开静默入账或改错资产规则，间接引发错账/漏记；参数错位可能引发严重逻辑 Bug。
- **资源消耗影响**：源码维护与认知成本极高；运行时开销在 R8 摇树后基本可忽略。
- **优化方案**：
  1. **优先修订 `AGENTS.md` 过时契约**（经用户确认后作为独立文档变更）：以当前源码真实行为（实时一律弹窗确认、Java 21、现行去重类名、资产匹配真实链路、`markEntryPageSeen` 真实调用点）替换过时描述。在文档修订前，本审计 7 份报告作为准确事实依据。
  2. **用不可变值对象 + Builder 替代参数爆炸**：确认弹窗与保存统一使用不可变 `TransactionSaveCommand`（或扩展已有 `AutoTrackConfirmItem`）+ Builder 具名设置 `onSaved`/`onFailed`/`onDuplicate`/`onCommitted`，内部核心方法只保留一个签名，原 10+ 个旧重载先保留为薄包装委托（零行为变化、外部调用点不用全改，消除后续新代码传错 `Runnable` 顺序的风险）。
  3. **小步清理已证实死代码**：删 `startForegroundNotification` 死方法（及无其他引用的 channel 常量）、`SILENT_AUTO_POST_MAX_AMOUNT` 死常量、`TransactionImportDedup.isDuplicate(tx, list)` 0 调用陷阱方法；删除前先全仓 grep `Class.forName` / `getDeclaredMethod` / Xposed Hook 字符串确认无反射引用。
  4. **渠道 Handler 物理拆文件放到 P3 后期再做**：当 P0/P1 修复稳定、测试护栏齐全后，把各渠道 `handleXxx` **纯剪切**到 `autotrack/wechat/`、`autotrack/alipay/` 等独立类中，`SelectToSpeakService` 仅保留系统生命周期/节流/委派（目标降到 2000 行以内）；不在性能优化第一期做大规模搬家。
- **修改范围**：`AGENTS.md`（单独提交）、`SelectToSpeakService.java`（值对象委托、死代码删除、后期纯剪切拆类）。
- **潜在副作用**：参数对象封装时必须逐字段核对旧重载默认补参（如 `excludeFromStats=false`、`learnSource=...`、`ledgerId` 兜底值），不能漏默认值；删死代码需防反射引用（本项目 `SelectToSpeakService` 在 `com.google.android.accessibility.selecttospeak` 包且声明 Xposed 相关 meta-data，**务必先检查 `xposed/` 目录是否有对该 Service 方法名的反射 Hook**！）。
- **回归风险**：低（值对象薄委托与确认无反射的死代码删除）；后期拆渠道文件为中风险（放在 P3 末段做）。
- **验证方式**：`proguard-rules.pro` / Xposed Hook 引用核查；本地编译（用户授权后）与既有单测；委托映射单测（验证每个旧重载委托到新 Builder 后各字段一一相等）；`AGENTS.md` 修订后与源码核对清单。
- **优化收益**：暂无法估算（主要是防错与维护性收益，直接运行时性能收益小，不作夸大）。

---

## 附：本次审计“已核实排除/不应误报”的常见直觉怀疑（提升证据可信度）

审计过程中对以下直觉上常被怀疑的点做了源码核实，确认**不成立或已被良好控制**，特此明确列出以免后续重复误报、做错优化：

1. **“无障碍规则每次扫描都从磁盘读 JSON”——不成立**：`A11yRuleRepository` 有 `@Volatile cachedRules` 内存缓存（`A11yRuleRepository.kt:30, 739–749`），只在首次加载或保存规则时读写文件。真实问题是每次 `tryCustomA11yRules` 全量 filter 两遍、未用 `hasEnabledRuleForPackage` 短路就先 `captureSnapshot`，以及 `A11yRuleEngine` 每次 `Pattern.compile`（见 PERF-007）。
2. **“`LogRedactor`、`AmountRules`、`OcrLineCleaner`、`TimeRules` 每次编译正则”——不成立**：它们的核心 Pattern 均为 `static final` 预编译，且 `TimeRules` 对全量时间正则使用 `BoundedCharSequence` 做了步数/时间预算防 ReDoS。真正每次编译正则的是 `A11yRuleEngine`、`String.matches` 和渠道 Handler 循环内 `Pattern.compile`（见 PERF-001、PERF-007）。
3. **“ONNX Runtime 每次 OCR 重建 Session / 模型常驻泄漏”——不成立**：`OnnxOcrEngine` 的 det/rec `OrtSession` 单例常驻复用，Tensor/Result 用 try-with-resources 及时关闭并回收裁剪 Bitmap；`ScreenshotOcrHelper` 在 finally 中关闭 ML Kit `recognizer` 并回收 bitmap。ML Kit 的真实成本是每次重新 `TextRecognition.getClient` 初始化和最长 10s `Tasks.await` 同步阻塞（见 PERF-009 队列阻塞部分），不是 session 泄漏。
4. **“无障碍截屏 OCR 疯狂轮询耗电”——不成立**：`ScreenOcrFallback` 已有 600ms 最小间隔、8s 同页冷却、30s 失败退避与跨重启持久化退避，`HardwareBuffer` 和 `Bitmap` 都正确关闭回收（属于良好实践，继续保持）。
5. **“首页每次重组都新建 LiveData 导致无限查库”——不成立**：`MiuixRecordPage` 和 `MiuixDetailsPage` 均已用 `remember(...)` 包裹 LiveData 创建，`summary`/`groupBy` 也有 `remember(transactions)`。真实问题是订阅窗口过宽（7 个月）、表级失效清年缓存与多页预加载重查（见 PERF-014、PERF-015）。
6. **“主线程每次记账都解密 WebDAV 密码/查数据库预算”——不成立**：`FinanceViewModel` 调用 `triggerAutoUploadIfEnabled` 都在 `databaseWriteExecutor` lambda 内（后台线程）；`flushPendingAutoUploadIfNeeded` 先检查 `auto_sync && dirty` 标志为真才读 `SecretStore` 解密，只有存在未同步脏数据时回前台才触发一次；`MonthlyBudget.resolve` 只读 SP 不查 Room。
7. **“导入去重是 O(M×N) 暴力比对”——不成立**：`TransactionImportDedup.Index` 用 `byDateType` 与 `byOrderNo` 两个 HashMap 分桶，平均 O(1) 查询。其问题只是 `Entry` 持有完整 `Transaction` 引用与 0 调用的一次性重建索引陷阱方法（见 PERF-016）。
8. **“`AutoAssetManager` 默认每次识别都卡主线程查库”——有条件成立**：`matchAsset` 第一行检查 `key_enable_auto_asset`（默认 `false`，入口立即返回 -1），所以默认配置下 `DecisionEngine.resolveAsset` 不会因它阻塞查库（但默认也因此没走上账户模糊匹配）；只有用户开启该开关后，跨池 `CountDownLatch` 与主线程循环调用阻塞才会真实发生（见 PERF-006）。
9. **“`KeepAliveService` 每次刷新通知执行 6 个 shell 进程”——不成立**：`buildNotification` 里查无障碍状态走的是 `AccessibilityManager.getEnabledAccessibilityServiceList`（Binder IPC），不执行 shell。真正的 shell 命令风暴在 `ShizukuManager.grantBackgroundKeepAlive`（6 条 shell）在 Shizuku Binder 就绪监听中被触发（作为冷启动/启动辅助开销关注，因 Shizuku 未授权时无法触发，默认无影响，未单列为主问题）。

