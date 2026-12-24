package com.example.budgetapp.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 零依赖最小 OOXML (.xlsx) 写入器，用于导出导入模板及单测构造工作簿。
 * 采用 inlineStr 写出文本，避免维护 sharedStrings 表，体积小且与 Excel / WPS / Numbers / SimpleExcelReader 兼容。
 */
public final class SimpleXlsxWriter {

    private SimpleXlsxWriter() {
    }

    public static final class CellValue {
        public enum Kind { STRING, NUMBER, DATE }

        public final Kind kind;
        public final String stringVal;
        public final double numberVal;
        public final boolean dateFormatted;

        private CellValue(Kind kind, String stringVal, double numberVal, boolean dateFormatted) {
            this.kind = kind;
            this.stringVal = stringVal;
            this.numberVal = numberVal;
            this.dateFormatted = dateFormatted;
        }

        public static CellValue str(String value) {
            return new CellValue(Kind.STRING, value == null ? "" : value, 0d, false);
        }

        public static CellValue num(double value) {
            return new CellValue(Kind.NUMBER, "", value, false);
        }

        public static CellValue date(Date value) {
            return new CellValue(Kind.DATE, "", SimpleExcelReader.dateToExcelSerial(value), true);
        }

        /** 故意不套日期样式的 Excel 序列号单元格（用于测试未套样式的日期兼容）。 */
        public static CellValue dateSerialUnstyled(Date value) {
            return new CellValue(Kind.NUMBER, "", SimpleExcelReader.dateToExcelSerial(value), false);
        }
    }

    public static final class SheetSpec {
        public final String name;
        public final List<List<CellValue>> rows;
        public final int[] colWidths;
        public final boolean boldHeaderRow;

        public SheetSpec(String name, List<List<CellValue>> rows, int[] colWidths, boolean boldHeaderRow) {
            this.name = name == null || name.isEmpty() ? "Sheet1" : name;
            this.rows = rows;
            this.colWidths = colWidths;
            this.boldHeaderRow = boldHeaderRow;
        }
    }

    public static void write(OutputStream out, List<SheetSpec> sheets) throws IOException {
        if (out == null || sheets == null || sheets.isEmpty()) {
            throw new IllegalArgumentException("OutputStream and non-empty sheets are required");
        }
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            writeEntry(zos, "[Content_Types].xml", buildContentTypes(sheets.size()));
            writeEntry(zos, "_rels/.rels", buildRootRels());
            writeEntry(zos, "xl/workbook.xml", buildWorkbookXml(sheets));
            writeEntry(zos, "xl/_rels/workbook.xml.rels", buildWorkbookRels(sheets.size()));
            writeEntry(zos, "xl/styles.xml", buildStylesXml());
            for (int i = 0; i < sheets.size(); i++) {
                writeEntry(zos, "xl/worksheets/sheet" + (i + 1) + ".xml", buildSheetXml(sheets.get(i)));
            }
            zos.finish();
        }
    }

    private static void writeEntry(ZipOutputStream zos, String name, String xml) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zos.putNextEntry(entry);
        zos.write(xml.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static String buildContentTypes(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">");
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>");
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>");
        sb.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>");
        sb.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        for (int i = 1; i <= sheetCount; i++) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        sb.append("</Types>");
        return sb.toString();
    }

    private static String buildRootRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private static String buildWorkbookXml(List<SheetSpec> sheets) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ");
        sb.append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
        sb.append("<sheets>");
        for (int i = 0; i < sheets.size(); i++) {
            sb.append("<sheet name=\"").append(escapeXml(sheets.get(i).name))
                    .append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        sb.append("</sheets></workbook>");
        return sb.toString();
    }

    private static String buildWorkbookRels(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 1; i <= sheetCount; i++) {
            sb.append("<Relationship Id=\"rId").append(i)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i).append(".xml\"/>");
        }
        sb.append("<Relationship Id=\"rId").append(sheetCount + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        sb.append("</Relationships>");
        return sb.toString();
    }

    /**
     * style index:
     * 0 = 默认正文
     * 1 = 表头（加粗 + 居中）
     * 2 = 日期时间（numFmtId=22，即 yyyy-mm-dd hh:mm）
     */
    private static String buildStylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"2\">"
                + "<font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "</fonts>"
                + "<fills count=\"2\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "</fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"3\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\"/></xf>"
                + "<xf numFmtId=\"22\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>"
                + "</cellXfs>"
                + "</styleSheet>";
    }

    private static String buildSheetXml(SheetSpec sheet) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        if (sheet.colWidths != null && sheet.colWidths.length > 0) {
            sb.append("<cols>");
            for (int i = 0; i < sheet.colWidths.length; i++) {
                int w = Math.max(8, sheet.colWidths[i]);
                sb.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                        .append("\" width=\"").append(w).append("\" customWidth=\"1\"/>");
            }
            sb.append("</cols>");
        }
        sb.append("<sheetData>");
        if (sheet.rows != null) {
            for (int r = 0; r < sheet.rows.size(); r++) {
                List<CellValue> row = sheet.rows.get(r);
                sb.append("<row r=\"").append(r + 1).append("\">");
                if (row != null) {
                    boolean headerRow = sheet.boldHeaderRow && r == 0;
                    for (int c = 0; c < row.size(); c++) {
                        CellValue cell = row.get(c);
                        if (cell == null) continue;
                        String ref = colLetter(c) + (r + 1);
                        if (cell.kind == CellValue.Kind.STRING) {
                            sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"");
                            if (headerRow) sb.append(" s=\"1\"");
                            sb.append("><is><t xml:space=\"preserve\">")
                                    .append(escapeXml(cell.stringVal))
                                    .append("</t></is></c>");
                        } else if (cell.kind == CellValue.Kind.DATE) {
                            sb.append("<c r=\"").append(ref).append("\" s=\"2\"><v>")
                                    .append(cell.numberVal).append("</v></c>");
                        } else {
                            sb.append("<c r=\"").append(ref).append("\"");
                            if (headerRow) sb.append(" s=\"1\"");
                            sb.append("><v>").append(cell.numberVal).append("</v></c>");
                        }
                    }
                }
                sb.append("</row>");
            }
        }
        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    private static String colLetter(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.append((char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return sb.reverse().toString();
    }

    private static String escapeXml(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            switch (ch) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default:
                    if (ch == 0x9 || ch == 0xA || ch == 0xD || (ch >= 0x20 && ch <= 0xD7FF)
                            || (ch >= 0xE000 && ch <= 0xFFFD)) {
                        sb.append(ch);
                    }
                    break;
            }
        }
        return sb.toString();
    }
}
