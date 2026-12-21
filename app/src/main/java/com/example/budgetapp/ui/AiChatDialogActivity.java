package com.example.budgetapp.ui;

import android.content.Context;
import android.content.Intent;

/**
 * AI 记账弹窗：半透明浮层 Activity，复用 {@link AiChatActivity} 的全部业务逻辑，
 * 仅切换为底部弹窗样式（圆角卡片 + 遮罩 + 下滑关闭），不进入全屏页面，减少打扰。
 * 在 AndroidManifest 中配置为透明主题与独立 taskAffinity，关闭后直接回到原应用/原页面。
 */
public class AiChatDialogActivity extends AiChatActivity {

    /** 应用内入口：以弹窗形式打开 AI 记账助手，不离开当前页面。 */
    public static void launch(Context context) {
        launch(context, false);
    }

    /**
     * 应用内入口：triggerVoice=true 时打开后直接进入语音输入。
     * 复用 {@link AiChatActivity} 的 handleIncomingIntent("trigger_voice") 链路。
     */
    public static void launch(Context context, boolean triggerVoice) {
        if (context == null) return;
        Intent intent = new Intent(context, AiChatDialogActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (triggerVoice) {
            intent.putExtra("trigger_voice", true);
        }
        context.startActivity(intent);
    }

    @Override
    protected boolean isDialogPresentation() {
        return true;
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
