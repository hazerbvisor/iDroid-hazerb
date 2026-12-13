// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import dev.idroid.panel.PerformanceOverlay.Sample;

/** Host checks with the app classes and android.jar on the classpath. No device required. */
public final class PerformanceOverlayTest {
    private static final long SECOND = 1_000_000_000L;

    private static void checkLine(Sample sample, int hz, String expected) {
        if (!sample.valid) throw new AssertionError("unexpected counter reset");
        String actual = PerformanceOverlay.formatFirstLine(sample, hz);
        if (!actual.equals(expected)) throw new AssertionError(actual);
    }

    public static void main(String[] args) {
        Sample gpu = Sample.compute(10, 100, 4, 4, SECOND * 3 / 2, true, null, "system");
        checkLine(gpu, 120, "Deliv 60 fps | Mode 120 Hz | GPU/system");
        checkLine(Sample.compute(100, 100, 4, 4, SECOND, true, gpu.path, null),
                120, "Deliv 0 fps | Mode 120 Hz | GPU/system");
        checkLine(Sample.compute(100, 100, 4, 19, SECOND / 2, true, gpu.path, null),
                60, "Deliv 30 fps | Mode 60 Hz | CPU/link");
        Sample mixed = Sample.compute(100, 130, 19, 39, SECOND, true, gpu.path, null);
        checkLine(mixed, 90, "Mixed G:30 L:20 | Mode 90 Hz");
        checkLine(Sample.compute(130, 130, 39, 39, SECOND, true, mixed.path, null),
                0, "Deliv 0 fps | Mode -- | --");
        checkLine(Sample.compute(130, 130, 39, 39, SECOND, false, gpu.path, null),
                0, "Deliv -- | Mode -- | offline");
        if (Sample.compute(130, 0, 39, 39, SECOND, true, null, null).valid
                || Sample.compute(130, 130, 39, 0, SECOND, true, null, null).valid
                || Sample.compute(0, 1, 0, 0, 0, true, null, null).valid)
            throw new AssertionError("invalid sample accepted");
    }
}
