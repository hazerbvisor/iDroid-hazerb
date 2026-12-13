// SPDX-License-Identifier: GPL-3.0-or-later

// The panel's exact RGBA duplicate check. Run with scripts/test-host.sh, or
// c++ -std=gnu++20 -O2 tests/host/panelframetest.cpp -o /tmp/panelframetest
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

#include "../../kernel/panel_frame.h"

using namespace idroid::hostlink;

static void check(bool ok, const char* what) {
  if (!ok) {
    fprintf(stderr, "FAIL: %s\n", what);
    std::exit(1);
  }
}

int main() {
  PanelFrame frame;
  // Misaligned source, padded stride, tight final row and a 3-pixel scalar tail.
  constexpr uint32_t width = 67, height = 5, stride = width * 4 + 7;
  std::vector<uint8_t> src(1 + (height - 1) * stride + width * 4);
  Picture p{src.data() + 1, width, height, stride, false};
  auto pixel = [&](uint32_t x, uint32_t y) { return src.data() + 1 + y * stride + x * 4; };
  check(frame.update(p), "first black frame");
  check(!frame.update(p), "identical black frame");
  // Every changed 16-pixel group has identical first/second halves. The previous
  // NEON hash XORed them together, so this repaint was indistinguishable from black.
  for (unsigned y = 1; y < 4; ++y)
    for (unsigned x = 16; x < 48; ++x) {
      uint8_t* b = pixel(x, y);
      b[0] = 10;
      b[1] = 23;
      b[2] = 45;
    }
  check(frame.update(p), "32-pixel-wide solid rectangle without cursor motion");
  for (unsigned y = 0; y < height; ++y)
    for (unsigned x = 0; x < width; ++x) {
      const uint8_t* b = pixel(x, y);
      const uint8_t* r = frame.pixels.data() + (y * width + x) * 4;
      check(r[0] == b[2] && r[1] == b[1] && r[2] == b[0] && r[3] == 255, "RGBA bytes");
    }
  check(!frame.update(p), "identical rectangle");
  src[1 + width * 4] = 99;
  pixel(21, 1)[3] = pixel(66, 4)[3] = 11;
  check(!frame.update(p), "row padding and source alpha are invisible");
  pixel(1, 2)[1] = pixel(9, 2)[1] = 123;
  check(frame.update(p), "two equal changes eight pixels apart");
  for (unsigned x = 0; x < width; ++x) {
    pixel(x, 4)[0] ^= 1;
    check(frame.update(p) && !frame.update(p), "any single pixel, including last row and tail");
  }
  std::vector<uint8_t> flat(64, 0);
  check(frame.update({flat.data(), 16, 1, 64, false}), "shrink");
  check(frame.update({flat.data(), 8, 2, 32, false}), "geometry-only change with identical bytes");
  check(frame.width == 8 && frame.height == 2 && frame.pixels.size() == 64, "new shape");
  check(!frame.update({flat.data(), 8, 2, 32, false}), "same short rows");
  const _Float16 half[] = {-1, static_cast<_Float16>(0.5f), 2, 0};
  std::memcpy(src.data() + 1, half, sizeof half);
  const Picture fp{src.data() + 1, 1, 1, 8, true};
  check(frame.update(fp) && frame.pixels == std::vector<uint8_t>{0, 128, 255, 255}, "RGBA16F conversion");
  check(!frame.update(fp), "identical RGBA16F");
  const uint8_t bgra[] = {255, 128, 0, 0};
  check(!frame.update({bgra, 1, 1, 4, false}), "same visible picture across source formats");
  PanelFrame fresh;
  check(fresh.update(fp), "a new client gets the first frame");
  puts("ok panel frame change detection");
}
