// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The wire layout is also read by kernel/hostlink.cpp. */
public final class PanelWheelTest {
    private static void check(ByteBuffer packet, float x, float y, int target) {
        ByteBuffer wire = ByteBuffer.wrap(packet.array()).order(ByteOrder.LITTLE_ENDIAN);
        if (wire.remaining() != 20 || wire.getInt() != 0x52434449
                || wire.getFloat() != y || wire.getFloat() != x || wire.getInt() != target || wire.getInt() != 0)
            throw new AssertionError("Incorrect IDCR record");
    }

    private static void ignore(float x, float y) {
        if (PanelWheel.desktop(x, y) != null) throw new AssertionError("Accepted " + x + ", " + y);
    }

    public static void main(String[] args) {
        check(PanelWheel.crown(-1.25f), 0f, -1.25f, 0);
        check(PanelWheel.desktop(0f, -1f), 0f, 12f, 1);
        check(PanelWheel.desktop(0f, 1f), 0f, -12f, 1);
        check(PanelWheel.desktop(1f, 0f), 12f, 0f, 1);
        check(PanelWheel.desktop(-0.25f, 0.125f), -3f, -1.5f, 1);
        ignore(0f, 0f);
        ignore(Float.NaN, 1f);
        ignore(1f, Float.POSITIVE_INFINITY);
        ignore(-400f, 0f);
        ignore(0f, 400f);
        System.out.println("Panel wheel: 10 checks passed");
    }
}
