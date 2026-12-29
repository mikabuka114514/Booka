package com.example.budgetapp.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.TransactionDao;

import java.util.ArrayList;
import java.util.List;

/**
 * 分类删除保护与合并迁移。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>删除分类前先统计该收支类型下是否有历史账单；</li>
 *   <li>无账单时只更新分类配置；</li>
 *   <li>有账单时禁止直接删除，必须指定同账本同收支类型的另一个分类作为迁移目标；</li>
 *   <li>账单分类迁移在单个 Room 事务内完成（不删除任何账单）；迁移后把源分类二级分类合并到目标分类（同名去重）并清理源配置。</li>
 * </ul>
 */
public final class CategoryDeleteManager {

    public interface Callback<T> {
        void onComplete(T result);
    }

    public static final class Result {
        public final boolean success;
        public final int movedCount;
        public final String message;

        Result(boolean success, int movedCount, String message) {
            this.success = success;
            this.movedCount = movedCount;
            this.message = message == null ? "" : message;
        }

        static Result failure(String message) {
            return new Result(false, 0, message);
        }
    }

    private CategoryDeleteManager() {
    }

    /** 查询分类的账单使用数量（type: 0=支出, 1=收入）。 */
    public static void queryUsage(Context context, int type, String category, Callback<Integer> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        if (appContext == null || category == null || category.trim().isEmpty()
                || (type != 0 && type != 1)) {
            deliver(callback, 0);
            return;
        }
        final String name = category.trim();
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                int count = 0;
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    count = db.transactionDao().countCategoryUsageSync(type, name);
                } catch (Throwable ignored) {
                }
                deliver(callback, count);
            });
        } catch (Throwable t) {
            deliver(callback, 0);
        }
    }

    /** 无账单分类：直接从分类配置移除，并清理其二级分类。 */
    public static void deleteEmptyCategory(Context context, int type, String category) {
        if (context == null || category == null || category.trim().isEmpty()) return;
        String name = category.trim();
        List<String> current = type == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        List<String> next = new ArrayList<>(current);
        next.remove(name);
        if (type == 1) {
            CategoryManager.saveIncomeCategories(context, next);
        } else {
            CategoryManager.saveExpenseCategories(context, next);
        }
        CategoryManager.clearSubCategories(context, name);
    }

    /** 有账单分类：把账单迁移到目标分类后再删除源分类配置。 */
    public static void deleteCategoryWithMigration(Context context, int type, String sourceCategory,
                                                   String targetCategory, Callback<Result> callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        if (appContext == null) {
            deliver(callback, Result.failure("应用上下文不可用，未删除分类"));
            return;
        }
        final String source = sourceCategory == null ? "" : sourceCategory.trim();
        final String target = targetCategory == null ? "" : targetCategory.trim();
        if (source.isEmpty()) {
            deliver(callback, Result.failure("分类名称无效"));
            return;
        }
        if (type != 0 && type != 1) {
            deliver(callback, Result.failure("收支类型无效"));
            return;
        }
        if (source.equals(target)) {
            deliver(callback, Result.failure("迁移目标不能与原分类相同"));
            return;
        }
        List<String> configured = type == 1
                ? CategoryManager.getIncomeCategories(appContext)
                : CategoryManager.getExpenseCategories(appContext);
        if (!configured.contains(target)) {
            deliver(callback, Result.failure("迁移目标分类不存在，请先创建目标分类"));
            return;
        }
        if ("自定义".equals(source)) {
            deliver(callback, Result.failure("系统分类「自定义」不可删除"));
            return;
        }

        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                final int[] movedHolder = {0};
                try {
                    AppDatabase db = AppDatabase.getDatabase(appContext);
                    final TransactionDao txDao = db.transactionDao();
                    db.runInTransaction(() -> {
                        movedHolder[0] = txDao.migrateCategoryByTypeSync(source, target, type);
                    });
                } catch (Throwable t) {
                    deliver(callback, Result.failure("分类迁移失败，已回滚，未改动任何账单"));
                    return;
                }

                // 数据库事务提交后再更新分类配置与二级分类（同名二级分类去重合并）。
                try {
                    List<String> current = type == 1
                            ? CategoryManager.getIncomeCategories(appContext)
                            : CategoryManager.getExpenseCategories(appContext);
                    List<String> next = new ArrayList<>(current);
                    next.remove(source);
                    if (!next.contains(target)) next.add(target);
                    if (type == 1) {
                        CategoryManager.saveIncomeCategories(appContext, next);
                    } else {
                        CategoryManager.saveExpenseCategories(appContext, next);
                    }

                    List<String> targetSubs = new ArrayList<>(CategoryManager.getSubCategories(appContext, target));
                    List<String> sourceSubs = CategoryManager.getSubCategories(appContext, source);
                    boolean changed = false;
                    for (String sub : sourceSubs) {
                        String clean = sub == null ? "" : sub.trim();
                        if (!clean.isEmpty() && !targetSubs.contains(clean)) {
                            targetSubs.add(clean);
                            changed = true;
                        }
                    }
                    if (changed) {
                        CategoryManager.saveSubCategories(appContext, target, targetSubs);
                    }
                    CategoryManager.clearSubCategories(appContext, source);
                } catch (Throwable ignored) {
                    // 分类配置更新失败不影响已完成的账单迁移，后续可再次整理分类配置。
                }
                int moved = movedHolder[0];
                String msg = moved > 0
                        ? "已将 " + moved + " 笔账单迁移到「" + target + "」并删除分类「" + source + "」"
                        : "已删除分类「" + source + "」";
                deliver(callback, new Result(true, moved, msg));
            });
        } catch (Throwable t) {
            deliver(callback, Result.failure("分类迁移任务提交失败，未删除分类"));
        }
    }

    private static <T> void deliver(Callback<T> callback, T result) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(result));
    }
}
