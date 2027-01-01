package com.example.budgetapp;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetSnapshot;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.ImportBatch;
import com.example.budgetapp.database.ImportBatchItem;
import com.example.budgetapp.database.RenewalItem;
import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.ReimbursementClaimDao;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimPayout;
import com.example.budgetapp.database.SavingPlan;
import com.example.budgetapp.database.SavingPlanEntry;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.TransactionImportDedup;
import com.example.budgetapp.importbatch.ImportBatchFingerprint;
import com.example.budgetapp.importbatch.ImportBatchManager;
import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import com.example.budgetapp.util.SimpleExcelReader;
import com.example.budgetapp.util.SimpleXlsxWriter;

public class BackupManager {

    private static final String JSON_FILE_NAME = "backup_data.json";
    public static final String WEBDAV_PREFS_NAME = "webdav_prefs";
    public static final String KEY_WEBDAV_SYNC_DIRTY = "webdav_sync_dirty";
    public static final String KEY_WEBDAV_LAST_ERROR = "webdav_last_error";
    private static final String WEBDAV_DATA_FILE = "budget_backup.zip";
    private static final String WEBDAV_DATA_TMP_FILE = "budget_backup.zip.tmp";
    private static final long AUTO_SYNC_DEBOUNCE_MS = 3000L;
    private static final long[] AUTO_SYNC_RETRY_DELAYS_MS = new long[]{15_000L, 60_000L};
    private static final ScheduledExecutorService AUTO_SYNC_SCHEDULER =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "WebDavAutoSync");
                t.setDaemon(true);
                return t;
            });
    private static final okhttp3.OkHttpClient WEBDAV_HTTP_CLIENT = new okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
    private static final Object AUTO_SYNC_LOCK = new Object();
    private static final Object UPLOAD_MUTEX = new Object();
    /** 已确认服务端不支持 MOVE 的 WebDAV 目录（如返回 409/405）：后续直接 PUT 覆盖，避免每次都先传 .tmp 再回退。 */
    private static final java.util.Set<String> WEBDAV_MOVE_UNSUPPORTED_DIRS =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final String KEY_WEBDAV_VERIFIED_DIR = "webdav_last_mkcol_dir";
    private static final String KEY_WEBDAV_MOVE_UNSUPPORTED_SET = "webdav_move_unsupported_dirs";
    private static final String WEBDAV_TMP_DIR_NAME = "webdav_tmp";
    private static final long WEBDAV_TEMP_ZIP_MAX_AGE_MS = 24L * 60L * 60L * 1000L;
    /**
     * 备份 JSON 解析字符上限（64M 字符，UTF-16 堆内存约 128MB）：
     * 普通单人账本（300~500 字符/条）可容纳约 13~20 万条记录，同时拦截恶意 ZIP 炸弹 / 异常超大响应。
     */
    private static final int MAX_BACKUP_JSON_CHARS = 64 * 1024 * 1024;

    /** 备份文本读取超过 {@link #MAX_BACKUP_JSON_CHARS} 时抛出的专用异常（避免依赖文案匹配）。 */
    static final class BackupTooLargeException extends IOException {
        BackupTooLargeException(String label, int maxChars) {
            super(label + "内容过大，已超过安全上限（"
                    + (maxChars / (1024 * 1024)) + "M 字符），已拒绝解析");
        }
    }
    /** 本地数据变更代数：每次用户数据变更触发自动同步时 +1，用于判断重试时能否复用上次未传成功的 zip。 */
    private static final AtomicLong DATA_DIRTY_GENERATION = new AtomicLong(0L);
    /** 上次自动上传未成功、留待 15s/60s 重试复用的临时 zip（上传成功或彻底放弃时立即删除）。 */
    private static File cachedAutoZipFile = null;
    private static String cachedAutoZipDirUrl = null;
    private static long cachedAutoZipGeneration = -1L;
    private static long cachedAutoZipCreatedAt = 0L;
    private static ScheduledFuture<?> pendingAutoSyncTask = null;
    private static final AtomicBoolean isAutoUploading = new AtomicBoolean(false);
    private static final AtomicBoolean hasPendingAfterUpload = new AtomicBoolean(false);
    private static final AtomicInteger autoSyncRetryCount = new AtomicInteger(0);
    private static final AtomicInteger restoreDepth = new AtomicInteger(0);

    /**
     * 导出“通用表格”导入模板。
     *
     * <p>模板列名与 {@code util/BookkeepingFileParser.kt} 的表头别名保持兼容：
     * 日期、收支、金额、分类、二级分类、账户、备注、币种、位置。位置列在
     * Transaction 增加 location 字段后由导入器写入独立位置栏，避免混入备注。</p>
     */
    public static void exportImportTemplate(Context context, Uri uri) throws Exception {
        if (context == null || uri == null) {
            throw new IllegalArgumentException("context/uri is null");
        }
        try (OutputStream output = context.getContentResolver().openOutputStream(uri)) {
            if (output == null) {
                throw new IOException("无法打开模板输出文件");
            }

            String[] headers = {
                    "日期", "收支", "金额", "分类", "二级分类", "账户", "备注", "币种", "位置", "付款人"
            };
            String[][] samples = {
                    {"2026-01-15 12:30", "支出", "25.00", "餐饮", "午餐", "微信零钱", "示例：午餐（导入前请删除）", "CNY", "", ""},
                    {"2026-01-16 09:00", "收入", "8000.00", "工资", "", "招商银行(1234)", "示例：工资（导入前请删除）", "CNY", "", ""},
                    {"2026-01-17 18:00", "转账", "500.00", "资产互转", "", "微信零钱→支付宝余额", "示例：内部转账（导入前请删除）", "CNY", "", ""}
            };
            List<List<SimpleXlsxWriter.CellValue>> templateRows = new ArrayList<>();
            int[] templateWidths = new int[headers.length];
            List<SimpleXlsxWriter.CellValue> headerRow = new ArrayList<>(headers.length);
            for (int i = 0; i < headers.length; i++) {
                headerRow.add(SimpleXlsxWriter.CellValue.str(headers[i]));
                templateWidths[i] = Math.max(12, headers[i].length() * 4 + 6);
            }
            templateRows.add(headerRow);
            for (String[] sample : samples) {
                List<SimpleXlsxWriter.CellValue> r = new ArrayList<>(sample.length);
                for (String val : sample) {
                    r.add(SimpleXlsxWriter.CellValue.str(val));
                }
                templateRows.add(r);
            }

            String[][] helpRowsData = {
                    {"字段", "填写说明"},
                    {"日期", "必填，支持 yyyy-MM-dd 或 yyyy-MM-dd HH:mm"},
                    {"收支", "支出 / 收入 / 转账；转账请把资产互转写到分类列"},
                    {"金额", "必填，正数；不要带千分位逗号，可带两位小数"},
                    {"分类", "一级分类，例如 餐饮、交通、购物；转账填 资产互转"},
                    {"二级分类", "可选，例如 午餐、地铁"},
                    {"账户", "可选，填已有账户名或卡名(尾号)；不存在时按导入规则处理"},
                    {"备注", "可选，商户/用途；单号不会写入备注"},
                    {"币种", "可选，CNY/USD 等；留空按人民币"},
                    {"位置", "可选，地址/门店位置；独立保存，不混入备注"},
                    {"付款人", "可选，付款人/角色；独立保存，不混入备注"},
                    {"重要", "本工作表中的示例行仅用于说明，导入前请删除示例行；「填写说明」工作表导入时会自动忽略。"}
            };
            List<List<SimpleXlsxWriter.CellValue>> helpRows = new ArrayList<>(helpRowsData.length);
            for (String[] pair : helpRowsData) {
                List<SimpleXlsxWriter.CellValue> r = new ArrayList<>(2);
                r.add(SimpleXlsxWriter.CellValue.str(pair[0]));
                r.add(SimpleXlsxWriter.CellValue.str(pair[1]));
                helpRows.add(r);
            }

            List<SimpleXlsxWriter.SheetSpec> sheets = new ArrayList<>(2);
            sheets.add(new SimpleXlsxWriter.SheetSpec("账单模板", templateRows, templateWidths, true));
            sheets.add(new SimpleXlsxWriter.SheetSpec("填写说明", helpRows, new int[]{18, 72}, true));
            SimpleXlsxWriter.write(output, sheets);
        }
    }

    // ============================================================================================
    // ZIP 导出/导入 (JSON格式)
    // ============================================================================================
    public static void exportToZip(Context context, Uri uri, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) throws Exception {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();
        if (goals == null) goals = new ArrayList<>();
        Gson gson = new Gson();
        
        BackupData data = new BackupData(transactions, assets, goals);
        
        List<String> expenseCats = CategoryManager.getExpenseCategories(context);
        List<String> incomeCats = CategoryManager.getIncomeCategories(context);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;

        Map<String, List<String>> subMap = new HashMap<>();
        List<String> allCats = new ArrayList<>(expenseCats);
        allCats.addAll(incomeCats);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                subMap.put(parent, subs);
            }
        }
        data.subCategoryMap = subMap;

        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        List<String> ruleStrings = new ArrayList<>();
        for (AutoAssetManager.AssetRule rule : rules) {
            ruleStrings.add(rule.toString());
        }
        data.autoAssetRules = ruleStrings;

        AssistantConfig config = new AssistantConfig(context);
        BackupData.AssistantConfigData configData = new BackupData.AssistantConfigData();
        configData.enableAutoTrack = config.isEnabled();
//        configData.enableRefund = config.isRefundEnabled();
        configData.enableAssets = config.isAssetsEnabled();
        configData.defaultAssetId = config.getDefaultAssetId();
        configData.expenseKeywords = config.getExpenseKeywords();
        configData.incomeKeywords = config.getIncomeKeywords();
        configData.weekdayRate = config.getWeekdayOvertimeRate();
        configData.holidayRate = config.getHolidayOvertimeRate();
        configData.monthlyBaseSalary = config.getMonthlyBaseSalary();
        
        data.assistantConfig = configData;

        // 【新增】保存自动续费列表
        data.renewalList = config.getRenewalList();

        // 【周期记账】保存周期记账规则 & 【多账本 / AA】保存账本与 AA 数据
        AppDatabase db = AppDatabase.getDatabase(context);
        List<com.example.budgetapp.database.RecurringRule> recurringRules = db.recurringRuleDao().getAllRulesSync();
        data.recurringRules = recurringRules;
        data.bigItems = db.bigItemDao().getAllBigItemsSync();
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(context)) {
            throw new IllegalStateException("演示模式下禁止导出备份");
        }
        data.ledgers = sanitizeLedgersForBackup(db.ledgerDao().getAllLedgersSync());
        data.aaMembers = db.aaLedgerDao().getAllMembersGlobalSync();
        data.aaExpenses = db.aaLedgerDao().getAllExpensesGlobalSync();
        populateV9Data(db, data);

        // 【修复】携带原始数据类型保存 SharedPreferences；密码/密钥/Token 等敏感键不随备份导出
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        data.appPreferences = com.example.budgetapp.util.PrefItemCodec.collectFromMap(
                prefs.getAll(), BackupManager::isSensitivePrefKey);

        String jsonString = gson.toJson(data);
        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri);
             ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            ZipEntry entry = new ZipEntry(JSON_FILE_NAME);
            zos.putNextEntry(entry);
            zos.write(jsonString.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

    }



    // ============================================================================================
    // 一木记账账单导入 (支持 xls/xlsx)
    // ============================================================================================
    public static BackupData importFromYimu(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取现有的分类结构
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        // 使用轻量级 SimpleExcelReader 读取 Excel（.xlsx 零依赖 / .xls 走 jxl）
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            SimpleExcelReader.WorkbookData workbook = SimpleExcelReader.read(inputStream);
            SimpleExcelReader.SheetData sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IOException("Excel 文件不包含工作表");
            } // 默认读取第一个工作表
            boolean isDataSection = false;

            int timeIdx = -1, typeIdx = -1, amountIdx = -1, catIdx = -1, subCatIdx = -1, accountIdx = -1, remarkIdx = -1, ledgerIdx = -1;

            SimpleDateFormat sdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat sdf3 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

            for (List<String> row : sheet.rows) {
                if (row == null) continue;

                // 1. 寻找表头行，确定各列的索引
                if (!isDataSection) {
                    String firstCell = getCellText(row, 0);
                    if ("日期".equals(firstCell) || firstCell.contains("日期")) {
                        isDataSection = true;
                        for (int i = 0; i < row.size(); i++) {
                            String header = getCellText(row, i).trim();
                            if ("日期".equals(header)) timeIdx = i;
                            else if ("收支类型".equals(header)) typeIdx = i;
                            else if ("金额".equals(header)) amountIdx = i;
                            else if ("类别".equals(header)) catIdx = i;
                            else if ("二级分类".equals(header)) subCatIdx = i;
                            else if ("账户".equals(header) || "收支账户".equals(header)) accountIdx = i;
                            else if ("备注".equals(header)) remarkIdx = i;
                            else if ("所属账本".equals(header) || "账本".equals(header) || "账本名称".equals(header) || "账本名".equals(header)) ledgerIdx = i;
                        }
                    }
                    continue; // 表头行处理完毕，跳过本次循环
                }

                // 2. 解析数据行
                if (timeIdx == -1 || typeIdx == -1 || amountIdx == -1) continue; // 关键列缺失

                String timeStr = getCellText(row, timeIdx).trim().replace("/", "-");
                if (TextUtils.isEmpty(timeStr) || !timeStr.contains("-")) continue; // 无效时间直接跳过

                Transaction t = new Transaction();

                // === 解析时间 ===
                Date date = null;
                try {
                    date = sdf2.parse(timeStr);
                } catch (Exception ignored) {}
                if (date == null) {
                    try {
                        date = sdf1.parse(timeStr);
                    } catch (Exception ignored) {}
                }
                if (date == null) {
                    try {
                        date = sdf3.parse(timeStr);
                    } catch (Exception ignored) {}
                }
                if (date == null) {
                    date = new Date();
                }
                t.date = date.getTime();

                // === 备注与标识 ===
                // 将时间格式化为项目规范的 "MM-dd HH:mm"
                SimpleDateFormat noteDateFmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());
                String noteTimePart = noteDateFmt.format(date);

                // 提取备注并拼装记录标识
                String remarkStr = (remarkIdx != -1) ? getCellText(row, remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remarkStr)) {
                    t.note = noteTimePart;
                } else {
                    t.note = noteTimePart + " " + remarkStr;
                }

                // 收支类型
                String typeStr = (typeIdx != -1) ? getCellText(row, typeIdx).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else {
                    t.type = 0; // "支出" 默认当作 0
                }

                // 金额 (一木支出的金额可能带有负号，取绝对值)
                String amountStr = getCellText(row, amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = Math.abs(parseDoubleSafe(amountStr));

                // 类别处理
                String category = (catIdx != -1) ? getCellText(row, catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row, subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) {
                    targetList.add(category);
                }

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>();
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) {
                        subs.add(subCategory);
                    }
                }
                t.category = category;
                t.subCategory = subCategory;

                // 账户处理
                String accountName = (accountIdx != -1) ? getCellText(row, accountIdx).trim() : "";
                if (TextUtils.isEmpty(accountName)) {
                    accountName = "默认账户";
                }

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !"/".equals(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
                String yimuLedgerName = (ledgerIdx != -1) ? getCellText(row, ledgerIdx).trim() : "";
                if ("/".equals(yimuLedgerName) || "-".equals(yimuLedgerName)) yimuLedgerName = "";
                recordLedgerNames.add(yimuLedgerName);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        data.recordLedgerNames = recordLedgerNames;
        return data;
    }

    // ============================================================================================
    // Verifin 账单导入 (支持直接导入 JSON 或 ZIP 压缩包)
    // ============================================================================================
    public static BackupData importFromVerifin(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        StringBuilder sb = new StringBuilder();
        boolean foundInZip = false;

        // 1. 首先尝试作为 ZIP 压缩包来读取
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                // 寻找压缩包内的 backup.json 或任何 .json 文件
                if (entry.getName().endsWith(".json")) {
                    sb.append(readBoundedText(new InputStreamReader(zis, StandardCharsets.UTF_8), "Verifin 备份 JSON "));
                    foundInZip = true;
                    break;
                }
            }
        } catch (Exception e) {
            // 体积超限必须原样抛出，不能被当成「不是 ZIP」继续按纯文本整文件读取
            if (isBackupTooLarge(e)) throw e;
            // 解析 ZIP 失败，可能是个普通的文本文件，忽略此异常
        }

        // 2. 如果不是压缩包，或者压缩包里没找到 JSON，就作为普通文本直接读取
        if (!foundInZip) {
            sb.setLength(0); // 清空
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                if (is == null) throw new Exception("无法读取文件内容，或压缩包中未找到 JSON 数据");
                sb.append(readBoundedText(new InputStreamReader(is, StandardCharsets.UTF_8), "Verifin 账单文件 "));
            }
        }

        if (sb.length() == 0) {
            throw new Exception("无法读取文件内容，或压缩包中未找到 JSON 数据");
        }

        org.json.JSONObject root = new org.json.JSONObject(sb.toString());
        if (!root.has("data")) {
            throw new Exception("无效的 Verifin 备份文件: 找不到 data 节点");
        }
        org.json.JSONObject dataObj = root.getJSONObject("data");

        // 1. 缓存分类字典 (categoryId -> categoryName)
        Map<String, String> categoryMap = new HashMap<>();
        if (dataObj.has("categories")) {
            org.json.JSONArray catsArr = dataObj.getJSONArray("categories");
            for (int i = 0; i < catsArr.length(); i++) {
                org.json.JSONObject catObj = catsArr.getJSONObject(i);
                categoryMap.put(catObj.getString("id"), catObj.getString("label"));
            }
        }

        // 2. 缓存账户字典 (accountId -> accountName)
        Map<String, String> accountMap = new HashMap<>();
        if (dataObj.has("accounts")) {
            org.json.JSONArray accsArr = dataObj.getJSONArray("accounts");
            for (int i = 0; i < accsArr.length(); i++) {
                org.json.JSONObject accObj = accsArr.getJSONObject(i);
                accountMap.put(accObj.getString("id"), accObj.getString("name"));
            }
        }

        // 2.5 缓存多账本字典 (bookId -> bookName)，兼容 ledgerBooks / books / ledgers
        Map<String, String> ledgerMap = new HashMap<>();
        String[] bookArrayKeys = new String[]{"ledgerBooks", "books", "ledgers"};
        for (String key : bookArrayKeys) {
            org.json.JSONArray booksArr = dataObj.optJSONArray(key);
            if (booksArr != null) {
                for (int i = 0; i < booksArr.length(); i++) {
                    org.json.JSONObject bookObj = booksArr.optJSONObject(i);
                    if (bookObj == null) continue;
                    String bid = bookObj.optString("id", "").trim();
                    String bname = bookObj.optString("name",
                            bookObj.optString("title",
                                    bookObj.optString("label", ""))).trim();
                    if (!TextUtils.isEmpty(bid) && !TextUtils.isEmpty(bname)) {
                        ledgerMap.put(bid, bname);
                    }
                }
            }
        }

        // 3. 解析交易记录 (Entries)
        if (dataObj.has("entries")) {
            org.json.JSONArray entriesArr = dataObj.getJSONArray("entries");
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            for (int i = 0; i < entriesArr.length(); i++) {
                org.json.JSONObject entry = entriesArr.getJSONObject(i);
                Transaction t = new Transaction();

                // 解析类型 (expense -> 0, income -> 1, transfer -> 2)
                String typeStr = entry.optString("type", "expense");
                if ("income".equals(typeStr)) {
                    t.type = 1;
                } else if ("transfer".equals(typeStr)) {
                    t.type = 2; // 布卡记账 使用 2 代表互转
                } else {
                    t.type = 0;
                }

                // 解析金额
                t.amount = Math.abs(entry.optDouble("amount", 0.0));

                // 解析日期时间，兼容带有毫秒的情况 ("2026-09-29T17:09:22.849")
                String dateStr = entry.optString("occurredAt", "");
                if (dateStr.contains(".")) {
                    dateStr = dateStr.substring(0, dateStr.indexOf('.'));
                }
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // --- 核心：匹配账户与分类 ---
                String accId = entry.optString("accountId", "");
                String accountName = accountMap.containsKey(accId) ? accountMap.get(accId) : "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                t.remark = ""; // 贯彻策略：原生备注留空

                if (t.type == 2) {
                    // 如果是资产互转，布卡记账的规则是 "类别为资产互转，note为 A账户 -> B账户"
                    t.category = "资产互转";
                    t.subCategory = "";
                    String toAccId = entry.optString("toAccountId", "");
                    String toAccountName = accountMap.containsKey(toAccId) ? accountMap.get(toAccId) : "未知账户";
                    t.note = accountName + " -> " + toAccountName;
                } else {
                    // 常规支出或收入
                    String catId = entry.optString("categoryId", "");
                    String categoryName = categoryMap.containsKey(catId) ? categoryMap.get(catId) : "其它";
                    t.category = categoryName;
                    t.subCategory = ""; // Verifin结构没有子分类

                    // 动态创建分类
                    if (t.type == 1 && !incCats.contains(categoryName)) incCats.add(categoryName);
                    else if (t.type == 0 && !expCats.contains(categoryName)) expCats.add(categoryName);

                    // 清洗 Verifin 备注：将原本的 "09-29 17:09 芝士奶盖..." 前面的时间剥离
                    String rawNote = entry.optString("note", "");
                    String parsedRemark = rawNote.replaceAll("^\\d{2}-\\d{2} \\d{2}:\\d{2}\\s*", "").trim();

                    // 记录标识拼装策略：没备注不加 auto
                    if (TextUtils.isEmpty(parsedRemark)) {
                        t.note = noteSdf.format(dateObj);
                    } else {
                        t.note = noteSdf.format(dateObj) + " " + parsedRemark;
                    }
                }

                transactions.add(t);

                // 解析所属账本名称（Verifin v6 通过 bookId 关联 ledgerBooks）
                String bookId = entry.optString("bookId", entry.optString("ledgerId", "")).trim();
                String ledgerName = !TextUtils.isEmpty(bookId) ? ledgerMap.get(bookId) : null;
                if (TextUtils.isEmpty(ledgerName)) {
                    ledgerName = entry.optString("bookName", entry.optString("ledgerName", "")).trim();
                }
                recordLedgerNames.add(ledgerName != null ? ledgerName : "");
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    // ============================================================================================
    // 标准账单模板导出与导入 (支持 .csv 与 .xlsx，完整支持多账本 / 币种 / 标签)
    // ============================================================================================
    public static void exportBillTemplateCsv(Context context, Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff'); // UTF-8 BOM，确保 Windows Excel 直接打开中文不乱码
        sb.append("日期,时间,收支类型,金额,一级分类,二级分类,账本,资产账户,币种,标签,备注\n");
        sb.append("2026-01-15,12:30,支出,35.50,餐饮,午餐,默认账本,微信零钱,¥,工作日,黄焖鸡米饭（示例行，导入前请删除）\n");
        sb.append("2026-01-15,18:00,收入,5000.00,工资,,工作账本,招商银行,¥,,一月薪资（示例行，导入前请删除）\n");
        sb.append("2026-01-16,09:15,支出,128.00,交通,高铁,旅游账本,支付宝,¥,出游,去杭州高铁票（示例行，导入前请删除）\n");
        sb.append("\n");
        sb.append("# 布卡记账标准账单导入模板填写说明：\n");
        sb.append("# 1. 请保留第 1 行表头，删除上方 3 行示例数据后再填写自己的账单；\n");
        sb.append("# 2. 必填列：日期（yyyy-MM-dd 或 yyyy/MM/dd）、收支类型（支出 / 收入）、金额；\n");
        sb.append("# 3. 选填列：时间（HH:mm 或 HH:mm:ss，不填默认 00:00）、一级分类（不填归为其它）、二级分类、账本（支持多账本自动匹配/新建，不填归入默认账本）、资产账户（不存在自动新建）、币种（默认 ¥）、标签、备注；\n");
        sb.append("# 4. 填写完成后在 App「设置 → 数据备份与恢复 → 导入账单 (Excel)」中选择本文件即可导入（支持 .csv 与 .xlsx）。\n");

        try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
            if (os == null) throw new Exception("无法写入目标文件");
            os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
        }
    }

    /**
     * 检测用户选择的文件是否为标准账单模板（区别于旧版多区块 === 交易记录 === 全量 CSV 备份）
     */
    public static boolean isStandardBillTemplate(Context context, Uri uri) {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return false;
            byte[] head = new byte[4];
            int n = is.read(head);
            if (n >= 2 && head[0] == 'P' && head[1] == 'K') return true;
            if (n >= 4 && (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF) return true;
        } catch (Exception ignored) {
        }

        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            int checked = 0;
            while ((line = reader.readLine()) != null && checked < 15) {
                checked++;
                if (line.startsWith("\ufeff")) line = line.substring(1);
                String t = line.trim();
                if (t.contains("=== 资产账户列表 ===") || t.contains("=== 交易记录 ===")) {
                    return false;
                }
                if (t.contains("日期") && t.contains("金额") && (t.contains("收支类型") || t.contains("类型"))) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, "GBK"))) {
            String line;
            int checked = 0;
            while ((line = reader.readLine()) != null && checked < 15) {
                checked++;
                String t = line.trim();
                if (t.contains("=== 资产账户列表 ===") || t.contains("=== 交易记录 ===")) {
                    return false;
                }
                if (t.contains("日期") && t.contains("金额") && (t.contains("收支类型") || t.contains("类型"))) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static BackupData importFromBillTemplate(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<List<String>> rows = null;
        boolean isExcelBinary = false;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                byte[] head = new byte[4];
                int n = is.read(head);
                if (n >= 2 && head[0] == 'P' && head[1] == 'K') isExcelBinary = true;
                if (n >= 4 && (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF) isExcelBinary = true;
            }
        } catch (Exception ignored) {
        }

        if (isExcelBinary) {
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                SimpleExcelReader.WorkbookData workbook = SimpleExcelReader.read(is);
                SimpleExcelReader.SheetData sheet = workbook.getSheetAt(0);
                rows = (sheet != null) ? sheet.rows : null;
            }
        } else {
            rows = readCsvRows(context, uri, "UTF-8");
            if (!hasBillTemplateHeader(rows)) {
                rows = readCsvRows(context, uri, "GBK");
            }
        }

        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        boolean isDataSection = false;
        int dateIdx = -1, timeIdx = -1, typeIdx = -1, amtIdx = -1, catIdx = -1, subCatIdx = -1,
                ledgerIdx = -1, accIdx = -1, currencyIdx = -1, tagIdx = -1, remarkIdx = -1;

        SimpleDateFormat sdfFull = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        SimpleDateFormat sdfMin = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        SimpleDateFormat sdfDay = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

        if (rows != null) {
            for (List<String> row : rows) {
                if (row == null || row.isEmpty()) continue;
                String first = getCellText(row, 0).trim();
                if (first.startsWith("#")) continue;

                if (!isDataSection) {
                    boolean hasDate = false, hasAmt = false;
                    for (int i = 0; i < row.size(); i++) {
                        String h = getCellText(row, i).trim();
                        if ("日期".equals(h)) { dateIdx = i; hasDate = true; }
                        else if ("时间".equals(h)) timeIdx = i;
                        else if ("收支类型".equals(h) || "类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) { amtIdx = i; hasAmt = true; }
                        else if ("一级分类".equals(h) || "分类".equals(h) || "类别".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h) || "子分类".equals(h)) subCatIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                        else if ("资产账户".equals(h) || "账户".equals(h) || "收支账户".equals(h) || "账户名称".equals(h)) accIdx = i;
                        else if ("币种".equals(h)) currencyIdx = i;
                        else if ("标签".equals(h)) tagIdx = i;
                        else if ("备注".equals(h) || "备注信息".equals(h)) remarkIdx = i;
                    }
                    if (hasDate && hasAmt) {
                        isDataSection = true;
                    }
                    continue;
                }

                if (dateIdx == -1 || amtIdx == -1) continue;
                String dateStr = getCellText(row, dateIdx).trim().replace("/", "-");
                if (TextUtils.isEmpty(dateStr) || !dateStr.contains("-")) continue;

                String amtRaw = getCellText(row, amtIdx).replace("¥", "").replace("$", "").replace(",", "").trim();
                if (TextUtils.isEmpty(amtRaw)) continue;

                String timeStr = (timeIdx != -1) ? getCellText(row, timeIdx).trim() : "";
                String combined = TextUtils.isEmpty(timeStr) ? dateStr : (dateStr + " " + timeStr);
                Date dateObj = null;
                try { dateObj = sdfFull.parse(combined); } catch (Exception ignored) {}
                if (dateObj == null) { try { dateObj = sdfMin.parse(combined); } catch (Exception ignored) {} }
                if (dateObj == null) { try { dateObj = sdfDay.parse(dateStr); } catch (Exception ignored) {} }
                if (dateObj == null) continue;

                Transaction t = new Transaction();
                t.date = dateObj.getTime();

                String typeStr = (typeIdx != -1) ? getCellText(row, typeIdx).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("转账".equals(typeStr) || "资产互转".equals(typeStr)) {
                    t.type = 2;
                } else {
                    t.type = 0;
                }

                t.amount = Math.abs(parseDoubleSafe(amtRaw));

                String currency = (currencyIdx != -1) ? getCellText(row, currencyIdx).trim() : "";
                t.currencySymbol = TextUtils.isEmpty(currency) ? "¥" : currency;

                String tagStr = (tagIdx != -1) ? getCellText(row, tagIdx).trim() : "";
                t.tags = tagStr;

                String category = (catIdx != -1) ? getCellText(row, catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = (t.type == 2) ? "资产互转" : "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row, subCatIdx).trim() : "";

                if (t.type != 2) {
                    List<String> targetList = (t.type == 1) ? incCats : expCats;
                    if (!targetList.contains(category)) targetList.add(category);
                    if (!TextUtils.isEmpty(subCategory)) {
                        List<String> subs = subCatMap.get(category);
                        if (subs == null) {
                            subs = new ArrayList<>();
                            subCatMap.put(category, subs);
                        }
                        if (!subs.contains(subCategory)) subs.add(subCategory);
                    }
                }
                t.category = category;
                t.subCategory = subCategory;

                String remark = (remarkIdx != -1) ? getCellText(row, remarkIdx).trim() : "";
                t.remark = "";
                t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);

                String accountName = (accIdx != -1) ? getCellText(row, accIdx).trim() : "";
                if (!TextUtils.isEmpty(accountName) && !"/".equals(accountName) && !"-".equals(accountName)) {
                    int matchedId = matchAssetId(accountName, allAssets);
                    if (matchedId == 0) {
                        if (newAssetMap.containsKey(accountName)) {
                            t.assetId = newAssetMap.get(accountName);
                        } else {
                            maxAssetId++;
                            AssetAccount na = new AssetAccount(accountName, 0.0, 0);
                            na.id = maxAssetId;
                            newAssetsToCreate.add(na);
                            newAssetMap.put(accountName, maxAssetId);
                            t.assetId = maxAssetId;
                        }
                    } else {
                        t.assetId = matchedId;
                    }
                } else {
                    t.assetId = 0;
                }

                transactions.add(t);

                String ledgerName = (ledgerIdx != -1) ? getCellText(row, ledgerIdx).trim() : "";
                if ("/".equals(ledgerName) || "-".equals(ledgerName)) ledgerName = "";
                recordLedgerNames.add(ledgerName);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    private static List<List<String>> readCsvRows(Context context, Uri uri, String charsetName) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, charsetName))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (first && line.startsWith("\ufeff")) {
                    line = line.substring(1);
                }
                first = false;
                if (TextUtils.isEmpty(line.trim())) continue;
                rows.add(parseCsvLine(line));
            }
        }
        return rows;
    }

    static boolean hasBillTemplateHeader(List<List<String>> rows) {
        if (rows == null) return false;
        int limit = Math.min(rows.size(), 15);
        for (int r = 0; r < limit; r++) {
            List<String> row = rows.get(r);
            if (row == null) continue;
            boolean hasDate = false, hasAmt = false;
            for (int i = 0; i < row.size(); i++) {
                String h = row.get(i) != null ? row.get(i).trim() : "";
                if ("日期".equals(h)) hasDate = true;
                else if ("金额".equals(h)) hasAmt = true;
            }
            if (hasDate && hasAmt) return true;
        }
        return false;
    }

    // ============================================================================================
    // 小米钱包账单导入 (支持 xlsx)
    // ============================================================================================
    public static BackupData importFromXiaomi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssets = new ArrayList<>(); // 小米账单通常不带账户名，默认归入“默认账户”

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            SimpleExcelReader.WorkbookData workbook = SimpleExcelReader.read(inputStream);
            SimpleExcelReader.SheetData sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IOException("Excel 文件不包含工作表");
            }
            boolean isDataSection = false;

            // 小米时间格式示例: 2026-04-23 08:34:15
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int dateIdx = -1, catIdx = -1, subCatIdx = -1, typeIdx = -1, remarkIdx = -1, amtIdx = -1;

            for (List<String> row : sheet.rows) {
                if (row == null) continue;

                // 1. 识别表头
                if (!isDataSection) {
                    String firstCell = getCellText(row, 0);
                    if (firstCell.contains("账单日期") || firstCell.contains("记账分类")) {
                        isDataSection = true;
                        for (int i = 0; i < row.size(); i++) {
                            String h = getCellText(row, i).trim();
                            if ("账单日期".equals(h)) dateIdx = i;
                            else if ("记账分类".equals(h)) catIdx = i;
                            else if ("分类子类".equals(h)) subCatIdx = i;
                            else if ("收支类型".equals(h)) typeIdx = i;
                            else if ("备注".equals(h)) remarkIdx = i;
                            else if ("金额".equals(h)) amtIdx = i;
                        }
                    }
                    continue;
                }

                // 2. 解析数据行
                if (dateIdx == -1 || typeIdx == -1 || amtIdx == -1) continue;

                String dateStr = getCellText(row, dateIdx).trim();
                if (TextUtils.isEmpty(dateStr)) continue;

                Transaction t = new Transaction();

                // 时间与记录标识
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1) ? getCellText(row, remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 类型与金额
                String typeStr = getCellText(row, typeIdx).trim();
                t.type = "收入".equals(typeStr) ? 1 : 0;
                t.amount = Math.abs(parseDoubleSafe(getCellText(row, amtIdx)));

                // 分类与二级分类
                String category = getCellText(row, catIdx).trim();
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row, subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 账户映射（小米账单通常不指定，默认设为 ID 1 或 匹配“默认账户”）
                t.assetId = matchAssetId("默认账户", allAssets);
                if (t.assetId == 0 && allAssets != null && !allAssets.isEmpty()) {
                    t.assetId = allAssets.get(0).id;
                }

                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssets);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }
    // ============================================================================================
    // 通用表格账单导入（列头关键词识别，复用 util/autotrack/TableBillParser）
    //
    // 适用：表头含中英文常见字段名（日期/时间/收支类型/金额/类别/二级分类/账户/备注/商户/币种等）的 CSV。
    // 列头关键词逐字取自 apk_analysis/work/base3_report.md R8–R20。
    // 金额列与时间列为「结构定位」（附件3 R6/R7 未给表头关键词），此处按列名常见写法兜底识别，
    // 识别不到时按位置启发式（第一个能解析为金额的列 / 第一个能解析为时间的列）回退。
    // ============================================================================================
    public static BackupData importFromGenericCsv(Context context, Uri uri,
                                                  List<AssetAccount> allAssets) throws Exception {
        BackupData data = parseGenericCsvWithEncoding(context, uri, "UTF-8", allAssets);
        if (data.records == null || data.records.isEmpty()) {
            data = parseGenericCsvWithEncoding(context, uri, "GBK", allAssets);
        }
        return data;
    }

    private static BackupData parseGenericCsvWithEncoding(Context context, Uri uri,
                                                          String charsetName,
                                                          List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            List<String> header = null;
            com.example.budgetapp.util.autotrack.TableBillParser.ColumnIndex idx = null;
            int amountCol = -1;
            int timeCol = -1;
            String line;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                List<String> tokens = parseCsvLine(line);

                if (header == null) {
                    // 第一行视为表头
                    header = tokens;
                    idx = com.example.budgetapp.util.autotrack.TableBillParser
                            .detectColumns(header);
                    // 金额/时间列：先按常见列名兜底识别，识别不到留 -1
                    amountCol = findColumnByNames(header,
                            "金额", "amount", "money", "交易金额", "账目金额", "发生额");
                    timeCol = findColumnByNames(header,
                            "日期", "时间", "date", "time", "交易时间", "交易日期", "记账日期");
                    continue;
                }

                if (tokens.isEmpty()) continue;

                // 金额列与时间列都识别不到则无法导入
                if (amountCol < 0 && timeCol < 0) continue;

                double amount = -1d;
                if (amountCol >= 0 && amountCol < tokens.size()) {
                    amount = com.example.budgetapp.util.autotrack.AmountRules
                            .parseAmount(tokens.get(amountCol));
                }
                if (amount == 0d) continue;
                double signedAmount = amount;

                Transaction t = new Transaction();
                t.amount = Math.abs(amount);

                // 时间
                long timeMs = -1L;
                if (timeCol >= 0 && timeCol < tokens.size()) {
                    timeMs = com.example.budgetapp.util.autotrack.TimeRules
                            .parseTime(tokens.get(timeCol));
                }
                t.date = timeMs > 0 ? timeMs : System.currentTimeMillis();

                // 收支方向：类型列关键词（附件3 R21），缺失时按金额符号兜底（附件3 R22）
                t.type = resolveRowType(tokens, idx, signedAmount);
                // 方向不明或中性/转账行：不按支出入账，跳过
                if (t.type < 0 || t.type > 1) continue;

                // 分类（附件3 R12/R13/R14）
                String parent = safeCell(tokens, idx != null ? idx.parentCategory : -1);
                String cat = safeCell(tokens, idx != null ? idx.category : -1);
                String sub = safeCell(tokens, idx != null ? idx.subCategory : -1);
                if (TextUtils.isEmpty(cat)) cat = parent;
                if (TextUtils.isEmpty(cat)) cat = "其它";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(cat)) targetList.add(cat);
                t.category = cat;

                if (!TextUtils.isEmpty(sub)) {
                    List<String> subs = subCatMap.get(cat);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, cat));
                        subCatMap.put(cat, subs);
                    }
                    if (!subs.contains(sub)) subs.add(sub);
                    t.subCategory = sub;
                } else {
                    t.subCategory = "";
                }

                // 备注与商户（附件3 R15/R17）
                String note = safeCell(tokens, idx != null ? idx.note : -1);
                String merchant = safeCell(tokens, idx != null ? idx.merchant : -1);
                t.remark = "";
                if (!TextUtils.isEmpty(merchant) && !TextUtils.isEmpty(note)) {
                    t.note = merchant + " " + note;
                } else if (!TextUtils.isEmpty(merchant)) {
                    t.note = merchant;
                } else {
                    t.note = note;
                }

                // 账户（附件3 R9），含动态新增
                String accountName = safeCell(tokens, idx != null ? idx.account : -1);
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    Integer cached = newAssetMap.get(accountName);
                    if (cached != null) {
                        t.assetId = cached;
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        return result;
    }

    /** 按候选列名查找列下标，先精确后包含。 */
    private static int findColumnByNames(List<String> header, String... names) {
        if (header == null) return -1;
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h == null) continue;
            String cell = h.replace("\ufeff", "").trim();
            for (String n : names) {
                if (cell.equalsIgnoreCase(n)) return i;
            }
        }
        for (int i = 0; i < header.size(); i++) {
            String h = header.get(i);
            if (h == null) continue;
            String cell = h.replace("\ufeff", "").trim().toLowerCase(Locale.ROOT);
            for (String n : names) {
                if (cell.contains(n.toLowerCase(Locale.ROOT))) return i;
            }
        }
        return -1;
    }

    /** 安全取单元格。 */
    private static String safeCell(List<String> tokens, int index) {
        if (index < 0 || index >= tokens.size()) return "";
        String v = tokens.get(index);
        return v == null ? "" : v.trim();
    }

    /** 行类型判定：类型列关键词优先，缺失时按金额符号兜底。出处：附件3 R21/R22。 */
    private static int resolveRowType(List<String> tokens,
                                      com.example.budgetapp.util.autotrack.TableBillParser.ColumnIndex idx,
                                      double amount) {
        String typeCell = safeCell(tokens, idx != null ? idx.type : -1);
        return resolveRowTypeFrom(typeCell, amount);
    }

    /**
     * 纯逻辑判定（委托 {@link com.example.budgetapp.util.statement.GenericRowTypeResolver}）：
     * typeCell 关键词优先；未命中时按带符号金额兜底（负数为支出、正数为收入），
     * 不再读取类型列做符号判断（旧实现读错列且符号方向相反），方向不明返回 -1 由上层跳过。
     */
    static int resolveRowTypeFrom(String typeCell, double signedAmount) {
        return com.example.budgetapp.util.statement.GenericRowTypeResolver.resolve(typeCell, signedAmount);
    }

    // ============================================================================================
    // 飞鸭记账账单导入 (支持 CSV)
    // ============================================================================================
    public static BackupData importFromFeiya(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 第一次尝试：GBK 编码
        BackupData data = parseFeiyaCsvWithEncoding(context, uri, "GBK", allAssets);
        // 如果解析为空，第二次尝试：UTF-8 编码
        if (data.records == null || data.records.isEmpty()) {
            data = parseFeiyaCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseFeiyaCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            // 飞鸭的时间格式可能是 "2026-04-20" 也可能是带时间的格式，做多重兼容
            SimpleDateFormat parserSdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat parserSdf1b = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat parserSdf2 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int timeIdx = -1, typeIdx = -1, catIdx = -1, subCatIdx = -1, amtIdx = -1, accIdx = -1, remarkIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头
                if (!isDataSection && line.contains("时间") && line.contains("类型") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("时间".equals(h)) timeIdx = i;
                        else if ("类型".equals(h)) typeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("账户".equals(h)) accIdx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                if (tokens.size() <= Math.max(timeIdx, amtIdx)) continue; // 关键列缺失则跳过

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = (typeIdx != -1 && typeIdx < tokens.size()) ? tokens.get(typeIdx).trim() : "";
                t.type = "收入".equals(typeStr) ? 1 : 0; // 不是收入默认算作支出 (0)

                // 2. 金额映射 (取绝对值)
                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).trim()));

                // 3. 时间与记录标识映射
                String dateStr = tokens.get(timeIdx).trim().replace("/", "-");
                Date dateObj = null;
                try { dateObj = parserSdf1.parse(dateStr); } catch (Exception ignored) {}
                if (dateObj == null) {
                    try { dateObj = parserSdf1b.parse(dateStr); } catch (Exception ignored) {}
                }
                if (dateObj == null) {
                    try { dateObj = parserSdf2.parse(dateStr); } catch (Exception ignored) {}
                }
                if (dateObj == null) dateObj = new Date(); // 解析失败兜底为当前时间

                t.date = dateObj.getTime();

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 4. 分类映射 (含动态新增)
                String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 5. 账户映射 (含动态新增)
                String accountName = (accIdx != -1 && accIdx < tokens.size()) ? tokens.get(accIdx).trim() : "";
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户"; // 飞鸭中可能为空

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
                String feiyaLedger = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(feiyaLedger) || "-".equals(feiyaLedger)) feiyaLedger = "";
                recordLedgerNames.add(feiyaLedger);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    // ============================================================================================
    // 咔皮记账账单导入 (支持 xlsx)
    // ============================================================================================
    public static BackupData importFromKapi(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            SimpleExcelReader.WorkbookData workbook = SimpleExcelReader.read(inputStream);
            SimpleExcelReader.SheetData sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IOException("Excel 文件不包含工作表");
            }
            boolean isDataSection = false;

            // 咔皮记账的日期和时间可能是分开的，需要合并解析
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int dateIdx = -1, timeIdx = -1, typeIdx = -1, amountIdx = -1, catIdx = -1, subCatIdx = -1, accountIdx = -1, remarkIdx = -1, ledgerIdx = -1;

            for (List<String> row : sheet.rows) {
                if (row == null) continue;

                if (!isDataSection) {
                    String firstCell = getCellText(row, 0);
                    if (firstCell.contains("日期") || firstCell.contains("收支")) {
                        isDataSection = true;
                        for (int i = 0; i < row.size(); i++) {
                            String h = getCellText(row, i).trim();
                            if ("日期".equals(h)) dateIdx = i;
                            else if ("时间".equals(h)) timeIdx = i;
                            else if ("类型".equals(h) || "收支类型".equals(h)) typeIdx = i;
                            else if ("金额".equals(h)) amountIdx = i;
                            else if ("一级分类".equals(h) || "分类".equals(h)) catIdx = i;
                            else if ("二级分类".equals(h) || "子分类".equals(h)) subCatIdx = i;
                            else if ("账户".equals(h) || "资产账户".equals(h)) accountIdx = i;
                            else if ("备注".equals(h)) remarkIdx = i;
                            else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                        }
                    }
                    continue;
                }

                // 核心必填列
                if (dateIdx == -1 || amountIdx == -1) continue;

                String dateStr = getCellText(row, dateIdx).trim();
                if (TextUtils.isEmpty(dateStr)) continue;

                String timeStr = (timeIdx != -1) ? getCellText(row, timeIdx).trim() : "00:00:00";

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = (typeIdx != -1) ? getCellText(row, typeIdx).trim() : "";
                t.type = "收入".equals(typeStr) ? 1 : 0;

                // 2. 金额映射
                t.amount = Math.abs(parseDoubleSafe(getCellText(row, amountIdx)));

                // 3. 时间与记录标识映射
                // 兼容带斜杠或带横杠的日期格式
                String cleanDateStr = dateStr.replace("/", "-");
                String combinedDateTime = cleanDateStr + " " + timeStr;

                Date dateObj = null;
                SimpleDateFormat parserSdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                SimpleDateFormat parserSdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

                try {
                    // 先尝试带秒的格式
                    dateObj = parserSdf1.parse(combinedDateTime);
                } catch (Exception e) {
                    try {
                        // 如果失败，尝试不带秒的格式
                        dateObj = parserSdf2.parse(combinedDateTime);
                    } catch (Exception e2) {
                        // ignore
                    }
                }

                // 如果解析成功使用真实时间，失败则作为兜底使用当前时间
                if (dateObj != null) {
                    t.date = dateObj.getTime();
                } else {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1) ? getCellText(row, remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }

                // 4. 分类映射
                String category = (catIdx != -1) ? getCellText(row, catIdx).trim() : "";
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1) ? getCellText(row, subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);

                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category;
                t.subCategory = subCategory;

                // 5. 账户映射
                String accountName = (accountIdx != -1) ? getCellText(row, accountIdx).trim() : "默认账户";
                if (TextUtils.isEmpty(accountName)) accountName = "默认账户";

                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
                        newAsset.id = maxAssetId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, maxAssetId);
                        t.assetId = maxAssetId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
                String kapiLedger = (ledgerIdx != -1) ? getCellText(row, ledgerIdx).trim() : "";
                if ("/".equals(kapiLedger) || "-".equals(kapiLedger)) kapiLedger = "";
                recordLedgerNames.add(kapiLedger);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        data.recordLedgerNames = recordLedgerNames;
        return data;
    }

    // ============================================================================================
    // 小青账账单导入 (支持 CSV)
    // ============================================================================================
    // 1. 公开的入口方法：负责双重编码尝试
    public static BackupData importFromXiaoqing(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 第一次尝试：使用 GBK (ANSI) 编码解析
        BackupData data = parseXiaoqingCsvWithEncoding(context, uri, "GBK", allAssets);

        // 如果解析出来的记录为空，说明编码可能不对，第二次尝试：使用 UTF-8
        if (data.records == null || data.records.isEmpty()) {
            data = parseXiaoqingCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    // 2. 私有的核心解析方法：注意这里的参数列表必须包含 String charsetName
    private static BackupData parseXiaoqingCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        // 获取分类配置
        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        // 注意：这里的 charsetName 来源于方法参数
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            // 小青账日期格式: 2026-4-17 16:57
            SimpleDateFormat parserSdf = new SimpleDateFormat("yyyy-M-d H:m", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, amtIdx = -1, catIdx = -1, subCatIdx = -1, dateIdx = -1, remarkIdx = -1, accIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头
                if (!isDataSection && line.contains("收支类型") && line.contains("记账日期")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("收支类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("子分类".equals(h)) subCatIdx = i;
                        else if ("记账日期".equals(h)) dateIdx = i;
                        else if ("备注信息".equals(h)) remarkIdx = i;
                        else if ("账户名称".equals(h)) accIdx = i;
                        else if ("账本名称".equals(h) || "账本".equals(h) || "所属账本".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                // 确保索引有效
                if (tokens.size() <= Math.max(dateIdx, amtIdx)) continue;

                Transaction t = new Transaction();

                // 类型与金额
                t.type = "收入".equals(tokens.get(typeIdx).trim()) ? 1 : 0;
                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).trim()));

                // 时间与标识
                String dateStr = tokens.get(dateIdx).trim();
                Date dateObj;
                try {
                    dateObj = parserSdf.parse(dateStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    dateObj = new Date();
                    t.date = dateObj.getTime();
                }

                // 提取备注并拼装记录标识
                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";

                // 统一策略：没有备注只保留时间，有备注则加上空格和备注
                if (TextUtils.isEmpty(remark)) {
                    t.note = noteSdf.format(dateObj);
                } else {
                    t.note = noteSdf.format(dateObj) + " " + remark;
                }
                // 分类与账户逻辑
                String category = tokens.get(catIdx).trim();
                if (TextUtils.isEmpty(category)) category = "其它";
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) targetList.add(category);
                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) subs.add(subCategory);
                }
                t.category = category; t.subCategory = subCategory;

                String accountName = (accIdx != -1 && accIdx < tokens.size()) ? tokens.get(accIdx).trim() : "默认账户";
                int matchedId = matchAssetId(accountName, allAssets);
                if (matchedId == 0 && !TextUtils.isEmpty(accountName)) {
                    if (newAssetMap.containsKey(accountName)) { t.assetId = newAssetMap.get(accountName); }
                    else {
                        maxAssetId++; AssetAccount na = new AssetAccount(accountName, 0.0, 0);
                        na.id = maxAssetId; newAssetsToCreate.add(na);
                        newAssetMap.put(accountName, maxAssetId); t.assetId = maxAssetId;
                    }
                } else { t.assetId = matchedId; }
                transactions.add(t);
                String xqLedger = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(xqLedger) || "-".equals(xqLedger)) xqLedger = "";
                recordLedgerNames.add(xqLedger);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    // ============================================================================================
    // 钱迹导入 (同时支持 JSON 与 V10 CSV 模板)
    // ============================================================================================
    public static BackupData importFromQianji(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        String raw = sb.toString().trim();
        if (raw.startsWith("\ufeff")) raw = raw.substring(1).trim();
        if (raw.startsWith("[") || raw.startsWith("{")) {
            return com.example.budgetapp.util.ExternalImportHelper.parseExternalBackupData(raw);
        }
        BackupData data = parseQianjiCsvWithEncoding(context, uri, "UTF-8", allAssets);
        if (data.records == null || data.records.isEmpty()) {
            data = parseQianjiCsvWithEncoding(context, uri, "GBK", allAssets);
        }
        return data;
    }

    private static BackupData parseQianjiCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            SimpleDateFormat sdf2 = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            SimpleDateFormat sdf3 = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int timeIdx = -1, catIdx = -1, subCatIdx = -1, typeIdx = -1, amtIdx = -1,
                    acc1Idx = -1, acc2Idx = -1, remarkIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (!isDataSection && line.contains("时间") && line.contains("类型") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("时间".equals(h)) timeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("类型".equals(h)) typeIdx = i;
                        else if ("金额".equals(h)) amtIdx = i;
                        else if ("账户1".equals(h) || "账户".equals(h)) acc1Idx = i;
                        else if ("账户2".equals(h)) acc2Idx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)) ledgerIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;
                List<String> tokens = parseCsvLine(line);
                if (timeIdx == -1 || amtIdx == -1 || tokens.size() <= Math.max(timeIdx, amtIdx)) continue;

                Transaction t = new Transaction();
                String typeStr = (typeIdx != -1 && typeIdx < tokens.size()) ? tokens.get(typeIdx).trim() : "";
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("转账".equals(typeStr)) {
                    t.type = 2;
                } else {
                    t.type = 0;
                }

                t.amount = Math.abs(parseDoubleSafe(tokens.get(amtIdx).replace("¥", "").replace(",", "").trim()));

                String dateStr = tokens.get(timeIdx).trim().replace("/", "-");
                Date dateObj = null;
                try { dateObj = sdf1.parse(dateStr); } catch (Exception ignored) {}
                if (dateObj == null) { try { dateObj = sdf2.parse(dateStr); } catch (Exception ignored) {} }
                if (dateObj == null) { try { dateObj = sdf3.parse(dateStr); } catch (Exception ignored) {} }
                if (dateObj == null) dateObj = new Date();
                t.date = dateObj.getTime();

                String acc1 = (acc1Idx != -1 && acc1Idx < tokens.size()) ? tokens.get(acc1Idx).trim() : "";
                String acc2 = (acc2Idx != -1 && acc2Idx < tokens.size()) ? tokens.get(acc2Idx).trim() : "";
                if (!TextUtils.isEmpty(acc1) && !"/".equals(acc1)) {
                    int matchedId = matchAssetId(acc1, allAssets);
                    if (matchedId == 0) {
                        if (newAssetMap.containsKey(acc1)) {
                            t.assetId = newAssetMap.get(acc1);
                        } else {
                            maxAssetId++;
                            AssetAccount na = new AssetAccount(acc1, 0.0, 0);
                            na.id = maxAssetId;
                            newAssetsToCreate.add(na);
                            newAssetMap.put(acc1, maxAssetId);
                            t.assetId = maxAssetId;
                        }
                    } else {
                        t.assetId = matchedId;
                    }
                } else {
                    t.assetId = 0;
                }

                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                t.remark = "";
                if (t.type == 2) {
                    t.category = "资产互转";
                    t.subCategory = "";
                    String fromName = TextUtils.isEmpty(acc1) ? "未知账户" : acc1;
                    String toName = TextUtils.isEmpty(acc2) ? "未知账户" : acc2;
                    t.note = fromName + " -> " + toName;
                } else {
                    String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                    if (TextUtils.isEmpty(category)) category = "其它";
                    String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                    List<String> targetList = (t.type == 1) ? incCats : expCats;
                    if (!targetList.contains(category)) targetList.add(category);
                    if (!TextUtils.isEmpty(subCategory)) {
                        List<String> subs = subCatMap.get(category);
                        if (subs == null) {
                            subs = new ArrayList<>();
                            subCatMap.put(category, subs);
                        }
                        if (!subs.contains(subCategory)) subs.add(subCategory);
                    }
                    t.category = category;
                    t.subCategory = subCategory;
                    t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);
                }

                transactions.add(t);
                String qjLedger = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(qjLedger) || "-".equals(qjLedger)) qjLedger = "";
                recordLedgerNames.add(qjLedger);
            }
        }

        BackupData result = new BackupData(transactions, newAssetsToCreate);
        result.expenseCategories = expCats;
        result.incomeCategories = incCats;
        result.subCategoryMap = subCatMap;
        result.recordLedgerNames = recordLedgerNames;
        return result;
    }

    // ============================================================================================
    // 蜜蜂记账账单导入 (支持 CSV)
    // ============================================================================================
    public static BackupData importFromBeeCount(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        // 先尝试 GBK 解析，失败或为空再尝试 UTF-8 编码
        BackupData data = parseBeeCountCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseBeeCountCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseBeeCountCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<String> recordLedgerNames = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = new HashMap<>();

        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, subs);
        }

        int maxAssetId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxAssetId) maxAssetId = a.id;
            }
        }

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
            // 【新增】用于格式化记录标识的时间部分
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1, accountIdx = -1, remarkIdx = -1, timeIdx = -1, ledgerIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1); // 过滤 BOM
                if (TextUtils.isEmpty(line.trim())) continue;

                // 识别表头行，蜜蜂记账一般包含这些关键字段
                if (!isDataSection && line.contains("类型") && line.contains("分类") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("类型".equals(h)) typeIdx = i;
                        else if ("分类".equals(h)) catIdx = i;
                        else if ("二级分类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amountIdx = i;
                        else if ("账户".equals(h)) accountIdx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("时间".equals(h)) timeIdx = i;
                        else if ("账本".equals(h) || "所属账本".equals(h) || "账本名称".equals(h) || "账本名".equals(h)
                                || "ledger".equalsIgnoreCase(h) || "book".equalsIgnoreCase(h)
                                || "ledger_name".equalsIgnoreCase(h) || "book_name".equalsIgnoreCase(h)) {
                            ledgerIdx = i;
                        }
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(typeIdx, catIdx), Math.max(amountIdx, timeIdx));

                // 列不足直接跳过
                if (typeIdx == -1 || catIdx == -1 || amountIdx == -1 || timeIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                Transaction t = new Transaction();

                // 1. 类型映射
                String typeStr = tokens.get(typeIdx).trim();
                if ("收入".equals(typeStr)) {
                    t.type = 1;
                } else if ("支出".equals(typeStr)) {
                    t.type = 0;
                } else {
                    t.type = 0; // 默认或者其他状态当作支出处理
                }

                // 2. 金额映射
                String amountStr = tokens.get(amountIdx).replace("¥", "").replace(",", "").trim();
                t.amount = Math.abs(parseDoubleSafe(amountStr));

                // 3. 时间与记录标识、备注的统一映射
                String timeStr = tokens.get(timeIdx).trim();
                Date dateObj = null;
                try {
                    dateObj = sdf.parse(timeStr);
                    t.date = (dateObj != null) ? dateObj.getTime() : System.currentTimeMillis();
                } catch (Exception e) {
                    t.date = System.currentTimeMillis();
                    dateObj = new Date(t.date); // 兜底使用当前时间
                }

                // 提取原账单备注用于拼装记录标识
                String parsedRemark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";

                // 原生备注字段直接留空，保持界面清爽
                t.remark = "";

                // 将提取出的备注拼接到记录标识 (note) 的时间后面
                if (TextUtils.isEmpty(parsedRemark)) {
                    t.note = noteSdf.format(dateObj); // 没有备注，仅保留时间 "MM-dd HH:mm"
                } else {
                    t.note = noteSdf.format(dateObj) + " " + parsedRemark; // 有备注，拼接空格
                }

                // 5. 分类和二级分类映射 (不存在则自动生成)
                String category = tokens.get(catIdx).trim();
                String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";

                if (TextUtils.isEmpty(category)) category = "其它";

                // 分类判断并新增
                List<String> targetList = (t.type == 1) ? incCats : expCats;
                if (!targetList.contains(category)) {
                    targetList.add(category);
                }

                // 二级分类判断并新增
                if (!TextUtils.isEmpty(subCategory)) {
                    List<String> subs = subCatMap.get(category);
                    if (subs == null) {
                        subs = new ArrayList<>();
                        subCatMap.put(category, subs);
                    }
                    if (!subs.contains(subCategory)) {
                        subs.add(subCategory);
                    }
                }

                t.category = category;
                t.subCategory = subCategory;

                // 6. 账户映射 (如果不匹配则新建)
                String accountName = (accountIdx != -1 && accountIdx < tokens.size()) ? tokens.get(accountIdx).trim() : "";
                int matchedId = matchAssetId(accountName, allAssets);

                if (matchedId == 0 && !TextUtils.isEmpty(accountName) && !"/".equals(accountName)) {
                    if (newAssetMap.containsKey(accountName)) {
                        t.assetId = newAssetMap.get(accountName);
                    } else {
                        maxAssetId++;
                        int newId = maxAssetId;
                        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0); // 默认为普通资产类型
                        newAsset.id = newId;
                        newAssetsToCreate.add(newAsset);
                        newAssetMap.put(accountName, newId);
                        t.assetId = newId;
                    }
                } else {
                    t.assetId = matchedId;
                }

                transactions.add(t);
                String ledgerName = (ledgerIdx != -1 && ledgerIdx < tokens.size()) ? tokens.get(ledgerIdx).trim() : "";
                if ("/".equals(ledgerName) || "-".equals(ledgerName)) ledgerName = "";
                recordLedgerNames.add(ledgerName);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap; // 返回带新增子分类的列表
        data.recordLedgerNames = recordLedgerNames;
        return data;
    }

    // ============================================================================================
    // 小星记账账单导入 (同时支持 Excel .xlsx/.xls 多 Sheet 导出与 CSV 模板)
    // ============================================================================================
    public static BackupData importFromXiaoXing(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        byte[] header = new byte[4];
        int readLen = 0;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                readLen = is.read(header);
            }
        }

        boolean isZipXlsx = readLen >= 2 && header[0] == 0x50 && header[1] == 0x4B;
        boolean isOleXls = readLen >= 4 && (header[0] & 0xFF) == 0xD0 && (header[1] & 0xFF) == 0xCF
                && (header[2] & 0xFF) == 0x11 && (header[3] & 0xFF) == 0xE0;

        if (isZipXlsx || isOleXls) {
            return parseXiaoXingExcel(context, uri, allAssets);
        }

        BackupData data = parseXiaoXingCsvWithEncoding(context, uri, "GBK", allAssets);
        if (data.records.isEmpty()) {
            data = parseXiaoXingCsvWithEncoding(context, uri, "UTF-8", allAssets);
        }
        return data;
    }

    private static BackupData parseXiaoXingExcel(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = buildExistingSubCatMap(context, expCats, incCats);

        int[] maxAssetIdHolder = new int[]{getMaxAssetId(allAssets)};

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri)) {
            SimpleExcelReader.WorkbookData workbook = SimpleExcelReader.read(inputStream);

            SimpleExcelReader.SheetData expenseSheet = workbook.getSheet("支出");
            if (expenseSheet != null) {
                parseXiaoXingExcelSheet(context, expenseSheet, 0, allAssets, newAssetMap, newAssetsToCreate,
                        maxAssetIdHolder, expCats, incCats, subCatMap, transactions);
            }

            SimpleExcelReader.SheetData incomeSheet = workbook.getSheet("收入");
            if (incomeSheet != null) {
                parseXiaoXingExcelSheet(context, incomeSheet, 1, allAssets, newAssetMap, newAssetsToCreate,
                        maxAssetIdHolder, expCats, incCats, subCatMap, transactions);
            }

            SimpleExcelReader.SheetData transferSheet = workbook.getSheet("转账");
            if (transferSheet != null) {
                parseXiaoXingExcelTransferSheet(transferSheet, allAssets, newAssetMap, newAssetsToCreate,
                        maxAssetIdHolder, transactions);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }

    private static void parseXiaoXingExcelSheet(
            Context context,
            SimpleExcelReader.SheetData sheet,
            int txType,
            List<AssetAccount> allAssets,
            Map<String, Integer> newAssetMap,
            List<AssetAccount> newAssetsToCreate,
            int[] maxAssetIdHolder,
            List<String> expCats,
            List<String> incCats,
            Map<String, List<String>> subCatMap,
            List<Transaction> transactions) {

        int dateIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1, accountIdx = -1;
        int currencyIdx = -1, merchantIdx = -1, budgetIdx = -1, remarkIdx = -1;
        boolean headerFound = false;
        SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

        for (List<String> row : sheet.rows) {
            if (row == null) continue;
            if (!headerFound) {
                for (int i = 0; i < row.size(); i++) {
                    String h = getCellText(row, i).trim();
                    if ("支出日期".equals(h) || "收入日期".equals(h) || "日期".equals(h)) dateIdx = i;
                    else if ("支出大类".equals(h) || "收入大类".equals(h) || "大类".equals(h)) catIdx = i;
                    else if ("支出小类".equals(h) || "收入小类".equals(h) || "小类".equals(h)) subCatIdx = i;
                    else if ("支出金额".equals(h) || "收入金额".equals(h) || "金额".equals(h)) amountIdx = i;
                    else if ("支出账户".equals(h) || "收入账户".equals(h) || "账户".equals(h)) accountIdx = i;
                    else if ("币种".equals(h)) currencyIdx = i;
                    else if ("商家".equals(h)) merchantIdx = i;
                    else if ("预算统计设置".equals(h)) budgetIdx = i;
                    else if ("备注".equals(h)) remarkIdx = i;
                }
                if (dateIdx != -1 && amountIdx != -1) {
                    headerFound = true;
                }
                continue;
            }

            String dateStr = getCellText(row, dateIdx).trim();
            String amountStr = getCellText(row, amountIdx).trim();
            if (TextUtils.isEmpty(dateStr) || TextUtils.isEmpty(amountStr)) continue;

            double amount = Math.abs(parseDoubleSafe(amountStr));
            if (amount <= 0) continue;

            Transaction t = new Transaction();
            t.type = txType;
            t.amount = amount;

            Date dateObj = parseFlexibleDate(dateStr);
            t.date = dateObj.getTime();

            String remark = (remarkIdx != -1) ? getCellText(row, remarkIdx).trim() : "";
            String merchant = (merchantIdx != -1) ? getCellText(row, merchantIdx).trim() : "";
            if (TextUtils.isEmpty(remark) && !TextUtils.isEmpty(merchant)) {
                remark = merchant;
            }
            t.remark = "";
            t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);

            String category = (catIdx != -1) ? getCellText(row, catIdx).trim() : "";
            String subCategory = (subCatIdx != -1) ? getCellText(row, subCatIdx).trim() : "";
            if (TextUtils.isEmpty(category) && !TextUtils.isEmpty(subCategory)) {
                category = subCategory;
                subCategory = "";
            }
            if (TextUtils.isEmpty(category)) category = "其它";

            List<String> targetList = (txType == 1) ? incCats : expCats;
            if (!targetList.contains(category)) targetList.add(category);
            if (!TextUtils.isEmpty(subCategory)) {
                List<String> subs = subCatMap.get(category);
                if (subs == null) {
                    subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                    subCatMap.put(category, subs);
                }
                if (!subs.contains(subCategory)) subs.add(subCategory);
            }
            t.category = category;
            t.subCategory = subCategory;

            String accountName = (accountIdx != -1) ? getCellText(row, accountIdx).trim() : "";
            t.assetId = resolveOrCreateAssetId(accountName, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);

            String currencyName = (currencyIdx != -1) ? getCellText(row, currencyIdx).trim() : "";
            t.currencySymbol = mapXiaoXingCurrency(currencyName);

            if (budgetIdx != -1) {
                String budgetSetting = getCellText(row, budgetIdx).trim();
                t.excludeFromBudget = "不计入预算".equals(budgetSetting);
            }

            transactions.add(t);
        }
    }

    private static void parseXiaoXingExcelTransferSheet(
            SimpleExcelReader.SheetData sheet,
            List<AssetAccount> allAssets,
            Map<String, Integer> newAssetMap,
            List<AssetAccount> newAssetsToCreate,
            int[] maxAssetIdHolder,
            List<Transaction> transactions) {

        int dateIdx = -1, subCatIdx = -1, amountIdx = -1, currencyIdx = -1;
        int fromAccIdx = -1, toAccIdx = -1, remarkIdx = -1;
        boolean headerFound = false;

        for (List<String> row : sheet.rows) {
            if (row == null) continue;
            if (!headerFound) {
                for (int i = 0; i < row.size(); i++) {
                    String h = getCellText(row, i).trim();
                    if ("转账日期".equals(h) || "日期".equals(h)) dateIdx = i;
                    else if ("转账类别".equals(h)) subCatIdx = i;
                    else if ("金额".equals(h)) amountIdx = i;
                    else if ("币种".equals(h)) currencyIdx = i;
                    else if ("转出账户".equals(h)) fromAccIdx = i;
                    else if ("转入账户".equals(h)) toAccIdx = i;
                    else if ("备注".equals(h)) remarkIdx = i;
                }
                if (dateIdx != -1 && amountIdx != -1) {
                    headerFound = true;
                }
                continue;
            }

            String dateStr = getCellText(row, dateIdx).trim();
            String amountStr = getCellText(row, amountIdx).trim();
            if (TextUtils.isEmpty(dateStr) || TextUtils.isEmpty(amountStr)) continue;

            double amount = Math.abs(parseDoubleSafe(amountStr));
            if (amount <= 0) continue;

            Transaction t = new Transaction();
            t.type = 2;
            t.amount = amount;
            t.date = parseFlexibleDate(dateStr).getTime();
            t.category = "资产互转";
            t.subCategory = (subCatIdx != -1) ? getCellText(row, subCatIdx).trim() : "";
            t.remark = "";

            String fromAcc = (fromAccIdx != -1) ? getCellText(row, fromAccIdx).trim() : "默认账户";
            String toAcc = (toAccIdx != -1) ? getCellText(row, toAccIdx).trim() : "未知账户";
            if (TextUtils.isEmpty(fromAcc)) fromAcc = "默认账户";
            if (TextUtils.isEmpty(toAcc)) toAcc = "未知账户";

            t.assetId = resolveOrCreateAssetId(fromAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
            if (!"未知账户".equals(toAcc)) {
                resolveOrCreateAssetId(toAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
            }

            String remark = (remarkIdx != -1) ? getCellText(row, remarkIdx).trim() : "";
            t.note = TextUtils.isEmpty(remark) ? (fromAcc + " -> " + toAcc) : (fromAcc + " -> " + toAcc + " (" + remark + ")");

            String currencyName = (currencyIdx != -1) ? getCellText(row, currencyIdx).trim() : "";
            t.currencySymbol = mapXiaoXingCurrency(currencyName);

            transactions.add(t);
        }
    }

    private static BackupData parseXiaoXingCsvWithEncoding(Context context, Uri uri, String charsetName, List<AssetAccount> allAssets) throws Exception {
        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> newAssetsToCreate = new ArrayList<>();
        Map<String, Integer> newAssetMap = new HashMap<>();

        List<String> expCats = new ArrayList<>(CategoryManager.getExpenseCategories(context));
        List<String> incCats = new ArrayList<>(CategoryManager.getIncomeCategories(context));
        Map<String, List<String>> subCatMap = buildExistingSubCatMap(context, expCats, incCats);

        int[] maxAssetIdHolder = new int[]{getMaxAssetId(allAssets)};

        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, charsetName))) {

            String line;
            boolean isDataSection = false;
            SimpleDateFormat noteSdf = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

            int typeIdx = -1, dateIdx = -1, catIdx = -1, subCatIdx = -1, amountIdx = -1;
            int acc1Idx = -1, acc2Idx = -1, remarkIdx = -1, currencyIdx = -1, merchantIdx = -1;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("\ufeff")) line = line.substring(1);
                if (TextUtils.isEmpty(line.trim())) continue;

                if (!isDataSection && line.contains("类型") && line.contains("日期") && line.contains("金额")) {
                    isDataSection = true;
                    List<String> headers = parseCsvLine(line);
                    for (int i = 0; i < headers.size(); i++) {
                        String h = headers.get(i).trim();
                        if ("类型".equals(h)) typeIdx = i;
                        else if ("日期".equals(h)) dateIdx = i;
                        else if ("大类".equals(h)) catIdx = i;
                        else if ("小类".equals(h)) subCatIdx = i;
                        else if ("金额".equals(h)) amountIdx = i;
                        else if ("账户".equals(h)) acc1Idx = i;
                        else if ("账户2".equals(h)) acc2Idx = i;
                        else if ("备注".equals(h)) remarkIdx = i;
                        else if ("币种".equals(h)) currencyIdx = i;
                        else if ("商家".equals(h)) merchantIdx = i;
                    }
                    continue;
                }

                if (!isDataSection) continue;

                List<String> tokens = parseCsvLine(line);
                int maxRequiredIdx = Math.max(Math.max(typeIdx, dateIdx), amountIdx);
                if (typeIdx == -1 || dateIdx == -1 || amountIdx == -1 || tokens.size() <= maxRequiredIdx) {
                    continue;
                }

                String typeStr = tokens.get(typeIdx).trim();
                if (!"支出".equals(typeStr) && !"收入".equals(typeStr) && !"转账".equals(typeStr)) {
                    continue;
                }

                double amount = Math.abs(parseDoubleSafe(tokens.get(amountIdx)));
                if (amount <= 0) continue;

                Date dateObj = parseFlexibleDate(tokens.get(dateIdx).trim());
                Transaction t = new Transaction();
                t.date = dateObj.getTime();
                t.amount = amount;
                t.remark = "";

                String remark = (remarkIdx != -1 && remarkIdx < tokens.size()) ? tokens.get(remarkIdx).trim() : "";
                String merchant = (merchantIdx != -1 && merchantIdx < tokens.size()) ? tokens.get(merchantIdx).trim() : "";
                if ("/".equals(remark)) remark = "";
                if ("/".equals(merchant)) merchant = "";
                if (TextUtils.isEmpty(remark) && !TextUtils.isEmpty(merchant)) {
                    remark = merchant;
                }

                String acc1 = (acc1Idx != -1 && acc1Idx < tokens.size()) ? tokens.get(acc1Idx).trim() : "";
                String acc2 = (acc2Idx != -1 && acc2Idx < tokens.size()) ? tokens.get(acc2Idx).trim() : "";
                if ("/".equals(acc1)) acc1 = "";
                if ("/".equals(acc2)) acc2 = "";

                if ("转账".equals(typeStr)) {
                    t.type = 2;
                    t.category = "资产互转";
                    String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";
                    t.subCategory = "/".equals(subCategory) ? "" : subCategory;
                    String fromAcc = TextUtils.isEmpty(acc1) ? "默认账户" : acc1;
                    String toAcc = TextUtils.isEmpty(acc2) ? "未知账户" : acc2;
                    t.assetId = resolveOrCreateAssetId(fromAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
                    if (!"未知账户".equals(toAcc)) {
                        resolveOrCreateAssetId(toAcc, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
                    }
                    t.note = TextUtils.isEmpty(remark) ? (fromAcc + " -> " + toAcc) : (fromAcc + " -> " + toAcc + " (" + remark + ")");
                } else {
                    t.type = "收入".equals(typeStr) ? 1 : 0;
                    t.note = TextUtils.isEmpty(remark) ? noteSdf.format(dateObj) : (noteSdf.format(dateObj) + " " + remark);

                    String category = (catIdx != -1 && catIdx < tokens.size()) ? tokens.get(catIdx).trim() : "";
                    String subCategory = (subCatIdx != -1 && subCatIdx < tokens.size()) ? tokens.get(subCatIdx).trim() : "";
                    if ("/".equals(category)) category = "";
                    if ("/".equals(subCategory)) subCategory = "";

                    if (TextUtils.isEmpty(category) && !TextUtils.isEmpty(subCategory)) {
                        category = subCategory;
                        subCategory = "";
                    }
                    if (TextUtils.isEmpty(category)) category = "其它";

                    List<String> targetList = (t.type == 1) ? incCats : expCats;
                    if (!targetList.contains(category)) targetList.add(category);
                    if (!TextUtils.isEmpty(subCategory)) {
                        List<String> subs = subCatMap.get(category);
                        if (subs == null) {
                            subs = new ArrayList<>(CategoryManager.getSubCategories(context, category));
                            subCatMap.put(category, subs);
                        }
                        if (!subs.contains(subCategory)) subs.add(subCategory);
                    }
                    t.category = category;
                    t.subCategory = subCategory;
                    t.assetId = resolveOrCreateAssetId(acc1, allAssets, newAssetMap, newAssetsToCreate, maxAssetIdHolder);
                }

                String currencyName = (currencyIdx != -1 && currencyIdx < tokens.size()) ? tokens.get(currencyIdx).trim() : "";
                t.currencySymbol = mapXiaoXingCurrency(currencyName);
                transactions.add(t);
            }
        }

        BackupData data = new BackupData(transactions, newAssetsToCreate);
        data.expenseCategories = expCats;
        data.incomeCategories = incCats;
        data.subCategoryMap = subCatMap;
        return data;
    }

    private static Map<String, List<String>> buildExistingSubCatMap(Context context, List<String> expCats, List<String> incCats) {
        Map<String, List<String>> subCatMap = new HashMap<>();
        for (String cat : expCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, new ArrayList<>(subs));
        }
        for (String cat : incCats) {
            List<String> subs = CategoryManager.getSubCategories(context, cat);
            if (subs != null && !subs.isEmpty()) subCatMap.put(cat, new ArrayList<>(subs));
        }
        return subCatMap;
    }

    private static int getMaxAssetId(List<AssetAccount> allAssets) {
        int maxId = 0;
        if (allAssets != null) {
            for (AssetAccount a : allAssets) {
                if (a.id > maxId) maxId = a.id;
            }
        }
        return maxId;
    }

    private static int resolveOrCreateAssetId(
            String accountName,
            List<AssetAccount> allAssets,
            Map<String, Integer> newAssetMap,
            List<AssetAccount> newAssetsToCreate,
            int[] maxAssetIdHolder) {

        if (TextUtils.isEmpty(accountName) || "/".equals(accountName) || "无账户".equals(accountName)) {
            return 0;
        }
        int matchedId = matchAssetId(accountName, allAssets);
        if (matchedId != 0) {
            return matchedId;
        }
        Integer existingNewId = newAssetMap.get(accountName);
        if (existingNewId != null) {
            return existingNewId;
        }
        maxAssetIdHolder[0]++;
        int newId = maxAssetIdHolder[0];
        AssetAccount newAsset = new AssetAccount(accountName, 0.0, 0);
        newAsset.id = newId;
        newAssetsToCreate.add(newAsset);
        newAssetMap.put(accountName, newId);
        return newId;
    }

    private static Date parseFlexibleDate(String rawDate) {
        if (TextUtils.isEmpty(rawDate)) return new Date();
        String normalized = rawDate.trim().replace("/", "-");
        String[] patterns = new String[]{
                "yyyy-M-d H:m:s",
                "yyyy-M-d H:m",
                "yyyy-M-d"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.getDefault());
                Date d = sdf.parse(normalized);
                if (d != null) return d;
            } catch (Exception ignored) {
            }
        }
        return new Date();
    }

    private static String mapXiaoXingCurrency(String currencyName) {
        if (TextUtils.isEmpty(currencyName) || "人民币".equals(currencyName) || "/".equals(currencyName)) {
            return "¥";
        }
        if (currencyName.contains("美元")) return "$";
        if (currencyName.contains("欧元")) return "€";
        if (currencyName.contains("英镑")) return "£";
        if (currencyName.contains("港币") || currencyName.contains("港元")) return "HK$";
        if (currencyName.contains("台币")) return "NT$";
        if (currencyName.contains("日元")) return "JP¥";
        if (currencyName.contains("韩元")) return "₩";
        return "¥";
    }
    /**
     * 只解析备份 ZIP，返回原始 {@link BackupData}，不写数据库、不写偏好。
     * 真正的写入统一发生在用户确认后的 {@link #importBackupDataToDb} 事务里，
     * 这样“导入预演”不会产生任何副作用，中途失败也不会留下半套配置。
     */
    public static BackupData importFromZip(Context context, Uri uri) throws Exception {
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(inputStream)) {

            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().equals(JSON_FILE_NAME)) {
                    String json = readBoundedText(
                            new InputStreamReader(zis, StandardCharsets.UTF_8), "备份文件 ");
                    BackupData data = new Gson().fromJson(json, BackupData.class);
                    if (data == null) {
                        throw new Exception("备份文件内容为空或格式错误");
                    }
                    return data;
                }
            }
        }
        throw new Exception("无法识别的备份文件：未找到数据文件 " + JSON_FILE_NAME);
    }

    /**
     * 有界读取文本：超过 {@link #MAX_BACKUP_JSON_CHARS} 立即抛 {@link BackupTooLargeException}，
     * 避免恶意 ZIP 炸弹 / 异常大的 WebDAV 响应或本地文件在 JSON 解析前耗尽内存。
     * 注意：不关闭 {@code rawReader}，由调用方的 try-with-resources 统一管理底层流生命周期。
     */
    static String readBoundedText(java.io.Reader rawReader, String label) throws IOException {
        return readBoundedText(rawReader, label, MAX_BACKUP_JSON_CHARS);
    }

    /** 包内可见重载，便于单元测试验证边界与不关流行为。 */
    static String readBoundedText(java.io.Reader rawReader, String label, int maxChars) throws IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader reader = new BufferedReader(rawReader);
        char[] buf = new char[8192];
        int n;
        while ((n = reader.read(buf)) > 0) {
            if (sb.length() + n > maxChars) {
                throw new BackupTooLargeException(label, maxChars);
            }
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    /** 判断异常是否由 {@link #readBoundedText} 的体积上限触发。 */
    static boolean isBackupTooLarge(Throwable t) {
        return t instanceof BackupTooLargeException;
    }

    /** 备份导出/导入时需要剔除的敏感偏好键（密码、密钥、Token、房间口令等）——任何方向都不随备份流转。 */
    private static List<com.example.budgetapp.database.LedgerEntity> sanitizeLedgersForBackup(
            List<com.example.budgetapp.database.LedgerEntity> src) {
        if (src == null) return new ArrayList<>();
        List<com.example.budgetapp.database.LedgerEntity> out = new ArrayList<>(src.size());
        for (com.example.budgetapp.database.LedgerEntity l : src) {
            if (l == null) continue;
            com.example.budgetapp.database.LedgerEntity copy = new com.example.budgetapp.database.LedgerEntity();
            copy.id = l.id;
            copy.syncId = l.syncId;
            copy.name = l.name;
            copy.description = l.description;
            copy.type = l.type;
            copy.isDefault = l.isDefault;
            copy.includeInTotal = l.includeInTotal;
            copy.createdAt = l.createdAt;
            copy.sortOrder = l.sortOrder;
            copy.roomId = l.roomId;
            copy.roomToken = "";
            copy.roomSecret = "";
            copy.myMemberId = l.myMemberId;
            copy.lastSyncSeq = l.lastSyncSeq;
            copy.isArchived = l.isArchived;
            out.add(copy);
        }
        return out;
    }

    static boolean isSensitivePrefKey(String key) {
        if (key == null || key.isEmpty()) return true;
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("password") || k.contains("passwd") || k.contains("passcode")
                || k.contains("secret") || k.contains("token") || k.contains("api_key")
                || k.contains("apikey") || k.startsWith("ai_") || k.startsWith("webdav_")
                || k.startsWith("app_lock") || k.startsWith("biometric");
    }

    private static final class SharedPrefsEditorWriter implements com.example.budgetapp.util.PrefItemCodec.Writer {
        private final SharedPreferences.Editor editor;

        SharedPrefsEditorWriter(SharedPreferences.Editor editor) {
            this.editor = editor;
        }

        @Override public void putBoolean(String key, boolean value) { editor.putBoolean(key, value); }
        @Override public void putInt(String key, int value) { editor.putInt(key, value); }
        @Override public void putFloat(String key, float value) { editor.putFloat(key, value); }
        @Override public void putLong(String key, long value) { editor.putLong(key, value); }
        @Override public void putString(String key, String value) { editor.putString(key, value); }
        @Override public void putStringSet(String key, java.util.Set<String> value) {
            editor.putStringSet(key, new java.util.HashSet<>(value));
        }
    }

    /** 仅在导入事务内调用：恢复备份中的普通（非敏感）app_prefs，并刷新账本内存状态。 */
    private static void restoreImportedPreferences(Context context, Map<String, BackupData.PrefItem> appPreferences) {
        if (appPreferences == null || appPreferences.isEmpty()) return;
        // 清理旧的多账本分类/标签/商户隔离配置，避免备份里没有的残留键影响恢复结果
        com.example.budgetapp.util.LedgerItemScope.clearAll(context);
        SharedPreferences.Editor editor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
        com.example.budgetapp.util.PrefItemCodec.Writer writer = new SharedPrefsEditorWriter(editor);
        int restored = 0;
        for (Map.Entry<String, BackupData.PrefItem> entryMap : appPreferences.entrySet()) {
            String key = entryMap.getKey();
            BackupData.PrefItem item = entryMap.getValue();
            if (item == null || isSensitivePrefKey(key)) continue;
            try {
                if (com.example.budgetapp.util.PrefItemCodec.writeTo(
                        writer, key, com.example.budgetapp.util.PrefItemCodec.decode(item))) {
                    restored++;
                }
            } catch (Exception e) {
                Log.e("BackupManager", "恢复配置异常 key=" + key, e);
            }
        }
        if (restored > 0) {
            editor.apply();
            com.example.budgetapp.util.LedgerManager.reloadFromPreferences(context);
            // 恢复配置后清理自动记账内存规则缓存，避免旧进程缓存继续命中已恢复/删除的规则。
            try {
                com.example.budgetapp.util.autotrack.PayMethodAccountMemory.clear(context);
            } catch (Throwable ignored) {
            }
            try {
                com.example.budgetapp.util.autotrack.MerchantCategoryMemory.clear(context);
            } catch (Throwable ignored) {
            }
        }
    }

    // ============================================================================================
    // Excel (CSV) 导出/导入
    // ============================================================================================

    public static void exportToExcel(Context context, Uri uri, List<Transaction> transactions, List<AssetAccount> assets) throws Exception {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();

        Map<Integer, String> assetMap = new HashMap<>();
        for (AssetAccount asset : assets) {
            assetMap.put(asset.id, asset.name);
        }

        StringBuilder csvBuilder = new StringBuilder();
        csvBuilder.append('\ufeff'); // BOM

        // 【修改】写入顺序：先写配置数据，最后写交易记录

        // -------------------------
        // 1. 资产列表 (原第2部分，现移至第1)
        // -------------------------
        csvBuilder.append("=== 资产账户列表 ===\n");
        // 【修改】加入 "计入总资产" 和 "图标"
        csvBuilder.append("ID,账户名称,余额,类型,币种,计入总资产,图标,资产分类\n");
        for (AssetAccount asset : assets) {
            csvBuilder.append(asset.id).append(",");
            csvBuilder.append(escapeCsv(asset.name)).append(",");
            csvBuilder.append(asset.amount).append(",");
            String assetTypeStr;
            switch (asset.type) {
                case 1: assetTypeStr = "负债"; break;
                case 2: assetTypeStr = "借出"; break;
                default: assetTypeStr = "资产"; break;
            }
            csvBuilder.append(assetTypeStr).append(",");
            String symbol = (asset.currencySymbol == null) ? "¥" : asset.currencySymbol;
            csvBuilder.append(escapeCsv(symbol)).append(",");
            csvBuilder.append(asset.isIncludedInTotal).append(",");
            csvBuilder.append(escapeCsv(asset.svgIcon == null ? "" : asset.svgIcon)).append(",");
            csvBuilder.append(escapeCsv(asset.assetCategory == null ? "" : asset.assetCategory)).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 2. 分类预设
        // -------------------------
        csvBuilder.append("=== 分类预设配置 ===\n");
        csvBuilder.append("分类类型,分类名称\n");
        List<String> expenseCategories = CategoryManager.getExpenseCategories(context);
        for (String category : expenseCategories) {
            csvBuilder.append("支出,").append(escapeCsv(category)).append("\n");
        }
        List<String> incomeCategories = CategoryManager.getIncomeCategories(context);
        for (String category : incomeCategories) {
            csvBuilder.append("收入,").append(escapeCsv(category)).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 3. 二级分类配置
        // -------------------------
        csvBuilder.append("=== 二级分类配置 ===\n");
        csvBuilder.append("一级分类,二级分类列表\n");
        List<String> allCats = new ArrayList<>(expenseCategories);
        allCats.addAll(incomeCategories);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                csvBuilder.append(escapeCsv(parent)).append(",")
                          .append(escapeCsv(TextUtils.join("|", subs))).append("\n");
            }
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 4. 记账助手配置
        // -------------------------
        csvBuilder.append("=== 记账助手配置 ===\n");
        csvBuilder.append("配置项,值\n");
        AssistantConfig config = new AssistantConfig(context);
        csvBuilder.append("自动记账开关,").append(config.isEnabled()).append("\n");
//        csvBuilder.append("退款监听,").append(config.isRefundEnabled()).append("\n");
        csvBuilder.append("资产模块,").append(config.isAssetsEnabled()).append("\n");
        csvBuilder.append("默认资产ID,").append(config.getDefaultAssetId()).append("\n");
        csvBuilder.append("工作日加班倍率,").append(config.getWeekdayOvertimeRate()).append("\n");
        csvBuilder.append("节假日加班倍率,").append(config.getHolidayOvertimeRate()).append("\n");
        csvBuilder.append("月薪底薪,").append(config.getMonthlyBaseSalary()).append("\n");
        csvBuilder.append("支出关键字,").append(escapeCsv(joinSet(config.getExpenseKeywords()))).append("\n");
        csvBuilder.append("收入关键字,").append(escapeCsv(joinSet(config.getIncomeKeywords()))).append("\n");
        csvBuilder.append("\n\n");

        // -------------------------
        // 5. 自动资产规则
        // -------------------------
        csvBuilder.append("=== 自动资产规则 ===\n");
        csvBuilder.append("应用包名,关键字,绑定资产ID\n");
        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        for (AutoAssetManager.AssetRule rule : rules) {
            csvBuilder.append(escapeCsv(rule.packageName)).append(",");
            csvBuilder.append(escapeCsv(rule.keyword)).append(",");
            csvBuilder.append(rule.assetId).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 6. 应用偏好设置 (找到这部分，加入类型列)
        // -------------------------
        csvBuilder.append("=== 应用偏好设置 ===\n");
        csvBuilder.append("键,类型,值\n"); // 【修复】增加"类型"列
        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (isSensitivePrefKey(entry.getKey())) continue;
            BackupData.PrefItem item = com.example.budgetapp.util.PrefItemCodec.fromValue(entry.getValue());
            if (item == null) continue;
            csvBuilder.append(escapeCsv(entry.getKey())).append(",")
                    .append(escapeCsv(item.type)).append(",")
                    .append(escapeCsv(com.example.budgetapp.util.PrefItemCodec.csvValueOf(item))).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 7. 自动续费设置【新增】
        // -------------------------
        csvBuilder.append("=== 自动续费设置 ===\n");
        csvBuilder.append("JSON数据\n");
        List<RenewalItem> renewals = new AssistantConfig(context).getRenewalList();
        for (RenewalItem item : renewals) {
            csvBuilder.append(escapeCsv(item.toJson())).append("\n");
        }
        csvBuilder.append("\n\n");

        // -------------------------
        // 8. 交易记录
        // -------------------------
        csvBuilder.append("=== 交易记录 ===\n");
        // 【修改】加入币种
        csvBuilder.append("交易ID,时间,类型,分类,金额,资产账户,记录标识,备注,二级分类,币种,位置,付款人\n");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);

        for (Transaction t : transactions) {
            csvBuilder.append(t.id).append(",");
            csvBuilder.append(sdf.format(new Date(t.date))).append(",");
            String typeStr = (t.type == 0) ? "支出" : (t.type == 1 ? "收入" : "其他");
            csvBuilder.append(typeStr).append(",");
            csvBuilder.append(escapeCsv(t.category)).append(",");
            csvBuilder.append(t.amount).append(",");
            String assetName = assetMap.get(t.assetId);
            if (assetName == null) assetName = "未知账户";
            csvBuilder.append(escapeCsv(assetName)).append(",");
            csvBuilder.append(escapeCsv(t.note)).append(",");
            csvBuilder.append(escapeCsv(t.remark)).append(",");
            csvBuilder.append(escapeCsv(t.subCategory)).append(",");
            String currency = (t.currencySymbol == null) ? "¥" : t.currencySymbol;
            csvBuilder.append(escapeCsv(currency)).append(",");
            csvBuilder.append(escapeCsv(t.location)).append(",");
            csvBuilder.append(escapeCsv(t.payerLabel)).append("\n");
        }

        try (OutputStream outputStream = context.getContentResolver().openOutputStream(uri)) {
            outputStream.write(csvBuilder.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    public static BackupData importFromExcel(Context context, Uri uri) throws Exception {
        List<String> lines = new ArrayList<>();
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line);
            }
        }

        if (lines.isEmpty()) {
            throw new Exception("文件内容为空");
        }

        if (lines.get(0).startsWith("\ufeff")) {
            lines.set(0, lines.get(0).substring(1));
        }

        List<Transaction> transactions = new ArrayList<>();
        List<AssetAccount> assets = new ArrayList<>();
        List<String> expenseCats = new ArrayList<>();
        List<String> incomeCats = new ArrayList<>();
        
        List<List<String>> transactionRows = new ArrayList<>();
        List<List<String>> assetRows = new ArrayList<>();
        List<List<String>> categoryRows = new ArrayList<>();
        List<List<String>> assistantRows = new ArrayList<>(); 
        List<List<String>> ruleRows = new ArrayList<>();
        List<List<String>> subCategoryRows = new ArrayList<>();
        List<List<String>> appPrefsRows = new ArrayList<>(); // 【新增】
        List<List<String>> renewalRows = new ArrayList<>(); // 【新增】


        // 默认状态：0=交易, 1=资产, 2=分类, 3=助手, 4=规则, 5=二级分类
        // 如果没有明确Header（旧版备份），默认认为是交易记录
        int currentSection = 0; 

        for (String line : lines) {
            String trimmed = line.trim();
            if (TextUtils.isEmpty(trimmed)) continue;

            // 检测区块头
            if (trimmed.contains("=== 交易记录 ===")) { // 新增检测
                currentSection = 0; continue;
            } else if (trimmed.contains("=== 资产账户列表 ===")) {
                currentSection = 1; continue;
            } else if (trimmed.contains("=== 分类预设配置 ===")) {
                currentSection = 2; continue;
            } else if (trimmed.contains("=== 二级分类配置 ===")) {
                currentSection = 5; continue;
            } else if (trimmed.contains("=== 记账助手配置 ===")) {
                currentSection = 3; continue;
            } else if (trimmed.contains("=== 自动资产规则 ===")) {
                currentSection = 4; continue;
            }  else if (trimmed.contains("=== 应用偏好设置 ===")) { // 【新增】
                currentSection = 6; continue;
            } else if (trimmed.contains("=== 自动续费设置 ===")) { // 【新增】
                currentSection = 7; continue;
            } else if (trimmed.startsWith("交易ID,") || trimmed.startsWith("ID,")
                    || trimmed.startsWith("分类类型,") || trimmed.startsWith("配置项,")
                    || trimmed.startsWith("应用包名,") || trimmed.startsWith("一级分类,")) {
                // 跳过表头
                continue;
            }

            List<String> tokens = parseCsvLine(line);
            if (tokens.isEmpty()) continue;

            if (currentSection == 0) transactionRows.add(tokens);
            else if (currentSection == 1) assetRows.add(tokens);
            else if (currentSection == 2) categoryRows.add(tokens);
            else if (currentSection == 3) assistantRows.add(tokens);
            else if (currentSection == 4) ruleRows.add(tokens);
            else if (currentSection == 5) subCategoryRows.add(tokens);
            else if (currentSection == 6) appPrefsRows.add(tokens); // 【新增】
            else if (currentSection == 7) renewalRows.add(tokens); // 【新增】
        }

        // 解析资产 (ID映射)
        Map<String, Integer> assetNameToIdMap = new HashMap<>();
        for (List<String> row : assetRows) {
            if (row.size() < 2) continue;
            try {
                int id = Integer.parseInt(row.get(0));
                String name = row.get(1);
                double amount = parseDoubleSafe(row.size() > 2 ? row.get(2) : "0");
                String typeStr = row.size() > 3 ? row.get(3) : "资产";
                String symbol = row.size() > 4 ? row.get(4) : "¥";

                // 【必须加上这一行】声明 included 变量，读取 Excel 第6列(索引为5)的数据
                boolean included = row.size() <= 5 || Boolean.parseBoolean(row.get(5));

                int type = 0;
                if ("负债".equals(typeStr)) type = 1;
                else if ("借出".equals(typeStr)) type = 2;
                AssetAccount asset = new AssetAccount(name, amount, type);
                asset.id = id;
                asset.currencySymbol = symbol;
                asset.svgIcon = row.size() > 6 ? row.get(6) : "";
                asset.assetCategory = row.size() > 7 ? row.get(7) : "";
                asset.isIncludedInTotal = included; // 【新增】计入总资产
                assets.add(asset);
                assetNameToIdMap.put(name, id);
            } catch (Exception e) {
                Log.e("BackupManager", "解析资产行失败", e);
            }
        }

        // 解析交易
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);
        for (List<String> row : transactionRows) {
            // 至少要有到金额的列
            if (row.size() < 5) continue;
            try {
                Transaction t = new Transaction();
                try { t.id = Integer.parseInt(row.get(0)); } catch (Exception e) { t.id = 0; }
                Date date = sdf.parse(row.get(1));
                t.date = (date != null) ? date.getTime() : System.currentTimeMillis();
                String typeStr = row.get(2);
                t.type = "收入".equals(typeStr) ? 1 : ("支出".equals(typeStr) ? 0 : 2);
                t.category = row.get(3);
                t.amount = parseDoubleSafe(row.get(4));
                String assetName = (row.size() > 5) ? row.get(5) : "";
                t.assetId = assetNameToIdMap.containsKey(assetName) ? assetNameToIdMap.get(assetName) : 0;
                t.note = (row.size() > 6) ? row.get(6) : "";
                t.remark = (row.size() > 7) ? row.get(7) : "";
                t.subCategory = (row.size() > 8) ? row.get(8) : "";
                t.currencySymbol = (row.size() > 9) ? row.get(9) : "¥"; // 【新增】恢复多币种
                t.location = (row.size() > 10) ? row.get(10) : "";
                t.payerLabel = (row.size() > 11) ? row.get(11) : "";
                transactions.add(t);
            } catch (Exception e) {
                Log.e("BackupManager", "解析交易行失败", e);
            }
        }

        // 【修复】按照带类型的三列格式恢复配置。如果是旧版两列格式，则进行智能数据类型推断
        SharedPreferences.Editor editor = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit();
        for (List<String> row : appPrefsRows) {
            if (row.size() < 2) continue;

            String key = row.get(0);
            if (isSensitivePrefKey(key)) continue;

            // 兼容旧版本：只有「键、值」两列的情况
            if (row.size() == 2) {
                String val = row.get(1);
                if ("true".equalsIgnoreCase(val) || "false".equalsIgnoreCase(val)) {
                    editor.putBoolean(key, Boolean.parseBoolean(val));
                } else if (val.matches("-?\\d+")) {
                    // 纯整数（识别 Int 或 Long，比如 budget_start_time 是个极大的 Long 时间戳）
                    try {
                        long longVal = Long.parseLong(val);
                        if (longVal >= Integer.MIN_VALUE && longVal <= Integer.MAX_VALUE) {
                            editor.putInt(key, (int) longVal);
                        } else {
                            editor.putLong(key, longVal);
                        }
                    } catch (NumberFormatException e) {
                        editor.putString(key, val);
                    }
                } else if (val.matches("-?\\d+\\.\\d+")) {
                    // 浮点数（识别 Float，比如 budget_cat_交通 的 100.0）
                    try {
                        editor.putFloat(key, Float.parseFloat(val));
                    } catch (NumberFormatException e) {
                        editor.putString(key, val);
                    }
                } else {
                    // 普通字符串（如 URI）
                    editor.putString(key, val);
                }
                continue;
            }

            // 新版本：包含「键、类型、值」三列的情况
            String type = row.get(1);
            String val = row.get(2);
            try {
                com.example.budgetapp.util.PrefItemCodec.Decoded decoded =
                        com.example.budgetapp.util.PrefItemCodec.decode(type, val, null);
                if (!com.example.budgetapp.util.PrefItemCodec.writeTo(
                        new SharedPrefsEditorWriter(editor), key, decoded)) {
                    Log.w("BackupManager", "跳过不支持的配置类型 key=" + key + ", type=" + type);
                }
            } catch (Exception e) {
                Log.e("BackupManager", "Excel解析配置行失败", e);
            }
        }
        editor.apply();
        // 解析分类
        for (List<String> row : categoryRows) {
            if (row.size() < 2) continue;
            String type = row.get(0);
            String name = row.get(1);
            if ("支出".equals(type)) {
                if (!expenseCats.contains(name)) expenseCats.add(name);
            } else if ("收入".equals(type)) {
                if (!incomeCats.contains(name)) incomeCats.add(name);
            }
        }

        // 解析二级分类
        Map<String, List<String>> restoredSubMap = new HashMap<>();
        for (List<String> row : subCategoryRows) {
            if (row.size() < 2) continue;
            String parent = row.get(0);
            String subsStr = row.get(1);
            if (!TextUtils.isEmpty(subsStr)) {
                String[] subsArr = subsStr.split("\\|");
                List<String> subList = new ArrayList<>();
                for (String s : subsArr) {
                    if (!TextUtils.isEmpty(s)) subList.add(s);
                }
                CategoryManager.saveSubCategories(context, parent, subList);
                restoredSubMap.put(parent, subList);
            }
        }

        // 解析助手配置
        BackupData.AssistantConfigData restoredConfig = new BackupData.AssistantConfigData();
        AssistantConfig currentConfig = new AssistantConfig(context);
        // 初始化为当前值，防止文件缺少配置
        restoredConfig.enableAutoTrack = currentConfig.isEnabled();
//        restoredConfig.enableRefund = currentConfig.isRefundEnabled();
        restoredConfig.enableAssets = currentConfig.isAssetsEnabled();
        restoredConfig.defaultAssetId = currentConfig.getDefaultAssetId();
        
        for (List<String> row : assistantRows) {
            if (row.size() < 2) continue;
            String key = row.get(0);
            String val = row.get(1);
            try {
                switch (key) {
                    case "自动记账开关": restoredConfig.enableAutoTrack = Boolean.parseBoolean(val); break;
                    case "退款监听": restoredConfig.enableRefund = Boolean.parseBoolean(val); break;
                    case "资产模块": restoredConfig.enableAssets = Boolean.parseBoolean(val); break;
                    case "默认资产ID": restoredConfig.defaultAssetId = Integer.parseInt(val); break;
                    case "工作日加班倍率": restoredConfig.weekdayRate = Float.parseFloat(val); break;
                    case "节假日加班倍率": restoredConfig.holidayRate = Float.parseFloat(val); break;
                    case "月薪底薪": restoredConfig.monthlyBaseSalary = Float.parseFloat(val); break;
                    case "支出关键字": restoredConfig.expenseKeywords = splitSet(val); break;
                    case "收入关键字": restoredConfig.incomeKeywords = splitSet(val); break;
                }
            } catch (Exception e) {
                Log.e("BackupManager", "解析配置行失败: " + key, e);
            }
        }
        restoreAssistantConfig(context, restoredConfig);

        // 解析自动资产规则
        List<String> restoredRules = new ArrayList<>();
        List<AutoAssetManager.AssetRule> rulesToBatchAdd = new ArrayList<>();
        for (List<String> row : ruleRows) {
            if (row.size() < 3) continue;
            String pkg = row.get(0);
            String kw = row.get(1);
            try {
                int id = Integer.parseInt(row.get(2));
                AutoAssetManager.AssetRule rule = new AutoAssetManager.AssetRule(pkg, kw, id);
                rulesToBatchAdd.add(rule);
                restoredRules.add(rule.toString());
            } catch (Exception e) {
                Log.e("BackupManager", "解析规则行失败", e);
            }
        }
        AutoAssetManager.addRulesBatch(context, rulesToBatchAdd);

        // 【新增】解析自动续费设置并存入
        List<RenewalItem> restoredRenewals = new ArrayList<>();
        for (List<String> row : renewalRows) {
            if (row.size() < 1) continue;
            try {
                restoredRenewals.add(RenewalItem.fromJson(row.get(0)));
            } catch (Exception e) {
                // ignore
            }
        }
        if (!restoredRenewals.isEmpty()) {
            new AssistantConfig(context).saveRenewalList(restoredRenewals);
        }

        BackupData data = new BackupData(transactions, assets);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;
        data.assistantConfig = restoredConfig;
        data.autoAssetRules = restoredRules;
        data.subCategoryMap = restoredSubMap;
        return data;
    }

    // ============================================================================================
    // 微信 / 支付宝账单导入（解析与防误分类见 util.statement.WeChatAlipayStatementImporter）
    // ============================================================================================

    public static BackupData importFromWeChat(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.util.statement.WeChatAlipayStatementImporter.importWeChat(context, uri, allAssets, null);
    }

    /** 官方 ZIP 账单需要解压密码时使用。 */
    public static BackupData importFromWeChat(Context context, Uri uri, List<AssetAccount> allAssets,
                                              String password) throws Exception {
        return com.example.budgetapp.util.statement.WeChatAlipayStatementImporter.importWeChat(context, uri, allAssets, password);
    }

    public static BackupData importFromAlipay(Context context, Uri uri, List<AssetAccount> allAssets) throws Exception {
        return com.example.budgetapp.util.statement.WeChatAlipayStatementImporter.importAlipay(context, uri, allAssets, null);
    }

    /** 官方 ZIP 账单需要解压密码时使用。 */
    public static BackupData importFromAlipay(Context context, Uri uri, List<AssetAccount> allAssets,
                                              String password) throws Exception {
        return com.example.budgetapp.util.statement.WeChatAlipayStatementImporter.importAlipay(context, uri, allAssets, password);
    }

    // 辅助方法：安全获取 Excel 单元格内容
    private static String getCellText(List<String> row, int idx) {
        if (row == null || idx < 0 || idx >= row.size()) return "";
        String val = row.get(idx);
        return val == null ? "" : val.trim();
    }

    // 辅助方法：通过支付方式文本匹配当前项目中的资产ID
    // 统一复用 AssetAccountRules：先规范化别名（账户余额 → 支付宝余额、零钱 → 微信零钱）与卡号尾号，
    // 不再用旧版双向 contains，避免「余额」误配「余额宝」、不同尾号的银行卡混在一起。
    private static int matchAssetId(String paymentMethod, List<AssetAccount> allAssets) {
        if (TextUtils.isEmpty(paymentMethod) || "/".equals(paymentMethod)) {
            return 0; // 无有效支付方式，不关联资产
        }
        if (allAssets == null || allAssets.isEmpty()) return 0;

        List<String> names = new ArrayList<>(allAssets.size());
        for (AssetAccount asset : allAssets) {
            names.add(asset == null || asset.name == null ? "" : asset.name);
        }
        int index = com.example.budgetapp.recognition.AssetAccountRules
                .findExistingAssetIndex(paymentMethod, null, names);
        if (index >= 0) {
            AssetAccount matched = allAssets.get(index);
            return matched == null ? 0 : matched.id;
        }
        return 0; // 未匹配到任何现有资产，设为默认(0)
    }
    private static void restoreAssistantConfig(Context context, BackupData.AssistantConfigData cd) {
        if (cd == null) return;
        AssistantConfig config = new AssistantConfig(context);
        config.setEnabled(cd.enableAutoTrack);
//        config.setRefundEnabled(cd.enableRefund);
        config.setAssetsEnabled(cd.enableAssets);
        config.setDefaultAssetId(cd.defaultAssetId);
        config.setWeekdayOvertimeRate(cd.weekdayRate);
        config.setHolidayOvertimeRate(cd.holidayRate);
        config.setMonthlyBaseSalary(cd.monthlyBaseSalary);

        if (cd.expenseKeywords != null) {
            for (String k : cd.expenseKeywords) config.addExpenseKeyword(k);
        }
        if (cd.incomeKeywords != null) {
            for (String k : cd.incomeKeywords) config.addIncomeKeyword(k);
        }
    }

    private static String joinSet(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (sb.length() > 0) sb.append("|");
            sb.append(s);
        }
        return sb.toString();
    }

    private static Set<String> splitSet(String val) {
        Set<String> set = new HashSet<>();
        if (TextUtils.isEmpty(val)) return set;
        String[] parts = val.split("\\|");
        for (String p : parts) {
            if (!TextUtils.isEmpty(p)) set.add(p);
        }
        return set;
    }

    private static List<String> parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '\"') {
                    sb.append('\"'); i++; 
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                tokens.add(sb.toString()); sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        tokens.add(sb.toString());
        return tokens;
    }

    private static double parseDoubleSafe(String val) {
        try { return Double.parseDouble(val); } catch (Exception e) { return 0.0; }
    }
    
    private static String escapeCsv(String value) {
        if (value == null) return "";
        String result = value.replace("\"", "\"\""); 
        if (result.contains(",") || result.contains("\n") || result.contains("\"")) {
            return "\"" + result + "\"";
        }
        return result;
    }

    // ============================================================================================
    // WebDAV 备份上传
    // ============================================================================================
    public static void uploadToWebDAV(Context context, String webdavUrl, String username, String password, List<Transaction> transactions, List<AssetAccount> assets, List<Goal> goals) throws Exception {
        if (context != null && com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(context)) {
            throw new java.io.IOException("纯本地模式下已停用 WebDAV 云端上传");
        }
        final BackupData data = buildWebDavBackupData(context, transactions, assets, goals);
        String dirUrlStr = com.example.budgetapp.util.WebDavUploadExecutor.ensureTrailingSlash(webdavUrl);
        String authToken = com.example.budgetapp.util.WebDavUploadExecutor.buildBasicAuthToken(username, password);
        Context appCtx = context.getApplicationContext();

        File workDir = new File(appCtx.getCacheDir(), WEBDAV_TMP_DIR_NAME);
        com.example.budgetapp.util.WebDavUploadExecutor.cleanupOldTempZips(
                workDir, WEBDAV_TEMP_ZIP_MAX_AGE_MS, System.currentTimeMillis());
        File zipFile = com.example.budgetapp.util.WebDavUploadExecutor.createTempZip(workDir);
        try {
            writeBackupZipStreaming(zipFile, data);
            synchronized (UPLOAD_MUTEX) {
                com.example.budgetapp.util.WebDavUploadExecutor.uploadZip(
                        WEBDAV_HTTP_CLIENT, dirUrlStr, authToken, zipFile,
                        WEBDAV_DATA_FILE, WEBDAV_DATA_TMP_FILE, new WebDavPrefsStateStore(appCtx));
            }
        } finally {
            deleteQuietly(zipFile);
        }
    }

    private static void writeBackupZipStreaming(File zipFile, BackupData data) throws Exception {
        final Gson gson = new Gson();
        com.example.budgetapp.util.WebDavUploadExecutor.writeZipStreaming(
                zipFile, JSON_FILE_NAME,
                writer -> gson.toJson(data, (Appendable) writer));
    }

    /** 构建与原上传完全一致的 BackupData 对象（字段、顺序、演示模式禁止导出检查保持原样）。 */
    private static BackupData buildWebDavBackupData(Context context, List<Transaction> transactions,
                                                    List<AssetAccount> assets, List<Goal> goals) {
        if (transactions == null) transactions = new ArrayList<>();
        if (assets == null) assets = new ArrayList<>();
        if (goals == null) goals = new ArrayList<>();
        BackupData data = new BackupData(transactions, assets, goals);

        List<String> expenseCats = CategoryManager.getExpenseCategories(context);
        List<String> incomeCats = CategoryManager.getIncomeCategories(context);
        data.expenseCategories = expenseCats;
        data.incomeCategories = incomeCats;

        Map<String, List<String>> subMap = new HashMap<>();
        List<String> allCats = new ArrayList<>(expenseCats);
        allCats.addAll(incomeCats);
        for (String parent : allCats) {
            List<String> subs = CategoryManager.getSubCategories(context, parent);
            if (subs != null && !subs.isEmpty()) {
                subMap.put(parent, subs);
            }
        }
        data.subCategoryMap = subMap;

        List<AutoAssetManager.AssetRule> rules = AutoAssetManager.getRules(context);
        List<String> ruleStrings = new ArrayList<>();
        for (AutoAssetManager.AssetRule rule : rules) {
            ruleStrings.add(rule.toString());
        }
        data.autoAssetRules = ruleStrings;

        AssistantConfig config = new AssistantConfig(context);
        BackupData.AssistantConfigData configData = new BackupData.AssistantConfigData();
        configData.enableAutoTrack = config.isEnabled();
        configData.enableAssets = config.isAssetsEnabled();
        configData.defaultAssetId = config.getDefaultAssetId();
        configData.expenseKeywords = config.getExpenseKeywords();
        configData.incomeKeywords = config.getIncomeKeywords();
        configData.weekdayRate = config.getWeekdayOvertimeRate();
        configData.holidayRate = config.getHolidayOvertimeRate();
        configData.monthlyBaseSalary = config.getMonthlyBaseSalary();

        data.assistantConfig = configData;
        data.renewalList = config.getRenewalList();

        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(context)) {
            throw new IllegalStateException("演示模式下禁止上传备份");
        }
        AppDatabase db = AppDatabase.getDatabase(context);
        data.ledgers = sanitizeLedgersForBackup(db.ledgerDao().getAllLedgersSync());
        data.aaMembers = db.aaLedgerDao().getAllMembersGlobalSync();
        data.aaExpenses = db.aaLedgerDao().getAllExpensesGlobalSync();
        data.recurringRules = db.recurringRuleDao().getAllRulesSync();
        data.bigItems = db.bigItemDao().getAllBigItemsSync();
        populateV9Data(db, data);

        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        data.appPreferences = com.example.budgetapp.util.PrefItemCodec.collectFromMap(
                prefs.getAll(), BackupManager::isSensitivePrefKey);
        return data;
    }

    /** SharedPreferences 持久化的 MKCOL / MOVE 状态存储（避免每次 MKCOL，重启后也不重复 MOVE 试探）。 */
    private static final class WebDavPrefsStateStore implements com.example.budgetapp.util.WebDavUploadExecutor.StateStore {
        private final SharedPreferences prefs;

        WebDavPrefsStateStore(Context appCtx) {
            this.prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        }

        @Override
        public boolean isMoveUnsupported(String dirUrl) {
            if (WEBDAV_MOVE_UNSUPPORTED_DIRS.contains(dirUrl)) return true;
            java.util.Set<String> stored = prefs.getStringSet(KEY_WEBDAV_MOVE_UNSUPPORTED_SET, null);
            return stored != null && stored.contains(dirUrl);
        }

        @Override
        public void markMoveUnsupported(String dirUrl) {
            synchronized (WebDavPrefsStateStore.class) {
                WEBDAV_MOVE_UNSUPPORTED_DIRS.add(dirUrl);
                java.util.Set<String> stored = prefs.getStringSet(KEY_WEBDAV_MOVE_UNSUPPORTED_SET, null);
                java.util.Set<String> merged = stored == null
                        ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
                if (merged.add(dirUrl)) {
                    prefs.edit().putStringSet(KEY_WEBDAV_MOVE_UNSUPPORTED_SET, merged).apply();
                }
            }
        }

        @Override
        public boolean isDirVerified(String dirUrl) {
            return dirUrl != null && dirUrl.equals(prefs.getString(KEY_WEBDAV_VERIFIED_DIR, null));
        }

        @Override
        public void markDirVerified(String dirUrl) {
            prefs.edit().putString(KEY_WEBDAV_VERIFIED_DIR, dirUrl).apply();
        }

        @Override
        public void clearDirVerified(String dirUrl) {
            prefs.edit().remove(KEY_WEBDAV_VERIFIED_DIR).apply();
        }
    }

    private static synchronized void clearCachedAutoUploadZip() {
        if (cachedAutoZipFile != null) {
            deleteQuietly(cachedAutoZipFile);
            cachedAutoZipFile = null;
        }
        cachedAutoZipDirUrl = null;
        cachedAutoZipGeneration = -1L;
        cachedAutoZipCreatedAt = 0L;
    }

    private static void deleteQuietly(File file) {
        try {
            if (file != null && file.exists() && !file.delete()) {
                Log.w("BackupManager", "WebDAV 临时 zip 删除失败: " + file.getName());
            }
        } catch (Throwable ignored) {
        }
    }

    /** v9：模板、存钱计划及其明细、真实资产快照随全量备份一起保存。 */
    private static void populateV9Data(AppDatabase db, BackupData data) {
        data.entryTemplates = db.entryTemplateDao().getAllForBackupSync();
        data.assetSnapshots = db.assetSnapshotDao().getAllSync();
        List<SavingPlan> plans = db.savingPlanDao().getAllForBackupSync();
        data.savingPlans = plans;
        List<SavingPlanEntry> entries = new ArrayList<>();
        if (plans != null && !plans.isEmpty()) {
            // 一次查出全部存钱明细（ORDER BY occurredAt DESC, id DESC 与单计划查询一致）后在内存按计划分组，
            // 消除逐计划 getEntriesSync 的 N+1 SQL 查询；拼接顺序与原逐计划查询完全相同。
            List<SavingPlanEntry> allEntries = db.savingPlanDao().getAllEntriesSync();
            Map<Integer, List<SavingPlanEntry>> byPlanId = new HashMap<>();
            if (allEntries != null) {
                for (SavingPlanEntry entry : allEntries) {
                    if (entry == null) continue;
                    List<SavingPlanEntry> bucket = byPlanId.get(entry.planId);
                    if (bucket == null) {
                        bucket = new ArrayList<>();
                        byPlanId.put(entry.planId, bucket);
                    }
                    bucket.add(entry);
                }
            }
            for (SavingPlan plan : plans) {
                if (plan == null) continue;
                List<SavingPlanEntry> planEntries = byPlanId.get(plan.id);
                if (planEntries != null) entries.addAll(planEntries);
            }
        }
        data.savingPlanEntries = entries;
        ReimbursementClaimDao claimDao = db.reimbursementClaimDao();
        data.reimbursementClaims = claimDao.getAllClaimsSync();
        data.reimbursementClaimItems = claimDao.getAllClaimItemsForBackupSync();
        data.reimbursementClaimPayouts = claimDao.getAllPayoutsSync();
        data.reimbursementClaimAllocations = claimDao.getAllAllocationsSync();
        data.investmentTrades = db.investmentTradeDao().getAllSync();
    }

    // ============================================================================================
    // WebDAV 备份下载与同步
    // ============================================================================================
    public static BackupData downloadFromWebDAV(Context context, String webdavUrl, String username, String password) throws Exception {
        if (context != null && com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(context)) {
            throw new java.io.IOException("纯本地模式下已停用 WebDAV 云端下载");
        }
        String targetUrl = webdavUrl;
        if (!targetUrl.endsWith("/")) targetUrl += "/";
        targetUrl += "budget_backup.zip"; // 下载固定的备份文件名

        java.net.URL url = new java.net.URL(targetUrl);
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();

        // 1. 配置 HTTP GET 请求和 Basic 认证
        conn.setRequestMethod("GET");
        String auth = username + ":" + password;
        String encodedAuth = android.util.Base64.encodeToString(auth.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
        conn.setRequestProperty("Authorization", "Basic " + encodedAuth);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);

        // 2. 检查服务器响应码与解析流（确保异常路径也能断开连接，且不在抑制范围外提前写库/写偏好）
        try {
            int responseCode = conn.getResponseCode();
            if (responseCode == 404) {
                throw new Exception("服务器上找不到备份文件，请先在其他设备上执行“上传数据”。");
            } else if (responseCode < 200 || responseCode >= 300) {
                throw new Exception("服务器返回错误状态码: " + responseCode + " - " + conn.getResponseMessage());
            }

            // 3. 将网络流转为 ZIP 流并解析内部的 JSON 文件（纯解析，不做副作用写入）
            try (InputStream inputStream = conn.getInputStream();
                 ZipInputStream zis = new ZipInputStream(inputStream)) {

                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (entry.getName().equals(JSON_FILE_NAME)) {
                        String json = readBoundedText(
                                new InputStreamReader(zis, StandardCharsets.UTF_8), "云端备份文件 ");
                        Gson gson = new Gson();
                        BackupData data = gson.fromJson(json, BackupData.class);
                        if (data == null) {
                            throw new Exception("备份文件内容为空或格式无效。");
                        }
                        return data;
                    }
                }
            }
        } finally {
            conn.disconnect();
        }
        throw new Exception("备份文件中未找到有效的数据。");
    }

    /**
     * WebDAV 覆盖式恢复单一入口：
     * 全程在 auto-sync 抑制期与单个 Room 事务内完成多账本、分类、偏好与全部业务表替换，
     * 避免下载阶段提前触发 3s 自动上传把半恢复/缺表状态反写覆盖云端。
     */
    public static void restoreWebDavReplaceSync(Context context, BackupData data) {
        if (context == null || data == null) return;
        Context appContext = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(appContext);

        runWithAutoSyncSuppressed(() -> {
            db.runInTransaction(() -> {
                // 1. 恢复应用配置与分类（全程受 restoreDepth 抑制，不触发自动上传）
                if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                    CategoryManager.saveExpenseCategories(appContext, data.expenseCategories);
                }
                if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                    CategoryManager.saveIncomeCategories(appContext, data.incomeCategories);
                }
                if (data.autoAssetRules != null && !data.autoAssetRules.isEmpty()) {
                    List<AutoAssetManager.AssetRule> parsedRules = new ArrayList<>();
                    for (String ruleStr : data.autoAssetRules) {
                        AutoAssetManager.AssetRule rule = AutoAssetManager.AssetRule.fromString(ruleStr);
                        if (rule != null) {
                            parsedRules.add(rule);
                        }
                    }
                    AutoAssetManager.addRulesBatch(appContext, parsedRules);
                }
                if (data.assistantConfig != null) {
                    restoreAssistantConfig(appContext, data.assistantConfig);
                }
                if (data.subCategoryMap != null) {
                    for (Map.Entry<String, List<String>> entryMap : data.subCategoryMap.entrySet()) {
                        CategoryManager.saveSubCategories(appContext, entryMap.getKey(), entryMap.getValue());
                    }
                }
                if (data.renewalList != null) {
                    new AssistantConfig(appContext).saveRenewalList(data.renewalList);
                }
                restoreLedgersAndNormalizeRecords(appContext, data, true);
                restoreImportedPreferences(appContext, data.appPreferences);

                // 2. 清理旧数据（覆盖式同步会替换交易 ID，旧的导入批次不能再指向新账单）
                db.importBatchDao().deleteAllItems();
                db.importBatchDao().deleteAll();
                db.transactionDao().deleteAll();
                db.goalDao().deleteAll();
                db.recurringRuleDao().deleteAll();
                db.bigItemDao().deleteAll();
                List<AssetAccount> oldAssets = db.assetAccountDao().getAllAssetsSync();
                if (oldAssets != null) {
                    for (AssetAccount oldAsset : oldAssets) {
                        db.assetAccountDao().delete(oldAsset);
                    }
                }

                // 3. 插入新数据（对旧版备份实体做非空归一化，避免 NOT NULL 约束失败）
                if (data.assets != null && !data.assets.isEmpty()) {
                    for (AssetAccount asset : data.assets) {
                        if (asset == null) continue;
                        normalizeAssetAccount(asset);
                        db.assetAccountDao().insert(asset);
                    }
                }
                if (data.records != null && !data.records.isEmpty()) {
                    for (Transaction t : data.records) {
                        if (t != null) normalizeTransaction(t);
                    }
                    db.transactionDao().insertAll(data.records);
                }
                if (data.goals != null && !data.goals.isEmpty()) {
                    db.goalDao().insertAll(data.goals);
                }
                if (data.recurringRules != null && !data.recurringRules.isEmpty()) {
                    for (com.example.budgetapp.database.RecurringRule rule : data.recurringRules) {
                        if (rule == null) continue;
                        normalizeRecurringRuleV44(rule);
                        db.recurringRuleDao().insert(rule);
                    }
                }
                if (data.bigItems != null && !data.bigItems.isEmpty()) {
                    for (com.example.budgetapp.database.BigItem item : data.bigItems) {
                        if (item == null) continue;
                        db.bigItemDao().insert(item);
                    }
                }

                // 4. 同一事务内恢复模板、存钱计划/明细、资产快照、报销单等 v9+ 新表
                restoreV9DataReplaceInternal(db, data);
            });
        });

        // 覆盖恢复成功后取消待发自动上传任务并清除 dirty 标记，避免反写覆盖云端
        synchronized (AUTO_SYNC_LOCK) {
            if (pendingAutoSyncTask != null && !pendingAutoSyncTask.isDone()) {
                pendingAutoSyncTask.cancel(false);
                pendingAutoSyncTask = null;
            }
        }
        appContext.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_WEBDAV_SYNC_DIRTY, false)
                .apply();
        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
        publishRestoredEvents();
    }

    private static void publishRestoredEvents() {
        com.example.budgetapp.events.LedgerChangeEvent[] events = new com.example.budgetapp.events.LedgerChangeEvent[]{
                com.example.budgetapp.events.LedgerChangeEvent.TRANSACTION,
                com.example.budgetapp.events.LedgerChangeEvent.ASSET,
                com.example.budgetapp.events.LedgerChangeEvent.GOAL,
                com.example.budgetapp.events.LedgerChangeEvent.BIG_ITEM,
                com.example.budgetapp.events.LedgerChangeEvent.RECURRING,
                com.example.budgetapp.events.LedgerChangeEvent.SAVINGS_PLAN,
                com.example.budgetapp.events.LedgerChangeEvent.REIMBURSEMENT,
                com.example.budgetapp.events.LedgerChangeEvent.INVESTMENT,
                com.example.budgetapp.events.LedgerChangeEvent.IMPORT_BATCH,
                com.example.budgetapp.events.LedgerChangeEvent.LEDGER_SCOPE,
                com.example.budgetapp.events.LedgerChangeEvent.CATEGORY_CATALOG
        };
        for (com.example.budgetapp.events.LedgerChangeEvent event : events) {
            com.example.budgetapp.events.LedgerChangeBus.publish(event);
        }
    }

    /**
     * 【多账本】恢复账本列表并兼容老版本备份：
     * - 若备份含 ledgers：清洗非空字段与 AA 约束后入库（replaceAll=true 时先清空旧账本），并确保至少存在一个默认普通账本。
     * - 若为老版本备份（ledgers 为空）：保留/确保默认账本 id=1 存在。
     * - 遍历 data.records，缺省或无效 ledgerId 统一回落至默认账本（兜底 1L）。
     */
    private static void restoreLedgersAndNormalizeRecords(Context context, BackupData data, boolean replaceAll) {
        if (data == null) return;
        final List<com.example.budgetapp.database.LedgerEntity> sanitizedLedgers = new ArrayList<>();
        final Set<Long> validLedgerIds = new HashSet<>();
        long fallbackDefaultId = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;

        if (data.ledgers != null && !data.ledgers.isEmpty()) {
            boolean hasDefaultNormal = false;
            for (com.example.budgetapp.database.LedgerEntity src : data.ledgers) {
                if (src == null) continue;
                if (src.syncId == null || src.syncId.trim().isEmpty()) {
                    src.syncId = java.util.UUID.randomUUID().toString();
                }
                if (src.name == null || src.name.trim().isEmpty()) {
                    src.name = "日常账本";
                }
                if (src.description == null) {
                    src.description = "";
                }
                if (!com.example.budgetapp.database.LedgerEntity.TYPE_AA.equals(src.type)) {
                    src.type = com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL;
                }
                if (src.isAaMode()) {
                    src.includeInTotal = false;
                    src.isDefault = false;
                }
                if (src.isDefault && src.isNormalMode()) {
                    if (!hasDefaultNormal) {
                        hasDefaultNormal = true;
                        if (src.id > 0L) fallbackDefaultId = src.id;
                    } else {
                        src.isDefault = false;
                    }
                }
                sanitizedLedgers.add(src);
                if (src.id > 0L) {
                    validLedgerIds.add(src.id);
                }
            }
            if (!hasDefaultNormal) {
                com.example.budgetapp.database.LedgerEntity firstNormal = null;
                for (com.example.budgetapp.database.LedgerEntity l : sanitizedLedgers) {
                    if (l.isNormalMode()) {
                        firstNormal = l;
                        break;
                    }
                }
                if (firstNormal != null) {
                    firstNormal.isDefault = true;
                    if (firstNormal.id > 0L) fallbackDefaultId = firstNormal.id;
                } else {
                    com.example.budgetapp.database.LedgerEntity def = new com.example.budgetapp.database.LedgerEntity(
                            "日常账本", "", com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                    def.id = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
                    def.isDefault = true;
                    sanitizedLedgers.add(0, def);
                    validLedgerIds.add(def.id);
                    fallbackDefaultId = def.id;
                }
            }
        }

        // 老版本备份或引用无效 ledgerId 的账单统一回落至默认账本
        if (data.records != null) {
            for (Transaction t : data.records) {
                if (t == null) continue;
                if (t.ledgerId <= 0L) {
                    t.ledgerId = fallbackDefaultId;
                } else if (!validLedgerIds.isEmpty() && !validLedgerIds.contains(t.ledgerId)) {
                    t.ledgerId = fallbackDefaultId;
                }
            }
        }

        final Context appCtx = context.getApplicationContext();
        final long finalFallbackDefaultId = fallbackDefaultId;
        Runnable persistTask = () -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appCtx);
                db.runInTransaction(() -> {
                    if (!sanitizedLedgers.isEmpty()) {
                        if (replaceAll) {
                            db.ledgerDao().deleteAll();
                        }
                        db.ledgerDao().insertAll(sanitizedLedgers);
                    }
                    // 【AA 记账】恢复 AA 成员与分摊账单（老版本备份为空时跳过）
                    if (replaceAll) {
                        db.aaLedgerDao().deleteAllMembers();
                        db.aaLedgerDao().deleteAllExpenses();
                        db.aaLedgerDao().deleteAllPendingOps();
                    }
                    if (data.aaMembers != null && !data.aaMembers.isEmpty()) {
                        db.aaLedgerDao().upsertMembers(data.aaMembers);
                    }
                    if (data.aaExpenses != null && !data.aaExpenses.isEmpty()) {
                        db.aaLedgerDao().upsertExpenses(data.aaExpenses);
                    }
                    // 确保默认普通账本始终存在
                    if (db.ledgerDao().getDefaultLedgerSync() == null) {
                        List<com.example.budgetapp.database.LedgerEntity> all = db.ledgerDao().getAllLedgersSync();
                        com.example.budgetapp.database.LedgerEntity firstNormal = null;
                        if (all != null) {
                            for (com.example.budgetapp.database.LedgerEntity l : all) {
                                if (l != null && l.isNormalMode()) {
                                    firstNormal = l;
                                    break;
                                }
                            }
                        }
                        if (firstNormal != null) {
                            db.ledgerDao().clearDefaultFlag();
                            db.ledgerDao().setDefaultById(firstNormal.id);
                        } else {
                            com.example.budgetapp.database.LedgerEntity def = new com.example.budgetapp.database.LedgerEntity(
                                    "日常账本", "", com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                            def.id = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
                            def.isDefault = true;
                            db.ledgerDao().insert(def);
                        }
                    }
                });
                // 若当前激活账本已不存在，重置为默认账本
                long activeId = com.example.budgetapp.util.LedgerManager.getActiveLedgerId(appCtx);
                if (activeId > com.example.budgetapp.util.LedgerManager.TOTAL_LEDGER_ID
                        && db.ledgerDao().getLedgerByIdSync(activeId) == null) {
                    com.example.budgetapp.util.LedgerManager.setActiveLedgerId(appCtx, finalFallbackDefaultId);
                }
            } catch (Throwable e) {
                Log.e("BackupManager", "恢复多账本数据失败", e);
            }
        };

        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            AppDatabase.databaseWriteExecutor.execute(persistTask);
        } else {
            persistTask.run();
        }
    }

    // ============================================================================================
    // WebDAV 自动同步辅助方法
    // ============================================================================================
    
    /**
     * 触发 WebDAV 自动上传（如果已启用自动同步）
     * 此方法会在后台线程执行，不会阻塞主线程
     * 
     * @param context 上下文
     */
    public static void triggerAutoUploadIfEnabled(Context context) {
        if (context == null || restoreDepth.get() > 0) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(appCtx)) {
            return; // 纯本地模式下禁止 WebDAV 自动联网上传
        }
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(appCtx)) {
            return; // 演示模式下禁止自动上传，避免覆盖云端真实备份
        }
        SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("webdav_auto_sync", false)) {
            return; // 自动同步未启用，直接返回
        }
        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = com.example.budgetapp.util.SecretStore.getSecret(appCtx, WEBDAV_PREFS_NAME, "webdav_password");
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) {
            return; // 配置不完整，直接返回
        }
        // 标记脏位，避免进程在防抖窗口或弱网下被杀导致漏传；同时递增数据代数供重试 zip 复用判新
        prefs.edit().putBoolean(KEY_WEBDAV_SYNC_DIRTY, true).apply();
        DATA_DIRTY_GENERATION.incrementAndGet();
        autoSyncRetryCount.set(0);
        scheduleAutoUpload(appCtx, AUTO_SYNC_DEBOUNCE_MS);
    }

    /**
     * 应用回到前台时调用：若上次自动同步因断网或后台被杀未完成（存在脏标记），自动补传一次。
     */
    public static void flushPendingAutoUploadIfNeeded(Context context) {
        if (context == null || restoreDepth.get() > 0) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (com.example.budgetapp.util.LocalOnlyModeManager.isEnabled(appCtx)) {
            return; // 纯本地模式下禁止 WebDAV 自动联网上传
        }
        if (com.example.budgetapp.util.DemoModeManager.isDemoMode(appCtx)) {
            return;
        }
        SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("webdav_auto_sync", false) || !prefs.getBoolean(KEY_WEBDAV_SYNC_DIRTY, false)) {
            return;
        }
        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = com.example.budgetapp.util.SecretStore.getSecret(appCtx, WEBDAV_PREFS_NAME, "webdav_password");
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) {
            return;
        }
        scheduleAutoUpload(appCtx, 500L);
    }

    private static void scheduleAutoUpload(Context appCtx, long delayMs) {
        synchronized (AUTO_SYNC_LOCK) {
            if (isAutoUploading.get()) {
                hasPendingAfterUpload.set(true);
                return;
            }
            if (pendingAutoSyncTask != null && !pendingAutoSyncTask.isDone()) {
                pendingAutoSyncTask.cancel(false);
            }
            pendingAutoSyncTask = AUTO_SYNC_SCHEDULER.schedule(
                    () -> executeAutoUpload(appCtx),
                    Math.max(0L, delayMs),
                    TimeUnit.MILLISECONDS
            );
        }
    }

    private static void executeAutoUpload(Context appCtx) {
        if (restoreDepth.get() > 0 || com.example.budgetapp.util.DemoModeManager.isDemoMode(appCtx)) {
            return;
        }
        SharedPreferences prefs = appCtx.getSharedPreferences(WEBDAV_PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("webdav_auto_sync", false)) {
            return;
        }
        String url = prefs.getString("webdav_url", "");
        String username = prefs.getString("webdav_username", "");
        String password = com.example.budgetapp.util.SecretStore.getSecret(appCtx, WEBDAV_PREFS_NAME, "webdav_password");
        if (url.isEmpty() || username.isEmpty() || password.isEmpty()) {
            return;
        }
        if (!isAutoUploading.compareAndSet(false, true)) {
            hasPendingAfterUpload.set(true);
            return;
        }
        try {
            executeAutoUploadZipWithRetryReuse(appCtx, url, username, password);

            prefs.edit()
                    .putLong("webdav_last_backup_time", System.currentTimeMillis())
                    .putBoolean(KEY_WEBDAV_SYNC_DIRTY, false)
                    .remove(KEY_WEBDAV_LAST_ERROR)
                    .apply();
            autoSyncRetryCount.set(0);
            Log.d("BackupManager", "WebDAV 自动上传成功");
        } catch (Exception e) {
            String errMsg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            prefs.edit()
                    .putBoolean(KEY_WEBDAV_SYNC_DIRTY, true)
                    .putString(KEY_WEBDAV_LAST_ERROR, errMsg)
                    .apply();
            Log.e("BackupManager", "WebDAV 自动上传失败: " + errMsg, e);
            int attempt = autoSyncRetryCount.getAndIncrement();
            if (attempt < AUTO_SYNC_RETRY_DELAYS_MS.length) {
                long retryDelay = AUTO_SYNC_RETRY_DELAYS_MS[attempt];
                synchronized (AUTO_SYNC_LOCK) {
                    if (pendingAutoSyncTask != null && !pendingAutoSyncTask.isDone()) {
                        pendingAutoSyncTask.cancel(false);
                    }
                    pendingAutoSyncTask = AUTO_SYNC_SCHEDULER.schedule(
                            () -> executeAutoUpload(appCtx),
                            retryDelay,
                            TimeUnit.MILLISECONDS
                    );
                }
            } else {
                // 本轮重试次数已耗尽：清理留待重试的临时 zip，后续由脏标记补传或新触发重新打包最新数据
                clearCachedAutoUploadZip();
            }
        } finally {
            isAutoUploading.set(false);
            if (hasPendingAfterUpload.getAndSet(false)) {
                scheduleAutoUpload(appCtx, AUTO_SYNC_DEBOUNCE_MS);
            }
        }
    }

    /**
     * 自动上传执行体（在 UPLOAD_MUTEX 内串行打包/上传）：
     * 若上次失败留下的临时 zip 对应目录一致且自打包以来没有新数据变更（DATA_DIRTY_GENERATION 未变），
     * 15s/60s 网络重试直接复用该 zip，不重新查库/序列化/压缩；上传成功后立即清理临时文件。
     */
    private static void executeAutoUploadZipWithRetryReuse(Context appCtx, String url,
                                                           String username, String password) throws Exception {
        String dirUrlStr = com.example.budgetapp.util.WebDavUploadExecutor.ensureTrailingSlash(url);
        String authToken = com.example.budgetapp.util.WebDavUploadExecutor.buildBasicAuthToken(username, password);
        File workDir = new File(appCtx.getCacheDir(), WEBDAV_TMP_DIR_NAME);
        cleanupWebDavTempZips(workDir);

        synchronized (UPLOAD_MUTEX) {
            long now = System.currentTimeMillis();
            long currentGen = DATA_DIRTY_GENERATION.get();
            boolean canReuse = cachedAutoZipFile != null
                    && cachedAutoZipFile.isFile()
                    && cachedAutoZipFile.length() > 0L
                    && dirUrlStr.equals(cachedAutoZipDirUrl)
                    && cachedAutoZipGeneration == currentGen
                    && (now - cachedAutoZipCreatedAt) < WEBDAV_TEMP_ZIP_MAX_AGE_MS;

            File zipToUpload;
            if (canReuse) {
                zipToUpload = cachedAutoZipFile;
                Log.d("BackupManager", "WebDAV 自动上传重试：数据未变更，复用已打包临时 zip");
            } else {
                clearCachedAutoUploadZip();
                AppDatabase db = AppDatabase.getDatabase(appCtx);
                List<Transaction> transactions = db.transactionDao().getAllTransactionsSync();
                List<AssetAccount> assets = db.assetAccountDao().getAllAssetsSync();
                List<Goal> goals = db.goalDao().getAllGoalsSync();
                BackupData data = buildWebDavBackupData(appCtx, transactions, assets, goals);

                File freshZip = com.example.budgetapp.util.WebDavUploadExecutor.createTempZip(workDir);
                try {
                    writeBackupZipStreaming(freshZip, data);
                } catch (Exception e) {
                    deleteQuietly(freshZip);
                    throw e;
                }
                cachedAutoZipFile = freshZip;
                cachedAutoZipDirUrl = dirUrlStr;
                cachedAutoZipGeneration = currentGen;
                cachedAutoZipCreatedAt = System.currentTimeMillis();
                zipToUpload = freshZip;
            }

            com.example.budgetapp.util.WebDavUploadExecutor.uploadZip(
                    WEBDAV_HTTP_CLIENT, dirUrlStr, authToken, zipToUpload,
                    WEBDAV_DATA_FILE, WEBDAV_DATA_TMP_FILE, new WebDavPrefsStateStore(appCtx));
            // 上传成功：清理临时 zip 与缓存引用
            clearCachedAutoUploadZip();
        }
    }

    private static void cleanupWebDavTempZips(File workDir) {
        com.example.budgetapp.util.WebDavUploadExecutor.cleanupOldTempZips(
                workDir, WEBDAV_TEMP_ZIP_MAX_AGE_MS, System.currentTimeMillis());
    }

    public static class ImportResult {
        public final int recordCount;
        public final int assetCount;
        public final long batchId;

        public ImportResult(int recordCount, int assetCount) {
            this(recordCount, assetCount, 0L);
        }

        public ImportResult(int recordCount, int assetCount, long batchId) {
            this.recordCount = recordCount;
            this.assetCount = assetCount;
            this.batchId = batchId;
        }
    }

    /**
     * 在事务中同步导入资产和交易记录，并将账单的 assetId / relatedAssetId
     * 从旧备份中的资产 ID 映射为新数据库中的真实资产 ID，防止恢复后账单关联资产错乱。
     * 必须在后台线程调用。
     */
    public static ImportResult importBackupDataToDb(Context context, BackupData data, boolean deduplicate) {
        return importBackupDataToDb(context, data, deduplicate, null);
    }

    /**
     * 与三参版本相同；提供 sourceInfo 时在同一导入事务内额外记录导入批次与每条入账账单的指纹。
     * 旧调用方（备份恢复等）传 null，不产生导入批次。
     */
    public static ImportResult importBackupDataToDb(Context context, BackupData data, boolean deduplicate,
                                                    ImportBatchManager.SourceInfo sourceInfo) {
        if (data == null) return new ImportResult(0, 0, 0L);

        Context appContext = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(appContext);
        final int[] counts = new int[2]; // [0]=recordCount, [1]=assetCount
        final long[] batchIdHolder = new long[1];
        final List<Transaction> insertedTransactions = sourceInfo == null ? null : new ArrayList<>();

        restoreDepth.incrementAndGet();
        try {
            db.runInTransaction(() -> {
                // 账本、规则与配置统一在用户确认后的同一事务里恢复（importFromZip 已改为纯解析，不再提前写库/写偏好）
                restoreLedgersAndNormalizeRecords(appContext, data, false);
            if (data.autoAssetRules != null && !data.autoAssetRules.isEmpty()) {
                List<AutoAssetManager.AssetRule> parsedRules = new ArrayList<>();
                for (String ruleStr : data.autoAssetRules) {
                    try {
                        AutoAssetManager.AssetRule rule = AutoAssetManager.AssetRule.fromString(ruleStr);
                        if (rule != null) {
                            parsedRules.add(rule);
                        }
                    } catch (Throwable t) {
                        Log.e("BackupManager", "恢复自动资产规则失败", t);
                    }
                }
                AutoAssetManager.addRulesBatch(appContext, parsedRules);
            }
            if (data.assistantConfig != null) {
                restoreAssistantConfig(appContext, data.assistantConfig);
            }
            if (data.renewalList != null) {
                new AssistantConfig(appContext).saveRenewalList(data.renewalList);
            }
            restoreImportedPreferences(appContext, data.appPreferences);

            List<AssetAccount> existingAssets = db.assetAccountDao().getAllAssetsSync();
            if (existingAssets == null) existingAssets = new ArrayList<>();
            Map<Integer, Integer> assetIdMap = new HashMap<>();

            if (data.assets != null && !data.assets.isEmpty()) {
                for (AssetAccount a : data.assets) {
                    if (a == null) continue;
                    normalizeAssetAccount(a);
                    int oldId = a.id;
                    AssetAccount matched = deduplicate ? findMatchingAsset(a, existingAssets) : null;
                    if (matched != null) {
                        if (oldId > 0) assetIdMap.put(oldId, matched.id);
                    } else {
                        a.id = 0;
                        int newId = (int) db.assetAccountDao().insertAndReturnId(a);
                        a.id = newId;
                        existingAssets.add(a);
                        if (oldId > 0) assetIdMap.put(oldId, newId);
                        counts[1]++;
                    }
                }
            }

            if (data.goals != null && !data.goals.isEmpty()) {
                List<com.example.budgetapp.database.Goal> existingGoals =
                        deduplicate ? db.goalDao().getAllGoalsSync() : new ArrayList<>();
                if (existingGoals == null) existingGoals = new ArrayList<>();
                for (com.example.budgetapp.database.Goal g : data.goals) {
                    if (g == null) continue;
                    boolean dup = false;
                    if (deduplicate) {
                        for (com.example.budgetapp.database.Goal eg : existingGoals) {
                            if (eg != null && Objects.equals(eg.name, g.name)
                                    && Math.abs(eg.targetAmount - g.targetAmount) < 0.0001
                                    && eg.createdAt == g.createdAt) {
                                dup = true;
                                break;
                            }
                        }
                    }
                    if (!dup) {
                        g.id = 0;
                        db.goalDao().insert(g);
                        if (deduplicate) existingGoals.add(g);
                    }
                }
            }

            if (data.assistantConfig != null && data.assistantConfig.defaultAssetId > 0) {
                Integer mappedDefaultId = assetIdMap.get(data.assistantConfig.defaultAssetId);
                if (mappedDefaultId != null) {
                    new AssistantConfig(appContext).setDefaultAssetId(mappedDefaultId);
                }
            }

            if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                CategoryManager.saveExpenseCategories(appContext, data.expenseCategories);
            }
            if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                CategoryManager.saveIncomeCategories(appContext, data.incomeCategories);
            }
            if (data.subCategoryMap != null && !data.subCategoryMap.isEmpty()) {
                for (Map.Entry<String, List<String>> entry : data.subCategoryMap.entrySet()) {
                    CategoryManager.saveSubCategories(appContext, entry.getKey(), entry.getValue());
                }
            }

            // 按主键游标分批预建紧凑查重索引（按 date|type 分桶 + 单号表）：避免 O(M×N) 全表扫描、重复正则剥离与全量实体驻留。
            TransactionImportDedup.Index dedupIndex = deduplicate
                    ? TransactionImportDedup.buildBatched(
                            (lastId, limit) -> db.transactionDao().getTransactionsPageAfterId(lastId, limit), 2000)
                    : null;
            Map<Integer, Integer> restoredTxIds = new HashMap<>();

            if (data.records != null && !data.records.isEmpty()) {
                for (Transaction t : data.records) {
                    if (t == null) continue;
                    normalizeTransaction(t);
                    if (t.assetId > 0 && assetIdMap.containsKey(t.assetId)) {
                        t.assetId = assetIdMap.get(t.assetId);
                    }
                    if (t.reimburseAssetId > 0 && assetIdMap.containsKey(t.reimburseAssetId)) {
                        t.reimburseAssetId = assetIdMap.get(t.reimburseAssetId);
                    }
                    if (t.targetAssetId > 0 && assetIdMap.containsKey(t.targetAssetId)) {
                        t.targetAssetId = assetIdMap.get(t.targetAssetId);
                    }
                    // 导入路径只写账单不改当前账户余额（AGENTS 约定）：导入副本不得标记「已应用余额」，
                    // 否则后续用户删除/撤回这笔账单时会去减一笔从未加进当前账户的款。
                    t.transferBalanceApplied = false;
                    if (!deduplicate || !dedupIndex.isDuplicate(t)) {
                        int oldTxId = t.id;
                        t.id = 0;
                        long insertedId = db.transactionDao().insertAndReturnId(t);
                        if (insertedId > 0 && insertedId <= Integer.MAX_VALUE) {
                            t.id = (int) insertedId;
                            if (oldTxId > 0) restoredTxIds.put(oldTxId, t.id);
                        }
                        if (insertedTransactions != null && t.id > 0) {
                            insertedTransactions.add(t);
                        }
                        if (deduplicate) dedupIndex.add(t);
                        counts[0]++;
                    }
                }
            }

            if (data.recurringRules != null && !data.recurringRules.isEmpty()) {
                for (com.example.budgetapp.database.RecurringRule rule : data.recurringRules) {
                    if (rule == null) continue;
                    normalizeRecurringRuleV44(rule);
                    if (rule.assetId > 0 && assetIdMap.containsKey(rule.assetId)) {
                        rule.assetId = assetIdMap.get(rule.assetId);
                    }
                    rule.id = 0;
                    db.recurringRuleDao().insert(rule);
                }
            }
            if (data.bigItems != null && !data.bigItems.isEmpty()) {
                for (com.example.budgetapp.database.BigItem item : data.bigItems) {
                    if (item == null) continue;
                    if (item.linkedTransactionId > 0 && restoredTxIds.containsKey(item.linkedTransactionId)) {
                        item.linkedTransactionId = restoredTxIds.get(item.linkedTransactionId);
                    }
                    item.id = 0;
                    db.bigItemDao().insert(item);
                }
            }

            // v9 新数据：在同一事务内随资产/账单一起恢复，旧备份缺少这些字段时保持现库不变。
            restoreV9DataIntoDb(db, data, assetIdMap, restoredTxIds, deduplicate);

            // 导入批次与账单同一事务写入；任一步失败都会整体回滚。
            if (sourceInfo != null && insertedTransactions != null && !insertedTransactions.isEmpty()) {
                long now = System.currentTimeMillis();
                ImportBatch batch = new ImportBatch();
                batch.sourceName = sourceInfo.sourceName.isEmpty() ? "未知来源" : sourceInfo.sourceName;
                batch.fileName = sourceInfo.fileName;
                batch.fileHash = sourceInfo.fileHash;
                batch.createdAt = now;
                batch.totalRows = sourceInfo.totalRows > 0 ? sourceInfo.totalRows : insertedTransactions.size();
                batch.insertedCount = insertedTransactions.size();
                batch.skippedCount = Math.max(0, batch.totalRows - batch.insertedCount);
                batch.undoneCount = 0;
                batch.status = ImportBatch.STATUS_ACTIVE;
                batch.summary = sourceInfo.summary;
                long newBatchId = db.importBatchDao().insert(batch);
                for (Transaction inserted : insertedTransactions) {
                    ImportBatchItem item = new ImportBatchItem();
                    item.batchId = newBatchId;
                    item.transactionId = inserted.id;
                    item.rowFingerprint = ImportBatchFingerprint.transactionFingerprint(inserted);
                    item.state = ImportBatchItem.STATE_PENDING;
                    item.createdAt = now;
                    db.importBatchDao().insertItem(item);
                }
                batchIdHolder[0] = newBatchId;
            }
            });
        } finally {
            restoreDepth.decrementAndGet();
        }

        com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
        triggerAutoUploadIfEnabled(appContext);
        publishRestoredEvents();
        return new ImportResult(counts[0], counts[1], batchIdHolder[0]);
    }

    /**
     * 恢复 v9 新增表。必须在 importBackupDataToDb 的同一事务内、资产与账单映射完成后调用。
     * 旧备份中四个列表为 null 时完全不动现有模板/计划/快照。
     */
    private static void restoreV9DataIntoDb(AppDatabase db, BackupData data,
                                            Map<Integer, Integer> assetIdMap,
                                            Map<Integer, Integer> restoredTxIds,
                                            boolean deduplicate) {
        // 1) 记账模板：归档状态一并保留，旧 assetId 映射到恢复后的资产 ID。
        if (data.entryTemplates != null) {
            List<EntryTemplate> existing = deduplicate
                    ? db.entryTemplateDao().getAllForBackupSync() : new ArrayList<>();
            if (existing == null) existing = new ArrayList<>();
            for (EntryTemplate tpl : data.entryTemplates) {
                if (tpl == null) continue;
                normalizeEntryTemplateV44(tpl);
                tpl.id = 0;
                tpl.assetId = remapRestoredAssetId(tpl.assetId, assetIdMap);
                if (deduplicate && hasEquivalentTemplate(existing, tpl)) continue;
                long inserted = db.entryTemplateDao().insert(tpl);
                if (deduplicate && inserted > 0) existing.add(tpl);
            }
        }

        // 2) 存钱计划：计划与明细重新分配 ID；真实转账关联映射到恢复后的交易 ID。
        Map<Integer, Integer> planIdMap = new HashMap<>();
        if (data.savingPlans != null) {
            List<SavingPlan> existing = deduplicate
                    ? db.savingPlanDao().getAllForBackupSync() : new ArrayList<>();
            if (existing == null) existing = new ArrayList<>();
            for (SavingPlan plan : data.savingPlans) {
                if (plan == null) continue;
                int oldPlanId = plan.id;
                plan.id = 0;
                plan.sourceAssetId = remapRestoredAssetId(plan.sourceAssetId, assetIdMap);
                plan.targetAssetId = remapRestoredAssetId(plan.targetAssetId, assetIdMap);
                if (plan.sourceAssetId <= 0 || plan.targetAssetId <= 0
                        || plan.sourceAssetId == plan.targetAssetId) {
                    // 关联账户已不在备份中：保留计划进度，降级为只记进度，绝不指向错误的账户。
                    plan.sourceAssetId = 0;
                    plan.targetAssetId = 0;
                }
                if (deduplicate && hasEquivalentSavingPlan(existing, plan)) continue;
                long newId = db.savingPlanDao().insert(plan);
                if (newId > 0 && newId <= Integer.MAX_VALUE) {
                    plan.id = (int) newId;
                    if (oldPlanId > 0) planIdMap.put(oldPlanId, plan.id);
                    if (deduplicate) existing.add(plan);
                }
            }
        }
        if (data.savingPlanEntries != null) {
            for (SavingPlanEntry entry : data.savingPlanEntries) {
                if (entry == null) continue;
                Integer mappedPlanId = planIdMap.get(entry.planId);
                if (mappedPlanId == null) continue;
                entry.id = 0;
                entry.planId = mappedPlanId;
                if (entry.transactionId > 0) {
                    Integer mappedTxId = restoredTxIds.get(entry.transactionId);
                    entry.transactionId = mappedTxId != null ? mappedTxId : 0;
                }
                db.savingPlanDao().insertEntry(entry);
            }
        }

        // 3) 真实资产快照：只映射能确定归属的账户，保留原始日期/币种/数值与历史轨迹。
        if (data.assetSnapshots != null) {
            for (AssetSnapshot snapshot : data.assetSnapshots) {
                if (snapshot == null) continue;
                Integer mappedAccountId = assetIdMap.get(snapshot.accountId);
                if (mappedAccountId == null || mappedAccountId <= 0) continue;
                snapshot.id = 0;
                snapshot.accountId = mappedAccountId;
                db.assetSnapshotDao().upsert(snapshot);
            }
        }
        restoreClaimDataIntoDb(db, data, assetIdMap, restoredTxIds, deduplicate);
        restoreInvestmentTradesIntoDb(db, data, assetIdMap, deduplicate);
    }

    /** v50：理财买卖台账，账户 ID 映射到恢复后的资产；台账本身不再重算持仓（持仓随资产行一起恢复）。 */
    private static void restoreInvestmentTradesIntoDb(AppDatabase db, BackupData data,
                                                      Map<Integer, Integer> assetIdMap,
                                                      boolean deduplicate) {
        if (data.investmentTrades == null) return;
        com.example.budgetapp.database.InvestmentTradeDao dao = db.investmentTradeDao();
        List<com.example.budgetapp.database.InvestmentTrade> existing =
                deduplicate ? dao.getAllSync() : new ArrayList<>();
        if (existing == null) existing = new ArrayList<>();
        for (com.example.budgetapp.database.InvestmentTrade trade : data.investmentTrades) {
            if (trade == null) continue;
            Integer mappedAccountId = assetIdMap.get(trade.accountId);
            if (mappedAccountId == null || mappedAccountId <= 0) continue;
            trade.id = 0;
            trade.accountId = mappedAccountId;
            if (trade.note == null) trade.note = "";
            if (trade.currencySymbol == null || trade.currencySymbol.isEmpty()) trade.currencySymbol = "¥";
            if (deduplicate && hasEquivalentInvestmentTrade(existing, trade)) continue;
            long newId = dao.insert(trade);
            if (newId > 0 && newId <= Integer.MAX_VALUE) {
                trade.id = (int) newId;
                if (deduplicate) existing.add(trade);
            }
        }
    }

    private static boolean hasEquivalentInvestmentTrade(
            List<com.example.budgetapp.database.InvestmentTrade> existing,
            com.example.budgetapp.database.InvestmentTrade incoming) {
        for (com.example.budgetapp.database.InvestmentTrade item : existing) {
            if (item == null) continue;
            if (item.accountId == incoming.accountId
                    && item.tradeTime == incoming.tradeTime
                    && item.direction == incoming.direction
                    && Math.abs(item.quantity - incoming.quantity) < 0.0000001
                    && Math.abs(item.amount - incoming.amount) < 0.0001
                    && Math.abs(item.fee - incoming.fee) < 0.0001) {
                return true;
            }
        }
        return false;
    }

    /** v10：报销单及明细/到账/分摊。必须位于资产与交易 ID 映射完成后、同一恢复事务内。 */
    private static void restoreClaimDataIntoDb(AppDatabase db, BackupData data,
                                               Map<Integer, Integer> assetIdMap,
                                               Map<Integer, Integer> restoredTxIds,
                                               boolean deduplicate) {
        if (data.reimbursementClaims == null && data.reimbursementClaimItems == null
                && data.reimbursementClaimPayouts == null && data.reimbursementClaimAllocations == null) {
            return;
        }
        ReimbursementClaimDao dao = db.reimbursementClaimDao();
        Map<Integer, Integer> claimIdMap = new HashMap<>();
        Map<Long, Long> payoutIdMap = new HashMap<>();

        if (data.reimbursementClaims != null) {
            List<ReimbursementClaim> existing = deduplicate ? dao.getAllClaimsSync() : new ArrayList<>();
            if (existing == null) existing = new ArrayList<>();
            for (ReimbursementClaim claim : data.reimbursementClaims) {
                if (claim == null) continue;
                int oldId = claim.id;
                claim.id = 0;
                if (deduplicate && hasEquivalentClaim(existing, claim)) continue;
                long newId = dao.insert(claim);
                if (newId > 0 && newId <= Integer.MAX_VALUE) {
                    claim.id = (int) newId;
                    if (oldId > 0) claimIdMap.put(oldId, claim.id);
                    if (deduplicate) existing.add(claim);
                }
            }
        }

        if (data.reimbursementClaimItems != null) {
            for (ReimbursementClaimItem item : data.reimbursementClaimItems) {
                if (item == null) continue;
                Integer newClaimId = claimIdMap.get(item.claimId);
                Integer newTxId = restoredTxIds.get(item.transactionId);
                if (newClaimId == null || newTxId == null) continue;
                item.id = 0;
                item.claimId = newClaimId;
                item.transactionId = newTxId;
                dao.insertItem(item);
            }
        }

        if (data.reimbursementClaimPayouts != null) {
            for (ReimbursementClaimPayout payout : data.reimbursementClaimPayouts) {
                if (payout == null) continue;
                Integer newClaimId = claimIdMap.get(payout.claimId);
                if (newClaimId == null) continue;
                long oldPayoutId = payout.id;
                payout.id = 0;
                payout.claimId = newClaimId;
                payout.assetId = remapRestoredAssetId(payout.assetId, assetIdMap);
                long newPayoutId = dao.insertPayout(payout);
                if (newPayoutId > 0) {
                    payout.id = newPayoutId;
                    if (oldPayoutId > 0) payoutIdMap.put(oldPayoutId, newPayoutId);
                }
            }
        }

        if (data.reimbursementClaimAllocations != null) {
            for (ReimbursementClaimAllocation allocation : data.reimbursementClaimAllocations) {
                if (allocation == null) continue;
                Long newPayoutId = payoutIdMap.get(allocation.payoutId);
                Integer newTxId = restoredTxIds.get(allocation.transactionId);
                if (newPayoutId == null || newTxId == null) continue;
                allocation.id = 0;
                allocation.payoutId = newPayoutId;
                allocation.transactionId = newTxId;
                dao.insertAllocation(allocation);
            }
        }
    }

    private static boolean hasEquivalentClaim(List<ReimbursementClaim> existing, ReimbursementClaim incoming) {
        if (existing == null || incoming == null) return false;
        for (ReimbursementClaim item : existing) {
            if (item == null) continue;
            if (Objects.equals(item.title, incoming.title)
                    && Objects.equals(item.payer, incoming.payer)
                    && Objects.equals(item.currencySymbol, incoming.currencySymbol)
                    && item.createdAt == incoming.createdAt) {
                return true;
            }
        }
        return false;
    }

    private static int remapRestoredAssetId(int oldId, Map<Integer, Integer> assetIdMap) {
        if (oldId <= 0) return 0;
        Integer mapped = assetIdMap.get(oldId);
        return mapped != null && mapped > 0 ? mapped : 0;
    }

    /**
     * WebDAV“整库覆盖”专用：调用方已经在同一事务清理并重插账单/资产（保留原 ID），
     * 这里按原 ID 覆盖 v9 新表，使模板账户、计划账户、计划明细及交易关联继续有效。
     * 老备份字段为 null 时不清本机对应表。
     */
    /**
     * 在执行回调期间抑制自动 WebDAV 上传（用于覆盖式恢复事务，避免恢复中途反向触发上传）。
     */
    public static void runWithAutoSyncSuppressed(Runnable action) {
        if (action == null) return;
        restoreDepth.incrementAndGet();
        try {
            action.run();
        } finally {
            restoreDepth.decrementAndGet();
        }
    }

    public static void restoreV9DataReplace(AppDatabase db, BackupData data) {
        if (db == null || data == null) return;
        restoreDepth.incrementAndGet();
        try {
            restoreV9DataReplaceInternal(db, data);
        } finally {
            restoreDepth.decrementAndGet();
        }
    }

    private static void restoreV9DataReplaceInternal(AppDatabase db, BackupData data) {
        if (data.entryTemplates != null) {
            db.entryTemplateDao().deleteAll();
            for (EntryTemplate tpl : data.entryTemplates) {
                if (tpl == null) continue;
                normalizeEntryTemplateV44(tpl);
                db.entryTemplateDao().insert(tpl);
            }
        }
        if (data.savingPlans != null || data.savingPlanEntries != null) {
            db.savingPlanDao().deleteAllEntries();
            db.savingPlanDao().deleteAllPlans();
            if (data.savingPlans != null) {
                for (SavingPlan plan : data.savingPlans) {
                    if (plan == null) continue;
                    db.savingPlanDao().insert(plan);
                }
            }
            if (data.savingPlanEntries != null) {
                for (SavingPlanEntry entry : data.savingPlanEntries) {
                    if (entry == null) continue;
                    db.savingPlanDao().insertEntry(entry);
                }
            }
        }
        if (data.assetSnapshots != null) {
            db.assetSnapshotDao().deleteAll();
            for (AssetSnapshot snapshot : data.assetSnapshots) {
                if (snapshot == null) continue;
                db.assetSnapshotDao().upsert(snapshot);
            }
        }
        if (data.reimbursementClaims != null || data.reimbursementClaimItems != null
                || data.reimbursementClaimPayouts != null || data.reimbursementClaimAllocations != null) {
            ReimbursementClaimDao dao = db.reimbursementClaimDao();
            dao.deleteAllAllocations();
            dao.deleteAllPayouts();
            dao.deleteAllItems();
            dao.deleteAllClaims();
            if (data.reimbursementClaims != null) {
                for (ReimbursementClaim claim : data.reimbursementClaims) {
                    if (claim != null) dao.insert(claim);
                }
            }
            if (data.reimbursementClaimItems != null) {
                for (ReimbursementClaimItem item : data.reimbursementClaimItems) {
                    if (item != null) dao.insertItem(item);
                }
            }
            if (data.reimbursementClaimPayouts != null) {
                for (ReimbursementClaimPayout payout : data.reimbursementClaimPayouts) {
                    if (payout != null) dao.insertPayout(payout);
                }
            }
            if (data.reimbursementClaimAllocations != null) {
                for (ReimbursementClaimAllocation allocation : data.reimbursementClaimAllocations) {
                    if (allocation != null) dao.insertAllocation(allocation);
                }
            }
        }
        if (data.investmentTrades != null) {
            com.example.budgetapp.database.InvestmentTradeDao dao = db.investmentTradeDao();
            dao.deleteAll();
            for (com.example.budgetapp.database.InvestmentTrade trade : data.investmentTrades) {
                if (trade == null) continue;
                trade.id = 0;
                if (trade.note == null) trade.note = "";
                if (trade.currencySymbol == null || trade.currencySymbol.isEmpty()) trade.currencySymbol = "¥";
                dao.insert(trade);
            }
        }
    }

    /** 旧备份没有 v44 位置/付款人字段，Gson 反序列化会得到 null；入库前归一为空串，避免 NOT NULL 约束失败。 */
    private static void normalizeEntryTemplateV44(EntryTemplate tpl) {
        if (tpl.location == null) tpl.location = "";
        if (tpl.payerLabel == null) tpl.payerLabel = "";
    }

    private static void normalizeRecurringRuleV44(com.example.budgetapp.database.RecurringRule rule) {
        if (rule.location == null) rule.location = "";
        if (rule.payerLabel == null) rule.payerLabel = "";
    }

    /** 防止旧版备份（如 < v43）Gson 反序列化出 null 写入 Room NOT NULL 列。 */
    private static void normalizeAssetAccount(AssetAccount asset) {
        if (asset.investmentHoldingJson == null) asset.investmentHoldingJson = "";
        if (asset.currencySymbol == null || asset.currencySymbol.isEmpty()) asset.currencySymbol = "¥";
        if (asset.customColorHex == null) asset.customColorHex = "";
        if (asset.svgIcon == null) asset.svgIcon = "";
        if (asset.assetCategory == null) asset.assetCategory = "";
        if (asset.paidInstallments == null) asset.paidInstallments = "[]";
        if (asset.noteText == null) asset.noteText = "";
        if (asset.photoPaths == null) asset.photoPaths = "[]";
        if (asset.repaymentHighlightColor == null) asset.repaymentHighlightColor = "";
    }

    private static void normalizeTransaction(Transaction t) {
        if (t.location == null) t.location = "";
        if (t.payerLabel == null) t.payerLabel = "";
        if (t.currencySymbol == null || t.currencySymbol.isEmpty()) t.currencySymbol = "¥";
        if (t.subCategory == null) t.subCategory = "";
        if (t.note == null) t.note = "";
        if (t.remark == null) t.remark = "";
        if (t.type != 2) {
            t.transferBalanceApplied = false;
        }
    }

    private static boolean hasEquivalentTemplate(List<EntryTemplate> existing, EntryTemplate incoming) {
        if (existing == null || incoming == null) return false;
        for (EntryTemplate item : existing) {
            if (item == null) continue;
            if (Objects.equals(item.name, incoming.name)
                    && item.type == incoming.type
                    && Objects.equals(item.category, incoming.category)
                    && Math.abs(item.amount - incoming.amount) < 0.0001) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasEquivalentSavingPlan(List<SavingPlan> existing, SavingPlan incoming) {
        if (existing == null || incoming == null) return false;
        for (SavingPlan item : existing) {
            if (item == null) continue;
            if (Objects.equals(item.name, incoming.name)
                    && Objects.equals(item.ruleType, incoming.ruleType)
                    && Objects.equals(item.frequency, incoming.frequency)
                    && item.periodCount == incoming.periodCount
                    && item.startDate == incoming.startDate
                    && item.startAmountCents == incoming.startAmountCents
                    && item.stepCents == incoming.stepCents
                    && item.targetCents == incoming.targetCents) {
                return true;
            }
        }
        return false;
    }

    private static AssetAccount findMatchingAsset(AssetAccount target, List<AssetAccount> existingList) {
        if (target == null || existingList == null) return null;
        for (AssetAccount ext : existingList) {
            if (Objects.equals(ext.name, target.name) && ext.type == target.type) {
                return ext;
            }
        }
        return null;
    }

    }
