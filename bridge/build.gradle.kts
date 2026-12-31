plugins {
    id("com.android.application")
}

android {
    namespace = "com.zhaoshanhe.xpeng.mqttbridge"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.zhaoshanhe.xpeng.mqttbridge"
        minSdk = 31
        targetSdk = 37
        versionCode = 13
        versionName = "1.1.3"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    signingConfigs {
        create("release") {
            // 与 app 共用仓库内固定密钥库，保证跨版本覆盖安装。
            storeFile = rootProject.file("keystore/observer.keystore")
            storePassword = "xpengobserver"
            keyAlias = "observer"
            keyPassword = "xpengobserver"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
        }
    }
}

dependencies {
    // 仅编译期 API，运行时由 LSPosed 提供；不打进 APK。
    compileOnly("de.robv.android.xposed:api:82")
}
