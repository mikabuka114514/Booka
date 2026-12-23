# AutoTrack V2.0 — Call-Site and Rule-Set Audit

Baseline: `dev/main` at `1182f989ff102468ebca311c87aae01366fc27f4`
Audit branch: `feature/autotrack-v2.0`

## 1. Realtime entry-point trace

The following capture paths were source-inspected. These are source-level findings; on-device runtime behavior has not yet been exercised.

| Entry point | Source | Engine request / route | Realtime confirmation |
|---|---|---|---|
| Accessibility unified parser | `SelectToSpeakService.deliverUnifiedBill()` | `AutoAccountingEngine.processAsync()` | Explicitly sets `req.realtime = true`; opens confirm popup on `confirmItem`. |
| Legacy accessibility channel parsers | `SelectToSpeakService.postConfirmWindow() → captureConfirmWindowSnapshot() → showConfirmWindow()` | `AutoAccountingEngine.processAsync()` | Explicitly sets `req.realtime = true`; legacy parsers are routed through the engine. |
| User-defined accessibility rules | `A11yRuleEngine` candidate → `ParsedBill` compatibility adapter → `AutoAccountingEngine.processAsync()` | Explicit `realtime=true`; category/type/account remain user hints, amount/status/fingerprint are rechecked by the shared engine | Runs after dedicated and generic channel parsing. Unknown direction, blocking status, ambiguous amount or duplicate candidates do not bypass the common gate. |
| Payment notifications | `PaymentNotificationListenerService` | Uses shared status/amount/merchant/time resolvers, builds a `ParsedBill`, then calls `processAsync()` | Explicitly sets `req.realtime = true`; blocking non-terminal states are rejected, while UNKNOWN with explicit settlement evidence reaches the queue with a manual status-review warning. |
| Bank SMS | `SmsBillReceiver` | `SmsBillParser → AutoAccountingEngine.processAsync()` | Explicitly sets `req.realtime = true`; callback opens popup. |
| XiaoAi / wallet broadcasts and screenshot fallback | `XiaoAiBillReceiver.submitViaAutoEngine()` | Calls synchronous `AutoAccountingEngine.process()` | Explicitly sets `req.realtime = true`; popup is opened when a confirm item is returned. |
| Quick screenshot capture | `ScreenCaptureService.handleCaptured()` | `AutoAccountingEngine.processAsync()` | Explicitly sets `req.realtime = true`; callback opens popup. |
| Statement-file batch import | `AutoAccountingBatchProcessor` | Calls `AutoAccountingEngine.prepare()`, not the realtime `process()` persistence path | Sets `req.realtime = false`; this is a separate import workflow. Its UI-level preview/approval boundary should be checked before changing import behavior. |

## 2. Confirmation gate findings

### Confirmed in inspected source

- `AutoAccountingEngine.Request.realtime` defaults to `true`.
- All inspected realtime capture call sites explicitly set it to `true`.
- `AutoAccountingPolicy.evaluate()` currently returns `PENDING` for eligible candidates after validation and confidence checks; it does not return `AUTO_POST` for the inspected live path.
- In `AutoAccountingEngine`, even if policy were to return `AUTO_POST`, a realtime request is converted into `CONFIRM_POPUP` and returned before `persistTransactionSync()`.
- Legacy accessibility channel handlers are funneled through `postConfirmWindow()` and then the realtime engine.
- User-defined accessibility rules previously bypassed the engine. On the current V2.0 branch they now run only after dedicated and generic channel parsers, convert the candidate to a `ParsedBill` compatibility object, and submit it to `AutoAccountingEngine.processAsync()` with `realtime=true`. Rule category/type/account values are hints only; shared amount/status/category/fingerprint validation remains authoritative.
- The only inspected `realtime=false` request is in statement batch preparation, which calls `prepare()` and later uses the explicit batch-import path.

### Residual risk / audit boundary

The engine still contains a non-realtime auto-persistence branch. It calls `persistTransactionSync()` when its policy allows posting and `req.realtime` is false. The reviewed import processor uses `prepare()`, but every future caller must preserve the default `realtime=true` unless it is an explicit, separately approved import/conversation workflow. A repository-wide static scan and tests are still required before claiming that no live caller can set this flag incorrectly.

## 3. User-rule execution order and current migration status

The current `SelectToSpeakService` order is:

1. Legacy high-confidence handlers retained for existing page-specific flows.
2. Dedicated `ParserRegistry` channel handlers.
3. Generic `tryUnifiedPipeline()` / `ChannelRouter` parsing.
4. User-defined accessibility rules as a fallback.
5. Built-in accessibility rules as the final fallback.
6. Generic scan/analysis.

A user rule can no longer pre-empt a dedicated or generic channel parser. When a rule is the first viable fallback, its selector values are treated as evidence/hints rather than a terminal transaction result:

- `A11yRuleEngine` refuses matching when its node snapshot is truncated.
- Non-terminal status and unresolved transaction direction are rejected before dispatch.
- `TransactionAmountResolver` validates actual paid/received amount; ambiguous or missing settlement amounts fall through.
- The rule result is converted to a `ParsedBill` compatibility object and submitted with `realtime=true` to `AutoAccountingEngine.processAsync()`.
- Fixed category, transaction direction and matched asset are request hints. The engine still builds a normalized projection, validates the category tree, applies the realtime gate, performs fingerprint deduplication and returns the shared confirmation item.
- The selector amount is compared with the engine's final amount; a difference is explicitly marked for manual review.
- An empty remark remains empty; the app name is not fabricated as merchant or purchase description.

`A11yRule` still serializes `triggerMode` for v1 JSON compatibility. The editor UI exposes only “跟随全局” and “强制弹窗确认”; the legacy `TRIGGER_FORCE_SILENT` constant is annotated deprecated, and `normalizeRealtimeTriggerMode(2)` migrates the old silent value to forced popup on import. The live path always uses `realtime=true` regardless of the serialized mode. Keep the compatibility mapping until old user rule exports can safely be migrated.

The unified core is now shared by user-rule fallback results, but channel parsers still emit `ParsedBill` and classification/persistence still consume `TransactionDraft`; this is not yet a fully canonical-only persistence migration.

## 4. Supplied JSON rule-set comparison

The four prior user-supplied rule sets were read and compared by rule ID:

| File | Rules | Enabled |
|---|---:|---:|
| `buka_a11y_ruleset_optimized.json` | 21 | 18 |
| `buka_a11y_ruleset_all_enabled.json` | 21 | 21 |
| `buka_a11y_ruleset_precision_popup.json` | 21 | 21 |
| `buka_a11y_ruleset_precision_popup_fixed.json` | 21 | 21 |

### High-risk differences

Three rules are disabled in the repository defaults and in the optimized set:

- `builtin_wechat_payment_confirm`: matches the page containing `立即支付`, which is a pre-payment confirmation page.
- `builtin_wechat_transfer_pending`: matches `待确认收款`, which is not proof that the recipient has received the transfer.
- `builtin_qwen_payment_confirm`: matches `确认付款`, which is also a pre-payment confirmation state.

The supplied `all_enabled`, `precision_popup`, and `precision_popup_fixed` sets enable all three. Some versions add negative status guards, but they still deliberately match pending/pre-payment pages. A confirmation popup reduces silent-booking risk, but a user can still confirm an event that has not completed. These should remain disabled by default unless product requirements explicitly support pre-payment reminders as a separate non-transaction draft type.

### Functional differences worth preserving selectively

- The precision set improves Pinduoduo order-detail extraction by anchoring the regex to `实付` and excluding several non-final order states.
- The precision set changes the WeChat bill-detail merchant selector from a generic product field to the explicit `商户简称` field.
- The precision set adds success-state and non-pending conditions to Alipay/Pinduoduo order-detail matching.
- The precision set also tightens some match conditions (for example adding `付款方式` or `交易成功`), which can reduce false positives but may miss legitimate layouts if the label is absent or the page text differs.

### Important import behavior

`A11yRuleRepository.importRuleSetJson()` merges by rule ID; an imported rule with an existing ID replaces the stored rule with that ID. Therefore, importing one of these sets in merge mode can re-enable repository built-ins that are disabled by default. The visible rule name is not the switch: runtime matching filters on the actual `enabled` boolean.

`precision_popup_fixed.json` differs from `precision_popup.json` only in the display names of the three confirmation/pending rules. It does not change their `enabled=true` values or the matching behavior.

## 5. Existing code guidance versus current behavior

`AGENTS.md` contains older descriptions that say high-confidence accessibility matches may silently post. The inspected current `AutoAccountingPolicy` and realtime engine path instead require a confirmation popup for eligible realtime captures. The documentation needs to be aligned with current behavior, but only after all callers and tests are complete.

The same project guidance says default triggers should use strong completed-payment phrases and should not use neutral buttons/fields such as `确认付款`. This supports keeping pre-payment rules disabled.

## 6. CI and test baseline

- The repository has 95 unit-test source/resource entries under `app/src/test`; this is a file/resource count, not an executed test count.
- `.github/workflows/android-ci.yml` is a manually dispatched signed-release workflow. It requires signing secrets and publishes a GitHub Release; it must not be used merely to run baseline unit tests.
- `.github/workflows/autotrack-v2-tests.yml` is now manual-only (`workflow_dispatch`). Push and pull-request triggers were removed on explicit user instruction so code commits do not start `unit-tests`.
- The user explicitly instructed not to run `unit-tests`, Gradle tests or Gradle builds. Consequently the current branch's compile/test status is unverified. Do not report these source changes as compiled or passing.
- Build configuration uses JDK 21, Android Gradle Plugin 9.1.1 and compileSdk 37; exact Gradle wrapper configuration remains in the repository.

## 7. Phase-1 decisions

1. Do not import the supplied JSON sets wholesale.
2. Keep pre-payment and pending-transfer rules disabled as transaction detectors.
3. Preserve the improved semantic selectors (paid amount, merchant short name, completed status) as candidates for curated rule updates.
4. Route user-defined rule output through the same normalized draft / merchant / amount / status validation path as channel parsers, while retaining user priority only for explicitly user-owned fields. **Implemented on the V2.0 branch; device replay remains pending.**
5. Keep every realtime source confirmation-only; test the flag at the engine boundary, not only at individual callers.
6. Add regression cases for high-confidence confirmation, unpaid/pending states, discount-vs-paid amount, missing merchant, and rule-import merge behavior.

## 8. Phase-1 checklist

- [x] Repository baseline and isolated branch.
- [x] Main capture/parser/decision/confirmation entry points located.
- [x] Realtime caller paths inspected: accessibility, notifications, SMS, XiaoAi, screenshot.
- [x] Statement import separated from realtime capture.
- [x] Four supplied JSON rule sets compared by ID and fields.
- [x] Import merge semantics and built-in disabled defaults inspected.
- [x] Safe test workflow definition prepared.
- [ ] Run baseline unit tests and capture the actual CI result.
- [ ] Finish the full channel registry coverage table with each parser and its test fixture.
- [ ] Compare replay fixtures against each channel's expected merchant, amount, and state.


## 9. V2.0 implementation update after the original audit

Source changes added after this audit include:

- A bounded FIFO confirmation queue shared by live accessibility, notification, SMS, screenshot and XiaoAi entries. The queue preserves enqueue order, checks cross-source fingerprints before presenting queued items and surfaces overflow instead of replacing an existing draft.
- Android Keystore AES-GCM recovery for a whitelisted active draft and pending entries. Raw notification/OCR/page text and photo/screenshot URIs are not stored in the recovery snapshot. Recovery is attempted from both AccessibilityService connection and MainActivity resume.
- Database save APIs report failure back to the confirmation UI. Ordinary transactions/account changes, transfer rows/both account changes and AA split-expense rows now store their exact/short fingerprint keys inside the same Room transaction. The UI passes the fingerprint to the atomic save API; SharedPreferences remains a compatibility mirror/reservation layer rather than the durable source of truth.
- Save/cancel/minimize are serialized while a database write is in progress.
- User-defined accessibility rules have moved to the common engine fallback and no longer run ahead of the generic channel router.
- Room schema version 45 and migration `MIGRATION_44_45` are present in source. Generated schema `45.json` and migration/rollback integration checks remain pending because no Gradle build or tests were run.
- The confirmation UI rebuilds the fingerprint from final user-edited fields and performs a pre-save compatibility-store check. The authoritative duplicate check is repeated inside the Room transaction for normal transactions, transfers and AA split expenses; duplicate commits have a dedicated UI outcome and roll back before financial mutations.

These are implementation-level changes only. Test/build execution and per-device replay remain intentionally outstanding under the user's current instruction.

## 10. Unknown transaction status review

Realtime candidates whose normalized status remains `UNKNOWN` can still be shown for explicit human verification when direction and a usable settlement amount are present. The confirmation now displays a status warning and marks the candidate for review; it does not promote the event to `SUCCESS`. Known pending/processing/failed/cancelled/refund-pending states remain blocked. User-defined accessibility-rule amount warnings are appended to the status warning rather than replacing it. This change has not been compiled or exercised on-device.


## 11. Persistent confirmation warning

The unknown-status and amount-evidence warnings are now rendered inside the confirmation sheet, not only as a Toast. The warning string is copied into the active UI state and the encrypted recovery draft, restored after minimize/cold restart, and cleared on a new session or final dismissal. No build, tests or device replay were run.

## 12. Identifier field mapping

The normalized-model bridge now carries separately labeled order IDs and payment/bank transaction IDs. Parser output retains both fields, the adapter fills missing values from source text for legacy-constructed bills, and the exact-fingerprint label recognizer includes payment transaction-serial labels. A source fixture was added; it has not been run. This is a source-level mapping improvement, not runtime verification.

## 13. Per-record AI identifiers and batch-safe confirmation

- AI/OCR `TransactionDraft` order IDs and payment/bank transaction IDs now enter the normalized V2 envelope. Identifiers already extracted from the source page take precedence; a per-draft AI ID fills only a missing field.
- Multi-record requests keep a stable `batchIndex` in the prompt signature and confirmation state. A batch item with its own valid ID can retain an exact Room fingerprint; an item without per-record identity disables fingerprinting rather than reusing the whole screenshot/page's shared order text.
- Confirmation, queued duplicate recheck, editable save fingerprint and encrypted recovery all carry the separate transaction-ID field. Batch saves suppress short-window keys to avoid conflating same-amount siblings.
- Recovery serialization now copies `fingerprintTransactionId` from the active UI state. Regression source cases were added but remain unexecuted. No tests, Gradle tasks or builds were run.


## 12. Per-item payment identifiers in single and batch recognition

Order IDs and payment/bank transaction IDs are now distinct normalized fields and are mapped independently from AI/OCR drafts. Source-extracted identifiers take precedence; AI fills only missing fields. Batch processing no longer reuses an ID parsed from the shared screenshot text for every child: the queue signature includes the batch index, exact fingerprints use only that child's recognized identifier, and short-window dedup is disabled for batch children. If no child-specific identifier is available, its source-text fingerprint is deliberately disabled rather than risking suppression of another real same-amount bill. Existing source fixtures were inspected statically; tests/builds/device replay remain unrun.
