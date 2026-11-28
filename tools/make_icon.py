#!/usr/bin/env python3
"""アプリのアイコン（立体的なキーに「あ」）を作る。

「あ」の形は M PLUS Rounded 1c Bold（SIL Open Font License）の字形を図形にしたもの。

同じ図形から、Android のベクター画像（アダプティブアイコン）と、確認用の SVG を書き出す。
  python3 tools/make_icon.py [--preview out.svg]
座標は 108×108（アダプティブアイコンの大きさ。中央の直径 66 が必ず見える範囲）。
"""
import argparse
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"

OUTLINE = "#6B4E4A"


def circle(cx, cy, r):
    return ellipse(cx, cy, r, r)


def ellipse(cx, cy, rx, ry):
    return (f"M{cx - rx:g},{cy:g} a{rx:g},{ry:g} 0 1,0 {2 * rx:g},0 "
            f"a{rx:g},{ry:g} 0 1,0 {-2 * rx:g},0 Z")


def rrect(x, y, w, h, r):
    return (f"M{x + r:g},{y:g} h{w - 2 * r:g} a{r:g},{r:g} 0 0,1 {r:g},{r:g} v{h - 2 * r:g} "
            f"a{r:g},{r:g} 0 0,1 {-r:g},{r:g} h{-(w - 2 * r):g} a{r:g},{r:g} 0 0,1 {-r:g},{-r:g} "
            f"v{-(h - 2 * r):g} a{r:g},{r:g} 0 0,1 {r:g},{-r:g} Z")


def star(cx, cy, r):
    """4つの角のきらきら。"""
    k = r * 0.28
    return (f"M{cx:g},{cy - r:g} Q{cx + k:g},{cy - k:g} {cx + r:g},{cy:g} "
            f"Q{cx + k:g},{cy + k:g} {cx:g},{cy + r:g} Q{cx - k:g},{cy + k:g} {cx - r:g},{cy:g} "
            f"Q{cx - k:g},{cy - k:g} {cx:g},{cy - r:g} Z")


# 「あ」の字形（M PLUS Rounded 1c Bold、中心 (54,52)・高さ 25 に合わせた座標）
GLYPH_A = "M48.84 52.97Q45.69 54.71 45.69 57.47Q45.69 58.76 46.29 59.44Q46.89 60.13 47.98 60.13Q48.5 60.13 48.79 60.07Q49.04 60.02 49.04 59.76V53.11Q49.04 53.02 48.97 52.98Q48.9 52.94 48.84 52.97ZM55.63 51.45Q54.2 51.45 52.83 51.68Q52.57 51.73 52.57 51.96V57.75Q52.57 57.81 52.65 57.85Q52.74 57.9 52.77 57.84Q55.23 55.55 56.84 51.76Q56.87 51.68 56.82 51.58Q56.78 51.48 56.69 51.48Q56.35 51.45 55.63 51.45ZM47.61 63.4Q45.09 63.4 43.57 61.89Q42.05 60.39 42.05 57.84Q42.05 54.97 43.83 52.72Q45.6 50.47 48.84 49.3Q49.04 49.21 49.04 48.98V46.06Q49.04 45.8 48.79 45.8H44.83Q44.2 45.8 43.76 45.36Q43.31 44.92 43.31 44.29Q43.31 43.65 43.76 43.21Q44.2 42.77 44.83 42.77H48.79Q49.04 42.77 49.04 42.51V41.13Q49.04 40.47 49.52 39.99Q49.99 39.5 50.65 39.5H50.93Q51.59 39.5 52.08 39.99Q52.57 40.47 52.57 41.13V42.51Q52.57 42.77 52.8 42.77H63.17Q63.8 42.77 64.24 43.21Q64.69 43.65 64.69 44.29Q64.69 44.92 64.24 45.36Q63.8 45.8 63.17 45.8H52.8Q52.57 45.8 52.57 46.06V48.15Q52.57 48.41 52.8 48.35Q53.91 48.21 55.63 48.21Q60.56 48.21 63.26 50.36Q65.95 52.51 65.95 56.23Q65.95 59.13 64.16 61.28Q62.37 63.43 59.19 64.43Q58.56 64.63 57.97 64.27Q57.38 63.91 57.18 63.25L57.12 63.14Q56.92 62.54 57.25 61.95Q57.58 61.36 58.21 61.13Q60.13 60.39 61.22 59.1Q62.31 57.81 62.31 56.23Q62.31 53.74 60.42 52.54Q60.25 52.45 60.13 52.65Q58.13 57.72 54.7 60.56Q51.28 63.4 47.61 63.4Z"

KEY_TOP = "#9B8CFF"
KEY_BOTTOM = "#6A5CFF"


# (path, fill, stroke, strokeWidth, alpha)。fill が "KEY" ならキーのグラデーション
def foreground():
    return [
        # 丸く切り抜かれても角がはみ出さないよう、中央の円（半径 33）の内側に収める
        (rrect(29, 35, 50, 44, 13), "#C9BEFF", None, 0, 1),   # キーの影（厚み）
        (rrect(29, 30, 50, 44, 13), "KEY", None, 0, 1),       # キーの上面
        (rrect(36, 35, 36, 30, 9), "#FFFFFF", None, 0, 0.22),  # 上面のくぼみ（光）
        (GLYPH_A, "#FFFFFF", None, 0, 1),
    ]


def monochrome():
    """テーマアイコン用（1色）。キーの形と「あ」。"""
    return [
        (rrect(29, 30, 50, 44, 13), None, "#000000", 2.6, 1),
        (GLYPH_A, "#000000", None, 0, 1),
    ]


BG_TOP = "#F6F3FF"
BG_BOTTOM = "#ECE7FF"


def vector_xml(paths, background=False):
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
             '    xmlns:aapt="http://schemas.android.com/aapt"',
             '    android:width="108dp" android:height="108dp"',
             '    android:viewportWidth="108" android:viewportHeight="108">']
    if background:
        lines += ['    <path android:pathData="M0,0 h108 v108 h-108 Z">',
                  '        <aapt:attr name="android:fillColor">',
                  '            <gradient android:type="linear" android:startX="0" android:startY="0" android:endX="0" android:endY="108"',
                  f'                android:startColor="{BG_TOP}" android:endColor="{BG_BOTTOM}" />',
                  '        </aapt:attr>',
                  '    </path>']
    for d, fill, stroke, sw, alpha in paths:
        attrs = [f'android:pathData="{d}"']
        if fill == "KEY":
            lines.append("    <path " + attrs[0] + ">")
            lines += ['        <aapt:attr name="android:fillColor">',
                      '            <gradient android:type="linear" android:startX="0" android:startY="30" android:endX="0" android:endY="74"',
                      f'                android:startColor="{KEY_TOP}" android:endColor="{KEY_BOTTOM}" />',
                      '        </aapt:attr>',
                      '    </path>']
            continue
        if fill:
            attrs.append(f'android:fillColor="{fill}"')
            if alpha < 1:
                attrs.append(f'android:fillAlpha="{alpha}"')
        if stroke:
            attrs += [f'android:strokeColor="{stroke}"', f'android:strokeWidth="{sw}"',
                      'android:strokeLineCap="round"', 'android:strokeLineJoin="round"']
        lines.append("    <path " + " ".join(attrs) + " />")
    lines.append("</vector>")
    return "\n".join(lines) + "\n"


def svg(paths):
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="432" height="432">',
           '<defs><linearGradient id="bg" x1="0" y1="0" x2="0" y2="1">'
           f'<stop offset="0" stop-color="{BG_TOP}"/><stop offset="1" stop-color="{BG_BOTTOM}"/></linearGradient>'
           '<linearGradient id="key" x1="0" y1="0" x2="0" y2="1">'
           f'<stop offset="0" stop-color="{KEY_TOP}"/><stop offset="1" stop-color="{KEY_BOTTOM}"/></linearGradient>'
           '<clipPath id="c"><circle cx="54" cy="54" r="54"/></clipPath></defs>',
           '<g clip-path="url(#c)"><rect width="108" height="108" fill="url(#bg)"/>']
    for d, fill, stroke, sw, alpha in paths:
        a = f'fill="{"url(#key)" if fill == "KEY" else (fill or "none")}"'
        if fill and alpha < 1:
            a += f' fill-opacity="{alpha}"'
        if stroke:
            a += f' stroke="{stroke}" stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round"'
        out.append(f'<path d="{d}" {a}/>')
    out.append("</g></svg>")
    return "\n".join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--preview", type=Path)
    a = ap.parse_args()
    (RES / "drawable").mkdir(parents=True, exist_ok=True)
    (RES / "mipmap-anydpi-v26").mkdir(parents=True, exist_ok=True)
    (RES / "drawable" / "ic_launcher_foreground.xml").write_text(vector_xml(foreground()))
    (RES / "drawable" / "ic_launcher_background.xml").write_text(vector_xml([], background=True))
    (RES / "drawable" / "ic_launcher_monochrome.xml").write_text(vector_xml(monochrome()))
    (RES / "mipmap-anydpi-v26" / "ic_launcher.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@drawable/ic_launcher_background" />\n'
        '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
        '</adaptive-icon>\n')
    if a.preview:
        a.preview.write_text(svg(foreground()))


if __name__ == "__main__":
    main()
