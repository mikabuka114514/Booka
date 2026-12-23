# AutoTrack V2.0 — Phase 1 Source, Rule-Set and Log Audit

## Baseline identifiers

- Repository: `mikabuka114514/Booka`
- Working branch: `feature/autotrack-v2.0`
- Base branch: `dev/main`
- Base commit: `1182f989ff102468ebca311c87aae01366fc27f4`
- Source baseline: app 4.3.1 / versionCode 125
- User-provided runtime log: app 4.2.3 / versionCode 123, exported 2026-12-22 21:04
- Rule-set schema: `budgetapp_a11y_ruleset_v1`, 21 rules per supplied JSON

The runtime log predates the current repository source baseline. Do not assume a problem observed on 4.2.3 is still present unchanged in 4.3.1.

## A. Real-time confirmation path audit

### Confirmed capture entry points

| Entry point | Source | Realtime flag | Result handling |
|---|---|---:|---|
| Unified accessibility parser | `SelectToSpeakService.deliverUnifiedBill` | true | Calls `AutoAccountingEngine.processAsync`; opens confirmation UI only when `confirmItem` is returned. |
| Legacy accessibility parser adapters | `SelectToSpeakService.showConfirmWindow` / `postConfirmWindow` | true | Legacy parsers snapshot the page and then submit it to the same engine; they do not directly write the transaction in these methods. |
| Payment notifications | `PaymentNotificationListenerService` | true | Calls the engine asynchronously and opens the popup for a returned confirmation item. |
| Bank SMS | `SmsBillReceiver` | true | Calls the engine asynchronously with `SOURCE_SMS`; opens the popup for a returned confirmation item. |
| XiaoAi / Wallet broadcasts | `XiaoAiBillReceiver.submitViaAutoEngine` | true | Calls the shared engine and opens the popup for a returned confirmation item. Includes the screenshot fallback path. |

### Shared engine safeguards observed

- `AutoAccountingEngine.Request.realtime` defaults to `true`.
- `AutoAccountingEngine.processOne` checks the realtime flag before reaching the persistence branch. A real-time result is returned as `CONFIRM_POPUP` with an in-memory `confirmItem`, even if a policy result would otherwise be `AUTO_POST`.
- The realtime branch releases the pending fingerprint reservation and returns before `persistTransactionSync`.
- `AutoAccountingPolicy.evaluate` ends eligible candidates in the pending/confirmation path; its comment explicitly states that confidence does not remove the confirmation requirement.
- The separately inspected notification, SMS, XiaoAi and accessibility callers explicitly set `req.realtime = true`.

### Scope boundary

This confirms the main live-capture entry points found in the source. Explicit imports and non-real-time draft workflows are separate product flows and retain their own persistence behavior. The rule for V2.0 is: any source that represents a live device/payment event must remain realtime by construction; no channel parser may write directly to the ledger.

## B. Notification and SMS parsing gaps

### Payment notifications

`PaymentNotificationListenerService` currently:

- decides direction from trigger words;
- extracts a numeric amount with local regex helpers;
- infers the merchant from notification title/body;
- constructs a `ParsedBill` and routes it through the shared engine.

This is not yet semantically equivalent to the shared page parser. It must distinguish the explicitly paid amount from original price, discounts, rewards, and unrelated numbers. Merchant extraction must not accept the payment app, payment provider, or acquiring institution as the merchant simply because it appears in the notification.

The listener has its own 60-second exact notification-signature dedup map. Cross-source correlation with accessibility/SMS/XiaoAi is still a separate requirement.

### Bank SMS

`SmsBillReceiver` correctly uses `req.realtime = true`. `SmsBillParser` delegates template extraction to `SmsRuleEngine`, which is stronger than a generic number regex.

One issue remains: when the SMS rule does not extract a counterparty, `SmsBillParser` may fall back to the bank name. That is a source/institution label, not necessarily the transaction merchant. V2.0 should preserve it as the bank/source field and leave merchant blank or unresolved rather than silently treating the bank as the merchant.

The supplied log contains no notification-listener or bank-SMS processing records. Source-level routing was checked, but live notification/SMS behavior still needs device replay.

## C. Sensitive-page guard and the 4.2.3 log

The user log has 344,887 lines and is from app 4.2.3 / versionCode 123.

Observed log facts:

- 29 lines contain the text `弹窗确认`; this is a log-line count, not a count of unique transactions.
- 11 lines contain the explicit `CONFIRM_POPUP` action.
- No `AUTO_POSTED` or `自动入账` record was found in this export.
- No notification-listener or SMS billing record was found in this export.
- 203 log records contain the old sensitive-scan limit message `800节点/32层`.
- One explicit sensitive-page hit in the scanned log is `指纹支付`, which should remain blocked.

The current repository source has already raised the node-tree scan budget in `SensitivePageGuard` to 2500 nodes / 64 levels, while retaining fail-closed behavior when the full tree cannot be inspected. The old log's 800/32 failures therefore must not be described as the current 4.3.1 threshold. Do not disable this guard: payment-password, secure-keyboard, biometric and verification screens must never be parsed as completed transactions.

The new regression suite should retain both positive and negative cases: a large ordinary checkout tree must not be rejected merely because it exceeds the former 800/32 budget; a real fingerprint/payment-password screen must still be rejected.

## D. Discount / amount regression evidence from the supplied log

The Pinduoduo checkout tree contains a concrete case:

- payable label: `应付 1.13元`;
- separate discount text: `已优惠4.88元`;
- another discount phrase: `首件立减3元`;
- after payment, Alipay reports `支付成功 ￥1.13`;
- the shared engine emits a confirmation candidate for 1.13 yuan.

The later Pinduoduo order page also contains `本单已省1.88元，拼多多累计为你省1417.42元`; the log shows that page being ignored by a blocking rule rather than converted into a payment amount.

Required regression assertions:

1. `actualPaidAmount = 1.13`.
2. `已优惠4.88元`, `首件立减3元`, `本单已省1.88元`, and `累计为你省1417.42元` are not candidate paid amounts.
3. Do not add the displayed discounts together unless the UI explicitly proves their relationship and whether one is already included in the other.
4. The final result still requires a confirmation popup.
5. Repeated tree refreshes and the later savings page must not produce a second ledger transaction.

This case should be added as a permanent replay fixture before changing the Pinduoduo parser.

## E. Merchant-field semantics from the supplied log

The WeChat detail page contains separate values:

- `商户简称：淘宝平台商户`
- `收单机构：财付通支付科技有限公司`
- `支付方式：建设银行储蓄卡(4085)`

These are three different concepts. The merchant must not be overwritten by the acquiring institution or payment instrument.

The Alipay success page for the Pinduoduo checkout displays `拼多多平台商户`. This is a platform-level counterparty, not necessarily the underlying shop/store. V2.0 should preserve the source label and the raw transaction title independently, not invent a more specific store name.

## F. Supplied JSON rule-set comparison

All four supplied JSON files parse as schema v1 and contain 21 rules. Their differences are material:

| File | Rules | enabled=true | enabled=false | Finding |
|---|---:|---:|---:|---|
| `buka_a11y_ruleset_precision_popup.json` | 21 | 21 | 0 | Three rules whose names say “默认关闭” are actually enabled. |
| `buka_a11y_ruleset_precision_popup_fixed.json` | 21 | 21 | 0 | The three labels had the “默认关闭” suffix removed, but their enabled flags remain true. This changes the label, not the runtime state. |
| `buka_a11y_ruleset_all_enabled.json` | 21 | 21 | 0 | All 21 are enabled, including payment-confirmation/pending-payment rules. |
| `buka_a11y_ruleset_optimized.json` | 21 | 18 | 3 | Correctly disables the three flagged pre-payment/pending rules, but is not identical to the more precise selectors in the “fixed” file. |

The three shared dangerous flags are:

- `builtin_wechat_payment_confirm`
- `builtin_wechat_transfer_pending`
- `builtin_qwen_payment_confirm`

The current application built-in set has 32 rules across 20 app packages. It deliberately disables five pre-payment / unresolved / input-page rules:

- `builtin_wechat_payment_confirm`
- `builtin_wechat_transfer_pending`
- `builtin_wechat_qr_transfer`
- `builtin_wechat_merchant_transfer`
- `builtin_qwen_payment_confirm`

The supplied 21-rule sets omit 11 current built-in rules: Taobao, Eleme, Didi, 12306 and seven bank-app success-page rules. They also omit the two additional disabled WeChat input-page rules above.

### Import behavior is important

Current `A11yRuleRepository.importRuleSetJson` has two modes:

- `merge = false`: replace the stored rule list with the 21 imported entries. This drops the other 11 built-in rules (and any other non-included custom rules).
- `merge = true`: start from existing rules and replace matching IDs with imported values; unmatched built-ins remain. But any imported `enabled=true` value still overrides the current safe `enabled=false` flag for that matching ID.

Therefore, a safe migration cannot rely on the rule name. It must validate the structured `enabled` field and known page semantics. The V2.0 importer should warn before destructive replacement and keep pre-payment, pending-payment, password/verification, and input-only pages disabled by default.

### Suggested V2.0 migration direction

- Keep v1 JSON backward compatibility.
- Use a merge-first migration rather than replacing the complete built-in rule set.
- Normalize the five known unsafe pre-payment/input/pending rule IDs to disabled by default unless a deliberate opt-in flow with explicit safeguards is implemented.
- Preserve refined merchant anchors and stricter success-state/paid-amount selectors from the precision variant where they are semantically safe.
- Never use the human-readable rule name as the source of truth for enabled state.

No supplied JSON file has been imported into the repository or into the user's device as part of this audit.

## G. Test workflow and baseline status

A branch-only workflow was added at `.github/workflows/autotrack-v2-tests.yml`:

- `workflow_dispatch` trigger (manual dispatch is only available when the workflow file is present on the repository default branch);
- push trigger for `feature/autotrack-v2.0`;
- pull-request trigger targeting `dev/main`;
- JDK 21 and Android SDK platform 37;
- runs `./gradlew :app:testDebugUnitTest --no-daemon --stacktrace`;
- uploads unit-test reports;
- does not require release signing secrets and does not publish a release or APK.

The existing `android-ci.yml` is a manual release workflow: it asks for a release tag, requires signing secrets, builds a signed Release APK and publishes a GitHub Release. It is deliberately not used for baseline-only tests.

The new workflow is active, but no Actions run is currently recorded for the V2.0 branch. The workflow file currently exists only on `feature/autotrack-v2.0`; GitHub requires it to exist on the default branch before the manual Run workflow button/API dispatch is available. We are deliberately not adding it to `dev/main` without the user's explicit authorization. The configured `pull_request` trigger targeting `dev/main` can run when a PR is opened; no PR has been created. Therefore the Gradle baseline tests have **not** yet been executed and must not be reported as passing.

## H. Phase-1 completion checklist

- [x] Confirm working branch and base commit.
- [x] Inventory core accessibility, notification, SMS and XiaoAi live entry points.
- [x] Verify the realtime flag and confirmation-item route for those callers.
- [x] Compare all four user-supplied JSON files.
- [x] Compare the supplied rules against the current 32-rule built-in set.
- [x] Extract discount, merchant and sensitive-page regression evidence from the supplied log.
- [x] Add a test-only GitHub Actions workflow.
- [ ] Manually dispatch the test workflow and capture the baseline test result.
- [ ] Complete a device replay for notification and SMS, since the supplied log has no such records.
- [ ] Complete per-app replay coverage for every registered channel before release.

## Safety boundary

No runtime application source, imported user rule collection, release version, signing material, or default branch was changed in this phase. The work on this branch is audit documentation plus a test-only workflow. Do not merge or install it as a V2.0 release until the tests and device replay are complete.


## I. Additional accessibility-rule path findings

The user-rule path was inspected in `SelectToSpeakService.tryCustomA11yRules` and `A11yRuleEngine`:

1. User-defined rules are evaluated before the channel Parser registry. On the first match, the service constructs an `AutoTrackConfirmItem`, opens the popup directly, and returns from the scan. A later WeChat/Alipay/PDD parser cannot improve or reconcile that result.
2. If a matched rule has no remark selector value, the current code assigns `appName` to `item.note`. This can turn a payment provider/app label such as “微信” into the transaction description instead of resolving a merchant from the page.
3. This path does not submit its candidate through `AutoAccountingEngine`; it therefore skips the shared amount reconciliation, unified merchant normalization, common decision diagnostics and cross-source fingerprint checks. It still opens a confirmation popup, so this is not evidence of a silent ledger write; it is a recognition/consistency gap.
4. The rule model serializes `triggerMode` and defines `TRIGGER_FORCE_SILENT = 2`. The inspected `tryCustomA11yRules` implementation does not branch on this field and unconditionally opens a confirmation popup. V2.0 should remove or hard-deprecate the silent trigger option for live rules so a later implementation cannot accidentally interpret it as permission to bypass confirmation.
5. `A11yRuleEngine.captureSnapshot` stores at most 180 text-bearing nodes and traverses at most 32 levels, while the global sensitive-page guard allows up to 2500 nodes / 64 levels. A rule snapshot can therefore be truncated even when the page passed the global safety scan. The snapshot model should carry an explicit truncation flag; a field not found in a truncated snapshot must be treated as unknown, not absent.

Required V2.0 behavior: a user rule is a source of evidence/hints, not a terminal parser that blocks channel-specific parsers. Missing/weak merchant or ambiguous amount must fall through to a channel parser or the shared normalizer. Every live candidate must then go through the same realtime engine and confirmation UI.

## J. Additional channel-specific code risks

- The legacy WeChat success parser takes the first non-empty text node after “支付成功” that is not a currency-formatted amount. This is not a semantic merchant field selection and can consume unrelated page text.
- The legacy Pinduoduo password-page handler sets a page flag from password-related UI text, reads the first currency/decimal-looking amount, and submits a confirmation candidate without requiring a terminal success state in that handler. The global sensitive-page guard blocks recognized password/security controls first, but plain-text variants and page transitions still require explicit status checks. V2.0 must never treat a pay/confirm/password page as a completed transaction; only a verified terminal success event may produce a paid transaction candidate.
- `A11yRuleEngine.MODE_REGEX` extracts the first regex capture from the complete text. It does not apply the shared `AmountRules` discount-context ranking. A custom selector that matches a currency symbol can therefore pick a coupon/original-price candidate if it appears first in node order.
- The generic `ParsedBill` model currently keeps a single `double amount`, a single `merchant`, a `remark`, and a raw `account`; amount breakdown and merchant sub-roles are not first-class normalized fields. V2.0 should add a normalized envelope/semantic submodels before removing old compatibility fields.

These findings are recorded for implementation prioritization; runtime source remains unchanged in this audit commit.
