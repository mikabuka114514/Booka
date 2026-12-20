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

# WorkManager 通过反射按类名创建 Worker，保留两个应用 Worker 的类名与构造器。
-keep class com.example.budgetapp.service.AccessibilityGuardWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }
-keep class com.example.budgetapp.service.RecurringTransactionWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }

# ---------------------------------------------------------------------------
# Apache POI / XMLBeans：WorkbookFactory 使用 ServiceLoader，XMLBeans 通过反射
# 加载生成的 OpenXML schema 与 TypeSystemHolder。
# ---------------------------------------------------------------------------
-keep class org.apache.poi.ss.usermodel.WorkbookProvider { *; }
-keep class * implements org.apache.poi.ss.usermodel.WorkbookProvider { *; }
-keep class org.apache.poi.xssf.usermodel.XSSFWorkbookFactory { *; }
-keep class org.apache.poi.hssf.usermodel.HSSFWorkbookFactory { *; }
-keep class org.apache.poi.schemas.** { *; }
-keep class org.apache.xmlbeans.** { *; }
-keep class org.openxmlformats.** { *; }
-keep class schemaorg_apache_xmlbeans.** { *; }

# ---------------------------------------------------------------------------
# Apache Commons Compress：ExtraFieldUtils 的静态块会反射 newInstance() 每一个
# ExtraField 实现（AsiExtraField / X5455_ExtendedTimestamp 等）来建注册表。R8 裁掉
# 无参构造后，POI 打开 xlsx 会抛 RuntimeException: class xxx is not a concrete class。
# ---------------------------------------------------------------------------
-keep class org.apache.commons.compress.archivers.zip.** { *; }

# ---------------------------------------------------------------------------
# log4j-api（POI 的日志门面，未携带 log4j-core，运行时回退到 SimpleLogger）：
# AbstractLogger 通过 Class.newInstance() 反射实例化这两个工厂，R8 看不到该引用，
# 会删掉无参构造器并导致 ExceptionInInitializerError / InstantiationException，
# 所有 Excel 导入路径都会在 WorkbookFactory.create 处崩溃。
# ---------------------------------------------------------------------------
-keep class org.apache.logging.log4j.message.DefaultFlowMessageFactory { <init>(); }
-keep class org.apache.logging.log4j.message.ParameterizedMessageFactory { <init>(); }
# AbstractLogger 用 Class.newInstance() 反射实例化「任意」MessageFactory（默认就是
# ReusableMessageFactory），只保留上面两个具体工厂不够：一旦需要的那个工厂无参构造器被
# 裁掉，IOUtils 的静态初始化就会抛 ExceptionInInitializerError，POI 读 Excel 直接闪退。
-keepclassmembers class org.apache.logging.log4j.** { <init>(); }

-dontwarn org.apache.poi.**
-dontwarn org.apache.xmlbeans.**
-dontwarn org.openxmlformats.**
-dontwarn org.apache.commons.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn com.graphbuilder.**
-dontwarn org.osgi.**
-dontwarn javax.**
-dontwarn java.awt.**
-dontwarn com.zaxxer.sparsebits.**
-dontwarn org.brotli.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.junit.**
# ---------------------------------------------------------------------------
# PDFBox-Android：银行流水 PDF 解析（反射加载字体与解密 provider）
# ---------------------------------------------------------------------------
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn org.bouncycastle.**
