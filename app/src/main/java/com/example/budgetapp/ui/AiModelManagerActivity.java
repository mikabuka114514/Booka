package com.example.budgetapp.ui;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

public class AiModelManagerActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        // 获取模型类型
        String modelType = getIntent().getStringExtra("model_type");
        if (modelType == null) modelType = "text";

        com.example.budgetapp.miuix.MiuixAiModelManagerEntry.attach(this, modelType);
    }
}