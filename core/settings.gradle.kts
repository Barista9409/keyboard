// Android SDK なしで単体ビルド・テストできるよう、独立したビルドにしている。
// アプリからは ルートの settings.gradle.kts の includeBuild("core") で使う。
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "core"
