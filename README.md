<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_app_icon.png" width="104" height="104" alt="布卡记账 · Booka" />

# 布卡记账 · Booka

**本地优先、无账号无广告的 Android 原生记账应用**

多通道自动记账 · 离线 OCR 与向量分类 · AI 记账助手 · 本地 MCP · 端到端加密 AA 分账

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-FF6B6B?style=flat-square)](https://developer.android.com/ndk/guides/abis)
[![UI](https://img.shields.io/badge/UI-Compose%20%2B%20Miuix%20OS4%20%2F%20COUI-4285F4?style=flat-square)](https://github.com/compose-miuix-ui/miuix)
[![License](https://img.shields.io/badge/License-Apache%202.0-2ECC71?style=flat-square)](./LICENSE)

[界面预览](#界面预览) · [核心功能](#核心功能) · [自动记账](#自动记账与-ai-协作) · [下载安装](#下载与安装) · [隐私与权限](#数据隐私与默认状态) · [进阶与源码构建](#进阶与源码构建)

</div>

> 数据库 schema **v51** · 包名 `io.github.poorka.booka`
>
> 本项目基于 [cypressincloud/Tally](https://github.com/cypressincloud/Tally) 二次开发，感谢原作者的开源贡献。

---

## 为什么是布卡

| 本地优先 | 可解释自动化 | 原生质感 |
|---|---|---|
| 无需注册账号，无广告与追踪 SDK。账单、资产、预算与规则默认保存在本机 Room 数据库，断网照样完整记账。 | 每次自动识别都带来源、置信度与重复预警；敏感页面硬中止，实时自动记账一律弹确认窗，绝不静默落库。 | 基于 Jetpack Compose 构建，支持 **Miuix OS4** 液态玻璃与 **COUI** 独立主题双皮肤实时切换，提供年/月/周/展开月历视图、宽屏侧栏、深色主题与实时模糊导航栏（低版本安全降级）。 |

---

## 界面预览

<table>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/01-calendar-home.png" width="320" alt="账单日历首页" /><br />
      <sub><b>账单日历</b><br />热力背景与农历节气</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/02-quick-record.png" width="320" alt="记一笔面板" /><br />
      <sub><b>记一笔</b><br />报销、摊销与大件</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/03-autotrack-confirm.png" width="320" alt="自动记账确认弹窗" /><br />
      <sub><b>自动记账确认</b><br />防重提醒与 AI 识别</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/04-ai-assistant.png" width="320" alt="AI 记账助手" /><br />
      <sub><b>AI 记账助手</b><br />文本、语音与图片</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/05-stats-overview.png" width="320" alt="统计概览与 AI 账单解读" /><br />
      <sub><b>统计概览</b><br />环比趋势与 AI 解读</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/06-stats-breakdown.png" width="320" alt="收支构成分析" /><br />
      <sub><b>收支构成</b><br />年月日周与分类下钻</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/07-details.png" width="320" alt="账单明细" /><br />
      <sub><b>账单明细</b><br />按日分组与筛选汇总</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/08-assets.png" width="320" alt="资产总览" /><br />
      <sub><b>资产总览</b><br />资产负债与借出快照</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/09-widgets.png" width="320" alt="桌面小组件" /><br />
      <sub><b>桌面组件</b><br />Miuix 组件与一键添加</sub>
    </td>
    <td align="center" valign="top" width="50%">
      <img src="docs/images/10-settings.png" width="320" alt="设置页" /><br />
      <sub><b>设置中心</b><br />外观与效率工具箱</sub>
    </td>
  </tr>
</table>

---

## 核心功能

| 模块 | 亮点 |
|---|---|
| **记账与账本** | 收入 / 支出 / 转账 / 分期 / 报销（含退款候选提示与一键抵扣）；优惠前金额与三字段联动、已核对徽章；年/月/周/展开月历切换与收支/结余模式；多账本隔离（分类/标签/商户规则独立隐藏或删除、新建账本场景模板、AA 账本强制不计入总账本）；编辑返回自动保存；模板、周期记账、自动续费；报销单 FIFO 单事务核销；重复清理区分完全相同与疑似重复；批量编辑（含合并、迁移账本、多选导出 Excel/长图小票与 `GlassActionBar`）与白名单安全删除（5 分钟整批撤销） |
| **自动记账** | 无障碍统一管道 + 本地规则包、银行短信与剪贴板短信自动识别（免短信权限，支持弹出式/实况通知核对）、截图识别（Shizuku / Root）、HyperOS 4 小爱与小米钱包 LSPosed 模块四条通道；支持离线 OCR、语义向量分类、可选无感 AI 兜底、支付方式账户强记忆与三选一增量学习 |
| **AI 助手** | 兼容任意 OpenAI 风格接口（Base URL 自动补齐与 400/422 参数降级重试），文本 / 视觉 / 音频可分别配置模型与 Key；贴底可调高度对话面板，支持自然语言记账查账、图片与语音转草稿、下月预算建议草案、周期支出/报销候选/语义去重等增强能力 |
| **资产管理** | 现金、银行卡、信用、理财、负债、借出、分期；卡面背景与手动排序；账户合并；转账手续费（固定金额/万分比费率、扣款或单独记账及常用转账组合预设）；理财买卖台账（移动加权成本、已实现盈亏与导出）；自动账户匹配、按分类记忆关联资产与组合支付拆分（自动过滤红包/立减/券）；每日真实快照与净资产曲线；信用卡免息期估算与活期计息 |
| **预算与存钱** | 月度总预算 / 分类预算、沿用上月、预算对比与年度视图；「不计入预算」与「不计入收支统计」独立生效且不影响资产；储蓄目标与 365 天 / 52 周 / 12&36 存单计划 |
| **统计与报告** | 年 / 月 / 周趋势、分类与标签统计、大件摊销、年度热力图、高频商户与消费习惯；本地秒算离线财务体检报告，可选脱敏 AI 点评 |
| **AA 多人分账** | 均摊 / 按金额 / 按权重（整数「分」运算 + 最大余数法）；最少转账次数清账；客户端 AES-256-GCM 端到端加密同步，好友可通过 `#k=` 链接免安装 H5 只读查账 |
| **导入与桌面** | 微信/支付宝官方账单（含加密包）、银行流水 PDF、一木/蜜蜂/小米钱包/飞鸭/咔皮/随手记/鲨鱼等账单预演导入与按批次撤销；ZIP/CSV 导出；18 个 Miuix 风格桌面小组件、快捷磁贴全屏记一笔页、各厂商实况提醒样式与自定义顶栏图标排序 |

---

## 自动记账与 AI 协作

默认**全部关闭**，按需在设置中启用。无障碍通道默认启用智能白名单（覆盖常见支付/金融/银行/出行及用户自选应用），并排除本应用、系统界面与桌面 Launcher；如需更广范围可在设置中切换为监听全部第三方应用。

```mermaid
flowchart LR
    A["第三方页面 / 短信 / 截图"] --> B{"敏感页守卫"}
    B -->|"密码 / 验证码 / 安全键盘"| X["立即中止，不记录"]
    B -->|"安全"| C["渠道 Parser / 通用银行规则<br/>或 PP-OCRv6 Small 离线兜底"]
    C --> D["规则包 + 向量模型 + 用户规则"]
    D --> E["置信度评分与防重检查"]
    E --> F["确认弹窗（防重预警 / 退款候选 / AI 识别）"]
    F --> G["用户确认后入账 + 增量学习"]
```

> 实时自动记账链路一律弹出确认窗，绝不静默落库；仅显式导入与 AI 对话草稿等非实时流程按策略分级处理。

| 通道 | 适用场景 | 权限 / 依赖 |
|---|---|---|
| **无障碍 + 本地模型** | 支付宝、微信、拼多多、抖音、美团、京东、通义千问、云闪付、抖省省及未注册银行 App | 无障碍服务（节点不足时临时截屏 OCR，不落盘、不上传；可选无感 AI 兜底） |
| **银行短信 / 剪贴板** | 解析入账/扣款短信中的金额、商户、尾号与时间，支持弹出式/实况通知核对 | 短信权限（默认关闭）或前台剪贴板自动识别（免短信权限，默认关闭） |
| **截图记账** | 系统截图后弹出「AI 识别」胶囊，离线 OCR + 本地解析 | Shizuku / Root 任选其一 |
| **小爱 / 小米钱包** | 接管三指上滑小爱记账与小米钱包自动记账入口 | 仅 HyperOS 4 + LSPosed，其他 ROM 不启用 |

> **微信 8.0.81+ 说明**：部分支付或账单页启用了节点保护，无障碍读不到文本时不会猜测入账，建议改用系统分享识账、截图识别或手动确认。

---

## 下载与安装

- **安装包下载**：[GitHub Releases](https://github.com/mikabuka114514/Booka/releases)
- **系统要求**：Android 8.0（API 26）及以上，**仅支持 `arm64-v8a`**（不包含 32 位与 x86 库）
- **版本策略**：单一 Release 安装包，离线模型与 OCR 原生库通过组件包按需下载，保持主包轻巧

首次启动可通过引导页选择预设分类、二级分类、月度预算与多账本；不开任何自动化或联网功能也能完整手工记账。

### 离线识别组件包

默认下载地址：`https://github.com/mikabuka114514/Booka/releases/download/packs-v1/`（支持断点续传，也可在「设置 → 记账助手设置 → 离线识别组件」手动导入 zip）。

| 组件包 | 用途 | 大小 |
|---|---|---:|
| `ocr-pack-v2.zip` | **PP-OCRv6 Small** 中文 ONNX 主引擎（含 ML Kit 低置信度兜底库） | 36.4 MB |
| `vector-pack-v1.zip` | `BAAI/bge-small-zh-v1.5`（int8）+ CPU ONNX Runtime，本地语义分类与向量学习 | 21.8 MB |
| `preset-head-pack-v1.zip` | 冷启动轻量 MLP 分类头（只读兜底，不覆盖本地已学向量与用户规则） | 428 KB |

> `ocr-pack-v2.zip`、`vector-pack-v1.zip` 的 SHA-256 校验值与旧版 `ocr-pack-v1.zip` 兼容说明见 [`dist/packs/README.md`](./dist/packs/README.md)（`preset-head-pack-v1.zip` 未存放在本地 `dist/packs/` 目录，以 Release 附件为准）。

---

## 数据、隐私与默认状态

- **数据归属**：个人账单、资产、预算、目标、模板、规则与 AA 账本均存放在本机私有 Room 数据库。
- **密钥与脱敏**：AI API Key 与 MCP 令牌由 Android Keystore（AES-256-GCM）加密保管；无障碍日志经 `LogRedactor` 脱敏（隐藏长单号/手机号/卡号）；AI 请求前经 `AiPrivacySanitizer` 清洗敏感字段。
- **备份与恢复**：支持本地 ZIP / CSV / Excel 导出导入，以及 **WebDAV 后台静默自动备份**（坚果云、TeraCloud 等）；导出的备份文件为明文，请妥善存放或自行加密。
- **应用防护**：支持生物识别应用锁（退后台立即重锁）与「演示数据」沙盒模式。

- **默认关闭**：多账本、AA 同步、自动记账、短信记账、剪贴板短信识别、无感 AI 兜底、截图记账、AI 记账、WebDAV、预算管理、周期记账与自动续费、生物识别锁、演示数据、本地 MCP 服务。
- **默认开启**：资产模块、振动反馈、日历热力背景、退款原单候选提示、按账本记忆付款人、自动记账准确度度量（仅本地）。

<details>
<summary><b>展开查看权限用途表</b></summary>

| 权限 / 能力 | 用途 | 默认状态 |
|---|---|---|
| 无障碍服务 | 读取页面文本；节点不足时做临时本地 OCR，不保存截图 | 关闭 |
| 悬浮窗 | 自动记账确认弹窗、截图识别胶囊 | 按需开启 |
| 通知 | 记账结果、超级岛、周期提醒、保活 | 按需开启 |
| 短信 | 银行账单短信识别（剪贴板模式免此权限） | 关闭 |
| 相机 / 相册 | 拍照备注、图片识账、扫描 AA 邀请二维码 | 使用时授权 |
| 麦克风 | AI 语音记账 | 使用时授权 |
| 已安装应用列表 | 仅本地展示应用清单 | 仅本地 |
| 网络 | WebDAV、AI、AA 同步、组件包下载 | 仅使用对应功能时 |
| 屏幕截图 | Shizuku / Root 截图记账 | 关闭 |

</details>

---

## 进阶与源码构建

<details>
<summary><b>本地 MCP 服务（供桌面 AI 客户端查账 / 记账）</b></summary>

内置默认关闭的本地 MCP（Model Context Protocol）服务，仅监听回环地址 `127.0.0.1:8765/mcp`（端口可在 `1024–65535` 调整），协议为 JSON-RPC 2.0 / Streamable HTTP（`2025-03-26`）。开启路径：**设置 → 本地 MCP 服务**。

- 每次请求需携带 `Authorization: Bearer <token>` 或 `X-MCP-Token`（首次开启自动生成 32 位十六进制随机令牌，Keystore 加密存储）。
- 手机与电脑通过 USB 连接时，先执行：`adb forward tcp:8765 tcp:8765`。
- **只读工具（13 个）**：`list_transactions`、`get_transaction`、`get_summary`、`list_categories`、`list_assets`、`list_ledgers`、`get_budget`、`list_goals`、`list_saving_plans`、`list_recurring_rules`、`list_reimbursements`、`get_asset_trend`、`get_category_stats`。
- **写入工具（3 个，可在设置中关闭）**：`add_transaction`、`update_transaction`、`delete_transaction`（同事务更新资产余额，仅限普通已生效收支，拒绝关联 AA 账本、存钱计划、大件、理财或分期的账单）。

```json
{
  "mcpServers": {
    "booka-ledger": {
      "type": "http",
      "url": "http://127.0.0.1:8765/mcp",
      "headers": {
        "Authorization": "Bearer 你的令牌"
      }
    }
  }
}
```

</details>

<details>
<summary><b>自建 AA 端到端加密同步服务端</b></summary>

服务端模板位于 [`aa-sync-worker/`](./aa-sync-worker)，基于 Cloudflare Workers + SQLite Durable Objects。房间密钥仅保存在客户端与邀请链接 `#k=` 片段中，服务端只存密文与同步元数据；支持轻量 PoW 防刷房，90 天无活动自动销毁。

```bash
cd aa-sync-worker
npm install
cp wrangler.toml.example wrangler.toml
npx wrangler secret put SERVER_SECRET          # 必填：服务端 HMAC 私钥
npx wrangler secret put CREATE_ROOM_PASSCODE   # 可选：建房口令
npm run deploy
```

域名绑定与限流建议见 [`aa-sync-worker/README.md`](./aa-sync-worker/README.md)。部署后在 App 的「多账本管理 → AA 同步服务器」填入域名与口令即可。

</details>

<details>
<summary><b>从源码构建与测试</b></summary>

**构建环境**：JDK `21` · Gradle `9.6.0`（Wrapper） · AGP `9.5.3` · Kotlin `2.5.0` · `compileSdk 37` · `targetSdk 36` · `minSdk 26`

```bash
git clone https://github.com/mikabuka114514/Booka.git
cd Booka

# Release 打包强制要求正式签名（缺失会直接失败，不会回退 debug 签名）
cp keystore.properties.template keystore.properties
# 编辑 keystore.properties 填入 storeFile / storePassword / keyAlias / keyPassword

./gradlew :app:assembleRelease    # 产物：app/build/outputs/apk/release/Booka-v<版本号>-release.apk
./gradlew :app:installDebug       # 安装 Debug 包到设备
./gradlew test                    # 运行 JVM 单元测试
./gradlew connectedAndroidTest    # 运行设备仪器测试
```

可选构建配置：
- 覆盖组件包地址：`./gradlew :app:assembleRelease -PfeaturePackBaseUrl=https://your-cdn.example.com/packs`
- 内置默认 AA 同步域名：在根目录创建 `aa_sync.local.properties` 并写入 `AA_SYNC_HOST=你的域名`
- `keystore.properties`、`*.jks` 与本地脚本请勿提交到版本库

</details>

<details>
<summary><b>项目结构与技术栈</b></summary>

```text
Booka/
├── app/
│   ├── src/main/java/com/example/budgetapp/
│   │   ├── a11y/            # 无障碍规则引擎与仓储
│   │   ├── aa/              # AA 分账、AES-256-GCM 加密与同步引擎
│   │   ├── ai/              # AI 记账、提示词与账单草稿
│   │   ├── assets/          # 资产每日快照与净资产口径
│   │   ├── automation/      # 自动记账调度、策略与分类编排
│   │   ├── batch/           # 批量编辑、安全删除与 5 分钟撤销
│   │   ├── budget/          # 预算计算与月度口径
│   │   ├── capture/         # 截图记账（MediaProjection / Shizuku / Root）
│   │   ├── coui/            # 保留的独立 COUI-Kit 主题预览页（全局双皮肤切换由 design/ 驱动）
│   │   ├── database/        # Room 实体、DAO 与迁移（schema v51）
│   │   ├── design/          # 跨引擎封装层（Miuix / COUI 双皮肤适配）
│   │   ├── entrytemplate/   # 记账模板
│   │   ├── events/          # 账本变更事件总线
│   │   ├── hyperai/         # HyperAI 桥接与 OCR 引擎
│   │   ├── importbatch/     # 导入批次与按批撤销
│   │   ├── investment/      # 理财买卖台账与移动加权成本
│   │   ├── keepalive/       # 后台保活与自愈检测
│   │   ├── mcp/             # 本地 MCP 服务
│   │   ├── metrics/         # 本地自动记账准确度度量
│   │   ├── miuix/           # Jetpack Compose 页面与主题（经 design/ 适配 Miuix / COUI 双皮肤）
│   │   ├── pack/            # 离线组件包下载与 SHA-256 校验
│   │   ├── recognition/     # 识别规则包与分类兜底
│   │   ├── refund/          # 退款候选匹配与原单抵扣
│   │   ├── reimbursement/   # 报销单与 FIFO 核销
│   │   ├── savingplan/      # 存钱计划规则与单事务存取
│   │   ├── service/         # 磁贴、短信、截图与保活服务
│   │   ├── transfer/        # 转账余额校验与同步规则
│   │   ├── ui/              # 保留的独立页面与辅助视图
│   │   ├── util/            # 导入导出与通用工具（含 autotrack/）
│   │   ├── validation/      # 未结项校验策略
│   │   ├── vector/          # 本地向量推理与增量学习
│   │   ├── viewmodel/       # MVVM ViewModel
│   │   ├── widget/          # 18 个桌面小组件
│   │   ├── xiaoai/          # 小爱 / 小米钱包桥接
│   │   └── xposed/          # LSPosed Hook（HyperOS 4，libxposed API 102）
│   └── schemas/             # 导出的 Room schema JSON（含 51.json）
├── aa-sync-worker/          # Cloudflare Workers E2EE 同步服务端
├── dist/packs/              # 离线模型与 OCR 组件包及校验说明
├── docs/                    # 需求、设计、分域工程细则（agents/）与 README 截图
├── tools/                   # 原生占位库与银行 PDF 语料测试工具
├── website/                 # 项目展示页（GitHub Pages）
├── AGENTS.md                # 工程红线速查与 docs/agents/ 索引（提交代码前必读）
└── gradle/libs.versions.toml
```

| 层次 | 选型 |
|---|---|
| 语言 / 构建 | Java 21 · Kotlin 2.5.0 · Gradle 9.6.0 · AGP 9.5.3 |
| UI | Jetpack Compose · Miuix `0.9.5-rc07` OS4 · COUI-Kit `17.0.3-alpha2` · ViewBinding |
| 数据与架构 | Room `2.6.1`（schema v51）· ViewModel + LiveData · WorkManager `2.9.0` |
| 离线推理 | ONNX Runtime `1.22.0`（PP-OCRv6 Small + `bge-small-zh-v1.5`）· ML Kit 中文 OCR `16.0.1` |
| 网络与导入 | OkHttp `4.12.0` · WebDAV · `jxl` `2.6.12` + 自研 `.xlsx` 解析 · pdfbox-android `2.0.27.0` · ZXing `3.5.3` |
| 图表与安全 | MPAndroidChart `v3.1.0` · lunar-java `1.3.15` · Biometric `1.1.0` · Android Keystore AES-256-GCM |
| 系统扩展 | Shizuku API `13.1.5` · libxposed API `102.0.0`（仅编译期） |

</details>

<details>
<summary><b>兼容性与已知限制</b></summary>

- **仅 `arm64-v8a`**：不提供 32 位与 x86 安装包，x86 模拟器无法安装。
- **Android 13 以下**：Miuix OS4 实时模糊与陀螺仪边缘高光降级为普通材质。
- **COUI 独立主题**：入口位于「设置 → 主题设置 → COUI 独立主题」，经 `design/` 实现全局双皮肤实时切换（配色、排版、弹窗、菜单与底栏均由 COUI-Kit 驱动，支持强调色预设与轮廓光效开关）；仅支持 Android 12（API 31）及以上：API 34+ 启用完整悬浮材质，API 33 启用模糊材质但悬浮控件降级，API 31–32 使用基础填色兼容模式。
- **微信节点保护**：8.0.81+ 部分页面不暴露无障碍文本，请改用分享 / 截图 / 手动确认。
- **小爱 Hook**：仅支持 HyperOS 4 + LSPosed，其他环境自动不生效。
- **离线组件包**：首次使用离线 OCR / 向量分类需下载组件包，直连受限时支持手动导入 zip。
- **AI 与 AA 同步**：AI 需自备接口与 Key；AA 同步无官方公共服务器，需自建 Worker，房间 90 天无活动自动销毁。
- **本地 MCP**：仅监听 `127.0.0.1`，桌面客户端需配合 `adb forward`；写入工具可在设置中关闭。
- **勿降级安装**：数据库开启降级重建，回退安装旧版本可能清空本地数据，升级或回退前请先备份。

</details>

---

## 文档与贡献

- 需求、规则规范与架构说明见 [`docs/`](./docs)。
- 参与代码修改前请先阅读 [`AGENTS.md`](./AGENTS.md) 及对应模块细则（[`docs/agents/`](./docs/agents)），提交前确保 `./gradlew test` 与 `./gradlew :app:assembleDebug` 通过。
- 欢迎通过 [Issues](https://github.com/mikabuka114514/Booka/issues) 反馈问题或建议。

## 致谢

- [cypressincloud/Tally](https://github.com/cypressincloud/Tally) — 上游基础项目
- [Miuix](https://github.com/compose-miuix-ui/miuix) · [COUI-Kit](https://github.com/ItosEO/COUI-Kit) · [Jetpack Compose](https://developer.android.com/jetpack) · [ONNX Runtime](https://github.com/microsoft/onnxruntime) · [BAAI/bge-small-zh-v1.5](https://huggingface.co/BAAI/bge-small-zh-v1.5)
- [OkHttp](https://square.github.io/okhttp/) · [ZXing](https://github.com/zxing/zxing) · [MPAndroidChart](https://github.com/PhilJay/MPAndroidChart) · [jxl](https://sourceforge.net/projects/jexcelapi/) · [pdfbox-android](https://github.com/TomRoush/PdfBox-Android) · [Shizuku API](https://github.com/RikkaApps/Shizuku-API) · [lunar-java](https://github.com/6tail/lunar-java)
- [Hyper-pick-up-code](https://github.com/badnng/Hyper-pick-up-code) — 截图与无障碍快捷触发实现参考（AGPL 3.0）

完整第三方开源许可可在 App 内「设置 → 关于 → 开源许可」查看。

## License

Booka is licensed under the Apache License, Version 2.0.

This project is based on and incorporates modified code from
[cypressincloud/Tally](https://github.com/cypressincloud/Tally),
which is also licensed under Apache-2.0.

Copyright notices and applicable attribution notices
from upstream projects are retained.

Third-party libraries and components remain subject
to their respective licenses.

See [LICENSE](./LICENSE) and [NOTICE](./NOTICE).
