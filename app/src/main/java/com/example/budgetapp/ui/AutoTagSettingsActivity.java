package com.example.budgetapp.ui;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

/**
 * 自动记账分类规则（AutoTag）管理入口，界面由 Miuix Compose 实现。
 */
public class AutoTagSettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        com.example.budgetapp.miuix.MiuixAutoTagSettingsEntry.attach(this);
    }
}