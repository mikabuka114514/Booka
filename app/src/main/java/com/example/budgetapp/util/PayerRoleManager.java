package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.database.AppDatabase;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 付款人/角色管理：按账本保存有序角色列表，支持新增、重命名（同步迁移账单）、
 * 上移/下移与删除保护（仍有账单使用时禁止删除）。
 */
public final class PayerRoleManager {

    private static final String PREF_NAME = "app_prefs";
    private static final String KEY_PREFIX = "payer_roles_ledger_";
    private static final String SEP = "\u001F";
    private static final int MAX_ROLES = 20;
    private static final List<String> DEFAULT_ROLES = Arrays.asList(
            "本人", "配偶", "父母", "子女", "朋友", "同事", "其他"
    );

    private PayerRoleManager() {
    }

    public interface Callback<T> {
        void onComplete(T result);
    }

    public static final class Result {
        public final boolean success;
        public final int migratedCount;
        public final String message;

        Result(boolean success, int migratedCount, String message) {
            this.success = success;
            this.migratedCount = migratedCount;
            this.message = message == null ? "" : message;
        }
    }

    public static List<String> getRoles(Context context, long ledgerId) {
        List<String> out = new ArrayList<>();
        if (context == null) return out;
        try {
            String raw = prefs(context).getString(keyOf(ledgerId), null);
            if (raw == null) {
                out.addAll(DEFAULT_ROLES);
                return out;
            }
            if (raw.isEmpty()) return out;
            for (String part : raw.split(SEP, -1)) {
                String role = part == null ? "" : part.trim();
                if (!role.isEmpty() && !out.contains(role) && out.size() < MAX_ROLES) {
                    out.add(role);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void saveRoles(Context context, long ledgerId, List<String> roles) {
        if (context == null) return;
        StringBuilder sb = new StringBuilder();
        int added = 0;
        if (roles != null) {
            for (String role : roles) {
                String clean = role == null ? "" : role.trim();
                if (clean.isEmpty()) continue;
                if (sb.length() > 0) sb.append(SEP);
                sb.append(clean);
                added++;
                if (added >= MAX_ROLES) break;
            }
        }
        prefs(context).edit().putString(keyOf(ledgerId), sb.toString()).apply();
    }

    public static boolean addRole(Context context, long ledgerId, String name) {
        String clean = name == null ? "" : name.trim();
        if (context == null || clean.isEmpty()) return false;
        List<String> roles = getRoles(context, ledgerId);
        if (roles.contains(clean) || roles.size() >= MAX_ROLES) return false;
        roles.add(clean);
        saveRoles(context, ledgerId, roles);
        return true;
    }

    public static boolean moveRole(Context context, long ledgerId, String name, int delta) {
        if (context == null || name == null || delta == 0) return false;
        List<String> roles = getRoles(context, ledgerId);
        int index = roles.indexOf(name);
        if (index < 0) return false;
        int target = index + delta;
        if (target < 0 || target >= roles.size()) return false;
        roles.remove(index);
        roles.add(target, name);
        saveRoles(context, ledgerId, roles);
        return true;
    }

    public static void deleteRole(Context context, long ledgerId, String name, Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        if (appContext == null || name == null || name.trim().isEmpty()) {
            deliver(callback, new Result(false, 0, "角色名称无效"));
            return;
        }
        final String role = name.trim();
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                int count;
                try {
                    count = AppDatabase.getDatabase(appContext).transactionDao()
                            .countPayerLabelUsageSync(ledgerId, role);
                } catch (Throwable t) {
                    deliver(callback, new Result(false, 0, "无法确认角色使用情况，未删除"));
                    return;
                }
                if (count > 0) {
                    deliver(callback, new Result(false, count,
                            "还有 " + count + " 笔账单使用「" + role + "」，请先改名或调整账单后再删除"));
                    return;
                }
                List<String> roles = getRoles(appContext, ledgerId);
                roles.remove(role);
                saveRoles(appContext, ledgerId, roles);
                deliver(callback, new Result(true, 0, "已删除角色「" + role + "」"));
            });
        } catch (Throwable t) {
            deliver(callback, new Result(false, 0, "删除任务提交失败，未删除角色"));
        }
    }

    public static void renameRoleWithMigration(Context context, long ledgerId, String oldName,
                                               String newName, Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        if (appContext == null) {
            deliver(callback, new Result(false, 0, "应用上下文不可用，未修改角色"));
            return;
        }
        final String oldRole = oldName == null ? "" : oldName.trim();
        final String newRole = newName == null ? "" : newName.trim();
        if (oldRole.isEmpty() || newRole.isEmpty()) {
            deliver(callback, new Result(false, 0, "角色名称不能为空"));
            return;
        }
        if (oldRole.equals(newRole)) {
            deliver(callback, new Result(true, 0, "角色名称未改变"));
            return;
        }
        List<String> roles = getRoles(appContext, ledgerId);
        if (!roles.contains(oldRole)) {
            deliver(callback, new Result(false, 0, "原角色不存在"));
            return;
        }
        final boolean targetExists = roles.contains(newRole);
        if (!targetExists && roles.size() >= MAX_ROLES) {
            deliver(callback, new Result(false, 0, "角色数量已达上限（" + MAX_ROLES + " 个）"));
            return;
        }
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                final int[] moved = {0};
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    db.runInTransaction(() ->
                            moved[0] = db.transactionDao()
                                    .migratePayerLabelSync(ledgerId, oldRole, newRole));
                } catch (Throwable t) {
                    deliver(callback, new Result(false, 0, "角色改名失败，已回滚，未修改任何账单"));
                    return;
                }
                List<String> current = getRoles(appContext, ledgerId);
                int index = current.indexOf(oldRole);
                if (index >= 0) {
                    if (targetExists) {
                        current.remove(index);
                    } else {
                        current.set(index, newRole);
                    }
                } else if (!current.contains(newRole)) {
                    current.add(newRole);
                }
                saveRoles(appContext, ledgerId, current);
                try {
                    BackupManager.triggerAutoUploadIfEnabled(appContext);
                } catch (Throwable ignored) {
                }
                int migrated = moved[0];
                String msg = migrated > 0
                        ? "已将「" + oldRole + "」改名为「" + newRole + "」，并迁移 " + migrated + " 笔账单"
                        : "已将「" + oldRole + "」改名为「" + newRole + "」";
                deliver(callback, new Result(true, migrated, msg));
            });
        } catch (Throwable t) {
            deliver(callback, new Result(false, 0, "改名任务提交失败，未修改角色"));
        }
    }

    private static String keyOf(long ledgerId) {
        return KEY_PREFIX + ledgerId;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static <T> void deliver(Callback<T> callback, T result) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(result));
    }
}
