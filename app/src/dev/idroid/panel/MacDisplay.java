// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One boot's macOS desktop. The guest and GPU host must always agree on the pixel size. */
final class MacDisplay {
    static final String PREFS = "mac-display", SCALE = "percent";
    private static final Pattern PANEL = Pattern.compile("([0-9]{1,4})x([0-9]{1,4})(?:@([0-9]{1,4}))?");
    final int width, height, ppi, percent;

    private MacDisplay(int width, int height, int ppi, int percent) {
        this.width = width;
        this.height = height;
        this.ppi = ppi;
        this.percent = percent;
    }

    /** 100% is the existing capped landscape mode, not necessarily the physical screen. */
    static MacDisplay from(int width, int height, int densityDpi) {
        int w = Math.max(width, height), h = Math.min(width, height);
        if (w < 1280 || h < 720) { w = 1920; h = 1080; }
        if (w > 2560) {
            h = Math.round(h * (2560f / w));
            w = 2560;
        }
        int ppi = densityDpi >= 120 && densityDpi <= 1000 ? densityDpi : 416;
        return new MacDisplay(w & ~1, h & ~1, ppi, 100);
    }

    /** Keep even dimensions and approximately the same physical size in the guest's display timing. */
    MacDisplay scaled(int requested) {
        if (percent != 100 || (requested != 80 && requested != 75)) return this;
        int w = 2 * Math.round(width * requested / 200f);
        int h = 2 * Math.round(height * requested / 200f);
        if (w < 1280 || h < 720) return this;
        return new MacDisplay(w, h, Math.max(120, Math.round(ppi * requested / 100f)), requested);
    }

    MacDisplay[] choices() {
        MacDisplay balanced = scaled(80), reduced = scaled(75);
        if (balanced == this) return new MacDisplay[]{this};
        return reduced == this ? new MacDisplay[]{this, balanced} : new MacDisplay[]{this, balanced, reduced};
    }

    /** A developer's explicit --panel in ikernel.args overrides the preference for both processes. */
    MacDisplay effective(List<String> args) {
        int i = args.lastIndexOf("--panel");
        if (i < 0) return this;
        if (i + 1 < args.size()) {
            Matcher m = PANEL.matcher(args.get(i + 1));
            if (m.matches()) {
                int w = Integer.parseInt(m.group(1)), h = Integer.parseInt(m.group(2));
                int p = m.group(3) != null ? Integer.parseInt(m.group(3)) : ppi;
                if (w >= 320 && w <= 4096 && h >= 320 && h <= 4096 && p >= 120 && p <= 1000)
                    return new MacDisplay(w, h, p, 0);
            }
        }
        throw new IllegalArgumentException("Invalid --panel");
    }

    String mode() { return width + "x" + height; }
    String spec() { return mode() + "@" + ppi; }
}
