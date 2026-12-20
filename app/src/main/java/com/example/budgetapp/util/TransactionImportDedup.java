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
 *   <li>索引按 date|type 分桶、按单号单独建表，避免大账本导入时 O(M×N) 全表扫描与重复正则剥离。</li>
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
            Entry e = new Entry(tx);
            addTo(byDateType, e.bucketKey, e);
            if (!e.orderNo.isEmpty()) {
                addTo(byOrderNo, e.orderNo.toUpperCase(Locale.ROOT), e);
            }
        }

        public boolean isDuplicate(Transaction newTx) {
            if (newTx == null) return false;
            Entry in = new Entry(newTx);
            // 1) 单号优先：双方都有单号时，只信单号
            if (!in.orderNo.isEmpty()) {
                List<Entry> sameOrder = byOrderNo.get(in.orderNo.toUpperCase(Locale.ROOT));
                if (sameOrder != null) {
                    for (Entry ext : sameOrder) {
                        if (ext.tx.type == in.tx.type
                                && Math.abs(ext.tx.amount - in.tx.amount) < 0.01) {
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
            return ext.tx.date == in.tx.date
                    && ext.tx.type == in.tx.type
                    && Math.abs(ext.tx.amount - in.tx.amount) < 0.01
                    && ext.tx.assetId == in.tx.assetId
                    && Objects.equals(ext.tx.category, in.tx.category)
                    && Objects.equals(ext.tx.subCategory, in.tx.subCategory)
                    && Objects.equals(ext.tx.note, in.tx.note)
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
        final Transaction tx;
        final String strippedRemark;
        final String orderNo;
        final String bucketKey;

        Entry(Transaction tx) {
            this.tx = tx;
            this.strippedRemark = RemarkText.stripOrderNo(tx.remark);
            this.orderNo = extractOrderNo(tx.remark);
            this.bucketKey = tx.date + "|" + tx.type;
        }
    }

    /** 一次性查重（内部临时建索引）；批量导入请复用 {@link Index}。 */
    public static boolean isDuplicate(Transaction newTx, List<Transaction> existingList) {
        if (newTx == null || existingList == null || existingList.isEmpty()) return false;
        return new Index(existingList).isDuplicate(newTx);
    }
}