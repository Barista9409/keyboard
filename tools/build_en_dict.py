#!/usr/bin/env python3
"""英字キーボードの予測変換に使う単語一覧を作る。

入力: third_party/frequencywords-en/en_50k.txt（単語 回数）
出力: data/dictionary/en_words.tsv（単語<TAB>回数。回数の多い順）
  英字だけの単語（don't のようなアポストロフィ入りは可）。1文字は a と i だけ。
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "third_party" / "frequencywords-en" / "en_50k.txt"
OUT = ROOT / "data" / "dictionary" / "en_words.tsv"
WORD = re.compile(r"^[a-z]+(?:'[a-z]+)?$")


def main():
    seen = {}
    for line in SRC.read_text(encoding="utf-8").splitlines():
        parts = line.split()
        if len(parts) != 2:
            continue
        w, n = parts[0].lower(), int(parts[1])
        if not WORD.match(w) or (len(w) == 1 and w not in ("a", "i")):
            continue
        seen[w] = seen.get(w, 0) + n
    rows = sorted(seen.items(), key=lambda kv: -kv[1])
    with OUT.open("w", encoding="utf-8", newline="\n") as f:
        f.write("# 英単語<TAB>回数（FrequencyWords en_50k、CC BY-SA 4.0）\n")
        for w, n in rows:
            f.write(f"{w}\t{n}\n")
    print(f"{len(rows)} 語 -> {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
