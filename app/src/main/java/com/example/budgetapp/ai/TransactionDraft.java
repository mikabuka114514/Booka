package com.example.budgetapp.ai;

import com.example.budgetapp.database.Transaction;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class TransactionDraft {
    public int type;
    public double amount;
    public String category;
    public String subCategory;
    public String note; // AI 解析出的备注文本
    /** 交易对方 / 商户名（与摘要分开保存，不新增数据库列）。 */
    public String merchant = "";
    /** 商品 / 用途摘要。 */
    public String summary = "";
    /** AI 对其识别与分类结果的置信度 [0,1]；缺省为 0，不能据此自动入账。 */
    public double confidence = 0d;
    /** AI 给出的简短分类依据，用于待确认队列解释。 */
    public String classificationReason = "";
    /** 当现有分类无合适匹配时，AI 建议新建的一级分类。 */
    public String suggestedCategory = "";
    /** 当现有分类无合适匹配时，AI 建议新建的二级分类。 */
    public String suggestedSubCategory = "";
    /** AI 建议新建分类的简短原因。 */
    public String suggestedCategoryReason = "";
    /** 内部分类来源（AI / 用户规则 / 历史记忆等）。 */
    public String decisionSource = "";
    /** 候选分类（一级/二级），最多 3 个。 */
    public List<String> candidates = new ArrayList<>();
    /** AI 是否真的从凭证中读到了日期；缺省 false（不能把系统当前时间当成凭证日期）。 */
    public boolean dateExplicit = false;
    /** AI 未能给出有效科目时，Mapper 是否使用了兜底桶（兜底结果禁止自动入账）。 */
    public boolean categoryFallback = false;
    /** success / failed / cancelled / non_bill / unknown。 */
    public String documentStatus = "";
    /** 批量识别时用于对齐请求与响应。 */
    public String externalId = "";
    /** Per-item payment identity returned by OCR/AI, kept separate from the batch correlation id. */
    public String orderId = "";
    public String transactionId = "";
    /** 命中了用户显式规则（强证据，可与 AI 结果交叉校验）。 */
    public boolean userRuleApplied = false;
    /** 草稿是否来自在线 AI 模型（供统一引擎区分 AI 置信度与本地规则证据）。 */
    public boolean aiGenerated = false;
    public long date;
    public int assetId;
    public String currencySymbol;
    public boolean excludeFromBudget;
    public boolean excludeFromStats; // 不计入收支统计（如特殊往来/退款冲正）
    /** 退款冲正：不得当作普通收入自动入账。 */
    public boolean refundInflow = false;
    public String specialTag; // 层 2 特殊标记（如「还款」「退款冲正」）
    public String photoPath; // 截图保存路径
    public long ledgerId = 0L; // 所属账本ID（0表示按路由规则默认分配）
    
    // 转账相关字段
    public boolean isTransfer; // 是否为转账
    public String fromAsset; // 转出资产名称（AI识别的原始文本）
    public String toAsset; // 转入资产名称（AI识别的原始文本）
    public int fromAssetId; // 转出资产ID
    public int toAssetId; // 转入资产ID
    public double discount; // 优惠金额（如还款优惠）

    public Transaction toTransaction() {
        Transaction transaction = new Transaction();
        transaction.date = date;
        transaction.type = type;
        transaction.amount = amount;
        transaction.category = category;
        transaction.subCategory = subCategory;

        // 1. 格式化当前时间为 "MM-dd HH:mm " (注意末尾有一个空格)
        SimpleDateFormat sdf = new SimpleDateFormat("MM-dd HH:mm ", Locale.getDefault());
        String timePrefix = sdf.format(new Date(date));

        // 2. 将“时间前缀”与“AI提取的备注”拼接，存入“记录标识”(note 字段)
        String parsedNote = note == null ? "" : note.trim();
        transaction.note = timePrefix + parsedNote;

        // 3. remark 记录层 2 特殊标记（如有），否则留空
        transaction.remark = specialTag == null ? "" : specialTag.trim();

        if (type == 2 || isTransfer) {
            // 转账草稿：assetId 为转出账户、targetAssetId 为转入账户；amount 存优惠后实扣、targetAmount 存目标入账额
            int fromId = fromAssetId > 0 ? fromAssetId : assetId;
            double discountAmount = Double.isFinite(discount) && discount > 0.0 ? discount : 0.0;
            transaction.type = 2;
            transaction.category = (category == null || category.isEmpty()) ? "资产互转" : category;
            transaction.subCategory = "";
            transaction.assetId = fromId;
            transaction.targetAssetId = toAssetId;
            transaction.amount = Math.max(0.0, amount - discountAmount);
            transaction.targetAmount = amount;
        } else {
            transaction.assetId = assetId;
        }
        transaction.currencySymbol = currencySymbol;
        transaction.excludeFromBudget = excludeFromBudget;
        transaction.excludeFromStats = excludeFromStats;
        transaction.photoPath = photoPath == null ? "" : photoPath;
        transaction.targetObject = "";
        if (ledgerId > 0L) {
            transaction.ledgerId = ledgerId;
        }

        return transaction;
    }
}
