# 正解率のテストの問題を作る：文に Mozc の辞書で読みを付ける（使い方：python3 tools/make_eval.py <Mozc の辞書のフォルダ> 文のファイル 飛ばす行数 作る数 > 問題.tsv）
import sys, random, re, unicodedata, bz2, collections
from array import array
sys.path.insert(0, '/home/user/keyboard/tools')
import build_context_model as b
from pathlib import Path
mozc = Path(sys.argv[1]); src = sys.argv[2]; skip = int(sys.argv[3]); want = int(sys.argv[4])
with open(mozc / "connection_single_column.txt", encoding="utf-8") as f:
    n = int(f.readline()); conn = array("i", (int(x) for x in f.read().split()))
lex = collections.defaultdict(list)
for i in range(10):
    for line in open(mozc / f"dictionary{i:02d}.txt", encoding="utf-8"):
        c = line.rstrip("\n").split("\t")
        if len(c) >= 5 and len(c[4]) <= 16:
            lex[c[4]].append((int(c[1]), int(c[2]), int(c[3]), c[0]))
for s in lex: lex[s] = sorted(lex[s], key=lambda x: x[2])[:4]
def seg(text):
    L=len(text); best=[dict() for _ in range(L+1)]; best[0][0]=(0,None,None,None)
    for i in range(L):
        if not best[i]: continue
        cands=[]
        for j in range(i+1, min(L,i+16)+1):
            for lid,rid,cost,rd in lex.get(text[i:j],()): cands.append((j,lid,rid,cost,rd))
        for j,lid,rid,cost,rd in cands:
            bc=None
            for prid,(pc,_,_,_) in best[i].items():
                t=pc+conn[prid*n+lid]+cost
                if bc is None or t<bc[0]: bc=(t,(i,prid),text[i:j],rd)
            cur=best[j].get(rid)
            if cur is None or bc[0]<cur[0]: best[j][rid]=bc
    if not best[L]: return None
    rid=min(best[L], key=lambda r: best[L][r][0]+conn[r*n]); pos=L; out=[]
    while pos>0:
        c,back,s,rd=best[pos][rid]; out.append(rd); pos,rid=back
    return ''.join(out[::-1])
random.seed(1)
lines=[]
with open(src,encoding='utf-8') as f:
    for k,l in enumerate(f):
        if k<skip: continue
        l=unicodedata.normalize('NFKC',l.strip()).rstrip('。')
        if 8<=len(l)<=22 and re.fullmatch(r'[ぁ-ゟァ-ー一-鿿々、]+',l) and '、' not in l: lines.append(l)
random.shuffle(lines)
out=0
for l in lines:
    r=seg(l)
    if r and re.fullmatch(r'[ぁ-ゟー]+',r):
        print(f"{r}\t{l}"); out+=1
        if out>=want: break
