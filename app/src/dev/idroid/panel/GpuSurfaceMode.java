// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.util.Collections;
import java.util.List;

/** Options for the GPU host, not the guest kernel. Do not change the Vulkan driver or disable Metal. */
final class GpuSurfaceMode {
    static final String PREF = "mac_copy_surfaces";

    private GpuSurfaceMode() { }

    static void appendFlags(List<String> command, List<String> debug, boolean mac, boolean copy) {
        // A developer's explicit --surface-ram in gpu-host.args always wins. Zero makes
        // gpu-host use copied IOSurfaces instead of its shared, cached surface arena.
        if (mac && copy && !debug.contains("--surface-ram"))
            Collections.addAll(command, "--surface-ram", "0");
        if (debug.isEmpty()) command.add("-v"); else command.addAll(debug);
    }
}
