import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "keyboard.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.barista9409.keyboard"
        minSdk = 30
        targetSdk = 35
        // 新しい版を出すときは、この2つを上げて release-notes.txt を書き、main に push する
        versionCode = 46
        versionName = "0.11.1"

        // アプリ内更新で見に行く GitHub リポジトリ（最新リリースの Keyboard.json を読む）
        buildConfigField("String", "UPDATE_REPO", "\"Barista9409/keyboard\"")
        // この版の変更点（更新後に一度だけ表示する）
        val notesText = file("release-notes.txt").takeIf { it.exists() }?.readText()?.trim() ?: ""
        buildConfigField(
            "String", "RELEASE_NOTES",
            "\"" + notesText.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"",
        )
    }

    signingConfigs {
        // リリース用の鍵は環境変数（GitHub Actions の Secrets）か ~/.gradle/gradle.properties から。リポジトリには置かない
        create("release") {
            val ks = System.getenv("KEYBOARD_KEYSTORE") ?: (project.findProperty("keyboard.keystore") as String?)
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("KEYBOARD_KEYSTORE_PASSWORD") ?: project.findProperty("keyboard.keystore.password") as String?
                keyAlias = System.getenv("KEYBOARD_KEY_ALIAS") ?: (project.findProperty("keyboard.key.alias") as String? ?: "keyboard")
                keyPassword = System.getenv("KEYBOARD_KEY_PASSWORD") ?: project.findProperty("keyboard.key.password") as String?
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            // kaomoji.tsv（顔文字辞書）と、CI で作る mozc.dict（漢字変換の辞書。tools/build_mozc_dict.py）
            assets.srcDirs("src/main/assets", "../data/dictionary", "build/generated/dictAssets")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("keyboard:core:1.0")
    // パスワード管理アプリ（Bitwarden・Google）のログイン情報を候補バーに出す（インライン自動入力）の見た目
    implementation("androidx.autofill:autofill:1.1.0")
}

/**
 * アプリ内更新用のファイルを作る：./gradlew :app:publishUpdate
 * dist/keyboard-<版>.apk と dist/keyboard-<版>.json（版番号・ハッシュ・変更点）を書き出す。
 * GitHub Actions（.github/workflows/android-release.yml）がこれを GitHub のリリースに置く。
 * リリース用の鍵で署名していないと、入っているアプリを更新できない。
 */
tasks.register("publishUpdate") {
    dependsOn("assembleRelease")
    doLast {
        if (System.getenv("KEYBOARD_KEYSTORE") == null && project.findProperty("keyboard.keystore") == null) {
            throw GradleException("リリース用の鍵がありません（KEYBOARD_KEYSTORE / keyboard.keystore）")
        }
        val name = android.defaultConfig.versionName!!
        val code = android.defaultConfig.versionCode!!
        val out = rootProject.file("dist").apply { mkdirs() }
        val apk = file("build/outputs/apk/release/app-release.apk")
        val dst = File(out, "keyboard-$name.apk")
        apk.copyTo(dst, overwrite = true)
        val notesFile = file("release-notes.txt")
        val notes = if (notesFile.exists()) notesFile.readText().trim() else ""
        fun esc(v: String) = v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        val sha = MessageDigest.getInstance("SHA-256").digest(dst.readBytes()).joinToString("") { "%02x".format(it) }
        File(out, "keyboard-$name.json").writeText(
            "{\"versionCode\": $code, \"versionName\": \"${esc(name)}\", \"notes\": \"${esc(notes)}\", " +
                "\"apk\": \"${dst.name}\", \"size\": ${dst.length()}, \"sha256\": \"$sha\"}\n",
        )
        println("wrote ${dst.path} and keyboard-$name.json")
    }
}
