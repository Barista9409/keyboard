# 外部データ

| フォルダ | 取得元 | ライセンス |
|---|---|---|
| `mozc-emoticon/` | https://github.com/google/mozc `src/data/emoticon/` (master) | BSD-3-Clause（`LICENSE`） |
| `wavebeem-kaomoji/` | https://github.com/wavebeem/kaomoji `src/_data/kaomoji.json` (6be34ca) | MIT（`LICENSE.md`） |
| `netromdk-kaomojidict/` | https://github.com/netromdk/kaomojidict `kaomoji.json` (master) | MIT（`LICENSE`） |

これらは `tools/build_kaomoji_dict.py` で `data/dictionary/kaomoji.tsv` にまとめる。
アプリには各ライセンス文を表示する画面を入れること。
