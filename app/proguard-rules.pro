# ---------------------------------------------------------------------------
# Release 去除调试/冗余日志：Log.v / Log.d 直接剔除（避免把请求响应、路径等调试信息留在正式包）；
# Log.i / Log.w / Log.e 保留，供自动记账日志与崩溃排查使用。
# ---------------------------------------------------------------------------
-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
}

# ---------------------------------------------------------------------------
# Gson：BackupData 与 AA 同步 payload 通过反射读写字段，保留字段名避免 JSON 不兼容。
# ---------------------------------------------------------------------------
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses,EnclosingMethod

# Gson TypeToken：匿名 TypeToken 子类若被 R8 合并/裁剪会丢失泛型签名，
# 运行时抛 IllegalStateException: TypeToken must be created with a type argument。
# 涉及 AaSplitCalculator、ExternalImportHelper 等。
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }

-keep class com.example.budgetapp.BackupData { *; }
-keep class com.example.budgetapp.BackupData$* { *; }
-keepclassmembers class com.example.budgetapp.database.** { <fields>; }
-keep class com.example.budgetapp.aa.AaSyncEngine$* { *; }
-keep class com.example.budgetapp.util.ExternalImportHelper$ExternalRecord { *; }
-keep class com.example.budgetapp.util.autotrack.AutoTrackConfirmItem { *; }

# ---------------------------------------------------------------------------
# LSPosed / libxposed API 102 入口由 META-INF/xposed/java_init.list 加载。
# ---------------------------------------------------------------------------
-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
-keep class com.example.budgetapp.xposed.** { *; }
-keep class com.example.budgetapp.xiaoai.XiaoAiHookConfig { *; }
-keep class com.example.budgetapp.xiaoai.XiaoAiBillReceiver { *; }

# ---------------------------------------------------------------------------
# Shizuku：通过反射调用隐藏 API。
# ---------------------------------------------------------------------------
-keep class rikka.shizuku.** { *; }

# ---------------------------------------------------------------------------
# ONNX Runtime：JNI 导出符号与 Java 类名绑定，不能混淆。
# ---------------------------------------------------------------------------
-keep class ai.onnxruntime.** { *; }

# ---------------------------------------------------------------------------
# 按需下载组件：管理器入口、OCR/原生管线与 JNI 方法名必须保留。
# ---------------------------------------------------------------------------
-keep class com.example.budgetapp.pack.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.vision.visionkit.pipeline.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# ---------------------------------------------------------------------------
# Room / WorkManager：Room 通过反射调用生成的 *_Impl 无参构造器，
# 保留所有 RoomDatabase 子类的类名与构造器（含 WorkDatabase_Impl、AppDatabase_Impl）。
# ---------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# WorkManager 通过反射按类名创建 Worker，保留应用内全部 Worker 的类名与构造器。
-keep class com.example.budgetapp.service.AccessibilityGuardWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }
-keep class com.example.budgetapp.service.RecurringTransactionWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }
-keep class com.example.budgetapp.service.AssetReminderWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }

# ---------------------------------------------------------------------------
# jxl (.xls 解析)：抑制可选依赖警告
# ---------------------------------------------------------------------------
-dontwarn jxl.**
-dontwarn org.slf4j.**
-dontwarn javax.**
-dontwarn java.awt.**
-dontwarn org.junit.**
# ---------------------------------------------------------------------------
# PDFBox-Android：银行流水 PDF 解析（反射加载字体与解密 provider）
# ---------------------------------------------------------------------------
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn org.bouncycastle.**
