#!/usr/bin/env python3
"""記号の変換用の辞書を作る（「、」→ ・，、「かっこ」→ 「」（）【】 など）。

入力: third_party/mozc-symbol/symbol.tsv（Mozc の src/data/symbol/symbol.tsv。BSD-3）
出力: data/dictionary/symbol.tsv（記号<TAB>読み（スペース区切り））
  読みはひらがな・長音・句読点だけを残す（英字の読みは使わない）。
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "third_party" / "mozc-symbol" / "symbol.tsv"
OUT = ROOT / "data" / "dictionary" / "symbol.tsv"
READING = re.compile(r"^[ぁ-ゖー、。・「」（）]+$")


def main():
    rows = []
    for i, line in enumerate(SRC.read_text(encoding="utf-8").splitlines()):
        if i == 0 or not line.strip():
            continue
        c = line.split("\t")
        if len(c) < 3 or not c[1]:
            continue
        readings = [r for r in c[2].split() if READING.match(r)]
        if readings:
            rows.append((c[1], readings))
    with OUT.open("w", encoding="utf-8", newline="\n") as f:
        f.write("# 記号<TAB>読み（Mozc の symbol.tsv から。BSD-3）\n")
        for ch, rs in rows:
            f.write(f"{ch}\t{' '.join(rs)}\n")
    print(f"{len(rows)} 件 -> {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
