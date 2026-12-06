// OffArk's own code (Apache-2.0). Test program for the PC check of the Android build (README.md):
//   offark-translate-cli <config.yml> [<second-config.yml>] < sentences.txt
// One sentence per input line; prints "<ms> ms | <translation>" for each. With two configs it pivots
// (first model, then the second one), like the app does for pairs without English.
#include <chrono>
#include <fstream>
#include <iostream>
#include <sstream>
#include <string>

#include "offark_translate.h"

static std::string readFile(const char *p) {
  std::ifstream f(p);
  std::stringstream s;
  s << f.rdbuf();
  return s.str();
}

static long long ms(std::chrono::steady_clock::time_point a, std::chrono::steady_clock::time_point b) {
  return std::chrono::duration_cast<std::chrono::milliseconds>(b - a).count();
}

int main(int argc, char **argv) {
  if (argc < 2) {
    std::cerr << "usage: offark-translate-cli <config.yml> [<second-config.yml>] < sentences.txt\n";
    return 2;
  }
  auto t0 = std::chrono::steady_clock::now();
  void *m = offark::loadModel(readFile(argv[1]));
  void *m2 = argc > 2 ? offark::loadModel(readFile(argv[2])) : nullptr;
  std::cerr << "load " << ms(t0, std::chrono::steady_clock::now()) << " ms\n";
  std::string line;
  while (std::getline(std::cin, line)) {
    if (!line.empty() && line.back() == '\r') line.pop_back();
    if (line.empty()) continue;
    auto a = std::chrono::steady_clock::now();
    std::string out = offark::translate(m, m2, line);
    std::cout << ms(a, std::chrono::steady_clock::now()) << " ms | " << out << std::endl;
  }
  offark::freeModel(m);
  if (m2 != nullptr) offark::freeModel(m2);
  std::cerr << "freed\n";
  return 0;
}
