# AutoTrack V2.0 — Phase 2 Unified Recognition Core

## Purpose

Phase 2 creates one semantic transaction model and one reconciliation path for all live sources. It does not replace each channel parser with a single regex. Channel-specific parsers remain responsible for interpreting their own page layouts, but they must emit the same normalized fields and evidence format.

The hard product invariant is unchanged: **a live transaction candidate is never persisted until the user explicitly presses Confirm in the confirmation UI.** Parser confidence, AI confidence, rule priority, OCR success, or source type cannot override that gate.

## 1. Target pipeline

```text
Accessibility / Notification / SMS / XiaoAi / Screenshot
                         |
                  Event adapters
                         |
                 Channel detection
                         |
                Channel parser registry
                         |
                 Normalized transaction
                         |
        Amount + merchant + status reconciliation
                         |
                Category / account hints
                         |
              Cross-source deduplication
                         |
                 Realtime confirmation
                         |
         User confirms -> single ledger write
         User cancels  -> no ledger write
```

The notification and SMS paths must stop using separate semantic extraction rules. They may retain their source-specific transport/template parsers, but their output must enter the same normalizer and confirmation gate as accessibility results.

## 2. Canonical data model

Introduce an internal `NormalizedTransaction` model (schema version 2) and keep `ParsedBill` as a compatibility adapter during migration.

### Identity and source

- `transactionId`: provider/bank transaction ID, when available.
- `orderId`: merchant/order ID, when available.
- `sourceKind`: ACCESSIBILITY, NOTIFICATION, SMS, XIAOAI, SCREENSHOT, STATEMENT_IMPORT, MANUAL.
- `sourcePackage`, `sourceLabel`, `channelId`, `capturedAt`, `rawTextReference`.
- Preserve source provenance per field; do not flatten all evidence into one opaque string.

### Transaction semantics

- `eventType`: PAYMENT, RECEIPT, REFUND, TRANSFER, WITHDRAWAL, TOP_UP, REPAYMENT, UNKNOWN.
- `status`: SUCCESS, PENDING, PROCESSING, FAILED, CANCELLED, REFUND_SUCCESS, REFUND_PENDING, UNKNOWN.
- `direction`: EXPENSE, INCOME, INTERNAL_TRANSFER, UNKNOWN.
- A page with “立即支付 / 确认支付 / 使用密码 / 指纹支付 / 待对方收款” is not terminal success. A successful candidate requires terminal success evidence or a trusted bank settlement notification/statement status.

### Amount breakdown

All money values are integer minor units (fen), never floating-point values in the normalized model.

- `actualPaidCents`
- `amountDueCents`
- `originalAmountCents`
- `discountCents`
- `couponCents`
- `platformSubsidyCents`
- `refundCents`
- `feeCents`
- `currencyCode`

Each candidate amount carries:

- raw value and normalized cents;
- semantic role (ACTUAL_PAID, AMOUNT_DUE, ORIGINAL, DISCOUNT, COUPON, SUBSIDY, REFUND, FEE, UNKNOWN);
- source line/node and source parser;
- label/context window;
- confidence and exclusion reason.

Rules:

1. “实付 / 实付款 / 实际支付 / 已支付 / 支付成功金额” may establish actual paid amount when the transaction status is successful.
2. “应付” is an amount due before payment unless a completed transaction explicitly proves it is the settled amount.
3. “原价 / 优惠 / 立减 / 已省 / 累计节省 / 抵扣 / 红包 / 优惠券” are not actual paid amount.
4. A cumulative-savings number is never a transaction amount.
5. Never add discount figures together unless source semantics explicitly show they are separate, applicable, non-overlapping discounts.
6. When candidate sources conflict and there is no decisive evidence, actualPaid remains unknown; never silently retain a suspicious fallback amount.
7. Display and confirmation formatting convert integer cents to decimal currency only at the UI boundary.

### Merchant identity

Keep separate fields:

- `merchantRaw`
- `merchantShortName`
- `merchantDisplayName`
- `merchantLegalName`
- `storeName`
- `counterpartyName`
- `productTitle`
- `pageTitle`
- `paymentProvider`
- `acquirerName`

Resolution order:

1. An explicitly labelled merchant short name / merchant name / transaction counterparty.
2. An explicitly labelled store or receiving-party name, with its semantic role retained.
3. A validated title adjacent to the primary amount, used only as a lower-confidence fallback.
4. A legal entity name may be retained separately and should not overwrite the consumer-facing merchant name.

Never treat the app name, payment wallet, bank name, payment instrument, acquirer, UI label, product title, or advertising title as a merchant by default. A missing merchant is preferable to a fabricated merchant.

### Payment instrument and time

- Payment method/instrument is separate from merchant: WALLET, BALANCE, BANK_CARD, CREDIT_CARD, DEBIT_CARD, CASH, OTHER.
- Retain provider label, bank name, masked card tail, and account identifier as separate fields.
- Transaction time and capture time are separate. Store time precision (DATE, MINUTE, SECOND, UNKNOWN).
- A page timestamp or current device time must not be represented as a verified transaction time unless the source actually states it.

### Field provenance and confidence

Each resolved field must retain its source, confidence, evidence span, and resolution reason. A single whole-transaction confidence must not conceal a low-confidence amount or merchant.

## 3. Normalization contracts

All source adapters produce the same normalized envelope:

| Source adapter | Source-specific extraction retained | Shared normalization required |
|---|---|---|
| WeChat Pay | success/detail/transfer/red-packet layouts and field labels | paid amount, terminal status, merchant roles, payment method, time |
| Alipay | success/detail/transfer/refund/OCR layouts | paid vs original/discount, merchant vs provider/acquirer, status |
| Pinduoduo | checkout/pay method/order detail and downstream wallet success | never count pre-payment UI; use settled success amount; preserve order/title/store fields |
| UnionPay | app-specific success/detail pages | transaction status, merchant/counterparty, instrument, amount |
| Bank apps | app package/detail pages and OCR | debit/credit/refund/transfer semantics, counterparty vs bank, transaction time |
| Bank SMS | 921-rule SMS transport/template matcher | direction/status/amount/counterparty/time; bank remains source/institution |
| Payment notifications | title/body and Android notification metadata | semantic amount, status, event time, merchant; correlate notification updates |
| XiaoAi / Wallet | basic card/detail/screenshot broadcasts | amount units, merchant, source event ID, status; same realtime gate |
| Generic apps | package/channel detection and shared evidence extraction | conservative classification; unknown fields stay unknown |

## 4. User accessibility rules: migration contract

- v1 JSON remains importable.
- Import defaults to merge, not destructive replacement.
- Unknown v1 fields are preserved where possible.
- The five pre-payment / input / pending rules in current built-ins remain disabled by default.
- Human-readable names such as “默认关闭” never control runtime state; structured `enabled` and semantic safety checks do.
- A rule match contributes page labels, selector evidence, asset hints, and fixed-category hints. It must not terminate the source pipeline before channel parsers can improve or reject the candidate.
- `MODE_REGEX` extraction is a candidate source only; the shared amount resolver chooses among all candidates using labels and context.
- If a snapshot is truncated, fields not found are UNKNOWN. Do not treat them as empty or use an app-name fallback merchant.
- Remove/deprecate `TRIGGER_FORCE_SILENT` for live rules. All realtime rule matches must produce a confirmation candidate.

## 5. Shared component boundaries

1. `TransactionAmountResolver`: wraps existing `AmountRules`, enriches candidates with semantic roles, conflict detection, fen conversion, and an explicit unknown outcome.
2. `MerchantIdentityResolver`: combines `LabelValueExtractor`, `MerchantRules`, channel-specific labels, and source provenance; does not collapse legal name/store/provider/acquirer fields.
3. `TransactionStatusResolver`: distinguishes terminal success, pending/pre-payment, failure/cancel, refund, transfer, and unknown.
4. `TransactionTimeResolver`: wraps `TimeRules`, retaining source precision and rejecting implausible timestamps.
5. `NormalizedTransactionAdapter`: maps existing `ParsedBill`, SMS matches, notification payloads, and accessibility rule results into the canonical model.
6. `TransactionFingerprintStore`: deduplicates by stable provider/order/transaction IDs first, then a cross-source fingerprint; does not use a short UI cooldown as the sole transaction identity.
7. `RealtimeConfirmationGate`: the only path from a live candidate to a persisted ledger entry. Persist only after an explicit positive user action; cancellation releases the reservation and writes nothing.

## 6. Golden regression cases required before parser migration

The following are mandatory, in addition to existing test suites:

### Pinduoduo discount example from the user's log

Input evidence:

- `应付 1.13元`
- `已优惠4.88元`
- `首件立减3元`
- `本单已省1.88元`
- `拼多多累计为你省1417.42元`
- successful Alipay page: `支付成功 ￥1.13`

Expected:

- actual paid = 113 fen;
- savings/discount values remain separate and never replace paid amount;
- merchant/platform source label is retained;
- popup required, including at high confidence;
- repeated PDD/Alipay events resolve to one transaction.

### WeChat merchant identity example from the user's log

Input evidence:

- `商户简称：淘宝平台商户`
- `收单机构：财付通支付科技有限公司`
- `支付方式：建设银行储蓄卡(4085)`

Expected:

- merchantShortName = 淘宝平台商户;
- acquirerName = 财付通支付科技有限公司;
- paymentInstrument = 建设银行储蓄卡, masked tail 4085;
- the three fields must never overwrite one another.

### Additional required cases

- original price and discount amount rendered before or after the actual paid amount;
- OCR splits currency sign and digits into adjacent nodes;
- two non-overlapping discounts vs cumulative savings;
- merchant short name + legal entity + store name + product title all present together;
- app name and acquiring institution present but merchant missing;
- successful payment vs “确认支付 / 立即支付 / 使用密码 / 指纹支付”;
- refund pending vs refund success; incoming receipt vs internal account transfer;
- invalid/future date; capture timestamp without an explicit transaction timestamp;
- repeated accessibility refreshes, notification updates, SMS duplicates, and cross-source duplicate signals;
- high-confidence live candidate, cancel action, duplicate event, and confirm action each have deterministic persistence assertions.

## 7. Implementation order

1. Add the normalized domain model and pure JVM unit tests (no Android UI dependency).
2. Add explicit amount-role, merchant-role, and terminal-status resolvers.
3. Add compatibility adapters from `ParsedBill`, SMS, notification, XiaoAi, and accessibility-rule results.
4. Route every live source through the shared normalizer, dedup store and confirmation gate.
5. Migrate WeChat, Alipay, Pinduoduo, UnionPay, bank apps/SMS, notifications, and generic channels to channel-specific parsers that emit the common model.
6. Add golden replay coverage and compare per-channel metrics against the Phase 1 baseline.
7. Only then build/install an internal test APK; do not merge or publish a release before manual device replay confirms the invariants.

## Implementation progress (2026-12-23)

The compatibility bridge on `feature/autotrack-v2.0` now covers both parser-produced bills and OCR/AI-only drafts:

- `NormalizedTransactionAdapter.fromParsedBill()` projects accepted legacy `ParsedBill` records into the V2 envelope.
- `fromRecognizedFields()` projects OCR/AI drafts that do not have a `ParsedBill`; the engine creates one projection per recognized draft so multi-bill screenshots do not reuse another item’s normalized data.
- Amount roles remain separate. The legacy amount is not promoted on pending/failed/cancelled/refund-pending pages, or when competing original/due/discount/coupon/subsidy/refund/fee amounts make it ambiguous.
- Merchant short/display/legal/store/product identities, payment provider, acquirer, payment instrument, issuing/source institution and transaction time remain distinct fields.
- `AutoAccountingEngine.Request` carries an optional `NormalizedTransaction`; parser-produced bills are projected at request intake, while OCR/AI drafts are projected per draft in `processOne()`.
- The canonical source policy requires confirmation for live and unknown sources. Only explicit statement-import and manual/AI source kinds are classified as non-realtime.
- `NormalizedTransaction.blocksConfirmationByStatus()` and the engine gate reject known pending, processing, failed, cancelled and refund-pending states before fingerprint reservation or confirmation UI creation. UNKNOWN is deliberately not discarded: sources such as bank SMS may lack a terminal-success phrase but still need human review.
- The status resolver recognizes terminal withdrawal, transfer, top-up and repayment phrases as success; the adapter maps top-up and repayment separately from generic transfer.
- Regression coverage includes OCR-only success/pending/unknown cases, source and merchant identity separation, refunds, withdrawals, transfers, top-ups, repayments and confirmation readiness.

The migration remains incremental. Channel parsers still emit the compatibility `ParsedBill`, and classification/persistence still consume `TransactionDraft`; the canonical model is currently a semantic projection and safety input, not yet the sole persistence model. User-defined accessibility-rule fallback results have now been routed through `AutoAccountingEngine.processAsync()` with `realtime=true`; fixed category/type/account are hints and settlement amount/status/fingerprint remain under the common engine. Dedicated and generic channel parsers run before this fallback. Per-app device replay and a real APK install test have not yet been completed.

Historical CI note: the earlier commit `3133c95d0de8d677f7ac8944e517e86421cf32b8` had an Actions run reporting **782 tests, 0 failures, 0 errors and 1 skipped** at that time. This is not verification of the later queue/recovery/save/custom-rule changes. Per the user's current instruction, the V2.0 workflow is now manual-only and no tests or Gradle builds have been run for the latest commits. Do not remove legacy compatibility fields or publish a release until the latest code is compiled, channel replay and device confirmation tests are completed, and the remaining canonical-model migration is reviewed.


## 8. Additional implementation progress after the initial Phase-2 bridge

### Shared live confirmation queue and recovery

- `AutoTrackConfirmQueue` is a bounded 100-item FIFO with duplicate-key rejection and original enqueue timestamps.
- Accessibility, notification, SMS, XiaoAi and screenshot callbacks now forward all live confirmation items to the shared queue; callers no longer drop a candidate merely because a different confirmation Activity is active.
- Queue dispatch rechecks persisted transaction fingerprints so an item already saved through another source is not shown again. The queue also preserves FIFO ordering while a next item is waiting to dispatch.
- `AutoTrackConfirmRecoveryStore` stores a sanitized whitelist of active/pending transaction fields using an Android Keystore AES-GCM key. Raw page/SMS/OCR text and photo URIs are excluded. Active draft recovery is limited to 48 hours and pending entries to 24 hours from their original arrival time.
- Recovery is called from AccessibilityService connection and MainActivity resume. Accessibility service unbind/reconnect no longer clears an active draft; the app can recover drafts even when the accessibility service is temporarily disabled.

### Persistence and UI lifecycle

- Transaction and transfer async save APIs expose success and failure callbacks, preserving the active confirmation draft on write failure.
- Transfer source/destination asset reads, two-sided balance updates and transaction insertion are executed within the same Room transaction.
- The durable transaction fingerprint is now written inside the same Room transaction as the ledger mutation: ordinary transactions plus linked asset balance changes, transfer rows plus both account balance changes, and AA split-expense rows. The UI passes the fingerprint into the save API; the post-commit callback only mirrors it into the legacy SharedPreferences store. Save, cancel and minimize remain guarded while a write is in progress.
- Non-critical notification/widget/backup side effects are isolated so their failure is not misreported as a failed ledger write.

### Accessibility user-rule migration

- Rule matching remains bounded to the captured snapshot; truncated snapshots are rejected.
- Rule results now become compatibility `ParsedBill` candidates and enter the normalized engine rather than opening a confirmation item directly.
- The dedicated ParserRegistry and generic channel pipeline run before user-defined rules. User-owned category, direction and account hints do not override amount/status checks; unknown direction is rejected rather than defaulted to expense.
- The legacy `triggerMode` / `TRIGGER_FORCE_SILENT` model field remains for compatibility but is ignored by the live confirmation path. A future compatibility migration should deprecate its UI exposure.

### Remaining Phase-2 work

- Migrate channel parsers from `ParsedBill` to the canonical envelope as their primary output; remove `double amount` and single merchant compatibility only after all adapters/consumers are migrated.
- Export and review the Room 45 schema (`app/schemas/.../45.json`) when builds are authorized. The entity, DAO, version 45 and `MIGRATION_44_45` are in source, but the generated schema file is intentionally absent because no Gradle build was run.
- Expand golden replay coverage and perform per-channel device replay for WeChat, Alipay, Pinduoduo, UnionPay, bank apps/SMS, notifications and generic apps.
- Preserve backward compatibility for legacy v1 rule JSON: the editor already exposes only safe popup/global modes, `TRIGGER_FORCE_SILENT` is deprecated, and imported legacy value `2` is normalized to forced popup. Remove the compatibility constant only when stored/exported user rules can be migrated safely.
- Compile and install an internal APK only after the user allows builds and device verification.

No tests or Gradle builds were run for this implementation update, in accordance with the user's instruction.

## 9. Latest source-only hardening

- Transfer confirmation now passes the selected/source `ledgerId` into the atomic transfer transaction; legacy callers that omit it continue to use the default ledger.
- If the active `AutoTrackConfirmItem` reference is missing but an encrypted editable draft exists, recovery reconstructs a minimal confirmation item and forces a fresh amount/status review rather than discarding that draft.
- Recovery's `safeOr()` now applies the same per-field size bound to currency strings and fallbacks.
- Notification events with `UNKNOWN` terminal status may enter manual confirmation only when a clear direction and a single explicit paid/received settlement amount are resolved without conflict. Pending, processing, failed, cancelled and refund-pending statuses remain blocked. UNKNOWN is never rewritten as SUCCESS and the confirmation shows a status-review warning.
- The custom-rule transient text budget was raised to 8,000 characters while remaining bounded by the A11y snapshot node/depth limits and sensitive-page guard.
- XiaoAi broadcasts now use a dedicated `SOURCE_XIAOAI` value, which the normalized adapter maps to `SourceKind.XIAOAI` instead of misclassifying them as generic accessibility events.
- Transfer confirmation passes the selected `state.ledgerId` into the atomic database write; compatibility overloads retain the historical default-ledger behavior.
- `AutoTrackConfirmActivity.onPause()` no longer hands off the next queued item after save/cancel before the old Activity reaches `onDestroy`; this avoids overlapping confirmation Activities. Ordinary backgrounding still marks the active draft resumable.


## 10. Room-backed atomic idempotency and canonical-model progress

### Durable fingerprint ledger

- Added `auto_track_fingerprints` to Room schema version 45, with exact/short key type, wall-clock and elapsed timestamps, order/counterparty conflict metadata and transaction row linkage.
- `MIGRATION_44_45` creates the table and timestamp index. The migration is registered and the database accessor is present.
- Confirmed ordinary transaction rows and account-balance updates store their fingerprint in the same Room transaction. Duplicate-merge paths also store the key in that transaction.
- Transfer rows, source/destination account balances and the fingerprint share one Room transaction.
- AA split-expense rows and their fingerprints share one Room transaction; cloud sync enqueue is a post-commit best-effort side effect.
- Explicit non-realtime auto-post also passes the fingerprint to the atomic transaction API.
- The engine checks the Room fingerprint ledger before taking the legacy SharedPreferences reservation. Queue dispatch checks both stores on a worker thread before showing a queued prompt.
- Final save checks the Room ledger again from inside the same write transaction. If another channel commits after the confirmation sheet appears, ordinary saves, transfers and AA expenses abort before changing balances/rows and return a dedicated duplicate outcome rather than a generic save failure.
- The confirmation UI rebuilds its fingerprint from the user's final edited amount, direction, selected account, timestamp precision, currency and counterparty/remark. The original order ID is retained for recovery and exact-key reconstruction.
- Short-key rows use a hashed order/counterparty identity suffix, so two distinct transactions with the same short amount/type/account key do not overwrite one another. The Room lookup queries the short-key prefix and applies the existing order/counterparty conflict rules. Order ID and counterparty metadata columns store SHA-256 digests only, not raw values; the underlying Room database itself is not encrypted by this change.
- SharedPreferences remains as a compatibility mirror and short-lived reservation layer; a crash after Room commit but before the mirror write no longer loses the durable dedup key.

### Remaining durability validation

- The source schema is version 45, but `app/schemas/com.example.budgetapp.database.AppDatabase/45.json` has not yet been generated/exported because the user requested no Gradle build. Do not treat the migration as compile- or Room-validation-tested.
- Add database integration coverage for fresh install, 44→45 upgrade, failed transaction rollback, duplicate merge, transfer rollback, AA commit, expiry and cross-source lookup when test/build execution is authorized.
- Device replay remains required for real payment channels and process-death recovery.

### Canonical model progress

- The common engine now treats normalized direction as authoritative for expense/income/internal transfer unless an explicit user-owned rule hint overrides it.
- Normalized counterparty/display identity, acquirer, payment instrument, source institution and product title are preferred during confirmation preparation.
- Normalized transaction time and precision feed fingerprint generation; the normalized settlement amount is preferred over the legacy draft amount for fingerprint identity.
- `ParsedBill` remains the channel transport compatibility layer and `TransactionDraft` remains the classification/UI bridge. A complete canonical-only migration is still outstanding; channel adapters and consumers must migrate incrementally with replay fixtures.

## 11. Final-save concurrency and edited-fingerprint hardening

- The active confirmation session now retains the source time precision alongside the original order/counterparty identity, including through encrypted recovery.
- Before saving, the UI derives a fresh fingerprint from final edited fields rather than reusing the pre-edit hash. This keeps amount/type/account/date/currency changes aligned with the exact ledger write.
- The old preference-only pre-save check based on the original candidate was removed; the current final fingerprint is checked against the compatibility store, and the authoritative Room check runs again inside the database transaction.
- Ordinary transactions, transfers and AA split expenses throw a dedicated `DuplicateFingerprintException` before mutating records/balances when the Room key already exists. UI receives a separate duplicate callback, dismisses the already-saved candidate and reports that another channel recorded it.
- Room short fingerprints now use `short:<shortKey>:<identityDigest>` primary keys; lookup queries every row under the short prefix and compares order/counterparty metadata. This prevents a same-amount purchase at a different merchant from overwriting another short fingerprint.

This is source-level concurrency hardening. Room migration execution, multi-thread race integration tests and device process-death scenarios remain unverified until the user authorizes test/build execution.

## 12. Unknown-status confirmation warning

- A normalized live event with `Status.UNKNOWN` may still reach the confirmation queue when it has a defensible candidate amount and direction; it is never rewritten to `SUCCESS`.
- The common confirmation-item builder now marks unknown status for manual review and shows: “来源未明确标记这笔交易已成功。请核对交易状态以及实际扣款/收款结果后再保存。”
- Amount conflicts, selector-vs-settlement differences and unknown-status warnings are combined instead of one overwriting another, including the custom accessibility-rule callback.
- Known pending, processing, failed, cancelled and refund-pending statuses continue to be blocked before confirmation creation.
- This is a source-level behavior change only; no tests, builds or device replay were run.


## 13. Persistent confirmation review notice

- Review warnings are now copied into `AutoTrackConfirmState` and rendered as an in-form banner above the confirmation fields, rather than relying only on a transient Toast.
- The encrypted recovery draft stores the review-warning string with the editable fields. Both normal queue presentation and cold-start recovery restore it before the confirmation Activity is created.
- Clearing or starting a new confirmation resets the warning; save failures and minimization preserve it with the active draft.
- The previous duplicate Toast was removed from the normal presentation path. Cold-start recovery still shows its separate “draft restored” notice in addition to the persistent in-form review message.
- This is a source-only UI/recovery improvement; compilation and device behavior remain unverified.

## 14. Canonical source identifiers

- `ParsedBill` now retains separately labeled `orderId` and `transactionId` values.
- `LabelValueExtractor` distinguishes order labels (merchant/order number) from payment/bank serial labels (transaction number, business serial, voucher number); all such labels are registered as extraction boundaries so one field cannot consume the next.
- `NormalizedTransactionAdapter` projects both identifiers into the V2 envelope, with extraction fallback for legacy callers that construct `ParsedBill` manually.
- `TransactionFingerprintStore` recognizes the additional transaction-serial labels for cross-channel exact-key deduplication. The canonical fields remain distinct even though either labeled source identifier can contribute to the legacy exact fingerprint.
- A regression case was added for an order number and bank transaction serial coexisting on one SMS/page. It has not been executed; no tests, Gradle tasks or builds were run.

## 15. Per-record identity through OCR/AI confirmation

- `TransactionDraftMapper` parses the AI/OCR `orderId` and `transactionId` independently; `AutoAccountingEngine` merges those values into the normalized source envelope without overwriting IDs already extracted by the source parser.
- Fingerprint creation uses the per-record identifiers. A multi-item request never derives a sibling's exact key from the shared page text. With an independent valid ID it stores an exact key and suppresses the short key; without one it marks that prompt `disableFingerprint` so its save cannot poison another sibling's dedup state.
- Queue identity includes the batch index, and the confirmation state, encrypted recovery item/draft, queue recheck and final edited save all carry the separate transaction ID and disable flag.
- A static audit found that recovery draft serialization initially omitted the transaction-ID assignment; the mapping has now been added. Regression cases cover direct normalized projection and source-ID precedence. They have not been executed. No tests, Gradle tasks or builds were run.


## 14. Per-record payment identifiers and batch-safe deduplication

- `ParsedBill` and `NormalizedTransaction` retain order IDs and payment/bank transaction IDs as separate fields. AI/OCR drafts now carry `orderId` and `transactionId` independently; classifier prompts require identifiers to be tied to each record and left blank when not distinguishable.
- The source adapter keeps an identifier already extracted from a bank/payment page and only fills missing identifiers from the corresponding AI draft. The single-item path and multi-item path use the same merge policy.
- Fingerprint extraction distinguishes order-number labels from bank/payment transaction-number labels. Both ID types share the existing exact-key namespace for cross-channel matching, while preserving the legacy key format and existing seconds-level time key.
- A multi-record screenshot must not reuse an order number extracted from the entire screenshot for every child record. Each child carries a batch index for queue identity; an independently recognized per-record ID gets an exact fingerprint (without the short same-amount window), while a child without an ID has source-text fingerprinting disabled for that batch item.
- The no-ID fallback intentionally prioritizes avoiding false-positive suppression of two real same-amount transactions. Such items still require the user's confirmation; their cross-channel dedup strength is lower until a distinct per-item ID or sufficiently precise time is available.
- This behavior was reviewed from source and existing test fixtures only. No tests, Gradle tasks, builds, APK creation or Actions were run.
