// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Launch options only. The device check in gpu/README.md verifies the rendered result. */
public final class GpuSurfaceModeTest {
    private static void check(boolean mac, boolean copy, List<String> debug, String... expected) {
        List<String> prefix = Arrays.asList("gpu-host", "--driver", "test-driver");
        List<String> command = new ArrayList<>(prefix);
        GpuSurfaceMode.appendFlags(command, Collections.unmodifiableList(debug), mac, copy);
        List<String> wanted = new ArrayList<>(prefix);
        Collections.addAll(wanted, expected);
        if (!wanted.equals(command)) throw new AssertionError(command + " != " + wanted);
    }

    public static void main(String[] args) {
        List<String> none = Collections.emptyList();
        check(true, false, none, "-v");
        check(false, true, none, "-v"); // Preference retained after switching away from Mac.
        check(true, true, none, "--surface-ram", "0", "-v");
        check(true, true, Arrays.asList("--trace-draws"), "--surface-ram", "0", "--trace-draws");
        check(true, true, Arrays.asList("-v", "--surface-ram", "512"), "-v", "--surface-ram", "512");
        check(true, false, Arrays.asList("--surface-ram", "0"), "--surface-ram", "0");
        check(false, true, Arrays.asList("--trace"), "--trace");
        System.out.println("GPU surface mode: 7 checks passed");
    }
}
