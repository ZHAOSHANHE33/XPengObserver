plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.zhaoshanhe.xpengobserver"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.zhaoshanhe.xpengobserver"
        minSdk = 31
        targetSdk = 37
        versionCode = 10
        versionName = "1.1.0"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        create("release") {
            // 固定调试密钥库：随仓库提交（调试签名，不含隐私信息），保证跨版本覆盖安装。
            storeFile = rootProject.file("keystore/observer.keystore")
            storePassword = "xpengobserver"
            keyAlias = "observer"
            keyPassword = "xpengobserver"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
            }
        }
    }
}

dependencies {
    // COUI-Kit（ColorOS 17 凝光视效），M3 适配模块让 COUI 跟随壁纸动态色
    implementation("io.github.itoseo:coui:17.0.3")
    implementation("io.github.itoseo:coui-material3:17.0.3")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.13.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // 取色风格档位（material-color-utilities 纯数学调色板：柔和/表现/鲜艳/保真；
    // 不用 material-kolor 组合件——它按 JB Compose M3 1.7.3 编译，与我们 1.5.0 签名不符）
    implementation("com.materialkolor:material-color-utilities:2.1.1")
}
