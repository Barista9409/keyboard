#!/usr/bin/env python3
"""Mozc の辞書（dictionary_oss）を、キーボードアプリが読むバイナリ形式に変換する。

使い方:
  python3 tools/build_mozc_dict.py --fetch --out app/build/generated/dictAssets/mozc.dict
    --fetch       Mozc のリポジトリ（下の MOZC_COMMIT）から辞書をダウンロードする（キャッシュあり）
    --src DIR     ダウンロード済みの dictionary_oss のフォルダを使う

形式（リトルエンディアン）。読みのバイナリサーチと品詞の接続コストを引くだけの単純な作り:
  "KBDIC001"                       8バイト
  int32 N（品詞IDの数）, int32 読みの数, int32 語の数, int32 読みの文字数, int32 表記の文字数
  int16[N*N]  接続コスト（前の語の右ID * N + 次の語の左ID）
  int32[読みの数+1] 読みの開始位置（文字単位）, char16[...] 読み（UTF-16 の並び順でソート済み）
  int32[読みの数+1] 語の開始番号（読みごと。語はコストの小さい順）
  int16[語の数] 左ID, int16[語の数] 右ID, int16[語の数] コスト
  int32[語の数+1] 表記の開始位置（文字単位）, char16[...] 表記
"""
import argparse
import os
import struct
import sys
import urllib.request
from array import array
from pathlib import Path

MOZC_COMMIT = "add20269d1d3ad433139364dd6f5444c0f3a6c92"
BASE = f"https://raw.githubusercontent.com/google/mozc/{MOZC_COMMIT}/src/data/dictionary_oss"
FILES = [f"dictionary{i:02d}.txt" for i in range(10)] + ["connection_single_column.txt"]


def fetch(cache: Path) -> Path:
    cache.mkdir(parents=True, exist_ok=True)
    for name in FILES:
        dst = cache / name
        if dst.exists() and dst.stat().st_size > 0:
            continue
        print(f"download {name}", file=sys.stderr)
        tmp = dst.with_suffix(".part")
        urllib.request.urlretrieve(f"{BASE}/{name}", tmp)
        tmp.rename(dst)
    return cache


def u16key(s: str) -> bytes:
    return s.encode("utf-16-be")


def build(src: Path, out: Path):
    # 接続コスト
    with open(src / "connection_single_column.txt", encoding="utf-8") as f:
        n = int(f.readline())
        matrix = array("h")
        for line in f:
            v = int(line)
            if not -32768 <= v <= 32767:
                v = max(-32768, min(32767, v))
            matrix.append(v)
    assert len(matrix) == n * n, (len(matrix), n)

    # 辞書
    by_reading: dict[str, list[tuple[int, int, int, str]]] = {}
    for i in range(10):
        with open(src / f"dictionary{i:02d}.txt", encoding="utf-8") as f:
            for line in f:
                cols = line.rstrip("\n").split("\t")
                if len(cols) < 5:
                    continue
                reading, lid, rid, cost, surface = cols[0], int(cols[1]), int(cols[2]), int(cols[3]), cols[4]
                cost = min(cost, 32767)
                by_reading.setdefault(reading, []).append((cost, lid, rid, surface))

    readings = sorted(by_reading, key=u16key)
    r_off = array("i", [0])
    r_chars = []
    e_start = array("i", [0])
    lids, rids, costs = array("h"), array("h"), array("h")
    s_off = array("i", [0])
    s_chars = []
    r_len = 0
    s_len = 0
    for r in readings:
        r_chars.append(r)
        r_len += len(r.encode("utf-16-le")) // 2
        r_off.append(r_len)
        seen = set()
        for cost, lid, rid, surface in sorted(by_reading[r]):
            if (lid, rid, surface) in seen:
                continue
            seen.add((lid, rid, surface))
            lids.append(lid)
            rids.append(rid)
            costs.append(cost)
            s_chars.append(surface)
            s_len += len(surface.encode("utf-16-le")) // 2
            s_off.append(s_len)
        e_start.append(len(lids))

    if sys.byteorder != "little":
        for a in (matrix, r_off, e_start, lids, rids, costs, s_off):
            a.byteswap()

    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = out.with_suffix(".part")
    with open(tmp, "wb") as f:
        f.write(b"KBDIC001")
        f.write(struct.pack("<5i", n, len(readings), len(lids), r_len, s_len))
        matrix.tofile(f)
        r_off.tofile(f)
        f.write("".join(r_chars).encode("utf-16-le"))
        e_start.tofile(f)
        lids.tofile(f)
        rids.tofile(f)
        costs.tofile(f)
        s_off.tofile(f)
        f.write("".join(s_chars).encode("utf-16-le"))
    tmp.replace(out)
    print(f"{out}: ids={n} readings={len(readings)} words={len(lids)} size={out.stat().st_size / 1e6:.1f}MB", file=sys.stderr)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", type=Path)
    ap.add_argument("--fetch", action="store_true")
    ap.add_argument("--cache", type=Path, default=Path(os.environ.get("MOZC_CACHE", Path.home() / ".cache" / f"mozc-{MOZC_COMMIT}")))
    ap.add_argument("--out", type=Path, required=True)
    a = ap.parse_args()
    src = a.src or (fetch(a.cache) if a.fetch else None)
    if src is None:
        ap.error("--src か --fetch を指定してください")
    build(src, a.out)


if __name__ == "__main__":
    main()
