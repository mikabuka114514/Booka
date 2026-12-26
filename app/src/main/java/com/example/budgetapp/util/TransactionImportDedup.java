package com.example.budgetapp.util;

import com.example.budgetapp.database.Transaction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 导入/恢复场景的账单查重（与自动记账指纹库口径分离，但补充单号与账户维度）。
 *
 * <p>判重策略：</p>
 * <ul>
 *   <li>备注里带单号（历史数据/外部账单）：双方单号都存在时，单号相同且类型、金额一致即视为重复
 *       （即使分类/备注被改过或时间差几毫秒）；单号不同则直接判为两笔不同交易，不再被字段“碰巧相同”误吞；</li>
 *   <li>没有单号可比时：date（精确毫秒）+ type + 金额（±0.01）+ category + subCategory + note
 *       + 剥离单号后的 remark + assetId 全部一致才判为重复；同毫秒同额但账户不同不再误判；</li>
 *   <li>索引按 date|type 分桶、按单号单独建表，避免大账本导入时 O(M×N) 全表扫描与重复正则剥离；
 *       桶内 Entry 只保存必要散字段而不强引用完整 Transaction 实体，显著降低 5 万级账本查重驻留内存。</li>
 * </ul>
 */
public final class TransactionImportDedup {

    /** 备注中的单号：「交易单号 123」「单号：abc-123」等。 */
    private static final Pattern REMARK_ORDER_NO = Pattern.compile(
            "(?:交易|商户|商家|付款|收款|转账|支付|退款)?单号\\s*[:：]?\\s*([A-Za-z0-9_\\-]{6,})");

    /** 备注/文本里另一种写法：「订单号 123」「交易订单号 123」。 */
    private static final Pattern LABEL_ORDER_NO = Pattern.compile(
            "(?:交易订单号|商家订单号|业务流水号|订单号|交易号|流水号|凭证号|订单编号)"
                    + "[\\s:：]*([A-Za-z0-9\\-_]{6,64})");

    private TransactionImportDedup() {
    }

    public static String extractOrderNo(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = REMARK_ORDER_NO.matcher(text);
        if (m.find()) return m.group(1) == null ? "" : m.group(1).trim();
        Matcher m2 = LABEL_ORDER_NO.matcher(text);
        if (m2.find()) return m2.group(1) == null ? "" : m2.group(1).trim();
        return "";
    }

    /** 按主键游标分页提供既有账单的数据源（不绑定具体 DAO，便于纯 JVM 测试与流式喂入）。 */
    public interface TransactionPageSource {
        List<Transaction> fetchPage(long afterId, int limit);
    }

    /**
     * 分批构建查重索引：每页查询后立即抽取散字段并释放整页实体引用，堆内同一时刻最多驻留 pageSize 条实体。
     * 单号规则、字段比对结果与一次性构造 {@link Index#Index(List)} 完全一致。
     */
    public static Index buildBatched(TransactionPageSource source, int pageSize) {
        Index index = new Index();
        if (source == null) return index;
        int effectiveLimit = Math.max(1, pageSize);
        long lastId = 0L;
        while (true) {
            List<Transaction> page = source.fetchPage(lastId, effectiveLimit);
            if (page == null || page.isEmpty()) break;
            long maxIdInPage = lastId;
            for (Transaction t : page) {
                if (t == null) continue;
                index.add(t);
                if (t.id > maxIdInPage) maxIdInPage = t.id;
            }
            if (maxIdInPage <= lastId) {
                // 防御：数据源未按 id 递增返回或 lastId 边界异常时停止翻页，避免死循环
                break;
            }
            lastId = maxIdInPage;
            if (page.size() < effectiveLimit) break;
        }
        return index;
    }

    /** 预构建的查重索引：构建一次 O(N)，之后每条待导入账单平均 O(1) 查询。 */
    public static final class Index {
        private final Map<String, List<Entry>> byDateType = new HashMap<>();
        private final Map<String, List<Entry>> byOrderNo = new HashMap<>();

        public Index() {
        }

        public Index(List<Transaction> existing) {
            if (existing != null) {
                for (Transaction t : existing) add(t);
            }
        }

        public void add(Transaction tx) {
            if (tx == null) return;
            addFields(tx.date, tx.type, tx.amount, tx.assetId, tx.category, tx.subCategory, tx.note, tx.remark);
        }

        public void addFields(long date, int type, double amount, int assetId,
                              String category, String subCategory, String note, String remark) {
            Entry e = new Entry(date, type, amount, assetId, category, subCategory, note, remark);
            addTo(byDateType, e.bucketKey, e);
            if (!e.orderNo.isEmpty()) {
                addTo(byOrderNo, e.orderNo.toUpperCase(Locale.ROOT), e);
            }
        }

        public boolean isDuplicate(Transaction newTx) {
            if (newTx == null) return false;
            return isDuplicateFields(newTx.date, newTx.type, newTx.amount, newTx.assetId,
                    newTx.category, newTx.subCategory, newTx.note, newTx.remark);
        }

        public boolean isDuplicateFields(long date, int type, double amount, int assetId,
                                         String category, String subCategory, String note, String remark) {
            Entry in = new Entry(date, type, amount, assetId, category, subCategory, note, remark);
            // 1) 单号优先：双方都有单号时，只信单号
            if (!in.orderNo.isEmpty()) {
                List<Entry> sameOrder = byOrderNo.get(in.orderNo.toUpperCase(Locale.ROOT));
                if (sameOrder != null) {
                    for (Entry ext : sameOrder) {
                        if (ext.type == in.type
                                && Math.abs(ext.amount - in.amount) < 0.01) {
                            return true;
                        }
                    }
                }
            }
            // 2) 回退字段比对：无单号或仅一方有单号时按严格字段相等判断
            List<Entry> bucket = byDateType.get(in.bucketKey);
            if (bucket == null) return false;
            for (Entry ext : bucket) {
                if (!ext.orderNo.isEmpty() && !in.orderNo.isEmpty()) {
                    if (!ext.orderNo.equalsIgnoreCase(in.orderNo)) continue; // 明确不同单号：不是同一笔
                }
                if (matchesFields(ext, in)) return true;
            }
            return false;
        }

        private static boolean matchesFields(Entry ext, Entry in) {
            return ext.date == in.date
                    && ext.type == in.type
                    && Math.abs(ext.amount - in.amount) < 0.01
                    && ext.assetId == in.assetId
                    && Objects.equals(ext.category, in.category)
                    && Objects.equals(ext.subCategory, in.subCategory)
                    && Objects.equals(ext.note, in.note)
                    && Objects.equals(ext.strippedRemark, in.strippedRemark);
        }

        private static void addTo(Map<String, List<Entry>> map, String key, Entry e) {
            List<Entry> list = map.get(key);
            if (list == null) {
                list = new ArrayList<>();
                map.put(key, list);
            }
            list.add(e);
        }
    }

    private static final class Entry {
        final long date;
        final int type;
        final double amount;
        final int assetId;
        final String category;
        final String subCategory;
        final String note;
        final String strippedRemark;
        final String orderNo;
        final String bucketKey;

        Entry(long date, int type, double amount, int assetId,
              String category, String subCategory, String note, String remark) {
            this.date = date;
            this.type = type;
            this.amount = amount;
            this.assetId = assetId;
            this.category = category;
            this.subCategory = subCategory;
            this.note = note;
            this.strippedRemark = RemarkText.stripOrderNo(remark);
            this.orderNo = extractOrderNo(remark);
            this.bucketKey = date + "|" + type;
        }
    }

    /** 一次性查重（内部临时建紧凑散字段索引）；批量导入请复用 {@link Index}。 */
    public static boolean isDuplicate(Transaction newTx, List<Transaction> existingList) {
        if (newTx == null || existingList == null || existingList.isEmpty()) return false;
        return new Index(existingList).isDuplicate(newTx);
    }
}
