import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val aaSyncLocalProps = Properties().apply {
    val f = rootProject.file("aa_sync.local.properties")
    if (f.exists()) {
        f.inputStream().use { load(it) }
    }
}
val defaultAaSyncHost = (aaSyncLocalProps.getProperty("AA_SYNC_HOST") ?: "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}
val abiSplitsEnabled = providers.gradleProperty("abiSplits").orNull?.toBoolean() == true
val featurePackBaseUrl = (providers.gradleProperty("featurePackBaseUrl").orNull
    ?: "https://github.com/mikabuka114514/Booka/releases/download/packs-v1")
    .trim()
    .trimEnd('/')
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

val appId = "io.github.poorka.booka"

android {
    // 代码命名空间保持历史值，避免改动源码目录、生成类与 Room 架构导出路径；
    // 对外应用包名（applicationId）统一由 appId 控制。
    namespace = "com.example.budgetapp"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = appId
        minSdk = 26
        targetSdk = 36
        versionCode = 125
        versionName = "5.0.7.9.9"
        base.archivesName.set("Booka-v$versionName")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 只分发 arm64-v8a，移除 32 位及 x86 原生库。
        ndk {
            if (!abiSplitsEnabled) {
                abiFilters += "arm64-v8a"
            }
        }

        buildConfigField("String", "DEFAULT_AA_SYNC_HOST", "\"$defaultAaSyncHost\"")
        buildConfigField("String", "FEATURE_PACK_BASE_URL", "\"$featurePackBaseUrl\"")
        // LSPosed 作用域中的「本应用」条目随 applicationId 动态生成
        resValue("string", "xposed_scope_app", appId)
    }

    // 只保留简体中文与英文依赖翻译，其余语言资源在打包时裁剪。
    androidResources {
        localeFilters += listOf("zh-rCN", "en")
    }

    // 导出 Room schema，用于核对迁移 SQL 是否与实体定义一致
    defaultConfig {
        javaCompileOptions {
            annotationProcessorOptions {
                arguments += mapOf("room.schemaLocation" to "$projectDir/schemas")
            }
        }
    }

    // 供 MigrationTestHelper 读取 Room 导出的历史 schema JSON
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    splits {
        abi {
            isEnable = abiSplitsEnabled
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    bundle {
        abi {
            enableSplit = true
        }
    }

    buildTypes {
        release {
            // 正式签名缺失时不再静默回退到 debug 签名（debug 签名无法覆盖安装且可被任意包冒充），
            // 由下方 doFirst 在打包 release 时直接失败并提示配置 keystore.properties。
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        jniLibs {
            // 压缩 .so 可显著减小下载体积；安装时由系统解压。
            useLegacyPackaging = true
            // 仅保留轻量占位库；真实 ONNX / ML Kit 原生库由按需下载包提供。
            pickFirsts += setOf(
                "lib/arm64-v8a/libonnxruntime.so",
                "lib/arm64-v8a/libonnxruntime4j_jni.so",
                "lib/arm64-v8a/libmlkit_google_ocr_pipeline.so"
            )
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/DEPENDENCIES.txt",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/NOTICE.md",
                "META-INF/INDEX.LIST",
                "META-INF/maven/**",
                "META-INF/*.kotlin_module",
                "DebugProbesKt.bin"
            )
        }
    }

    buildFeatures {
        viewBinding = true
        compose = true
        buildConfig = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }
}

// 配置阶段缓存（configuration-cache）下不能使用 gradle.taskGraph.whenReady，这里改用任务级 doFirst：
// 只有真正执行 release 打包任务时才检查 keystore.properties，不影响 debug / 单测构建。
tasks.configureEach {
    val n = name
    val isReleasePackTask = (n.startsWith("assemble", ignoreCase = true) ||
            n.startsWith("bundle", ignoreCase = true) ||
            n.startsWith("package", ignoreCase = true)) && n.contains("Release")
    val missingKeystore = !keystorePropertiesFile.exists()
    if (isReleasePackTask && missingKeystore) {
        doFirst {
            throw GradleException("缺少 keystore.properties：release 包必须使用正式签名，已禁止回退 debug 签名。")
        }
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf"))
}

dependencies {
    // Shizuku 核心依赖
    val shizukuVersion = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizukuVersion")
    implementation("dev.rikka.shizuku:provider:$shizukuVersion")

    // WorkManager (用于定期静默保活自愈检测)
    implementation("androidx.work:work-runtime:2.9.0")

    // --- 默认生成的依赖 (不要删，如果报错就保留你原来的) ---
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    // 仅测试 classpath：让诊断统计的 org.json 编解码可在 JVM 单测中验证（Android 运行时自带 org.json）
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)

    // --- 下面是手动添加的库 (直接用字符串，不要用 libs.xxx) ---

    // 1. Room Database (数据库)
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    annotationProcessor("androidx.room:room-compiler:$roomVersion") // Java 项目使用 annotationProcessor
    androidTestImplementation("androidx.room:room-testing:$roomVersion")

    // 3. ViewModel & LiveData
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.7.0")
    implementation("androidx.lifecycle:lifecycle-livedata:2.7.0")
    // 进程级生命周期：应用退到后台立即复位应用锁解锁状态
    implementation("androidx.lifecycle:lifecycle-process:2.7.0")

    // 4. MPAndroidChart (图表库)
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
    implementation("com.google.code.gson:gson:2.10.1")

    implementation("androidx.cardview:cardview:1.0.0")

    implementation("androidx.documentfile:documentfile:1.0.1")

    // 轻量 .xls 解析器 (~700 KB)；.xlsx 由项目内 SimpleExcelReader/SimpleXlsxWriter 零依赖处理
    implementation("net.sourceforge.jexcelapi:jxl:2.6.12") {
        exclude(group = "log4j", module = "log4j")
    }

    implementation("androidx.biometric:biometric:1.1.0")

    implementation("cn.6tail:lunar:1.3.15")

    implementation("com.google.android.flexbox:flexbox:3.0.0")

    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")

    implementation("com.caverock:androidsvg-aar:1.4")

    // 9. 本地推理（CPU ONNX Runtime；离线 OCR 主引擎为 PP-OCRv6 Small ONNX，ML Kit 仅作低置信度兜底）
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")

    // 10. LSPosed / libxposed API 102（仅编译期依赖，零体积开销）
    compileOnly("io.github.libxposed:api:102.0.0")

    // 11. Jetpack Compose & Miuix OS4 UI
    implementation(libs.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation("androidx.compose.runtime:runtime-livedata:1.10.5")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation(libs.miuix.ui)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.material)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.squircle)
    implementation(libs.miuix.icons.symbol)
    implementation(libs.miuix.nav)

    // 11b. COUI-Kit（独立 COUI 主题与图标库，与 Miuix 互不干扰）
    implementation(libs.coui)
    implementation(libs.coui.icons)


    // 12. AA 多人同步（HTTP / WebSocket 与二维码生成/相册解码）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")

    // 13. 银行流水 PDF 解析（支持电子版文本与密码解密）
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // 仅 JVM 单测使用纯 Java PDFBox 提取测试集真实文本（零 APK 体积增量）
    testImplementation("org.apache.pdfbox:pdfbox:2.0.27")
}
