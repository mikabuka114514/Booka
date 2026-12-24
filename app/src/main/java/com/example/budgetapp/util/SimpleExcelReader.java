package com.example.budgetapp.util;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import jxl.Cell;
import jxl.CellType;
import jxl.DateCell;
import jxl.NumberCell;
import jxl.Sheet;
import jxl.Workbook;
import jxl.WorkbookSettings;

/**
 * 轻量级 Excel 读取器（替代 Apache POI）：
 * - .xlsx (OOXML ZIP)：基于 JDK/Android 均内置的 ZipInputStream + SAXParser 零依赖解析，支持 JVM 单测；
 * - .xls  (OLE2 BIFF8)：基于轻量 jxl (~700 KB) 解析。
 *
 * 支持多工作表（按索引或名称获取）、共享字符串（含富文本）、inlineStr、公式缓存值、日期样式与稀疏空列对齐。
 */
public final class SimpleExcelReader {

    private static final int MAX_ENTRY_BYTES = 32 * 1024 * 1024;
    private static final String DATE_TIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private SimpleExcelReader() {
    }

    public static final class SheetData {
        public final String name;
        public final List<List<String>> rows;

        public SheetData(String name, List<List<String>> rows) {
            this.name = name == null ? "" : name;
            this.rows = rows == null ? new ArrayList<>() : rows;
        }
    }

    public static final class WorkbookData {
        public final List<SheetData> sheets;

        public WorkbookData(List<SheetData> sheets) {
            this.sheets = sheets == null ? new ArrayList<>() : sheets;
        }

        public int getSheetCount() {
            return sheets.size();
        }

        public SheetData getSheetAt(int index) {
            if (index < 0 || index >= sheets.size()) return null;
            return sheets.get(index);
        }

        public SheetData getSheet(String name) {
            if (name == null) return null;
            for (SheetData s : sheets) {
                if (name.equals(s.name)) return s;
            }
            return null;
        }
    }

    public static WorkbookData read(InputStream in) throws Exception {
        if (in == null) {
            throw new IOException("Empty input stream");
        }
        return read(readAllBytes(in));
    }

    public static WorkbookData read(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length < 4) {
            throw new IOException("File too small to be an Excel workbook");
        }
        // ZIP / OOXML (.xlsx): 50 4B
        if (bytes[0] == 0x50 && bytes[1] == 0x4B) {
            return readXlsx(bytes);
        }
        // OLE2 Compound Document (.xls): D0 CF 11 E0
        if ((bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
                && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0) {
            return readXls(bytes);
        }
        throw new IOException("Unsupported Excel file signature");
    }

    /** 将 Excel 1900 日期序列号转为本地时区 Date（兼容 POI DateUtil.getJavaDate）。 */
    public static Date excelSerialToDate(double serial) {
        int wholeDays = (int) Math.floor(serial);
        int millisInDay = (int) Math.round((serial - wholeDays) * 86_400_000.0);
        int startYear = 1900;
        int dayAdjust = -1;
        if (wholeDays < 61) {
            // 1900 闰年 bug 修正（61 之前无虚构的 2 月 29 日）
            dayAdjust = 0;
        }
        Calendar cal = Calendar.getInstance();
        cal.set(startYear, Calendar.JANUARY, wholeDays + dayAdjust, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, millisInDay);
        return cal.getTime();
    }

    /** 将 Date 转为 Excel 1900 日期序列号（与 excelSerialToDate 互逆）。 */
    public static double dateToExcelSerial(Date date) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        Calendar base = Calendar.getInstance();
        base.set(1900, Calendar.JANUARY, 1, 0, 0, 0);
        base.set(Calendar.MILLISECOND, 0);

        long diffUtcMs = (cal.getTimeInMillis() + cal.get(Calendar.ZONE_OFFSET) + cal.get(Calendar.DST_OFFSET))
                - (base.getTimeInMillis() + base.get(Calendar.ZONE_OFFSET) + base.get(Calendar.DST_OFFSET));
        double days = diffUtcMs / 86_400_000.0 + 1.0;
        if (days >= 60.0) {
            days += 1.0; // Excel 虚构 1900-02-29
        }
        return days;
    }

    // =========================================================================
    // .xls (jxl)
    // =========================================================================

    private static WorkbookData readXls(byte[] bytes) throws Exception {
        WorkbookSettings settings = new WorkbookSettings();
        settings.setSuppressWarnings(true);
        Workbook workbook = null;
        try {
            workbook = Workbook.getWorkbook(new ByteArrayInputStream(bytes), settings);
            SimpleDateFormat dateFmt = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.CHINA);
            List<SheetData> outSheets = new ArrayList<>();
            for (Sheet sheet : workbook.getSheets()) {
                if (sheet == null) continue;
                int rowCount = sheet.getRows();
                int colCount = sheet.getColumns();
                List<List<String>> rows = new ArrayList<>(Math.max(0, rowCount));
                for (int r = 0; r < rowCount; r++) {
                    List<String> rowList = new ArrayList<>(Math.max(0, colCount));
                    for (int c = 0; c < colCount; c++) {
                        Cell cell = sheet.getCell(c, r);
                        rowList.add(formatJxlCell(cell, dateFmt));
                    }
                    trimTrailingEmpty(rowList);
                    rows.add(rowList);
                }
                outSheets.add(new SheetData(sheet.getName(), rows));
            }
            return new WorkbookData(outSheets);
        } finally {
            if (workbook != null) {
                try {
                    workbook.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String formatJxlCell(Cell cell, SimpleDateFormat dateFmt) {
        if (cell == null) return "";
        CellType type = cell.getType();
        if (type == CellType.EMPTY) return "";
        if (type == CellType.DATE || type == CellType.DATE_FORMULA) {
            Date d = ((DateCell) cell).getDate();
            return d == null ? "" : dateFmt.format(d);
        }
        if (type == CellType.NUMBER || type == CellType.NUMBER_FORMULA) {
            double v = ((NumberCell) cell).getValue();
            return formatNumber(v);
        }
        if (type == CellType.BOOLEAN || type == CellType.BOOLEAN_FORMULA) {
            return String.valueOf(Boolean.parseBoolean(cell.getContents()));
        }
        String contents = cell.getContents();
        return contents == null ? "" : contents;
    }

    // =========================================================================
    // .xlsx (OOXML ZIP + SAXParser)
    // =========================================================================

    private static WorkbookData readXlsx(byte[] bytes) throws Exception {
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    String name = normalizeZipPath(entry.getName());
                    if (isRelevantXlsxEntry(name)) {
                        entries.put(name, readEntryBytes(zis));
                    }
                }
                zis.closeEntry();
            }
        }

        List<String> sharedStrings = new ArrayList<>();
        byte[] sstBytes = entries.get("xl/sharedStrings.xml");
        if (sstBytes != null) {
            sharedStrings = parseSharedStrings(sstBytes);
        }

        Set<Integer> dateStyles = new HashSet<>();
        byte[] stylesBytes = entries.get("xl/styles.xml");
        if (stylesBytes != null) {
            dateStyles = parseDateStyleIndices(stylesBytes);
        }

        List<SheetRef> sheetRefs = resolveSheetRefs(entries);
        List<SheetData> outSheets = new ArrayList<>(sheetRefs.size());
        SimpleDateFormat dateFmt = new SimpleDateFormat(DATE_TIME_PATTERN, Locale.CHINA);

        for (SheetRef ref : sheetRefs) {
            byte[] sheetBytes = entries.get(ref.path);
            if (sheetBytes == null) continue;
            List<List<String>> rows = parseSheetXml(sheetBytes, sharedStrings, dateStyles, dateFmt);
            outSheets.add(new SheetData(ref.name, rows));
        }

        if (outSheets.isEmpty()) {
            throw new IOException("No worksheet found in .xlsx archive");
        }
        return new WorkbookData(outSheets);
    }

    private static boolean isRelevantXlsxEntry(String path) {
        return path.equals("xl/sharedStrings.xml")
                || path.equals("xl/styles.xml")
                || path.equals("xl/workbook.xml")
                || path.equals("xl/_rels/workbook.xml.rels")
                || (path.startsWith("xl/worksheets/") && path.endsWith(".xml"));
    }

    private static final class SheetRef {
        final String name;
        final String path;

        SheetRef(String name, String path) {
            this.name = name;
            this.path = path;
        }
    }

    private static List<SheetRef> resolveSheetRefs(Map<String, byte[]> entries) {
        Map<String, String> relTargets = new HashMap<>();
        byte[] relsBytes = entries.get("xl/_rels/workbook.xml.rels");
        if (relsBytes != null) {
            try {
                SAXParser parser = newSaxParser();
                parser.parse(new InputSource(new ByteArrayInputStream(relsBytes)), new DefaultHandler() {
                    @Override
                    public void startElement(String uri, String localName, String qName, Attributes attrs) {
                        if ("Relationship".equals(stripPrefix(qName))) {
                            String id = attrs.getValue("Id");
                            String target = attrs.getValue("Target");
                            if (id != null && target != null) {
                                String resolved = normalizeZipPath(target);
                                if (!resolved.startsWith("xl/")) {
                                    resolved = "xl/" + resolved;
                                }
                                relTargets.put(id, resolved);
                            }
                        }
                    }
                });
            } catch (Exception ignored) {
            }
        }

        List<SheetRef> refs = new ArrayList<>();
        byte[] wbBytes = entries.get("xl/workbook.xml");
        if (wbBytes != null) {
            try {
                SAXParser parser = newSaxParser();
                parser.parse(new InputSource(new ByteArrayInputStream(wbBytes)), new DefaultHandler() {
                    @Override
                    public void startElement(String uri, String localName, String qName, Attributes attrs) {
                        if ("sheet".equals(stripPrefix(qName))) {
                            String name = attrs.getValue("name");
                            String rid = attrs.getValue("r:id");
                            if (rid == null) {
                                for (int i = 0; i < attrs.getLength(); i++) {
                                    if ("id".equals(stripPrefix(attrs.getQName(i)))) {
                                        rid = attrs.getValue(i);
                                        break;
                                    }
                                }
                            }
                            String target = rid == null ? null : relTargets.get(rid);
                            if (target != null && entries.containsKey(target)) {
                                refs.add(new SheetRef(name == null ? "" : name, target));
                            }
                        }
                    }
                });
            } catch (Exception ignored) {
            }
        }

        if (!refs.isEmpty()) {
            return refs;
        }

        // 兜底：按文件名顺序读取所有 worksheets/*.xml
        TreeMap<String, byte[]> sorted = new TreeMap<>();
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            if (e.getKey().startsWith("xl/worksheets/") && e.getKey().endsWith(".xml")) {
                sorted.put(e.getKey(), e.getValue());
            }
        }
        int idx = 1;
        for (String path : sorted.keySet()) {
            refs.add(new SheetRef("Sheet" + idx++, path));
        }
        return refs;
    }

    private static List<String> parseSharedStrings(byte[] xmlBytes) throws Exception {
        List<String> list = new ArrayList<>();
        SAXParser parser = newSaxParser();
        parser.parse(new InputSource(new ByteArrayInputStream(xmlBytes)), new DefaultHandler() {
            private final StringBuilder current = new StringBuilder();
            private boolean inSi = false;
            private boolean inT = false;
            private boolean inRPh = false;

            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                String tag = stripPrefix(qName);
                if ("si".equals(tag)) {
                    inSi = true;
                    current.setLength(0);
                } else if ("rPh".equals(tag)) {
                    inRPh = true;
                } else if (inSi && !inRPh && "t".equals(tag)) {
                    inT = true;
                }
            }

            @Override
            public void characters(char[] ch, int start, int length) {
                if (inT && !inRPh) {
                    current.append(ch, start, length);
                }
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                String tag = stripPrefix(qName);
                if ("t".equals(tag)) {
                    inT = false;
                } else if ("rPh".equals(tag)) {
                    inRPh = false;
                } else if ("si".equals(tag)) {
                    inSi = false;
                    list.add(current.toString());
                }
            }
        });
        return list;
    }

    private static Set<Integer> parseDateStyleIndices(byte[] xmlBytes) {
        Set<Integer> dateStyles = new HashSet<>();
        Map<Integer, String> customNumFmts = new HashMap<>();
        try {
            SAXParser parser = newSaxParser();
            parser.parse(new InputSource(new ByteArrayInputStream(xmlBytes)), new DefaultHandler() {
                private boolean inCellXfs = false;
                private int xfIndex = 0;

                @Override
                public void startElement(String uri, String localName, String qName, Attributes attrs) {
                    String tag = stripPrefix(qName);
                    if ("numFmt".equals(tag)) {
                        String idStr = attrs.getValue("numFmtId");
                        String code = attrs.getValue("formatCode");
                        if (idStr != null && code != null) {
                            try {
                                customNumFmts.put(Integer.parseInt(idStr), code);
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    } else if ("cellXfs".equals(tag)) {
                        inCellXfs = true;
                        xfIndex = 0;
                    } else if (inCellXfs && "xf".equals(tag)) {
                        String idStr = attrs.getValue("numFmtId");
                        if (idStr != null) {
                            try {
                                int fmtId = Integer.parseInt(idStr);
                                if (isDateFormat(fmtId, customNumFmts.get(fmtId))) {
                                    dateStyles.add(xfIndex);
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        xfIndex++;
                    }
                }

                @Override
                public void endElement(String uri, String localName, String qName) {
                    if ("cellXfs".equals(stripPrefix(qName))) {
                        inCellXfs = false;
                    }
                }
            });
        } catch (Exception ignored) {
        }
        return dateStyles;
    }

    private static boolean isDateFormat(int fmtId, String customCode) {
        if ((fmtId >= 14 && fmtId <= 22)
                || (fmtId >= 27 && fmtId <= 36)
                || (fmtId >= 45 && fmtId <= 47)
                || (fmtId >= 50 && fmtId <= 58)) {
            return true;
        }
        if (customCode == null || customCode.isEmpty()) return false;
        // 去掉方括号颜色/语言修饰与引号字面量，再判断是否包含日期/时间占位符
        String cleaned = customCode
                .replaceAll("\\[[^\\]]*\\]", "")
                .replaceAll("\"[^\"]*\"", "")
                .replaceAll("\\\\.", "")
                .toLowerCase(Locale.ROOT);
        if (cleaned.indexOf('#') >= 0 || cleaned.indexOf('?') >= 0) return false;
        return cleaned.contains("yy")
                || cleaned.contains("mm")
                || cleaned.contains("dd")
                || cleaned.contains("hh")
                || cleaned.contains("h:")
                || cleaned.contains(":ss");
    }

    private static List<List<String>> parseSheetXml(
            byte[] xmlBytes,
            List<String> sharedStrings,
            Set<Integer> dateStyles,
            SimpleDateFormat dateFmt
    ) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        SAXParser parser = newSaxParser();
        parser.parse(new InputSource(new ByteArrayInputStream(xmlBytes)), new DefaultHandler() {
            private List<String> currentRow = null;
            private int nextCol = 0;
            private int cellCol = 0;
            private String cellType = null;
            private int cellStyle = -1;
            private boolean inCell = false;
            private boolean inV = false;
            private boolean inIs = false;
            private boolean inT = false;
            private final StringBuilder valueBuf = new StringBuilder();
            private final StringBuilder inlineBuf = new StringBuilder();

            @Override
            public void startElement(String uri, String localName, String qName, Attributes attrs) {
                String tag = stripPrefix(qName);
                if ("row".equals(tag)) {
                    currentRow = new ArrayList<>();
                    nextCol = 0;
                } else if ("c".equals(tag)) {
                    inCell = true;
                    String ref = attrs.getValue("r");
                    cellCol = (ref != null && !ref.isEmpty()) ? parseColumnIndex(ref) : nextCol;
                    if (cellCol < 0) cellCol = nextCol;
                    nextCol = cellCol + 1;
                    cellType = attrs.getValue("t");
                    String styleAttr = attrs.getValue("s");
                    cellStyle = -1;
                    if (styleAttr != null) {
                        try {
                            cellStyle = Integer.parseInt(styleAttr);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    valueBuf.setLength(0);
                    inlineBuf.setLength(0);
                } else if (inCell && "v".equals(tag)) {
                    inV = true;
                } else if (inCell && "is".equals(tag)) {
                    inIs = true;
                } else if (inIs && "t".equals(tag)) {
                    inT = true;
                }
            }

            @Override
            public void characters(char[] ch, int start, int length) {
                if (inV) {
                    valueBuf.append(ch, start, length);
                } else if (inT) {
                    inlineBuf.append(ch, start, length);
                }
            }

            @Override
            public void endElement(String uri, String localName, String qName) {
                String tag = stripPrefix(qName);
                if ("v".equals(tag)) {
                    inV = false;
                } else if ("t".equals(tag)) {
                    inT = false;
                } else if ("is".equals(tag)) {
                    inIs = false;
                } else if ("c".equals(tag)) {
                    if (currentRow != null) {
                        while (currentRow.size() < cellCol) {
                            currentRow.add("");
                        }
                        String text = resolveCellValue(cellType, cellStyle, valueBuf.toString(),
                                inlineBuf.toString(), sharedStrings, dateStyles, dateFmt);
                        if (cellCol < currentRow.size()) {
                            currentRow.set(cellCol, text);
                        } else {
                            currentRow.add(text);
                        }
                    }
                    inCell = false;
                } else if ("row".equals(tag)) {
                    if (currentRow != null) {
                        trimTrailingEmpty(currentRow);
                        rows.add(currentRow);
                    }
                    currentRow = null;
                }
            }
        });
        return rows;
    }

    private static String resolveCellValue(
            String type,
            int styleIdx,
            String rawV,
            String rawInline,
            List<String> sharedStrings,
            Set<Integer> dateStyles,
            SimpleDateFormat dateFmt
    ) {
        if ("inlineStr".equals(type)) {
            return rawInline;
        }
        if ("s".equals(type)) {
            if (rawV.isEmpty()) return "";
            try {
                int idx = Integer.parseInt(rawV.trim());
                return (idx >= 0 && idx < sharedStrings.size()) ? sharedStrings.get(idx) : "";
            } catch (NumberFormatException e) {
                return "";
            }
        }
        if ("str".equals(type)) {
            return rawV;
        }
        if ("b".equals(type)) {
            return "1".equals(rawV.trim()) ? "true" : "false";
        }
        if ("e".equals(type)) {
            return "";
        }
        // 默认数值类型（包含公式数值缓存结果）
        if (rawV.isEmpty()) return "";
        String trimmed = rawV.trim();
        try {
            double v = Double.parseDouble(trimmed);
            if (styleIdx >= 0 && dateStyles.contains(styleIdx)) {
                Date d = excelSerialToDate(v);
                return dateFmt.format(d);
            }
            return formatNumber(v);
        } catch (NumberFormatException e) {
            return trimmed;
        }
    }

    private static String formatNumber(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "";
        if (v == Math.rint(v) && Math.abs(v) < 1e15) {
            return String.valueOf((long) v);
        }
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    private static int parseColumnIndex(String cellRef) {
        int col = 0;
        boolean hasLetter = false;
        for (int i = 0; i < cellRef.length(); i++) {
            char ch = cellRef.charAt(i);
            if (ch >= 'A' && ch <= 'Z') {
                col = col * 26 + (ch - 'A' + 1);
                hasLetter = true;
            } else if (ch >= 'a' && ch <= 'z') {
                col = col * 26 + (ch - 'a' + 1);
                hasLetter = true;
            } else {
                break;
            }
        }
        return hasLetter ? (col - 1) : -1;
    }

    private static void trimTrailingEmpty(List<String> row) {
        while (!row.isEmpty()) {
            String last = row.get(row.size() - 1);
            if (last == null || last.isEmpty()) {
                row.remove(row.size() - 1);
            } else {
                break;
            }
        }
    }

    private static String normalizeZipPath(String raw) {
        String p = raw == null ? "" : raw.replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        while (p.startsWith("./")) p = p.substring(2);
        return p;
    }

    private static String stripPrefix(String qName) {
        if (qName == null) return "";
        int colon = qName.indexOf(':');
        return colon >= 0 ? qName.substring(colon + 1) : qName;
    }

    private static SAXParser newSaxParser() throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Throwable ignored) {
        }
        try {
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        } catch (Throwable ignored) {
        }
        try {
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        } catch (Throwable ignored) {
        }
        return factory.newSAXParser();
    }

    private static byte[] readEntryBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > MAX_ENTRY_BYTES) {
                throw new IOException("Excel entry exceeds maximum allowed size");
            }
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }
}
