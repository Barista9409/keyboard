# keyboard（アプリ名：もじもじ）

Simeji の代わりの自作日本語キーボード（Android IME）。仕様は `docs/SPEC.md`。

- 返答・コメント・ドキュメントは日本語
- 重要なデータ（署名鍵の情報、Secrets の名前、パッケージ名、リリース手順、外部データとライセンス、大事な決めごと）が変わったら、
  非公開リポジトリ **Barista9409/Keywords** の `apps/keyboard/README.md` も更新する（Secrets の値は Keywords の `SECRETS.md` にだけ書く）
- 入力ロジックは `core/`（Android 非依存、`./gradlew -p core test`）、アプリは `app/`
- この環境では Android SDK を取得できないため、APK のビルドは GitHub Actions（`build.yml`）で確認する
- 新しい版を出す：`app/build.gradle.kts` の versionCode / versionName を上げ、`app/release-notes.txt` を書いて main に push
