#!/usr/bin/env python3
"""絵文字の一覧（data/dictionary/emoji.tsv）を作る。

使うデータ：
  - Unicode の emoji-test.txt（15.1。Android 15 で表示できる版）… パネルの並びとグループ（Unicode License v3）
  - Mozc の src/data/emoji/emoji_data.tsv（コミット add20269）… ひらがなの読み（BSD-3-Clause）

使い方：
  python3 tools/build_emoji_dict.py emoji-test.txt emoji_data.tsv > data/dictionary/emoji.tsv

出力：絵文字<TAB>グループ<TAB>読み（空白区切り）
肌の色の違い（🏻〜🏿）は省き、基本の形だけを入れる。
"""
import sys

GROUPS = {
    "Smileys & Emotion": "顔",
    "People & Body": "人",
    "Animals & Nature": "動物",
    "Food & Drink": "食べ物",
    "Travel & Places": "旅行",
    "Activities": "活動",
    "Objects": "物",
    "Symbols": "記号",
    "Flags": "旗",
}
SKIN = {chr(c) for c in range(0x1F3FB, 0x1F400)}


def main():
    test, mozc = sys.argv[1], sys.argv[2]
    readings = {}
    for line in open(mozc, encoding="utf-8"):
        if line.startswith("#") or not line.strip():
            continue
        c = line.rstrip("\n").split("\t")
        if len(c) >= 3 and c[2].strip():
            readings[c[1]] = " ".join(r for r in c[2].split(" ") if r)
    out = ["# 絵文字<TAB>グループ<TAB>読み。tools/build_emoji_dict.py で作る（Unicode emoji-test.txt 15.1 ＋ Mozc emoji_data.tsv）"]
    group = None
    for line in open(test, encoding="utf-8"):
        if line.startswith("# group:"):
            group = GROUPS.get(line.split(":", 1)[1].strip())
            continue
        if group is None or line.startswith("#") or ";" not in line:
            continue
        status = line.split(";", 1)[1].split("#", 1)[0].strip()
        if status != "fully-qualified":
            continue
        e = line.split("#", 1)[1].strip().split(" ", 1)[0]
        if any(ch in SKIN for ch in e):
            continue
        r = readings.get(e) or readings.get(e.replace("️", ""), "")
        out.append(f"{e}\t{group}\t{r}")
    sys.stdout.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
