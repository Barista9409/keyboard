# keyboard（アプリ名：もじもじ）

Simeji の代わりの自作日本語キーボード（Android IME）。仕様は `docs/SPEC.md`。

- 返答・コメント・ドキュメントは日本語
- 重要なデータ（署名鍵の情報、Secrets の名前、パッケージ名、リリース手順、外部データとライセンス、大事な決めごと）が変わったら、
  非公開リポジトリ **Barista9409/Keywords** の `apps/keyboard/README.md` も更新する（Secrets の値は Keywords の `SECRETS.md` にだけ書く）
- 入力ロジックは `core/`（Android 非依存、`./gradlew -p core test`）、アプリは `app/`
- この環境では Android SDK を取得できないため、APK のビルドは GitHub Actions（`build.yml`）で確認する
- 新しい版を出す：`app/build.gradle.kts` の versionCode / versionName を上げ、`app/release-notes.txt` を書いて main に push

## 共通の知識（knowledge）
- 作業を始めるとき、非公開の Barista9409/knowledge を用意して（なければ `add_repo` で push できる形で追加し、clone。あれば `git pull`）、`README.md` と `rules.md` を読む。`topics/` は関係するものだけ読む
- ほかのアプリでも役に立つことが分かったら、knowledge の README の書き方に従って書き、push する（許可は取らなくてよい）
- knowledge が使えないときは、そのことを一言伝えて作業を続ける。公開リポジトリに knowledge の中身を写さない
