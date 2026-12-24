package com.example.budgetapp.util;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * SimpleXlsxWriter / SimpleExcelReader 往返与边界兼容回归测试。
 */
public class SimpleExcelRoundTripTest {

    @Test
    public void multiSheetInlineStrNumbersAndDatesRoundTrip() throws Exception {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 24, 9, 30, 0);
        cal.set(Calendar.MILLISECOND, 0);

        List<List<SimpleXlsxWriter.CellValue>> sheet1Rows = Arrays.asList(
                Arrays.asList(
                        SimpleXlsxWriter.CellValue.str("日期"),
                        SimpleXlsxWriter.CellValue.str("金额"),
                        SimpleXlsxWriter.CellValue.str("备注")
                ),
                Arrays.asList(
                        SimpleXlsxWriter.CellValue.date(cal.getTime()),
                        SimpleXlsxWriter.CellValue.num(-18.50),
                        SimpleXlsxWriter.CellValue.str("咖啡 & \"甜点\" <测试>")
                ),
                Arrays.asList(
                        SimpleXlsxWriter.CellValue.str("2026-12-25"),
                        SimpleXlsxWriter.CellValue.num(100.0),
                        SimpleXlsxWriter.CellValue.str("")
                )
        );
        List<List<SimpleXlsxWriter.CellValue>> sheet2Rows = Collections.singletonList(
                Arrays.asList(
                        SimpleXlsxWriter.CellValue.str("字段"),
                        SimpleXlsxWriter.CellValue.str("填写说明")
                )
        );

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SimpleXlsxWriter.write(out, Arrays.asList(
                new SimpleXlsxWriter.SheetSpec("账单模板", sheet1Rows, new int[]{18, 12, 24}, true),
                new SimpleXlsxWriter.SheetSpec("填写说明", sheet2Rows, new int[]{16, 48}, true)
        ));

        SimpleExcelReader.WorkbookData wb = SimpleExcelReader.read(out.toByteArray());
        assertEquals(2, wb.getSheetCount());
        assertNotNull(wb.getSheet("账单模板"));
        assertNotNull(wb.getSheet("填写说明"));
        assertNull(wb.getSheet("不存在"));

        List<List<String>> rows = wb.getSheetAt(0).rows;
        assertEquals(3, rows.size());
        assertEquals("日期", rows.get(0).get(0));
        assertEquals("2026-12-24 09:30:00", rows.get(1).get(0));
        assertEquals("-18.5", rows.get(1).get(1));
        assertEquals("咖啡 & \"甜点\" <测试>", rows.get(1).get(2));
        assertEquals("100", rows.get(2).get(1));
    }

    @Test
    public void sharedStringsRichTextFormulaAndSparseColumnsAreParsed() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            putXml(zos, "xl/workbook.xml",
                    "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                            + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                            + "<sheets><sheet name=\"支出\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            putXml(zos, "xl/_rels/workbook.xml.rels",
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/>"
                            + "</Relationships>");
            putXml(zos, "xl/sharedStrings.xml",
                    "<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                            + "<si><t>餐饮</t></si>"
                            + "<si><r><t>星巴</t></r><r><t>克</t></r><rPh><t>ignore</t></rPh></si>"
                            + "</sst>");
            putXml(zos, "xl/worksheets/sheet1.xml",
                    "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>"
                            + "<row r=\"1\">"
                            + "<c r=\"A1\" t=\"s\"><v>0</v></c>"
                            + "<c r=\"C1\" t=\"s\"><v>1</v></c>"
                            + "<c r=\"D1\"><f>10+25.5</f><v>35.5</v></c>"
                            + "<c r=\"E1\" t=\"str\"><f>CONCAT(\"a\",\"b\")</f><v>ab</v></c>"
                            + "<c r=\"F1\" t=\"b\"><v>1</v></c>"
                            + "</row>"
                            + "</sheetData></worksheet>");
        }

        SimpleExcelReader.WorkbookData wb = SimpleExcelReader.read(out.toByteArray());
        SimpleExcelReader.SheetData sheet = wb.getSheet("支出");
        assertNotNull(sheet);
        assertEquals(1, sheet.rows.size());
        List<String> row = sheet.rows.get(0);
        assertEquals("餐饮", row.get(0));
        assertEquals("", row.get(1)); // 稀疏空列对齐
        assertEquals("星巴克", row.get(2)); // 富文本拼接且忽略注音 rPh
        assertEquals("35.5", row.get(3)); // 公式缓存数值
        assertEquals("ab", row.get(4)); // 公式缓存字符串
        assertEquals("true", row.get(5)); // 布尔值
    }

    private static void putXml(ZipOutputStream zos, String name, String xml) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(xml.getBytes("UTF-8"));
        zos.closeEntry();
    }
}
