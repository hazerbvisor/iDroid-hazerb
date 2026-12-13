// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The original one-axis Crown and a two-axis Mac pointer share the 20-byte IDCR record. */
final class PanelWheel {
    private static final int WHEEL = 0x52434449; // 'IDCR'
    private static final float POINTS_PER_STEP = 12f;

    private PanelWheel() {}

    static ByteBuffer crown(float turn) {
        return packet(0f, turn, 0);
    }

    static ByteBuffer desktop(float horizontal, float vertical) {
        // Android's positive VSCROLL is up; the panel link's positive turn is down.
        // Keep fractional steps from precision wheels and external touchpads.
        float x = horizontal * POINTS_PER_STEP, y = -vertical * POINTS_PER_STEP;
        if (!(x > -4096f && x < 4096f && y > -4096f && y < 4096f) || (x == 0f && y == 0f)) return null;
        return packet(x, y, 1);
    }

    private static ByteBuffer packet(float x, float y, int target) {
        return ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(WHEEL).putFloat(y).putFloat(x).putInt(target).putInt(0);
    }
}
