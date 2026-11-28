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


# 「あ」の字形（M PLUS Rounded 1c Bold、中心 (54,50)・高さ 32 に合わせた座標）
GLYPH_A = "M47.4 51.24Q43.36 53.48 43.36 57Q43.36 58.65 44.13 59.53Q44.9 60.41 46.3 60.41Q46.96 60.41 47.32 60.33Q47.66 60.26 47.66 59.93V51.42Q47.66 51.31 47.56 51.26Q47.47 51.2 47.4 51.24ZM56.09 49.29Q54.26 49.29 52.5 49.59Q52.17 49.66 52.17 49.95V57.36Q52.17 57.44 52.28 57.49Q52.39 57.55 52.42 57.47Q55.58 54.54 57.63 49.7Q57.67 49.59 57.61 49.46Q57.56 49.33 57.45 49.33Q57.01 49.29 56.09 49.29ZM45.82 64.59Q42.59 64.59 40.65 62.66Q38.71 60.74 38.71 57.47Q38.71 53.81 40.98 50.93Q43.25 48.05 47.4 46.54Q47.66 46.43 47.66 46.14V42.4Q47.66 42.07 47.32 42.07H42.26Q41.46 42.07 40.89 41.5Q40.32 40.93 40.32 40.12Q40.32 39.32 40.89 38.75Q41.46 38.18 42.26 38.18H47.32Q47.66 38.18 47.66 37.85V36.09Q47.66 35.25 48.26 34.62Q48.87 34 49.71 34H50.08Q50.92 34 51.54 34.62Q52.17 35.25 52.17 36.09V37.85Q52.17 38.18 52.46 38.18H65.74Q66.54 38.18 67.11 38.75Q67.68 39.32 67.68 40.12Q67.68 40.93 67.11 41.5Q66.54 42.07 65.74 42.07H52.46Q52.17 42.07 52.17 42.4V45.08Q52.17 45.41 52.46 45.33Q53.89 45.15 56.09 45.15Q62.4 45.15 65.85 47.9Q69.29 50.65 69.29 55.42Q69.29 59.12 67 61.87Q64.71 64.62 60.64 65.91Q59.83 66.17 59.08 65.71Q58.33 65.25 58.07 64.4L58 64.26Q57.74 63.49 58.16 62.74Q58.58 61.98 59.39 61.69Q61.85 60.74 63.24 59.09Q64.64 57.44 64.64 55.42Q64.64 52.23 62.22 50.69Q62 50.58 61.85 50.83Q59.28 57.33 54.9 60.96Q50.52 64.59 45.82 64.59Z"

KEY_TOP = "#9B8CFF"
KEY_BOTTOM = "#6A5CFF"


# (path, fill, stroke, strokeWidth, alpha)。fill が "KEY" ならキーのグラデーション
def foreground():
    return [
        (rrect(22, 29, 64, 58, 17), "#C9BEFF", None, 0, 1),   # キーの影（厚み）
        (rrect(22, 21, 64, 58, 17), "KEY", None, 0, 1),       # キーの上面
        (rrect(31, 28, 46, 38, 12), "#FFFFFF", None, 0, 0.22),  # 上面のくぼみ（光）
        (GLYPH_A, "#FFFFFF", None, 0, 1),
    ]


def monochrome():
    """テーマアイコン用（1色）。キーの形と「あ」。"""
    return [
        (rrect(22, 21, 64, 58, 17), None, "#000000", 3, 1),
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
                      '            <gradient android:type="linear" android:startX="0" android:startY="21" android:endX="0" android:endY="79"',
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
