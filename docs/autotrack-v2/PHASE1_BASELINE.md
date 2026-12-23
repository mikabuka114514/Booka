# AutoTrack V2.0 — Phase 1 Baseline

## Repository baseline

- Repository: `mikabuka114514/Booka`
- Base branch: `dev/main`
- Base commit: `1182f989ff102468ebca311c87aae01366fc27f4`
- Working branch: `feature/autotrack-v2.0`
- Baseline app version observed in Gradle: 4.3.1 (versionCode 125)
- Scope: all payment-channel ingestion paths; this phase records the baseline only and does not change runtime behavior.

## Non-negotiable product requirements

1. Every real-time candidate transaction must require explicit user confirmation before persistence.
2. No high-confidence, OCR, notification, accessibility, SMS, or fallback path may silently create a ledger transaction.
3. A missing or conflicting amount must not be replaced with a guessed amount.
4. Payment amount, original amount, discounts/coupons, refunds, and cumulative savings are distinct semantic fields.
5. Merchant identity must not be inferred from an arbitrary page title, product title, acquiring institution, or payment provider.
6. Pending, failed, refund, transfer, and successful-payment states must remain distinct.
7. Duplicate signals describing the same transaction must not create duplicate confirmation prompts or ledger entries.

## Entry-point inventory to audit

- Accessibility service: `app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.java`
- Accessibility rule engine/models/repository: `app/src/main/java/com/example/budgetapp/a11y/`
- Notification listener: `app/src/main/java/com/example/budgetapp/service/PaymentNotificationListenerService.java`
- SMS receiver: `app/src/main/java/com/example/budgetapp/service/SmsBillReceiver.java`
- SMS parsing: `app/src/main/java/com/example/budgetapp/util/autotrack/SmsBillParser.java`, `SmsRuleEngine.java`
- Channel routing/registry: `ChannelRouter.java`, `ChannelRegistry.java`, `ParserRegistry.java`, `ChannelRule.java`
- OCR fallback: `ScreenOcrFallback.java`, `OcrLineCleaner.java`, `OcrOverlayFilter.java`
- Unified data and parsing: `ParsedBill.java`, `AmountRules.java`, `MerchantRules.java`, `TimeRules.java`
- Decision and deduplication: `DecisionEngine.java`, `TransactionFingerprintStore.java`, `PaymentVisitTracker.java`
- Confirmation/persistence: `AutoAccountingPolicy.java`, `AutoAccountingEngine.java`, `AutoTrackConfirmActivity.java`, `MiuixAutoTrackConfirmScreen.kt`

## Channel coverage target

- WeChat Pay
- Alipay
- Pinduoduo
- UnionPay
- Bank SMS / bank-app notifications
- Other supported payment apps through generic channel routing

Each channel must be traced from event capture to normalized draft, validation, deduplication, confirmation UI, and final persistence.

## Existing regression assets found

The repository contains, among others:

- `app/src/test/resources/autotrack_replay_set.tsv`
- `AmountRulesTest.java`
- `MerchantAndOcrTest.java`
- `ParserRegistryTest.java`
- `ChannelRouterTest.java`
- `SmsRuleEngineTest.java`
- `TransactionFingerprintStoreTest.java`
- `PaymentVisitTrackerTest.java`
- `AutoAccountingPolicyTest.java`
- `AlipayDiscountScreenshotRegressionTest.java`
- `WechatScreenshotRegressionTest.java`
- `AutoTrackMisrecognitionRegressionTest.java`

These test files have been located, but no Gradle test task has been run as part of this baseline commit.

## Known audit leads (not yet treated as complete findings)

- Some legacy channel-specific parsers appear to use weaker merchant/amount extraction than the shared parsing utilities.
- Custom accessibility rules can short-circuit later channel-specific parsing; precedence and field validation need a dedicated audit.
- Amount reconciliation and discount semantics need replay coverage across every supported channel.
- The repository README's silent-posting description must be reconciled against the current runtime policy and every ingestion path, not assumed to describe all paths accurately.

## Phase 1 completion checklist

- [x] Record repository, base branch, and exact base commit.
- [x] Create an isolated V2.0 working branch.
- [x] Inventory main capture, parsing, decision, deduplication, and confirmation components.
- [x] Locate existing regression tests and replay fixture.
- [ ] Trace every channel end-to-end, including SMS and notification entry points.
- [ ] Run the existing relevant Gradle unit tests and record baseline failures.
- [ ] Compare current rules/assets with the user's previously supplied rule sets.
- [ ] Produce a channel-by-channel gap matrix before implementation begins.

## Safety boundary

This branch is not a release and must not be installed as a replacement for the user's current app. Do not merge into `dev/main` until the channel audit, tests, and manual confirmation invariants have been verified.
