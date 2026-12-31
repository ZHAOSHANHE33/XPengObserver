pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Xposed API（仅 bridge 编译期）
        maven { url = uri("https://api.xposed.info/") }
    }
}

rootProject.name = "XPengObserver"
include(":app", ":bridge")
