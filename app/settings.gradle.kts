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
    }
}

rootProject.name = "PianoApp"

// Logic thuần Kotlin (parser, engine, tempo): build và test được không cần Android SDK.
include(":core")

// Module Android chỉ được cấu hình khi có Android SDK
// (Android Studio tự tạo local.properties với sdk.dir khi mở project).
val hasAndroidSdk = System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null ||
    file("local.properties").let { it.exists() && it.readText().contains("sdk.dir") }

if (hasAndroidSdk) {
    include(":app")
} else {
    println("Android SDK not found: only :core is configured")
}
