#!/usr/bin/env python3
"""third_party/ の顔文字データを1つの辞書ファイルにまとめる。

出力: data/dictionary/kaomoji.tsv
  列: 顔文字 <TAB> 読み(スペース区切り) <TAB> カテゴリ <TAB> 出典(カンマ区切り)

出典（third_party/）:
  simeji-kaomoji      Simeji の顔文字一覧（https://simeji.me/kaomoji）。カテゴリ（タグ）と人気（いいね）つき
  tosainu-cute-aa     Tosainu さんの Gist（読みつき）
  mozc-emoticon       Mozc の顔文字（読みつき）
  wavebeem-kaomoji    英語のカテゴリつき
  netromdk-kaomojidict 英語のタグつき
カテゴリは Simeji と同じ分け方（笑・悲・照れ・挨拶…）にそろえ、カテゴリの中は人気の順に並べる。

使い方: python3 tools/build_kaomoji_dict.py
"""
import json
import re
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

# Simeji のタグ → 変換で使う読み（空ならカテゴリとしてだけ使う）
READ = {
    "New!": [], "Instagram": [], "特殊アルファベット": [], "笑": ["わら", "わらう", "にこ", "えがお"],
    "しょぼん": ["しょぼん"], "かわいい": ["かわいい"], "悲": ["かなしい", "えーん"], "照れ": ["てれ", "てれる"],
    "挨拶": ["あいさつ"], "焦り": ["あせ", "あせる"], "ラブ": ["らぶ", "すき"], "驚き": ["びっくり", "おどろき"],
    "怒": ["おこ", "おこる", "いかり"], "キモい": ["きもい"], "キャラ": [], "ライン": [],
    "うごき": [], "激しい": [], "特殊": [], "眠い": ["ねむい"], "あいづち": ["あいづち", "うんうん"],
    "へた字": [], "なかよし": ["なかよし"], "なうぷれ": [], "レース系": [], "ピースサイン": ["ぴーす"],
    "動物系": [], "花": ["はな"], "量産型": [], "オタク量産型": [],
    "おじさんっぽい": [], "地雷系": [], "OK": ["おっけー", "おけ"], "ありがとう": ["ありがとう"],
    "いちご": ["いちご"], "いってらっしゃい": ["いってらっしゃい"], "うさぎ": ["うさぎ"], "おかえり": ["おかえり"],
    "おはよう": ["おはよう"], "おやすみ": ["おやすみ"], "お正月": ["おしょうがつ"], "お疲れ様": ["おつかれ", "おつかれさま"],
    "お祝い": ["おいわい", "おめでとう"], "お辞儀": ["おじぎ"], "お願い": ["おねがい"], "かえる": ["かえる"],
    "きつね": ["きつね"], "くしゃみ": ["くしゃみ"], "こんにちは": ["こんにちは"], "こんばんは": ["こんばんは"],
    "ごめん": ["ごめん"], "ただいま": ["ただいま"], "ちょうちょ": ["ちょうちょ"], "はじめまして": ["はじめまして"],
    "ぶりっ子": [], "よろしく": ["よろしく"], "りんご": ["りんご"], "カニ": ["かに"], "キス": ["きす", "ちゅー"],
    "キラキラ": ["きらきら"], "クリスマス": ["くりすます"], "シンプル": [], "タコ": ["たこ"], "ハイタッチ": ["はいたっち"],
    "ハグ": ["はぐ"], "ハロウィン": ["はろうぃん"], "ハート": ["はーと"], "バイバイ": ["ばいばい"], "パンダ": ["ぱんだ"],
    "プレゼント": ["ぷれぜんと"], "メッセージ": [], "メモ": ["めも"], "リボン": ["りぼん"], "乾杯": ["かんぱい"],
    "人気": [], "仕事": ["しごと"], "体調不良": ["たいちょう"], "勉強": ["べんきょう"], "勝利": ["しょうり"],
    "同意": ["どうい"], "呼ぶ": ["よぶ"], "喜び": ["よろこび", "うれしい"], "困る": ["こまる", "こまった"],
    "土下座": ["どげざ"], "天使": ["てんし"], "太陽": ["たいよう"], "帰る": ["かえる"], "待つ": ["まつ"],
    "忙しい": ["いそがしい"], "応援": ["おうえん", "がんばれ"], "怖い": ["こわい"], "悔しい": ["くやしい"],
    "戦う": ["たたかう"], "手を振る": ["てをふる"], "投げる": ["なげる"], "拍手": ["はくしゅ"], "拒否": ["きょひ"],
    "掃除": ["そうじ"], "探す": ["さがす"], "料理": ["りょうり"], "既読": ["きどく"], "星": ["ほし"], "暇": ["ひま"],
    "月": ["つき"], "未読": ["みどく"], "歌う": ["うたう"], "泣く": ["なく", "えーん"], "熊": ["くま"],
    "爆笑": ["ばくしょう", "わら"], "犬": ["いぬ"], "猫": ["ねこ"], "猿": ["さる"], "羊": ["ひつじ"],
    "考える": ["かんがえる"], "虹": ["にじ"], "褒める": ["ほめる"], "記号": [], "誕生日": ["たんじょうび"],
    "豚": ["ぶた"], "質問": ["しつもん"], "走る": ["はしる"], "踊る": ["おどる"], "返信": ["へんしん"],
    "野菜": ["やさい"], "長文": [], "隠れる": ["かくれる"], "雨": ["あめ"], "雪": ["ゆき"], "電話": ["でんわ"],
    "風呂": ["ふろ"], "食べる": ["たべる"], "飲む": ["のむ"], "魚": ["さかな"], "鳥": ["とり"], "鹿": ["しか"],
}
# パネルのタブにしないタグ
SKIP_TAGS = {"New!", "人気"}

# 下の古いカテゴリ（Mozc・wavebeem・netromdk 用）→ Simeji のカテゴリ
OLD2SIMEJI = {
    "笑顔": "笑", "泣き": "悲", "汗・困り": "焦り", "怒り": "怒", "驚き": "驚き",
    "照れ・ラブ": "照れ", "挨拶・お礼・謝罪": "挨拶", "動物": "動物系", "動き": "うごき", "その他": "その他",
}

# Gist の読み → カテゴリ
GIST_CATEGORY = {
    "にこ": "笑", "わーい": "笑", "きゃー": "笑", "きゃぴ": "かわいい", "てへ": "照れ", "てへぺろ": "照れ", "あはは": "爆笑",
    "なみだ": "悲", "うわーん": "泣く", "しょぼーん": "しょぼん", "よしよし": "なかよし", "なでなで": "なかよし",
    "ぎゅっ": "ハグ", "ねる": "眠い", "ねむい": "眠い", "おふとん": "眠い", "てれ": "照れ", "じー": "隠れる",
    "めも": "メモ", "びっくり": "驚き", "えっ": "驚き", "ぽかーん": "驚き", "ぴーす": "ピースサイン", "あせ": "焦り",
    "あたふた": "焦り", "あつい": "焦り", "むー": "怒", "じたばた": "激しい", "ぱんち": "戦う", "うーん": "考える",
}

# 全ての顔文字に付ける読み
# どの顔文字にも付ける読み（なし。「かおもじ」は候補が何万件も出るだけなのでやめた）
COMMON_READINGS = []

# 付けない読み（使う人の希望で外した。多すぎて候補が埋まるため）
EXCLUDED_READINGS = {"にこ", "えがお", "かおもじ"}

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

    def add(self, value, readings, category, source, vote=0):
        value = value.strip()
        if not value:
            return
        key = unicodedata.normalize("NFC", value)
        e = self.entries.get(key)
        if e is None:
            e = self.entries[key] = {
                "value": key, "readings": [], "category": category, "sources": [], "vote": 0, "official": [],
            }
        for r in readings:
            if r and r not in e["readings"]:
                e["readings"].append(r)
        if source not in e["sources"]:
            e["sources"].append(source)
        e["vote"] = max(e["vote"], vote)
        return e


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


KANA_RUN = re.compile(r"[ぁ-ゖァ-ヺー〜～]+")


def text_readings(value):
    """顔文字の中に書かれた、ひらがな・カタカナの言葉を読みにする（半角カナ・カタカナはひらがなに）。"""
    t = unicodedata.normalize("NFKC", value)  # 半角カナ → 全角
    out = []
    for run in KANA_RUN.findall(t):
        r = "".join(chr(ord(c) - 0x60) if "ァ" <= c <= "ヶ" else c for c in run)
        r = r.replace("〜", "ー").replace("～", "ー").strip("ー")
        # 2文字以上で、同じ文字の繰り返しだけ（ーーー、ああああ）でないもの
        if len(r) >= 2 and len(set(r)) >= 2 and len(r) <= 12:
            out.append(r)
    return out


def simeji_tags():
    """Simeji のタグの順番（パネルのタブの順）。"""
    order = [t for t in READ if t not in SKIP_TAGS]
    # よく使う気持ちの顔文字を前に（Instagram・特殊アルファベットは後ろへ）
    tail = ["Instagram", "特殊アルファベット"]
    return [t for t in order if t not in tail] + tail + ["その他"]


def load_simeji(d):
    """third_party/simeji-kaomoji/kaomoji.tsv：顔文字<TAB>タグ（|区切り）<TAB>いいね"""
    path = TP / "simeji-kaomoji" / "kaomoji.tsv"
    if not path.exists():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        c = line.split("\t")
        if len(c) < 3:
            continue
        tags = [t for t in c[1].split("|") if t]
        readings = list(dict.fromkeys(r for t in tags for r in READ.get(t, [])))
        category = next((t for t in tags if t not in SKIP_TAGS), "その他")
        d.add(c[0], readings, category, "simeji", int(c[2] or 0))


def load_simeji_official(d):
    """third_party/simeji-kaomoji/readings.tsv：顔文字<TAB>Simeji の公式の読み（スペース区切り）。
    simeji.me の顔文字辞典（詳細ページ）に載っている分だけ。"""
    path = TP / "simeji-kaomoji" / "readings.tsv"
    if not path.exists():
        return
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        c = line.split("\t")
        if len(c) < 2 or not c[1].strip():
            continue
        e = d.add(c[0], [], "その他", "simeji")
        e["official"] = list(dict.fromkeys(e["official"] + c[1].split()))


def load_gist(d):
    """third_party/tosainu-cute-aa/cute_AA.txt：読み<TAB>顔文字<TAB>…"""
    for line in (TP / "tosainu-cute-aa" / "cute_AA.txt").read_text(encoding="utf-8").splitlines():
        c = line.split("\t")
        if len(c) < 2 or not c[1].strip():
            continue
        d.add(c[1], [c[0].strip()], GIST_CATEGORY.get(c[0].strip(), "その他"), "tosainu")


def main():
    d = Dict()
    load_simeji(d)     # カテゴリは先勝ち。Simeji の分け方を優先する
    load_simeji_official(d)
    load_gist(d)
    load_mozc(d)
    load_wavebeem(d)
    load_netromdk(d)

    order = simeji_tags()
    for e in d.entries.values():
        e["category"] = OLD2SIMEJI.get(e["category"], e["category"])
        if e["category"] not in order:
            e["category"] = "その他"
    seq = {id(e): i for i, e in enumerate(d.entries.values())}
    rows = sorted(d.entries.values(), key=lambda e: (order.index(e["category"]), -e["vote"], seq[id(e)]))
    CATEGORIES[:] = [c for c in order if any(e["category"] == c for e in rows)]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with OUT.open("w", encoding="utf-8", newline="\n") as f:
        f.write("# 顔文字\t読み\tカテゴリ\t出典\n")
        for e in rows:
            # 顔文字の中に書かれた言葉（例：ヽ(๑ὢ๑ヽ)うえーい → うえーい）を先に、タグから付けた読みを後に
            words = text_readings(e["value"])
            if e["official"]:
                # Simeji の公式の読みがあるものは、それ（と顔文字の中の言葉）だけにする
                readings = list(dict.fromkeys(e["official"] + words + COMMON_READINGS))
            else:
                readings = list(dict.fromkeys(words + e["readings"] + COMMON_READINGS))
            readings = [r for r in readings if r not in EXCLUDED_READINGS]
            f.write("\t".join([e["value"], " ".join(readings), e["category"], ",".join(e["sources"])]) + "\n")

    counts = {c: sum(1 for e in rows if e["category"] == c) for c in CATEGORIES}
    print(f"{len(rows)} 件 -> {OUT.relative_to(ROOT)}")
    for c, n in counts.items():
        print(f"  {c}: {n}")


if __name__ == "__main__":
    main()
