package com.example.budgetapp.ui;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.budgetapp.viewmodel.FinanceViewModel;

public class BudgetHistoryActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        FinanceViewModel viewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        com.example.budgetapp.miuix.MiuixBudgetHistoryEntry.attach(this, viewModel);
    }
}