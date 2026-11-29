#!/usr/bin/env python3
"""カタカナ語の英字表記（data/dictionary/katakana_en.tsv）を作る。

あんどろいど → Android、こんぴゅーたー → computer のように、カタカナ語の読みから英字の表記を出すためのデータ。

使うデータ：JMdict（EDRDG、CC BY-SA 4.0）の JMdict_e.gz
  - 漢字の表記がなく、読みがカタカナだけの語
  - 英語以外が元の語（ドイツ語など）は除く
  - 英訳のうち、読みと音が近いもの（ローマ字にして比べる）だけを使う。
    例：マンション → apartment building は音が違うので使わない
  - 自分で選んだ、よく使う名前（Android・Google・iPhone など）を足す

使い方：python3 tools/build_katakana_english.py JMdict_e.gz > data/dictionary/katakana_en.tsv
出力：読み（ひらがな）<TAB>英字（空白区切りで複数のときは「|」区切り）
"""
import difflib
import gzip
import re
import sys
import xml.etree.ElementTree as ET

# よく使う名前（JMdict にないもの・大文字小文字を決めたいもの）。読み → 表記
EXTRA = {
    "あんどろいど": ["Android"], "ぐーぐる": ["Google"], "あいふぉーん": ["iPhone"], "あいふぉん": ["iPhone"],
    "あいぱっど": ["iPad"], "まっく": ["Mac"], "まっくぶっく": ["MacBook"], "うぃんどうず": ["Windows"],
    "ゆーちゅーぶ": ["YouTube"], "ついったー": ["Twitter"], "いんすたぐらむ": ["Instagram"], "いんすた": ["Instagram"],
    "ふぇいすぶっく": ["Facebook"], "らいん": ["LINE", "line"], "あまぞん": ["Amazon"], "あっぷる": ["Apple", "apple"],
    "まいくろそふと": ["Microsoft"], "えくせる": ["Excel"], "わーど": ["Word", "word"], "ぱわーぽいんと": ["PowerPoint"],
    "くろーむ": ["Chrome"], "じーめーる": ["Gmail"], "ずーむ": ["Zoom", "zoom"], "すらっく": ["Slack"],
    "ぎっとはぶ": ["GitHub"], "ぎっと": ["Git"], "わいふぁい": ["Wi-Fi"], "ぶるーとぅーす": ["Bluetooth"],
    "ぺいぺい": ["PayPay"], "ねっとふりっくす": ["Netflix"], "すぽてぃふぁい": ["Spotify"], "でぃすこーど": ["Discord"],
    "てぃっくとっく": ["TikTok"], "ちゃっとじーぴーてぃー": ["ChatGPT"], "くろーど": ["Claude"], "ばいどぅ": ["Baidu"],
    "やふー": ["Yahoo!"], "らくてん": ["Rakuten"], "めるかり": ["Mercari"], "ぴくせる": ["Pixel", "pixel"],
    "ぎゃらくしー": ["Galaxy"], "もとろーら": ["Motorola"], "ぶらうざ": ["browser"], "ぶらうざー": ["browser"],
    "あぷり": ["app"], "でぃすぷれい": ["display"], "おーけー": ["OK"], "ぱそこん": ["PC"], "めーる": ["mail", "email"],
    "ぱすわーど": ["password"], "ろぐいん": ["login"], "あかうんと": ["account"], "ばっくあっぷ": ["backup"],
    "ぶるーとぅす": ["Bluetooth"], "ゆーえすびー": ["USB"], "えすえむえす": ["SMS"], "じーぴーえす": ["GPS"],
    "びっとわーでん": ["Bitwarden"], "しめじ": ["Simeji"], "じーぼーど": ["Gboard"],
}

KATA = {}
_rows = """ア a イ i ウ u エ e オ o カ ka キ ki ク ku ケ ke コ ko サ sa シ shi ス su セ se ソ so タ ta チ chi ツ tsu テ te ト to
ナ na ニ ni ヌ nu ネ ne ノ no ハ ha ヒ hi フ fu ヘ he ホ ho マ ma ミ mi ム mu メ me モ mo ヤ ya ユ yu ヨ yo
ラ ra リ ri ル ru レ re ロ ro ワ wa ヲ o ン n ガ ga ギ gi グ gu ゲ ge ゴ go ザ za ジ ji ズ zu ゼ ze ゾ zo
ダ da ヂ ji ヅ zu デ de ド do バ ba ビ bi ブ bu ベ be ボ bo パ pa ピ pi プ pu ペ pe ポ po ヴ vu
ァ a ィ i ゥ u ェ e ォ o ャ ya ュ yu ョ yo ヮ wa"""
_t = _rows.split()
for i in range(0, len(_t), 2):
    KATA[_t[i]] = _t[i + 1]


def romaji(k):
    out = []
    for ch in k:
        if ch == "ー":
            continue
        if ch == "ッ":
            continue
        r = KATA.get(ch)
        if r is None:
            continue
        if ch in "ャュョァィゥェォ" and out:
            out[-1] = out[-1][:-1] if len(out[-1]) > 1 else out[-1]
        out.append(r)
    return "".join(out)


def skeleton(s, english=False):
    """子音の並び（母音の違い・綴りの違いを吸収して比べる）。"""
    s = s.lower()
    if english:
        # 母音のあとの r は、カタカナでは「ー」になる（computer → コンピューター）
        s = re.sub(r"(?<=[aeiou])r(?=[^aeiouy]|$)", "", s)
    else:
        # ン のあとが p・b・m なら m（コンピュータ → kompyuta）
        s = re.sub(r"n(?=[pbm])", "m", s)
    for a, b in [("ph", "f"), ("th", "s"), ("ck", "k"), ("c", "k"), ("q", "k"), ("x", "ks"), ("l", "r"),
                 ("v", "b"), ("shi", "s"), ("chi", "t"), ("tsu", "t"), ("sh", "s"), ("ch", "t"), ("ts", "t"),
                 ("fu", "h"), ("f", "h"), ("j", "z"), ("dz", "z"), ("z", "s"), ("w", ""), ("y", ""), ("h", "")]:
        s = s.replace(a, b)
    s = re.sub(r"[^a-z]", "", s)
    s = re.sub(r"[aeiou]", "", s)
    return re.sub(r"(.)\1+", r"\1", s)


def hira(k):
    return "".join(chr(ord(c) - 0x60) if "ァ" <= c <= "ヶ" else c for c in k)


GLOSS_OK = re.compile(r"^[A-Za-z][A-Za-z0-9.'&+-]*( [A-Za-z0-9.'&+-]+){0,1}$")


def main():
    path = sys.argv[1]
    result = {}
    with gzip.open(path, "rb") as f:
        for _, e in ET.iterparse(f):
            if e.tag != "entry":
                continue
            if e.find("k_ele") is not None:
                e.clear()
                continue
            rebs = [r.findtext("reb") for r in e.findall("r_ele")]
            rebs = [r for r in rebs if r and re.fullmatch(r"[ァ-ヴー・]+", r)]
            if not rebs:
                e.clear()
                continue
            words = []
            for s in e.findall("sense"):
                ls = s.find("lsource")
                if ls is not None and ls.get("{http://www.w3.org/XML/1998/namespace}lang", "eng") != "eng":
                    continue
                for g in s.findall("gloss"):
                    t = re.sub(r"\s*\(.*?\)\s*", " ", g.text or "").strip()
                    if GLOSS_OK.match(t) and t not in words:
                        words.append(t)
            for r in rebs:
                k = r.replace("・", "")
                rk = skeleton(romaji(k))
                good = [w for w in words if rk and difflib.SequenceMatcher(None, rk, skeleton(w, True)).ratio() >= 0.75]
                if good:
                    lst = result.setdefault(hira(k), [])
                    for w in good:
                        if w not in lst:
                            lst.append(w)
            e.clear()
    for r, ws in EXTRA.items():
        lst = result.setdefault(r, [])
        result[r] = ws + [w for w in lst if w not in ws]
    out = ["# 読み<TAB>英字（| 区切り）。tools/build_katakana_english.py で作る（JMdict CC BY-SA 4.0 ＋ 自分で選んだ名前）"]
    for r in sorted(result):
        ws = result[r][:4]
        out.append(r + "\t" + "|".join(ws))
    sys.stdout.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
