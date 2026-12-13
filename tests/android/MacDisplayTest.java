// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.util.Arrays;
import java.util.Collections;

public final class MacDisplayTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void mode(MacDisplay d, String expected) {
        check(d.spec().equals(expected));
        check(d.mode().equals(expected.split("@")[0]));
    }

    public static void main(String[] args) {
        MacDisplay pad = MacDisplay.from(1600, 2560, 400);
        mode(pad, "2560x1600@400");
        mode(MacDisplay.from(3000, 1875, 400), pad.spec());
        mode(MacDisplay.from(0, 0, 0), "1920x1080@416");
        mode(MacDisplay.from(1921, 1081, 1001), "1920x1080@416");
        MacDisplay[] options = pad.choices();
        check(options.length == 3 && options[0] == pad);
        mode(options[1], "2048x1280@320");
        mode(options[2], "1920x1200@300");
        check(pad.scaled(100) == pad && pad.scaled(0) == pad && pad.scaled(999) == pad);
        check(MacDisplay.from(1280, 720, 400).choices().length == 1);
        check(MacDisplay.from(1600, 900, 400).choices().length == 2);
        mode(MacDisplay.from(2560, 1600, 120).scaled(75), "1920x1200@120");
        MacDisplay running = pad.scaled(80).effective(Collections.emptyList());
        check(pad.scaled(75).width == 1920 && running.width == 2048);
        mode(running.effective(Arrays.asList("--panel", "1800x1124@200", "--panel", "1600x1000@250")),
                "1600x1000@250");
        mode(running.effective(Arrays.asList("--panel", "2048x1280")), running.spec());
        for (String invalid : new String[]{"0x0", "320x4097", "1600x1000@1001", "bad", "12345678901x456"}) {
            try {
                pad.effective(Arrays.asList("--panel", invalid));
                throw new AssertionError(invalid);
            } catch (IllegalArgumentException expected) { }
        }
        for (int w = 1280; w < 4200; w += 37) for (int h = 720; h <= w; h += 29) {
            MacDisplay base = MacDisplay.from(w, h, 330);
            int last = Integer.MAX_VALUE;
            for (MacDisplay d : base.choices()) {
                check(d.width <= 2560 && d.width < last && d.width % 2 == 0 && d.height % 2 == 0);
                if (d != base) check(d.width >= 1280 && d.height >= 720);
                check(Math.abs(d.width * base.height - d.height * base.width) <= base.height + base.width);
                mode(base.scaled(d.percent), d.spec());
                last = d.width;
            }
        }
        System.out.println("MacDisplay: modes, bounds, aspect, boot snapshots and overrides passed");
    }
}
