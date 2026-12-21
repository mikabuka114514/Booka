package com.example.budgetapp.importbatch;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.budgetapp.database.Transaction;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 银行流水 PDF 解析器。
 *
 * <p>支持：
 * <ul>
 *   <li>电子版 PDF 文本抽取（基于 PDFBox-Android，按视觉坐标排序保留表格行结构）</li>
 *   <li>加密 PDF 解密（区分需要密码 / 密码错误）</li>
 *   <li>常见银行识别与通用表格行回退：招行、工行、建行、农行、中行、交行、邮储、中信、兴业、浦发、光大、民生、平安、广发</li>
 *   <li>扫描件/图片版 PDF 检测并给出提示</li>
 * </ul>
 * </p>
 *
 * <p>注意：纯解析层 {@link #parseLines(List, String)} 不依赖 Android 运行时，可直接用于单元测试。
 * 导入落库请由调用方走 {@code BackupManager.importBackupDataToDb(context, data, deduplicate, sourceInfo)}。</p>
 */
public final class BankStatementPdfParser {

    private static volatile boolean pdfBoxInitialized = false;

    private static final String DATE_TOKEN = "(\\d{4}[-/年]\\d{1,2}[-/月]\\d{1,2}日?|\\d{8})";

    /** 直接以日期开头，或短卡片/序号前缀之后的日期；可选时间 HH:mm(:ss) 或银行常见的 HHmmss。 */
    private static final Pattern LEADING_DATE_PATTERN = Pattern.compile(
            "^\\s*" + DATE_TOKEN + "(?:\\s+(\\d{1,2}:\\d{2}(?::\\d{2})?|\\d{6}))?\\s+(.*)$"
    );

    /**
     * 行内首个日期；带分隔符的日期允许紧贴卡号（如 6200...2030/04/03），
     * 8 位紧凑日期仍要求数字边界，避免从长卡号/流水号中截出伪日期。
     */
    private static final Pattern ANY_DATE_PATTERN = Pattern.compile(
            "(?:\\d{4}[-/年]\\d{1,2}[-/月]\\d{1,2}日?|(?<!\\d)\\d{8}(?!\\d))"
    );

    /** 行首到日期之间允许出现的前缀（如民生银行视觉排序把“卡 6200...”与日期粘在一起）。 */
    private static final Pattern ROW_PREFIX_PATTERN = Pattern.compile(
            "^(?:(?:CNY|RMB|HKD|USD|EUR|JPY|GBP|AUD|CAD|SGD)\\s+)?"
                    + "[\\s\\d*Xx#\\-卡号序号凭证账号]{0,24}$",
            Pattern.CASE_INSENSITIVE
    );

    /** 序号 + 摘要前缀（如建行：1 支付机构提现 20260821 3.76 3.76 ...）。 */
    private static final Pattern SEQ_SUMMARY_PREFIX_PATTERN = Pattern.compile(
            "^\\d{1,6}\\s+([\\u4e00-\\u9fa5A-Za-z（）()·/\\-]{1,16})\\s+$"
    );

    /** 跨行折断的“序号 + 摘要”前半行（如建行：74 数字人民币兑）。 */
    private static final Pattern WRAPPED_SEQ_SUMMARY_HEAD = Pattern.compile(
            "^\\d{1,6}\\s+[\\u4e00-\\u9fa5A-Za-z（）()·/\\-]{2,14}$"
    );

    /** 独立一行的日期（如工行跨行拆分的 2026-09-01）。 */
    private static final Pattern STANDALONE_DATE_PATTERN = Pattern.compile(
            "^\\s*(\\d{4}[-/年]\\d{1,2}[-/月]\\d{1,2}日?|\\d{8})\\s*$"
    );

    /** 匹配金额（支持千分位、正负号、-¥前缀、括号负数、尾随负号、两位小数）。 */
    private static final Pattern AMOUNT_PATTERN = Pattern.compile(
            "(?<![\\d.])(\\([\\d,]+\\.\\d{2}\\)|[+-]?[¥￥]?\\d{1,3}(?:,\\d{3})*\\.\\d{2}-?|[+-]?[¥￥]?\\d+\\.\\d{2}-?)(?![\\d.])"
    );

    /** 匹配疑似长交易单号/流水号（10位以上纯数字或字母数字混合编号），不写入 remark。 */
    private static final Pattern ORDER_NO_PATTERN = Pattern.compile(
            "\\b[A-Za-z0-9]{12,}\\b"
    );

    /** 匹配卡号/账号尾号。 */
    private static final Pattern ACCOUNT_TAIL_PATTERN = Pattern.compile(
            "(?:账号|帐号|账户|卡号|尾号)(?:/卡号)?[：:\\s]*[\\d*Xx-]*(\\d{4})(?!\\d)"
    );

    /** 跳过的表头/页脚/汇总行关键词。 */
    private static final String[] SKIP_LINE_KEYWORDS = {
            "合计", "小计", "总计", "期初余额", "期末余额", "本期合计", "本页小计",
            "打印时间", "交易日期", "记账日期", "业务摘要", "对方户名", "对方账号",
            "联机余额", "交易金额", "发生额", "收入金额", "支出金额", "币种",
            "温馨提示", "客服电话", "重要提示", "电子印章", "验真码", "流水号"
    };

    /** 带日期但本质是期初/期末余额的汇总行（繁体、英文一并处理，避免把余额当交易额）。 */
    private static final String[] BALANCE_SUMMARY_KEYWORDS = {
            "承上结余", "承上結餘", "承前结余", "承前結餘", "上月结余", "上月結餘",
            "上期结余", "上期結餘", "期初结余", "期初結餘", "期末结余", "期末結餘",
            "户口结余", "戶口結餘", "账户结余", "賬戶結餘", "账户余额结转", "結轉下期"
    };

    private static final Pattern PAGE_MARKER_PATTERN = Pattern.compile(
            "^\\s*(?:第\\s*\\d+\\s*页.*|\\d+\\s*/\\s*\\d+\\s*)$"
    );

    /** 非交易行中的标题/正文抬头候选，用于避免把交易摘要里的“支付宝”等商户词当成发卡行。 */
    private static final Pattern TITLE_EVIDENCE_PATTERN = Pattern.compile(
            "(银行|銀行|信用卡|借记卡|借記卡|对账单|對賬單|流水|月结单|月結單|结单|結單|回单|回單|交易明细|交易明細|Statement|Alipay|WeChat)",
            Pattern.CASE_INSENSITIVE
    );

    /** 第三方支付/代收结算渠道关键词，用于跨渠道 ±1 天弱特征去重。 */
    private static final String[] SETTLEMENT_CHANNEL_KEYWORDS = {
            "支付宝", "财付通", "微信", "银联", "网联", "网银", "快捷支付",
            "云闪付", "美团", "抖音", "京东支付", "拼多多", "拉卡拉", "通联"
    };

    private static final long ONE_DAY_MILLIS = 24L * 60L * 60L * 1000L;

    /** 跨渠道结算去重结果。 */
    public static final class DedupeResult {
        @NonNull public final List<Transaction> kept;
        @NonNull public final List<Transaction> skipped;

        public DedupeResult(@NonNull List<Transaction> kept, @NonNull List<Transaction> skipped) {
            this.kept = kept;
            this.skipped = skipped;
        }
    }

    /**
     * 过滤疑似与已有第三方支付渠道账单重复的银行结算流水。
     * 判定条件：收支方向一致 + 金额误差 <= 0.01 + 时间差 <= ±1 天 + 至少一侧含第三方支付渠道词。
     */
    @NonNull
    public static DedupeResult filterSettlementDuplicates(
            @NonNull List<Transaction> candidates,
            @NonNull List<Transaction> existingTransactions
    ) {
        List<Transaction> kept = new ArrayList<>();
        List<Transaction> skipped = new ArrayList<>();
        if (candidates.isEmpty() || existingTransactions.isEmpty()) {
            kept.addAll(candidates);
            return new DedupeResult(kept, skipped);
        }

        boolean[] matchedExisting = new boolean[existingTransactions.size()];
        for (Transaction candidate : candidates) {
            boolean candidateHasChannel = hasSettlementKeyword(candidate);
            boolean duplicate = false;
            for (int i = 0; i < existingTransactions.size(); i++) {
                if (matchedExisting[i]) {
                    continue;
                }
                Transaction existing = existingTransactions.get(i);
                if (existing == null) {
                    continue;
                }
                if (candidate.type != existing.type) {
                    continue;
                }
                if (Math.abs(candidate.amount - existing.amount) > 0.01) {
                    continue;
                }
                if (Math.abs(candidate.date - existing.date) > ONE_DAY_MILLIS) {
                    continue;
                }
                if (!candidateHasChannel && !hasSettlementKeyword(existing)) {
                    continue;
                }
                matchedExisting[i] = true;
                duplicate = true;
                break;
            }
            if (duplicate) {
                skipped.add(candidate);
            } else {
                kept.add(candidate);
            }
        }
        return new DedupeResult(kept, skipped);
    }

    private static boolean hasSettlementKeyword(@NonNull Transaction tx) {
        String text = (tx.note == null ? "" : tx.note) + " " + (tx.remark == null ? "" : tx.remark);
        for (String kw : SETTLEMENT_CHANNEL_KEYWORDS) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private BankStatementPdfParser() {
    }

    /** 解析状态。 */
    public enum Status {
        OK,
        PASSWORD_REQUIRED,
        WRONG_PASSWORD,
        SCANNED_OR_EMPTY,
        ERROR
    }

    /** 解析结果。 */
    public static final class ParseResult {
        @NonNull public final Status status;
        @NonNull public final String bankName;
        @NonNull public final String accountHint;
        @NonNull public final String accountHolderName;
        @NonNull public final String currencySymbol;
        @NonNull public final List<Transaction> transactions;
        public final int skippedLines;
        @NonNull public final List<String> warnings;
        @Nullable public final String errorMessage;

        public ParseResult(
                @NonNull Status status,
                @NonNull String bankName,
                @NonNull String accountHint,
                @NonNull String currencySymbol,
                @NonNull List<Transaction> transactions,
                int skippedLines,
                @NonNull List<String> warnings,
                @Nullable String errorMessage
        ) {
            this(status, bankName, accountHint, "", currencySymbol,
                    transactions, skippedLines, warnings, errorMessage);
        }

        public ParseResult(
                @NonNull Status status,
                @NonNull String bankName,
                @NonNull String accountHint,
                @NonNull String accountHolderName,
                @NonNull String currencySymbol,
                @NonNull List<Transaction> transactions,
                int skippedLines,
                @NonNull List<String> warnings,
                @Nullable String errorMessage
        ) {
            this.status = status;
            this.bankName = bankName;
            this.accountHint = accountHint;
            this.accountHolderName = accountHolderName;
            this.currencySymbol = currencySymbol;
            this.transactions = transactions;
            this.skippedLines = skippedLines;
            this.warnings = warnings;
            this.errorMessage = errorMessage;
        }

        public static ParseResult error(@NonNull Status status, @NonNull String message) {
            return new ParseResult(status, "未知银行", "", "¥",
                    new ArrayList<>(), 0, new ArrayList<>(), message);
        }

        public boolean isSuccess() {
            return status == Status.OK;
        }
    }

    /**
     * 从 PDF 输入流解析银行流水（需在后台线程调用）。
     */
    @NonNull
    public static ParseResult parsePdf(
            @NonNull Context context,
            @NonNull InputStream inputStream,
            @Nullable String fileName,
            @Nullable String password
    ) {
        ensurePdfBoxInit(context);
        PDDocument document = null;
        try {
            if (password != null && !password.isEmpty()) {
                document = PDDocument.load(inputStream, password);
            } else {
                document = PDDocument.load(inputStream);
            }

            int pageCount = document.getNumberOfPages();
            if (pageCount <= 0) {
                return ParseResult.error(Status.SCANNED_OR_EMPTY, "PDF 没有可读取的页面");
            }

            String safeName = fileName == null ? "" : fileName;
            String text = extractText(document, true);
            String alternateText = null;
            boolean alternateExtracted = false;
            if (text == null || text.trim().length() < 20) {
                // 个别生成器的视觉坐标会打乱文字，内容流顺序反而可读；先尝试另一种顺序。
                alternateText = extractText(document, false);
                alternateExtracted = true;
                if (alternateText != null && alternateText.trim().length()
                        > (text == null ? 0 : text.trim().length())) {
                    text = alternateText;
                }
            }

            if (text == null || text.trim().length() < 20) {
                return ParseResult.error(Status.SCANNED_OR_EMPTY,
                        "该 PDF 疑似扫描件/图片版，未提取到可选中文字");
            }

            ParseResult result = parseLines(Arrays.asList(text.split("\\r?\\n")), safeName);
            // 民生银行等“按 top 定位”的 PDF：按视觉坐标排序只解析出 1 笔，按内容流顺序则可还原 9 笔。
            // 仅在主结果交易较少时做二次抽取，并用严格更多交易的结果替换，避免增加普通 PDF 的解析开销。
            if (result.status == Status.OK && result.transactions.size() < 5) {
                if (!alternateExtracted) {
                    alternateText = extractText(document, false);
                }
                if (alternateText != null && alternateText.trim().length() >= 20 && !alternateText.equals(text)) {
                    ParseResult alternateResult = parseLines(Arrays.asList(alternateText.split("\\r?\\n")), safeName);
                    result = choosePreferredResult(result, alternateResult);
                }
            }
            return result;
        } catch (InvalidPasswordException e) {
            if (password == null || password.isEmpty()) {
                return ParseResult.error(Status.PASSWORD_REQUIRED, "该 PDF 已加密，请输入打开密码");
            } else {
                return ParseResult.error(Status.WRONG_PASSWORD, "PDF 密码错误，请重试");
            }
        } catch (IOException e) {
            return ParseResult.error(Status.ERROR, "读取 PDF 失败：" + e.getMessage());
        } catch (Throwable t) {
            return ParseResult.error(Status.ERROR,
                    "解析 PDF 异常（" + t.getClass().getSimpleName() + "）：" + t.getMessage());
        } finally {
            if (document != null) {
                try {
                    document.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void ensurePdfBoxInit(@NonNull Context context) {
        if (!pdfBoxInitialized) {
            synchronized (BankStatementPdfParser.class) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.getApplicationContext());
                    pdfBoxInitialized = true;
                }
            }
        }
    }

    @Nullable
    private static String extractText(@NonNull PDDocument document, boolean sortByPosition) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(sortByPosition);
        stripper.setLineSeparator("\n");
        return stripper.getText(document);
    }

    /** 两种抽取顺序的择优规则：只有状态正常且交易数严格更多的备选结果才替换主结果。 */
    @NonNull
    static ParseResult choosePreferredResult(@NonNull ParseResult primary, @Nullable ParseResult alternate) {
        if (primary.status == Status.OK && alternate != null && alternate.status == Status.OK
                && alternate.transactions.size() > primary.transactions.size()) {
            return alternate;
        }
        return primary;
    }

    /**
     * 纯文本行解析入口（便于单元测试与 OCR 文本复用）。
     */
    @NonNull
    public static ParseResult parseLines(@NonNull List<String> lines, @Nullable String fileName) {
        if (lines.isEmpty()) {
            return ParseResult.error(Status.SCANNED_OR_EMPTY, "未提取到任何文本行");
        }

        StringBuilder titleSample = new StringBuilder();
        StringBuilder titleEvidence = new StringBuilder();
        StringBuilder headerSample = new StringBuilder();
        int nonEmptyCount = 0;
        boolean seenDateLine = false;
        for (int i = 0; i < Math.min(lines.size(), 40); i++) {
            String l = lines.get(i);
            headerSample.append(l).append('\n');
            if (l != null) {
                String normalized = l.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
                if (!normalized.isEmpty() && !matchesRowDate(normalized)
                        && !STANDALONE_DATE_PATTERN.matcher(normalized).matches()
                        && !AMOUNT_PATTERN.matcher(normalized).find()
                        && TITLE_EVIDENCE_PATTERN.matcher(normalized).find()) {
                    titleEvidence.append(normalized).append('\n');
                }
            }
            if (!seenDateLine && l != null && !l.trim().isEmpty()) {
                String trimmed = l.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
                if (matchesRowDate(trimmed)
                        || STANDALONE_DATE_PATTERN.matcher(trimmed).matches()) {
                    seenDateLine = true;
                } else if (nonEmptyCount < 2) {
                    titleSample.append(trimmed).append('\n');
                    nonEmptyCount++;
                }
            }
        }
        String sampleText = headerSample.toString();
        String titleText = titleSample.toString();
        String upperSample = sampleText.toUpperCase(Locale.ROOT);
        boolean isCreditCard = titleText.contains("信用卡")
                || sampleText.contains("信用卡对账单") || sampleText.contains("信用卡账单")
                || sampleText.contains("信用卡月结单") || sampleText.contains("信用卡月結單")
                || sampleText.contains("信用卡电子账单") || sampleText.contains("龙卡信用卡")
                || upperSample.contains("CREDIT CARD STATEMENT")
                || upperSample.contains("CREDIT CARD MONTHLY STATEMENT")
                // 中信信用卡等：账单正文没有统一标题，但“最低还款额 + 到期还款日/本期应还款”是可靠语义。
                || (sampleText.contains("最低还款额")
                && (sampleText.contains("本期应还款") || sampleText.contains("到期还款日")));
        String bankName = detectBankName(titleText + "\n" + titleEvidence, fileName == null ? "" : fileName);
        if ("银行流水".equals(bankName)) {
            // 正文里可能出现“支付宝/财付通”交易对手；平台账单只在标题明确时按平台识别，
            // 正文回退只用于补充缺失的银行名。
            bankName = detectBankName(sampleText, fileName == null ? "" : fileName, false);
        }
        String accountHint = detectAccountTail(sampleText, bankName);
        String accountHolderName = BankStatementRuleClassifier.extractAccountHolderName(sampleText);
        String currencySymbol = detectCurrencySymbol(sampleText);

        List<Transaction> transactions = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        int skipped = 0;
        Transaction lastTx = null;
        boolean lastTxCanReclassifyUnsigned = false;

        for (int idx = 0; idx < lines.size(); idx++) {
            String rawLine = lines.get(idx);
            if (rawLine == null) {
                continue;
            }
            String line = rawLine.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
            if (line.isEmpty()) {
                continue;
            }
            if (shouldSkipLine(line)) {
                skipped++;
                continue;
            }

            // 工行跨页排版常见：日期单独占一行，时间和金额在下一行
            if (STANDALONE_DATE_PATTERN.matcher(line).matches() && idx + 1 < lines.size()) {
                String nextRaw = lines.get(idx + 1);
                if (nextRaw != null) {
                    String nextLine = nextRaw.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
                    if (!nextLine.isEmpty() && !shouldSkipLine(nextLine)) {
                        line = line + " " + nextLine;
                        idx++;
                    }
                }
            }

            // 建行跨行摘要：如 "74 数字人民币兑" + "出 20260921 -20.00 ..."
            if (WRAPPED_SEQ_SUMMARY_HEAD.matcher(line).matches() && idx + 1 < lines.size()) {
                String nextRaw = lines.get(idx + 1);
                if (nextRaw != null) {
                    String nextLine = nextRaw.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
                    if (!nextLine.isEmpty() && !shouldSkipLine(nextLine)
                            && nextLine.matches("^[\\u4e00-\\u9fa5A-Za-z]{1,6}\\s+\\d{8}\\s+.*$")) {
                        line = line + nextLine;
                        idx++;
                    }
                }
            }

            RowMatch row = matchRowDate(line);
            if (row == null) {
                // 多行换行摘要拼接到上一笔交易的 note/remark 中
                if (lastTx != null && isContinuationLine(line)) {
                    String extra = cleanRemarkText(line);
                    if (!extra.isEmpty()) {
                        lastTx.remark = (lastTx.remark == null || lastTx.remark.isEmpty())
                                ? extra
                                : (lastTx.remark + " " + extra);
                        // 银行常把“退款/汇入”等方向关键词折到下一行；仅对原本无正负号的金额重判，
                        // 已有负号/括号负数的行仍以金额符号为准，避免把“退款失败”等误改成收入。
                        if (lastTxCanReclassifyUnsigned) {
                            String directionText = (lastTx.note == null ? "" : lastTx.note) + " " + extra;
                            int inferred = inferTypeFromRow(directionText,
                                    new AmountToken(lastTx.amount, "", 0, 0), bankName, isCreditCard);
                            if (inferred != lastTx.type) {
                                lastTx.type = inferred;
                                lastTx.category = inferred == 1 ? "其他收入" : "其他支出";
                            }
                        }
                    }
                } else {
                    skipped++;
                }
                continue;
            }

            String dateStr = row.dateStr;
            String timeStr = row.timeStr;
            String rest = row.rest;
            if (rest == null || rest.trim().isEmpty()) {
                skipped++;
                continue;
            }

            // 农行等长名称换行：本行含日期但无金额，下一行含金额时合并
            if (!AMOUNT_PATTERN.matcher(rest).find() && idx + 1 < lines.size()) {
                String nextRaw = lines.get(idx + 1);
                if (nextRaw != null) {
                    String nextLine = nextRaw.replace('\u00A0', ' ').replace('\u3000', ' ').trim();
                    if (!nextLine.isEmpty() && !matchesRowDate(nextLine)
                            && !STANDALONE_DATE_PATTERN.matcher(nextLine).matches()
                            && AMOUNT_PATTERN.matcher(nextLine).find()) {
                        rest = rest.trim() + " " + nextLine;
                        idx++;
                    }
                }
            }

            long timestamp = parseDateTimeMillis(dateStr, timeStr);
            if (timestamp <= 0) {
                skipped++;
                continue;
            }

            ParsedRow parsedRow = parseRowRemainder(rest.trim(), timestamp, bankName, accountHint, currencySymbol, isCreditCard);
            if (parsedRow != null) {
                transactions.add(parsedRow.transaction);
                lastTx = parsedRow.transaction;
                lastTxCanReclassifyUnsigned = parsedRow.canReclassifyUnsigned;
            } else {
                skipped++;
            }
        }

        if (transactions.isEmpty()) {
            warnings.add("未识别出有效的银行流水记录，请确认是否为标准电子版银行流水 PDF");
        }

        return new ParseResult(
                Status.OK,
                bankName,
                accountHint,
                accountHolderName,
                currencySymbol,
                transactions,
                skipped,
                warnings,
                null
        );
    }

    @NonNull
    static String detectBankName(@NonNull String text, @NonNull String fileName) {
        return detectBankName(text, fileName, true);
    }

    @NonNull
    private static String detectBankName(@NonNull String text, @NonNull String fileName, boolean allowPlatforms) {
        String combined = text + " " + fileName;
        String upper = combined.toUpperCase(Locale.ROOT);
        String[][] banks = {
                {"支付宝", "支付宝", "ALIPAY"},
                {"微信支付", "微信支付", "财付通", "WECHAT"},
                {"民生银行", "民生银行", "CMBC"},
                {"招商银行", "招商银行", "CMB", "招行"},
                {"工商银行", "工商银行", "ICBC", "工行"},
                {"建设银行", "建设银行", "CCB", "建行"},
                {"农业银行", "农业银行", "ABC", "农行"},
                {"交通银行", "交通银行", "BOCOM", "交行"},
                {"中国银行", "中国银行", "BOC", "中行"},
                {"邮储银行", "邮储银行", "邮政储蓄", "PSBC"},
                {"中信银行", "中信银行", "CITIC"},
                {"兴业银行", "兴业银行", "CIB"},
                {"浦发银行", "浦发银行", "浦东发展", "SPDB"},
                {"光大银行", "光大银行", "CEB"},
                {"平安银行", "平安银行", "PAB"},
                {"广发银行", "广发银行", "CGB"},
                {"微众银行", "微众银行", "WEBANK"},
                {"汇丰银行", "汇丰", "HSBC"}
        };
        // 第一轮：优先匹配中文全称/简称，避免英文缩写子串误判
        for (int bankIndex = 0; bankIndex < banks.length; bankIndex++) {
            if (!allowPlatforms && bankIndex < 2) {
                continue;
            }
            String[] entry = banks[bankIndex];
            for (int i = 1; i < entry.length; i++) {
                String token = entry[i];
                if (!token.matches("[A-Za-z]+") && combined.contains(token)) {
                    return entry[0];
                }
            }
        }
        // 第二轮：英文缩写按字母边界匹配（如 cmb_real.pdf 命中 CMB，RECEIVE 不误撞 CEB）
        for (int bankIndex = 0; bankIndex < banks.length; bankIndex++) {
            if (!allowPlatforms && bankIndex < 2) {
                continue;
            }
            String[] entry = banks[bankIndex];
            for (int i = 1; i < entry.length; i++) {
                String token = entry[i];
                if (token.matches("[A-Za-z]+")) {
                    Pattern p = Pattern.compile("(?<![A-Z])" + Pattern.quote(token.toUpperCase(Locale.ROOT)) + "(?![A-Z])");
                    if (p.matcher(upper).find()) {
                        return entry[0];
                    }
                }
            }
        }
        return "银行流水";
    }

    @NonNull
    static String detectAccountTail(@NonNull String text, @NonNull String bankName) {
        Matcher m = ACCOUNT_TAIL_PATTERN.matcher(text);
        if (m.find()) {
            String tail = m.group(1);
            return bankName + "(" + tail + ")";
        }
        return bankName;
    }

    @NonNull
    static String detectCurrencySymbol(@NonNull String text) {
        String upper = text.toUpperCase(Locale.ROOT);
        int cny = countOccurrences(upper, "CNY") + countOccurrences(upper, "RMB")
                + countOccurrences(text, "人民币") + countOccurrences(text, "人民幣")
                + countOccurrences(text, "¥") + countOccurrences(text, "￥");
        int hkd = countOccurrences(upper, "HKD") + countOccurrences(upper, "HK$")
                + countOccurrences(text, "港币") + countOccurrences(text, "港元");
        int usd = countOccurrences(upper, "USD") + countOccurrences(upper, "US$")
                + countOccurrences(text, "美元")
                + Math.max(0, countOccurrences(text, "$") - countOccurrences(upper, "HK$")
                - countOccurrences(upper, "US$"));
        int eur = countOccurrences(upper, "EUR") + countOccurrences(text, "€")
                + countOccurrences(text, "欧元");
        int jpy = countOccurrences(upper, "JPY") + countOccurrences(text, "日元");

        // 多币种月结单常在账户列表里顺带出现“美元/港元”；取全文出现次数最多的币种，
        // 而不是像旧逻辑那样只要出现 USD 就把整份人民币流水标成美元。
        String best = "¥";
        int bestCount = Math.max(cny, jpy);
        if (hkd > bestCount) {
            best = "HK$";
            bestCount = hkd;
        }
        if (usd > bestCount) {
            best = "$";
            bestCount = usd;
        }
        if (eur > bestCount) {
            best = "€";
        }
        return best;
    }

    private static int countOccurrences(@NonNull String text, @NonNull String token) {
        if (token.isEmpty()) {
            return 0;
        }
        int count = 0;
        int from = 0;
        while (true) {
            int hit = text.indexOf(token, from);
            if (hit < 0) {
                return count;
            }
            count++;
            from = hit + token.length();
        }
    }

    private static boolean matchesRowDate(@NonNull String line) {
        return matchRowDate(line) != null;
    }

    /**
     * 解析交易行开头的日期与可选时间。先匹配行首日期，保证“交易日期 + 入账日期”两列时取交易日期；
     * 行首不是日期时，仅允许“卡/账号片段 + 序号”这类短前缀后再出现日期。
     */
    @Nullable
    private static RowMatch matchRowDate(@NonNull String line) {
        Matcher matcher = LEADING_DATE_PATTERN.matcher(line);
        if (!matcher.matches()) {
            Matcher any = ANY_DATE_PATTERN.matcher(line);
            if (!any.find()) {
                return null;
            }
            String prefix = line.substring(0, any.start());
            String summaryPrefix = null;
            if (!ROW_PREFIX_PATTERN.matcher(prefix).matches()) {
                Matcher seqSummary = SEQ_SUMMARY_PREFIX_PATTERN.matcher(prefix);
                if (!seqSummary.matches()) {
                    return null;
                }
                summaryPrefix = seqSummary.group(1);
            }
            matcher = LEADING_DATE_PATTERN.matcher(line.substring(any.start()));
            if (!matcher.matches()) {
                return null;
            }
            String time = matcher.group(2);
            String rest = matcher.group(3);
            if (time != null && time.matches("\\d{6}")) {
                int hh = Integer.parseInt(time.substring(0, 2));
                int mm = Integer.parseInt(time.substring(2, 4));
                int ss = Integer.parseInt(time.substring(4, 6));
                if (hh <= 23 && mm <= 59 && ss <= 59) {
                    time = String.format(Locale.ROOT, "%02d:%02d:%02d", hh, mm, ss);
                } else {
                    rest = time + " " + rest;
                    time = null;
                }
            }
            if (summaryPrefix != null && !summaryPrefix.isEmpty()) {
                rest = summaryPrefix + " " + rest;
            }
            return new RowMatch(matcher.group(1), time, rest);
        }
        String time = matcher.group(2);
        String rest = matcher.group(3);
        if (time != null && time.matches("\\d{6}")) {
            int hh = Integer.parseInt(time.substring(0, 2));
            int mm = Integer.parseInt(time.substring(2, 4));
            int ss = Integer.parseInt(time.substring(4, 6));
            if (hh <= 23 && mm <= 59 && ss <= 59) {
                time = String.format(Locale.ROOT, "%02d:%02d:%02d", hh, mm, ss);
            } else {
                // 六位数字并非合法时间（如验证码/流水号），还原到交易描述中。
                rest = time + " " + rest;
                time = null;
            }
        }
        return new RowMatch(matcher.group(1), time, rest);
    }

    private static boolean shouldSkipLine(@NonNull String line) {
        if (PAGE_MARKER_PATTERN.matcher(line).matches()
                || isBalanceSummaryLine(line)
                || line.matches("^[-—_=*\\s]+(?:END)?[-—_=*\\s]*$")) {
            return true;
        }
        // 如果行首就是交易日期，通常不是表头，交给行解析处理
        if (matchesRowDate(line)) {
            return false;
        }
        for (String kw : SKIP_LINE_KEYWORDS) {
            if (line.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBalanceSummaryLine(@NonNull String line) {
        String compact = line.replaceAll("\\s+", "");
        for (String kw : BALANCE_SUMMARY_KEYWORDS) {
            if (compact.contains(kw)) {
                return true;
            }
        }
        String upper = line.toUpperCase(Locale.ROOT);
        return upper.matches(".*\\b(?:BALANCE\\s+B/F|B/F\\s+BALANCE|OPENING\\s+BALANCE"
                + "|CLOSING\\s+BALANCE|PREVIOUS\\s+BALANCE|ENDING\\s+BALANCE|C/F\\s+BALANCE)\\b.*");
    }

    private static boolean isContinuationLine(@NonNull String line) {
        if (line.length() > 60) {
            return false;
        }
        // 含金额或纯数字大概率不是上一行的摘要续行
        if (AMOUNT_PATTERN.matcher(line).find()) {
            return false;
        }
        return !line.matches("^[\\d\\s/:-]+$");
    }

    @Nullable
    private static ParsedRow parseRowRemainder(
            @NonNull String rest,
            long timestamp,
            @NonNull String bankName,
            @NonNull String accountHint,
            @NonNull String currencySymbol,
            boolean isCreditCard
    ) {
        List<AmountToken> amounts = new ArrayList<>();
        Matcher am = AMOUNT_PATTERN.matcher(rest);
        while (am.find()) {
            String raw = am.group(0);
            boolean bracketNegative = raw.startsWith("(") && raw.endsWith(")");
            boolean trailingMinus = raw.endsWith("-");
            String numPart = raw
                    .replace("(", "")
                    .replace(")", "")
                    .replace("¥", "")
                    .replace("￥", "")
                    .replace(",", "")
                    .replace("+", "");
            if (bracketNegative || trailingMinus) {
                if (trailingMinus) {
                    numPart = numPart.substring(0, numPart.length() - 1);
                }
                if (!numPart.startsWith("-")) {
                    numPart = "-" + numPart;
                }
            }
            try {
                double val = Double.parseDouble(numPart);
                amounts.add(new AmountToken(val, raw, am.start(), am.end()));
            } catch (NumberFormatException ignored) {
            }
        }

        if (amounts.isEmpty()) {
            return null;
        }

        // 常见格式：
        // 1) [摘要/商户] [交易金额] [账户余额]  -> 取第一个金额为交易金额
        // 2) [支出] [收入] [余额]             -> 常见 3 列，非 0 金额为准（若无符号且含 0.00）
        AmountToken txAmountToken = amounts.get(0);
        int type = inferTypeFromRow(rest, txAmountToken, bankName, isCreditCard);
        double absAmount = Math.abs(txAmountToken.value);

        // 若前 2 个金额中第一个是无符号的 0.00 且有至少 2 个金额，优先取非 0 的那个（如“存入/支出/结余”表）。
        // 带正负号的 +0.00 / -0.00 是真实零金额流水（如农行“利息税 +0.00 本次余额”），禁止误取第二列余额。
        boolean firstIsSignedZero = txAmountToken.raw.startsWith("+") || txAmountToken.raw.startsWith("-");
        if (absAmount < 0.0001 && !firstIsSignedZero && amounts.size() >= 2) {
            AmountToken second = amounts.get(1);
            if (Math.abs(second.value) >= 0.0001) {
                txAmountToken = second;
                absAmount = Math.abs(second.value);
                type = inferTypeFromRow(rest, second, bankName, isCreditCard);
                // 许多“存入/支出/结余”表第一列为 0.00；若描述没有明确方向，沿用旧启发式：
                // 首个 0.00、第二个正数通常落在收入/存入列。明确写“支取/支出”等则以上述语义为准。
                if (type == 0 && !isCreditCard && second.value > 0 && !hasExplicitDirectionKeyword(rest)) {
                    type = 1;
                }
            }
        }

        if (absAmount < 0.0001) {
            return null;
        }

        // 跳过信用卡账单汇总行（如 "2026-11-15 2026-12-05 ¥ -1,165.65 $ 22.99"）
        if (rest.contains("¥") && rest.contains("$")) {
            return null;
        }

        // 提取描述文本（剥离金额与长单号）
        String desc = stripAmountsAndCurrency(rest, amounts);
        desc = cleanRemarkText(desc);

        Transaction tx = new Transaction();
        tx.date = timestamp;
        tx.type = type;
        tx.amount = absAmount;
        tx.currencySymbol = currencySymbol;
        tx.category = type == 1 ? "其他收入" : "其他支出";
        tx.note = desc.isEmpty() ? bankName : (desc.length() > 30 ? desc.substring(0, 30) : desc);
        tx.remark = buildRemark(desc, accountHint);
        tx.isSettled = true;
        boolean canReclassifyUnsigned = !isCreditCard && txAmountToken.value > 0
                && !txAmountToken.raw.startsWith("+")
                && !hasExplicitDirectionKeyword(rest);
        return new ParsedRow(tx, canReclassifyUnsigned);
    }

    private static boolean hasExplicitDirectionKeyword(@NonNull String rest) {
        return rest.contains("借") || rest.contains("贷") || rest.contains("支出")
                || rest.contains("收入") || rest.contains("消费") || rest.contains("扣款")
                || rest.contains("手续费") || rest.contains("工资") || rest.contains("退款")
                || rest.contains("结息") || rest.contains("利息") || rest.contains("汇入")
                || rest.contains("入息") || rest.contains("返现") || rest.contains("收款")
                || rest.contains("转入") || rest.contains("转出") || rest.contains("还款")
                || rest.contains("支取") || rest.contains("取现") || rest.contains("取款");
    }

    private static int inferTypeFromRow(@NonNull String rest, @NonNull AmountToken token, @NonNull String bankName, boolean isCreditCard) {
        if (isCreditCard) {
            // 信用卡账单语义与借记卡相反：正数=消费(支出 0)，负数=还款/退款(收入 1)
            if (token.value < 0 || token.raw.startsWith("-")) {
                return 1;
            }
            if (rest.contains("还款") || rest.contains("退款") || rest.contains("退回")) {
                return 1;
            }
            return 0;
        }
        if (token.value < 0 || token.raw.startsWith("-")) {
            return 0; // 支出
        }
        if (token.raw.startsWith("+")) {
            return 1; // 收入
        }
        if (rest.contains("退货") || rest.contains("退款") || rest.contains("退回") || rest.contains("返款")) {
            return 1;
        }
        if (rest.contains("借") || rest.contains("支出") || rest.contains("消费")
                || rest.contains("扣款") || rest.contains("手续费") || rest.contains("支取")
                || rest.contains("取现") || rest.contains("取款")) {
            return 0;
        }
        if (rest.contains("贷") || rest.contains("收入") || rest.contains("存现")
                || rest.contains("现金存入") || rest.contains("存入") || rest.contains("入账")
                || rest.contains("网联收款") || rest.contains("银联代付") || rest.contains("代理付款")
                || rest.contains("提现") || rest.contains("红包") || rest.contains("工资")
                || rest.contains("薪资") || rest.contains("结息") || rest.contains("利息")
                || rest.contains("汇入") || rest.contains("汇兑") || rest.contains("兑回")
                || rest.contains("赎回") || rest.contains("入息") || rest.contains("返现")
                || rest.contains("收款") || rest.contains("其他款项")) {
            return 1;
        }
        // 招商银行、中国银行交易流水：支出固定带负号，无符号正数即为收入/转入活期
        if (("招商银行".equals(bankName) || "中国银行".equals(bankName)) && token.value > 0) {
            return 1;
        }
        if (rest.contains("转出")) {
            return 0;
        }
        if (rest.contains("转入")) {
            return 1;
        }
        return 0; // 默认按支出处理，预演时可由用户核对调整
    }

    @NonNull
    private static String stripAmountsAndCurrency(@NonNull String rest, @NonNull List<AmountToken> amounts) {
        StringBuilder sb = new StringBuilder(rest);
        // 从后往前删除，避免索引偏移
        for (int i = amounts.size() - 1; i >= 0; i--) {
            AmountToken t = amounts.get(i);
            sb.replace(t.start, t.end, " ");
        }
        return sb.toString()
                .replaceAll("\\b(?:CNY|RMB|USD|EUR|HKD|JPY)\\b", " ")
                .replaceAll("[借贷]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    @NonNull
    private static String cleanRemarkText(@NonNull String text) {
        String cleaned = ORDER_NO_PATTERN.matcher(text).replaceAll(" ");
        cleaned = cleaned.replaceAll("-{3,}", " ");
        return cleaned.replaceAll("\\s+", " ").trim();
    }

    @NonNull
    private static String buildRemark(@NonNull String desc, @NonNull String accountHint) {
        if (desc.isEmpty()) {
            return accountHint;
        }
        return accountHint.isEmpty() ? desc : (desc + " [" + accountHint + "]");
    }

    static long parseDateTimeMillis(@NonNull String dateStr, @Nullable String timeStr) {
        String normalizedDate = dateStr
                .replace('年', '-')
                .replace('月', '-')
                .replace("日", "")
                .replace('/', '-');
        if (normalizedDate.matches("\\d{8}")) {
            normalizedDate = normalizedDate.substring(0, 4) + "-"
                    + normalizedDate.substring(4, 6) + "-"
                    + normalizedDate.substring(6, 8);
        }

        String dateTime = (timeStr != null && !timeStr.isEmpty())
                ? normalizedDate + " " + (timeStr.length() == 5 ? timeStr + ":00" : timeStr)
                : normalizedDate + " 12:00:00";

        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-M-d HH:mm:ss", Locale.ROOT);
        fmt.setLenient(false);
        try {
            Date parsed = fmt.parse(dateTime);
            return parsed == null ? 0L : parsed.getTime();
        } catch (Exception e) {
            return 0L;
        }
    }

    private static final class AmountToken {
        final double value;
        final String raw;
        final int start;
        final int end;

        AmountToken(double value, String raw, int start, int end) {
            this.value = value;
            this.raw = raw;
            this.start = start;
            this.end = end;
        }
    }

    private static final class RowMatch {
        final String dateStr;
        @Nullable final String timeStr;
        final String rest;

        RowMatch(String dateStr, @Nullable String timeStr, String rest) {
            this.dateStr = dateStr;
            this.timeStr = timeStr;
            this.rest = rest;
        }
    }

    private static final class ParsedRow {
        final Transaction transaction;
        final boolean canReclassifyUnsigned;

        ParsedRow(Transaction transaction, boolean canReclassifyUnsigned) {
            this.transaction = transaction;
            this.canReclassifyUnsigned = canReclassifyUnsigned;
        }
    }
}
