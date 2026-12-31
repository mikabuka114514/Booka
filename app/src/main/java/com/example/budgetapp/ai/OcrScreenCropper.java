package com.example.budgetapp.ai;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

/**
 * OCR 前的状态栏裁剪：把时间、网速、VPN、电量等状态栏文字裁掉，只把正文区域交给 OCR。
 *
 * <p>背景：自动记账的截屏 OCR 兜底直接对整屏截图取字，状态栏里的
 * 「00:00:42|28.6KB/s|VPN|92」会被一起识别进 rawText，既污染解析又可能被误当成金额/时间。
 * 本类只做保守裁剪：竖屏、高度足够、按屏幕比例换算状态栏高度，并限制最多裁图片高度的 8%，
 * 任何异常都退回原图，保证不会把正文裁掉。</p>
 */
public final class OcrScreenCropper {

    private static final String TAG = "OcrScreenCropper";

    /** 状态栏最多裁剪原图高度的比例，防止异常比例把页面标题或金额裁掉。 */
    public static final float MAX_CROP_RATIO = 0.08f;

    /** 高度低于该值的图片视为局部裁剪图/缩略图，不裁状态栏。 */
    public static final int MIN_SCREENSHOT_HEIGHT_PX = 800;

    private OcrScreenCropper() {
    }

    /**
     * 纯计算：给定图片高度、系统状态栏高度与当前屏幕高度，返回顶部应裁剪的像素数（0 表示不裁）。
     */
    public static int resolveCropHeight(int bitmapHeight, int statusBarHeightPx, int screenHeightPx) {
        if (bitmapHeight < MIN_SCREENSHOT_HEIGHT_PX) return 0;
        if (statusBarHeightPx <= 0) return 0;
        int crop;
        if (screenHeightPx > 0
                && bitmapHeight >= screenHeightPx * 0.5f
                && bitmapHeight <= screenHeightPx * 1.05f) {
            // 截图可能被缩放（如 540x1200），按图片与屏幕高度的比例换算状态栏高度
            crop = Math.round(bitmapHeight * (statusBarHeightPx / (float) screenHeightPx));
        } else {
            // 长截图（高度超过屏幕）或拿不到屏幕高度：状态栏在顶部仍是原始像素高度
            crop = statusBarHeightPx;
        }
        int max = Math.max(1, (int) Math.floor(bitmapHeight * MAX_CROP_RATIO));
        if (crop > max) crop = max;
        if (crop <= 0 || crop >= bitmapHeight / 2) return 0;
        return crop;
    }

    /** 读取系统状态栏高度（px）；读取失败返回 0。 */
    public static int getStatusBarHeightPx(Context context) {
        if (context == null) return 0;
        try {
            android.content.res.Resources res = context.getResources();
            int id = res.getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) {
                int h = res.getDimensionPixelSize(id);
                if (h > 0) return h;
            }
        } catch (Throwable ignored) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    WindowMetrics metrics = wm.getCurrentWindowMetrics();
                    int top = metrics.getWindowInsets()
                            .getInsets(WindowInsets.Type.statusBars()).top;
                    if (top > 0) return top;
                }
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    /** 读取当前屏幕高度（px）；读取失败返回 0。 */
    public static int getScreenHeightPx(Context context) {
        if (context == null) return 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) {
                    WindowMetrics metrics = wm.getCurrentWindowMetrics();
                    int h = metrics.getBounds().height();
                    if (h > 0) return h;
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            if (dm != null && dm.heightPixels > 0) return dm.heightPixels;
        } catch (Throwable ignored) {
        }
        return 0;
    }

    /** 状态栏裁剪结果：同时返回位图与顶部实际裁掉的像素数，保证下游坐标换算同口径。 */
    public static final class CropResult {
        public final Bitmap bitmap;
        public final int cropTop;

        public CropResult(Bitmap bitmap, int cropTop) {
            this.bitmap = bitmap;
            this.cropTop = Math.max(0, cropTop);
        }
    }

    /**
     * 返回裁剪掉状态栏后的 Bitmap；无需裁剪或裁剪失败时原样返回 source（调用方不得 recycle 非原图）。
     * 返回新 Bitmap 时由调用方负责 recycle。
     */
    public static Bitmap cropStatusBar(Context context, Bitmap source) {
        return cropStatusBarWithOffset(context, source).bitmap;
    }

    /** 同 {@link #cropStatusBar}，同时返回实际裁剪的顶部像素高度 cropTop。 */
    public static CropResult cropStatusBarWithOffset(Context context, Bitmap source) {
        if (context == null || source == null || source.isRecycled()) {
            return new CropResult(source, 0);
        }
        try {
            int w = source.getWidth();
            int h = source.getHeight();
            if (w <= 0 || h <= 0 || h <= w) return new CropResult(source, 0); // 仅处理竖屏截图
            int statusBar = getStatusBarHeightPx(context);
            int screenH = getScreenHeightPx(context);
            int crop = resolveCropHeight(h, statusBar, screenH);
            if (crop <= 0) return new CropResult(source, 0);
            Bitmap cropped = Bitmap.createBitmap(source, 0, crop, w, h - crop);
            if (cropped == null || cropped == source) return new CropResult(source, 0);
            Log.d(TAG, "OCR 前裁剪状态栏 " + crop + "px：" + w + "x" + h
                    + " -> " + cropped.getWidth() + "x" + cropped.getHeight());
            return new CropResult(cropped, crop);
        } catch (Throwable t) {
            Log.w(TAG, "裁剪状态栏失败，按原图继续 OCR", t);
            return new CropResult(source, 0);
        }
    }
}