// zenz で変換候補に点数を付ける（zenz.cpp）。実験用（tools/zenz/README.md）。
#pragma once
#ifdef __cplusplus
extern "C" {
#endif

typedef struct zenz_handle zenz_handle;

/** モデル（gguf）を開く。失敗したら NULL。 */
zenz_handle* zenz_open(const char* path, int threads);
void zenz_close(zenz_handle* h);

/**
 * prompt（ 文脈  読み  まで）に続く候補 cands[0..n) の対数確率を out に入れる。
 * 成功で 0。
 */
int zenz_score(zenz_handle* h, const char* prompt, const char** cands, int n, float* out);

#ifdef __cplusplus
}
#endif
