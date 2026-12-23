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

- detects direction locally, then resolves transaction status with `TransactionStatusResolver`; pending, processing, failed, cancelled and refund-pending notifications are rejected, while `UNKNOWN` is not upgraded to success;
- resolves `actualPaid` / `actualReceived` with `TransactionAmountResolver` and rejects conflicts or missing settlement amounts; when status is `UNKNOWN` but the settlement role and direction are explicit, the candidate reaches the confirmation UI with a manual status-review warning;
- extracts merchant/store, acquirer and payment instrument separately with shared `LabelValueExtractor`, `MerchantRules` and `MerchantNameFilter` helpers;
- preserves issuing bank as `sourceInstitutionName` and transaction time precision from `TimeRules`;
- constructs a compatibility `ParsedBill` and routes it through the common engine with `realtime=true`.

The earlier regex-only amount description is stale. Notification ingestion now uses the shared semantic resolvers, but its transport is still `ParsedBill` and its exact 60-second notification-signature dedup map remains a source-specific first layer. Cross-source fingerprint correlation and queue-time recheck exist in source; end-to-end behavior still requires real notification/accessibility/SMS replay.

### Bank SMS

`SmsBillReceiver` correctly uses `req.realtime = true`. `SmsBillParser` delegates template extraction to `SmsRuleEngine`, which is stronger than a generic number regex.

The current `SmsBillParser.toParsedBill()` preserves the matched bank as `sourceInstitutionName`. When the rule's merchant is the issuing bank or a channel name, it clears that value; the same bank name is also removed from the payment-account field. Missing merchant remains unresolved rather than being replaced by the sender institution.

The supplied log contains no notification-listener or bank-SMS processing records. Source-level routing and field isolation were checked, but live notification/SMS behavior still needs device replay.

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

The V2.0 workflow was changed per the user's explicit instruction to manual-only (`workflow_dispatch`); its `push` and `pull_request` triggers were removed so code commits do not start the unit-test job. The user also explicitly instructed not to run `unit-tests` or Gradle builds. No test run or build has been started for the latest commits. The source-level changes and static checks must not be reported as compiled/tested or passing. The workflow remains on the feature branch; `dev/main` is untouched.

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


## I. Additional accessibility-rule path findings and current fixes

The user-rule path was re-inspected in `SelectToSpeakService.tryCustomA11yRules`, `A11yRuleEngine` and `AutoAccountingEngine`:

1. Execution order is now legacy high-confidence handlers → dedicated `ParserRegistry` handlers → generic `tryUnifiedPipeline()` / `ChannelRouter` → user-defined rule fallback → built-in rule fallback.
2. A user-rule fallback no longer constructs a final `AutoTrackConfirmItem` and opens the popup directly. It creates a `ParsedBill` compatibility candidate and submits it to `AutoAccountingEngine.processAsync()` with `realtime=true`.
3. User-rule category, direction and matched asset are request hints. They do not replace source text, transaction status or settlement amount evidence. The shared engine builds a normalized projection, checks status/amount conflicts, validates category membership, fingerprints the candidate and returns the common confirmation item.
4. Unknown transaction direction is rejected instead of defaulting to expense. Non-terminal status is rejected. A candidate with no unambiguous settled amount falls through to later parsing. A selector amount that differs from the engine's final amount is explicitly marked for manual review.
5. An empty remark remains empty; the app name is not fabricated as merchant or purchase description. Merchant identity is extracted from the snapshot with the shared label/merchant filters.
6. `A11yRuleEngine.captureSnapshot` stores at most 180 text-bearing nodes and 32 levels. `A11yNodeSnapshot.truncated` is explicit, and `matchAndExtract()` rejects truncated snapshots before evaluating rules. This is already implemented; large-page fixtures/device replay remain outstanding.
7. `A11yRule` retains `triggerMode` only for v1 JSON compatibility. The editor exposes only “跟随全局” and “强制弹窗确认”; `TRIGGER_FORCE_SILENT` is deprecated and imported legacy value `2` is normalized to forced popup. The live path always routes to `realtime=true`. Keep the mapping until stored/exported user rule sets can be migrated safely.

The custom-rule fallback now shares the common engine, but channel parsers still emit `ParsedBill` and classification/persistence still consume `TransactionDraft`; this is not yet a canonical-only parser/persistence migration.

## J. Additional channel-specific code risks

- The legacy WeChat success parser takes the first non-empty text node after “支付成功” that is not a currency-formatted amount. This is not a semantic merchant field selection and can consume unrelated page text.
- The legacy Pinduoduo payment-page handler now treats password/confirm/`立即支付`/`待付款` pages as pre-payment evidence and returns without creating a transaction candidate unless a terminal success state is present. The global sensitive-page guard still blocks recognized password/security controls. A real-device replay is still required for OEM text variants and page transitions.
- `A11yRuleEngine.MODE_REGEX` still produces the first selector candidate from its captured text. The user-rule fallback now sends the full snapshot text and candidate to `TransactionAmountResolver` / the normalized engine; conflicts are rejected or explicitly marked for review. The selector itself is not yet a semantic amount-role parser, so app-specific selectors still need replay fixtures.
- The generic `ParsedBill` model currently keeps a single `double amount`, a single `merchant`, a `remark`, and a raw `account`; amount breakdown and merchant sub-roles are not first-class normalized fields. V2.0 should add a normalized envelope/semantic submodels before removing old compatibility fields.

These findings are recorded for implementation prioritization; runtime source remains unchanged in this audit commit.


## K. Subsequent V2.0 branch work (2026-12-23)

The following items were added after the original Phase-1 audit:

- Live confirmation prompts use a bounded FIFO queue (100 entries). Accessibility, payment notification, SMS, screenshot and XiaoAi callers route into the shared `openConfirmPopup()` without their own `confirm-active` drop guards.
- Queued entries retain original enqueue timestamps and are rechecked against persistent transaction fingerprints immediately before display, allowing a preceding confirmed save to suppress a later cross-source duplicate.
- An Android Keystore AES-GCM recovery snapshot stores whitelisted active-draft and pending-item fields. It excludes raw source text, OCR text, photo URIs and screenshot paths; active draft TTL is 48 hours and pending item TTL is 24 hours.
- Recovery runs on accessibility-service connection and `MainActivity.onPostResume()`, so drafts can be restored even while the accessibility service is disabled. Service unbind/reconnect no longer clears an active confirmation draft.
- Save APIs distinguish success/failure callbacks. Transfer account reads, two-sided balance updates and transaction insertion are within one Room transaction. A post-commit callback writes the transaction fingerprint before the UI success callback.
- Save-in-progress locks prevent repeat save, cancel or minimize while the database operation is pending.
- XiaoAi broadcasts use the dedicated `SOURCE_XIAOAI` kind, and the normalized adapter maps this to `SourceKind.XIAOAI` rather than generic accessibility.

These are source changes only. No unit tests or Gradle build were run per user instruction. The durable fingerprint is now recorded inside the same Room transaction as ordinary transaction/asset updates, transfer/both account updates, and AA split-expense writes. Explicit non-realtime auto-post passes the same fingerprint into the atomic save API. SharedPreferences remains a compatibility mirror/reservation layer; a crash before the mirror write no longer loses the Room key. Room schema version 45 and migration 44→45 are present in source, but the generated `45.json` schema export remains pending because no Gradle build was run. Compile status and migration execution are not verified.


### Notification allowlist follow-up

The listener allowlist was expanded to every package in `RecognitionRulePack` with explicit default income/expense triggers, plus the full `BankAppCatalog`. `ChannelRegistry`-only packages without corresponding notification trigger dictionaries remain excluded until source-specific notification text fixtures are defined. This is a deliberate false-positive control, not a claim that their page parsers are unsupported.


### Normalized model and database idempotency update

The common engine now prefers normalized direction, merchant counterparty identity, acquirer/instrument/source institution, transaction time precision and settlement amount when building the confirmation and fingerprint. `ParsedBill` and `TransactionDraft` remain compatibility adapters; canonical-only parser/persistence migration is not complete.

Room-backed idempotency keys are stored as SHA-256 exact/short keys in `auto_track_fingerprints`. Normal transaction, transfer and AA quick-entry database mutations write the keys in the same Room transaction. Queue dispatch and the engine perform durable-key lookups off the main thread. The Room 45 schema export and migration integration validation remain pending until builds/tests are authorized. Final save performs a second Room lookup inside the transaction before any financial mutation; a concurrent duplicate gets a distinct duplicate callback instead of a failed-save message. The UI rebuilds the key from final edited amount/type/account/time precision/currency and retains the order ID through encrypted recovery. Short-key entries include a hashed order/counterparty identity suffix so distinct same-amount merchants do not overwrite each other. Room order/counterparty metadata columns store only SHA-256 digests rather than raw values; the underlying Room database itself is not encrypted by this change.
