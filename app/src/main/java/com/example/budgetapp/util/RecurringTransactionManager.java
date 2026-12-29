package com.example.budgetapp.util;

import android.content.Context;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.RecurringRule;
import com.example.budgetapp.database.Transaction;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 周期记账管理器
 * 负责预生成周期账单和激活到期账单
 */
public class RecurringTransactionManager {

    private static final Object ACTIVATION_LOCK = new Object();

    /**
     * 为指定规则生成时间范围内的所有周期账单
     * @param context 上下文
     * @param rule 周期规则
     * @param viewStartDate 视窗开始日期
     * @param viewEndDate 视窗结束日期
     */
    public static void generateRecurringTransactions(Context context, RecurringRule rule, long viewStartDate, long viewEndDate) {
        AppDatabase db = AppDatabase.getDatabase(context);
        
        // 检查规则是否启用
        if (!rule.isEnabled) {
            return;
        }

        // 获取已存在的账单（含已生效），避免生效后覆盖同一周期被重复生成
        List<Transaction> existingTransactions = db.transactionDao().getAllTransactionsByRuleSync(rule.id);
        
        // 生成所有需要的周期日期
        List<Long> scheduleDates = calculateScheduleDates(rule, viewStartDate, viewEndDate);
        
        for (long scheduleDate : scheduleDates) {
            // 检查是否已存在
            boolean exists = false;
            for (Transaction t : existingTransactions) {
                if (isSameDay(t.date, scheduleDate)) {
                    exists = true;
                    break;
                }
            }
            
            if (!exists) {
                // 创建新的预生成账单
                Transaction transaction = new Transaction();
                transaction.date = scheduleDate;
                transaction.type = rule.type;
                transaction.category = rule.category;
                transaction.subCategory = rule.subCategory != null ? rule.subCategory : "";
                transaction.amount = rule.amount;
                transaction.currencySymbol = rule.currencySymbol;
                transaction.assetId = rule.assetId;
                // v44：规则保存的位置/付款人透传到每期预生成账单，生效后仍保留。
                transaction.location = rule.location == null ? "" : rule.location.trim();
                transaction.payerLabel = rule.payerLabel == null ? "" : rule.payerLabel.trim();
                
                // 计算生效时间
                transaction.scheduledExecuteTime = calculateExecuteTime(scheduleDate, rule.triggerTime);
                
                // 【修改】备注：如果规则备注为空,自动生成"生效时间 MM-dd HH:mm"格式
                if (rule.note == null || rule.note.trim().isEmpty()) {
                    SimpleDateFormat sdf = new SimpleDateFormat("生效时间 MM-dd HH:mm", Locale.CHINA);
                    transaction.note = sdf.format(new Date(transaction.scheduledExecuteTime));
                } else {
                    transaction.note = rule.note;
                }
                
                transaction.remark = "";
                transaction.isSettled = false; // 未生效
                transaction.recurringRuleId = rule.id;
                
                db.transactionDao().insert(transaction);
            }
        }
    }

    /**
     * 计算指定规则在时间范围内的所有发生日期
     */
    private static List<Long> calculateScheduleDates(RecurringRule rule, long viewStartDate, long viewEndDate) {
        List<Long> dates = new ArrayList<>();
        if (rule == null || rule.periodInterval <= 0 || rule.periodUnit == null || rule.periodUnit.trim().isEmpty()) {
            return dates;
        }
        String unit = rule.periodUnit.trim();
        if (!"DAY".equals(unit) && !"WEEK".equals(unit) && !"MONTH".equals(unit) && !"YEAR".equals(unit)) {
            return dates;
        }
        Calendar startCal = Calendar.getInstance();
        startCal.setTimeInMillis(rule.startDate);
        clearTime(startCal);
        int anchorDay = startCal.get(Calendar.DAY_OF_MONTH);

        Calendar calendar = (Calendar) startCal.clone();
        long ruleEndDate = rule.endDate > 0 ? rule.endDate : Long.MAX_VALUE;
        long upperBound = Math.min(viewEndDate, ruleEndDate);
        int step = 0;

        while (calendar.getTimeInMillis() <= upperBound) {
            long currentDate = calendar.getTimeInMillis();

            // 只添加在视窗范围内的日期
            if (currentDate >= viewStartDate && currentDate <= viewEndDate) {
                dates.add(currentDate);
            }

            // 基于起始日推进并保证严格单调递增，避免月末漂移或非法间隔死循环
            step++;
            Calendar nextCal = (Calendar) startCal.clone();
            advanceFromAnchor(nextCal, unit, rule.periodInterval * step, anchorDay);
            if (nextCal.getTimeInMillis() <= currentDate) {
                break;
            }
            calendar = nextCal;
        }

        return dates;
    }

    /**
     * 基于起始锚点推进指定跨度，避免 31 日规则经过 2 月后永久漂移为 28 日
     */
    private static void advanceFromAnchor(Calendar calendar, String periodUnit, int totalOffset, int anchorDay) {
        switch (periodUnit) {
            case "DAY":
                calendar.add(Calendar.DAY_OF_MONTH, totalOffset);
                break;
            case "WEEK":
                calendar.add(Calendar.WEEK_OF_YEAR, totalOffset);
                break;
            case "MONTH":
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.MONTH, totalOffset);
                int maxDay = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
                calendar.set(Calendar.DAY_OF_MONTH, Math.min(anchorDay, maxDay));
                break;
            case "YEAR":
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.YEAR, totalOffset);
                int yearMaxDay = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
                calendar.set(Calendar.DAY_OF_MONTH, Math.min(anchorDay, yearMaxDay));
                break;
            default:
                break;
        }
    }

    /**
     * 计算账单的生效时间戳
     */
    private static long calculateExecuteTime(long dateMillis, String triggerTime) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(dateMillis);

        // 解析触发时间
        int hour = 0;
        int minute = 0;
        if (triggerTime != null && !triggerTime.isEmpty()) {
            String[] parts = triggerTime.split(":");
            if (parts.length >= 2) {
                try {
                    hour = Integer.parseInt(parts[0]);
                    minute = Integer.parseInt(parts[1]);
                } catch (NumberFormatException e) {
                    // 使用默认值 00:00
                }
            }
        }

        calendar.set(Calendar.HOUR_OF_DAY, hour);
        calendar.set(Calendar.MINUTE, minute);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);

        return calendar.getTimeInMillis();
    }

    /**
     * 激活所有已到期的待生效账单（进程锁 + 单事务 + 原子 CAS 更新，防并发双扣）
     */
    public static int activatePendingTransactions(Context context) {
        Context appContext = context.getApplicationContext();
        AppDatabase db = AppDatabase.getDatabase(appContext);
        final int[] activatedCount = new int[]{0};

        // 先做一次只读预查：无到期候选账单直接返回，避免每小时 Worker 或 onResume 空开 SQLite 写事务。
        List<Transaction> precheck = db.transactionDao().getPendingActivationTransactionsSync(System.currentTimeMillis());
        if (SchedulingGate.shouldSkipActivationWrite(precheck == null ? 0 : precheck.size())) {
            return 0;
        }

        synchronized (ACTIVATION_LOCK) {
            db.runInTransaction(() -> {
                long currentTime = System.currentTimeMillis();
                List<Transaction> pendingTransactions =
                        db.transactionDao().getPendingActivationTransactionsSync(currentTime);
                if (pendingTransactions == null || pendingTransactions.isEmpty()) {
                    return;
                }
                for (Transaction transaction : pendingTransactions) {
                    String newNote = transaction.note;
                    if (newNote != null && newNote.startsWith("生效时间 ")) {
                        newNote = newNote.substring("生效时间 ".length());
                    }
                    int updated = db.transactionDao().markSettledIfPending(transaction.id, newNote);
                    if (updated == 1) {
                        transaction.isSettled = true;
                        transaction.note = newNote;
                        updateAssetBalance(appContext, transaction);
                        activatedCount[0]++;
                    }
                }
            });
        }

        if (activatedCount[0] > 0) {
            com.example.budgetapp.BackupManager.triggerAutoUploadIfEnabled(appContext);
            com.example.budgetapp.widget.WidgetUtils.updateAllWidgets(appContext);
            com.example.budgetapp.events.LedgerChangeBus.publish(
                    com.example.budgetapp.events.LedgerChangeEvent.RECURRING);
            com.example.budgetapp.events.LedgerChangeBus.publish(
                    com.example.budgetapp.events.LedgerChangeEvent.TRANSACTION);
            com.example.budgetapp.events.LedgerChangeBus.publish(
                    com.example.budgetapp.events.LedgerChangeEvent.ASSET);
        }
        return activatedCount[0];
    }

    /**
     * 更新资产账户余额
     */
    private static void updateAssetBalance(Context context, Transaction transaction) {
        AppDatabase db = AppDatabase.getDatabase(context);
        
        if (transaction.assetId > 0) {
            AssetAccount asset = db.assetAccountDao().getAssetByIdSync(transaction.assetId);
            if (asset != null) {
                if (asset.type == 0) {
                    if (transaction.type == 0) {
                        asset.amount -= transaction.amount;
                    } else if (transaction.type == 1) {
                        asset.amount += transaction.amount;
                    }
                } else if (asset.type == 1 || asset.type == 2) {
                    if (transaction.type == 0) {
                        asset.amount += transaction.amount;
                    } else if (transaction.type == 1) {
                        asset.amount -= transaction.amount;
                    }
                }
                asset.updateTime = System.currentTimeMillis();
                db.assetAccountDao().update(asset);
            }
        }
    }

    /**
     * 清空时间部分,只保留日期
     */
    private static void clearTime(Calendar calendar) {
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
    }

    /**
     * 判断两个时间戳是否在同一天
     */
    private static boolean isSameDay(long time1, long time2) {
        Calendar cal1 = Calendar.getInstance();
        Calendar cal2 = Calendar.getInstance();
        cal1.setTimeInMillis(time1);
        cal2.setTimeInMillis(time2);
        
        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
               cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR);
    }

    /**
     * 批量为所有启用的规则生成指定月份的周期账单
     */
    public static void generateMonthlyRecurringTransactions(Context context, int year, int month) {
        AppDatabase db = AppDatabase.getDatabase(context);
        List<RecurringRule> rules = db.recurringRuleDao().getEnabledRulesSync();
        
        // 计算月份的开始和结束时间
        Calendar calendar = Calendar.getInstance();
        calendar.set(year, month, 1, 0, 0, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        long startDate = calendar.getTimeInMillis();
        
        calendar.set(Calendar.DAY_OF_MONTH, calendar.getActualMaximum(Calendar.DAY_OF_MONTH));
        calendar.set(Calendar.HOUR_OF_DAY, 23);
        calendar.set(Calendar.MINUTE, 59);
        calendar.set(Calendar.SECOND, 59);
        long endDate = calendar.getTimeInMillis();
        
        // 为每个规则生成账单
        for (RecurringRule rule : rules) {
            generateRecurringTransactions(context, rule, startDate, endDate);
        }
    }
}
