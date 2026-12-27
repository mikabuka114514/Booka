package com.example.budgetapp.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.example.budgetapp.miuix.MiuixAiPromptEditorEntry;
import com.example.budgetapp.miuix.MiuixDialogHelper;
import com.example.budgetapp.miuix.MiuixPromptEditorBridge;
import com.example.budgetapp.miuix.MiuixPromptEditorCallbacks;
import com.example.budgetapp.util.PromptManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * AI系统提示词编辑器。界面由 Miuix Compose 实现，本类只负责导入/导出文件。
 */
public class AiPromptEditorActivity extends AppCompatActivity {

    private MiuixPromptEditorBridge miuixBridge;
    private String pendingExportPrompt;

    private ActivityResultLauncher<Intent> importLauncher;
    private ActivityResultLauncher<Intent> exportLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        initFileLaunchers();

        miuixBridge = new MiuixPromptEditorBridge();
        MiuixAiPromptEditorEntry.attach(this, miuixBridge,
                new MiuixPromptEditorCallbacks() {
                    @Override
                    public void onImportRequest() {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("text/plain");
                        importLauncher.launch(intent);
                    }

                    @Override
                    public void onExportRequest(String currentPrompt) {
                        pendingExportPrompt = currentPrompt;
                        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                                .format(new Date());
                        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("text/plain");
                        intent.putExtra(Intent.EXTRA_TITLE, "ai_prompt_" + timestamp + ".txt");
                        exportLauncher.launch(intent);
                    }
                });
    }

    private void initFileLaunchers() {
        // 导入文件选择器
        importLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            importPromptFromFile(uri);
                        }
                    }
                }
        );

        // 导出文件选择器
        exportLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            exportPromptToFile(uri);
                        }
                    }
                }
        );
    }

    private void importPromptFromFile(Uri uri) {
        new Thread(() -> {
            try {
                InputStream inputStream = getContentResolver().openInputStream(uri);
                if (inputStream == null) {
                    runOnUiThread(() -> Toast.makeText(this, "无法读取文件", Toast.LENGTH_SHORT).show());
                    return;
                }

                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(inputStream, StandardCharsets.UTF_8)
                );
                StringBuilder content = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    content.append(line).append("\n");
                }
                reader.close();
                inputStream.close();

                String importedPrompt = content.toString().trim();

                // 验证导入的提示词
                PromptManager.ValidationResult result = PromptManager.validatePrompt(importedPrompt);

                runOnUiThread(() -> {
                    if (!result.isValid) {
                        MiuixDialogHelper.showViewDialog(
                                this, "导入失败",
                                "导入的提示词不符合要求：\n\n" + result.errorMessage,
                                null, "确定", null, null);
                        return;
                    }

                    // 显示警告（如果有）
                    if (result.warningMessage != null) {
                        Toast.makeText(this, result.warningMessage, Toast.LENGTH_LONG).show();
                    }

                    // 更新编辑器内容
                    miuixBridge.getPromptState().setValue(importedPrompt);
                    Toast.makeText(this, "导入成功，请点击保存按钮使提示词生效", Toast.LENGTH_LONG).show();
                });

            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() ->
                    Toast.makeText(this, "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    /**
     * 导出提示词到文件
     */
    private void exportPromptToFile(Uri uri) {
        new Thread(() -> {
            try {
                String prompt = pendingExportPrompt != null
                        ? pendingExportPrompt
                        : miuixBridge.getPromptState().getValue();

                OutputStream outputStream = getContentResolver().openOutputStream(uri);
                if (outputStream == null) {
                    runOnUiThread(() -> Toast.makeText(this, "无法写入文件", Toast.LENGTH_SHORT).show());
                    return;
                }

                outputStream.write(prompt.getBytes(StandardCharsets.UTF_8));
                outputStream.flush();
                outputStream.close();

                runOnUiThread(() ->
                    Toast.makeText(this, "导出成功", Toast.LENGTH_SHORT).show()
                );

            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() ->
                    Toast.makeText(this, "导出失败：" + e.getMessage(), Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }
}