package com.example.budgetapp.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.documentfile.provider.DocumentFile;

import com.example.budgetapp.miuix.MiuixPhotoBackupController;
import com.example.budgetapp.miuix.MiuixPhotoBackupEntry;

public class PhotoBackupSettingsActivity extends AppCompatActivity {

    private SharedPreferences prefs;
    private MiuixPhotoBackupController miuixController;

    private final ActivityResultLauncher<Uri> openDocTreeLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(),
            uri -> {
                if (uri != null) {
                    // 持久化权限
                    try {
                        getContentResolver().takePersistableUriPermission(uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (SecurityException e) {
                        e.printStackTrace();
                    }

                    prefs.edit().putString("photo_backup_uri", uri.toString()).apply();
                    updatePathDisplay(uri);
                    Toast.makeText(this, "路径已设置", Toast.LENGTH_SHORT).show();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);

        String initialPath = MiuixPhotoBackupEntry.resolveDisplayPath(
                this, prefs.getString("photo_backup_uri", ""));
        miuixController = MiuixPhotoBackupEntry.attach(
                this, initialPath, () -> openDocTreeLauncher.launch(null));
    }

    private void updatePathDisplay(Uri uri) {
        DocumentFile file = DocumentFile.fromTreeUri(this, uri);
        String text = (file != null && file.getName() != null) ? file.getName() : uri.toString();
        if (miuixController != null) {
            miuixController.updatePath(text);
        }
    }
}