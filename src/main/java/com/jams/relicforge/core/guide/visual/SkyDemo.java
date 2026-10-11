package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.compose.SkyRules;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The sky powers (rf218, effect.SkyWorks): on the left a time power sweeps the sun down and the moon up, then the
 * day comes back; on the right a weather power rolls rain in and gives the old sky back after. Under each, the
 * world-wide wait before any relic may call that part of the sky again, and the game rule that turns them off.
 */
public final class SkyDemo extends Anim {
    private static final int ROUND = 160, DAY = 0xFF6FA8DC, NIGHT = 0xFF1A1A3A, SUN = 0xFFFFD24A, MOON = 0xFFE4DCF2,
            CLOUD = 0xFF9A9AAA, RAIN = 0xFF6FB4FF;

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float r = time(partial) % ROUND;
        int pw = (w - 6) / 2, sky = 62;
        time(c, x + 2, y + 2, pw, sky, r);
        weather(c, x + 4 + pw, y + 2, pw, sky, r);
        // The waits, ticking once a power has gone off.
        int timeLeft = (int) SkyRules.TIME_COOLDOWN_SECONDS - (r > 20 ? (int) ((r - 20) * 4) : 0);
        int weatherLeft = (int) SkyRules.WEATHER_COOLDOWN_SECONDS - (r > 20 ? (int) ((r - 20) * 2) : 0);
        int ly = y + sky + 6;
        Draw.centred(c, "guide.relicforge.ui.sky.time", x + 2 + pw / 2, ly, Draw.EMBER);
        Draw.centred(c, "guide.relicforge.ui.sky.weather", x + 4 + pw + pw / 2, ly, Draw.EMBER);
        Draw.centred(c, "guide.relicforge.ui.sky.wait", x + 2 + pw / 2, ly + 11, Draw.MUTED, Draw.clock(timeLeft));
        Draw.centred(c, "guide.relicforge.ui.sky.wait", x + 4 + pw + pw / 2, ly + 11, Draw.MUTED, Draw.clock(weatherLeft));
        c.tip(x + 2, y + 2, pw, sky + 28, "guide.relicforge.ui.sky.time.tip");
        c.tip(x + 4 + pw, y + 2, pw, sky + 28, "guide.relicforge.ui.sky.weather.tip");
        Draw.pill(c, "=/gamerule relicforgeSkyPowers", x + w / 2, y + h - 14, Draw.TEXT);
        c.tip(x + 2, y + h - 18, w - 4, 16, "guide.relicforge.ui.sky.rule.tip");
    }

    /** Day to night and back: the sky darkens as the sun sinks and the moon climbs. */
    private static void time(Canvas c, int px, int py, int pw, int sky, float r) {
        // 0: day; 20-50 sweep to night; held; 110-140 sweep back.
        double night = r < 20 ? 0 : r < 50 ? (r - 20) / 30 : r < 110 ? 1 : r < 140 ? 1 - (r - 110) / 30 : 0;
        c.fill(px, py, px + pw, py + sky, Draw.lerp(DAY, NIGHT, night));
        int cx = px + pw / 2, base = py + sky, rx = (int) (pw * 0.38), ry = sky - 20;
        // The sun goes from overhead down past the horizon as the moon comes up from below it; the ground hides both.
        c.clip(px, py, pw, sky - 8);
        double sun = night * Math.PI, moon = sun - Math.PI;
        Draw.disc(c, cx + Math.sin(sun) * rx, base - 8 - Math.cos(sun) * ry, 5, SUN);
        Draw.disc(c, cx + Math.sin(moon) * rx, base - 8 - Math.cos(moon) * ry, 4, MOON);
        c.unclip();
        if (night > 0.6) for (int s = 0; s < 6; s++) c.fill(px + 8 + s * 19, py + 6 + (s * 7) % 16, px + 9 + s * 19, py + 7 + (s * 7) % 16,
                Draw.alpha(Draw.WHITE, (night - 0.6) * 2));
        c.fill(px, base - 8, px + pw, base, 0xFF3A6A2A);
        c.fill(px, base - 8, px + pw, base - 7, 0xFF5A9A3A);
    }

    /** Clear to rain and back: clouds gather, rain falls, then they part. */
    private static void weather(Canvas c, int px, int py, int pw, int sky, float r) {
        double storm = r < 20 ? 0 : r < 40 ? (r - 20) / 20 : r < 120 ? 1 : r < 140 ? 1 - (r - 120) / 20 : 0;
        c.fill(px, py, px + pw, py + sky, Draw.lerp(DAY, 0xFF4A5060, storm));
        int base = py + sky;
        Draw.disc(c, px + pw - 18, py + 14, 5, Draw.alpha(SUN, 1 - storm));
        for (int k = 0; k < 4; k++) {
            int cx = (int) (px + 14 + k * (pw - 28) / 3.0), cy = py + 10 + (k % 2) * 4;
            int col = Draw.alpha(CLOUD, storm);
            c.fill(cx - 10, cy, cx + 10, cy + 6, col);
            c.fill(cx - 6, cy - 3, cx + 6, cy, col);
        }
        if (storm > 0.5) {
            for (int d = 0; d < 14; d++) {
                int dx = px + 4 + (d * 37) % (pw - 8);
                int dy = py + 20 + (int) ((r * 3 + d * 11) % (sky - 30));
                c.fill(dx, dy, dx + 1, dy + 3, Draw.alpha(RAIN, (storm - 0.5) * 2));
            }
        }
        c.fill(px, base - 8, px + pw, base, 0xFF3A6A2A);
        c.fill(px, base - 8, px + pw, base - 7, 0xFF5A9A3A);
    }
}
