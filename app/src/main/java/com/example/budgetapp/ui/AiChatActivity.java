package com.example.budgetapp.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.ai.AiAccountingClient;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.ai.OcrExtractResult;
import com.example.budgetapp.ai.OfflineScreenshotRecognizer;
import com.example.budgetapp.ai.ScreenshotOcrHelper;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.recognition.RecognitionSettings;
import com.example.budgetapp.miuix.AiChatMessageKind;
import com.example.budgetapp.miuix.AiChatUiItem;
import com.example.budgetapp.miuix.AiDraftCardItem;
import com.example.budgetapp.miuix.MiuixAiChatCallbacks;
import com.example.budgetapp.miuix.MiuixAiChatEntry;
import com.example.budgetapp.miuix.MiuixAiChatState;
import com.example.budgetapp.miuix.MiuixOs4SystemBars;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.ScreenshotAutoSaveManager;
import com.example.budgetapp.util.TransferDiscountRules;
import com.example.budgetapp.viewmodel.FinanceViewModel;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AiChatActivity extends AppCompatActivity {
    /** 是否以底部弹窗（不进入全屏页面）的形式展示；由 AiChatDialogActivity 覆写为 true。 */
    protected boolean isDialogPresentation() {
        return false;
    }

    private static final int TYPE_AI_TEXT = 0;
    private static final int TYPE_MINE = 1;
    private static final int TYPE_AI_DRAFTS = 2;
    private static final int TYPE_AI_PRESETS = 3;

    private static final List<String> PRESET_QUESTIONS = java.util.Arrays.asList(
            "按当前节奏月底会超支吗？",
            "根据近三个月支出，给我一个下月预算草案",
            "本月哪些消费最容易省下来？",
            "对比上月消费变化及原因",
            "帮我找出最近的异常大额支出",
            "我的消费习惯有哪些特点？",
            "结合负债和目标给个理财建议"
    );

    private static final String SCREENSHOT_PROMPT = "请识别这张截图里的账单。";
    /** 旧版本欢迎语，仅用于过滤历史记录中残留的该条消息。 */
    private static final String LEGACY_WELCOME_MESSAGE = "可以直接记账（输入、语音或发支付截图），也可以直接向我查账、问预算和资产情况。";

    private final MiuixAiChatState chatState = new MiuixAiChatState();
    private boolean isRestoringHistory = false;

    // --- 内部录音专用的变量 ---
    private android.media.MediaRecorder mediaRecorder;
    private java.io.File currentAudioFile;
    private long recordStartTime;

    private final List<ChatMessage> chatMessages = new ArrayList<>();
    private final List<String[]> recentQaHistory = new ArrayList<>();
    private FinanceViewModel financeViewModel;
    private AiAccountingClient aiClient;
    private AiConfig aiConfig;
    private ScreenshotOcrHelper ocrHelper;
    private ScreenshotAutoSaveManager screenshotAutoSaveManager;
    private String currentScreenshotPath;
    // 刷新按钮状态：true 表示正在识别中，按钮应被禁用
    private volatile boolean isRefreshing = false;
    private final java.util.concurrent.atomic.AtomicLong imageDecodeSeq = new java.util.concurrent.atomic.AtomicLong();

    private ActivityResultLauncher<Intent> imagePickerLauncher;
    private ActivityResultLauncher<Intent> speechRecognizerLauncher;
    private ActivityResultLauncher<Intent> audioRecorderLauncher;
    private com.example.budgetapp.miuix.CardTransformController cardTransformController;
    private boolean isCardDismissing = false;

    public static void startFromBounds(Context context, com.example.budgetapp.miuix.CardSourceBounds bounds) {
        Intent intent = new Intent(context, AiChatActivity.class);
        context.startActivity(intent);
    }

    @Override
    public void finish() {
        if (cardTransformController != null && !isCardDismissing) {
            isCardDismissing = true;
            cardTransformController.dismiss();
            return;
        }
        super.finish();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupStatusBarImmersion();
        MiuixOs4SystemBars.apply(this);

        aiClient = new AiAccountingClient();
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        ocrHelper = new ScreenshotOcrHelper();
        screenshotAutoSaveManager = new ScreenshotAutoSaveManager(this);
        if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
            com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
        }

        setupLaunchers();
        updateClearHistoryButtonVisibility();

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        MiuixAiChatEntry.attach(this, financeViewModel, chatState, new MiuixAiChatCallbacks() {
            @Override
            public void onSendText(@NonNull String text) {
                removePresetQuestionsIfPresent();
                addMessage(ChatMessage.mine(text, null));
                processTextAccounting(text);
            }

            @Override
            public void onPickImage() {
                Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                imagePickerLauncher.launch(intent);
            }

            @Override
            public void onVoiceDown() {
                chatState.setRecordingVoice(true);
                chatState.setCancelingVoice(false);
                startInternalRecording();
            }

            @Override
            public void onVoiceMove(boolean canceling) {
                chatState.setCancelingVoice(canceling);
            }

            @Override
            public void onVoiceUp(boolean canceling) {
                chatState.setRecordingVoice(false);
                chatState.setCancelingVoice(false);
                if (canceling) {
                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(AiChatActivity.this, "已取消发送");
                }
                stopInternalRecording(canceling);
            }

            @Override
            public void onVoiceSheetStop() {
                if (systemSpeechRecognizer != null) {
                    try {
                        systemSpeechRecognizer.stopListening();
                    } catch (Throwable ignored) {}
                }
            }

            @Override
            public void onVoiceSheetCancel() {
                dismissSystemSpeechSheet();
            }

            @Override
            public void onPresetQuestionClick(@NonNull String question) {
                removePresetQuestionsIfPresent();
                addMessage(ChatMessage.mine(question, null));
                int statusIndex = addMessage(ChatMessage.aiText("正在查询本机账本..."));
                processTextAccounting(question, statusIndex, false);
            }

            @Override
            public void onRetryMessage(@NonNull AiChatUiItem item) {
                if (isRefreshing) return;
                int idx = chatState.getMessages().indexOf(item);
                if (idx >= 0 && idx < chatMessages.size()) {
                    ChatMessage msg = chatMessages.get(idx);
                    if (msg.image != null) {
                        processImageAccountingWithRetry(msg.image, msg);
                    } else if (msg.content != null && !msg.content.trim().isEmpty()) {
                        processTextAccountingWithRetry(msg.content.trim(), msg);
                    }
                }
            }

            @Override
            public void onClearHistoryConfirm() {
                com.example.budgetapp.ai.AiChatHistoryManager.clearHistory(AiChatActivity.this);
                chatMessages.clear();
                chatState.getMessages().clear();
                recentQaHistory.clear();
                if (AiConfig.isShowPresetQuestionsEnabled(AiChatActivity.this)) {
                    addMessage(ChatMessage.aiPresets(PRESET_QUESTIONS), false);
                }
                com.example.budgetapp.miuix.MiuixToastHelper.showShort(AiChatActivity.this, "已清空历史记录");
            }

            @Override
            public void onDraftSaved(@NonNull TransactionDraft draft) {
                addMessage(ChatMessage.aiText("这笔我已经帮你入账了。"), false);
            }
        }, isDialogPresentation());

        initInitialMessages();
        handleIncomingIntent(getIntent());
        if (!isDialogPresentation()) {
            com.example.budgetapp.miuix.MiuixCardViewTransformHelper.wrapActivityContent(
                    this,
                    controller -> cardTransformController = controller,
                    () -> {
                        isCardDismissing = true;
                        AiChatActivity.super.finish();
                    }
            );
        }
    }

    private void startInternalRecording() {
        if (!ensureTextReady()) return;
        
        // 【修改】：如果没有配置音频大模型，直接使用系统语音识别
        if (!aiConfig.isAudioReady()) {
            chatState.setRecordingVoice(false);
            chatState.setCancelingVoice(false);
            startSystemSpeechRecognition();
            return;
        }
        
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.RECORD_AUDIO}, 101);
            return;
        }

        try {
            // 在应用的缓存目录创建一个临时音频文件 (无需存储权限)
            // 使用 M4A 格式 (AAC 编码)，API 支持且质量好
            currentAudioFile = new java.io.File(getCacheDir(), "voice_record.m4a");
            mediaRecorder = new android.media.MediaRecorder();
            mediaRecorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            mediaRecorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            mediaRecorder.setAudioEncodingBitRate(128000); // 128 kbps
            mediaRecorder.setAudioSamplingRate(44100); // 44.1 kHz
            mediaRecorder.setOutputFile(currentAudioFile.getAbsolutePath());
            mediaRecorder.prepare();
            mediaRecorder.start();
            recordStartTime = System.currentTimeMillis();
            android.util.Log.d("AiChatActivity", "Recording started, file: " + currentAudioFile.getAbsolutePath());
        } catch (Exception e) {
            android.util.Log.e("AiChatActivity", "Failed to start recording", e);
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "麦克风被占用或无法录音");
            stopInternalRecording(true);
        }
    }

    private void stopInternalRecording(boolean isCancel) {
        if (mediaRecorder != null) {
            try {
                mediaRecorder.stop();
            } catch (RuntimeException e) {
                // 如果用户长按时间极短（如零点几秒），stop() 会抛出异常，这里捕获并当做取消处理
                isCancel = true;
            }
            mediaRecorder.release();
            mediaRecorder = null;

            if (!isCancel && currentAudioFile != null && currentAudioFile.exists()) {
                long duration = System.currentTimeMillis() - recordStartTime;
                if (duration < 1000) {
                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "说话时间太短");
                    currentAudioFile.delete();
                } else {
                    // 开始调用 AI 大模型进行转写
                    transcribeInternalAudio(currentAudioFile);
                }
            } else if (currentAudioFile != null && currentAudioFile.exists()) {
                currentAudioFile.delete(); // 用户取消或太短，直接删除临时文件
            }
        }
    }

    private android.speech.SpeechRecognizer systemSpeechRecognizer;

    private void startSystemSpeechRecognition() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(this,
                    new String[]{android.Manifest.permission.RECORD_AUDIO}, 101);
            return;
        }
        dismissSystemSpeechSheet();
        android.content.ComponentName component =
                com.example.budgetapp.util.SystemSpeechRecognitionHelper.resolveRecognitionComponent(this);
        if (component == null) {
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "当前设备没有可用的系统语音识别服务");
            return;
        }
        final android.speech.SpeechRecognizer r;
        try {
            r = android.speech.SpeechRecognizer.createSpeechRecognizer(this, component);
        } catch (Throwable t) {
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "系统语音识别服务启动失败");
            return;
        }
        if (r == null) {
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "系统语音识别服务启动失败");
            return;
        }
        systemSpeechRecognizer = r;
        chatState.setVoicePartialText("");
        chatState.setVoiceSpeechLevel(0f);
        chatState.setVoiceIsSpeechEnded(false);
        chatState.setShowVoiceListeningSheet(true);

        r.setRecognitionListener(new android.speech.RecognitionListener() {
            @Override public void onReadyForSpeech(android.os.Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {
                if (systemSpeechRecognizer == r) {
                    chatState.setVoiceSpeechLevel(Math.max(0f, rmsdB));
                }
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {
                if (systemSpeechRecognizer == r) {
                    chatState.setVoiceIsSpeechEnded(true);
                    chatState.setVoiceSpeechLevel(0f);
                }
            }
            @Override public void onError(int error) {
                if (systemSpeechRecognizer != r) return;
                String partial = chatState.getVoicePartialText().trim();
                dismissSystemSpeechSheet();
                if (error == android.speech.SpeechRecognizer.ERROR_NO_MATCH
                        || error == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    if (!partial.isEmpty()) {
                        addMessage(ChatMessage.mine(partial, null));
                        processTextAccounting(partial);
                    } else {
                        com.example.budgetapp.miuix.MiuixToastHelper.showShort(AiChatActivity.this, "没有听清，请重试");
                    }
                } else if (aiConfig.isAudioReady()) {
                    startAudioFallback("系统语音识别失败。");
                } else {
                    com.example.budgetapp.miuix.MiuixToastHelper.showLong(AiChatActivity.this, com.example.budgetapp.util.SystemSpeechRecognitionHelper.describeError(error));
                }
            }
            @Override public void onResults(android.os.Bundle results) {
                if (systemSpeechRecognizer != r) return;
                String text = extractFirstResult(results);
                dismissSystemSpeechSheet();
                if (!text.isEmpty()) {
                    addMessage(ChatMessage.mine(text, null));
                    processTextAccounting(text);
                } else {
                    com.example.budgetapp.miuix.MiuixToastHelper.showShort(AiChatActivity.this, "没有听清，请重试");
                }
            }
            @Override public void onPartialResults(android.os.Bundle partialResults) {
                if (systemSpeechRecognizer != r) return;
                String text = extractFirstResult(partialResults);
                if (!text.isEmpty()) {
                    chatState.setVoicePartialText(text);
                }
            }
            @Override public void onEvent(int eventType, android.os.Bundle params) {}
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try {
            r.startListening(intent);
        } catch (Throwable t) {
            dismissSystemSpeechSheet();
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "语音识别启动失败");
        }
    }

    private String extractFirstResult(android.os.Bundle bundle) {
        if (bundle == null) return "";
        ArrayList<String> list = bundle.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
        if (list == null || list.isEmpty() || list.get(0) == null) return "";
        return list.get(0).trim();
    }

    private void dismissSystemSpeechSheet() {
        chatState.setShowVoiceListeningSheet(false);
        chatState.setVoicePartialText("");
        chatState.setVoiceSpeechLevel(0f);
        chatState.setVoiceIsSpeechEnded(false);
        android.speech.SpeechRecognizer r = systemSpeechRecognizer;
        systemSpeechRecognizer = null;
        if (r != null) {
            try {
                r.destroy();
            } catch (Throwable ignored) {}
        }
    }

    private void transcribeInternalAudio(java.io.File file) {
        int statusIndex = addMessage(ChatMessage.aiText("正在转写语音..."));

        new Thread(() -> {
            try {
                // 读取录好的音频文件转化为字节
                java.io.FileInputStream fis = new java.io.FileInputStream(file);
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[1024];
                int len;
                while ((len = fis.read(b)) != -1) {
                    bos.write(b, 0, len);
                }
                byte[] audioBytes = bos.toByteArray();
                fis.close();

                // 添加日志：打印音频文件大小
                android.util.Log.d("AiChatActivity", "Audio file size: " + audioBytes.length + " bytes");

                file.delete(); // 内存读取完毕，清理磁盘临时文件

                // 提交给 AI 接口，使用 audio/m4a (M4A 格式，AAC 编码)
                String transcript = aiClient.transcribeAudio(audioBytes, "voice-input.m4a", "audio/m4a");
                runOnUiThread(() -> {
                    updateMessage(statusIndex, "正在为您生成账单...");
                    // 先不显示用户消息，等 AI 解析完成后再显示
                    processTextAccounting(transcript, statusIndex, true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> updateMessage(statusIndex, "语音转写失败：" + e.getMessage()));
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dismissSystemSpeechSheet();

        // 【删除旧的 mySpeechRecognizer 代码，换成释放 mediaRecorder】
        if (mediaRecorder != null) {
            try {
                // 如果页面意外销毁时还在录音，先停止它
                mediaRecorder.stop();
            } catch (RuntimeException e) {
                // 忽略未处于录制状态的报错
            }
            mediaRecorder.release();
            mediaRecorder = null;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void setupLaunchers() {
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            handleImageUri(uri);
                        }
                    }
                }
        );

        speechRecognizerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        ArrayList<String> results = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                        if (results != null && !results.isEmpty()) {
                            String text = results.get(0).trim();
                            if (!text.isEmpty()) {
                                addMessage(ChatMessage.mine(text, null));
                                processTextAccounting(text);
                                return;
                            }
                        }
                    }
                    startAudioFallback("系统语音识别失败。");
                }
        );

        audioRecorderLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            transcribeAudioUri(uri);
                        } else {
                            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "没有拿到录音文件。");
                        }
                    }
                }
        );
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        if (com.example.budgetapp.util.AppLock.isPasswordSet(this)
                && !com.example.budgetapp.MyApplication.isUnlocked) {
            return;
        }
        
        // 处理语音触发
        if (intent.getBooleanExtra("trigger_voice", false)) {
            // 延迟触发语音输入，等待界面完全加载
            runOnUiThread(() -> {
                if (!isFinishing()) {
                    chatState.setRecordingVoice(true);
                    chatState.setCancelingVoice(false);
                    startInternalRecording();
                }
            });
            return;
        }

        // 处理澎湃 OS 小爱未触发记账时的截图重定向（仅允许应用私有缓存/图片目录）
        String fallbackPath = intent.getStringExtra(com.example.budgetapp.xiaoai.XiaoAiHookConfig.EXTRA_SCREENSHOT_PATH);
        if (fallbackPath != null && !fallbackPath.trim().isEmpty()) {
            try {
                java.io.File file = new java.io.File(fallbackPath).getCanonicalFile();
                java.io.File cacheRoot = getCacheDir().getCanonicalFile();
                java.io.File picRoot = getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES);
                String path = file.getPath();
                boolean inCache = path.startsWith(cacheRoot.getPath() + java.io.File.separator);
                boolean inPics = picRoot != null && path.startsWith(picRoot.getCanonicalPath() + java.io.File.separator);
                if ((inCache || inPics) && file.exists()) {
                    handleImageUri(Uri.fromFile(file));
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        
        // 处理图片或纯文本分享
        String action = intent.getAction();
        String type = intent.getType();
        if (Intent.ACTION_SEND.equals(action) && type != null) {
            if (type.startsWith("image/")) {
                Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (uri != null) {
                    handleImageUri(uri);
                }
            } else if (type.startsWith("text/plain")) {
                CharSequence sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (sharedText != null && sharedText.toString().trim().length() > 0) {
                    processTextAccounting(sharedText.toString().trim());
                }
            }
        }
    }

    private void startAudioFallback(String message) {
        if (!ensureTextReady()) {
            return;
        }
        if (!aiConfig.isAudioReady()) {
            com.example.budgetapp.miuix.MiuixToastHelper.showLong(this, message + " 未配置音频模型；请确认系统语音输入已启用，或改用文本输入。");
            return;
        }
        com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, message + " 将改为录音转写。");
        Intent intent = new Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION);
        try {
            audioRecorderLauncher.launch(intent);
        } catch (Exception e) {
            com.example.budgetapp.miuix.MiuixToastHelper.showLong(this, "当前设备无法录音，请改用文本输入。");
        }
    }

    private void transcribeAudioUri(Uri uri) {
        int statusIndex = addMessage(ChatMessage.aiText("正在转写语音..."));
        new Thread(() -> {
            try {
                byte[] audioBytes = readBytes(uri);
                String mimeType = getContentResolver().getType(uri);
                if (mimeType == null || mimeType.isEmpty()) {
                    mimeType = "audio/*";
                }
                String transcript = aiClient.transcribeAudio(audioBytes, "voice-input", mimeType);
                runOnUiThread(() -> {
                    updateMessage(statusIndex, "音频模型已转成文字，正在解析账单...");
                    // 先不显示用户消息，等 AI 解析完成后再显示
                    processTextAccounting(transcript, statusIndex, true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> updateMessage(statusIndex, "语音转写失败：" + e.getMessage()));
            }
        }).start();
    }

    private void handleImageUri(Uri uri) {
        if (uri == null || !ensureScreenshotReady()) {
            return;
        }
        final Context appContext = getApplicationContext();
        final long seq = imageDecodeSeq.incrementAndGet();
        // 图片降采样解码 / 缩放 / 压缩 / 照片备份落盘均为重 IO，放到后台线程，避免在 onCreate 处理分享或截图重定向时卡主线程。
        new Thread(() -> {
            Bitmap rawBitmap = null;
            Bitmap scaledBitmap = null;
            final byte[] jpegBytes;
            final String savedPath;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                try (InputStream boundsStream = appContext.getContentResolver().openInputStream(uri)) {
                    if (boundsStream == null) {
                        postToastSafe("无法读取图片。");
                        return;
                    }
                    BitmapFactory.decodeStream(boundsStream, null, bounds);
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    postToastSafe("无法读取图片。");
                    return;
                }
                BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
                decodeOpts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 1080);
                try (InputStream inputStream = appContext.getContentResolver().openInputStream(uri)) {
                    if (inputStream == null) {
                        postToastSafe("无法读取图片。");
                        return;
                    }
                    rawBitmap = BitmapFactory.decodeStream(inputStream, null, decodeOpts);
                }
                if (rawBitmap == null) {
                    postToastSafe("无法读取图片。");
                    return;
                }
                scaledBitmap = scaleBitmap(rawBitmap, 1080);
                if (scaledBitmap != rawBitmap) {
                    safeRecycleBitmap(rawBitmap);
                    rawBitmap = null;
                }
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                if (!scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)) {
                    safeRecycleBitmap(scaledBitmap);
                    scaledBitmap = null;
                    postToastSafe("图片处理失败：无法压缩图片。");
                    return;
                }
                jpegBytes = outputStream.toByteArray();
                // 保存截图到照片备注目录（如果功能已启用）
                savedPath = screenshotAutoSaveManager.saveScreenshot(scaledBitmap);
            } catch (OutOfMemoryError oom) {
                safeRecycleBitmap(rawBitmap);
                safeRecycleBitmap(scaledBitmap);
                postToastSafe("图片处理失败：图片过大，内存不足");
                return;
            } catch (Exception e) {
                safeRecycleBitmap(rawBitmap);
                safeRecycleBitmap(scaledBitmap);
                final String detail = e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage());
                postToastSafe("图片处理失败：" + detail);
                return;
            }
            final Bitmap resultBitmap = scaledBitmap;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || seq != imageDecodeSeq.get()) {
                    safeRecycleBitmap(resultBitmap);
                    return;
                }
                currentScreenshotPath = savedPath;
                // 不再在聊天列表里回显用户截图和“请识别这张截图里的账单。”占位消息，
                // 收图后直接展示识别状态和结果卡片。
                removePresetQuestionsIfPresent();
                processImageAccounting(resultBitmap, jpegBytes, "image/jpeg");
            });
        }, "ai-chat-image-decode").start();
    }

    private void postToastSafe(String message) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(AiChatActivity.this, message);
        });
    }

    private static int calculateInSampleSize(int width, int height, int targetMaxSide) {
        int maxSide = Math.max(width, height);
        int inSampleSize = 1;
        while (maxSide / (inSampleSize * 2) >= targetMaxSide) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }

    private static void safeRecycleBitmap(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            try {
                bitmap.recycle();
            } catch (Throwable ignored) {
            }
        }
    }

    private void removePresetQuestionsIfPresent() {
        for (int i = chatMessages.size() - 1; i >= 0; i--) {
            if (chatMessages.get(i).kind == MessageKind.PRESETS) {
                chatMessages.remove(i);
                if (i < chatState.getMessages().size()) {
                    chatState.getMessages().remove(i);
                }
            }
        }
    }

    private void processTextAccounting(String text) {
        removePresetQuestionsIfPresent();
        if (com.example.budgetapp.ai.LocalLedgerContextBuilder.isQueryIntent(text)) {
            int statusIndex = addMessage(ChatMessage.aiText("正在查询本机账本..."));
            processLedgerQuery(text, statusIndex, false);
            return;
        }
        int statusIndex = addMessage(ChatMessage.aiText("正在解析账单..."));
        processTextAccounting(text, statusIndex, false);
    }

    private void processTextAccounting(String text, int statusIndex, boolean showUserMessage) {
        removePresetQuestionsIfPresent();
        if (com.example.budgetapp.ai.LocalLedgerContextBuilder.isQueryIntent(text)) {
            updateMessage(statusIndex, "正在查询本机账本...");
            processLedgerQuery(text, statusIndex, showUserMessage);
            return;
        }
        if (!ensureTextReady()) {
            updateMessage(statusIndex, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。");
            return;
        }
        isRefreshing = true;
        notifyRefreshStateChanged();
        new Thread(() -> {
            try {
                List<TransactionDraft> drafts = aiClient.parseText(this, text);
                List<AssetAccount> assets = loadAccountingAssets();
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    removeMessage(statusIndex);
                    // 如果需要显示用户消息，先显示用户消息
                    if (showUserMessage) {
                        addMessage(ChatMessage.mine(text, null));
                    }
                    addDraftCardsReply(drafts, assets, "我先帮你整理成卡片了。确认没问题就直接保存，要改也可以在卡片里改。");
                });
            } catch (Exception e) {
                List<TransactionDraft> fallbackDrafts = com.example.budgetapp.ai.LocalReceiptParser.parse(this, text);
                if (fallbackDrafts != null && !fallbackDrafts.isEmpty()) {
                    List<AssetAccount> assets = loadAccountingAssets();
                    runOnUiThread(() -> {
                        isRefreshing = false;
                        notifyRefreshStateChanged();
                        removeMessage(statusIndex);
                        if (showUserMessage) {
                            addMessage(ChatMessage.mine(text, null));
                        }
                        addDraftCardsReply(fallbackDrafts, assets, "在线 AI 暂时不可用，已用本地规则提取草稿，请确认分类后保存。");
                    });
                    return;
                }
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    // 如果出错也要显示用户消息
                    if (showUserMessage) {
                        addMessage(ChatMessage.mine(text, null));
                    }
                    updateMessage(statusIndex, "文本记账失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void processLedgerQuery(String question, int statusIndex, boolean showUserMessage) {
        if (!ensureTextReady()) {
            updateMessage(statusIndex, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。");
            return;
        }
        isRefreshing = true;
        notifyRefreshStateChanged();
        List<String[]> historySnapshot = new ArrayList<>(recentQaHistory);
        new Thread(() -> {
            try {
                String ledgerContext = com.example.budgetapp.ai.LocalLedgerContextBuilder.buildContextForQuestion(this, question);
                List<String[]> queryHistory = com.example.budgetapp.ai.LocalLedgerContextBuilder
                        .isBudgetPlanningIntent(question)
                        ? java.util.Collections.emptyList() : historySnapshot;
                String answer = aiClient.answerLedgerQuestion(this, question, ledgerContext, queryHistory);
                if (answer == null || answer.trim().isEmpty()) {
                    answer = "暂时没有查询到相关结果，请换个问法试试。";
                }
                final String finalAnswer = answer.trim();
                final String historyAnswer = com.example.budgetapp.miuix.AiChatChartParser.stripChartBlocks(finalAnswer);
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    recentQaHistory.add(new String[]{question, historyAnswer});
                    while (recentQaHistory.size() > 4) {
                        recentQaHistory.remove(0);
                    }
                    if (showUserMessage) {
                        removeMessage(statusIndex);
                        addMessage(ChatMessage.mine(question, null));
                        addMessage(ChatMessage.aiText(finalAnswer));
                    } else {
                        updateMessage(statusIndex, finalAnswer);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    if (showUserMessage) {
                        addMessage(ChatMessage.mine(question, null));
                    }
                    updateMessage(statusIndex, "查账失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void processTextAccountingWithRetry(String text, ChatMessage originalMessage) {
        if (com.example.budgetapp.ai.LocalLedgerContextBuilder.isQueryIntent(text)) {
            int statusIndex = addMessage(ChatMessage.aiText("正在重新查询本机账本..."));
            processLedgerQuery(text, statusIndex, false);
            return;
        }
        isRefreshing = true;
        notifyRefreshStateChanged();

        int statusIndex = addMessage(ChatMessage.aiText("正在重新解析账单..."));

        new Thread(() -> {
            try {
                List<TransactionDraft> drafts = aiClient.parseText(this, text);
                List<AssetAccount> assets = loadAccountingAssets();
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    removeMessage(statusIndex);
                    addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    updateMessage(statusIndex, "文本记账失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void processImageAccountingWithRetry(Bitmap bitmap, ChatMessage originalMessage) {
        isRefreshing = true;
        notifyRefreshStateChanged();

        int statusIndex = addMessage(ChatMessage.aiText("正在重新识别截图..."));

        new Thread(() -> {
            try {
                if (RecognitionSettings.isOffline(this)) {
                    runOnUiThread(() -> updateMessage(statusIndex, "正在用离线模式重新识别..."));
                    recognizeOfflineScreenshot(bitmap, statusIndex, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                    return;
                }
                // 重新处理图片数据
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                scaleBitmap(bitmap, 1080).compress(Bitmap.CompressFormat.JPEG, 80, outputStream);
                byte[] imageBytes = outputStream.toByteArray();

                // 趁视觉/OCR网络请求耗时期间并行预热本地向量模型，确保返回后即可零延迟推理
                if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                    com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
                }

                // ================= 优先级 1：优先尝试视觉模型 =================
                if (aiConfig.isVisionReady()) {
                    runOnUiThread(() -> updateMessage(statusIndex, "正在用视觉模型重新识别..."));
                    try {
                        List<TransactionDraft> drafts = aiClient.parseVisionImage(this, "请提取截图里的记账信息。", imageBytes, "image/jpeg");
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            removeMessage(statusIndex);
                            addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                        });
                        return;
                    } catch (Exception visionError) {
                        runOnUiThread(() -> updateMessage(statusIndex, "视觉模型重新识别失败，尝试用 OCR + 文本模型兜底..."));
                    }
                }

                // ================= 优先级 2：降级尝试 OCR + 文本模型 =================
                if (aiConfig.isTextReady()) {
                    OcrExtractResult ocrResult = ocrHelper.extract(this, bitmap);
                    if (ocrResult.hasText()) {
                        runOnUiThread(() -> updateMessage(statusIndex, "OCR 已提取文字，正在重新生成账单..."));
                        List<TransactionDraft> drafts = aiClient.parseText(this, ocrResult.buildPrompt());
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            removeMessage(statusIndex);
                            addDraftCardsReply(drafts, assets, "重新识别完成了，这些是新的账单卡片。确认没问题就直接保存。");
                        });
                    } else {
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            updateMessage(statusIndex, "重新识别失败：未能提取到文字。");
                        });
                    }
                } else {
                    runOnUiThread(() -> updateMessage(statusIndex, "在线模型不可用，已自动切换为离线识别..."));
                    recognizeOfflineScreenshot(bitmap, statusIndex, "在线模型不可用，已改用离线识别。这些是新的账单卡片，确认没问题就直接保存。");
                }
            } catch (Exception e) {
                if (e instanceof com.example.budgetapp.pack.FeaturePackManager.PackNotReadyException) {
                    handleFeaturePackNotReady(statusIndex, "重新识别需要 OCR 组件，正在打开下载页面…");
                    return;
                }
                runOnUiThread(() -> {
                    isRefreshing = false;
                    notifyRefreshStateChanged();
                    updateMessage(statusIndex, "重新识别失败：" + e.getMessage());
                });
            }
        }).start();
    }
    private void notifyRefreshStateChanged() {
        chatState.setRefreshing(isRefreshing);
    }

    private void handleFeaturePackNotReady(int statusIndex, String message) {
        runOnUiThread(() -> {
            isRefreshing = false;
            notifyRefreshStateChanged();
            boolean updateAvailable = com.example.budgetapp.pack.FeaturePackManager
                    .isUpdateAvailable(this, com.example.budgetapp.pack.FeaturePackManager.Pack.OCR);
            updateMessage(statusIndex, updateAvailable
                    ? "OCR 组件有新版本可用，请前往组件页点击更新（不会自动下载）。"
                    : message);
            com.example.budgetapp.pack.FeaturePackActivity.start(
                    AiChatActivity.this,
                    com.example.budgetapp.pack.FeaturePackManager.Pack.OCR,
                    !updateAvailable
            );
        });
    }

    /**
     * 截图记账分类策略：先通过本地向量模型判断分类，
     * 仅当向量模型未开启、未就绪或置信度低于阈值（predict 返回 null）时，保留 AI 的分类判断。
     * 必须在后台线程调用。
     */
    private void applyVectorCategoryFirst(List<TransactionDraft> drafts) {
        if (drafts == null || drafts.isEmpty()) return;
        if (!com.example.budgetapp.vector.VectorConfig.isEnabled(this)) return;

        boolean subEnabled = CategoryManager.isSubCategoryEnabled(this);
        List<String> expenseCats = CategoryManager.getExpenseCategoriesForCurrentLedger(this);
        List<String> incomeCats = CategoryManager.getIncomeCategoriesForCurrentLedger(this);

        for (TransactionDraft draft : drafts) {
            if (draft == null || draft.isTransfer || draft.userRuleApplied
                    || (draft.type != 0 && draft.type != 1)) {
                continue;
            }
            String queryText = draft.note != null ? draft.note.trim() : "";
            if (queryText.isEmpty()) {
                continue;
            }
            try {
                com.example.budgetapp.vector.CategoryPredictor.Prediction pred =
                        com.example.budgetapp.vector.CategoryPredictor.predict(this, queryText, draft.type);
                if (pred == null || pred.source != 0 || pred.category == null || pred.category.isEmpty()) {
                    // 置信度低或未命中：回退使用 AI 给出的分类
                    android.util.Log.d("AiChatActivity",
                            "Screenshot vector low-confidence/miss for [" + queryText + "], fallback to AI: "
                                    + draft.category + "/" + draft.subCategory);
                    continue;
                }

                List<String> validParents = (draft.type == 1) ? incomeCats : expenseCats;
                if (validParents == null || !validParents.contains(pred.category)) {
                    continue;
                }

                String aiCat = draft.category;
                String aiSub = draft.subCategory;
                draft.category = pred.category;
                draft.categoryFallback = false;

                if (subEnabled) {
                    List<String> validSubs = CategoryManager.getSubCategoriesForCurrentLedger(this, pred.category);
                    if (pred.subCategory != null && !pred.subCategory.isEmpty()
                            && validSubs != null && validSubs.contains(pred.subCategory)) {
                        // 向量模型对二级分类也有高置信度命中
                        draft.subCategory = pred.subCategory;
                    } else if (pred.category.equals(aiCat)
                            && aiSub != null && !aiSub.isEmpty()
                            && validSubs != null && validSubs.contains(aiSub)) {
                        // 一级分类与 AI 一致且向量二级未达阈值时，保留 AI 细分的有效二级分类
                        draft.subCategory = aiSub;
                    } else {
                        draft.subCategory = "";
                    }
                } else {
                    draft.subCategory = "";
                }

                android.util.Log.i("AiChatActivity",
                        "Screenshot vector hit for [" + queryText + "]: " + pred
                                + " (AI was: " + aiCat + "/" + aiSub + ")");
            } catch (Throwable t) {
                android.util.Log.w("AiChatActivity", "Vector classify failed, keep AI category", t);
            }
        }
    }

    private void processImageAccounting(Bitmap bitmap, byte[] imageBytes, String mimeType) {
        int statusIndex = addMessage(ChatMessage.aiText("正在识别截图..."));
        isRefreshing = true;
        notifyRefreshStateChanged();
        new Thread(() -> {
            if (RecognitionSettings.isOffline(this)) {
                runOnUiThread(() -> updateMessage(statusIndex, "正在用离线模式识别截图..."));
                recognizeOfflineScreenshot(bitmap, statusIndex, "截图已经通过离线识别整理好了。下面这些卡片可以直接保存，也可以继续修改。");
                return;
            }
            // 趁视觉/OCR网络请求耗时期间并行预热本地向量模型，确保返回后即可零延迟推理
            if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
            }

            // ================= 优先级 1：优先使用视觉模型 =================
            if (aiConfig.isVisionReady()) {
                runOnUiThread(() -> updateMessage(statusIndex, "正在用视觉模型识别截图..."));
                try {
                    List<TransactionDraft> drafts = aiClient.parseVisionImage(this, "请提取截图里的记账信息。", imageBytes, mimeType);
                    applyVectorCategoryFirst(drafts);
                    List<AssetAccount> assets = loadAccountingAssets();
                    runOnUiThread(() -> {
                        isRefreshing = false;
                        notifyRefreshStateChanged();
                        removeMessage(statusIndex);
                        addDraftCardsReply(drafts, assets, "截图我已经整理好了。下面这些卡片可以直接保存，也可以继续修改。");
                    });
                    return;
                } catch (Exception visionError) {
                    // 视觉模型调用失败，尝试降级到 OCR + 文本模型
                    runOnUiThread(() -> updateMessage(statusIndex, "视觉模型识别失败，尝试用 OCR + 文本模型降级识别..."));
                }
            }

            // ================= 优先级 2：降级使用 OCR + 文本模型 =================
            if (aiConfig.isTextReady()) {
                runOnUiThread(() -> updateMessage(statusIndex, "正在用 OCR 提取文字..."));
                try {
                    OcrExtractResult ocrResult = ocrHelper.extract(this, bitmap);
                    if (ocrResult.hasText()) {
                        runOnUiThread(() -> updateMessage(statusIndex, "OCR 已提取文字，正在用文本模型生成账单..."));
                        List<TransactionDraft> drafts = aiClient.parseText(this, ocrResult.buildPrompt());
                        applyVectorCategoryFirst(drafts);
                        List<AssetAccount> assets = loadAccountingAssets();
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            removeMessage(statusIndex);
                            addDraftCardsReply(drafts, assets, "截图我已经整理好了。下面这些卡片可以直接保存，也可以继续修改。");
                        });
                    } else {
                        runOnUiThread(() -> {
                            isRefreshing = false;
                            notifyRefreshStateChanged();
                            updateMessage(statusIndex, "识别失败：OCR 未提取到有效文字，且视觉模型不可用或识别失败。");
                        });
                    }
                } catch (Exception textError) {
                    if (textError instanceof com.example.budgetapp.pack.FeaturePackManager.PackNotReadyException) {
                        handleFeaturePackNotReady(statusIndex, "OCR 识别组件未下载，正在打开下载页面…");
                        return;
                    }
                    runOnUiThread(() -> {
                        isRefreshing = false;
                        notifyRefreshStateChanged();
                        updateMessage(statusIndex, "识别失败：" + textError.getMessage());
                    });
                }
            } else {
                runOnUiThread(() -> updateMessage(statusIndex, "未配置在线视觉/文本模型，已自动切换为离线识别..."));
                recognizeOfflineScreenshot(bitmap, statusIndex, "未配置在线模型，已改用离线识别。下面这些卡片可以直接保存，也可以继续修改。");
            }
        }).start();
    }

    /**
     * 离线识别统一出口：PP-OCRv6 Small 本地 ONNX OCR 取字（ML Kit 兜底）+ 本地账单解析，全流程不联网。
     * 调用方必须已经在后台线程。
     */
    private void recognizeOfflineScreenshot(Bitmap bitmap, int statusIndex, String intro) {
        OfflineScreenshotRecognizer.Outcome outcome = OfflineScreenshotRecognizer.recognizeBlocking(this, bitmap);
        List<AssetAccount> assets = loadAccountingAssets();
        runOnUiThread(() -> {
            isRefreshing = false;
            notifyRefreshStateChanged();
            if (outcome.drafts == null || outcome.drafts.isEmpty()) {
                String reason = outcome.error != null ? outcome.error : "未识别到有效账单，请换一张截图重试。";
                updateMessage(statusIndex, reason);
                return;
            }
            removeMessage(statusIndex);
            String detail = intro + "\n识别引擎：" + outcome.engineLabel + " · " + outcome.elapsedMs + " ms";
            addDraftCardsReply(outcome.drafts, assets, detail);
        });
    }

    private void fallbackToVisionOrFail(int statusIndex, byte[] imageBytes, String mimeType, String fallbackReason) {
    }
    private boolean ensureTextReady() {
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        if (aiConfig.isEnabledAndReady()) {
            return true;
        }
        com.example.budgetapp.miuix.MiuixToastHelper.showLong(this, "请先在设置里启用 AI，并至少配置 Base URL、API Key、文本模型。");
        return false;
    }

    private boolean ensureScreenshotReady() {
        aiConfig = AiConfig.load(this);
        aiClient.setConfig(aiConfig);
        if (RecognitionSettings.isOffline(this)) {
            return true;
        }
        if (aiConfig.enabled && aiConfig.hasAnyScreenshotSupport()) {
            return true;
        }
        com.example.budgetapp.miuix.MiuixToastHelper.showLong(this, "在线识别需要先启用 AI 并配置模型；可在「设置 → 识别方式」中切换为离线识别。");
        return false;
    }

    private List<AssetAccount> loadAccountingAssets() {
        List<AssetAccount> rawAssets = AppDatabase.getDatabase(this).assetAccountDao().getAllAssetsSync();
        List<AssetAccount> assets = new ArrayList<>();
        if (rawAssets != null) {
            for (AssetAccount asset : rawAssets) {
                if (asset != null && (asset.type == 0 || asset.type == 1 || asset.type == 2)) {
                    assets.add(asset);
                }
            }
        }
        return assets;
    }

    /**
     * 所有 AI 文本/图片/语音草稿统一交给 AutoAccountingEngine：
     * 高置信直接入账；中低置信/特殊流转/大额直接跳过，不写入账本也不进入待确认队列。
     */
    private void addDraftCardsReply(List<TransactionDraft> drafts, List<AssetAccount> assets, String intro) {
        if (drafts == null || drafts.isEmpty()) {
            addMessage(ChatMessage.aiText("没有识别到可入账的账单。"));
            return;
        }
        if (currentScreenshotPath != null && !currentScreenshotPath.isEmpty()) {
            for (TransactionDraft draft : drafts) {
                if (draft != null) draft.photoPath = currentScreenshotPath;
            }
        }
        // 保留既有 AA 账本接管：开启接管的 AA 账本只接收支出草稿，仍走统一引擎的置信度门控。
        try {
            long aaTakeoverLedgerId = com.example.budgetapp.aa.AaQuickRecordHelper
                    .resolveActiveTakeoverLedgerIdSync(getApplicationContext());
            if (aaTakeoverLedgerId > 0L) {
                for (TransactionDraft draft : drafts) {
                    if (draft != null && !draft.isTransfer && draft.type == 0 && !draft.excludeFromStats) {
                        draft.ledgerId = aaTakeoverLedgerId;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        com.example.budgetapp.automation.AutoAccountingEngine.Request req =
                new com.example.budgetapp.automation.AutoAccountingEngine.Request();
        req.sourceKind = com.example.budgetapp.automation.AutoAccountingEngine.SOURCE_SHARED_IMAGE;
        req.allowAiClassification = true;
        req.sourceName = "AI 对话记账";
        req.appName = "AI 记账";
        req.realtime = false;
        req.photoPath = currentScreenshotPath == null ? "" : currentScreenshotPath;
        req.receivedAt = System.currentTimeMillis();
        currentScreenshotPath = null;
        com.example.budgetapp.automation.AutoAccountingEngine.processDraftsAsync(
                getApplicationContext(), req, drafts,
                results -> runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    int posted = 0, ignored = 0;
                    List<DraftCardModel> pendingCards = new ArrayList<>();
                    List<String> reasons = new ArrayList<>();
                    if (results != null) {
                        for (int i = 0; i < results.size(); i++) {
                            com.example.budgetapp.automation.AutoAccountingEngine.Result r = results.get(i);
                            if (r == null) continue;
                            if ("AUTO_POSTED".equals(r.action)) {
                                posted++;
                            } else {
                                ignored++;
                                String reasonText = (r.reason != null && !r.reason.trim().isEmpty())
                                        ? r.reason.trim()
                                        : (r.action != null && !r.action.trim().isEmpty() ? r.action.trim() : "未入账");
                                if (!reasons.contains(reasonText)) {
                                    reasons.add(reasonText);
                                }
                                if (i < drafts.size() && drafts.get(i) != null) {
                                    pendingCards.add(new DraftCardModel(drafts.get(i)));
                                }
                            }
                        }
                    }
                    StringBuilder msg = new StringBuilder();
                    if (posted > 0) msg.append("已自动入账 ").append(posted).append(" 笔");
                    if (ignored > 0) {
                        if (msg.length() > 0) msg.append("，");
                        msg.append(ignored).append(" 笔未入账或需手动记录");
                        if (!reasons.isEmpty()) {
                            msg.append("（").append(android.text.TextUtils.join("；", reasons)).append("）");
                        }
                    }
                    if (msg.length() == 0) msg.append("未写入账本。");
                    if (!pendingCards.isEmpty()) {
                        addMessage(ChatMessage.aiDrafts(msg.toString(), pendingCards, assets));
                    } else {
                        addMessage(ChatMessage.aiText(msg.toString()));
                    }
                }));
    }

    private void setupStatusBarImmersion() {
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(true);
        }
    }

    private AiChatUiItem toUiItem(ChatMessage message) {
        AiChatMessageKind kind = AiChatMessageKind.TEXT;
        if (message.kind == MessageKind.DRAFTS) {
            kind = AiChatMessageKind.DRAFTS;
        } else if (message.kind == MessageKind.PRESETS) {
            kind = AiChatMessageKind.PRESETS;
        }
        List<AiDraftCardItem> uiDrafts = new ArrayList<>();
        if (message.draftCards != null) {
            for (DraftCardModel model : message.draftCards) {
                uiDrafts.add(new AiDraftCardItem(model.draft, model.saved));
            }
        }
        return new AiChatUiItem(
                chatState.nextMessageId(),
                message.isMine,
                kind,
                message.content != null ? message.content : "",
                message.image,
                uiDrafts,
                message.assets != null ? message.assets : new ArrayList<>(),
                message.presetQuestions != null ? message.presetQuestions : new ArrayList<>(),
                message.canRetry
        );
    }

    private int addMessage(ChatMessage message) {
        return addMessage(message, true);
    }

    private int addMessage(ChatMessage message, boolean autoScroll) {
        if (message.isMine) {
            removePresetQuestionsIfPresent();
        }
        chatMessages.add(message);
        chatState.getMessages().add(toUiItem(message));
        int index = chatMessages.size() - 1;
        if (autoScroll) {
            chatState.setScrollTick(chatState.getScrollTick() + 1);
        }
        persistChatHistoryIfEnabled();
        return index;
    }

    private void updateMessage(int index, String newText) {
        if (index >= 0 && index < chatMessages.size()) {
            chatMessages.get(index).content = newText;
            if (index < chatState.getMessages().size()) {
                chatState.getMessages().get(index).setContent(newText);
            }
            chatState.setScrollTick(chatState.getScrollTick() + 1);
            persistChatHistoryIfEnabled();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        aiConfig = AiConfig.load(this);
        if (aiClient != null) {
            aiClient.setConfig(aiConfig);
        }
        updateClearHistoryButtonVisibility();
    }

    private void updateClearHistoryButtonVisibility() {
        boolean enabled = com.example.budgetapp.ai.AiChatHistoryManager.isSaveHistoryEnabled(this);
        chatState.setSaveHistoryEnabled(enabled);
    }

    private void initInitialMessages() {
        isRestoringHistory = true;
        try {
            List<com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem> saved =
                    com.example.budgetapp.ai.AiChatHistoryManager.loadMessages(this);
            if (!saved.isEmpty()) {
                String lastUserQ = null;
                for (com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem item : saved) {
                    String text = item.content != null ? item.content.trim() : "";
                    // 过滤旧版本遗留的欢迎语和截图占位消息，避免重新打开时又出现
                    if (!item.isMine && LEGACY_WELCOME_MESSAGE.equals(text)) continue;
                    if (item.isMine && SCREENSHOT_PROMPT.equals(text)) continue;
                    if (item.isMine) {
                        addMessage(ChatMessage.mine(item.content, null), false);
                        lastUserQ = item.content;
                    } else {
                        addMessage(ChatMessage.aiText(item.content), false);
                        if (lastUserQ != null) {
                            recentQaHistory.add(new String[]{lastUserQ, com.example.budgetapp.miuix.AiChatChartParser.stripChartBlocks(item.content)});
                            while (recentQaHistory.size() > 4) {
                                recentQaHistory.remove(0);
                            }
                            lastUserQ = null;
                        }
                    }
                }
                if (!chatMessages.isEmpty()) {
                    chatState.setScrollTick(chatState.getScrollTick() + 1);
                }
            }
            if (chatMessages.isEmpty() && AiConfig.isShowPresetQuestionsEnabled(this)) {
                addMessage(ChatMessage.aiPresets(PRESET_QUESTIONS), false);
            }
        } finally {
            isRestoringHistory = false;
        }
    }

    private void persistChatHistoryIfEnabled() {
        if (isRestoringHistory || !com.example.budgetapp.ai.AiChatHistoryManager.isSaveHistoryEnabled(this)) {
            return;
        }
        List<com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem> toSave = new ArrayList<>();
        for (int i = 0; i < chatMessages.size(); i++) {
            ChatMessage m = chatMessages.get(i);
            if (m.kind == MessageKind.PRESETS || m.kind == MessageKind.DRAFTS) continue;
            String text = m.content != null ? m.content.trim() : "";
            if (text.isEmpty()) continue;
            if (LEGACY_WELCOME_MESSAGE.equals(text)) continue;
            if (m.isMine && SCREENSHOT_PROMPT.equals(text)) continue;
            if (!m.isMine && text.startsWith("正在")) continue;
            toSave.add(new com.example.budgetapp.ai.AiChatHistoryManager.HistoryItem(m.isMine, text));
        }
        com.example.budgetapp.ai.AiChatHistoryManager.saveMessagesAsync(this, toSave);
    }

    private void confirmClearChatHistory() {
        Runnable doClear = () -> {
            com.example.budgetapp.ai.AiChatHistoryManager.clearHistory(this);
            recentQaHistory.clear();
            chatMessages.clear();
            chatState.setScrollTick(chatState.getScrollTick() + 1);
            isRestoringHistory = true;
            try {
                if (AiConfig.isShowPresetQuestionsEnabled(this)) {
                    addMessage(ChatMessage.aiPresets(PRESET_QUESTIONS), false);
                }
            } finally {
                isRestoringHistory = false;
            }
            com.example.budgetapp.miuix.MiuixToastHelper.showShort(this, "已删除对话历史记录");
        };

                    com.example.budgetapp.miuix.MiuixDialogHelper.showConfirmDialog(
                    this,
                    "删除历史记录",
                    "确定要清空所有已保存的 AI 对话记录吗？",
                    "删除",
                    "取消",
                    true,
                    doClear
            );
    }

    private void removeMessage(int index) {
        if (index >= 0 && index < chatMessages.size()) {
            chatMessages.remove(index);
            if (index < chatState.getMessages().size()) {
                chatState.getMessages().remove(index);
            }
        }
    }

    private byte[] readBytes(Uri uri) throws Exception {
        try (InputStream inputStream = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            if (inputStream == null) {
                throw new IllegalArgumentException("无法读取文件。");
            }
            byte[] buffer = new byte[4096];
            int length;
            while ((length = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, length);
            }
            return outputStream.toByteArray();
        }
    }

    private Bitmap scaleBitmap(Bitmap bitmap, int maxSize) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        float scale = Math.min((float) maxSize / width, (float) maxSize / height);
        if (scale >= 1f) {
            return bitmap;
        }
        return Bitmap.createScaledBitmap(bitmap, Math.round(width * scale), Math.round(height * scale), true);
    }

    private static class ChatMessage {
        final boolean isMine;
        final MessageKind kind;
        String content;
        final Bitmap image;
        final List<DraftCardModel> draftCards;
        final List<AssetAccount> assets;
        final List<String> presetQuestions;
        boolean canRetry;  // 是否可以重新识别

        private ChatMessage(boolean isMine, MessageKind kind, String content, Bitmap image, List<DraftCardModel> draftCards, List<AssetAccount> assets, List<String> presetQuestions) {
            this.isMine = isMine;
            this.kind = kind;
            this.content = content;
            this.image = image;
            this.draftCards = draftCards == null ? new ArrayList<>() : draftCards;
            this.assets = assets == null ? new ArrayList<>() : assets;
            this.presetQuestions = presetQuestions == null ? new ArrayList<>() : presetQuestions;
            this.canRetry = false;
        }

        static ChatMessage mine(String content, Bitmap image) {
            ChatMessage msg = new ChatMessage(true, MessageKind.TEXT, content, image, null, null, null);
            msg.canRetry = true;
            return msg;
        }

        static ChatMessage aiText(String content) {
            ChatMessage msg = new ChatMessage(false, MessageKind.TEXT, content, null, null, null, null);
            msg.canRetry = false;
            return msg;
        }

        static ChatMessage aiDrafts(String content, List<DraftCardModel> draftCards, List<AssetAccount> assets) {
            ChatMessage msg = new ChatMessage(false, MessageKind.DRAFTS, content, null, draftCards, assets, null);
            msg.canRetry = false;
            return msg;
        }

        static ChatMessage aiPresets(List<String> questions) {
            return new ChatMessage(false, MessageKind.PRESETS, "", null, null, null, questions);
        }
    }

    private static class DraftCardModel {
        TransactionDraft draft;
        boolean saved;
        boolean editing;

        DraftCardModel(TransactionDraft draft) {
            this.draft = draft;
        }
    }

    private enum MessageKind {
        TEXT,
        DRAFTS,
        PRESETS
    }

    private abstract static class SimpleItemSelectedListener implements AdapterView.OnItemSelectedListener {
        @Override
        public void onNothingSelected(AdapterView<?> parent) {
        }

        @Override
        public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
            onItemSelected(position);
        }

        public abstract void onItemSelected(int position);
    }
}
