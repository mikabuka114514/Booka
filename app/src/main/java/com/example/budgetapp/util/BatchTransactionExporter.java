package com.example.budgetapp.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import com.example.budgetapp.database.Transaction;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 多选账单导出：合并单个 Excel / 每笔独立 Excel / 长图小票三种模式。
 * 全部在后台线程生成，结果通过主线程回调返回保存路径。
 */
public final class BatchTransactionExporter {

    public static final int MODE_MERGED_EXCEL = 0;
    public static final int MODE_EACH_EXCEL = 1;
    public static final int MODE_RECEIPT_IMAGE = 2;

    public interface Callback {
        void onComplete(boolean success, String outputPath, String message);
    }

    private BatchTransactionExporter() {
    }

    public static void export(Context context, List<Transaction> transactions, int mode, Callback callback) {
        final Context appContext = context == null ? null : context.getApplicationContext();
        final List<Transaction> snapshot = transactions == null
                ? new ArrayList<>() : new ArrayList<>(transactions);
        if (appContext == null || snapshot.isEmpty()) {
            deliver(callback, false, null, "请先选择要导出的账单");
            return;
        }
        final int exportMode = mode;
        try {
            new Thread(() -> {
                try {
                    File dir = resolveExportDir(appContext);
                    if (dir == null) {
                        deliver(callback, false, null, "无法创建导出目录");
                        return;
                    }
                    String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date());
                    String path;
                    String msg;
                    if (exportMode == MODE_EACH_EXCEL) {
                        File folder = new File(dir, "账单明细_" + stamp);
                        if (!folder.exists() && !folder.mkdirs()) {
                            deliver(callback, false, null, "无法创建导出目录");
                            return;
                        }
                        for (Transaction tx : snapshot) {
                            String name = "账单_" + tx.id + "_"
                                    + new SimpleDateFormat("MMdd_HHmm", Locale.CHINA).format(new Date(tx.date))
                                    + ".xlsx";
                            File out = new File(folder, name);
                            writeXlsx(out, new Transaction[]{tx});
                        }
                        path = folder.getAbsolutePath();
                        msg = "已导出 " + snapshot.size() + " 个独立 Excel 到 " + path;
                    } else if (exportMode == MODE_RECEIPT_IMAGE) {
                        File out = new File(dir, "账单小票_" + stamp + ".png");
                        writeReceiptImage(out, snapshot);
                        path = out.getAbsolutePath();
                        msg = "已生成长图小票：" + path;
                    } else {
                        File out = new File(dir, "批量账单_" + stamp + ".xlsx");
                        writeXlsx(out, snapshot.toArray(new Transaction[0]));
                        path = out.getAbsolutePath();
                        msg = "已导出 " + snapshot.size() + " 笔账单到 " + path;
                    }
                    deliver(callback, true, path, msg);
                } catch (Throwable t) {
                    deliver(callback, false, null, "导出失败：" + t.getClass().getSimpleName()
                            + (t.getMessage() == null ? "" : " " + t.getMessage()));
                }
            }, "batch-transaction-export").start();
        } catch (Throwable t) {
            deliver(callback, false, null, "导出任务提交失败");
        }
    }

    private static File resolveExportDir(Context context) {
        File base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (base == null) base = context.getFilesDir();
        if (base == null) return null;
        File dir = new File(base, "exports");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static void writeXlsx(File out, Transaction[] items) throws Exception {
        List<List<SimpleXlsxWriter.CellValue>> rows = new ArrayList<>();
        List<SimpleXlsxWriter.CellValue> header = new ArrayList<>();
        header.add(SimpleXlsxWriter.CellValue.str("日期"));
        header.add(SimpleXlsxWriter.CellValue.str("类型"));
        header.add(SimpleXlsxWriter.CellValue.str("分类"));
        header.add(SimpleXlsxWriter.CellValue.str("二级分类"));
        header.add(SimpleXlsxWriter.CellValue.str("实付金额"));
        header.add(SimpleXlsxWriter.CellValue.str("优惠前金额"));
        header.add(SimpleXlsxWriter.CellValue.str("备注"));
        header.add(SimpleXlsxWriter.CellValue.str("标签"));
        header.add(SimpleXlsxWriter.CellValue.str("已核对"));
        rows.add(header);
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
        for (Transaction tx : items) {
            List<SimpleXlsxWriter.CellValue> row = new ArrayList<>();
            row.add(SimpleXlsxWriter.CellValue.str(fmt.format(new Date(tx.date))));
            row.add(SimpleXlsxWriter.CellValue.str(typeName(tx.type)));
            row.add(SimpleXlsxWriter.CellValue.str(tx.category == null ? "" : tx.category));
            row.add(SimpleXlsxWriter.CellValue.str(tx.subCategory == null ? "" : tx.subCategory));
            row.add(SimpleXlsxWriter.CellValue.num(tx.amount));
            row.add(SimpleXlsxWriter.CellValue.num(tx.originalAmount));
            row.add(SimpleXlsxWriter.CellValue.str(buildRemark(tx)));
            row.add(SimpleXlsxWriter.CellValue.str(tx.tags == null ? "" : tx.tags));
            row.add(SimpleXlsxWriter.CellValue.str(tx.reconciled ? "是" : "否"));
            rows.add(row);
        }
        SimpleXlsxWriter.SheetSpec sheet = new SimpleXlsxWriter.SheetSpec(
                "账单", rows, new int[]{18, 8, 12, 12, 12, 12, 28, 14, 8}, true);
        List<SimpleXlsxWriter.SheetSpec> sheets = new ArrayList<>();
        sheets.add(sheet);
        try (OutputStream os = new FileOutputStream(out)) {
            SimpleXlsxWriter.write(os, sheets);
        }
    }

    private static String typeName(int type) {
        switch (type) {
            case 0: return "支出";
            case 1: return "收入";
            case 2: return "转账";
            case 3: return "借入";
            case 4: return "借出";
            default: return "其他";
        }
    }

    private static String buildRemark(Transaction tx) {
        StringBuilder sb = new StringBuilder();
        if (tx.remark != null && !tx.remark.trim().isEmpty()) sb.append(tx.remark.trim());
        if (tx.note != null && !tx.note.trim().isEmpty()) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(tx.note.trim());
        }
        return sb.toString();
    }

    private static void writeReceiptImage(File out, List<Transaction> items) throws Exception {
        final int width = 720;
        final int rowHeight = 132;
        final int headerHeight = 168;
        final int footerHeight = 96;
        final int height = headerHeight + rowHeight * items.size() + footerHeight;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);

        Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.rgb(28, 28, 30));
        titlePaint.setTextSize(38f);
        titlePaint.setFakeBoldText(true);
        Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        subPaint.setColor(Color.rgb(130, 130, 136));
        subPaint.setTextSize(22f);
        Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        mainPaint.setColor(Color.rgb(28, 28, 30));
        mainPaint.setTextSize(27f);
        Paint amountPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        amountPaint.setTextSize(28f);
        amountPaint.setFakeBoldText(true);
        Paint linePaint = new Paint();
        linePaint.setColor(Color.rgb(232, 232, 236));
        linePaint.setStrokeWidth(2f);

        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
        String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date());
        canvas.drawText("账单小票", 36, 68, titlePaint);
        canvas.drawText("共 " + items.size() + " 笔 · 导出时间 " + stamp, 36, 112, subPaint);
        canvas.drawLine(36, 138, width - 36, 138, linePaint);

        double totalExpense = 0.0;
        double totalIncome = 0.0;
        int y = headerHeight;
        for (Transaction tx : items) {
            if (tx.type == 0) totalExpense += tx.amount;
            else if (tx.type == 1) totalIncome += tx.amount;
            String category = tx.category == null ? "其他" : tx.category;
            String sub = tx.subCategory == null ? "" : tx.subCategory;
            String title = sub.isEmpty() ? category : category + " · " + sub;
            if (tx.reconciled) title += " [已核对]";
            String remark = buildRemark(tx);
            canvas.drawText(title, 36, y + 38, mainPaint);
            amountPaint.setColor(tx.type == 1 ? Color.rgb(214, 69, 69) : Color.rgb(28, 150, 90));
            String sign = tx.type == 1 ? "+" : (tx.type == 0 ? "-" : "");
            String amountStr = sign + String.format(Locale.CHINA, "%.2f", tx.amount);
            canvas.drawText(amountStr, width - 36 - amountPaint.measureText(amountStr), y + 38, amountPaint);
            canvas.drawText(fmt.format(new Date(tx.date)), 36, y + 76, subPaint);
            if (!remark.isEmpty()) {
                String clipped = remark.length() > 30 ? remark.substring(0, 30) + "…" : remark;
                canvas.drawText(clipped, 36, y + 108, subPaint);
            }
            canvas.drawLine(36, y + rowHeight - 8, width - 36, y + rowHeight - 8, linePaint);
            y += rowHeight;
        }
        canvas.drawText(
                String.format(Locale.CHINA, "支出 %.2f  |  收入 %.2f  |  净 %.2f",
                        totalExpense, totalIncome, totalIncome - totalExpense),
                36, y + 54, titlePaint);
        try (OutputStream os = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
        } finally {
            bitmap.recycle();
        }
    }

    private static void deliver(Callback callback, boolean success, String path, String message) {
        if (callback == null) return;
        new Handler(Looper.getMainLooper()).post(() -> callback.onComplete(success, path, message));
    }
}
