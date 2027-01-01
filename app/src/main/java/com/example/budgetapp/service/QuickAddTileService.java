package com.example.budgetapp.service;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.example.budgetapp.miuix.record.MiuixQuickAddActivity;

/**
 * 快捷设置磁贴「记一笔」：点击后直接拉起全屏 Miuix「记一笔」页面。
 */
public class QuickAddTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_ACTIVE);
            tile.updateTile();
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isLocked()) {
            unlockAndRun(this::launchQuickAdd);
        } else {
            launchQuickAdd();
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void launchQuickAdd() {
        Intent intent = new Intent(this, MiuixQuickAddActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
            );
            startActivityAndCollapse(pendingIntent);
        } else {
            @SuppressWarnings("deprecation")
            Intent legacyIntent = intent;
            startActivityAndCollapse(legacyIntent);
        }
    }
}