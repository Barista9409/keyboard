// zenz（かな漢字変換用の小さな言語モデル）で、変換候補に点数を付ける。
// llama.cpp を使う。プロンプトの形は azooKey の Zenzai（zenz-v3）と同じ：
//   [ 左の文脈]  読み（カタカナ）  候補 </s>
// 候補ごとに「プロンプトのあとに候補が続く確率」の対数を返す（大きいほど自然）。
#include "zenz.h"

#include <cmath>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "llama.h"

struct zenz_handle {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
    const llama_vocab* vocab = nullptr;
    int n_vocab = 0;
};

static std::vector<llama_token> tokenize(const llama_vocab* vocab, const std::string& text, bool bos) {
    std::vector<llama_token> out(text.size() + 4);
    int n = llama_tokenize(vocab, text.c_str(), (int32_t)text.size(), out.data(), (int32_t)out.size(), bos, false);
    if (n < 0) {
        out.resize(-n);
        n = llama_tokenize(vocab, text.c_str(), (int32_t)text.size(), out.data(), (int32_t)out.size(), bos, false);
    }
    out.resize(n < 0 ? 0 : n);
    return out;
}

static void log_softmax_at(const float* logits, int n_vocab, llama_token tok, double* out) {
    float mx = logits[0];
    for (int i = 1; i < n_vocab; i++) mx = logits[i] > mx ? logits[i] : mx;
    double sum = 0;
    for (int i = 0; i < n_vocab; i++) sum += std::exp((double)logits[i] - mx);
    *out += (double)logits[tok] - mx - std::log(sum);
}

static void quiet_log(ggml_log_level, const char*, void*) {}

extern "C" zenz_handle* zenz_open(const char* path, int threads) {
    if (!getenv("ZENZ_DEBUG")) llama_log_set(quiet_log, nullptr);
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    zenz_handle* h = new zenz_handle();
    h->model = llama_model_load_from_file(path, mp);
    if (!h->model) { delete h; return nullptr; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 256;
    cp.n_batch = 256;
    cp.n_ubatch = 256;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    h->ctx = llama_init_from_model(h->model, cp);
    if (!h->ctx) { llama_model_free(h->model); delete h; return nullptr; }
    h->vocab = llama_model_get_vocab(h->model);
    h->n_vocab = llama_vocab_n_tokens(h->vocab);
    return h;
}

extern "C" void zenz_close(zenz_handle* h) {
    if (!h) return;
    if (h->ctx) llama_free(h->ctx);
    if (h->model) llama_model_free(h->model);
    delete h;
}

// 空白は全角に（zenz のトークナイザーに合わせる）、改行は消す
static std::string preprocess(const char* s) {
    std::string out;
    for (const char* p = s; *p; p++) {
        if (*p == ' ') out += "\xE3\x80\x80";
        else if (*p != '\n') out += *p;
    }
    return out;
}

extern "C" int zenz_score(zenz_handle* h, const char* prompt, const char** cands, int n, float* out) {
    if (!h) return -1;
    llama_memory_t mem = llama_get_memory(h->ctx);
    llama_memory_clear(mem, true);
    std::vector<llama_token> p = tokenize(h->vocab, preprocess(prompt), true);
    if (p.empty() || (int)p.size() > 200) return -1;
    // プロンプトを1回だけ計算し、候補ごとに続きを足しては消す
    llama_batch batch = llama_batch_init(256, 0, 1);
    batch.n_tokens = 0;
    for (size_t i = 0; i < p.size(); i++) {
        batch.token[i] = p[i];
        batch.pos[i] = (llama_pos)i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = (i + 1 == p.size());
        batch.n_tokens++;
    }
    if (llama_decode(h->ctx, batch) != 0) { llama_batch_free(batch); return -1; }
    std::vector<float> last(llama_get_logits_ith(h->ctx, -1), llama_get_logits_ith(h->ctx, -1) + h->n_vocab);
    const llama_token eos = llama_vocab_eos(h->vocab);
    for (int c = 0; c < n; c++) {
        std::vector<llama_token> t = tokenize(h->vocab, preprocess(cands[c]), false);
        t.push_back(eos);
        if (p.size() + t.size() > 250) { out[c] = -1e9f; continue; }
        double score = 0;
        log_softmax_at(last.data(), h->n_vocab, t[0], &score);
        if (t.size() > 1) {
            batch.n_tokens = 0;
            for (size_t i = 0; i + 1 < t.size(); i++) {
                batch.token[i] = t[i];
                batch.pos[i] = (llama_pos)(p.size() + i);
                batch.n_seq_id[i] = 1;
                batch.seq_id[i][0] = 0;
                batch.logits[i] = true;
                batch.n_tokens++;
            }
            if (llama_decode(h->ctx, batch) != 0) { out[c] = -1e9f; llama_memory_seq_rm(mem, 0, (llama_pos)p.size(), -1); continue; }
            for (size_t i = 0; i + 1 < t.size(); i++) {
                log_softmax_at(llama_get_logits_ith(h->ctx, (int32_t)i), h->n_vocab, t[i + 1], &score);
            }
            llama_memory_seq_rm(mem, 0, (llama_pos)p.size(), -1);
        }
        out[c] = (float)score;
    }
    llama_batch_free(batch);
    return 0;
}
