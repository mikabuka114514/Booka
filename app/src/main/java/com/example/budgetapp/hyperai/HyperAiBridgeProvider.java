package com.example.budgetapp.hyperai;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * 桥接注册 Provider：仅接受来自 com.xiaomi.aicr / com.xiaomi.aiservice 进程内
 * LSPosed Hook 的 registerBridge 调用，保存其传入的桥接 Binder 与状态文本。
 */
public class HyperAiBridgeProvider extends ContentProvider {
    private static final String TAG = "HyperAiBridgeProvider";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Nullable
    @Override
    public Bundle call(@NonNull String method, @Nullable String arg, @Nullable Bundle extras) {
        String callingPackage = null;
        try {
            callingPackage = getCallingPackage();
        } catch (Throwable ignored) {
        }
        if (!HyperAiConfig.isTrustedSystemCaller(getContext(), callingPackage)) {
            Log.w(TAG, "Rejected untrusted caller=" + callingPackage + " method=" + method);
            return null;
        }
        if (!HyperAiConfig.METHOD_REGISTER_BRIDGE.equals(method) || extras == null) {
            return null;
        }
        IBinder bridge = extras.getBinder(HyperAiConfig.KEY_BRIDGE_BINDER);
        if (bridge == null) {
            Log.w(TAG, "registerBridge without binder from " + callingPackage);
            return null;
        }
        String status = extras.getString(HyperAiConfig.KEY_STATUS, "");
        HyperAiBridgeHolder.register(bridge, status);
        HyperAiConfig.setLastStatus(getContext(), status);
        Log.i(TAG, "Bridge registered by " + callingPackage + " status=" + status);
        Bundle result = new Bundle();
        result.putBoolean("ok", true);
        return result;
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        return null;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        return 0;
    }
}
