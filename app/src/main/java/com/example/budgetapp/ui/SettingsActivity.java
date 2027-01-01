package com.example.budgetapp.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;


import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.budgetapp.BackupData;
import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.importbatch.ImportBatchManager;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.ExternalImportHelper;
import com.example.budgetapp.util.UniversalBookkeepingImporter;
import com.example.budgetapp.viewmodel.FinanceViewModel;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class SettingsActivity extends AppCompatActivity {

    private FinanceViewModel financeViewModel;
    private List<AssetAccount> allAssets = new ArrayList<>();
    private String pendingUniversalImportSource = null;
    private volatile boolean importInProgress = false;

    /** 在主线程拷贝资产列表快照，避免后台导入线程与 LiveData 回调并发读写同一引用。 */
    private List<AssetAccount> snapshotAssets() {
        List<AssetAccount> src = allAssets;
        return src == null ? java.util.Collections.emptyList() : new ArrayList<>(src);
    }

    // --- 系统页面往返期间保护任务：文件选择器打开时应用会退到后台，
    // 若此时被「后台隐藏与保活」finishAndRemoveTask，ActivityResult 会丢失，导入就表现为没反应。
    @Override
    public void startActivityForResult(android.content.Intent intent, int requestCode) {
        com.example.budgetapp.util.PickerGuard.begin();
        super.startActivityForResult(intent, requestCode);
    }

    @Override
    public void startActivityForResult(android.content.Intent intent, int requestCode,
                                       @androidx.annotation.Nullable android.os.Bundle options) {
        com.example.budgetapp.util.PickerGuard.begin();
        super.startActivityForResult(intent, requestCode, options);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        com.example.budgetapp.util.PickerGuard.end();
        super.onActivityResult(requestCode, resultCode, data);
    }

    // --- 查重辅助方法 开始 ---
    private boolean isDuplicateAsset(AssetAccount a, List<AssetAccount> existingList) {
        if (existingList == null || existingList.isEmpty()) return false;
        for (AssetAccount ext : existingList) {
            // 资产名称和类型一致即认为重复
            if (Objects.equals(ext.name, a.name) && ext.type == a.type) {
                return true;
            }
        }
        return false;
    }

    // =========================================================
    // Verifin 导入 Launcher
    // =========================================================
    private final ActivityResultLauncher<String[]> importVerifinLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null || financeViewModel == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("Verifin", () -> {
                    BackupData data = BackupManager.importFromVerifin(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(
                            appContext, uri, "Verifin", data, "Verifin 导入");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("Verifin", parsed.data, parsed.info, () ->
                            processImportedData(parsed.data, "Verifin", parsed.info));
                });
            }
    );

    // 1. 定义飞鸭记账导入的 Launcher
    private final ActivityResultLauncher<String[]> importFeiyaLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("飞鸭记账", () -> {
                    BackupData data = BackupManager.importFromFeiya(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(appContext, uri, "飞鸭记账", data, "飞鸭记账账单");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("飞鸭记账", parsed.data, parsed.info, null);
                });
            }
    );

    // 银行流水 PDF 导入 Launcher（支持电子版文本与密码解密）
    private final ActivityResultLauncher<String[]> importBankPdfLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                parseAndImportBankPdf(uri, null);
            }
    );

    private void parseAndImportBankPdf(android.net.Uri uri, @androidx.annotation.Nullable String password) {
        Toast.makeText(this, "正在解析银行流水 PDF...", Toast.LENGTH_SHORT).show();
        com.example.budgetapp.util.ImportProgressNotifier.start(this, "银行流水 (PDF)", "正在本地解析 PDF...");
        new Thread(() -> {
            com.example.budgetapp.importbatch.BankStatementPdfParser.ParseResult result;
            try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    com.example.budgetapp.util.ImportProgressNotifier.fail(this, "银行流水 (PDF)", "无法读取所选 PDF 文件");
                    runOnUiThread(() -> Toast.makeText(this, "无法读取所选 PDF 文件", Toast.LENGTH_LONG).show());
                    return;
                }
                result = com.example.budgetapp.importbatch.BankStatementPdfParser.parsePdf(
                        this, is, uri.getLastPathSegment(), password);
            } catch (Throwable t) {
                com.example.budgetapp.util.ImportProgressNotifier.fail(this, "银行流水 (PDF)", "解析异常：" + t.getClass().getSimpleName());
                runOnUiThread(() -> Toast.makeText(this,
                        "银行流水 PDF 解析异常（" + t.getClass().getSimpleName() + "）：" + t.getMessage(),
                        Toast.LENGTH_LONG).show());
                return;
            }

            com.example.budgetapp.importbatch.BankStatementPdfParser.DedupeResult dedupeResult = null;
            if (result.isSuccess() && !result.transactions.isEmpty()) {
                long minDate = Long.MAX_VALUE;
                long maxDate = Long.MIN_VALUE;
                for (Transaction t : result.transactions) {
                    if (t.date < minDate) minDate = t.date;
                    if (t.date > maxDate) maxDate = t.date;
                }
                long pad = 24L * 60L * 60L * 1000L;
                List<Transaction> existing = com.example.budgetapp.database.AppDatabase
                        .getDatabase(this)
                        .transactionDao()
                        .getTransactionsByRange(minDate - pad, maxDate + pad);
                dedupeResult = com.example.budgetapp.importbatch.BankStatementPdfParser
                        .filterSettlementDuplicates(result.transactions, existing);
                preclassifyBankTransactions(result.transactions, result.accountHolderName);
            }
            final com.example.budgetapp.importbatch.BankStatementPdfParser.DedupeResult finalDedupe = dedupeResult;
            final String accountHolderName = result.accountHolderName;

            runOnUiThread(() -> {
                if (result.status == com.example.budgetapp.importbatch.BankStatementPdfParser.Status.PASSWORD_REQUIRED
                        || result.status == com.example.budgetapp.importbatch.BankStatementPdfParser.Status.WRONG_PASSWORD) {
                    String title = result.status == com.example.budgetapp.importbatch.BankStatementPdfParser.Status.WRONG_PASSWORD
                            ? "密码错误，请重新输入 PDF 密码"
                            : "输入 PDF 打开密码";
                    com.example.budgetapp.util.ImportProgressNotifier.fail(this, "银行流水 (PDF)", title);
                    com.example.budgetapp.miuix.MiuixDialogHelper.showTextInputDialog(
                            this,
                            title,
                            "请输入打开密码（仅本地解密）",
                            "确认",
                            "取消",
                            pwd -> {
                                if (pwd != null && !pwd.isEmpty()) {
                                    parseAndImportBankPdf(uri, pwd);
                                }
                            }
                    );
                    return;
                }
                if (!result.isSuccess()) {
                    String errMsg = result.errorMessage != null ? result.errorMessage : "PDF 解析失败";
                    com.example.budgetapp.util.ImportProgressNotifier.fail(this, "银行流水 (PDF)", errMsg);
                    Toast.makeText(this, errMsg, Toast.LENGTH_LONG).show();
                    return;
                }
                if (result.transactions.isEmpty()) {
                    String msg = result.warnings.isEmpty()
                            ? "未识别出有效的银行流水记录"
                            : result.warnings.get(0);
                    com.example.budgetapp.util.ImportProgressNotifier.fail(this, "银行流水 (PDF)", msg);
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                    return;
                }
                List<Transaction> toImport = finalDedupe != null ? finalDedupe.kept : result.transactions;
                List<Transaction> skippedDups = finalDedupe != null ? finalDedupe.skipped : new ArrayList<>();
                String label = result.bankName + "流水(PDF)";
                if (!skippedDups.isEmpty()) {
                    showBankPdfDedupeDialog(uri, label, toImport, skippedDups, accountHolderName);
                    return;
                }
                BackupData data = new BackupData();
                data.records = new ArrayList<>(toImport);
                data.assets = new ArrayList<>();
                ImportBatchManager.SourceInfo info = buildImportSourceInfo(uri, label, data, label);
                showImportPreview(label, data, info, null, accountHolderName);
            });
        }).start();
    }

    private void preclassifyBankTransactions(List<Transaction> transactions, String accountHolderName) {
        if (transactions == null || transactions.isEmpty()) return;
        for (Transaction t : transactions) {
            if (t == null) continue;
            com.example.budgetapp.importbatch.BankStatementRuleClassifier.MatchResult ruleHit =
                    com.example.budgetapp.importbatch.BankStatementRuleClassifier.classify(
                            t, accountHolderName, null);
            if (ruleHit.isMatched()) {
                com.example.budgetapp.importbatch.BankStatementRuleClassifier.applyToTransaction(t, ruleHit);
                continue;
            }
            if (t.type == 0 || t.type == 1) {
                String text = ((t.note == null ? "" : t.note) + " " + (t.remark == null ? "" : t.remark)).trim();
                com.example.budgetapp.recognition.DefaultCategoryRules.Match defMatch =
                        com.example.budgetapp.recognition.DefaultCategoryRules.match(this, text, t.type);
                if (defMatch != null && defMatch.category != null && !defMatch.category.isEmpty()) {
                    t.category = defMatch.category;
                    t.subCategory = defMatch.subCategory == null ? "" : defMatch.subCategory;
                }
            }
        }
    }

    private void showBankPdfDedupeDialog(
            android.net.Uri uri,
            String label,
            List<Transaction> kept,
            List<Transaction> skippedDups,
            String accountHolderName
    ) {
        com.example.budgetapp.miuix.MiuixImportDialogs.showBankPdfDedupeDialog(
                this,
                label,
                kept.size(),
                skippedDups,
                () -> com.example.budgetapp.util.ImportProgressNotifier.fail(this, label, "已取消导入"),
                restoredList -> {
                    List<Transaction> restored = restoredList == null ? new ArrayList<>() : restoredList;
                    List<Transaction> finalRecords = new ArrayList<>(kept);
                    finalRecords.addAll(restored);
                    if (finalRecords.isEmpty()) {
                        com.example.budgetapp.util.ImportProgressNotifier.fail(this, label, "未选择任何需要导入的流水");
                        Toast.makeText(this, "未选择任何需要导入的流水", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    BackupData data = new BackupData();
                    data.records = finalRecords;
                    data.assets = new ArrayList<>();
                    int skippedRemain = skippedDups.size() - restored.size();
                    data.importSummary = "跳过疑似重复 " + skippedRemain + " 笔，手动恢复 " + restored.size() + " 笔";
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(uri, label, data, data.importSummary);
                    showImportPreview(label, data, info, null, accountHolderName);
                }
        );
    }

    // 通用表格账单导入 Launcher（列头关键词自动识别，复用 util/autotrack/TableBillParser）
    // 列头关键词出处：apk_analysis/work/base3_report.md R8–R20
    private final ActivityResultLauncher<String[]> importGenericCsvLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("通用表格账单", () -> {
                    BackupData data = BackupManager.importFromGenericCsv(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(appContext, uri, "通用表格账单", data, "通用表格账单");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("通用表格账单", parsed.data, parsed.info, null);
                });
            }
    );

    // 1. 定义咔皮记账导入 Launcher (与其它 Launcher 放在类的顶层)
    private final ActivityResultLauncher<String[]> importKapiLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null || financeViewModel == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("咔皮记账", () -> {
                    BackupData data = BackupManager.importFromKapi(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(
                            appContext, uri, "咔皮记账", data, "咔皮记账导入");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("咔皮记账", parsed.data, parsed.info, () ->
                            processImportedData(parsed.data, "咔皮记账", parsed.info));
                });
            }
    );

    private final ActivityResultLauncher<String[]> importXiaoXingLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null || financeViewModel == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("小星记账", () -> {
                    BackupData data = BackupManager.importFromXiaoXing(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(
                            appContext, uri, "小星记账", data, "小星记账导入");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("小星记账", parsed.data, parsed.info, () ->
                            processImportedData(parsed.data, "小星记账", parsed.info));
                });
            }
    );

    // --- 查重辅助方法 结束 ---

    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"),
            uri -> {
                if (uri != null) {
                    // 开一个子线程来查询数据库并导出
                    new Thread(() -> {
                        try {
                            com.example.budgetapp.database.AppDatabase db = com.example.budgetapp.database.AppDatabase.getDatabase(getApplicationContext());
                            List<com.example.budgetapp.database.Transaction> fullTransactions = db.transactionDao().getAllTransactionsSync();
                            List<com.example.budgetapp.database.Goal> allGoals = db.goalDao().getAllGoalsSync();

                            // 导出全库账单与全部账本
                            BackupManager.exportToZip(SettingsActivity.this, uri, fullTransactions, allAssets, allGoals);

                            runOnUiThread(() -> Toast.makeText(SettingsActivity.this, "导出成功", Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(SettingsActivity.this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }
            }
    );

    private final ActivityResultLauncher<String[]> importBeeCountLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("蜜蜂记账", () -> {
                    BackupData data = BackupManager.importFromBeeCount(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(appContext, uri, "蜜蜂记账", data, "蜜蜂记账账单");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("蜜蜂记账", parsed.data, parsed.info, null);
                });
            }
    );

    private final ActivityResultLauncher<String> exportExcelLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            List<Transaction> exportTxs = com.example.budgetapp.database.AppDatabase
                                    .getDatabase(getApplicationContext()).transactionDao()
                                    .getAllTransactionsOrderByDateDescSync();
                            final List<Transaction> safeTxs = exportTxs != null ? exportTxs : new ArrayList<>();
                            BackupManager.exportToExcel(this, uri, safeTxs, allAssets);
                            runOnUiThread(() -> Toast.makeText(this, "Excel 导出成功", Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }, "settings-export-excel").start();
                }
            }
    );

    private final ActivityResultLauncher<String> exportImportTemplateLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            uri -> {
                com.example.budgetapp.util.PickerGuard.end();
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            BackupManager.exportImportTemplate(this, uri);
                            runOnUiThread(() -> Toast.makeText(this, "通用导入模板已保存", Toast.LENGTH_LONG).show());
                        } catch (Throwable t) {
                            runOnUiThread(() -> Toast.makeText(this,
                                    "模板保存失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()),
                                    Toast.LENGTH_LONG).show());
                        }
                    }, "export-import-template").start();
                }
            }
    );

    private final ActivityResultLauncher<String> exportTemplateLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"),
            uri -> {
                com.example.budgetapp.util.PickerGuard.end();
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            BackupManager.exportBillTemplateCsv(this, uri);
                            runOnUiThread(() -> Toast.makeText(this,
                                    "账单导入模板 (CSV) 已保存，填写后可通过「导入账单」导入",
                                    Toast.LENGTH_LONG).show());
                        } catch (Throwable t) {
                            runOnUiThread(() -> Toast.makeText(this,
                                    "模板导出失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()),
                                    Toast.LENGTH_LONG).show());
                        }
                    }, "export-bill-template-csv").start();
                }
            }
    );

    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            BackupData data = BackupManager.importFromZip(this, uri);
                            BackupManager.ImportResult result = BackupManager.importBackupDataToDb(this, data, true);
                            runOnUiThread(() -> Toast.makeText(
                                    this,
                                    String.format("成功导入: %d条账单, %d个资产 (已过滤重复)", result.recordCount, result.assetCount),
                                    Toast.LENGTH_LONG
                            ).show());
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(this, "导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }
            }
    );

    private final ActivityResultLauncher<String[]> importExcelLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            if (BackupManager.isStandardBillTemplate(this, uri)) {
                                BackupData data = BackupManager.importFromBillTemplate(this, uri, allAssets);
                                ImportBatchManager.SourceInfo info = buildImportSourceInfo(uri, "标准账单模板", data, "标准账单模板");
                                runOnUiThread(() -> showImportPreview("标准账单模板", data, info, null));
                                return;
                            }
                            BackupData data = BackupManager.importFromExcel(this, uri);
                            int recordCount = 0;
                            int assetCount = 0;

                            List<AssetAccount> currentAssets = new ArrayList<>(allAssets);
                            if (data.assets != null && !data.assets.isEmpty()) {
                                for (AssetAccount a : data.assets) {
                                    if (!isDuplicateAsset(a, currentAssets)) {
                                        a.id = 0;
                                        financeViewModel.addAsset(a);
                                        currentAssets.add(a);
                                        assetCount++;
                                    }
                                }
                            }

                            if (data.expenseCategories != null && !data.expenseCategories.isEmpty()) {
                                CategoryManager.saveExpenseCategories(this, data.expenseCategories);
                            }
                            if (data.incomeCategories != null && !data.incomeCategories.isEmpty()) {
                                CategoryManager.saveIncomeCategories(this, data.incomeCategories);
                            }

                            com.example.budgetapp.util.TransactionImportDedup.Index dedupIndex =
                                    com.example.budgetapp.util.TransactionImportDedup.buildBatched(
                                            (lastId, limit) -> com.example.budgetapp.database.AppDatabase
                                                    .getDatabase(getApplicationContext()).transactionDao()
                                                    .getTransactionsPageAfterId(lastId, limit), 2000);
                            if (data.records != null && !data.records.isEmpty()) {
                                for (Transaction t : data.records) {
                                    if (!dedupIndex.isDuplicate(t)) {
                                        t.id = 0;
                                        financeViewModel.addTransaction(t);
                                        dedupIndex.add(t);
                                        recordCount++;
                                    }
                                }
                            }

                            final int finalRec = recordCount;
                            final int finalAsset = assetCount;
                            runOnUiThread(() -> Toast.makeText(
                                    this,
                                    String.format("Excel导入成功: %d条账单, %d个资产 (已过滤重复)", finalRec, finalAsset),
                                    Toast.LENGTH_LONG).show());
                        } catch (Throwable e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(this,
                                    "Excel导入失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()),
                                    Toast.LENGTH_LONG).show());
                        }
                    }, "import-excel").start();
                }
            }
    );

    private final ActivityResultLauncher<String[]> importExternalJsonLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                new Thread(() -> {
                    try {
                        BackupData data = BackupManager.importFromQianji(this, uri, allAssets);
                        if (data == null || data.records == null || data.records.isEmpty()) {
                            runOnUiThread(() -> Toast.makeText(this, "未解析到有效数据，请检查文件格式（支持钱迹 JSON 或 CSV）", Toast.LENGTH_LONG).show());
                            return;
                        }
                        ImportBatchManager.SourceInfo info = buildImportSourceInfo(uri, "钱迹", data, "钱迹账单");
                        runOnUiThread(() -> showImportPreview("钱迹", data, info, null));
                    } catch (Throwable e) {
                        e.printStackTrace();
                        runOnUiThread(() -> Toast.makeText(this,
                                "钱迹导入失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()),
                                Toast.LENGTH_LONG).show());
                    }
                }, "import-qianji").start();
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        financeViewModel.getAllAssets().observe(this, list -> allAssets = list);

        com.example.budgetapp.miuix.MiuixSettingsEntry.attach(this, new com.example.budgetapp.miuix.MiuixSettingsCallbacks() {
            @Override
            public void onBackupAction(String actionKey) {
                handleMiuixBackupAction(actionKey);
            }
        });
    }

    private final ActivityResultLauncher<String[]> importYimuLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("一木记账", () -> {
                    BackupData data = BackupManager.importFromYimu(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(appContext, uri, "一木记账", data, "一木记账账单");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("一木记账", parsed.data, parsed.info, null);
                });
            }
    );

    // 1. 注册小青账导入 Launcher
    private final ActivityResultLauncher<String[]> importXiaoqingLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("小青账", () -> {
                    BackupData data = BackupManager.importFromXiaoqing(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(appContext, uri, "小青账", data, "小青账账单");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("小青账", parsed.data, parsed.info, null);
                });
            }
    );

    // 1. 定义小米钱包导入 Launcher
    private final ActivityResultLauncher<String[]> importXiaomiLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null || financeViewModel == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask("小米钱包", () -> {
                    BackupData data = BackupManager.importFromXiaomi(appContext, uri, assetSnapshot);
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(
                            appContext, uri, "小米钱包", data, "小米钱包导出账单");
                    return new ParsedImport(data, info);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview("小米钱包", parsed.data, parsed.info, () ->
                            processImportedData(parsed.data, "小米钱包", parsed.info));
                });
            }
    );

    /**
     * 统一处理导入后的数据保存逻辑（资产、分类、账单），避免代码重复
     */
    private void processImportedData(BackupData data, String sourceName, ImportBatchManager.SourceInfo sourceInfo) {
        new Thread(() -> {
            BackupManager.ImportResult result = BackupManager.importBackupDataToDb(this, data, true, sourceInfo);
            runOnUiThread(() -> {
                if (result.recordCount > 0) {
                    String msg = "成功从" + sourceName + "导入 " + result.recordCount + " 条新账单";
                    if (result.assetCount > 0) {
                        msg += "\n自动创建了 " + result.assetCount + " 个新资产账户";
                    }
                    if (result.batchId > 0) {
                        msg += "\n可在「数据备份与恢复 → 导入批次管理」撤销本次未修改的账单";
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "所有账单均已存在，或未找到有效数据", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    /** 后台导入解析任务：允许抛出受检异常，由 {@link #runImportTask} 统一转成带异常类型提示的 Toast。 */
    private interface ImportTask {
        Object run() throws Exception;
    }

    private interface ImportUiCallback {
        void onSuccess(Object result);
    }

    /** 解析结果对：账单数据 + 导入批次来源信息（来源信息内含文件 SHA-256，必须在后台线程计算）。 */
    private static final class ParsedImport {
        final BackupData data;
        final ImportBatchManager.SourceInfo info;
        final String summary;

        ParsedImport(BackupData data, ImportBatchManager.SourceInfo info) {
            this(data, info, null);
        }

        ParsedImport(BackupData data, ImportBatchManager.SourceInfo info, String summary) {
            this.data = data;
            this.info = info;
            this.summary = summary;
        }
    }

    /**
     * 导入解析统一后台入口：文件读取 / Excel 解析 / JSON 解析 / 文件哈希绝不允许在主线程执行
     * （见 docs/agents/domain-and-data.md「账单导入解析必须在后台线程执行」）。
     * 解析成功后回到主线程执行 UI 回调；失败统一提示异常类型与信息。
     */
    private void runImportTask(String sourceName, ImportTask task, ImportUiCallback onSuccess) {
        final String label = sourceName == null ? "" : sourceName.trim();
        if (importInProgress) {
            Toast.makeText(this, "正在解析上一份文件，请稍候", Toast.LENGTH_SHORT).show();
            return;
        }
        importInProgress = true;
        new Thread(() -> {
            try {
                final Object result = task.run();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    onSuccess.onSuccess(result);
                });
            } catch (OutOfMemoryError oom) {
                android.util.Log.e("SettingsActivity", label + " 导入内存不足", oom);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, label + "导入失败：文件过大，内存不足", Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                android.util.Log.e("SettingsActivity", label + " 导入失败", e);
                final String detail = e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, label + "导入失败：" + detail, Toast.LENGTH_LONG).show();
                });
            } finally {
                importInProgress = false;
            }
        }, "import-" + label).start();
    }

    /** 构建导入来源元数据；文件哈希读取失败时留空，不阻断导入。 */
    private ImportBatchManager.SourceInfo buildImportSourceInfo(
            Uri uri, String sourceName, BackupData data, String summary) {
        return buildImportSourceInfo(this, uri, sourceName, data, summary);
    }

    private ImportBatchManager.SourceInfo buildImportSourceInfo(
            android.content.Context context, Uri uri, String sourceName, BackupData data, String summary) {
        int total = data != null && data.records != null ? data.records.size() : 0;
        return new ImportBatchManager.SourceInfo(
                sourceName,
                ImportBatchManager.displayName(context, uri),
                ImportBatchManager.sha256OfUri(context, uri),
                total,
                summary == null ? "" : summary
        );
    }

    /**
     * 账单文件解析完成后的统一出口：先弹出「导入预览」底部弹窗，
     * 用户点击「确认导入」后再批量交给 AI 分类与置信度门控，完成后弹出「导入完成」弹窗。
     */
    private void showImportPreview(
            String sourceName, BackupData data, ImportBatchManager.SourceInfo sourceInfo, Runnable onConfirm) {
        showImportPreview(sourceName, data, sourceInfo, onConfirm, "");
    }

    private void showImportPreview(
            String sourceName, BackupData data, ImportBatchManager.SourceInfo sourceInfo,
            Runnable onConfirm, String accountHolderName) {
        if (isFinishing() || isDestroyed()) return;
        java.util.List<Transaction> records = data != null && data.records != null
                ? data.records : java.util.Collections.emptyList();
        if (records.isEmpty()) {
            Toast.makeText(this, sourceName + " 未解析到可导入的账单", Toast.LENGTH_LONG).show();
            return;
        }
        java.util.List<String> expenseCats = com.example.budgetapp.util.CategoryManager.getExpenseCategories(this);
        java.util.List<String> incomeCats = com.example.budgetapp.util.CategoryManager.getIncomeCategories(this);
        com.example.budgetapp.miuix.MiuixImportDialogs.AiProofreadRunner aiRunner =
                new com.example.budgetapp.miuix.MiuixImportDialogs.AiProofreadRunner() {
                    @Override
                    public void run(java.util.List<? extends Transaction> list,
                                    kotlin.jvm.functions.Function2<? super java.util.Map<String, ? extends com.example.budgetapp.ai.TransactionDraft>, ? super String, kotlin.Unit> onDone) {
                        runWithProgress(list, (p, t) -> kotlin.Unit.INSTANCE, onDone);
                    }

                    @Override
                    public void runWithProgress(
                            java.util.List<? extends Transaction> list,
                            kotlin.jvm.functions.Function2<? super Integer, ? super Integer, kotlin.Unit> onProgress,
                            kotlin.jvm.functions.Function2<? super java.util.Map<String, ? extends com.example.budgetapp.ai.TransactionDraft>, ? super String, kotlin.Unit> onDone) {
                        new Thread(() -> {
                            try {
                                java.util.List<com.example.budgetapp.automation.AutoAccountingClassifier.BatchRequest> reqs =
                                        new java.util.ArrayList<>();
                                for (int i = 0; i < list.size(); i++) {
                                    Transaction t = list.get(i);
                                    if (t == null || t.amount <= 0d || t.date <= 0L || t.type < 0 || t.type > 2) continue;
                                    String note = t.note == null ? "" : t.note.trim();
                                    String remark = t.remark == null ? "" : t.remark.trim();
                                    String cat = t.category == null ? "" : t.category.trim();
                                    reqs.add(com.example.budgetapp.automation.AutoAccountingClassifier.batchRequest(
                                            String.valueOf(i), note, remark, t.amount, t.date, t.type, cat));
                                }
                                java.util.Map<String, com.example.budgetapp.ai.TransactionDraft> result =
                                        com.example.budgetapp.automation.AutoAccountingClassifier.classifyBatch(
                                                getApplicationContext(),
                                                reqs,
                                                (processed, total) -> runOnUiThread(() -> onProgress.invoke(processed, total)));
                                runOnUiThread(() -> onDone.invoke(result, null));
                            } catch (Throwable t) {
                                String err = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                                runOnUiThread(() -> onDone.invoke(null, "AI 校对失败：" + err));
                            }
                        }, "import-ai-proofread").start();
                    }
                };
        com.example.budgetapp.miuix.MiuixImportDialogs.showImportPreview(
                this,
                sourceName,
                records,
                expenseCats,
                incomeCats,
                aiRunner,
                (Boolean skipDuplicates) -> {
                    boolean dedupe = skipDuplicates == null || skipDuplicates;
                    resolveImportLedgersAndRun(sourceName, data, sourceInfo, dedupe, accountHolderName);
                },
                () -> com.example.budgetapp.util.ImportProgressNotifier.cancel(getApplicationContext())
        );
    }

    /**
     * 在确认导入后、写入批次事务前解析多账本归属：
     * - 文件包含原账本名：支持按原账本自动匹配/新建，或合并到单个指定账本；
     * - 文件不含账本名但开启了多账本或存在多个普通账本：弹出目标账本选择（含新建）；
     * - 单账本默认直接写入默认账本，保持零打扰。
     */
    private void resolveImportLedgersAndRun(
            String sourceName, BackupData data, ImportBatchManager.SourceInfo sourceInfo,
            boolean dedupe, String accountHolderName) {
        final java.util.List<Transaction> records = data != null && data.records != null
                ? data.records : java.util.Collections.emptyList();
        final java.util.LinkedHashMap<String, Integer> detectedLedgerCounts = new java.util.LinkedHashMap<>();
        if (data != null && data.recordLedgerNames != null && data.recordLedgerNames.size() == records.size()) {
            for (String rawName : data.recordLedgerNames) {
                String name = rawName != null ? rawName.trim() : "";
                if (!name.isEmpty()) {
                    Integer prev = detectedLedgerCounts.get(name);
                    detectedLedgerCounts.put(name, prev == null ? 1 : prev + 1);
                }
            }
        }

        new Thread(() -> {
            com.example.budgetapp.database.AppDatabase db =
                    com.example.budgetapp.database.AppDatabase.getDatabase(getApplicationContext());
            List<com.example.budgetapp.database.LedgerEntity> allLedgers = db.ledgerDao().getAllLedgersSync();
            List<com.example.budgetapp.database.LedgerEntity> normalLedgers = new ArrayList<>();
            long defaultLedgerId = com.example.budgetapp.database.LedgerEntity.DEFAULT_LEDGER_ID;
            if (allLedgers != null) {
                for (com.example.budgetapp.database.LedgerEntity l : allLedgers) {
                    if (com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL.equals(l.type) && !l.isArchived) {
                        normalLedgers.add(l);
                        if (l.isDefault) {
                            defaultLedgerId = l.id;
                        }
                    }
                }
            }
            final long finalDefaultLedgerId = defaultLedgerId;
            boolean multiLedgerEnabled = com.example.budgetapp.util.LedgerManager.isMultiLedgerEnabled(getApplicationContext());

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!detectedLedgerCounts.isEmpty()) {
                    StringBuilder summary = new StringBuilder();
                    summary.append("识别到以下原账本（共 ").append(detectedLedgerCounts.size()).append(" 个）：");
                    int shown = 0;
                    for (java.util.Map.Entry<String, Integer> entry : detectedLedgerCounts.entrySet()) {
                        if (shown > 0) summary.append("、");
                        summary.append(entry.getKey()).append("(").append(entry.getValue()).append(")");
                        shown++;
                        if (shown >= 5) break;
                    }
                    if (detectedLedgerCounts.size() > 5) summary.append("…");
                    String[] actions = new String[]{
                            "按原账本导入（自动匹配/新建）",
                            "合并到指定账本"
                    };
                    com.example.budgetapp.miuix.MiuixDialogHelper.showActionMenuDialog(
                            this,
                            "多账本导入 · " + sourceName + "\n" + summary,
                            actions,
                            idx -> {
                                if (idx == 0) {
                                    applyLedgersAndStartImport(sourceName, data, sourceInfo, dedupe, accountHolderName,
                                            true, finalDefaultLedgerId, null);
                                } else if (idx == 1) {
                                    showTargetLedgerPickerForImport(sourceName, data, sourceInfo, dedupe, accountHolderName,
                                            normalLedgers, finalDefaultLedgerId);
                                }
                            }
                    );
                } else if (multiLedgerEnabled || normalLedgers.size() > 1) {
                    showTargetLedgerPickerForImport(sourceName, data, sourceInfo, dedupe, accountHolderName,
                            normalLedgers, finalDefaultLedgerId);
                } else {
                    applyLedgersAndStartImport(sourceName, data, sourceInfo, dedupe, accountHolderName,
                            false, finalDefaultLedgerId, null);
                }
            });
        }, "resolve-import-ledgers").start();
    }

    private void showTargetLedgerPickerForImport(
            String sourceName, BackupData data, ImportBatchManager.SourceInfo sourceInfo,
            boolean dedupe, String accountHolderName,
            List<com.example.budgetapp.database.LedgerEntity> normalLedgers, long defaultLedgerId) {
        List<String> labels = new ArrayList<>();
        for (com.example.budgetapp.database.LedgerEntity l : normalLedgers) {
            labels.add(l.isDefault ? (l.name + "（默认）") : l.name);
        }
        labels.add("＋ 新建账本并导入");
        com.example.budgetapp.miuix.MiuixDialogHelper.showActionMenuDialog(
                this,
                "选择导入目标账本 · " + sourceName,
                labels.toArray(new String[0]),
                which -> {
                    if (which >= 0 && which < normalLedgers.size()) {
                        long targetId = normalLedgers.get(which).id;
                        applyLedgersAndStartImport(sourceName, data, sourceInfo, dedupe, accountHolderName,
                                false, targetId, null);
                    } else if (which == normalLedgers.size()) {
                        com.example.budgetapp.miuix.MiuixDialogHelper.showTextInputDialog(
                                this,
                                "新建账本并导入",
                                "输入新账本名称（例如：" + sourceName + "）",
                                "确定导入",
                                "取消",
                                input -> {
                                    String newName = input != null ? input.trim() : "";
                                    if (newName.isEmpty()) {
                                        Toast.makeText(this, "账本名称不能为空", Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                    applyLedgersAndStartImport(sourceName, data, sourceInfo, dedupe, accountHolderName,
                                            false, defaultLedgerId, newName);
                                }
                        );
                    }
                }
        );
    }

    private void applyLedgersAndStartImport(
            String sourceName, BackupData data, ImportBatchManager.SourceInfo sourceInfo,
            boolean dedupe, String accountHolderName,
            boolean splitBySourceLedger, long fallbackLedgerId, String createNewSingleLedgerName) {
        new Thread(() -> {
            com.example.budgetapp.database.AppDatabase db =
                    com.example.budgetapp.database.AppDatabase.getDatabase(getApplicationContext());
            com.example.budgetapp.database.LedgerDao ledgerDao = db.ledgerDao();
            List<com.example.budgetapp.database.LedgerEntity> existingLedgers = ledgerDao.getAllLedgersSync();
            if (existingLedgers == null) existingLedgers = new ArrayList<>();

            long singleTargetLedgerId = fallbackLedgerId;
            java.util.Map<String, Long> nameToLedgerId = new java.util.HashMap<>();
            int createdLedgerCount = 0;

            if (!splitBySourceLedger && createNewSingleLedgerName != null && !createNewSingleLedgerName.trim().isEmpty()) {
                String trimmed = createNewSingleLedgerName.trim();
                com.example.budgetapp.database.LedgerEntity matched = findMatchingNormalLedger(existingLedgers, trimmed);
                if (matched != null) {
                    singleTargetLedgerId = matched.id;
                } else {
                    com.example.budgetapp.database.LedgerEntity created = new com.example.budgetapp.database.LedgerEntity(
                            trimmed, "从" + sourceName + "导入",
                            com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                    created.sortOrder = existingLedgers.size();
                    long newId = ledgerDao.insert(created);
                    created.id = newId;
                    existingLedgers.add(created);
                    singleTargetLedgerId = newId;
                    createdLedgerCount++;
                }
            }

            if (data != null && data.records != null) {
                boolean hasPerRowLedger = splitBySourceLedger
                        && data.recordLedgerNames != null
                        && data.recordLedgerNames.size() == data.records.size();
                for (int i = 0; i < data.records.size(); i++) {
                    Transaction t = data.records.get(i);
                    if (t == null) continue;
                    if (hasPerRowLedger) {
                        String rawName = data.recordLedgerNames.get(i);
                        String trimmed = rawName != null ? rawName.trim() : "";
                        if (trimmed.isEmpty()) {
                            t.ledgerId = fallbackLedgerId;
                        } else {
                            String key = trimmed.toLowerCase(Locale.ROOT);
                            Long cached = nameToLedgerId.get(key);
                            if (cached != null) {
                                t.ledgerId = cached;
                            } else {
                                com.example.budgetapp.database.LedgerEntity matched = findMatchingNormalLedger(existingLedgers, trimmed);
                                long targetId;
                                if (matched != null) {
                                    targetId = matched.id;
                                } else {
                                    com.example.budgetapp.database.LedgerEntity created = new com.example.budgetapp.database.LedgerEntity(
                                            trimmed, "从" + sourceName + "导入",
                                            com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL, true);
                                    created.sortOrder = existingLedgers.size();
                                    long newId = ledgerDao.insert(created);
                                    created.id = newId;
                                    existingLedgers.add(created);
                                    targetId = newId;
                                    createdLedgerCount++;
                                }
                                nameToLedgerId.put(key, targetId);
                                t.ledgerId = targetId;
                            }
                        }
                    } else {
                        t.ledgerId = singleTargetLedgerId;
                    }
                }
            }

            final int finalCreated = createdLedgerCount;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalCreated > 0) {
                    Toast.makeText(this, "已自动创建 " + finalCreated + " 个账本", Toast.LENGTH_SHORT).show();
                }
                startConfirmedImport(sourceName, data, sourceInfo, dedupe, accountHolderName);
            });
        }, "apply-import-ledgers").start();
    }

    private com.example.budgetapp.database.LedgerEntity findMatchingNormalLedger(
            List<com.example.budgetapp.database.LedgerEntity> ledgers, String name) {
        if (ledgers == null || name == null) return null;
        String target = name.trim();
        for (com.example.budgetapp.database.LedgerEntity l : ledgers) {
            if (l != null && !l.isArchived
                    && com.example.budgetapp.database.LedgerEntity.TYPE_NORMAL.equals(l.type)
                    && l.name != null && l.name.trim().equalsIgnoreCase(target)) {
                return l;
            }
        }
        return null;
    }

    private void startConfirmedImport(
            String sourceName, BackupData data, ImportBatchManager.SourceInfo sourceInfo,
            boolean dedupe, String accountHolderName) {
        final java.util.List<Transaction> records = data != null && data.records != null
                ? data.records : java.util.Collections.emptyList();
        Toast.makeText(this, sourceName + " 正在快速本地导入…", Toast.LENGTH_SHORT).show();
        com.example.budgetapp.util.ImportProgressNotifier.start(
                getApplicationContext(), sourceName, "正在写入 " + records.size() + " 笔账单...");
        com.example.budgetapp.automation.AutoAccountingBatchProcessor.processAsync(
                getApplicationContext(), data, sourceName, sourceInfo, false, dedupe, accountHolderName,
                outcome -> runOnUiThread(() -> {
                    if (outcome == null) {
                        com.example.budgetapp.util.ImportProgressNotifier.fail(
                                getApplicationContext(), sourceName, "导入失败：无返回结果");
                        return;
                    }
                    com.example.budgetapp.util.ImportProgressNotifier.finish(
                            getApplicationContext(), sourceName,
                            "已导入 " + outcome.posted + " 笔，重复 " + outcome.duplicate + " 笔");
                    if (isFinishing() || isDestroyed()) return;
                    int assetCount = outcome.importResult != null ? outcome.importResult.assetCount : 0;
                    long batchId = outcome.importResult != null ? outcome.importResult.batchId : -1L;
                    String message = outcome.message == null || outcome.message.isEmpty()
                            ? sourceName + " 导入完成" : outcome.message;
                    boolean canOfferAi = outcome.posted > 0 && batchId > 0L
                            && com.example.budgetapp.automation.AutoAccountingClassifier.isTextAiReady(this);
                    if (canOfferAi) {
                        com.example.budgetapp.miuix.MiuixDialogHelper.showConfirmDialog(
                                this,
                                "使用 AI 批量重分类？",
                                "已快速完成本地导入 " + outcome.posted + " 笔。\n是否在后台使用 AI 重新分类这批账单？",
                                "开始 AI 分类",
                                "暂不需要",
                                false,
                                () -> {
                                    Toast.makeText(this, "正在后台使用 AI 重新分类…", Toast.LENGTH_SHORT).show();
                                    com.example.budgetapp.automation.AutoAccountingBatchProcessor.reclassifyBatchAsync(
                                            getApplicationContext(), batchId, sourceName, reclassOut -> runOnUiThread(() -> {
                                                if (isFinishing() || isDestroyed() || reclassOut == null) return;
                                                Toast.makeText(this, reclassOut.message, Toast.LENGTH_LONG).show();
                                            }));
                                }
                        );
                        return;
                    }
                    com.example.budgetapp.miuix.MiuixImportDialogs.showImportComplete(
                            this,
                            sourceName,
                            outcome.posted,
                            assetCount,
                            outcome.duplicate,
                            outcome.skipped,
                            batchId,
                            message,
                            () -> startActivity(new Intent(
                                    this, com.example.budgetapp.miuix.MiuixImportBatchActivity.class)),
                            () -> {
                                Intent intent = new Intent(this, com.example.budgetapp.MainActivity.class);
                                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(intent);
                                finish();
                            },
                            () -> {
                                Intent intent = new Intent(this, com.example.budgetapp.MainActivity.class);
                                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(intent);
                                finish();
                            }
                    );
                }));
    }

    // =========================================================
    // 更多记账软件：预设名称共用通用表头匹配导入器
    // =========================================================
    private final ActivityResultLauncher<String[]> importUniversalLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                final String source = pendingUniversalImportSource == null
                        ? "其他记账软件" : pendingUniversalImportSource;
                pendingUniversalImportSource = null;
                if (financeViewModel == null) return;
                final android.content.Context appContext = getApplicationContext();
                final List<AssetAccount> assetSnapshot = snapshotAssets();
                runImportTask(source, () -> {
                    BackupData data = UniversalBookkeepingImporter.importFromUri(
                            appContext, uri, source, assetSnapshot);
                    String summary = UniversalBookkeepingImporter.INSTANCE.getLastSummary();
                    ImportBatchManager.SourceInfo info = buildImportSourceInfo(appContext, uri, source, data, summary);
                    return new ParsedImport(data, info, summary);
                }, result -> {
                    ParsedImport parsed = (ParsedImport) result;
                    showImportPreview(source, parsed.data, parsed.info, () ->
                            processUniversalImportedData(parsed.data, source, parsed.info, parsed.summary));
                });
            }
    );

    private void processUniversalImportedData(
            BackupData data, String sourceName, ImportBatchManager.SourceInfo sourceInfo, String summary) {
        new Thread(() -> {
            BackupManager.ImportResult result = BackupManager.importBackupDataToDb(this, data, true, sourceInfo);
            runOnUiThread(() -> {
                if (result.recordCount > 0) {
                    String msg = "从" + sourceName + "成功导入 " + result.recordCount + " 条新账单";
                    if (result.assetCount > 0) msg += "\n自动创建了 " + result.assetCount + " 个新资产账户";
                    if (summary != null && !summary.isEmpty()) msg += "\n" + summary;
                    if (result.batchId > 0) msg += "\n可在「数据备份与恢复 → 导入批次管理」撤销本次未修改的账单";
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "识别到账单但与现有记录重复，未新增账单（" + summary + "）", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void launchUniversalImport(String sourceName) {
        pendingUniversalImportSource = sourceName;
        importUniversalLauncher.launch(new String[]{
                "text/csv", "text/tab-separated-values", "text/plain",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/json", "application/zip", "application/x-zip-compressed", "*/*"
        });
    }

    private final ActivityResultLauncher<String[]> importWeChatLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) startStatementImport(uri, true, null);
            }
    );

    private final ActivityResultLauncher<String[]> importAlipayLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) startStatementImport(uri, false, null);
            }
    );

    /**
     * 微信 / 支付宝账单导入。
     *
     * <p>官方「账单流水文件 / 流水证明」是加密 ZIP（里面才是 CSV），首次不带密码解析，
     * 命中加密就弹密码框，密码错误则提示重输。</p>
     */
    private void startStatementImport(final android.net.Uri uri, final boolean wechat, final String password) {
        final String sourceName = wechat ? "微信账单" : "支付宝账单";
        // 500 行级别的 POI 解析 + 分类需要数秒，必须在后台线程执行，否则主线程会卡住甚至 ANR。
        android.util.Log.i("StmtImport", sourceName + " 开始解析 uri=" + uri
                + " password=" + (password == null || password.isEmpty() ? "无" : "有"));
        Toast.makeText(this, sourceName + "解析中，请稍候…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final long startAt = System.currentTimeMillis();
            try {
                final BackupData data = wechat
                        ? BackupManager.importFromWeChat(getApplicationContext(), uri, allAssets, password)
                        : BackupManager.importFromAlipay(getApplicationContext(), uri, allAssets, password);
                final int recordCount = data == null || data.records == null ? 0 : data.records.size();
                final int assetCount = data == null || data.assets == null ? 0 : data.assets.size();
                android.util.Log.i("StmtImport", sourceName + " 解析完成: 候选 " + recordCount
                        + " 条, 新资产 " + assetCount + " 个, 耗时 " + (System.currentTimeMillis() - startAt)
                        + "ms, summary=" + (data == null ? "null" : data.importSummary));
                if (data == null) {
                    runOnUiThread(() -> Toast.makeText(this, sourceName + "解析结果为空", Toast.LENGTH_LONG).show());
                    return;
                }
                final ImportBatchManager.SourceInfo info = buildImportSourceInfo(
                        uri, sourceName, data,
                        data.importSummary == null || data.importSummary.isEmpty()
                                ? (wechat ? "微信支付账单" : "支付宝账单") : data.importSummary);
                runOnUiThread(() -> showImportPreview(sourceName, data, info, () ->
                        processImportedData(data, sourceName, info)));
            } catch (com.example.budgetapp.util.statement.StatementArchive.WrongPasswordException e) {
                android.util.Log.w("StmtImport", sourceName + " 解压密码错误");
                runOnUiThread(() -> askStatementPassword(uri, wechat, true));
            } catch (com.example.budgetapp.util.statement.StatementArchive.PasswordRequiredException e) {
                android.util.Log.w("StmtImport", sourceName + " 需要解压密码");
                runOnUiThread(() -> askStatementPassword(uri, wechat, false));
            } catch (Throwable e) {
                android.util.Log.e("StmtImport", sourceName + " 导入失败: " + e, e);
                final String detail = e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, sourceName + "导入失败：" + detail, Toast.LENGTH_LONG).show();
                });
            }
        }, "stmt-import").start();
    }

    private void askStatementPassword(android.net.Uri uri, boolean wechat, boolean wrong) {
        com.example.budgetapp.miuix.MiuixDialogHelper.showTextInputDialog(
                this,
                wechat ? "微信账单已加密" : "支付宝账单已加密",
                wrong
                        ? "密码不正确，请重新输入解压密码"
                        : "请输入账单压缩包的解压密码（微信见支付消息下发的密码，支付宝见申请时填写的邮箱）",
                "解密并导入",
                "取消",
                pwd -> {
                    String p = pwd == null ? "" : pwd.trim();
                    if (p.isEmpty()) return;
                    startStatementImport(uri, wechat, p);
                }
        );
    }

    private void handleMiuixBackupAction(String key) {
        final String[] excelTypes = {
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel", "text/csv", "text/plain", "*/*"};
        final String[] csvTypes = {
                "text/csv", "text/plain", "application/vnd.ms-excel",
                "application/zip", "application/x-zip-compressed", "*/*"};
        final String[] jsonTypes = {"application/json", "text/plain", "*/*"};
        switch (key) {
            case "export_zip": {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                exportLauncher.launch("布卡记账 " + sdf.format(new Date()).replace(":", "-") + ".zip");
                break;
            }
            case "import_zip":
                importLauncher.launch(new String[]{"application/zip"});
                break;
            case "export_excel": {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
                exportExcelLauncher.launch("布卡记账_账单_" + sdf.format(new Date()) + ".csv");
                break;
            }
            case "import_excel":
                importExcelLauncher.launch(excelTypes);
                break;
            case "download_import_template": {
                com.example.budgetapp.util.PickerGuard.begin();
                exportImportTemplateLauncher.launch("布卡记账_通用导入模板.xlsx");
                break;
            }
            case "export_template": {
                com.example.budgetapp.util.PickerGuard.begin();
                exportTemplateLauncher.launch("布卡记账_账单导入模板.csv");
                break;
            }
            case "export_category": {
                SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
                exportCategoryJsonLauncher.launch("布卡记账_分类预设_" + sdf.format(new Date()) + ".json");
                break;
            }
            case "import_category":
                importCategoryJsonLauncher.launch(jsonTypes);
                break;
            case "import_external":
                importExternalJsonLauncher.launch(new String[]{
                        "application/json", "text/csv", "text/plain",
                        "application/vnd.ms-excel", "*/*"});
                break;
            case "import_beecount":
                importBeeCountLauncher.launch(excelTypes);
                break;
            case "import_yimu":
                importYimuLauncher.launch(excelTypes);
                break;
            case "import_kapi":
                importKapiLauncher.launch(new String[]{
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-excel", "*/*"});
                break;
            case "import_xiaoqing":
                importXiaoqingLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
                break;
            case "import_generic_csv":
                importGenericCsvLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
                break;
            case "import_bank_pdf":
                com.example.budgetapp.miuix.MiuixDialogHelper.showConfirmDialog(
                        this,
                        "银行流水 PDF 隐私说明",
                        "银行流水 PDF 可能包含姓名、卡号、交易明细等敏感信息。文件的解密与解析均在手机本地完成，原文件与密码不会上传或留存。",
                        "继续选择文件",
                        "取消",
                        false,
                        () -> {
                            com.example.budgetapp.util.PickerGuard.begin();
                            importBankPdfLauncher.launch(new String[]{"application/pdf", "*/*"});
                        }
                );
                break;
            case "import_feiya":
                importFeiyaLauncher.launch(new String[]{"text/csv", "text/plain", "*/*"});
                break;
            case "import_xiaoxing":
                importXiaoXingLauncher.launch(new String[]{
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-excel",
                        "text/csv",
                        "text/plain",
                        "*/*"});
                break;
            case "import_verifin":
                importVerifinLauncher.launch(new String[]{
                        "application/zip", "application/x-zip-compressed",
                        "application/json", "text/plain", "*/*"});
                break;
            case "import_xiaomi":
                importXiaomiLauncher.launch(new String[]{
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "*/*"});
                break;
            case "import_wechat":
                importWeChatLauncher.launch(csvTypes);
                break;
            case "import_alipay":
                importAlipayLauncher.launch(excelTypes);
                break;
            case "import_suishouji":
                launchUniversalImport("随手记");
                break;
            case "import_shayu":
                launchUniversalImport("鲨鱼记账");
                break;
            case "import_songshu":
                launchUniversalImport("松鼠记账");
                break;
            case "import_miaomiao":
                launchUniversalImport("喵喵记账");
                break;
            case "import_youyu":
                launchUniversalImport("有鱼记账");
                break;
            case "import_wacai":
                launchUniversalImport("挖财记账");
                break;
            case "import_wangyiyouqian":
                launchUniversalImport("网易有钱");
                break;
            case "import_toshl":
                launchUniversalImport("Toshl Finance");
                break;
            case "import_generic":
                launchUniversalImport("通用智能导入");
                break;
            case "import_batches":
                com.example.budgetapp.miuix.MiuixImportBatchActivity.start(this);
                break;
            default:
                break;
        }
    }

    // --- 新增：导出分类预设为 JSON ---
    private final ActivityResultLauncher<String> exportCategoryJsonLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"),
            uri -> {
                if (uri != null) {
                    try {
                        org.json.JSONObject root = new org.json.JSONObject();
                        root.put("version", 1);

                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                        root.put("backup_date", sdf.format(new Date()));

                        // 获取当前的一级分类（请确保 CategoryManager 中有对应的 get 方法）
                        // 注意：如果你的获取方法名不同，请在此处修改
                        List<String> expenses = CategoryManager.getExpenseCategories(this);
                        List<String> incomes = CategoryManager.getIncomeCategories(this);

                        if (expenses == null) expenses = new ArrayList<>();
                        if (incomes == null) incomes = new ArrayList<>();

                        root.put("expenseCategories", new org.json.JSONArray(expenses));
                        root.put("incomeCategories", new org.json.JSONArray(incomes));

                        // 遍历一级分类，获取对应的二级分类并组装
                        org.json.JSONObject subCatsObj = new org.json.JSONObject();
                        for (String exp : expenses) {
                            List<String> subs = CategoryManager.getSubCategories(this, exp);
                            if (subs != null && !subs.isEmpty()) {
                                subCatsObj.put(exp, new org.json.JSONArray(subs));
                            }
                        }
                        for (String inc : incomes) {
                            List<String> subs = CategoryManager.getSubCategories(this, inc);
                            if (subs != null && !subs.isEmpty()) {
                                subCatsObj.put(inc, new org.json.JSONArray(subs));
                            }
                        }
                        root.put("subCategoryMap", subCatsObj);

                        // 将 JSON 字符串写入文件
                        try (java.io.OutputStream os = getContentResolver().openOutputStream(uri)) {
                            if (os != null) {
                                // 使用 4 个空格缩进格式化 JSON 以提高可读性
                                os.write(root.toString(4).getBytes(StandardCharsets.UTF_8));
                                os.flush();
                                Toast.makeText(this, "分类预设导出成功", Toast.LENGTH_SHORT).show();
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                        Toast.makeText(this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
            }
    );

    // --- 新增：从 JSON 导入分类预设 ---
    private final ActivityResultLauncher<String[]> importCategoryJsonLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri == null) return;
                runImportTask("分类预设", () -> {
                    android.content.Context appContext = getApplicationContext();
                    // 读取文件内容（跟随调用方关闭流）
                    StringBuilder sb = new StringBuilder();
                    try (java.io.InputStream is = appContext.getContentResolver().openInputStream(uri)) {
                        if (is == null) throw new java.io.IOException("无法打开所选文件");
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(is, StandardCharsets.UTF_8))) {
                            char[] buf = new char[8192];
                            int n;
                            while ((n = reader.read(buf)) > 0) {
                                if (sb.length() + n > 16 * 1024 * 1024) {
                                    throw new java.io.IOException("分类预设文件过大");
                                }
                                sb.append(buf, 0, n);
                            }
                        }
                    }

                    // 解析 JSON（先完整解析到内存临时结构，校验通过后再统一写入，避免中途异常留下半套分类）
                    org.json.JSONObject root = new org.json.JSONObject(sb.toString());

                    List<String> expenses = null;
                    if (root.has("expenseCategories")) {
                        org.json.JSONArray expArray = root.getJSONArray("expenseCategories");
                        expenses = new ArrayList<>(expArray.length());
                        for (int i = 0; i < expArray.length(); i++) {
                            expenses.add(expArray.getString(i));
                        }
                    }

                    List<String> incomes = null;
                    if (root.has("incomeCategories")) {
                        org.json.JSONArray incArray = root.getJSONArray("incomeCategories");
                        incomes = new ArrayList<>(incArray.length());
                        for (int i = 0; i < incArray.length(); i++) {
                            incomes.add(incArray.getString(i));
                        }
                    }

                    java.util.Map<String, List<String>> subCategoryMap = new java.util.LinkedHashMap<>();
                    if (root.has("subCategoryMap")) {
                        org.json.JSONObject subCatsObj = root.getJSONObject("subCategoryMap");
                        java.util.Iterator<String> keys = subCatsObj.keys();
                        while (keys.hasNext()) {
                            String parentCategory = keys.next();
                            org.json.JSONArray subArray = subCatsObj.getJSONArray(parentCategory);
                            List<String> subCategories = new ArrayList<>(subArray.length());
                            for (int i = 0; i < subArray.length(); i++) {
                                subCategories.add(subArray.getString(i));
                            }
                            subCategoryMap.put(parentCategory, subCategories);
                        }
                    }

                    if (expenses != null) {
                        CategoryManager.saveExpenseCategories(appContext, expenses);
                    }
                    if (incomes != null) {
                        CategoryManager.saveIncomeCategories(appContext, incomes);
                    }
                    for (java.util.Map.Entry<String, List<String>> entry : subCategoryMap.entrySet()) {
                        CategoryManager.saveSubCategories(appContext, entry.getKey(), entry.getValue());
                    }
                    return Boolean.TRUE;
                }, result -> Toast.makeText(this, "分类预设导入成功", Toast.LENGTH_SHORT).show());
            }
    );

}
