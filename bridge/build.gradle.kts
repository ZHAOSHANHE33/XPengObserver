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
        versionCode = 11
        versionName = "1.1.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    buildTypes {
        release {
            // 与 app 相同：CI 自动生成的 debug keystore 签名
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    // 仅编译期 API，运行时由 LSPosed 提供；不打进 APK。
    compileOnly("de.robv.android.xposed:api:82")
}
