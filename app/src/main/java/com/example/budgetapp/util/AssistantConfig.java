package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.database.RenewalItem;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AssistantConfig {
    private static final String PREF_NAME = "app_prefs";

    private static final String KEY_RENEWAL_LIST = "key_renewal_list_json";
    // 基础功能 Key
    private static final String KEY_ENABLE = "key_enable_auto_track";
    private static final String KEY_ENABLE_ASSETS = "key_enable_assets_module";
    private static final String KEY_DEFAULT_ASSET_ID = "key_default_asset_id";
    private static final String KEY_AUTO_TRACK_ALLOWLIST_MODE = "key_auto_track_allowlist_mode";
    private static final String KEY_AUTO_TRACK_ALLOWLIST_PACKAGES = "key_auto_track_allowlist_packages";

    // 自动记账附加功能开关 Key
    private static final String KEY_AUTO_MEAL_TIME = "key_auto_track_meal_time";
    private static final String KEY_AUTO_LOCATION = "key_auto_track_location";
    private static final String KEY_AUTO_LINK_ACCOUNT = "key_auto_track_link_account";
    private static final String KEY_AUTO_MEMORY_CATEGORY = "key_auto_track_memory_category";
    private static final String KEY_AUTO_SCREENSHOT_BILL = "key_auto_track_screenshot_bill";
    private static final String KEY_AUTO_DUPLICATE_HINT = "key_auto_track_duplicate_hint";
    private static final String KEY_AUTO_TAG = "key_auto_track_auto_tag";
    private static final String KEY_LARGE_AMOUNT_CONFIRM = "key_auto_track_large_amount_confirm";
    private static final String KEY_SILENT_POST_TOAST = "key_auto_track_silent_post_toast";
    private static final String KEY_AUTO_STRIP_ORDER_NO = "key_auto_track_strip_order_no";
    private static final String KEY_LOW_CONFIDENCE_CONFIRM = "key_auto_track_low_confidence_confirm";
    private static final String KEY_AUTO_TRACK_SILENT_POST = "key_auto_track_silent_post";
    private static final String KEY_SEAMLESS_AI_FALLBACK = "key_auto_track_seamless_ai_fallback";
    private static final String KEY_REFUND_MATCH_HINT = "key_auto_track_refund_match_hint";

    // 关键字管理 Key
    private static final String KEY_KEYWORDS_EXPENSE = "key_keywords_expense";
    private static final String KEY_KEYWORDS_INCOME = "key_keywords_income";

    // 薪资配置 Key
    private static final String KEY_WEEKDAY_RATE = "weekday_overtime_rate";
    private static final String KEY_HOLIDAY_RATE = "holiday_overtime_rate";
    private static final String KEY_MONTHLY_BASE_SALARY = "monthly_base_salary";

    // 自动续费配置 Key
    private static final String KEY_AUTO_RENEWAL_PERIOD = "auto_renewal_period";
    private static final String KEY_AUTO_RENEWAL_MONTH = "auto_renewal_month";
    private static final String KEY_AUTO_RENEWAL_DAY = "auto_renewal_day";
    private static final String KEY_AUTO_RENEWAL_OBJECT = "auto_renewal_object";
    private static final String KEY_AUTO_RENEWAL_AMOUNT = "auto_renewal_amount";
    private static final String KEY_LAST_RENEWAL_DATE = "last_renewal_executed_date";

    private final SharedPreferences prefs;

    public AssistantConfig(Context context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // --- 获取所有续费项目 ---
    public List<RenewalItem> getRenewalList() {
        List<RenewalItem> list = new ArrayList<>();
        String json = prefs.getString(KEY_RENEWAL_LIST, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                list.add(RenewalItem.fromJson(array.getString(i)));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return list;
    }

    // --- 保存所有续费项目 ---
    public void saveRenewalList(List<RenewalItem> list) {
        JSONArray array = new JSONArray();
        for (RenewalItem item : list) {
            array.put(item.toJson());
        }
        prefs.edit().putString(KEY_RENEWAL_LIST, array.toString()).apply();
    }

    // --- 自动记账总开关 ---
    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLE, false);
    }

    public void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLE, enabled).apply();
    }

    // --- 资产模块开关 ---
    public boolean isAssetsEnabled() {
        return prefs.getBoolean(KEY_ENABLE_ASSETS, true);
    }

    public void setAssetsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLE_ASSETS, enabled).apply();
    }

    // --- 默认资产设置 ---
    public int getDefaultAssetId() {
        return prefs.getInt(KEY_DEFAULT_ASSET_ID, -1);
    }

    public void setDefaultAssetId(int id) {
        prefs.edit().putInt(KEY_DEFAULT_ASSET_ID, id).apply();
    }

    // --- 关键字管理 ---
    public Set<String> getExpenseKeywords() {
        return new HashSet<>(prefs.getStringSet(KEY_KEYWORDS_EXPENSE, new HashSet<>()));
    }

    public void addExpenseKeyword(String keyword) {
        Set<String> current = getExpenseKeywords();
        current.add(keyword);
        prefs.edit().putStringSet(KEY_KEYWORDS_EXPENSE, current).apply();
    }

    public void removeExpenseKeyword(String keyword) {
        Set<String> current = getExpenseKeywords();
        current.remove(keyword);
        prefs.edit().putStringSet(KEY_KEYWORDS_EXPENSE, current).apply();
    }

    public Set<String> getIncomeKeywords() {
        return new HashSet<>(prefs.getStringSet(KEY_KEYWORDS_INCOME, new HashSet<>()));
    }

    public void addIncomeKeyword(String keyword) {
        Set<String> current = getIncomeKeywords();
        current.add(keyword);
        prefs.edit().putStringSet(KEY_KEYWORDS_INCOME, current).apply();
    }

    public void removeIncomeKeyword(String keyword) {
        Set<String> current = getIncomeKeywords();
        current.remove(keyword);
        prefs.edit().putStringSet(KEY_KEYWORDS_INCOME, current).apply();
    }

    // --- 薪资与加班配置 ---
    public float getWeekdayOvertimeRate() {
        return prefs.getFloat(KEY_WEEKDAY_RATE, 0f);
    }

    public void setWeekdayOvertimeRate(float rate) {
        prefs.edit().putFloat(KEY_WEEKDAY_RATE, rate).apply();
    }

    public float getHolidayOvertimeRate() {
        return prefs.getFloat(KEY_HOLIDAY_RATE, 0f);
    }

    public void setHolidayOvertimeRate(float rate) {
        prefs.edit().putFloat(KEY_HOLIDAY_RATE, rate).apply();
    }

    public float getMonthlyBaseSalary() {
        return prefs.getFloat(KEY_MONTHLY_BASE_SALARY, 0f);
    }

    public void setMonthlyBaseSalary(float salary) {
        prefs.edit().putFloat(KEY_MONTHLY_BASE_SALARY, salary).apply();
    }

    // --- 自动续费相关设置 ---
    public String getAutoRenewalPeriod() {
        return prefs.getString(KEY_AUTO_RENEWAL_PERIOD, "Month");
    }

    public void setAutoRenewalPeriod(String period) {
        prefs.edit().putString(KEY_AUTO_RENEWAL_PERIOD, period).apply();
    }

    public int getAutoRenewalMonth() {
        return prefs.getInt(KEY_AUTO_RENEWAL_MONTH, 1);
    }

    public void setAutoRenewalMonth(int month) {
        prefs.edit().putInt(KEY_AUTO_RENEWAL_MONTH, month).apply();
    }

    public int getAutoRenewalDay() {
        return prefs.getInt(KEY_AUTO_RENEWAL_DAY, 1);
    }

    public void setAutoRenewalDay(int day) {
        prefs.edit().putInt(KEY_AUTO_RENEWAL_DAY, day).apply();
    }

    /**
     * 设置自动续费的具体月份和日期
     */
    public void setAutoRenewalDate(int month, int day) {
        prefs.edit()
                .putInt(KEY_AUTO_RENEWAL_MONTH, month)
                .putInt(KEY_AUTO_RENEWAL_DAY, day)
                .apply();
    }

    public String getAutoRenewalObject() {
        return prefs.getString(KEY_AUTO_RENEWAL_OBJECT, "");
    }

    public void setAutoRenewalObject(String object) {
        prefs.edit().putString(KEY_AUTO_RENEWAL_OBJECT, object).apply();
    }

    public float getAutoRenewalAmount() {
        return prefs.getFloat(KEY_AUTO_RENEWAL_AMOUNT, 0f);
    }

    public void setAutoRenewalAmount(float amount) {
        prefs.edit().putFloat(KEY_AUTO_RENEWAL_AMOUNT, amount).apply();
    }

    public String getLastRenewalDate() {
        return prefs.getString(KEY_LAST_RENEWAL_DATE, "");
    }

    public void setLastRenewalDate(String date) {
        prefs.edit().putString(KEY_LAST_RENEWAL_DATE, date).apply();
    }

    public boolean isDetailsEnabled() {
        return prefs.getBoolean("enable_details_module", true); // 默认开启或关闭，视您的需求而定
    }

    public void setDetailsEnabled(boolean enabled) {
        prefs.edit().putBoolean("enable_details_module", enabled).apply();
    }

    // --- 无障碍监听范围：智能白名单（默认开启） ---
    public boolean isAllowlistModeEnabled() {
        return prefs.getBoolean(KEY_AUTO_TRACK_ALLOWLIST_MODE, true);
    }

    public void setAllowlistModeEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_TRACK_ALLOWLIST_MODE, enabled).apply();
    }

    public Set<String> getAllowlistPackages() {
        Set<String> stored = prefs.getStringSet(KEY_AUTO_TRACK_ALLOWLIST_PACKAGES, null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }

    public void addAllowlistPackage(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return;
        Set<String> current = getAllowlistPackages();
        current.add(packageName.trim());
        prefs.edit().putStringSet(KEY_AUTO_TRACK_ALLOWLIST_PACKAGES, current).apply();
    }

    public void removeAllowlistPackage(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return;
        Set<String> current = getAllowlistPackages();
        if (current.remove(packageName.trim())) {
            prefs.edit().putStringSet(KEY_AUTO_TRACK_ALLOWLIST_PACKAGES, current).apply();
        }
    }

    public void setAllowlistPackages(Set<String> packages) {
        Set<String> copy = new HashSet<>();
        if (packages != null) {
            for (String pkg : packages) {
                if (pkg != null && !pkg.trim().isEmpty()) {
                    copy.add(pkg.trim());
                }
            }
        }
        prefs.edit().putStringSet(KEY_AUTO_TRACK_ALLOWLIST_PACKAGES, copy).apply();
    }

    // --- 自动记账附加功能开关 ---
    public boolean isAutoMealTimeEnabled() {
        return prefs.getBoolean(KEY_AUTO_MEAL_TIME, true);
    }

    public void setAutoMealTimeEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_MEAL_TIME, enabled).apply();
    }

    public boolean isAutoLocationEnabled() {
        return prefs.getBoolean(KEY_AUTO_LOCATION, false);
    }

    public void setAutoLocationEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_LOCATION, enabled).apply();
    }

    public boolean isAutoLinkAccountEnabled() {
        return prefs.getBoolean(KEY_AUTO_LINK_ACCOUNT, true);
    }

    public void setAutoLinkAccountEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_LINK_ACCOUNT, enabled).apply();
    }

    public boolean isAutoMemoryCategoryEnabled() {
        return prefs.getBoolean(KEY_AUTO_MEMORY_CATEGORY, true);
    }

    public void setAutoMemoryCategoryEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_MEMORY_CATEGORY, enabled).apply();
    }

    public boolean isAutoScreenshotBillEnabled() {
        return prefs.getBoolean(KEY_AUTO_SCREENSHOT_BILL, false);
    }

    public void setAutoScreenshotBillEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_SCREENSHOT_BILL, enabled).apply();
    }

    public boolean isAutoDuplicateHintEnabled() {
        return prefs.getBoolean(KEY_AUTO_DUPLICATE_HINT, true);
    }

    public void setAutoDuplicateHintEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_DUPLICATE_HINT, enabled).apply();
    }

    public boolean isAutoTagEnabled() {
        return prefs.getBoolean(KEY_AUTO_TAG, true);
    }

    public void setAutoTagEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_TAG, enabled).apply();
    }

    public boolean isLargeAmountConfirmEnabled() {
        return prefs.getBoolean(KEY_LARGE_AMOUNT_CONFIRM, true);
    }

    public void setLargeAmountConfirmEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_LARGE_AMOUNT_CONFIRM, enabled).apply();
    }

    public boolean isSilentPostToastEnabled() {
        return prefs.getBoolean(KEY_SILENT_POST_TOAST, true);
    }

    public void setSilentPostToastEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SILENT_POST_TOAST, enabled).apply();
    }

    public boolean isAutoStripOrderNoEnabled() {
        return prefs.getBoolean(KEY_AUTO_STRIP_ORDER_NO, true);
    }

    public void setAutoStripOrderNoEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_STRIP_ORDER_NO, enabled).apply();
    }

    public boolean isLowConfidenceConfirmEnabled() {
        return prefs.getBoolean(KEY_LOW_CONFIDENCE_CONFIRM, true);
    }

    public void setLowConfidenceConfirmEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_LOW_CONFIDENCE_CONFIRM, enabled).apply();
    }

    public boolean isAutoTrackSilentPostEnabled() {
        return prefs.getBoolean(KEY_AUTO_TRACK_SILENT_POST, false);
    }

    public void setAutoTrackSilentPostEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_TRACK_SILENT_POST, enabled).apply();
    }

    /** 无感 AI 兜底：节点为空或本地 OCR 失败时自动截屏交 AI，仍需确认后入账（默认关闭）。 */
    public boolean isSeamlessAiFallbackEnabled() {
        return prefs.getBoolean(KEY_SEAMLESS_AI_FALLBACK, false);
    }

    public void setSeamlessAiFallbackEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SEAMLESS_AI_FALLBACK, enabled).apply();
    }

    /** 疑似退款原单提示：收入类账单自动匹配近 90 天原单并提示手动抵扣（默认开启）。 */
    public boolean isRefundMatchHintEnabled() {
        return prefs.getBoolean(KEY_REFUND_MATCH_HINT, true);
    }

    public void setRefundMatchHintEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_REFUND_MATCH_HINT, enabled).apply();
    }

}