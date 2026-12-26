package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * P2-4 导入查重紧凑散字段索引与游标分批构建的差分等价回归测试（纯 JVM）。
 */
public class TransactionImportDedupCompactTest {

    /** 旧版强引用 Transaction 的参考实现，用于逐条差分验证新版紧凑实现判定 100% 一致。 */
    private static final class LegacyRef {
        private final List<Transaction> all = new ArrayList<>();

        void add(Transaction t) {
            all.add(t);
        }

        boolean isDup(Transaction in) {
            if (in == null) return false;
            String inOrder = TransactionImportDedup.extractOrderNo(in.remark);
            if (!inOrder.isEmpty()) {
                for (Transaction ext : all) {
                    String extOrder = TransactionImportDedup.extractOrderNo(ext.remark);
                    if (!extOrder.isEmpty() && extOrder.equalsIgnoreCase(inOrder)
                            && ext.type == in.type && Math.abs(ext.amount - in.amount) < 0.01) {
                        return true;
                    }
                }
            }
            String inStripped = RemarkText.stripOrderNo(in.remark);
            for (Transaction ext : all) {
                String extOrder = TransactionImportDedup.extractOrderNo(ext.remark);
                if (!extOrder.isEmpty() && !inOrder.isEmpty()) {
                    if (!extOrder.equalsIgnoreCase(inOrder)) continue;
                }
                if (ext.date == in.date && ext.type == in.type
                        && Math.abs(ext.amount - in.amount) < 0.01
                        && ext.assetId == in.assetId
                        && Objects.equals(ext.category, in.category)
                        && Objects.equals(ext.subCategory, in.subCategory)
                        && Objects.equals(ext.note, in.note)
                        && Objects.equals(RemarkText.stripOrderNo(ext.remark), inStripped)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static Transaction makeTx(Random rnd, long baseDate, boolean forceDupCandidate) {
        Transaction t = new Transaction();
        t.date = forceDupCandidate ? baseDate : baseDate + rnd.nextInt(30) * 1000L;
        t.type = forceDupCandidate ? 0 : (rnd.nextInt(3));
        t.amount = forceDupCandidate ? 23.50 : (rnd.nextInt(20000) / 100.0);
        t.assetId = forceDupCandidate ? 1 : rnd.nextInt(4);
        t.category = "餐饮";
        t.subCategory = rnd.nextBoolean() ? "午餐" : "";
        t.note = rnd.nextBoolean() ? "吃饭" : "备注";
        String[] remarks = {
                "日常消费",
                "订单号 20261226123456789",
                "交易单号: abcd-123456",
                "商户单号 ORD998877665544",
                "闲鱼惊喜红包 单号 SN2026123456"
        };
        t.remark = forceDupCandidate ? remarks[0] : remarks[rnd.nextInt(remarks.length)];
        return t;
    }

    @Test
    public void compactIndex_matchesLegacyReferenceAcrossThousandsOfRandomCases() {
        Random rnd = new Random(20261226L);
        LegacyRef legacy = new LegacyRef();
        TransactionImportDedup.Index compact = new TransactionImportDedup.Index();

        for (int i = 0; i < 3000; i++) {
            Transaction existing = makeTx(rnd, 1700000000000L, rnd.nextInt(3) == 0);
            legacy.add(existing);
            compact.add(existing);

            for (int q = 0; q < 3; q++) {
                Transaction probe = makeTx(rnd, 1700000000000L, rnd.nextInt(2) == 0);
                boolean expected = legacy.isDup(probe);
                assertEquals("Mismatch at iteration " + i + " probe " + q,
                        expected, compact.isDuplicate(probe));
                // 字段级入口与实体入口结果也必须一致
                assertEquals(expected, compact.isDuplicateFields(
                        probe.date, probe.type, probe.amount, probe.assetId,
                        probe.category, probe.subCategory, probe.note, probe.remark));
            }
        }
    }

    @Test
    public void buildBatched_pagesByPrimaryKeyCursorAndMatchesOneShotIndex() {
        Random rnd = new Random(42L);
        List<Transaction> all = new ArrayList<>();
        for (int i = 1; i <= 5000; i++) {
            Transaction t = makeTx(rnd, 1700000000000L, i % 3 == 0);
            t.id = i * 2; // 非连续主键，验证严格按 id > lastId 游标推进
            all.add(t);
        }
        AtomicInteger maxPageSizeSeen = new AtomicInteger(0);
        AtomicInteger fetchCalls = new AtomicInteger(0);

        TransactionImportDedup.Index batched = TransactionImportDedup.buildBatched((lastId, limit) -> {
            fetchCalls.incrementAndGet();
            List<Transaction> page = new ArrayList<>();
            for (Transaction t : all) {
                if (t.id > lastId) {
                    page.add(t);
                    if (page.size() == limit) break;
                }
            }
            maxPageSizeSeen.set(Math.max(maxPageSizeSeen.get(), page.size()));
            return page;
        }, 2000);

        TransactionImportDedup.Index oneShot = new TransactionImportDedup.Index(all);
        for (int i = 0; i < 2000; i++) {
            Transaction probe = makeTx(rnd, 1700000000000L, true);
            assertEquals(oneShot.isDuplicate(probe), batched.isDuplicate(probe));
        }

        assertTrue("Should page through cursor (expected 4 fetches for 5000 rows at 2000/page), got " + fetchCalls.get(),
                fetchCalls.get() == 3 || fetchCalls.get() == 4);
        assertEquals("At most pageSize entities in memory per fetch", 2000, maxPageSizeSeen.get());
    }

    @Test
    public void amountThresholdAndCaseInsensitiveOrderNoPreserved() {
        Transaction a = new Transaction();
        a.id = 1; a.date = 1000L; a.type = 0; a.amount = 10.0; a.assetId = 5;
        a.category = "购物"; a.remark = "订单号 ABC123456";

        TransactionImportDedup.Index index = new TransactionImportDedup.Index(Arrays.asList(a));

        Transaction b = new Transaction();
        b.id = 2; b.date = 999999999L; b.type = 0; b.amount = 10.005; b.assetId = 999;
        b.category = "其他"; b.remark = "订单号 abc123456"; // 单号忽略大小写、类型金额一致即可
        assertTrue(index.isDuplicate(b));

        b.amount = 10.02; // 超出 0.01 容差
        assertFalse(index.isDuplicate(b));

        assertTrue(TransactionImportDedup.isDuplicate(withAmount(b, 10.0), Arrays.asList(a)));
    }

    private static Transaction withAmount(Transaction src, double amount) {
        Transaction t = new Transaction();
        t.id = src.id; t.date = src.date; t.type = src.type; t.amount = amount; t.assetId = src.assetId;
        t.category = src.category; t.remark = src.remark;
        return t;
    }
}
