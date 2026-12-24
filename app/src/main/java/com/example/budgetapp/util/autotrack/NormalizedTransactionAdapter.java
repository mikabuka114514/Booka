package com.example.budgetapp.util.autotrack;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compatibility bridge from the legacy ParsedBill transport object to the V2 semantic model.
 *
 * <p>This adapter is intentionally a projection, not a second parser. The channel/SMS parser
 * remains responsible for producing a validated ParsedBill. Semantic amount evidence from the
 * raw text is retained; the legacy amount is only used as a fallback when the source parser
 * already accepted the bill and no competing non-settlement amount is present.</p>
 */
public final class NormalizedTransactionAdapter {
    private static final Pattern MASKED_TAIL = Pattern.compile("(?<!\\d)(\\d{4})(?:[)）])?$");
    private static final Pattern TIME_LINE_DATE = Pattern.compile("\\d{4}[-年/]\\d{1,2}");
    private static final String[] BANK_NAMES = {
            "中国建设银行", "建设银行", "中国工商银行", "工商银行", "中国农业银行", "农业银行",
            "中国银行", "交通银行", "招商银行", "中国邮政储蓄银行", "邮储银行",
            "中信银行", "光大银行", "民生银行", "兴业银行", "浦发银行", "平安银行",
            "广发银行", "华夏银行", "北京银行", "上海银行"
    };

    private NormalizedTransactionAdapter() {
    }

    public static NormalizedTransaction fromParsedBill(
            ParsedBill bill,
            String sourceKind,
            String sourcePackage,
            String sourceLabel,
            long capturedAtMillis) {
        return fromParsedBill(bill, sourceKind, sourcePackage, sourceLabel, capturedAtMillis, "CNY");
    }

    public static NormalizedTransaction fromParsedBill(
            ParsedBill bill,
            String sourceKind,
            String sourcePackage,
            String sourceLabel,
            long capturedAtMillis,
            String currencyCode) {
        List<String> lines = splitLines(bill == null ? "" : bill.rawText);
        if (bill != null && bill.matchedState != null && !bill.matchedState.trim().isEmpty()
                && !lines.contains(bill.matchedState.trim())) {
            lines.add(bill.matchedState.trim());
        }

        NormalizedTransaction.Status status = TransactionStatusResolver.resolve(lines.toArray(new String[0]));
        NormalizedTransaction.Direction direction = directionOf(bill);
        NormalizedTransaction.EventType eventType = eventTypeOf(bill, status, lines);

        NormalizedTransaction.AmountBreakdown detected = TransactionAmountResolver.resolve(
                lines, status, direction, currencyCode, "parsed_bill_adapter");
        NormalizedTransaction.AmountBreakdown amounts = applyLegacyAmount(
                detected, bill, status, direction, eventType, currencyCode);

        String rawMerchant = bill == null ? "" : safe(bill.merchant);
        String explicitMerchant = LabelValueExtractor.extractMerchantIdentity(lines);
        String storeName = LabelValueExtractor.extractStoreName(lines);
        String productTitle = LabelValueExtractor.extractProductTitle(lines);
        String pageTitle = MerchantRules.extractFromLines(lines);
        String acquirer = bill != null && !safe(bill.acquirerName).isEmpty()
                ? safe(bill.acquirerName) : LabelValueExtractor.extractAcquirerName(lines);
        String instrumentLabel = bill != null && !safe(bill.account).isEmpty()
                ? safe(bill.account) : LabelValueExtractor.extractPaymentInstrument(lines);
        String bankName = extractBankName(instrumentLabel);
        String sourceInstitution = bill == null ? "" : safe(bill.sourceInstitutionName);
        String orderId = bill == null ? "" : safe(bill.orderId);
        if (orderId.isEmpty()) orderId = LabelValueExtractor.extractOrderId(lines);
        String transactionId = bill == null ? "" : safe(bill.transactionId);
        if (transactionId.isEmpty()) transactionId = LabelValueExtractor.extractTransactionId(lines);
        String paymentProvider = bill != null && bill.channel != null
                ? safe(bill.channel.displayName) : "";

        String shortName = explicitMerchant;
        String legalName = ParsedBill.Parser.isCorporateEntityName(rawMerchant) ? rawMerchant : "";
        String displayName = rawMerchant;
        if (displayName.isEmpty()) displayName = shortName;
        if (shortName.isEmpty() && "标签配对".equals(bill == null ? "" : bill.matchedLabel)) {
            shortName = rawMerchant;
        }
        NormalizedTransaction.MerchantIdentity merchant =
                new NormalizedTransaction.MerchantIdentity(
                        rawMerchant, shortName, displayName, legalName, storeName,
                        !explicitMerchant.isEmpty() ? explicitMerchant : displayName,
                        productTitle, pageTitle, paymentProvider, acquirer);

        NormalizedTransaction.PaymentInstrument instrument =
                new NormalizedTransaction.PaymentInstrument(
                        instrumentType(instrumentLabel), instrumentLabel, "",
                        bankName, extractMaskedTail(instrumentLabel));

        NormalizedTransaction.TimePrecision precision = timePrecision(bill);
        NormalizedTransaction.TransactionTime transactionTime =
                bill != null && bill.time > 0L && precision != NormalizedTransaction.TimePrecision.UNKNOWN
                        ? new NormalizedTransaction.TransactionTime(bill.time, precision,
                                findTimeLine(lines))
                        : NormalizedTransaction.TransactionTime.unknown();

        return NormalizedTransaction.builder()
                .sourceKind(sourceKind(sourceKind))
                .sourcePackage(sourcePackage)
                .sourceLabel(sourceLabel)
                .sourceInstitutionName(sourceInstitution)
                .channelId(bill != null && bill.channel != null ? bill.channel.id : "")
                .transactionId(transactionId)
                .orderId(orderId)
                .capturedAtMillis(capturedAtMillis)
                .eventType(eventType)
                .status(status)
                .direction(direction)
                .amounts(amounts)
                .merchant(merchant)
                .instrument(instrument)
                .transactionTime(transactionTime)
                .remark(bill == null ? "" : bill.remark)
                .rawText(bill == null ? "" : bill.rawText)
                .build();
    }

    /**
     * Merge per-draft OCR/AI identifiers into an existing source projection without
     * replacing stronger IDs already extracted from the source page or notification.
     */
    public static NormalizedTransaction withIdentifiers(
            NormalizedTransaction source, String orderId, String transactionId) {
        if (source == null) return null;
        String resolvedOrderId = safe(source.orderId).isEmpty()
                ? safe(orderId) : source.orderId;
        String resolvedTransactionId = safe(source.transactionId).isEmpty()
                ? safe(transactionId) : source.transactionId;
        if (resolvedOrderId.equals(source.orderId)
                && resolvedTransactionId.equals(source.transactionId)) {
            return source;
        }
        return NormalizedTransaction.builder()
                .sourceKind(source.sourceKind)
                .sourcePackage(source.sourcePackage)
                .sourceLabel(source.sourceLabel)
                .sourceInstitutionName(source.sourceInstitutionName)
                .channelId(source.channelId)
                .transactionId(resolvedTransactionId)
                .orderId(resolvedOrderId)
                .capturedAtMillis(source.capturedAtMillis)
                .eventType(source.eventType)
                .status(source.status)
                .direction(source.direction)
                .amounts(source.amounts)
                .merchant(source.merchant)
                .instrument(source.instrument)
                .transactionTime(source.transactionTime)
                .categoryHint(source.categoryHint)
                .subCategoryHint(source.subCategoryHint)
                .remark(source.remark)
                .excludeFromStats(source.excludeFromStats)
                .excludeFromBudget(source.excludeFromBudget)
                .refundInflow(source.refundInflow)
                .rawText(source.rawText)
                .build();
    }

    /**
     * Projects an OCR/AI-recognized draft when the source did not produce a ParsedBill.
     * This does not declare the draft settled: status still comes exclusively from the
     * supplied source text. UNKNOWN can reach the confirmation sheet only as an explicit
     * manual-review candidate; known pending/processing/failed states remain blocked.
     */
    public static NormalizedTransaction fromRecognizedFields(
            double amount,
            int type,
            String merchant,
            String summary,
            long transactionTime,
            int timePrecision,
            String rawText,
            String sourceKind,
            String sourcePackage,
            String sourceLabel,
            long capturedAtMillis) {
        return fromRecognizedFields(amount, type, merchant, summary, transactionTime,
                timePrecision, rawText, sourceKind, sourcePackage, sourceLabel,
                capturedAtMillis, "", "");
    }

    /** Same projection with per-record payment identifiers supplied by OCR/AI. */
    public static NormalizedTransaction fromRecognizedFields(
            double amount,
            int type,
            String merchant,
            String summary,
            long transactionTime,
            int timePrecision,
            String rawText,
            String sourceKind,
            String sourcePackage,
            String sourceLabel,
            long capturedAtMillis,
            String orderId,
            String transactionId) {
        return fromRecognizedFields(amount, type, merchant, summary, transactionTime,
                timePrecision, rawText, sourceKind, sourcePackage, sourceLabel,
                capturedAtMillis, orderId, transactionId, "", "", "", "");
    }

    /** Full projection with payment instrument, institution, acquirer, and matched state. */
    public static NormalizedTransaction fromRecognizedFields(
            double amount,
            int type,
            String merchant,
            String summary,
            long transactionTime,
            int timePrecision,
            String rawText,
            String sourceKind,
            String sourcePackage,
            String sourceLabel,
            long capturedAtMillis,
            String orderId,
            String transactionId,
            String account,
            String acquirerName,
            String sourceInstitutionName,
            String matchedState) {
        return fromRecognizedFields(amount, type, merchant, summary, transactionTime,
                timePrecision, rawText, sourceKind, sourcePackage, sourceLabel,
                capturedAtMillis, orderId, transactionId, account, acquirerName,
                sourceInstitutionName, matchedState, "CNY");
    }

    /** Full projection with explicit currency code. */
    public static NormalizedTransaction fromRecognizedFields(
            double amount,
            int type,
            String merchant,
            String summary,
            long transactionTime,
            int timePrecision,
            String rawText,
            String sourceKind,
            String sourcePackage,
            String sourceLabel,
            long capturedAtMillis,
            String orderId,
            String transactionId,
            String account,
            String acquirerName,
            String sourceInstitutionName,
            String matchedState,
            String currencyCode) {
        ParsedBill bill = new ParsedBill();
        bill.amount = amount;
        bill.type = type;
        bill.merchant = safe(merchant);
        bill.remark = safe(summary);
        bill.time = transactionTime > 0L ? transactionTime : -1L;
        bill.timePrecision = timePrecision;
        bill.orderId = safe(orderId);
        bill.transactionId = safe(transactionId);
        bill.account = safe(account);
        bill.acquirerName = safe(acquirerName);
        bill.sourceInstitutionName = safe(sourceInstitutionName);
        bill.matchedState = safe(matchedState);
        bill.rawText = rawText == null ? "" : rawText;
        String code = safe(currencyCode).isEmpty() ? "CNY" : safe(currencyCode);
        return fromParsedBill(
                bill, sourceKind, sourcePackage, sourceLabel, capturedAtMillis, code);
    }

    private static NormalizedTransaction.AmountBreakdown applyLegacyAmount(
            NormalizedTransaction.AmountBreakdown detected,
            ParsedBill bill,
            NormalizedTransaction.Status status,
            NormalizedTransaction.Direction direction,
            NormalizedTransaction.EventType eventType,
            String currencyCode) {
        NormalizedTransaction.AmountBreakdown.Builder out =
                NormalizedTransaction.AmountBreakdown.builder()
                        .actualPaid(detected.actualPaid)
                        .actualReceived(detected.actualReceived)
                        .amountDue(detected.amountDue)
                        .originalAmount(detected.originalAmount)
                        .discount(detected.discount)
                        .coupon(detected.coupon)
                        .platformSubsidy(detected.platformSubsidy)
                        .refund(detected.refund)
                        .fee(detected.fee)
                        .conflict(detected.conflict)
                        .resolutionReason(detected.resolutionReason)
                        .evidence(detected.evidence);

        if (bill == null || !bill.isValid() || detected.conflict || hasBlockingStatus(status)
                || hasCompetingNonSettlementAmounts(detected)) {
            return out.build();
        }

        NormalizedTransaction.Money legacyAmount = parseLegacyMoney(bill.amount, currencyCode);
        if (legacyAmount == null) return out.build();

        if (eventType == NormalizedTransaction.EventType.REFUND) {
            if (detected.refund == null) out.refund(legacyAmount);
            else if (!detected.refund.equals(legacyAmount)) {
                out.conflict(true).resolutionReason("退款金额与旧解析器结果冲突");
            }
        } else if (direction == NormalizedTransaction.Direction.INCOME) {
            if (detected.actualReceived == null) out.actualReceived(legacyAmount);
            else if (!detected.actualReceived.equals(legacyAmount)) {
                out.conflict(true).resolutionReason("实收金额与旧解析器结果冲突");
            }
        } else if (direction == NormalizedTransaction.Direction.EXPENSE
                || direction == NormalizedTransaction.Direction.INTERNAL_TRANSFER) {
            if (detected.actualPaid == null) out.actualPaid(legacyAmount);
            else if (!detected.actualPaid.equals(legacyAmount)) {
                out.conflict(true).resolutionReason("实付金额与旧解析器结果冲突");
            }
        }
        return out.build();
    }

    private static boolean hasCompetingNonSettlementAmounts(
            NormalizedTransaction.AmountBreakdown amounts) {
        return amounts.amountDue != null || amounts.originalAmount != null
                || amounts.discount != null || amounts.coupon != null
                || amounts.platformSubsidy != null || amounts.refund != null || amounts.fee != null;
    }

    private static boolean hasBlockingStatus(NormalizedTransaction.Status status) {
        return status == NormalizedTransaction.Status.PENDING
                || status == NormalizedTransaction.Status.PROCESSING
                || status == NormalizedTransaction.Status.FAILED
                || status == NormalizedTransaction.Status.CANCELLED
                || status == NormalizedTransaction.Status.REFUND_PENDING;
    }

    private static NormalizedTransaction.Money parseLegacyMoney(double amount, String currencyCode) {
        if (!(amount > 0d) || Double.isNaN(amount) || Double.isInfinite(amount)) return null;
        try {
            String value = BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString();
            return NormalizedTransaction.Money.parseMajor(value, currencyCode);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static NormalizedTransaction.Direction directionOf(ParsedBill bill) {
        if (bill == null) return NormalizedTransaction.Direction.UNKNOWN;
        if (bill.type == 2) return NormalizedTransaction.Direction.INTERNAL_TRANSFER;
        if (bill.type == 1) return NormalizedTransaction.Direction.INCOME;
        if (bill.type == 0) return NormalizedTransaction.Direction.EXPENSE;
        return NormalizedTransaction.Direction.UNKNOWN;
    }

    private static NormalizedTransaction.EventType eventTypeOf(
            ParsedBill bill, NormalizedTransaction.Status status, List<String> lines) {
        if (status == NormalizedTransaction.Status.REFUND_SUCCESS
                || containsAny(lines, "退款成功", "退款到账", "已退款", "钱款已退回")) {
            return NormalizedTransaction.EventType.REFUND;
        }
        if (bill == null) return NormalizedTransaction.EventType.UNKNOWN;
        // These labels carry a stronger business meaning than the generic type=2 flow code.
        if (containsAny(lines, "充值成功", "充值到账", "已充值", "充值金额")) {
            return NormalizedTransaction.EventType.TOP_UP;
        }
        if (containsAny(lines, "还款成功", "信用卡还款", "贷款还款", "分期还款", "还款金额")) {
            return NormalizedTransaction.EventType.REPAYMENT;
        }
        if (bill.type == 2 || bill.transferEvidence) {
            return containsAny(lines, "提现", "零钱提现", "提现到银行卡")
                    ? NormalizedTransaction.EventType.WITHDRAWAL
                    : NormalizedTransaction.EventType.TRANSFER;
        }
        if (bill.type == 1) return NormalizedTransaction.EventType.RECEIPT;
        if (bill.type == 0) return NormalizedTransaction.EventType.PAYMENT;
        return NormalizedTransaction.EventType.UNKNOWN;
    }

    private static NormalizedTransaction.SourceKind sourceKind(String value) {
        String source = safe(value).toLowerCase(Locale.ROOT);
        switch (source) {
            case "accessibility":
            case "a11y_custom_rule":
            case "a11y":
                return NormalizedTransaction.SourceKind.ACCESSIBILITY;
            case "xiaoai":
                return NormalizedTransaction.SourceKind.XIAOAI;
            case "notification":
                return NormalizedTransaction.SourceKind.NOTIFICATION;
            case "sms":
                return NormalizedTransaction.SourceKind.SMS;
            case "screenshot":
            case "screen_capture":
            case "ocr":
                return NormalizedTransaction.SourceKind.SCREENSHOT;
            case "shared_image":
                return NormalizedTransaction.SourceKind.SCREENSHOT;
            case "statement_import":
            case "table_import":
                return NormalizedTransaction.SourceKind.STATEMENT_IMPORT;
            case "manual":
            case "cloud_ai":
            case "voice":
            case "assistant":
                return NormalizedTransaction.SourceKind.MANUAL;
            default:
                return NormalizedTransaction.SourceKind.UNKNOWN;
        }
    }

    private static NormalizedTransaction.TimePrecision timePrecision(ParsedBill bill) {
        if (bill == null || bill.time <= 0L) return NormalizedTransaction.TimePrecision.UNKNOWN;
        switch (bill.timePrecision) {
            case TimeRules.PRECISION_DATE:
                return NormalizedTransaction.TimePrecision.DATE;
            case TimeRules.PRECISION_MINUTE:
                return NormalizedTransaction.TimePrecision.MINUTE;
            case TimeRules.PRECISION_SECOND:
                return NormalizedTransaction.TimePrecision.SECOND;
            default:
                return NormalizedTransaction.TimePrecision.UNKNOWN;
        }
    }

    private static NormalizedTransaction.InstrumentType instrumentType(String label) {
        String value = safe(label);
        if (value.contains("信用卡") || value.contains("花呗") || value.contains("白条")) {
            return NormalizedTransaction.InstrumentType.CREDIT_CARD;
        }
        if (value.contains("储蓄卡") || value.contains("借记卡")) {
            return NormalizedTransaction.InstrumentType.DEBIT_CARD;
        }
        if (value.contains("银行卡") || value.contains("银行账户")) {
            return NormalizedTransaction.InstrumentType.BANK_CARD;
        }
        if (value.contains("零钱") || value.contains("余额") || value.contains("钱包")) {
            return NormalizedTransaction.InstrumentType.BALANCE;
        }
        if (value.contains("现金")) return NormalizedTransaction.InstrumentType.CASH;
        return NormalizedTransaction.InstrumentType.UNKNOWN;
    }

    private static String extractBankName(String label) {
        String value = safe(label);
        for (String bank : BANK_NAMES) {
            if (value.contains(bank)) return bank;
        }
        return "";
    }

    private static String extractMaskedTail(String label) {
        Matcher matcher = MASKED_TAIL.matcher(safe(label));
        return matcher.find() ? matcher.group(1) : "";
    }

    private static List<String> splitLines(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        int start = 0;
        int len = raw.length();
        while (start < len) {
            int end = raw.indexOf('\n', start);
            if (end < 0) end = len;
            int sliceEnd = (end > start && raw.charAt(end - 1) == '\r') ? end - 1 : end;
            if (sliceEnd > start) {
                String t = raw.substring(start, sliceEnd).trim();
                if (!t.isEmpty()) out.add(t);
            }
            start = end + 1;
        }
        return out;
    }

    public static NormalizedTransaction fromTransactionDraft(
            com.example.budgetapp.ai.TransactionDraft draft,
            String sourceKind,
            long capturedAtMillis) {
        return fromTransactionDraft(draft, sourceKind, capturedAtMillis, "CNY");
    }

    public static NormalizedTransaction fromTransactionDraft(
            com.example.budgetapp.ai.TransactionDraft draft,
            String sourceKind,
            long capturedAtMillis,
            String currencyCode) {
        if (draft == null) return null;
        return fromRecognizedFields(
                draft.amount,
                draft.type,
                draft.merchant != null && !draft.merchant.isEmpty() ? draft.merchant : draft.note,
                draft.summary,
                draft.date,
                draft.dateExplicit ? TimeRules.PRECISION_MINUTE : TimeRules.PRECISION_NONE,
                draft.note,
                sourceKind,
                "",
                "",
                capturedAtMillis,
                draft.orderId,
                draft.transactionId,
                "", "", "", "",
                currencyCode);
    }

    /**
     * Projects a canonical {@link NormalizedTransaction} back into a legacy {@link ParsedBill}
     * exclusively for compatibility callers (such as {@link DecisionEngine}).
     */
    public static ParsedBill toLegacyParsedBill(NormalizedTransaction tx) {
        if (tx == null) return null;
        ParsedBill bill = new ParsedBill();
        NormalizedTransaction.Money settled = tx.suggestedSettlementAmount();
        if (settled != null) {
            try {
                bill.amount = Double.parseDouble(settled.toMajorString());
            } catch (RuntimeException ignored) {
            }
        }
        if (tx.direction != null) {
            switch (tx.direction) {
                case EXPENSE: bill.type = 0; break;
                case INCOME: bill.type = 1; break;
                case INTERNAL_TRANSFER: bill.type = 2; break;
                default: bill.type = -1; break;
            }
        }
        if (tx.merchant != null) {
            if (!tx.merchant.shortName.isEmpty()) bill.merchant = tx.merchant.shortName;
            else if (!tx.merchant.displayName.isEmpty()) bill.merchant = tx.merchant.displayName;
            else if (!tx.merchant.legalName.isEmpty()) bill.merchant = tx.merchant.legalName;
            else if (!tx.merchant.storeName.isEmpty()) bill.merchant = tx.merchant.storeName;
            else if (!tx.merchant.counterpartyName.isEmpty()) bill.merchant = tx.merchant.counterpartyName;
            else bill.merchant = tx.merchant.raw;
            bill.remark = !tx.remark.isEmpty() ? tx.remark : tx.merchant.productTitle;
            bill.acquirerName = tx.merchant.acquirerName;
        } else {
            bill.remark = tx.remark;
        }
        bill.sourceInstitutionName = tx.sourceInstitutionName;
        if (tx.instrument != null) {
            bill.account = tx.instrument.label;
        }
        if (tx.transactionTime != null && tx.transactionTime.epochMillis > 0L) {
            bill.time = tx.transactionTime.epochMillis;
            switch (tx.transactionTime.precision) {
                case DATE: bill.timePrecision = TimeRules.PRECISION_DATE; break;
                case MINUTE: bill.timePrecision = TimeRules.PRECISION_MINUTE; break;
                case SECOND: bill.timePrecision = TimeRules.PRECISION_SECOND; break;
                default: bill.timePrecision = TimeRules.PRECISION_NONE; break;
            }
        }
        bill.orderId = tx.orderId;
        bill.transactionId = tx.transactionId;
        bill.rawText = tx.rawText;
        return bill;
    }

    private static String findTimeLine(List<String> lines) {
        for (String line : lines) {
            if (line.contains("时间") || TIME_LINE_DATE.matcher(line).find()) return line;
        }
        return "";
    }

    private static boolean containsAny(List<String> lines, String... values) {
        if (lines == null || values == null) return false;
        for (String line : lines) {
            if (line == null) continue;
            for (String value : values) if (line.contains(value)) return true;
        }
        return false;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
