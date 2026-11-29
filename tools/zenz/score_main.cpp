// 作業用：標準入力の「プロンプト<TAB>候補|候補…」ごとに点数を出す
#include <chrono>
#include <cstdio>
#include <iostream>
#include <sstream>
#include <string>
#include <vector>
#include "zenz.h"
int main(int argc, char** argv) {
    zenz_handle* h = zenz_open(argv[1], 4);
    if (!h) { fprintf(stderr, "open failed\n"); return 1; }
    std::string line;
    while (std::getline(std::cin, line)) {
        auto tab = line.find('\t');
        std::string prompt = line.substr(0, tab);
        std::vector<std::string> c; std::stringstream ss(line.substr(tab + 1)); std::string x;
        while (std::getline(ss, x, '|')) c.push_back(x);
        std::vector<const char*> cp; for (auto& s : c) cp.push_back(s.c_str());
        std::vector<float> out(c.size());
        auto t0 = std::chrono::steady_clock::now();
        zenz_score(h, prompt.c_str(), cp.data(), (int)cp.size(), out.data());
        auto ms = std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - t0).count() / 1000.0;
        printf("%.1fms", ms);
        for (size_t i = 0; i < c.size(); i++) printf("\t%s=%.2f", c[i].c_str(), out[i]);
        printf("\n");
    }
    zenz_close(h);
}
