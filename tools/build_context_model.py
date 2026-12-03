#!/usr/bin/env python3
"""文脈のデータ（data/dictionary/context.tsv）を作る。「一緒に使われやすい言葉の組み合わせ」を数えたもの。

変換のとき、この組み合わせになる候補を選ばれやすくする（例：箸で食べる・雨が降る・講演を聞く）。

使うデータ：
  - Tatoeba の日本語の例文（jpn_sentences.tsv.bz2、CC BY 2.0 FR）
  - 例文を単語に分けるのに Mozc の辞書（dictionary_oss）と接続コストを使う（表記から引くビタビ探索）

数える組み合わせ：
  1. となり合う2語（前の語に漢字かカタカナがあるもの）
  2. ひらがなの語（助詞など）を3つまで挟んだ、漢字かカタカナのある語どうし（雨｜が｜降っ → 雨・降っ）
MIN_COUNT 回以上出た組み合わせだけを出力する。今はひらがなで書くことが多い語（下さい・出来る・良い など）は数えない。

使い方：python3 tools/build_context_model.py <Mozc の辞書のフォルダ> jpn_sentences.tsv.bz2 wiki.txt > data/dictionary/context.tsv
  （wiki.txt は tools/extract_wikipedia.py で作る。MIN_COUNT=3 で3回以上の組み合わせだけ）
出力：語1<TAB>語2<TAB>回数
"""
import bz2
import multiprocessing
import os
import collections
import re
import sys
import unicodedata
from array import array
from pathlib import Path

MAX_LEN = 16
PER_SURFACE = 4
UNKNOWN_ID = 1851
UNKNOWN_COST = 9000
HAS_CONTENT = re.compile(r"[㐀-鿿ァ-ヺー豈-﫿々〆]")
HIRAGANA = re.compile(r"^[ぁ-ゟー]+$")

# 今はひらがなで書くことが多い語。例文は古めの書き方が多いので、これらの組み合わせは数えない
STYLE_SKIP = set("""下さい 下さ 下さる 出来 出来る 出来た 出来ない 良い 良く 良かっ 知れ 知れない 置い 置き 置く 来 来た 来る 来て 方 事 物 様 為 又 位 頃 迄 程 等 殆ど 沢山
有難う 有り難う 御座い 御座います 致し 致します 頂き 頂く 頂い 戴 貰っ 貰う 欲しい 居る 居 居た 居ます 見る 見 見て 見た 行く 行っ 行き 無い 無く 色々 所 時 中 内 上 後 前 今 次第 且つ 尚 但し 及び 若しくは 宜しく 一寸 何故 何処 誰 何 此処 其処 此の 其の 彼の 是非 勿論 全て 未だ 既に 更に 再び 余り 大分 随分 一緒""".split())


def load(mozc: Path):
    with open(mozc / "connection_single_column.txt", encoding="utf-8") as f:
        n = int(f.readline())
        conn = array("i", (int(x) for x in f.read().split()))
    lex = collections.defaultdict(list)
    for i in range(10):
        with open(mozc / f"dictionary{i:02d}.txt", encoding="utf-8") as f:
            for line in f:
                c = line.rstrip("\n").split("\t")
                if len(c) < 5:
                    continue
                s = c[4]
                if len(s) > MAX_LEN:
                    continue
                lex[s].append((int(c[1]), int(c[2]), int(c[3])))
    for s in lex:
        lex[s] = sorted(lex[s], key=lambda x: x[2])[:PER_SURFACE]
    return n, conn, lex


def char_class(ch):
    if "0" <= ch <= "9" or "０" <= ch <= "９":
        return "d"
    if ch.isascii() and ch.isalpha():
        return "a"
    return None


def segment(text, n, conn, lex):
    L = len(text)
    # best[i] = (cost, prev_index, surface, rid)
    best = [dict() for _ in range(L + 1)]
    best[0][0] = (0, None, None)  # rid -> (cost, back, surface)
    for i in range(L):
        if not best[i]:
            continue
        cands = []
        for j in range(i + 1, min(L, i + MAX_LEN) + 1):
            s = text[i:j]
            for lid, rid, cost in lex.get(s, ()):
                cands.append((j, s, lid, rid, cost))
        # 数字・英字は続きをまとめて1語に
        k = char_class(text[i])
        if k:
            j = i + 1
            while j < L and char_class(text[j]) == k:
                j += 1
            cands.append((j, text[i:j], UNKNOWN_ID, UNKNOWN_ID, 3000))
        cands.append((i + 1, text[i], UNKNOWN_ID, UNKNOWN_ID, UNKNOWN_COST))
        for j, s, lid, rid, cost in cands:
            bestc = None
            for prid, (pc, _, _) in best[i].items():
                t = pc + conn[prid * n + lid] + cost
                if bestc is None or t < bestc[0]:
                    bestc = (t, (i, prid), s)
            cur = best[j].get(rid)
            if cur is None or bestc[0] < cur[0]:
                best[j][rid] = bestc
    if not best[L]:
        return []
    rid = min(best[L], key=lambda r: best[L][r][0] + conn[r * n])
    out = []
    pos = L
    while pos > 0:
        c, back, s = best[pos][rid]
        out.append(s)
        pos, rid = back
    return out[::-1]


_G = {}


def _init(mozc):
    _G["n"], _G["conn"], _G["lex"] = load(Path(mozc))


def count_chunk(lines):
    """文の束を単語に分けて、組み合わせと語の回数を数える（別のプロセスで動く）。"""
    n, conn, lex = _G["n"], _G["conn"], _G["lex"]
    counts = collections.Counter()
    unigrams = collections.Counter()
    for text in lines:
        for sent in re.split(r"[。！？!?「」『』（）()、,，\s]+", unicodedata.normalize("NFKC", text)):
            if not sent:
                continue
            words = segment(sent, n, conn, lex)
            unigrams.update(words)
            last_content, gap = None, 0
            for a, b in zip([None] + words, words):
                # となり合う2語：前の語に漢字かカタカナがあるもの（助詞のあとの語には付けない：は｜死 を防ぐ）
                if a is not None and HAS_CONTENT.search(a) and a not in STYLE_SKIP and b not in STYLE_SKIP:
                    counts[(a, b)] += 1
                if HAS_CONTENT.search(b):
                    if last_content is not None and a != last_content and gap <= 3 \
                            and last_content not in STYLE_SKIP and b not in STYLE_SKIP:
                        counts[(last_content, b)] += 1
                    last_content, gap = b, 0
                elif HIRAGANA.match(b):
                    gap += 1
                else:
                    last_content, gap = None, 0
    return counts, unigrams


def read_corpus(path):
    """Tatoeba の jpn_sentences.tsv.bz2（3列目が文）か、1行1文のテキスト（.txt か .txt.bz2）。
    HOLDOUT=10 なら、10文に1文をテスト用に残して使わない（正解率を公平に測るため）。"""
    holdout = int(os.environ.get("HOLDOUT", "0"))
    opener = bz2.open if path.endswith(".bz2") else open
    with opener(path, "rt", encoding="utf-8") as f:
        for k, line in enumerate(f):
            if holdout and k % holdout == 0:
                continue
            line = line.rstrip("\n")
            if ".tsv" in path:
                c = line.split("\t")
                if len(c) >= 3:
                    yield c[2]
            elif line:
                yield line


def chunks(it, size):
    buf = []
    for x in it:
        buf.append(x)
        if len(buf) >= size:
            yield buf
            buf = []
    if buf:
        yield buf


def main():
    mozc, args = sys.argv[1], sys.argv[2:]
    # 「ファイル*重み」で、そのコーパスの回数を重み倍にして足す（例：jpn.tsv.bz2*5 で会話の例文を5倍に）
    corpora = [(a.rsplit("*", 1)[0], int(a.rsplit("*", 1)[1])) if "*" in a else (a, 1) for a in args]
    min_count = int(os.environ.get("MIN_COUNT", "3"))
    counts = collections.Counter()
    unigrams = collections.Counter()
    with multiprocessing.Pool(os.cpu_count(), initializer=_init, initargs=(mozc,)) as pool:
        for path, weight in corpora:
            done = 0
            for c, u in pool.imap_unordered(count_chunk, chunks(read_corpus(path), 5000)):
                if weight != 1:
                    c = collections.Counter({k: v * weight for k, v in c.items()})
                    u = collections.Counter({k: v * weight for k, v in u.items()})
                counts.update(c)
                unigrams.update(u)
                done += 5000
                if done % 100000 == 0:
                    print(f"{path}: {done} 文", file=sys.stderr)
    pairs = [(a, b, m) for (a, b), m in counts.items() if m >= min_count]
    used = {w for a, b, _ in pairs for w in (a, b)}
    print("# 語1<TAB>語2<TAB>回数、語1 が空の行は語の回数。tools/build_context_model.py で作る"
          "（Tatoeba CC BY 2.0 FR と Wikipedia 日本語版 CC BY-SA 4.0 の文を Mozc の辞書で単語に分けて数えた）")
    print(f"\t#total\t{sum(unigrams.values())}")
    for w in sorted(used):
        print(f"\t{w}\t{unigrams[w]}")
    for a, b, m in sorted(pairs, key=lambda x: -x[2]):
        print(f"{a}\t{b}\t{m}")


if __name__ == "__main__":
    main()
