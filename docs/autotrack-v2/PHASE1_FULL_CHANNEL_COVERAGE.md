# AutoTrack V2.0 — Full Channel Coverage and Replay Gaps

Baseline: `dev/main` at `1182f989ff102468ebca311c87aae01366fc27f4`
Working branch: `feature/autotrack-v2.0`

## 1. Coverage layers

"All payment channels" in this repository is not a single list. Three layers cooperate:

1. Dedicated accessibility Parser handlers for known app flows.
2. Generic `ChannelRegistry` rules and `ParsedBill` normalization for supported packages and page types.
3. Bank-detail/OCR fallback for unregistered bank apps, plus bank SMS templates.

A channel appearing in a registry does not imply that it has a dedicated parser or complete replay coverage.

## 2. Dedicated accessibility Parser families

The order in `SelectToSpeakService.buildParserRegistry()` is significant: the first parser returning true consumes the page.

| Order | Family / package | Dedicated handlers observed |
|---:|---|---|
| 1 | Alipay — `com.eg.android.AlipayGphone` | Transfer detail, bill detail, pay-success page |
| 2 | WeChat — `com.tencent.mm` | Payment-method pre-scan; list-page guard; red-packet special/receive page; received/pending transfer; QR transfer; merchant mini-app payment; pay-success; merchant transfer; bill detail |
| 3 | Pinduoduo — `com.xunmeng.pinduoduo` | Order detail and payment page; the legacy password/confirm-page handler blocks pre-payment candidates unless terminal success is present |
| 4 | Douyin / Lite — `com.ss.android.ugc.aweme`, `com.ss.android.ugc.aweme.lite` | Payment page |
| 5 | Meituan — `com.sankuai.meituan` and controlled subpackages | Pay-success page |
| 6 | JD Mall — `com.jingdong.app.mall` | Pay-success page |
| 7 | Tongyi Qwen — `com.aliyun.tongyi` | Payment-confirm page; this is a pre-payment state and must not be treated as a completed transaction |
| 8 | UnionPay — `com.unionpay` | Pay-success and bill-detail pages |
| 9 | DouShengsheng — `com.ss.android.ugc.lifeservices` | Payment page |

## 3. Generic channel registry

The current `ChannelRegistry` has 23 package keys:

| Family | Package keys |
|---|---|
| Main payment platforms | WeChat, Alipay, UnionPay |
| JD | JD Mall, JD Finance |
| Local commerce / ordering | Meituan, Dianping, Pinduoduo, Douyin, Douyin Lite, DouShengsheng, Taobao, Tmall, Alibaba Wireless, Xianyu, Eleme, Hema |
| Content commerce | Kuaishou, Xiaohongshu |
| Wallets / bank channels | Huawei Wallet, CCB Life (controlled `com.ccb` prefix), Digital RMB, MyBank |

The generic registry carries status words, field labels, account aliases and some activity identifiers. It is a fallback/routing knowledge base, not a substitute for channel-specific selectors where the page structure is known.

## 4. Built-in accessibility rules

The repository's default accessibility-rule catalogue contains 32 rules across:

- WeChat: 9
- Alipay: 3
- Taobao: 1
- Eleme: 1
- Didi: 1
- Railway 12306: 1
- Pinduoduo: 2
- JD: 1
- Douyin: 1
- DouShengsheng: 1
- Meituan: 1
- Tongyi Qwen: 1
- UnionPay: 2
- Bank apps: CMB, ICBC, CCB, ABC, BOC, BOCOM and PSBC (7)

Several rules deliberately remain disabled by default, including WeChat's payment-confirmation, pending-transfer, QR-transfer and merchant-payment entry pages, plus Qwen's confirmation page. Do not enable these merely to increase match counts: they describe intent or an incomplete transfer rather than proof of a settled transaction.

## 5. Bank-app coverage and generic fallback

`BankAppCatalog` is a display-name map, not an app whitelist. The accessibility service is designed to observe third-party apps generally; known bank apps receive readable names, while unknown bank apps can still be processed through generic bank-detail recognition and OCR fallback.

The directory includes major state-owned banks, joint-stock banks, city/commercial banks and internet banks. The generic fallback should continue to require strong detail-page evidence (transaction amount/direction/time/counterparty labels) so ordinary balance widgets or product pages cannot become transactions.

Bank SMS is a separate ingestion layer:
`SmsBillReceiver → SmsBillParser → SmsRuleEngine → AutoAccountingEngine`.
The rule asset currently documents 921 SMS rules (877 parsing + 44 filtering) in its associated tests. These template counts do not by themselves prove that every bank, card type, refund, reversal or notification template is covered.

## 6. Existing replay and regression tests

- `autotrack_replay_set.tsv`: 18 replay rows (R01–R18), including WeChat, Alipay, UnionPay, Meituan, JD, Pinduoduo, generic spend/income, coupons/discount noise, channel-word contamination, transport, hospital, top-up and entertainment.
- `WechatScreenshotRegressionTest`: withdrawal/transfer, original-vs-paid amount, merchant extraction and list-page rejection.
- `AlipayDiscountScreenshotRegressionTest`: discount OCR and merchant identification; representative case expects ¥3.22 paid, ¥6.00 original and ¥2.78 discount.
- `AutoTrackMisrecognitionRegressionTest`: Douyin live-room false positives, status words inside comments, merchant extraction and OCR cleanup.
- `SmsRuleEngineTest`: template matching, amount slots, time/account extraction, filters and limits.
- `BankDetailOcrFallbackTest`: bank-detail OCR examples from ABC and CCB, including incoming/outgoing flows and unsigned amount plus transaction-direction labels.
- Other tests cover amount rules, parser routing, confirmation policy, fingerprint deduplication, payment visits and bank-app catalog behavior.

The repository contains 95 test source/resource entries under `app/src/test`; that is a file count, not a count of individual test cases or proof of full channel acceptance.

## 7. Gaps before a channel-wide release

The following need explicit sample-based pass/fail fixtures. "Generic parser available" is not enough:

| Channel / flow | Required new or expanded fixtures |
|---|---|
| Pinduoduo | Password/payment sheet vs settled order; actual paid amount vs original/coupon/“累计为你省”; refund and pending status |
| WeChat | Merchant short name vs legal entity vs product title vs acquirer; QR/payment entry vs payment success; pending/received transfer; partial/full refund |
| Alipay | OCR-only paid amount plus original amount and discount; merchant and account labels; transfer detail vs payment page |
| UnionPay | Success page vs transaction details, card/merchant labels, refund/reversal and bank transfer |
| Douyin / Lite | Equivalent main/lite layouts, livestream/product false-positive rejection, payment/refund states |
| Meituan / Dianping | Food order total vs discounted paid amount, merchant/store identity, refund |
| JD Mall / JD Finance | Mall paid amount, white-bar payment, account repayment vs consumer payment, refund |
| Taobao / Tmall / Alibaba / Xianyu | Actual paid vs coupon/discount/order total, seller vs platform/acquirer; pending delivery and refund |
| Eleme / Hema | Successful ordering/payment and final amount; exclude cart/checkout and promotional pages |
| Kuaishou / Xiaohongshu | Purchase success vs product/live page; seller/store and actual paid amount |
| Huawei Wallet / CCB Life | Merchant vs bank/payee, actual transaction amount, account/card; detail vs payment entry |
| Digital RMB / MyBank | Transfer/receipt/payment directions, pending/failed/refund states |
| Didi / 12306 | Fare/paid amount, booking or ticket status, refunds and cancellations |
| Bank apps | Different banks, debit/credit cards, signed and unsigned amounts, available balance vs transaction amount, funds purchase/loan repayment exclusions |
| Bank SMS | Multi-bank template replay, refunds/reversals, duplicate SMS and messages with multiple amounts |
| Notifications | Notification expansion/updates, app-generated summaries, original amount/discount labels, event time and merchant title false positives; verify the new UNKNOWN-status manual-review path on bank/wallet devices |
| Cross-source dedup | Same transaction observed through accessibility + notification + bank SMS, with same-day repeated same-amount purchases kept distinct |

## 8. Universal acceptance requirements

For every channel fixture, assert all of the following:

1. Amount equals the actual paid/received transaction amount, not original price, accumulated savings, account balance or unrelated order total.
2. Merchant is the counterparty/store, not the payment app, channel, acquiring bank, generic legal entity or product title unless that is the only verified merchant field.
3. Transaction time is taken from the transaction, not page capture time when an explicit time exists.
4. Payment method/account is distinct from merchant and acquiring institution.
5. Pending, failed, cancelled, refunded, reversed, transfer and successful states are not conflated.
6. Missing or conflicting critical fields do not silently turn into guessed values.
7. Every realtime source returns a confirmation item and cannot persist before the user presses confirm.
8. Cancel dismisses without writing; confirm writes exactly once.
9. Duplicate signals are merged without suppressing a distinct same-amount transaction.
10. Logs and saved diagnostics redact card numbers, phone numbers and long identifiers.

## 9. Phase-1 status

- [x] Dedicated Parser families and handler order inventoried.
- [x] Generic package-key coverage inventoried.
- [x] Built-in accessibility rule families inventoried.
- [x] Bank-app catalog and generic fallback role identified.
- [x] Existing replay/regression coverage counted and reviewed.
- [x] Batch import preview boundary confirmed in `SettingsActivity.showImportPreview()`.
- [ ] Baseline Gradle unit-test workflow completed and result recorded.
- [ ] Add a per-channel test plan with fixtures before implementing parser refactors.


## 10. V2.0 implementation update (source-only)

- Realtime confirmation callbacks from accessibility, notification, SMS, screenshot and XiaoAi now enter the shared bounded FIFO confirmation queue. Caller-level guards that used to discard arrivals while another confirmation was active have been removed.
- The queue is recoverable through a sanitized Android Keystore AES-GCM snapshot. Raw page/SMS/OCR text and photo/screenshot URIs are not stored. Active drafts are restored from MainActivity resume as well as AccessibilityService connection.
- Notification parsing now uses the shared amount/status/merchant/time resolvers before it reaches the common engine; bank SMS preserves issuing institution separately from merchant/account.
- User-defined accessibility rules now run after dedicated and generic channel parsers and submit rule candidates through the common realtime engine. The selector result is treated as a hint and checked against shared settled amount/status evidence.
- Transfer persistence reads accounts, updates both balances and inserts the transfer transaction inside one Room transaction. Save failures are reported to the active confirmation UI for retry.

This section describes source changes only. No unit-tests, Gradle test task, Gradle build or APK install has been run for the latest branch. Every channel row in section 7 remains subject to fixture replay and device acceptance before release.

### Notification listener package coverage boundary

The notification listener allowlist now includes all 13 `RecognitionRulePack` packages that currently have explicit default income/expense trigger sets: WeChat, Alipay, JD Mall, Pinduoduo, Douyin, Taobao, Xianyu, Meituan, Meituan Waimai, UnionPay, Doushengsheng, Eleme and Digital RMB. Bank applications are added from `BankAppCatalog`.

`ChannelRegistry` also contains JD Finance, Dianping, Douyin Lite, Tmall, Alibaba, Hema, Kuaishou, Xiaohongshu, Huawei Wallet, CCB Life and MyBank. These are intentionally not all added to notification parsing yet because they do not currently have corresponding `RecognitionRulePack` direction triggers. An app package name alone is not enough to identify a transaction notification; dedicated trigger phrases/status fixtures are required before expanding the allowlist.
