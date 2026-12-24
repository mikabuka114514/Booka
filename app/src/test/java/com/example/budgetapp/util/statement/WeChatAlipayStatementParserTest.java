package com.example.budgetapp.util.statement;

import com.example.budgetapp.util.SimpleXlsxWriter;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 微信 / 支付宝账单解析器回归：方向、状态、退款、单号、商品与表头错位。
 */
public class WeChatAlipayStatementParserTest {

    private static final String WECHAT_HEADER =
            "交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注";

    private static String wechatCsv() {
        return WECHAT_HEADER + "\n"
                + "2026-12-01 12:30:00,商户消费,瑞幸咖啡,生椰拿铁,支出,¥18.00,招商银行信用卡(1234),支付成功,4200001,1001,\n"
                + "2026-12-01 13:00:00,零钱通转入,零钱通,零钱通转入,/,¥100.00,零钱,已到账,4200002,1002,\n"
                + "2026-12-01 14:00:00,零钱提现,零钱提现,/,不计收支,¥50.00,零钱,已到账,4200003,1003,\n"
                + "2026-12-01 15:00:00,商户消费,关闭商户,商品,支出,¥20.00,零钱,已关闭,4200004,1004,\n"
                + "2026-12-01 15:10:00,商户消费,全退商户,商品,支出,¥30.00,零钱,已全额退款,4200005,1005,\n"
                + "2026-12-01 15:20:00,商户消费,部分退商户,商品,支出,¥30.00,零钱,已退款(¥5.00),4200006,1006,\n"
                + "2026-12-01 16:00:00,退款,商户A,退款,收入,¥18.00,零钱,已退款,4200007,1007,\n"
                + "2026-12-01 17:00:00,微信红包,张三,红包,收入,¥88.00,零钱,已存入零钱,4200008,1008,节日红包\n"
                + "2026-12-01 18:00:00,商户消费,方向不明,商品,其他,¥9.00,零钱,支付成功,4200009,1009,\n"
                + "2026-12-01 19:00:00,商户消费,\"海底捞,广州店\",火锅,支出,¥128.00,微信零钱,支付成功,4200010,1010,\"备注,带逗号\"\n";
    }

    @Test
    public void wechatCsvHandlesBomDirectionStatusAndRefunds() throws Exception {
        byte[] raw = wechatCsv().getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[raw.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(raw, 0, withBom, 3, raw.length);

        List<StatementRow> rows = WeChatAlipayStatementParser.parseWeChat(withBom, "微信支付账单(202612).csv");
        assertEquals("10 行都应该被解析出来（跳过的行保留原因）", 10, rows.size());

        StatementRow coffee = rows.get(0);
        assertFalse(coffee.skip);
        assertEquals(0, coffee.direction);
        assertEquals(18.0, coffee.amount, 0.001);
        assertEquals("瑞幸咖啡", coffee.counterparty);
        assertEquals("生椰拿铁", coffee.goods);
        assertEquals("招商银行信用卡(1234)", coffee.paymentMethod);
        assertEquals("支付成功", coffee.status);
        assertEquals("4200001", coffee.orderId);
        assertEquals("1001", coffee.merchantOrderId);
        assertEquals("商户消费", coffee.platformType);
        assertEquals("2026-12-01 12:30", formatMinute(coffee.dateMillis));

        // "/" 与「不计收支」是中性流水，绝不能默认支出
        assertEquals(2, rows.get(1).direction);
        assertFalse(rows.get(1).skip);
        assertEquals(2, rows.get(2).direction);
        assertFalse(rows.get(2).skip);

        // 已关闭 / 已全额退款 / 退款行 -> 跳过
        assertTrue(rows.get(3).skip);
        assertTrue(rows.get(3).skipReason.contains("状态"));
        assertTrue(rows.get(4).skip);
        assertTrue(rows.get(4).refund);

        // 部分退款：扣减为净额并保留为正常支出
        StatementRow partial = rows.get(5);
        assertFalse(partial.skip);
        assertEquals(25.0, partial.amount, 0.001);
        assertFalse(partial.refund);
        assertTrue(partial.remark.contains("已扣减退款"));

        // 退款收入行：标记 refund 并跳过，不记为收入
        assertTrue(rows.get(6).refund);
        assertTrue(rows.get(6).skip);

        // 正常收入行
        StatementRow redPacket = rows.get(7);
        assertFalse(redPacket.skip);
        assertEquals(1, redPacket.direction);
        assertEquals("张三", redPacket.counterparty);
        assertEquals("节日红包", redPacket.remark);
        assertEquals(88.0, redPacket.amount, 0.001);

        // 未知方向：跳过，绝不兜底为支出
        assertEquals(-1, rows.get(8).direction);
        assertTrue(rows.get(8).skip);

        // 引号内的逗号不能拆列
        StatementRow hotpot = rows.get(9);
        assertEquals("海底捞,广州店", hotpot.counterparty);
        assertEquals("备注,带逗号", hotpot.remark);
        assertEquals(128.0, hotpot.amount, 0.001);
    }

    @Test
    public void alipayGbkCsvSupportsTransactionCreateTimeAndRenamedColumns() throws Exception {
        String csv = "交易号,商家订单号,交易创建时间,付款时间,类型,交易对方,商品名称,金额（元）,收/支,交易状态,服务费（元）,成功退款（元）,备注,收/付款方式,资金状态\n"
                + "202612010001,SHOP001,2026-12-01 08:15:00,2026-12-01 08:15:30,即时到账交易,早餐铺,豆浆油条,12.50,支出,交易成功,0.00,0.00,,余额宝,已支出\n"
                + "202612010002,SHOP002,2026-12-01 09:00:00,2026-12-01 09:00:05,即时到账交易,公司,工资,8000.00,收入,交易成功,0.00,0.00,11月工资,招商银行储蓄卡,已收入\n"
                + "202612010003,SHOP003,2026-12-01 10:00:00,2026-12-01 10:00:05,即时到账交易,某商户,商品,66.00,支出,交易关闭,0.00,0.00,,花呗,\n"
                + "202612010004,SHOP004,2026-12-01 11:00:00,2026-12-01 11:00:05,即时到账交易,信用卡中心,还款,1000.00,不计收支,交易成功,0.00,0.00,,招商银行储蓄卡,\n"
                + "202612010005,SHOP005,2026-12-01 12:00:00,,即时到账交易,余额宝,转入,200.00,/,交易成功,0.00,0.00,,余额宝,\n";
        byte[] gbk = csv.getBytes(Charset.forName("GBK"));
        List<StatementRow> rows = WeChatAlipayStatementParser.parseAlipay(gbk, "alipay_record_202612.csv");
        assertEquals(5, rows.size());

        StatementRow breakfast = rows.get(0);
        assertFalse(breakfast.skip);
        assertEquals(0, breakfast.direction);
        assertEquals(12.5, breakfast.amount, 0.001);
        assertEquals("即时到账交易", breakfast.platformType);
        assertEquals("早餐铺", breakfast.counterparty);
        assertEquals("豆浆油条", breakfast.goods);
        assertEquals("202612010001", breakfast.orderId);
        assertEquals("SHOP001", breakfast.merchantOrderId);
        assertEquals("余额宝", breakfast.paymentMethod);
        assertEquals("2026-12-01 08:15", formatMinute(breakfast.dateMillis));

        StatementRow salary = rows.get(1);
        assertEquals(1, salary.direction);
        assertEquals(8000.0, salary.amount, 0.001);
        assertEquals("11月工资", salary.remark);

        assertTrue("交易关闭必须跳过", rows.get(2).skip);
        assertEquals(2, rows.get(3).direction);
        assertEquals("交易成功", rows.get(3).status);
        assertEquals(1000.0, rows.get(3).amount, 0.001);
        assertEquals(2, rows.get(4).direction);
    }

    @Test
    public void xlsxBillsWithDateAndNumericAmountAreSupported() throws Exception {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 2, 9, 10, 0);
        cal.set(Calendar.MILLISECOND, 0);
        List<List<SimpleXlsxWriter.CellValue>> sheetRows = java.util.Arrays.asList(
                java.util.Collections.singletonList(SimpleXlsxWriter.CellValue.str("微信支付账单明细")),
                java.util.Arrays.asList(
                        SimpleXlsxWriter.CellValue.str("交易时间"),
                        SimpleXlsxWriter.CellValue.str("交易类型"),
                        SimpleXlsxWriter.CellValue.str("交易对方"),
                        SimpleXlsxWriter.CellValue.str("商品"),
                        SimpleXlsxWriter.CellValue.str("收/支"),
                        SimpleXlsxWriter.CellValue.str("金额(元)"),
                        SimpleXlsxWriter.CellValue.str("支付方式"),
                        SimpleXlsxWriter.CellValue.str("当前状态"),
                        SimpleXlsxWriter.CellValue.str("交易单号"),
                        SimpleXlsxWriter.CellValue.str("商户单号"),
                        SimpleXlsxWriter.CellValue.str("备注")
                ),
                java.util.Arrays.asList(
                        SimpleXlsxWriter.CellValue.dateSerialUnstyled(cal.getTime()),
                        SimpleXlsxWriter.CellValue.str("商户消费"),
                        SimpleXlsxWriter.CellValue.str("全家便利店"),
                        SimpleXlsxWriter.CellValue.str("饭团"),
                        SimpleXlsxWriter.CellValue.str("支出"),
                        SimpleXlsxWriter.CellValue.num(15.5),
                        SimpleXlsxWriter.CellValue.str("零钱"),
                        SimpleXlsxWriter.CellValue.str("支付成功"),
                        SimpleXlsxWriter.CellValue.str("42000020"),
                        SimpleXlsxWriter.CellValue.str("2001"),
                        SimpleXlsxWriter.CellValue.str("")
                )
        );
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SimpleXlsxWriter.write(out, java.util.Collections.singletonList(
                new SimpleXlsxWriter.SheetSpec("账单", sheetRows, null, false)));

        byte[] xlsxBytes = out.toByteArray();
        // 该单元格故意不设置日期样式（POI 读到的是 Excel 序列号），解析器也应兼容
        List<StatementRow> rows = WeChatAlipayStatementParser.parseWeChat(xlsxBytes, "微信支付账单.xlsx");
        assertEquals(1, rows.size());
        StatementRow r = rows.get(0);
        assertFalse(r.skip);
        assertEquals(0, r.direction);
        assertEquals(15.5, r.amount, 0.001);
        assertEquals("全家便利店", r.counterparty);
        assertEquals("42000020", r.orderId);
        assertEquals("2026-12-02 09:10", formatMinute(r.dateMillis));
    }

    @Test
    public void directionParsingNeverTreatsSlashOrUnknownAsExpense() {
        assertEquals(0, WeChatAlipayStatementParser.parseDirection("支出"));
        assertEquals(1, WeChatAlipayStatementParser.parseDirection("收入"));
        assertEquals(2, WeChatAlipayStatementParser.parseDirection("/"));
        assertEquals(2, WeChatAlipayStatementParser.parseDirection("不计收支"));
        assertEquals(-1, WeChatAlipayStatementParser.parseDirection("其他"));
        assertEquals(-1, WeChatAlipayStatementParser.parseDirection(""));
    }

    @Test
    public void genericRowTypeResolverFixesSignAndUnknownDirection() {
        assertEquals(0, GenericRowTypeResolver.resolve("支出", 20.0));
        assertEquals(1, GenericRowTypeResolver.resolve("收入", 20.0));
        assertEquals(2, GenericRowTypeResolver.resolve("转账", 20.0));
        assertEquals("类型列缺失时负数=支出", 0, GenericRowTypeResolver.resolve("", -12.3));
        assertEquals("类型列缺失时正数=收入（不再默认支出）", 1, GenericRowTypeResolver.resolve("", 12.3));
        assertEquals("类型列无法识别时仍按金额符号兜底", 0, GenericRowTypeResolver.resolve("未知标记", -5.0));
        assertEquals(-1, GenericRowTypeResolver.resolve("", 0.0));
        assertNotNull(GenericRowTypeResolver.resolve(null, 0.0));
    }

    private static String formatMinute(long millis) {
        assertTrue("时间戳应有效", millis > 0);
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(millis));
    }
}