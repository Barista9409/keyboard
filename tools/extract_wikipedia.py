#!/usr/bin/env python3
"""Wikipedia のダンプ（pages-articles*.xml.bz2）から、本文の日本語の文を1行ずつ取り出す。

文脈のデータ（tools/build_context_model.py）を作るための材料。Wikipedia の本文は CC BY-SA 4.0。
記事（名前空間 0）の本文だけを使い、表・箇条書き・見出し・テンプレート・脚注は除く。

使い方：python3 tools/extract_wikipedia.py jawiki-...-pages-articles-multistream1.xml-....bz2 最大の文の数 > wiki.txt
"""
import bz2
import re
import sys
import xml.etree.ElementTree as ET

TEMPLATE = re.compile(r"\{\{[^{}]*\}\}")
LINK = re.compile(r"\[\[(?:[^|\]]*\|)?([^\]]*)\]\]")
EXTLINK = re.compile(r"\[https?://[^\s\]]+\s?([^\]]*)\]")
REF = re.compile(r"<ref[^>]*/>|<ref[^>]*>.*?</ref>", re.S)
TAG = re.compile(r"<[^>]+>")
COMMENT = re.compile(r"<!--.*?-->", re.S)
HIRAGANA = re.compile(r"[ぁ-ん]")
BAD = re.compile(r"[{}\[\]|=<>]")


def clean(text):
    text = COMMENT.sub("", text)
    text = REF.sub("", text)
    for _ in range(5):  # 入れ子のテンプレートを内側から消す
        t2 = TEMPLATE.sub("", text)
        if t2 == text:
            break
        text = t2
    out = []
    for line in text.split("\n"):
        line = line.strip()
        if not line or line[0] in "{|!*#:;=" or line.startswith("[[ファイル") or line.startswith("[[Category"):
            continue
        line = LINK.sub(r"\1", line)
        line = EXTLINK.sub(r"\1", line)
        line = TAG.sub("", line).replace("'''", "").replace("''", "")
        out.append(line)
    return "\n".join(out)


def main():
    path, limit = sys.argv[1], int(sys.argv[2])
    n = 0
    with bz2.open(path, "rb") as f:
        for _, e in ET.iterparse(f):
            if not e.tag.endswith("}page"):
                continue
            ns = e.find("{*}ns")
            text = e.find("{*}revision/{*}text")
            if ns is not None and ns.text == "0" and text is not None and text.text and not text.text.startswith("#"):
                for sent in re.split(r"(?<=。)", clean(text.text)):
                    s = sent.strip()
                    if 8 <= len(s) <= 80 and HIRAGANA.search(s) and not BAD.search(s):
                        print(s)
                        n += 1
                        if n >= limit:
                            return
            e.clear()


if __name__ == "__main__":
    main()
