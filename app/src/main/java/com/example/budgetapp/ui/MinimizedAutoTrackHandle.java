package com.example.budgetapp.ui;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;


import com.example.budgetapp.R;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 自动记账最小化后的底部 Peek 悬浮条：
 * - 与 AutoTrackConfirmActivity 的 BottomSheet 保持一致的圆角卡片外观与导航栏 Inset 适配；
 * - 顶部小横条支持按住上下拖动移位（松手吸底阈值内自动回贴底部），轻点小横条也可展开；
 * - 内容区支持上滑跟手拉伸、松手按距离/速度展开（不再滑动一点点就硬跳），或轻触直接展开；
 * - 内置“×”关闭按钮，一键关闭并清理当前记账草稿。
 */
public final class MinimizedAutoTrackHandle {

    private static final String TAG = "MinimizedAutoTrack";
    private static final int PEEK_CONTENT_HEIGHT_DP = 56;

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final AtomicInteger showGeneration = new AtomicInteger(0);
    private static WindowManager activeWm;
    private static View activeView;
    private static boolean expanding = false;
    /** 记忆用户拖动后的悬浮条距屏幕底部偏移（px），下次最小化时保持习惯位置。 */
    private static int savedOffsetYPx = 0;

    private MinimizedAutoTrackHandle() {
    }

    public static boolean isShowing() {
        return activeView != null;
    }

    public static int getPeekContentHeightPx(Context context) {
        if (context == null) return 0;
        return dp(context, PEEK_CONTENT_HEIGHT_DP);
    }

    public static void show(Context context, String amountDisplay, Runnable onExpand, Runnable onClose) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        final int token = showGeneration.incrementAndGet();
        mainHandler.post(() -> {
            try {
                if (token != showGeneration.get()) return;
                dismissImmediate();
                if (!Settings.canDrawOverlays(appContext)) return;

                WindowManager wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
                if (wm == null) return;

                ContextThemeWrapper themeContext = new ContextThemeWrapper(appContext, R.style.Theme_BudgetApp);
                int bottomInset = readBottomInset(wm);

                LinearLayout root = new LinearLayout(themeContext);
                root.setOrientation(LinearLayout.VERTICAL);
                // 与 OS4 全局柔光玻璃统一：顶部圆角玻璃底板 + 渐变高光描边 + 柔光高光。
                com.example.budgetapp.miuix.MiuixViewStyler.Palette palette =
                        com.example.budgetapp.miuix.MiuixViewStyler.resolvePalette(themeContext);
                root.setBackground(com.example.budgetapp.miuix.MiuixOs4GlassDrawable.create(
                        themeContext, palette, dp(themeContext, 28),
                        palette.getCardSurface(), palette.isDark() ? 206 : 222,
                        palette.getPrimary(), true));
                root.setElevation(dp(themeContext, 10));
                root.setClickable(true);
                root.setFocusable(false);

                WindowManager.LayoutParams params = new WindowManager.LayoutParams();
                params.type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;
                params.format = PixelFormat.TRANSLUCENT;
                params.width = WindowManager.LayoutParams.MATCH_PARENT;
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                params.gravity = Gravity.BOTTOM | Gravity.START;
                params.x = 0;
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    params.setFitInsetsTypes(0);
                }

                // 非导航栏紧凑高度固定为 56dp（padTop 4 + 把手区 20 + 内容行 26 + padBottomBase 6），
                // 与 getPeekContentHeightPx 完全一致；贴底时额外延伸导航栏高度垫到手势条下方。
                final int compactHeightPx = dp(themeContext, 56);
                final int padH = dp(themeContext, 18);
                final int padTop = dp(themeContext, 4);
                final int padBottomBase = dp(themeContext, 6);
                final int[] navBottomRef = new int[]{ bottomInset };
                final boolean startLifted = savedOffsetYPx > bottomInset;
                params.y = startLifted ? savedOffsetYPx : 0;
                root.setPadding(padH, padTop, padH, startLifted ? padBottomBase : (bottomInset + padBottomBase));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    root.setOnApplyWindowInsetsListener((v, insets) -> {
                        int navBottom = insets.getInsets(
                                WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout()).bottom;
                        navBottomRef[0] = navBottom;
                        int bottomPad = params.y > 0 ? padBottomBase : (navBottom + padBottomBase);
                        if (v.getPaddingBottom() != bottomPad) {
                            v.setPadding(padH, padTop, padH, bottomPad);
                        }
                        return insets;
                    });
                }

                // 顶部小横条及其上下扩大的触控热区：按住上下拖动可移动整条位置，轻点展开
                FrameLayout handleTouchArea = new FrameLayout(themeContext);
                View dragPill = new View(themeContext);
                dragPill.setBackgroundResource(R.drawable.bg_drag_pill_white);
                FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                        dp(themeContext, 40), dp(themeContext, 4));
                pillLp.gravity = Gravity.CENTER;
                handleTouchArea.addView(dragPill, pillLp);
                root.addView(handleTouchArea, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(themeContext, 20)));

                LinearLayout row = new LinearLayout(themeContext);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(themeContext, 26));

                TextView tvAmount = new TextView(themeContext);
                tvAmount.setText(!TextUtils.isEmpty(amountDisplay) ? amountDisplay : "记一笔");
                tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                tvAmount.setTypeface(null, Typeface.BOLD);
                tvAmount.setTextColor(palette.getOnSurface());
                tvAmount.setSingleLine(true);
                tvAmount.setEllipsize(TextUtils.TruncateAt.END);
                tvAmount.setPaddingRelative(0, 0, dp(themeContext, 8), 0);
                row.addView(tvAmount, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tvHint = new TextView(themeContext);
                tvHint.setText("拖小条移位 · 上滑展开");
                tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tvHint.setTextColor(palette.getOnSurfaceSecondary());
                tvHint.setSingleLine(true);
                tvHint.setPaddingRelative(0, 0, dp(themeContext, 10), 0);
                row.addView(tvHint, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView btnClose = new TextView(themeContext);
                btnClose.setText("×");
                btnClose.setGravity(Gravity.CENTER);
                btnClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                btnClose.setTextColor(palette.getOnSurfaceSecondary());
                btnClose.setIncludeFontPadding(false);
                btnClose.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    dismissImmediate();
                    if (onClose != null) {
                        onClose.run();
                    }
                });
                row.addView(btnClose, new LinearLayout.LayoutParams(
                        dp(themeContext, 28), dp(themeContext, 26)));

                root.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                final int touchSlop = ViewConfiguration.get(themeContext).getScaledTouchSlop();
                final float density = themeContext.getResources().getDisplayMetrics().density;
                final float expandMinDragPx = 36f * density;
                final float expandMinVelocityPx = 650f * density;

                // 1) 顶部小横条拖拽：以玻璃顶边跟手移动悬浮位置（浮起时自动收拢底部导航栏留白），轻点展开
                handleTouchArea.setOnTouchListener(new View.OnTouchListener() {
                    private float downRawY;
                    private int downGlassTopFromBottom;
                    private boolean moved;

                    private void applyPositionByTop(int targetTopFromBottom) {
                        int restTopFromBottom = compactHeightPx + navBottomRef[0];
                        if (targetTopFromBottom <= restTopFromBottom) {
                            if (params.y != 0 || root.getPaddingBottom() != navBottomRef[0] + padBottomBase) {
                                root.setPadding(padH, padTop, padH, navBottomRef[0] + padBottomBase);
                            }
                            params.y = 0;
                        } else {
                            if (root.getPaddingBottom() != padBottomBase) {
                                root.setPadding(padH, padTop, padH, padBottomBase);
                            }
                            int maxOffsetY = readMaxOffsetYPx(wm, compactHeightPx);
                            params.y = Math.max(0, Math.min(maxOffsetY,
                                    Math.round(targetTopFromBottom - compactHeightPx)));
                        }
                        try {
                            wm.updateViewLayout(root, params);
                        } catch (Exception ignored) {
                        }
                    }

                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        switch (event.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                if (expanding) return true;
                                downRawY = event.getRawY();
                                downGlassTopFromBottom = params.y + root.getHeight();
                                moved = false;
                                return true;

                            case MotionEvent.ACTION_MOVE:
                                if (expanding) return true;
                                float dy = event.getRawY() - downRawY;
                                if (!moved && Math.abs(dy) > touchSlop) {
                                    moved = true;
                                }
                                if (moved) {
                                    applyPositionByTop(Math.round(downGlassTopFromBottom - dy));
                                }
                                return true;

                            case MotionEvent.ACTION_UP:
                                if (expanding) return true;
                                if (!moved) {
                                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                                    expandFromHandle(onExpand);
                                } else {
                                    savedOffsetYPx = params.y;
                                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                }
                                return true;

                            case MotionEvent.ACTION_CANCEL:
                                savedOffsetYPx = params.y;
                                return true;

                            default:
                                return true;
                        }
                    }
                });

                // 2) 内容区域：轻触展开；上拉跟手拉伸，松手按距离或速度决定展开/回弹；下拉轻微阻尼回弹
                root.setOnTouchListener(new View.OnTouchListener() {
                    private float downRawX;
                    private float downRawY;
                    private float maxMoveDist;
                    private VelocityTracker velocityTracker;

                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        switch (event.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                if (expanding) return true;
                                v.animate().cancel();
                                downRawX = event.getRawX();
                                downRawY = event.getRawY();
                                maxMoveDist = 0f;
                                if (velocityTracker != null) {
                                    velocityTracker.recycle();
                                }
                                velocityTracker = VelocityTracker.obtain();
                                velocityTracker.addMovement(event);
                                return true;

                            case MotionEvent.ACTION_MOVE:
                                if (expanding) return true;
                                if (velocityTracker != null) {
                                    velocityTracker.addMovement(event);
                                }
                                float dx = event.getRawX() - downRawX;
                                float dy = event.getRawY() - downRawY;
                                maxMoveDist = Math.max(maxMoveDist, (float) Math.hypot(dx, dy));
                                v.setPivotY(v.getHeight());
                                if (dy < 0f) {
                                    float ratio = Math.min(-dy, dp(themeContext, 64)) / Math.max(1f, expandMinDragPx);
                                    v.setScaleY(1f + Math.min(1f, ratio) * 0.24f);
                                } else {
                                    float ratio = Math.min(dy, dp(themeContext, 32)) / (float) dp(themeContext, 32);
                                    v.setScaleY(1f);
                                    v.setTranslationY(ratio * dp(themeContext, 10));
                                }
                                return true;

                            case MotionEvent.ACTION_UP:
                                float yVelocity = 0f;
                                if (velocityTracker != null) {
                                    velocityTracker.addMovement(event);
                                    velocityTracker.computeCurrentVelocity(1000);
                                    yVelocity = velocityTracker.getYVelocity();
                                    velocityTracker.recycle();
                                    velocityTracker = null;
                                }
                                if (expanding) return true;
                                float totalDy = event.getRawY() - downRawY;
                                if (maxMoveDist < touchSlop
                                        || totalDy <= -expandMinDragPx
                                        || (yVelocity <= -expandMinVelocityPx && totalDy < -touchSlop)) {
                                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                                    expandFromHandle(onExpand);
                                } else {
                                    resetStretch(v);
                                }
                                return true;

                            case MotionEvent.ACTION_CANCEL:
                                if (velocityTracker != null) {
                                    velocityTracker.recycle();
                                    velocityTracker = null;
                                }
                                if (!expanding) {
                                    resetStretch(v);
                                }
                                return true;

                            default:
                                return false;
                        }
                    }
                });

                // 不要给悬浮窗加 FLAG_BLUR_BEHIND：HyperOS 等 ROM 会把窗口级背景模糊铺满整块屏幕，
                // Peek 条弹出时整页背景都会被模糊掉。玻璃质感完全由半透明 MiuixOs4GlassDrawable 本体提供。

                wm.addView(root, params);
                root.post(() -> {
                    if (activeView != root || params.y <= 0) return;
                    int maxOffsetY = readMaxOffsetYPx(wm, root.getHeight());
                    if (params.y > maxOffsetY) {
                        params.y = Math.max(0, maxOffsetY);
                        try {
                            wm.updateViewLayout(root, params);
                        } catch (Exception ignored) {
                        }
                    }
                });
                activeWm = wm;
                activeView = root;
            } catch (Exception e) {
                Log.e(TAG, "Show minimized handle failed", e);
            }
        });
    }

    /** 从 Peek 条展开确认页：先移除当前悬浮条（避免移位后在半空残留），再拉起确认页从底部无缝滑入。 */
    private static void expandFromHandle(Runnable onExpand) {
        if (expanding) return;
        dismissImmediate();
        expanding = true;
        if (onExpand != null) {
            onExpand.run();
        }
    }

    public static void dismiss() {
        showGeneration.incrementAndGet();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissImmediate();
        } else {
            mainHandler.post(MinimizedAutoTrackHandle::dismissImmediate);
        }
    }

    private static void dismissImmediate() {
        expanding = false;
        if (activeWm != null && activeView != null) {
            activeView.animate().cancel();
            activeView.setScaleY(1f);
            activeView.setTranslationY(0f);
            try {
                activeWm.removeView(activeView);
            } catch (Exception ignored) {
            }
        }
        activeWm = null;
        activeView = null;
    }

    private static void resetStretch(View view) {
        view.setPivotY(view.getHeight());
        view.animate()
                .scaleY(1f)
                .translationY(0f)
                .setDuration(240)
                .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f))
                .start();
    }

    private static int readMaxOffsetYPx(WindowManager wm, int viewHeightPx) {
        try {
            int screenHeight;
            int statusBarTop = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowMetrics metrics = wm.getCurrentWindowMetrics();
                screenHeight = metrics.getBounds().height();
                statusBarTop = metrics.getWindowInsets().getInsets(WindowInsets.Type.statusBars()).top;
            } else {
                android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
                @SuppressWarnings("deprecation")
                android.view.Display display = wm.getDefaultDisplay();
                display.getRealMetrics(dm);
                screenHeight = dm.heightPixels;
                android.content.res.Resources res = android.content.res.Resources.getSystem();
                int id = res.getIdentifier("status_bar_height", "dimen", "android");
                if (id > 0) statusBarTop = res.getDimensionPixelSize(id);
            }
            return Math.max(0, screenHeight - statusBarTop - viewHeightPx);
        } catch (Exception ignored) {
            return Integer.MAX_VALUE / 4;
        }
    }

    private static int readBottomInset(WindowManager wm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics metrics = wm.getCurrentWindowMetrics();
            android.graphics.Insets insets = metrics.getWindowInsets().getInsets(
                    WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
            return insets.bottom;
        }
        return 0;
    }

    private static int dp(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }
}
