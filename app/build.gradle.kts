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
        versionCode = 2
        versionName = "1.0.1"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            // CI 用自动生成的 debug keystore 签名（一次性应用，不考虑跨版本升级签名）
            signingConfig = signingConfigs.getByName("debug")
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
}
