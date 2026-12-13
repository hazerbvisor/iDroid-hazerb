// SPDX-License-Identifier: GPL-3.0-or-later

package dev.hazerb.panel;

import android.graphics.Canvas;
import android.graphics.Paint;

/** Hazerb Lab's launcher mark, assembling during the guest's first frames. */
final class BootAnimation {
    static final float WIDTH = 48, TOP = -20, BOTTOM = 20, INTRO = 1.2f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    void draw(Canvas canvas, float cx, float cy, float unit, float t) {
        int save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(unit, unit);
        canvas.skew(-0.2f, 0);
        float slide = Math.max(0, 1 - t / 0.55f);
        float y = slide * slide * 8;
        fill.setColor(0xFF50E7C5);
        canvas.drawRect(-20, -20 - y, -8, 20 - y, fill);
        fill.setColor(0xFF8C99FF);
        canvas.drawRect(8, -20 + y, 20, 20 + y, fill);
        float half = Math.max(0, Math.min(1, (t - 0.25f) / 0.35f)) * 8;
        fill.setColor(0xFFFFFFFF);
        canvas.drawRect(-half, -5, half, 5, fill);
        canvas.restoreToCount(save);
    }
}
