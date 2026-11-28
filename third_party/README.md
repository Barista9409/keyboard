# 外部データ

| フォルダ | 取得元 | ライセンス |
|---|---|---|
| `mozc-emoticon/` | https://github.com/google/mozc `src/data/emoticon/` (master) | BSD-3-Clause（`LICENSE`） |
| `wavebeem-kaomoji/` | https://github.com/wavebeem/kaomoji `src/_data/kaomoji.json` (6be34ca) | MIT（`LICENSE.md`） |
| `netromdk-kaomojidict/` | https://github.com/netromdk/kaomojidict `kaomoji.json` (master) | MIT（`LICENSE`） |
| `simeji-kaomoji/` | https://simeji.me/kaomoji（サイトの一覧 API から 2026-11-28 に取得。48,918 種類）。`readings.tsv` は顔文字辞典の詳細ページ（1,404 ページ）に載っている公式の読み（1,250 種類） | 記載なし（顔文字に著作権はないという判断で収録） |
| `tosainu-cute-aa/` | https://gist.github.com/Tosainu/47ed11f068f942026494 `cute_AA.txt` (801f555) | 記載なし |
| `mozc-symbol/` | https://github.com/google/mozc `src/data/symbol/symbol.tsv`（記号の変換。`tools/build_symbol_dict.py` で `data/dictionary/symbol.tsv` に） | BSD-3-Clause（`LICENSE`） |
| `frequencywords-en/` | https://github.com/hermitdave/FrequencyWords `content/2018/en/en_50k.txt`（525f9b5。英語の予測変換） | データ CC BY-SA 4.0、コード MIT |
| `mplus-rounded-1c/` | https://github.com/google/fonts `ofl/mplusrounded1c`（アイコンの「あ」の字形に使用。著作権表示はフォントの name テーブルから） | SIL OFL 1.1（`OFL.txt`） |

顔文字データは `tools/build_kaomoji_dict.py` で `data/dictionary/kaomoji.tsv` にまとめる。
アプリには各ライセンス文を表示する画面を入れること。
