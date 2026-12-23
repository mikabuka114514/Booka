# AutoTrack V2.0 — Phase 1 Channel Gap Matrix

Baseline: `dev/main` at `1182f989ff102468ebca311c87aae01366fc27f4`
Working branch: `feature/autotrack-v2.0`

This matrix records source-level observations from the current branch. "Observed" means the relevant source path was inspected; it does not mean runtime behavior has been verified on-device.

| Entry point | Capture / parser | Confirmation route observed | Phase-1 risks / work required |
|---|---|---|---|
| Accessibility payment pages | `SelectToSpeakService`, `ParserRegistry`, `ChannelRouter`, `ParsedBill.Parser`, legacy per-channel handlers | Realtime request is routed through `AutoAccountingEngine`; realtime pending results produce `CONFIRM_POPUP` | Custom A11y rules can short-circuit channel parsers; legacy handlers have inconsistent merchant/amount extraction. Need enumerate all registered channels and trace each parser. |
| WeChat Pay | Legacy success/detail page handlers plus shared parser utilities | Realtime confirmation path | Merchant fallback based on nearby/first non-amount text is too permissive; amount selection must distinguish paid amount from discount and other displayed amounts. |
| Alipay | Success-page handler, shared amount rules, OCR fallback | Realtime confirmation path | Discount reconciliation exists but needs conflict/ambiguous candidate tests; verify OCR fallback cannot promote a discount/original amount to paid amount. |
| Pinduoduo | Payment-password and order-detail handlers | Realtime confirmation path | Payment-password page uses a weak first-amount candidate strategy; order-detail path needs robust paid-amount and transaction-time extraction. |
| UnionPay | Channel registry/router and generic/legacy parser routing | Expected to use realtime engine when parsed | Dedicated end-to-end trace still required; confirm package/class coverage and distinguish UnionPay transaction details from card/bank provider labels. |
| Bank SMS | `SmsBillReceiver` → `SmsBillParser` → `SmsRuleEngine` → `AutoAccountingEngine` | `req.realtime=true`; callback opens confirmation UI for a confirm item | Parser may use bank name as merchant fallback; SMS-specific templates, refunds, reversals, pending statuses and duplicate correlation need replay coverage. |
| Payment notifications | `PaymentNotificationListenerService` extracts direction/amount/merchant → `AutoAccountingEngine` | `req.realtime=true`; callback opens confirmation UI for a confirm item | Amount extraction uses local regex/heuristics and a `double`; merchant is inferred from title/body. Needs semantic amount labels, stronger merchant filtering, event-time extraction, and cross-source dedup. |
| Other payment apps | `ChannelRegistry`, `ChannelRouter`, generic parsers | Depends on parser path; expected realtime engine for accessibility | Need full registry inventory and channel-specific status/field tests; do not assume generic parser is adequate for every app. |

## Confirmation and persistence invariant

Observed in `AutoAccountingEngine`:

- `realtimeConfirm = req.realtime`.
- A realtime request whose policy result is pending, or otherwise would auto-post, is converted to `CONFIRM_POPUP`.
- Only non-realtime explicit import/conversation drafts can proceed through the high-confidence auto-post branch in the inspected method.
- `AutoAccountingPolicy.evaluate` currently ends with `pending(...)` for eligible candidates after applying confidence and safety gates.

This is a source-level observation, not a proof that every caller sets `req.realtime=true`. Phase 1 must enumerate every call site of `AutoAccountingEngine.process/processAsync` and classify whether it is a realtime capture or an explicit import.

## Important implementation mismatches to resolve

1. Notification parsing is a separate lightweight path and does not yet visibly reuse the same semantic amount/merchant extraction as accessibility parsing.
2. SMS parsing has a mature rule engine, but its fallback merchant may be the bank name rather than the actual counterparty.
3. The notification listener has a 60-second exact notification-signature dedup map, while the shared transaction fingerprint store is a separate mechanism. Cross-source dedup behavior needs verification.
4. The SMS receiver logs an `AUTO_POSTED` action branch, although the inspected realtime engine path should return a confirmation item instead. This may be defensive logging, but must be reconciled by tests.
5. The README's general silent-posting description is not sufficient to establish behavior for each request source. SourceKind/realtime flags must be traced at every entry point.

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
