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

rootProject.name = "keyboard"

// 入力ロジック（Android に依存しない）。単体では `./gradlew -p core test` でテストできる
includeBuild("core")
include(":app")
