package com.example.budgetapp.database;

import androidx.room.Entity;
import androidx.room.PrimaryKey;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

@Entity(tableName = "asset_accounts")
public class AssetAccount {
    @PrimaryKey(autoGenerate = true)
    public int id;

    public String name;
    public double amount;

    // 0: 资产, 1: 负债, 2: 借出, 3: 理财, 4: 分期
    public int type;

    public long updateTime;
    public String currencySymbol;

    // 【新增】是否计入总资产 (默认 true，兼容老数据)
    public boolean isIncludedInTotal = true;

    // 【新增】资产背景颜色 (0: 默认, 1: 红色, 2: 绿色)
    public int colorType = 0;

    // ========== 新增：自定义颜色 HEX 值 ==========
    public String customColorHex = "";
    public String svgIcon = "";
    public String assetCategory = "";
    // ==========================================

    // === 新增理财专属字段 ===
    public boolean isFixedTerm; // true 定期, false 活期
    public int durationMonths;  // 存储时间(个月)
    public double interestRate; // 年利率(%)
    public double expectedReturn; // 预计结算最终资产

    public long depositDate; // <--- 【新增】存入时间(时间戳)

    // === 新增：计息方式 ===
    public boolean isCompoundInterest; // true 复利(利滚利), false 单利

    // === 新增：分期专属字段 (type == 4 时使用) ===
    public int totalInstallments = 0;        // 总期数
    public double installmentAmount = 0.0;   // 每期金额
    public String paidInstallments = "[]";   // 已还期数 JSON 数组，如 "[1,3,5]"

    // === 新增：负债 / 借出 / 分期 可选文字描述与多张图片备注 ===
    public String noteText = "";             // 可选文字描述
    public String photoPaths = "[]";         // 可选多张图片路径 JSON 数组

    // === 新增：信用卡 / 花呗 / 白条 账单日与还款日设置 (type == 1 时可选) ===
    public double creditLimit = 0.0;              // 信用额度（选填）
    public int billingDay = 0;                    // 每月账单日 1~28（0 表示未启用）
    public int repaymentDayType = 0;              // 0=每月固定日期, 1=账单日后固定N天
    public int repaymentDayValue = 0;             // 固定日期(1~28) 或 账单日后天数(1~45)
    public String repaymentHighlightColor = "";   // 日历还款日高亮颜色 HEX（空则默认 #FF9500）

    // 投资持仓（type == 3 可选）：JSON 保存标的代码/单位成本/持仓数量/盈亏偏差/是否计入总资产/最新报价/报价日
    @androidx.annotation.NonNull
    @androidx.room.ColumnInfo(defaultValue = "''")
    public String investmentHoldingJson = "";

    // 卡面背景标识："" 表示默认纯色卡片；catalog:<key> 表示卡面库条目；file:card_faces/<name> 表示自定义本地卡面
    @androidx.annotation.NonNull
    @androidx.room.ColumnInfo(defaultValue = "''")
    public String cardFace = "";

    // 手动排序权重：数值越小越靠前，用于资产页账户自定义排序（v47 新增）
    @androidx.annotation.NonNull
    @androidx.room.ColumnInfo(defaultValue = "0")
    public int sortOrder = 0;

    public boolean hasCreditBillingConfig() {
        return type == 1 && billingDay >= 1 && billingDay <= 31 && repaymentDayValue > 0;
    }

    /** 是否存在有效投资持仓（至少数量 > 0）。 */
    public boolean hasInvestmentPosition() {
        if (type != 3) return false;
        try {
            JSONObject holding = new JSONObject(investmentHoldingJson == null ? "" : investmentHoldingJson);
            return holding.optDouble("quantity", 0.0) > 0.0000001;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 最新市值；无有效持仓或尚无报价时回退到账户金额。 */
    public double investmentMarketValue() {
        if (!hasInvestmentPosition()) return amount;
        try {
            JSONObject holding = new JSONObject(investmentHoldingJson);
            double quantity = holding.optDouble("quantity", 0.0);
            double latestPrice = holding.optDouble("latestPrice", 0.0);
            double pnlOffset = holding.optDouble("pnlOffset", 0.0);
            if (quantity > 0.0 && latestPrice > 0.0) {
                return quantity * latestPrice + pnlOffset;
            }
        } catch (Exception ignored) {
        }
        return amount;
    }

    /** 持仓成本；无有效持仓时回退到账户金额。 */
    public double investmentCost() {
        if (!hasInvestmentPosition()) return amount;
        try {
            JSONObject holding = new JSONObject(investmentHoldingJson);
            double quantity = holding.optDouble("quantity", 0.0);
            double unitCost = holding.optDouble("unitCost", 0.0);
            if (quantity > 0.0 && unitCost > 0.0) return quantity * unitCost;
        } catch (Exception ignored) {
        }
        return amount;
    }

    /** 计入净资产的口径：关闭“盈亏计入总资产”时只按持仓成本计算。 */
    public double investmentValueForNetWorth() {
        if (!hasInvestmentPosition()) return amount;
        try {
            JSONObject holding = new JSONObject(investmentHoldingJson);
            if (!holding.optBoolean("includePnlInTotal", true)) {
                return investmentCost();
            }
        } catch (Exception ignored) {
        }
        return investmentMarketValue();
    }

    public AssetAccount() {
        this.name = "";
        this.amount = 0.0;
        this.type = 0;
        this.updateTime = System.currentTimeMillis();
        this.currencySymbol = "¥";
        this.isIncludedInTotal = true;
        this.customColorHex = "";
        this.svgIcon = "";
        this.assetCategory = "";
        this.paidInstallments = "[]";
        this.noteText = "";
        this.photoPaths = "[]";
        this.repaymentHighlightColor = "";
        this.investmentHoldingJson = "";
    }

    @androidx.room.Ignore
    public AssetAccount(String name, double amount, int type) {
        this.name = name;
        this.amount = amount;
        this.type = type;
        this.updateTime = System.currentTimeMillis();
        this.currencySymbol = "¥";
    }

    // ========== 分期相关辅助方法 ==========
    
    /**
     * 获取已还期数列表
     */
    public List<Integer> getPaidInstallmentsList() {
        try {
            JSONArray array = new JSONArray(paidInstallments);
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                list.add(array.getInt(i));
            }
            return list;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * 设置已还期数列表
     */
    public void setPaidInstallmentsList(List<Integer> list) {
        try {
            JSONArray array = new JSONArray(list);
            paidInstallments = array.toString();
        } catch (Exception e) {
            paidInstallments = "[]";
        }
    }

    /**
     * 获取剩余期数
     */
    public int getRemainingInstallments() {
        if (type != 4) return 0;
        return totalInstallments - getPaidInstallmentsList().size();
    }

    /**
     * 获取剩余应还金额
     */
    public double getRemainingAmount() {
        if (type != 4) return amount;
        return getRemainingInstallments() * installmentAmount;
    }

    /**
     * 获取总金额
     */
    public double getTotalAmount() {
        if (type != 4) return amount;
        return totalInstallments * installmentAmount;
    }

    /**
     * 获取已还金额
     */
    public double getPaidAmount() {
        if (type != 4) return 0;
        return getPaidInstallmentsList().size() * installmentAmount;
    }

    /**
     * 获取图片备注路径列表
     */
    public List<String> getPhotoPathsList() {
        List<String> list = new ArrayList<>();
        if (photoPaths == null || photoPaths.trim().isEmpty()) return list;
        try {
            JSONArray array = new JSONArray(photoPaths);
            for (int i = 0; i < array.length(); i++) {
                String p = array.optString(i, "").trim();
                if (!p.isEmpty()) list.add(p);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    /**
     * 设置图片备注路径列表
     */
    public void setPhotoPathsList(List<String> list) {
        try {
            JSONArray array = new JSONArray();
            if (list != null) {
                for (String p : list) {
                    if (p != null && !p.trim().isEmpty()) {
                        array.put(p.trim());
                    }
                }
            }
            photoPaths = array.toString();
        } catch (Exception e) {
            photoPaths = "[]";
        }
    }
}
