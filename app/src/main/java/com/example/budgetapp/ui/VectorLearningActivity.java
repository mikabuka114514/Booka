package com.example.budgetapp.ui;

import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.example.budgetapp.miuix.MiuixVectorLearningBridge;
import com.example.budgetapp.miuix.MiuixVectorLearningCallbacks;
import com.example.budgetapp.miuix.MiuixVectorLearningEntry;
import com.example.budgetapp.pack.FeaturePackActivity;
import com.example.budgetapp.pack.FeaturePackManager;
import com.example.budgetapp.vector.SampleFilter;
import com.example.budgetapp.vector.VectorLearningPipeline;

import java.util.Map;

/**
 * 向量模型学习页（需求文档 FR-8）。界面由 Miuix Compose 实现，本类只负责选择 CSV 与驱动学习管线。
 */
public class VectorLearningActivity extends AppCompatActivity implements VectorLearningPipeline.Listener {

    private Uri pendingCsvUri;
    private MiuixVectorLearningBridge miuixBridge;

    private final ActivityResultLauncher<String[]> csvPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                pendingCsvUri = uri;
                if (miuixBridge != null) {
                    miuixBridge.getCsvPicked().setValue(true);
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        miuixBridge = new MiuixVectorLearningBridge();
        MiuixVectorLearningEntry.attach(this, miuixBridge,
                new MiuixVectorLearningCallbacks() {
                    @Override
                    public void onStartLearning(boolean useCsv) {
                        if (!FeaturePackManager.isInstalled(
                                VectorLearningActivity.this,
                                FeaturePackManager.Pack.VECTOR)) {
                            Toast.makeText(VectorLearningActivity.this,
                                    "向量模型组件未下载，正在打开下载页面…",
                                    Toast.LENGTH_SHORT).show();
                            FeaturePackActivity.start(
                                    VectorLearningActivity.this,
                                    FeaturePackManager.Pack.VECTOR,
                                    true
                            );
                            return;
                        }
                        if (VectorLearningPipeline.isRunning()) {
                            Toast.makeText(VectorLearningActivity.this, "已有学习任务在进行中", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (useCsv && pendingCsvUri == null) {
                            csvPicker.launch(new String[]{"text/*", "application/csv", "application/vnd.ms-excel", "*/*"});
                            return;
                        }
                        miuixBridge.getResultTitle().setValue(null);
                        miuixBridge.isRunning().setValue(true);
                        miuixBridge.getProgressPercent().setIntValue(0);
                        miuixBridge.getStageLabel().setValue("准备中");
                        miuixBridge.getProgressDetail().setValue("");
                        if (useCsv) {
                            VectorLearningPipeline.startCsv(VectorLearningActivity.this, pendingCsvUri, VectorLearningActivity.this);
                        } else {
                            VectorLearningPipeline.startLocal(VectorLearningActivity.this, VectorLearningActivity.this);
                        }
                    }

                    @Override
                    public void onCancelLearning() {
                        VectorLearningPipeline.cancel();
                        Toast.makeText(VectorLearningActivity.this, "已取消，已学部分保留", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (miuixBridge != null) {
            miuixBridge.getStoreRefreshTick().setIntValue(miuixBridge.getStoreRefreshTick().getIntValue() + 1);
            miuixBridge.isRunning().setValue(VectorLearningPipeline.isRunning());
        }
    }

    // ==================== 学习回调 ====================

    @Override
    public void onStage(int stage, String label) {
        if (miuixBridge != null) {
            miuixBridge.getStageLabel().setValue(label);
        }
    }

    @Override
    public void onProgress(int done, int total) {
        int pct;
        if (total <= 0) {
            pct = 0;
        } else {
            pct = (int) (done * 100L / total);
        }
        if (miuixBridge != null) {
            miuixBridge.getProgressPercent().setIntValue(pct);
            miuixBridge.getProgressDetail().setValue(done + " / " + total);
        }
    }

    @Override
    public void onFinished(VectorLearningPipeline.LearnResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append("解析 ").append(r.parsed).append(" 条 → 可学习 ")
                .append(r.kept + r.deduped).append(" 条\n");
        for (Map.Entry<SampleFilter.Reason, Integer> e : r.skipped.entrySet()) {
            sb.append("· 跳过（").append(SampleFilter.describe(e.getKey())).append("）：")
                    .append(e.getValue()).append(" 条\n");
        }
        if (r.kept == 0 && r.deduped == 0) {
            sb.append("\n没有可学习的数据。若账单备注多为「日期 + auto/manual」这类占位内容，属于正常现象。");
        }
        String detailText = sb.toString().trim();

        if (miuixBridge != null) {
            miuixBridge.isRunning().setValue(false);
            miuixBridge.getResultTitle().setValue("学习完成");
            miuixBridge.getResultSummary().setValue(r.summary());
            miuixBridge.getResultDetail().setValue(detailText);
            miuixBridge.getStoreRefreshTick().setIntValue(miuixBridge.getStoreRefreshTick().getIntValue() + 1);
        }
    }

    @Override
    public void onError(String msg) {
        if (miuixBridge != null) {
            miuixBridge.isRunning().setValue(false);
            miuixBridge.getResultTitle().setValue("学习失败");
            miuixBridge.getResultSummary().setValue(msg == null ? "未知错误" : msg);
            miuixBridge.getResultDetail().setValue("");
        }
    }
}