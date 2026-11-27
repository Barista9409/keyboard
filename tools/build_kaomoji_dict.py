#!/usr/bin/env python3
"""third_party/ の顔文字データを1つの辞書ファイルにまとめる。

出力: data/dictionary/kaomoji.tsv
  列: 顔文字 <TAB> 読み(スペース区切り) <TAB> カテゴリ <TAB> 出典(カンマ区切り)

使い方: python3 tools/build_kaomoji_dict.py
"""
import json
import unicodedata
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TP = ROOT / "third_party"
OUT = ROOT / "data" / "dictionary" / "kaomoji.tsv"

# 顔文字パネルのタブ（この順番で表示）
CATEGORIES = [
    "笑顔", "泣き", "汗・困り", "怒り", "驚き",
    "照れ・ラブ", "挨拶・お礼・謝罪", "動物", "動き", "その他",
]

# 全ての顔文字に付ける読み
COMMON_READINGS = ["かおもじ"]

MOZC_CATEGORY = {
    "SMILE": "笑顔",
    "SADNESS": "泣き",
    "SWEAT": "汗・困り",
    "DISPLEASURE": "怒り",
    "SURPRISE": "驚き",
    "OTHER": "その他",
}

# wavebeem のカテゴリ -> (カテゴリ, 読み)
WAVEBEEM = {
    "Action": ("動き", []),
    "Angry": ("怒り", ["おこ", "いかり", "むか"]),
    "Animal": ("動物", ["どうぶつ"]),
    "Apologizing": ("挨拶・お礼・謝罪", ["ごめん", "ごめんなさい", "すみません"]),
    "Bear": ("動物", ["くま"]),
    "Cat": ("動物", ["ねこ"]),
    "Confused": ("汗・困り", ["こまった", "はてな"]),
    "Dancing": ("動き", ["おどる", "だんす"]),
    "Dead": ("その他", ["ちーん"]),
    "Defeat": ("泣き", ["がっくり", "ぜつぼう"]),
    "Dog": ("動物", ["いぬ"]),
    "Drinking": ("その他", ["かんぱい"]),
    "Evil": ("その他", ["にやり"]),
    "Fish": ("動物", ["さかな"]),
    "Friends": ("動き", ["なかよし", "はぐ"]),
    "Greetings": ("挨拶・お礼・謝罪", ["やあ", "はーい", "おはよう", "こんにちは", "ばいばい"]),
    "Happy": ("笑顔", ["にこ", "うれしい", "わーい"]),
    "Hiding": ("その他", ["ちらっ", "かくれる"]),
    "Infatuation": ("照れ・ラブ", ["すき", "らぶ", "はーと"]),
    "Kissing": ("照れ・ラブ", ["ちゅー", "きす"]),
    "Laughing": ("笑顔", ["わら", "あはは"]),
    "Mellow": ("笑顔", ["ほっこり", "まったり"]),
    "Miscellaneous": ("その他", []),
    "Monkey": ("動物", ["さる"]),
    "Mustache": ("その他", ["ひげ"]),
    "Painful": ("泣き", ["いたい", "つらい"]),
    "Pig": ("動物", ["ぶた"]),
    "Sad": ("泣き", ["えーん", "かなしい", "しょぼん"]),
    "Scared": ("驚き", ["こわい", "がくぶる"]),
    "Shocked": ("驚き", ["びっくり", "がーん"]),
    "Shy": ("照れ・ラブ", ["てれ", "はずかしい"]),
    "Singing": ("動き", ["うた", "ららら"]),
    "Sleeping": ("その他", ["おやすみ", "ねる", "すやすや"]),
    "Smug": ("笑顔", ["どや", "ふふん"]),
    "Winking": ("笑顔", ["ういんく"]),
    "Worried": ("汗・困り", ["しんぱい", "あせ", "おろおろ"]),
    "Writing": ("動き", ["めも"]),
}

# netromdk の英語タグ -> (カテゴリ, 読み)。上にあるものほど優先してカテゴリに使う
NETROMDK = [
    (("angry", "mad"), "怒り", ["おこ"]),
    (("sad", "cry", "sob", "tears", "despair", "disappointed"), "泣き", ["えーん", "かなしい"]),
    (("shy", "embarrassed"), "照れ・ラブ", ["てれ"]),
    (("love", "luv", "kiss", "mwah"), "照れ・ラブ", ["すき", "ちゅー"]),
    (("hug", "cuddle", "snuggle", "embrace"), "照れ・ラブ", ["はぐ"]),
    (("hello", "hi", "hey"), "挨拶・お礼・謝罪", ["やあ", "はーい"]),
    (("sorry",), "挨拶・お礼・謝罪", ["ごめん"]),
    (("pls",), "挨拶・お礼・謝罪", ["おねがい"]),
    (("yikes",), "驚き", ["ひえ"]),
    (("confused", "what", "nervous", "oops", "doh"), "汗・困り", ["こまった", "あせ"]),
    (("tired", "exhausted", "sigh"), "汗・困り", ["つかれた", "はぁ"]),
    (("happy", "joy", "yay", "woohoo", "smile"), "笑顔", ["にこ", "わーい"]),
    (("giggle", "teehee"), "笑顔", ["ふふ"]),
    (("cute",), "笑顔", ["かわいい"]),
    (("wink",), "笑顔", ["ういんく"]),
    (("peek", "peeking", "lurking", "watching", "spying", "hide", "hiding"), "その他", ["ちらっ", "じー"]),
    (("gotcha",), "その他", ["にやり"]),
    (("whatever",), "その他", ["べつに"]),
]


class Dict:
    def __init__(self):
        self.entries = {}  # key -> dict

    def add(self, value, readings, category, source):
        value = value.strip()
        if not value:
            return
        key = unicodedata.normalize("NFC", value)
        e = self.entries.get(key)
        if e is None:
            e = self.entries[key] = {
                "value": key, "readings": [], "category": category, "sources": [],
            }
        for r in readings:
            if r and r not in e["readings"]:
                e["readings"].append(r)
        if source not in e["sources"]:
            e["sources"].append(source)


def load_mozc(d):
    for name in ("emoticon.tsv", "categorized.tsv"):
        path = TP / "mozc-emoticon" / name
        for i, line in enumerate(path.read_text(encoding="utf-8").splitlines()):
            if i == 0 or not line.strip() or line.startswith("#"):
                continue
            cols = line.split("\t")
            value, cat_col, reading_col = cols[0], "", ""
            if name == "emoticon.tsv":
                reading_col = cols[1] if len(cols) > 1 else ""
                cat_col = cols[2] if len(cols) > 2 else ""
            else:
                cat_col = cols[1] if len(cols) > 1 else ""
                reading_col = cols[2] if len(cols) > 2 else ""
            cats = cat_col.split()
            category = MOZC_CATEGORY.get(cats[0], "その他") if cats else "その他"
            d.add(value, reading_col.split(), category, "mozc")


def load_wavebeem(d):
    data = json.loads((TP / "wavebeem-kaomoji" / "kaomoji.json").read_text(encoding="utf-8"))
    for group, values in data.items():
        category, readings = WAVEBEEM.get(group, ("その他", []))
        for v in values:
            d.add(v, readings, category, "wavebeem")


def load_netromdk(d):
    data = json.loads((TP / "netromdk-kaomojidict" / "kaomoji.json").read_text(encoding="utf-8"))
    for value, locales in data["kaomoji"].items():
        tags = set(locales.get("en", []))
        category, readings = "その他", []
        for keys, cat, rs in NETROMDK:
            if tags.intersection(keys):
                if not readings:
                    category = cat
                readings += rs
        d.add(value, readings, category, "netromdk")


def main():
    d = Dict()
    load_mozc(d)       # 読みが一番正確なので最初に読み込む（カテゴリは先勝ち）
    load_wavebeem(d)
    load_netromdk(d)

    rows = sorted(
        d.entries.values(),
        key=lambda e: CATEGORIES.index(e["category"]),
    )
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with OUT.open("w", encoding="utf-8", newline="\n") as f:
        f.write("# 顔文字\t読み\tカテゴリ\t出典\n")
        for e in rows:
            readings = e["readings"] + [r for r in COMMON_READINGS if r not in e["readings"]]
            f.write("\t".join([e["value"], " ".join(readings), e["category"], ",".join(e["sources"])]) + "\n")

    counts = {c: sum(1 for e in rows if e["category"] == c) for c in CATEGORIES}
    print(f"{len(rows)} 件 -> {OUT.relative_to(ROOT)}")
    for c, n in counts.items():
        print(f"  {c}: {n}")


if __name__ == "__main__":
    main()
