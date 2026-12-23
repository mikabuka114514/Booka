# AutoTrack V2.0 — Phase 1 Channel Gap Matrix

Baseline: `dev/main` at `1182f989ff102468ebca311c87aae01366fc27f4`
Working branch: `feature/autotrack-v2.0`

This matrix records source-level observations from the current branch. "Observed" means the relevant source path was inspected; it does not mean runtime behavior has been verified on-device.

| Entry point | Capture / parser | Confirmation route observed | Phase-1 risks / work required |
|---|---|---|---|
| Accessibility payment pages | `SelectToSpeakService`, `ParserRegistry`, `ChannelRouter`, `ParsedBill.Parser`, legacy per-channel handlers | Realtime request is routed through `AutoAccountingEngine`; user-rule fallback results now also enter the same engine | Dedicated and generic channel parsing run before custom-rule fallback. Legacy per-channel handlers still need app-specific replay; custom selectors remain fallback evidence and may still produce low-confidence fields. |
| WeChat Pay | Legacy success/detail page handlers plus shared parser utilities | Realtime confirmation path | Merchant fallback based on nearby/first non-amount text is too permissive; amount selection must distinguish paid amount from discount and other displayed amounts. |
| Alipay | Success-page handler, shared amount rules, OCR fallback | Realtime confirmation path | Discount reconciliation exists but needs conflict/ambiguous candidate tests; verify OCR fallback cannot promote a discount/original amount to paid amount. |
| Pinduoduo | Payment-password and order-detail handlers | Realtime confirmation path | Payment-password page uses a weak first-amount candidate strategy; order-detail path needs robust paid-amount and transaction-time extraction. |
| UnionPay | Channel registry/router and generic/legacy parser routing | Expected to use realtime engine when parsed | Dedicated end-to-end trace still required; confirm package/class coverage and distinguish UnionPay transaction details from card/bank provider labels. |
| Bank SMS | `SmsBillReceiver` → `SmsBillParser` → `SmsRuleEngine` → `AutoAccountingEngine` | `req.realtime=true`; callback opens the shared confirmation queue | SMS mapping keeps `sourceInstitutionName` separate, clears a bank name when it was mis-extracted as merchant/account, and rejects terminal failure/pending states. Device replay for refunds, reversals, banks and duplicate SMS remains outstanding. |
| Payment notifications | `PaymentNotificationListenerService` → `TransactionStatusResolver` / `TransactionAmountResolver` / `LabelValueExtractor` → `ParsedBill` → `AutoAccountingEngine` | `req.realtime=true`; callback opens the shared confirmation queue | Amount roles, terminal status, merchant/acquirer/instrument separation and transaction-time precision now use shared resolvers. Notification-signature dedup remains a separate 60-second first layer; cross-source fingerprint and queued recheck exist but require device replay. |
| Other payment apps | `ChannelRegistry`, `ChannelRouter`, generic parsers | Depends on parser path; expected realtime engine for accessibility | Need full registry inventory and channel-specific status/field tests; do not assume generic parser is adequate for every app. |

## Confirmation and persistence invariant

Observed in `AutoAccountingEngine`:

- `realtimeConfirm = req.realtime`.
- A realtime request whose policy result is pending, or otherwise would auto-post, is converted to `CONFIRM_POPUP`.
- Only non-realtime explicit import/conversation drafts can proceed through the high-confidence auto-post branch in the inspected method.
- `AutoAccountingPolicy.evaluate` currently ends with `pending(...)` for eligible candidates after applying confidence and safety gates.

This is a source-level observation, not a proof that every caller sets `req.realtime=true`. Phase 1 must enumerate every call site of `AutoAccountingEngine.process/processAsync` and classify whether it is a realtime capture or an explicit import.

## Important implementation mismatches to resolve

1. Payment notifications now use the shared `TransactionStatusResolver`, `TransactionAmountResolver`, `LabelValueExtractor`, `MerchantRules`, `MerchantNameFilter` and `TimeRules`; the transport adapter still constructs `ParsedBill`, so the canonical envelope remains a projection rather than the sole persistence model.
2. SMS parsing preserves the bank as `sourceInstitutionName`; a missing counterparty is left blank rather than replacing it with the sender bank. Bank-specific template coverage still needs real message replay.
3. The notification listener retains a 60-second exact notification-signature dedup layer. The common engine adds transaction fingerprints, and the confirmation queue rechecks a queued item after a preceding save; true cross-source behavior still needs device replay.
4. The SMS receiver's `AUTO_POSTED` log branch is defensive legacy handling; the inspected live request sets `realtime=true`, and the common engine returns confirmation items before persistence.
5. Documentation-only descriptions do not prove live behavior. Source-level realtime gates have been audited, but per-channel device replay remains outstanding.

## Required Phase-1 test matrix

For each channel and source type, add replay cases for:

- successful payment with one explicit paid amount;
- original price + discount + final paid amount;
- "立减", coupon, platform subsidy, accumulated savings, and unrelated amounts;
- merchant short name, legal entity, store name, product title, payment provider, and acquiring institution appearing together;
- payment pending, failed, cancelled, refund, reversal, transfer, and incoming payment;
- missing/ambiguous amount, missing merchant, invalid/future timestamp;
- repeated accessibility events, notification updates, SMS duplicates, and cross-source duplicates;
- explicit confirmation required at high, medium, and low confidence;
- confirmation cancel must never persist; confirm must persist exactly once.

## Phase-1 status

- [x] Baseline branch and commit recorded.
- [x] Working branch created.
- [x] Main accessibility, notification and SMS paths located and source-inspected.
- [x] Existing replay fixture and regression tests located.
- [ ] Complete UnionPay and every registered third-party channel trace.
- [ ] Enumerate all AutoAccountingEngine callers and verify realtime flags.
- [ ] Compare previously supplied JSON rule sets against current repository assets.
- [ ] Run baseline Gradle tests in a compatible build environment.
- [ ] Review and approve the implementation plan before changing runtime code.
