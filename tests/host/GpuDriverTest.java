// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class GpuDriverTest {
    private static final String LISTEN = "gpu-host: listening on @dev.idroid.panel.gpu\n";
    private static final String PROBE = "gpu-host: listening on @dev.idroid.panel.gpu-probe\n";
    private static final String SHIM = "gpu-host: Vulkan through the driver in /lib/\n";
    private static final String TURNIP = "libidroid_vulkan: the driver /lib/libvulkan_freedreno.so\n";
    private static final String FALLBACK = "libidroid_vulkan: no driver /lib/libvulkan_freedreno.so: the system's\n";

    private static void expect(File log, String old, String output, String listen, boolean requested,
                               GpuDriver want) throws IOException {
        Files.write(log.toPath(), (old + output).getBytes(StandardCharsets.UTF_8));
        long from = old.getBytes(StandardCharsets.UTF_8).length;
        GpuDriver got = GpuDriver.ready(log, from, listen, requested);
        if (got != want) throw new AssertionError("got " + got + " instead of " + want);
    }

    public static void main(String[] args) throws IOException {
        File dir = Files.createTempDirectory("gpu-driver").toFile();
        File file = new File(dir, "fixture");
        try {
            if (GpuDriver.canTryTurnip(file)) throw new AssertionError("definitely absent");
            Files.createFile(file.toPath());
            if (!GpuDriver.canTryTurnip(file)) throw new AssertionError("present");
            // ENOTDIR is inconclusive, not ENOENT. Keep the old fallback on uncertain devices.
            if (!GpuDriver.canTryTurnip(new File(file, "child"))) throw new AssertionError("unknown");

            for (String ready : new String[]{LISTEN, PROBE}) {
                expect(file, "", ready, ready, false, GpuDriver.SYSTEM);
                expect(file, "", SHIM + TURNIP + ready, ready, true, GpuDriver.TURNIP);
                expect(file, SHIM + TURNIP, SHIM + FALLBACK + ready, ready, true, GpuDriver.SYSTEM);
                expect(file, SHIM + FALLBACK, SHIM + TURNIP + ready, ready, true, GpuDriver.TURNIP);
                expect(file, SHIM + TURNIP + ready, "", ready, true, null);
                expect(file, "", SHIM + FALLBACK, ready, true, null);
                expect(file, "", SHIM + FALLBACK + ready + TURNIP, ready, true, GpuDriver.SYSTEM);
                expect(file, "", SHIM + TURNIP + ready + FALLBACK, ready, true, GpuDriver.TURNIP);
                expect(file, "", SHIM + ready, ready, true, GpuDriver.UNKNOWN);
                expect(file, "", SHIM + "libidroid_vulkan: the driver /lib/other.so\n" + ready,
                        ready, false, GpuDriver.UNKNOWN);
            }
            expect(file, "", PROBE, LISTEN, false, null);
            expect(file, "", LISTEN, PROBE, false, null);
        } finally {
            Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(dir.toPath());
        }
        System.out.println("GpuDriverTest passed: KGSL availability, boot/probe routing and fallback");
    }
}
