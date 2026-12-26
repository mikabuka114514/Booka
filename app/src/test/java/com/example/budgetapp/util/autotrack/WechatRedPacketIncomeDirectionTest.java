package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.LocalAutoTrackRulePack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * 微信「账单详情」红包/收款入账页（含「转账备注」字段）方向与商户回归测试。
 *
 * <p>线上缺陷：微信 +0.02「闲鱼惊喜红包」（创建时间 + 转账备注 闲鱼惊喜红包）被误判为转账（type=2），
 * 且摘要/备注都变成「闲鱼惊喜红包」。根因：
 * 1) 「转账备注」字段标签里的「转账」二字被 looksLikeInternalTransfer 当成互转动词，叠加「对方账户」等标签伪造 transferEvidence；
 * 2) valueLines 缺少公司名时，金额下方标题兜底把「转账备注」标签的值「闲鱼惊喜红包」抓成了商户名；
 * 3) 「已存入零钱」被 WALLET_IN_PATTERN 子串「存入零钱」误判为 L2-WALLET-IN 钱包充值转账。
 */
public class WechatRedPacketIncomeDirectionTest {

    private static final long NOW = 1798280400000L;

    private static ChannelRule wechatChannel() {
        return ChannelRouter.route("com.tencent.mm", null);
    }

    private static ParsedBill parseWechat(List<String> rawLines, List<String> valueLines) {
        return ParsedBill.Parser.parse(wechatChannel(), String.join("\n", rawLines), rawLines, valueLines);
    }

    @Test
    public void exactVisibleLines_stayIncome_notTransfer() {
        List<String> lines = Arrays.asList(
                "账单详情", "全部账单", "杭州闲鱼信息技术有限公司", "+0.02", "交易成功",
                "创建时间", "2026-12-21 13:30:22", "转账备注", "闲鱼惊喜红包");
        ParsedBill bill = parseWechat(lines, lines);

        assertEquals(1, bill.type);
        assertEquals(0.02, bill.amount, 0.0001);
        assertFalse("转账备注标签不得伪造互转证据", bill.transferEvidence);
        assertEquals("闲鱼惊喜红包", bill.remark);
        assertTrue("商户应为杭州闲鱼抬头而非备注", bill.merchant.contains("闲鱼信息技术"));

        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "ACCESSIBILITY", "com.tencent.mm", "微信", NOW);
        assertEquals(NormalizedTransaction.Direction.INCOME, tx.direction);
        assertEquals(1, DecisionEngine.decide(null, bill, NOW).type);
    }

    @Test
    public void descVsTextDifference_withAccountLabels_neverFlipPositiveIncomeToTransfer() {
        String[] stateInRaw = {"交易成功", "交易成功 已存入零钱", "图标 交易成功", "✔ 交易成功"};
        String[] stateInVal = {"交易成功", "", "图标 交易成功"};
        String[][] bottoms = {
                {"对方账户", "微信零钱"},
                {"对方账户", "闲鱼用户"},
                {"收款账户", "零钱"},
                {"付款账户", "零钱", "对方账户", "朋友"},
                {"到账账户", "零钱"}
        };

        int checked = 0;
        for (String rSt : stateInRaw) {
            for (String vSt : stateInVal) {
                for (String[] bottom : bottoms) {
                    List<String> raw = new ArrayList<>(Arrays.asList(
                            "账单详情", "全部账单", "杭州闲鱼信息技术有限公司", "+0.02", rSt,
                            "创建时间", "2026-12-21 13:30:22", "转账备注", "闲鱼惊喜红包"));
                    raw.addAll(Arrays.asList(bottom));

                    List<String> val = new ArrayList<>(Arrays.asList("账单详情", "全部账单", "+0.02"));
                    if (!vSt.isEmpty()) val.add(vSt);
                    val.addAll(Arrays.asList("创建时间", "2026-12-21 13:30:22", "转账备注", "闲鱼惊喜红包"));
                    val.addAll(Arrays.asList(bottom));

                    ParsedBill bill = parseWechat(raw, val);
                    assertEquals("rawSt=" + rSt + " valSt=" + vSt + " bottom=" + String.join("|", bottom),
                            1, bill.type);
                    assertNotEquals("商户不得变成备注文本", "闲鱼惊喜红包", bill.merchant);
                    assertEquals("闲鱼惊喜红包", bill.remark);

                    NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                            bill, "ACCESSIBILITY", "com.tencent.mm", "微信", NOW);
                    assertEquals(NormalizedTransaction.Direction.INCOME, tx.direction);
                    assertEquals(1, DecisionEngine.decide(null, bill, NOW).type);
                    checked++;
                }
            }
        }
        assertEquals(60, checked);
    }

    @Test
    public void depositedToChangeBalance_isIncome_notWalletRechargeTransfer() {
        List<String> lines = Arrays.asList(
                "账单详情", "全部账单", "杭州闲鱼信息技术有限公司", "+0.02", "已存入零钱",
                "创建时间", "2026-12-21 13:30:22", "转账备注", "闲鱼惊喜红包", "零钱");
        ParsedBill bill = parseWechat(lines, lines);
        assertEquals(1, bill.type);

        String signal = com.example.budgetapp.recognition.RecognitionRulePack.buildCategorySignalText(bill.rawText);
        LocalAutoTrackRulePack.Result flow = LocalAutoTrackRulePack.matchFlow((bill.merchant + " " + signal).trim());
        assertTrue("已存入零钱不得命中钱包转入互转规则", flow == null
                || !"L2-WALLET-IN".equals(flow.groupId) || flow.kind != LocalAutoTrackRulePack.Kind.TRANSFER);

        assertEquals(1, DecisionEngine.decide(null, bill, NOW).type);
        // 即使经统一管道 toLegacyParsedBill 重建丢失 matchedState，方向仍须保持收入
        NormalizedTransaction tx = NormalizedTransactionAdapter.fromParsedBill(
                bill, "ACCESSIBILITY", "com.tencent.mm", "微信", NOW);
        ParsedBill legacy = NormalizedTransactionAdapter.toLegacyParsedBill(tx);
        assertEquals(1, DecisionEngine.decide(null, legacy, NOW).type);
    }

    @Test
    public void genuineTransferPages_remainTransfer() {
        // 1) 明确转账成功 + 收付款账户 + 转账备注：转账备注标签不影响真正的转账识别
        List<String> transferLines = Arrays.asList(
                "账单详情", "转账成功", "¥100.00", "转账备注", "生日快乐",
                "付款账户", "零钱", "收款账户", "零钱", "创建时间", "2026-12-21 13:30:22");
        ParsedBill bill1 = parseWechat(transferLines, transferLines);
        assertTrue(bill1.transferEvidence);
        assertEquals(2, bill1.type);

        // 2) 明确「账户互转 / 内部转账」短语仍直接识别为互转证据
        List<String> internal = Arrays.asList("内部转账", "¥50.00", "付款账户", "银行卡", "收款账户", "零钱");
        ParsedBill bill2 = parseWechat(internal, internal);
        assertTrue(bill2.transferEvidence);
        assertEquals(2, bill2.type);

        // 3) 零钱提现到银行卡仍识别为互转（不被「转账」标签修复影响）
        List<String> withdraw = Arrays.asList("零钱提现", "¥200.00", "提现到", "建设银行储蓄卡(4085)");
        ParsedBill bill3 = parseWechat(withdraw, withdraw);
        assertTrue(bill3.transferEvidence);

        // 4) 真正从银行卡充值到零钱（非「已存入零钱」状态）仍命中钱包转入
        assertTrue(LocalAutoTrackRulePack.matchFlow("零钱充值 银行卡转入零钱") != null);
    }
}
