// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <cstring>
#include <vector>
#ifdef __aarch64__
#include <arm_neon.h>
#endif

#include "hostlink.h"

namespace idroid::hostlink {

// One panel client's last picture, in the exact RGBA bytes it received. Compare
// while converting, not by folding pixels together: two equal changes eight
// pixels apart used to cancel, so an entire flat rectangle could stay stale.
struct PanelFrame {
  uint32_t width = 0, height = 0;
  std::vector<uint8_t> pixels;

  // The framebuffer has already checked the layout and holds the source for the scan.
  bool update(const Picture& p) {
    bool changed = width != p.width || height != p.height;
    width = p.width;
    height = p.height;
    pixels.resize(static_cast<size_t>(width) * height * 4);
    uint8_t* d = pixels.data();
    // No second framebuffer: leave an equal prefix alone, then just write the rest.
    auto put = [&](const uint8_t* rgba) {
      if (!changed && !std::memcmp(d, rgba, 4)) return;
      changed = true;
      std::memcpy(d, rgba, 4);
    };
#ifdef __aarch64__
    const uint8x16_t swiz = {2, 1, 0, 3, 6, 5, 4, 7, 10, 9, 8, 11, 14, 13, 12, 15};
    const uint8x16_t alpha = {0, 0, 0, 0xff, 0, 0, 0, 0xff, 0, 0, 0, 0xff, 0, 0, 0, 0xff};
    auto convert = [&](const uint8_t* s) { return vorrq_u8(vqtbl1q_u8(vld1q_u8(s), swiz), alpha); };
#endif
    for (uint32_t y = 0; y < height; ++y) {
      const uint8_t* s = p.pixels + y * p.bytes_per_row;
      if (p.rgba16f) {
        for (uint32_t x = 0; x < width; ++x, s += 8, d += 4) {
          _Float16 ch[4];
          std::memcpy(ch, s, sizeof ch);
          uint8_t rgba[4];
          for (int c = 0; c < 3; ++c) {
            float v = ch[c];
            rgba[c] = v > 0 ? (v >= 1 ? 255 : static_cast<uint8_t>(v * 255 + 0.5f)) : 0;
          }
          rgba[3] = 0xff;
          put(rgba);
        }
        continue;
      }
      uint32_t x = 0;
#ifdef __aarch64__
      for (; x + 16 <= width; x += 16, s += 64, d += 64) {
        const uint8x16_t v0 = convert(s), v1 = convert(s + 16), v2 = convert(s + 32), v3 = convert(s + 48);
        if (!changed) {
          const uint8x16_t lo = vorrq_u8(veorq_u8(v0, vld1q_u8(d)), veorq_u8(v1, vld1q_u8(d + 16)));
          const uint8x16_t hi = vorrq_u8(veorq_u8(v2, vld1q_u8(d + 32)), veorq_u8(v3, vld1q_u8(d + 48)));
          if (!vmaxvq_u8(vorrq_u8(lo, hi))) continue;
          changed = true;
        }
        vst1q_u8(d, v0);
        vst1q_u8(d + 16, v1);
        vst1q_u8(d + 32, v2);
        vst1q_u8(d + 48, v3);
      }
#endif
      for (; x < width; ++x, s += 4, d += 4) {
        const uint8_t rgba[4] = {s[2], s[1], s[0], 0xff};
        put(rgba);
      }
    }
    return changed;
  }
};

}  // namespace idroid::hostlink
