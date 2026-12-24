package com.example.budgetapp.util.autotrack;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

/**
 * V2 normalized transaction envelope.
 *
 * <p>This model is deliberately independent of Android UI and persistence APIs. Channel
 * parsers provide evidence; resolvers populate the semantic fields; the realtime confirmation
 * gate decides whether a candidate may be shown to the user. This class never writes to the
 * ledger and never infers a paid amount from an original price, discount, or amount-due field.</p>
 */
public final class NormalizedTransaction {

    public enum SourceKind {
        ACCESSIBILITY, NOTIFICATION, SMS, XIAOAI, SCREENSHOT,
        STATEMENT_IMPORT, MANUAL, UNKNOWN
    }

    public enum EventType {
        PAYMENT, RECEIPT, REFUND, TRANSFER, WITHDRAWAL, TOP_UP, REPAYMENT, UNKNOWN
    }

    public enum Status {
        SUCCESS, PENDING, PROCESSING, FAILED, CANCELLED,
        REFUND_SUCCESS, REFUND_PENDING, UNKNOWN
    }

    public enum Direction {
        EXPENSE, INCOME, INTERNAL_TRANSFER, UNKNOWN
    }

    public enum AmountRole {
        ACTUAL_PAID, ACTUAL_RECEIVED, AMOUNT_DUE, ORIGINAL,
        DISCOUNT, COUPON, PLATFORM_SUBSIDY, REFUND, FEE, UNKNOWN
    }

    public enum TimePrecision {
        UNKNOWN, DATE, MINUTE, SECOND
    }

    public enum InstrumentType {
        WALLET, BALANCE, BANK_CARD, CREDIT_CARD, DEBIT_CARD,
        CASH, OTHER, UNKNOWN
    }

    /** Integer minor-unit money value. The sign is represented by transaction direction. */
    public static final class Money {
        private final long minorUnits;
        private final String currencyCode;
        private final int fractionDigits;

        private Money(long minorUnits, String currencyCode, int fractionDigits) {
            if (minorUnits < 0L) throw new IllegalArgumentException("Money magnitude must not be negative");
            this.minorUnits = minorUnits;
            this.currencyCode = currencyCode;
            this.fractionDigits = fractionDigits;
        }

        public static Money ofMinorUnits(long minorUnits, String currencyCode) {
            String code = normalizeCurrency(currencyCode);
            return new Money(minorUnits, code, fractionDigitsFor(code));
        }

        /**
         * Parses a major-unit decimal string without rounding. Invalid precision is rejected
         * instead of silently rounding a payment amount.
         */
        public static Money parseMajor(String raw, String currencyCode) {
            if (raw == null) throw new IllegalArgumentException("Amount is null");
            if (raw.length() > 64) throw new IllegalArgumentException("Amount string too long");
            StringBuilder sb = new StringBuilder(raw.length());
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if (c == '￥' || c == '¥' || c == '$' || c == ',' || c == '，'
                        || c == '元' || c == '円' || Character.isWhitespace(c)) {
                    continue;
                }
                if (c == 'e' || c == 'E') {
                    throw new IllegalArgumentException("Scientific notation is not allowed: " + raw);
                }
                sb.append(c);
            }
            String value = sb.toString();
            if (value.isEmpty()) throw new IllegalArgumentException("Amount is empty");
            String code = normalizeCurrency(currencyCode);
            int digits = fractionDigitsFor(code);
            try {
                BigDecimal major = new BigDecimal(value).setScale(digits, RoundingMode.UNNECESSARY);
                long minor = major.movePointRight(digits).longValueExact();
                return new Money(minor, code, digits);
            } catch (ArithmeticException | NumberFormatException e) {
                throw new IllegalArgumentException("Invalid amount or unsupported precision: " + raw, e);
            }
        }

        public long getMinorUnits() { return minorUnits; }
        public String getCurrencyCode() { return currencyCode; }

        public String toMajorString() {
            return BigDecimal.valueOf(minorUnits, fractionDigits).setScale(fractionDigits).toPlainString();
        }

        private static String normalizeCurrency(String raw) {
            String code = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
            return code.isEmpty() ? "CNY" : code;
        }

        private static int fractionDigitsFor(String code) {
            try {
                int digits = Currency.getInstance(code).getDefaultFractionDigits();
                if (digits >= 0 && digits <= 3) return digits;
            } catch (IllegalArgumentException ignored) {
            }
            throw new IllegalArgumentException("Unsupported currency code: " + code);
        }

        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Money)) return false;
            Money that = (Money) other;
            return minorUnits == that.minorUnits && currencyCode.equals(that.currencyCode);
        }

        @Override public int hashCode() {
            int result = Long.hashCode(minorUnits);
            return 31 * result + currencyCode.hashCode();
        }

        @Override public String toString() {
            return currencyCode + " " + toMajorString();
        }
    }

    /** One raw amount observation with its role and origin preserved. */
    public static final class AmountEvidence {
        public final Money value;
        public final AmountRole role;
        public final String rawLabel;
        public final String rawText;
        public final String source;
        public final int lineIndex;
        public final double confidence;
        public final String exclusionReason;

        public AmountEvidence(Money value, AmountRole role, String rawLabel, String rawText,
                              String source, int lineIndex, double confidence,
                              String exclusionReason) {
            this.value = value;
            this.role = role == null ? AmountRole.UNKNOWN : role;
            this.rawLabel = safe(rawLabel);
            this.rawText = safe(rawText);
            this.source = safe(source);
            this.lineIndex = lineIndex;
            this.confidence = clampConfidence(confidence);
            this.exclusionReason = safe(exclusionReason);
        }

        private static double clampConfidence(double value) {
            if (Double.isNaN(value) || Double.isInfinite(value)) return 0d;
            return Math.max(0d, Math.min(1d, value));
        }
    }

    /**
     * Amount roles remain separate. In particular, amountDue/original/discount never populate
     * actualPaid implicitly.
     */
    public static final class AmountBreakdown {
        public final Money actualPaid;
        public final Money actualReceived;
        public final Money amountDue;
        public final Money originalAmount;
        public final Money discount;
        public final Money coupon;
        public final Money platformSubsidy;
        public final Money refund;
        public final Money fee;
        public final boolean conflict;
        public final String resolutionReason;
        public final List<AmountEvidence> evidence;

        private AmountBreakdown(Builder b) {
            actualPaid = b.actualPaid;
            actualReceived = b.actualReceived;
            amountDue = b.amountDue;
            originalAmount = b.originalAmount;
            discount = b.discount;
            coupon = b.coupon;
            platformSubsidy = b.platformSubsidy;
            refund = b.refund;
            fee = b.fee;
            conflict = b.conflict;
            resolutionReason = safe(b.resolutionReason);
            evidence = Collections.unmodifiableList(new ArrayList<>(b.evidence));
        }

        public boolean hasActualPaid() { return isPositive(actualPaid); }
        public boolean hasActualReceived() { return isPositive(actualReceived); }
        public boolean hasRefund() { return isPositive(refund); }

        public static Builder builder() { return new Builder(); }

        public static final class Builder {
            private Money actualPaid;
            private Money actualReceived;
            private Money amountDue;
            private Money originalAmount;
            private Money discount;
            private Money coupon;
            private Money platformSubsidy;
            private Money refund;
            private Money fee;
            private boolean conflict;
            private String resolutionReason = "";
            private final List<AmountEvidence> evidence = new ArrayList<>();

            public Builder actualPaid(Money value) { actualPaid = value; return this; }
            public Builder actualReceived(Money value) { actualReceived = value; return this; }
            public Builder amountDue(Money value) { amountDue = value; return this; }
            public Builder originalAmount(Money value) { originalAmount = value; return this; }
            public Builder discount(Money value) { discount = value; return this; }
            public Builder coupon(Money value) { coupon = value; return this; }
            public Builder platformSubsidy(Money value) { platformSubsidy = value; return this; }
            public Builder refund(Money value) { refund = value; return this; }
            public Builder fee(Money value) { fee = value; return this; }
            public Builder conflict(boolean value) { conflict = value; return this; }
            public Builder resolutionReason(String value) { resolutionReason = value; return this; }
            public Builder addEvidence(AmountEvidence value) {
                if (value != null) evidence.add(value);
                return this;
            }
            public Builder evidence(List<AmountEvidence> values) {
                evidence.clear();
                if (values != null) for (AmountEvidence value : values) addEvidence(value);
                return this;
            }
            public AmountBreakdown build() { return new AmountBreakdown(this); }
        }
    }

    /** Merchant, store, legal entity, product and payment provider are separate identities. */
    public static final class MerchantIdentity {
        public final String raw;
        public final String shortName;
        public final String displayName;
        public final String legalName;
        public final String storeName;
        public final String counterpartyName;
        public final String productTitle;
        public final String pageTitle;
        public final String paymentProvider;
        public final String acquirerName;

        public MerchantIdentity(String raw, String shortName, String displayName,
                                String legalName, String storeName, String counterpartyName,
                                String productTitle, String pageTitle, String paymentProvider,
                                String acquirerName) {
            this.raw = safe(raw);
            this.shortName = safe(shortName);
            this.displayName = safe(displayName);
            this.legalName = safe(legalName);
            this.storeName = safe(storeName);
            this.counterpartyName = safe(counterpartyName);
            this.productTitle = safe(productTitle);
            this.pageTitle = safe(pageTitle);
            this.paymentProvider = safe(paymentProvider);
            this.acquirerName = safe(acquirerName);
        }

        public static MerchantIdentity empty() {
            return new MerchantIdentity("", "", "", "", "", "", "", "", "", "");
        }
    }

    /** Payment instrument/provider fields must not be confused with merchant identity. */
    public static final class PaymentInstrument {
        public final InstrumentType type;
        public final String label;
        public final String provider;
        public final String bankName;
        public final String maskedTail;

        public PaymentInstrument(InstrumentType type, String label, String provider,
                                 String bankName, String maskedTail) {
            this.type = type == null ? InstrumentType.UNKNOWN : type;
            this.label = safe(label);
            this.provider = safe(provider);
            this.bankName = safe(bankName);
            this.maskedTail = safe(maskedTail);
        }

        public static PaymentInstrument empty() {
            return new PaymentInstrument(InstrumentType.UNKNOWN, "", "", "", "");
        }
    }

    /** Transaction time is independent of event capture time. */
    public static final class TransactionTime {
        public final long epochMillis;
        public final TimePrecision precision;
        public final String rawText;

        public TransactionTime(long epochMillis, TimePrecision precision, String rawText) {
            this.epochMillis = epochMillis > 0L ? epochMillis : -1L;
            this.precision = precision == null ? TimePrecision.UNKNOWN : precision;
            this.rawText = safe(rawText);
        }

        public static TransactionTime unknown() {
            return new TransactionTime(-1L, TimePrecision.UNKNOWN, "");
        }

        public boolean isExplicit() {
            return epochMillis > 0L && precision != TimePrecision.UNKNOWN;
        }
    }

    public final SourceKind sourceKind;
    public final String sourcePackage;
    public final String sourceLabel;
    /** Issuing/source institution (for example the bank that sent an SMS), not the merchant or acquirer. */
    public final String sourceInstitutionName;
    public final String channelId;
    public final String transactionId;
    public final String orderId;
    public final long capturedAtMillis;
    public final EventType eventType;
    public final Status status;
    public final Direction direction;
    public final AmountBreakdown amounts;
    public final MerchantIdentity merchant;
    public final PaymentInstrument instrument;
    public final TransactionTime transactionTime;
    public final String categoryHint;
    public final String subCategoryHint;
    public final String remark;
    public final boolean excludeFromStats;
    public final boolean excludeFromBudget;
    public final boolean refundInflow;
    public final String rawText;

    private NormalizedTransaction(Builder b) {
        sourceKind = b.sourceKind;
        sourcePackage = safe(b.sourcePackage);
        sourceLabel = safe(b.sourceLabel);
        sourceInstitutionName = safe(b.sourceInstitutionName);
        channelId = safe(b.channelId);
        transactionId = safe(b.transactionId);
        orderId = safe(b.orderId);
        capturedAtMillis = b.capturedAtMillis;
        eventType = b.eventType;
        status = b.status;
        direction = b.direction;
        amounts = b.amounts;
        merchant = b.merchant;
        instrument = b.instrument;
        transactionTime = b.transactionTime;
        categoryHint = safe(b.categoryHint);
        subCategoryHint = safe(b.subCategoryHint);
        remark = safe(b.remark);
        excludeFromStats = b.excludeFromStats;
        excludeFromBudget = b.excludeFromBudget;
        refundInflow = b.refundInflow;
        rawText = safe(b.rawText);
    }

    /** A live/unknown source always requires confirmation. Only explicit user-initiated flows are non-realtime. */
    public boolean requiresRealtimeConfirmation() {
        return sourceKind != SourceKind.STATEMENT_IMPORT && sourceKind != SourceKind.MANUAL;
    }

    /**
     * Known non-terminal or failed outcomes must never produce a live confirmation candidate.
     * UNKNOWN is deliberately not blocked: trusted SMS/templates may omit a success phrase and
     * still need a human review rather than being silently discarded.
     */
    public boolean blocksConfirmationByStatus() {
        return status == Status.PENDING
                || status == Status.PROCESSING
                || status == Status.FAILED
                || status == Status.CANCELLED
                || status == Status.REFUND_PENDING;
    }

    /** Returns true only for a terminal transaction with an explicit matching settlement amount. */
    public boolean isReadyForUserConfirmation() {
        if (status != Status.SUCCESS && status != Status.REFUND_SUCCESS) return false;
        if (direction == Direction.UNKNOWN || amounts.conflict) return false;
        switch (eventType) {
            case RECEIPT: return amounts.hasActualReceived();
            case REFUND: return amounts.hasRefund();
            case PAYMENT:
            case TRANSFER:
            case WITHDRAWAL:
            case TOP_UP:
            case REPAYMENT:
                return amounts.hasActualPaid();
            default:
                return false;
        }
    }

    /**
     * Returns the best semantically labeled settlement amount for a confirmation suggestion.
     * This is only a candidate: callers must still surface {@link AmountBreakdown#conflict}
     * and let the user review it before saving.
     */
    public Money suggestedSettlementAmount() {
        switch (eventType) {
            case RECEIPT:
                return amounts.actualReceived;
            case REFUND:
                return amounts.refund;
            case PAYMENT:
            case TRANSFER:
            case WITHDRAWAL:
            case TOP_UP:
            case REPAYMENT:
                return amounts.actualPaid;
            default:
                return null;
        }
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private SourceKind sourceKind = SourceKind.UNKNOWN;
        private String sourcePackage = "";
        private String sourceLabel = "";
        private String sourceInstitutionName = "";
        private String channelId = "";
        private String transactionId = "";
        private String orderId = "";
        private long capturedAtMillis = -1L;
        private EventType eventType = EventType.UNKNOWN;
        private Status status = Status.UNKNOWN;
        private Direction direction = Direction.UNKNOWN;
        private AmountBreakdown amounts = AmountBreakdown.builder().build();
        private MerchantIdentity merchant = MerchantIdentity.empty();
        private PaymentInstrument instrument = PaymentInstrument.empty();
        private TransactionTime transactionTime = TransactionTime.unknown();
        private String categoryHint = "";
        private String subCategoryHint = "";
        private String remark = "";
        private boolean excludeFromStats;
        private boolean excludeFromBudget;
        private boolean refundInflow;
        private String rawText = "";

        public Builder sourceKind(SourceKind value) { sourceKind = value == null ? SourceKind.UNKNOWN : value; return this; }
        public Builder sourcePackage(String value) { sourcePackage = value; return this; }
        public Builder sourceLabel(String value) { sourceLabel = value; return this; }
        public Builder sourceInstitutionName(String value) { sourceInstitutionName = value; return this; }
        public Builder channelId(String value) { channelId = value; return this; }
        public Builder transactionId(String value) { transactionId = value; return this; }
        public Builder orderId(String value) { orderId = value; return this; }
        public Builder capturedAtMillis(long value) { capturedAtMillis = value; return this; }
        public Builder eventType(EventType value) { eventType = value == null ? EventType.UNKNOWN : value; return this; }
        public Builder status(Status value) { status = value == null ? Status.UNKNOWN : value; return this; }
        public Builder direction(Direction value) { direction = value == null ? Direction.UNKNOWN : value; return this; }
        public Builder amounts(AmountBreakdown value) { amounts = value == null ? AmountBreakdown.builder().build() : value; return this; }
        public Builder merchant(MerchantIdentity value) { merchant = value == null ? MerchantIdentity.empty() : value; return this; }
        public Builder instrument(PaymentInstrument value) { instrument = value == null ? PaymentInstrument.empty() : value; return this; }
        public Builder transactionTime(TransactionTime value) { transactionTime = value == null ? TransactionTime.unknown() : value; return this; }
        public Builder categoryHint(String value) { categoryHint = value; return this; }
        public Builder subCategoryHint(String value) { subCategoryHint = value; return this; }
        public Builder remark(String value) { remark = value; return this; }
        public Builder excludeFromStats(boolean value) { excludeFromStats = value; return this; }
        public Builder excludeFromBudget(boolean value) { excludeFromBudget = value; return this; }
        public Builder refundInflow(boolean value) { refundInflow = value; return this; }
        public Builder rawText(String value) { rawText = value; return this; }

        public NormalizedTransaction build() { return new NormalizedTransaction(this); }
    }

    private static boolean isPositive(Money money) {
        return money != null && money.getMinorUnits() > 0L;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
