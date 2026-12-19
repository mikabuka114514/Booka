package com.example.budgetapp.util.statement;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 微信 / 支付宝官方账单导出（CSV / XLSX）解析器。
 *
 * <p>职责边界（对照《自动记账分类与防误分类架构指南》）：</p>
 * <ul>
 *   <li>按表头名定位列，不依赖固定列下标；</li>
 *   <li>识别交易状态：已关闭/失败/已全额退款直接跳过，部分退款扣减金额；</li>
 *   <li>「收/支」的 "/" 与「不计收支」记为中性（2），绝不默认按支出；</li>
 *   <li>退款类记录标记 {@link StatementRow#refund} 并跳过，禁止记为收入；</li>
 *   <li>保留交易单号/商户单号、交易对方、商品、备注与支付方式，供上层去重与分类。</li>
 * </ul>
 *
 * <p>纯 Java 实现（不依赖 Android），可直接 JVM 单测。</p>
 */
public final class WeChatAlipayStatementParser {

    private static final Pattern PARTIAL_REFUND_PATTERN =
            Pattern.compile("已退款\\s*[（(]\\s*[¥￥]?\\s*([0-9]+(?:\\.[0-9]+)?)");

    private static final Charset GB18030 = Charset.forName("GB18030");

    private static final String[] TIME_PATTERNS = {
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/M/d HH:mm:ss",
            "yyyy/M/d HH:mm",
            "yyyy年M月d日 HH:mm:ss",
            "yyyy年M月d日 HH:mm"
    };

    private WeChatAlipayStatementParser() {
    }

    /** 解析微信支付账单（.csv / .xlsx / 官方 .zip，按文件内容自动识别）。 */
    public static List<StatementRow> parseWeChat(byte[] data, String fileName) throws IOException {
        return parseWeChat(data, fileName, null);
    }

    /** 解析微信支付账单；官方 ZIP 需要解密时传入解压密码。 */
    public static List<StatementRow> parseWeChat(byte[] data, String fileName, String password) throws IOException {
        return parse(data, fileName, "wechat", password);
    }

    /** 解析支付宝账单（.csv / .xlsx / 官方 .zip，按文件内容自动识别）。 */
    public static List<StatementRow> parseAlipay(byte[] data, String fileName) throws IOException {
        return parseAlipay(data, fileName, null);
    }

    /** 解析支付宝账单；官方 ZIP 需要解密时传入解压密码。 */
    public static List<StatementRow> parseAlipay(byte[] data, String fileName, String password) throws IOException {
        return parse(data, fileName, "alipay", password);
    }

    private static List<StatementRow> parse(byte[] data, String fileName, String source, String password) throws IOException {
        if (data == null || data.length == 0) return new ArrayList<>();
        // 官方「账单流水文件 / 流水证明」是 ZIP 包一层 CSV（多为加密压缩包），
        // xlsx 同样以 ZIP 魔数开头，必须先排除，否则会把工作簿当成压缩包解。
        if (StatementArchive.isZip(data) && !StatementArchive.looksLikeXlsx(data)) {
            byte[] csv = StatementArchive.extractCsv(data, password);
            return parseTable(parseCsvTable(decodeCsv(csv)), source);
        }
        List<List<String>> table = isExcel(data, fileName)
                ? readExcelTable(data)
                : parseCsvTable(decodeCsv(data));
        return parseTable(table, source);
    }

    /** 按内容魔数判断是否为 Excel（xlsx = ZIP，xls = OLE2）。 */
    public static boolean isExcel(byte[] data, String fileName) {
        if (data != null && data.length >= 4) {
            if (data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4) return true;
            if ((data[0] & 0xFF) == 0xD0 && (data[1] & 0xFF) == 0xCF
                    && (data[2] & 0xFF) == 0x11 && (data[3] & 0xFF) == 0xE0) return true;
        }
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".xlsx") || lower.endsWith(".xls");
    }

    /**
     * CSV 编码探测：UTF-8 BOM → UTF-8（严格解码，失败回退 GB18030）。
     * 微信导出为 UTF-8（带 BOM），支付宝导出多为 GBK/GB18030。
     */
    public static String decodeCsv(byte[] data) {
        if (data == null || data.length == 0) return "";
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, StandardCharsets.UTF_8);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(data, GB18030);
        }
    }

    /** 解析 CSV 文本为二维表，支持带引号字段中的逗号与换行。 */
    public static List<List<String>> parseCsvTable(String text) {
        List<List<String>> rows = new ArrayList<>();
        if (text == null || text.isEmpty()) return rows;
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < len && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    private static List<List<String>> readExcelTable(byte[] data) throws IOException {
        try (ByteArrayInputStream in = new ByteArrayInputStream(data);
             Workbook workbook = WorkbookFactory.create(in)) {
            if (workbook.getNumberOfSheets() <= 0) return new ArrayList<>();
            Sheet sheet = workbook.getSheetAt(0);
            List<List<String>> table = new ArrayList<>();
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
            for (Row row : sheet) {
                if (row == null) continue;
                int last = row.getLastCellNum();
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < Math.max(0, last); c++) {
                    Cell cell = row.getCell(c);
                    cells.add(cellText(cell, dateFormat));
                }
                table.add(cells);
            }
            return table;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("无法解析 Excel 账单文件: " + e.getMessage(), e);
        }
    }

    private static String cellText(Cell cell, SimpleDateFormat dateFormat) {
        if (cell == null) return "";
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        switch (type) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    Date d = cell.getDateCellValue();
                    return d == null ? "" : dateFormat.format(d);
                }
                double v = cell.getNumericCellValue();
                if (v == Math.rint(v) && !Double.isInfinite(v)) {
                    return String.valueOf((long) v);
                }
                return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return "";
        }
    }

    private static List<StatementRow> parseTable(List<List<String>> table, String source) {
        List<StatementRow> out = new ArrayList<>();
        int headerRow = findHeaderRow(table);
        if (headerRow < 0) return out;
        Columns cols = Columns.from(table.get(headerRow));
        if (cols.time < 0 || cols.amount < 0) return out;

        for (int r = headerRow + 1; r < table.size(); r++) {
            List<String> raw = table.get(r);
            if (raw == null || raw.isEmpty()) continue;
            String timeText = safeCell(raw, cols.time);
            long dateMillis = parseTimeCell(timeText);
            if (dateMillis <= 0) continue; // 分隔线 / 汇总行 / 说明行

            double amount = parseAmount(safeCell(raw, cols.amount));
            if (amount <= 0d) continue;

            StatementRow row = new StatementRow();
            row.source = source;
            row.dateMillis = dateMillis;
            row.amount = amount;
            row.platformType = safeCell(raw, cols.platformType);
            row.counterparty = safeCell(raw, cols.counterparty);
            row.goods = safeCell(raw, cols.goods);
            row.paymentMethod = safeCell(raw, cols.payment);
            row.status = safeCell(raw, cols.status);
            row.orderId = safeCell(raw, cols.orderId);
            row.merchantOrderId = safeCell(raw, cols.merchantOrderId);
            row.remark = safeCell(raw, cols.remark);
            row.direction = parseDirection(safeCell(raw, cols.direction));

            if (row.direction < 0) {
                row.skip = true;
                row.skipReason = "收/支方向无法识别";
                out.add(row);
                continue;
            }

            applyStatus(row);
            if (isRefundRow(row)) {
                row.refund = true;
                if (!row.skip) {
                    row.skip = true;
                    row.skipReason = "退款记录（不计收入，待冲销原支出）";
                }
            }
            out.add(row);
        }
        return out;
    }

    private static int findHeaderRow(List<List<String>> table) {
        int limit = Math.min(table.size(), 80);
        for (int r = 0; r < limit; r++) {
            List<String> row = table.get(r);
            if (row == null) continue;
            boolean hasTime = false, hasAmount = false, hasDirection = false;
            for (String cell : row) {
                String h = normHeader(cell);
                if (isTimeHeader(h)) hasTime = true;
                if (h.contains("收/支") || h.equals("收支") || h.contains("收支类型")) hasDirection = true;
                if (h.contains("金额") && !isNonAmountHeader(h)) hasAmount = true;
            }
            if (hasTime && hasAmount && hasDirection) return r;
        }
        return -1;
    }

    private static String normHeader(String raw) {
        if (raw == null) return "";
        return raw.replace("\uFEFF", "").replace("\u00A0", " ")
                .replace(" ", "").replace("\t", "").replace("\n", "").replace("\r", "").trim();
    }

    /** 时间列名：微信「交易时间」、支付宝「交易创建时间 / 付款时间」及通用账单的「时间 / 日期」。 */
    private static boolean isTimeHeader(String h) {
        return h.contains("交易时间") || h.equals("交易创建时间") || h.equals("付款时间")
                || h.equals("时间") || h.equals("交易日期") || h.equals("日期");
    }

    private static boolean isNonAmountHeader(String h) {
        return h.contains("退款") || h.contains("优惠") || h.contains("原价")
                || h.contains("收入") || h.contains("支出") || h.contains("手续费") || h.contains("服务费");
    }

    private static final class Columns {
        int time = -1;
        int direction = -1;
        int amount = -1;
        int platformType = -1;
        int counterparty = -1;
        int goods = -1;
        int payment = -1;
        int status = -1;
        int orderId = -1;
        int merchantOrderId = -1;
        int remark = -1;

        static Columns from(List<String> header) {
            Columns c = new Columns();
            if (header == null) return c;
            for (int i = 0; i < header.size(); i++) {
                String h = normHeader(header.get(i));
                if (h.isEmpty()) continue;
                if (c.time < 0 && isTimeHeader(h)) {
                    c.time = i;
                } else if (c.direction < 0 && (h.contains("收/支") || h.equals("收支") || h.contains("收支类型"))) {
                    c.direction = i;
                } else if (c.platformType < 0 && (h.contains("交易类型") || h.contains("交易分类") || h.equals("类型"))) {
                    c.platformType = i;
                } else if (c.counterparty < 0 && (h.contains("交易对方") || h.contains("商户名称")
                        || h.contains("收款方") || h.equals("对方户名"))) {
                    c.counterparty = i;
                } else if (c.goods < 0 && (h.contains("商品说明") || h.contains("商品名称")
                        || h.equals("商品") || h.equals("商品信息") || h.equals("交易说明"))) {
                    c.goods = i;
                } else if (c.amount < 0 && h.contains("金额") && !isNonAmountHeader(h)) {
                    c.amount = i;
                } else if (c.payment < 0 && (h.contains("支付方式") || h.contains("付款方式"))) {
                    c.payment = i;
                } else if (c.status < 0 && (h.contains("当前状态") || h.contains("交易状态") || h.equals("状态"))) {
                    c.status = i;
                } else if (c.merchantOrderId < 0 && (h.contains("商户单号") || h.contains("商家订单号"))) {
                    c.merchantOrderId = i;
                } else if (c.orderId < 0 && (h.equals("交易号")
                        || (h.contains("交易") && (h.contains("单号") || h.contains("订单号")))
                        || h.equals("订单号"))) {
                    c.orderId = i;
                } else if (c.remark < 0 && h.equals("备注")) {
                    c.remark = i;
                }
            }
            return c;
        }
    }

    /** 解析「收/支」列：支出=0，收入=1，"/" 或 "不计收支"=2（中性），其余=-1。 */
    static int parseDirection(String raw) {
        if (raw == null) return -1;
        String s = raw.trim();
        if (s.isEmpty()) return -1;
        if ("支出".equals(s) || "expense".equalsIgnoreCase(s)) return 0;
        if ("收入".equals(s) || "income".equalsIgnoreCase(s)) return 1;
        if ("/".equals(s) || s.contains("不计收支") || "中性".equals(s)) return 2;
        return -1;
    }

    private static void applyStatus(StatementRow row) {
        String status = row.status == null ? "" : row.status.trim();
        if (status.isEmpty()) return;
        if (containsAny(status, "已关闭", "交易关闭", "已撤销", "交易撤销", "已取消", "交易取消",
                "失败", "等待付款", "待付款", "等待支付", "未付款")) {
            row.skip = true;
            row.skipReason = "状态:" + status;
            return;
        }
        if (status.contains("全额退款")) {
            row.skip = true;
            row.skipReason = "已全额退款";
            return;
        }
        if (status.contains("已退款")) {
            double refunded = extractRefundedAmount(status);
            if (refunded > 0d) {
                row.amount = round2(row.amount - refunded);
                row.remark = appendRemark(row.remark, "已扣减退款 ¥" + formatAmount(refunded));
                if (row.amount <= 0.005d) {
                    row.amount = 0d;
                    row.skip = true;
                    row.skipReason = "已全额退款";
                }
            } else {
                // 只有「已退款」而没有金额：保守按全额退款处理，避免把已退回的支出继续记账
                row.skip = true;
                row.skipReason = "已退款";
            }
        }
    }

    private static double extractRefundedAmount(String status) {
        Matcher m = PARTIAL_REFUND_PATTERN.matcher(status);
        if (!m.find()) return 0d;
        try {
            return Double.parseDouble(m.group(1));
        } catch (Exception e) {
            return 0d;
        }
    }

    private static boolean isRefundRow(StatementRow row) {
        if ("已退款".equals(row.skipReason) || "已全额退款".equals(row.skipReason)) return true;
        String type = row.platformType == null ? "" : row.platformType;
        String status = row.status == null ? "" : row.status;
        String goods = row.goods == null ? "" : row.goods;
        // 部分退款的原始支出行：金额已扣减为净额，保留为正常支出，不算退款记录
        if (row.direction == 0 && extractRefundedAmount(status) > 0d && !status.contains("全额退款")) {
            return false;
        }
        if (type.contains("退款")) return true;
        if (status.contains("退款成功") || status.contains("已退款")) return true;
        return row.direction == 1 && goods.contains("退款");
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) return true;
        }
        return false;
    }

    /** 解析时间单元格：先按日期字符串解析；失败时兼容 Excel 序列号（单元格未套日期样式时 POI 读到的是 45xxx.xxx）。 */
    private static long parseTimeCell(String raw) {
        long ms = parseTime(raw);
        if (ms > 0) return ms;
        if (raw == null) return -1L;
        try {
            double serial = Double.parseDouble(raw.trim());
            if (serial > 20000d && serial < 80000d) {
                Date d = DateUtil.getJavaDate(serial);
                if (d != null) return d.getTime();
            }
        } catch (Exception ignored) {
            // not a serial date
        }
        return -1L;
    }

    static long parseTime(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim();
        if (s.isEmpty()) return -1L;
        for (String pattern : TIME_PATTERNS) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.CHINA);
                sdf.setLenient(false);
                Date date = sdf.parse(s);
                if (date != null) return date.getTime();
            } catch (ParseException ignored) {
                // try next pattern
            }
        }
        return -1L;
    }

    static double parseAmount(String raw) {
        if (raw == null) return 0d;
        String s = raw.trim().replace("¥", "").replace("￥", "")
                .replace(",", "").replace("，", "").replace(" ", "");
        if (s.startsWith("+")) s = s.substring(1);
        if (s.isEmpty()) return 0d;
        try {
            return Math.abs(Double.parseDouble(s));
        } catch (NumberFormatException e) {
            return 0d;
        }
    }

    private static String safeCell(List<String> row, int index) {
        if (row == null || index < 0 || index >= row.size()) return "";
        String v = row.get(index);
        return v == null ? "" : v.trim();
    }

    private static String appendRemark(String remark, String extra) {
        if (remark == null || remark.trim().isEmpty()) return extra;
        return remark.trim() + "；" + extra;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String formatAmount(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}