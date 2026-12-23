import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// 正式签名信息保存在本机 keystore.properties（不入库）
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}

android {
    namespace = "com.mancang.shelf"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mancang.shelf"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "3.4.0"
        vectorDrawables { useSupportLibrary = true }
        ndk {
            // MediaPipe 人物检测只用到 ARM 原生库，去掉模拟器 x86 库可省约 21MB
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("release") {
            if (keystoreProps.isNotEmpty()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning?.storeFile != null) {
                signingConfig = releaseSigning
            } else if (gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }) {
                // 正式发布包禁止回退到 debug 签名：缺少 keystore.properties / 密钥文件时直接让构建失败
                throw GradleException(
                    "缺少正式签名配置：release 构建需要根目录 keystore.properties 与对应的 keystore/mancang-release.jks。" +
                        "正式发布包不允许回退到 debug 签名。"
                )
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
    androidResources {
        noCompress += "tflite"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    // 注意：lifecycle 与 Compose BOM 2024.06.00（Compose 1.6.x）保持同一代版本。
    // lifecycle 2.8.x 的 collectAsStateWithLifecycle 读取的是 androidx.lifecycle.compose.LocalLifecycleOwner，
    // 而 Compose 1.6.x 只提供了 compose.ui 的 LocalLifecycleOwner，真机上会抛
    // "CompositionLocal LocalLifecycleOwner not present"，因此这里固定使用 lifecycle 2.7.0。
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Coil：封面 / 缩略图 / 阅读页图片加载与缓存
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Reorderable：书架、章节、图片的拖动排序
    implementation("sh.calvin.reorderable:reorderable:2.3.3")

    // 3.4 章节人物缩略图：MediaPipe Tasks Vision Object Detector（离线，模型随 APK 打包，不依赖 Play 服务）
    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}