// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The GPU host's loader route, not a claim about Vulkan's physical device or driver version. */
enum GpuDriver {
    SYSTEM("system", "the device's driver"),
    TURNIP("turnip", "Turnip loader"),
    UNKNOWN("unknown", "unconfirmed Vulkan loader");

    final String record, label;

    GpuDriver(String record, String label) {
        this.record = record;
        this.label = label;
    }

    // scripts/build-gpu.sh builds Turnip only for KGSL. The pinned Mesa's tu_knl.cc
    // (tu_enumerate_devices) rejects ENOENT here. An inconclusive check, including denied
    // metadata, should still let the driver try. Do not guess from Android's SoC strings.
    static boolean canTryTurnip(File kgsl) {
        try {
            return !Files.notExists(kgsl.toPath());
        } catch (SecurityException denied) {
            return true;
        }
    }

    // Only this launch, up to the listening line: neither a failed attempt nor a later
    // shader-compile helper's loader says what the host took. The shim can fall back to
    // the system loader even after gpu-host has accepted --driver.
    static GpuDriver ready(File log, long from, String ready, boolean requestedTurnip) {
        try (RandomAccessFile r = new RandomAccessFile(log, "r")) {
            long length = r.length();
            if (length <= from) return null;
            r.seek(from);
            byte[] bytes = new byte[(int) Math.min(length - from, 65536)];
            r.readFully(bytes);
            String output = new String(bytes, StandardCharsets.ISO_8859_1);
            int end = output.indexOf(ready);
            if (end < 0) return null;
            String startup = output.substring(0, end);
            if (!requestedTurnip && !startup.contains("gpu-host: Vulkan through the driver in "))
                return SYSTEM;
            for (String line : startup.split("\n")) {
                if (line.startsWith("libidroid_vulkan: no driver ") && line.endsWith(": the system's"))
                    return SYSTEM;
                if (line.startsWith("libidroid_vulkan: the driver "))
                    return line.endsWith("/libvulkan_freedreno.so") ? TURNIP : UNKNOWN;
            }
            return UNKNOWN;
        } catch (IOException e) {
            return null;
        }
    }
}
