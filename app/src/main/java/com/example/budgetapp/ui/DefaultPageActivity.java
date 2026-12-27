package com.example.budgetapp.ui;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

public class DefaultPageActivity extends AppCompatActivity {

    public static final String PREF_NAME = "app_prefs";
    public static final String KEY_DEFAULT_PAGE = "default_page";
    public static final String KEY_DETAILS_QUICK_BUTTON = "details_quick_button";
    public static final String KEY_BILL_CARD = "bill_card";
    public static final int PAGE_RECORD = 0;
    public static final int PAGE_DETAILS = 1;
    public static final int PAGE_BUDGET = 2;
    public static final int PAGE_ASSETS = 3;
    public static final int PAGE_STATS = 4;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        com.example.budgetapp.miuix.MiuixDefaultPageEntry.attach(this);
    }
}