#!/usr/bin/env python3
"""アプリのアイコン（柔らかいアニメ調のキーボードのキャラクター）を作る。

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


# (path, fill, stroke, strokeWidth, alpha)
def foreground():
    p = []
    # 影（ふんわり）
    p.append((ellipse(54, 82, 20, 3.2), "#E8B9B0", None, 0, 0.55))
    # 体：丸い四角（クリーム色）
    p.append((rrect(30, 32, 48, 48, 15), "#FFFBF5", OUTLINE, 2.4, 1))
    # 頭のぴょこっとした毛（アホ毛）
    p.append(("M52,32 C51,26 55,23 58,25 C55,25 54,28 55,32", "#FFFBF5", OUTLINE, 2.0, 1))
    # キー3つ（パステル）
    p.append((rrect(36, 66, 11, 8, 2.8), "#FFC4D3", OUTLINE, 1.5, 1))
    p.append((rrect(48.5, 66, 11, 8, 2.8), "#BDEBD6", OUTLINE, 1.5, 1))
    p.append((rrect(61, 66, 11, 8, 2.8), "#BFDDFF", OUTLINE, 1.5, 1))
    # ほっぺ
    p.append((ellipse(38.5, 58, 4.2, 2.5), "#FF9FB2", None, 0, 0.6))
    p.append((ellipse(69.5, 58, 4.2, 2.5), "#FF9FB2", None, 0, 0.6))
    # 目（大きめ・縦長）
    p.append((ellipse(45, 50, 4.4, 5.8), "#4A3633", None, 0, 1))
    p.append((ellipse(63, 50, 4.4, 5.8), "#4A3633", None, 0, 1))
    # 瞳の下の明るい色
    p.append((ellipse(45, 53, 2.8, 2.2), "#8C6A9E", None, 0, 0.85))
    p.append((ellipse(63, 53, 2.8, 2.2), "#8C6A9E", None, 0, 0.85))
    # ハイライト
    p.append((circle(46.6, 47.6, 1.9), "#FFFFFF", None, 0, 1))
    p.append((circle(64.6, 47.6, 1.9), "#FFFFFF", None, 0, 1))
    p.append((circle(43.6, 53.2, 0.9), "#FFFFFF", None, 0, 1))
    p.append((circle(61.6, 53.2, 0.9), "#FFFFFF", None, 0, 1))
    # 口（にっこり）
    p.append(("M50.6,58.4 Q54,62 57.4,58.4", None, OUTLINE, 1.6, 1))
    # きらきら
    p.append((star(80, 30, 5), "#FFD66B", None, 0, 1))
    p.append((star(26, 40, 3), "#FFC4D3", None, 0, 1))
    return p


def monochrome():
    """テーマアイコン用（1色）。体の形と顔だけ。"""
    p = []
    p.append((rrect(30, 32, 48, 48, 15), None, "#000000", 2.6, 1))
    p.append((ellipse(45, 50, 4.4, 5.8), "#000000", None, 0, 1))
    p.append((ellipse(63, 50, 4.4, 5.8), "#000000", None, 0, 1))
    p.append(("M50.6,58.4 Q54,62 57.4,58.4", None, "#000000", 1.8, 1))
    p.append((rrect(36, 66, 11, 8, 2.8), None, "#000000", 1.6, 1))
    p.append((rrect(48.5, 66, 11, 8, 2.8), None, "#000000", 1.6, 1))
    p.append((rrect(61, 66, 11, 8, 2.8), None, "#000000", 1.6, 1))
    return p


BG_TOP = "#FFE3EC"
BG_BOTTOM = "#E6E0FF"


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
                  '    </path>',
                  # 背景の水玉
                  f'    <path android:fillColor="#FFFFFF" android:fillAlpha="0.45" android:pathData="{circle(20, 86, 9)} {circle(90, 18, 7)} {circle(92, 80, 4)}" />']
    for d, fill, stroke, sw, alpha in paths:
        attrs = [f'android:pathData="{d}"']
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
           '<clipPath id="c"><circle cx="54" cy="54" r="54"/></clipPath></defs>',
           '<g clip-path="url(#c)"><rect width="108" height="108" fill="url(#bg)"/>',
           f'<path d="{circle(20, 86, 9)} {circle(90, 18, 7)} {circle(92, 80, 4)}" fill="#fff" fill-opacity="0.45"/>']
    for d, fill, stroke, sw, alpha in paths:
        a = f'fill="{fill or "none"}"'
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
