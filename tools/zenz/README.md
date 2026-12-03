# zenz（AI のかな漢字変換モデル）で候補を選び直す実験

もじもじの変換の候補を、azooKey の zenz（GPT-2 系の小さな言語モデル、CC BY-SA 4.0）に選び直させたら賢くなるかを測った記録。
**今はアプリに入れていない**（効果が小さく、モデルのダウンロード・速さ・電池の負担に見合わないため）。

## 結果（2026-11-29、core/src/test/resources/eval.tsv の45文）
| 方法 | 正解 | 1回の時間（パソコン・4スレッド） |
|---|---|---|
| 辞書＋品詞のつながりだけ（v0.8） | 31 | 数ms |
| ＋文脈のデータ（v0.9、context.tsv） | 38 | 数ms |
| ＋zenz-v3.2-xsmall（21MB）で選び直し（差が3以上のときだけ） | 39 | 約80ms |
| ＋zenz-v3.2-small（74MB）で選び直し（差が2以上のときだけ） | 40 | 約240ms |

- 候補は `CandidateEngine.sentenceAlternatives`（いちばん良い並びの語を1つずつ同じ読みの別の語に入れ替えた文、最大16）
- 残った間違いの多くは「なにか／何か」「ほうが／方が」のような書き方の違い。xsmall・small とも「公園で講演を聞いた」「貴社の記者が汽車で」は直せなかった

## 動かし方
- llama.cpp は zenz のトークナイザー（gpt2-small-japanese-char）に対応した azooKey 版が必要：
  `git clone --depth 1 --branch b9637-azookey.1 https://github.com/azooKey/llama.cpp`（MIT）
- `cmake -B build -DBUILD_SHARED_LIBS=OFF -DLLAMA_CURL=OFF -DLLAMA_BUILD_COMMON=OFF ... && cmake --build build --target llama`
- `g++ -O2 -std=c++17 -I. -I<llama>/include -I<llama>/ggml/include score_main.cpp zenz.cpp <llama>/build/src/libllama.a <llama>/build/ggml/src/libggml*.a -lpthread -fopenmp -o zenzscore`
- モデル：https://huggingface.co/Miwa-Keita/zenz-v3.2-xsmall-gguf（ggml-model-Q5_K_M.gguf）
- 候補の書き出し：`ALT_OUT=alts.tsv KEYBOARD_DICT=mozc.dict ./gradlew -p core test --tests keyboard.core.ConversionEval`
- 点数：`cut -f1,3 alts.tsv | ./zenzscore model.gguf`

## プロンプトの形（zenz-v3、azooKey の ZenzPromptBuilder と同じ）
`[ 左の文脈]  読み（カタカナ）  候補 </s>`。プロンプトは BOS 付き、候補は BOS なし＋EOS。空白は全角に、改行は消す。

## Wikipedia で文脈のデータを大きくした結果（2026-12-03）
- `tools/extract_wikipedia.py` で jawiki の pages-articles の1つ目（約11万記事）から 152万文を取り出し、Tatoeba と合わせて `tools/build_context_model.py`（MIN_COUNT=3）で作った → 107万行・18MB
- 正解：調整に使った45文 38 → 38、調整に使っていない40文（eval2.tsv）35 → 35。変わらず
- 残った間違いは「美味しい／おいしい」のような書き方の違いが中心で、データを増やしても直らない。サイズに見合わないので入れていない

## 問題を増やして比べ直した結果（2026-12-04）
例文（Tatoeba）の10文に1文をテスト用に除いて作り直し（HOLDOUT=10）、問題を増やして比べた。読みは tools/make_eval.py で Mozc の辞書から付けた。

| 文脈のデータ | 会話300文 | Wikipedia300文 | 45文 | 40文 | 合計 | 大きさ |
|---|---|---|---|---|---|---|
| なし | 195 | 162 | 31 | 32 | 420 | 0 |
| 例文だけ（今） | **204** | 156 | **38** | 35 | 433 | 2MB |
| 例文＋Wikipedia（MIN_COUNT=3） | 188 | 173 | 38 | 35 | 434 | 17MB |
| 例文×5＋Wikipedia（MIN_COUNT=3） | 198 | **173** | 37 | 35 | **443** | 22MB |
| 例文×10＋Wikipedia（MIN_COUNT=5） | 201 | 168 | 37 | 35 | 441 | 15MB |
| 例文×5＋Wikipedia（MIN_COUNT=10） | 195 | 165 | 37 | 35 | 432 | 5MB |

- Wikipedia を足すと、説明文・固い文は +17 上がるが、会話文は −6 下がる。小さくすると効果がなくなる
- 22MB をそのままメモリに置くと重いので、使うなら mmap できる形（辞書と同じやり方）にする必要がある
- 会話300文・Wikipedia300文は core/src/test/resources に入れ、CI で毎回測る
