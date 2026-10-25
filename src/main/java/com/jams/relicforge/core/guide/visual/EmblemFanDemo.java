package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.emblem.EmblemRules;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.ui.EmblemFan;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.core.ui.RadialArt;

/**
 * Picking from an emblem (Emblems step 5), with the radial menu's own placing ({@link EmblemFan}): the pointer rests on
 * the emblem's wedge, the wheel shrinks aside and the emblem's relics open as their own ring, the one used last under
 * the pointer; a click picks another. Then the Next-in-emblem key steps through them with the menu closed.
 */
public final class EmblemFanDemo extends Anim {
    private static final String[] WHEEL = {"rare", "common", null, "uncommon", null, "fabled", "rare", null, "common", null};
    private static final String[] MEMBERS = {"rare", "fabled", "uncommon", "mythic"};
    private static final int SLOT = 2, LAST = 0, PICK = 2, PERIOD = 200;
    private static final int RGB = EmblemPurposes.COLOURS[0];

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        float t = time(partial) % PERIOD;
        RadialArt.Layout wheel = new RadialArt.Layout(62, 62, 18, 36, 118);
        EmblemFan.Geometry g = EmblemFan.of(wheel, SLOT, WHEEL.length, MEMBERS.length, LAST, w, h + RadialArt.HOTBAR);
        RadialArt.Layout f0 = g.fan();
        // Open 0 to 1 from tick 26 to 36; the click at 70 picks and the menu closes.
        float open = t < 26 ? 0 : t < 36 ? (t - 26) / 10f : t < 72 ? 1 : t < 78 ? 1 - (t - 72) / 6f : 0;
        float ease = open * open * (3 - 2 * open);
        double ws = 1 + (g.wheelScale() - 1) * ease;
        int wx = x + Math.round(62 + (g.wheelX() - 62) * ease), wy = y + Math.round(62 + (g.wheelY() - 62) * ease);
        // The wheel's soft halo stays inside the picture.
        wx = Math.max(wx, x + (int) Math.round(36 * ws) + RadialArt.PUSH + RadialArt.NUMBERS + 6);
        RadialArt.Layout l = new RadialArt.Layout(wx, wy, (int) Math.round(18 * ws), (int) Math.round(36 * ws), 0);
        int picked = t >= 70 ? PICK : LAST;
        int hovered = t > 14 && t < 40 ? SLOT : -1;
        RadialArt.Slot[] slots = new RadialArt.Slot[WHEEL.length];
        float[] push = new float[WHEEL.length];
        for (int i = 0; i < WHEEL.length; i++) {
            boolean emblem = i == SLOT;
            slots[i] = emblem ? new RadialArt.Slot(true, Draw.rank(MEMBERS[picked]) & 0xFFFFFF, true, false, false, 0)
                    : WHEEL[i] == null ? RadialArt.Slot.EMPTY : new RadialArt.Slot(true, Draw.rank(WHEEL[i]) & 0xFFFFFF, false, false, false, 0);
            push[i] = i == hovered ? 1 : 0;
        }
        RadialArt.draw(c::fill, l, slots, hovered, push);
        float iconScale = (float) (0.75 * ws);
        for (int i = 0; i < WHEEL.length; i++) {
            int[] p = RadialArt.at(l, i, WHEEL.length, l.iconRadius() + RadialArt.PUSH * push[i]);
            int half = Math.round(8 * iconScale);
            if (i == SLOT) {
                c.icon(Icon.of("emblem"), p[0] - half, p[1] - half, iconScale);
                for (int m = 0; m < MEMBERS.length; m++) c.fill(p[0] - 7 + m * 4, p[1] + half, p[0] - 4 + m * 4, p[1] + half + 2, Draw.rank(MEMBERS[m]));
            } else if (WHEEL[i] != null) c.icon(Icon.relic(WHEEL[i]), p[0] - half, p[1] - half, iconScale);
        }
        // The pointer: out to the emblem's wedge, rests, then into the fan to the member it picks.
        int[] wedge = RadialArt.at(new RadialArt.Layout(x + 62, y + 62, 18, 36, 0), SLOT, WHEEL.length, 27);
        int halo = f0.rOut() + RadialArt.PUSH + RadialArt.NUMBERS + 6;
        int fcx = Math.max(x + halo, Math.min(x + w - halo, x + f0.cx())), fcy = Math.max(y + halo, Math.min(y + h - halo, y + f0.cy()));
        RadialArt.Layout fan = new RadialArt.Layout(fcx, fcy, f0.rIn(), f0.rOut(), 0);
        int px, py;
        if (open > 0) {
            float s = 0.6f + 0.4f * ease;
            RadialArt.Layout fl = new RadialArt.Layout(fan.cx(), fan.cy(), Math.round(fan.rIn() * s), Math.round(fan.rOut() * s), 0);
            RadialArt.Slot[] ms = new RadialArt.Slot[MEMBERS.length];
            float[] mp = new float[MEMBERS.length];
            int over = t >= 50 && t < 72 ? PICK : -1;
            for (int m = 0; m < MEMBERS.length; m++) {
                ms[m] = new RadialArt.Slot(true, Draw.rank(MEMBERS[m]) & 0xFFFFFF, m == picked, false, false, 0);
                mp[m] = m == over ? 1 : 0;
            }
            Draw.line(c, fl.cx(), fl.cy(), wx, wy, Draw.alpha(0xFF000000 | RGB, 0.6 * ease), 1);
            RadialArt.draw(c::fill, fl, ms, over, mp, g.turn());
            RadialArt.resonance(c::fill, fl, RGB, EmblemRules.ringLight(MEMBERS.length), 0.5 + 0.5 * Math.sin(t / 6));
            for (int m = 0; m < MEMBERS.length; m++) {
                int[] q = RadialArt.at(fl, m, MEMBERS.length, fl.iconRadius() + RadialArt.PUSH * mp[m], g.turn());
                c.icon(Icon.relic(MEMBERS[m]), q[0] - 8, q[1] - 8, 1);
                int[] n = RadialArt.at(fl, m, MEMBERS.length, fl.numberRadius() + RadialArt.PUSH * mp[m], g.turn());
                String num = Canvas.literal(String.valueOf(m + 1));
                c.text(num, n[0] - c.width(num) / 2 + 1, n[1] - 4, m == picked ? 0xFFFFD24A : m == over ? Draw.WHITE : 0xFF8A8070);
            }
            c.icon(Icon.relic(MEMBERS[over >= 0 ? over : picked]), fl.cx() - 8, fl.cy() - 8, 1);
            int[] target = RadialArt.at(fan, PICK, MEMBERS.length, fan.iconRadius(), g.turn());
            float go = Math.max(0, Math.min(1, (t - 40) / 10f));
            px = Math.round(wedge[0] + (target[0] - wedge[0]) * go);
            py = Math.round(wedge[1] + (target[1] - wedge[1]) * go);
        } else {
            float out = t >= 72 ? 0 : Math.min(1, t / 14f);
            px = Math.round(x + 62 + (wedge[0] - x - 62) * out);
            py = Math.round(y + 62 + (wedge[1] - y - 62) * out);
        }
        if (t < 72) Draw.cursor(c, px + 2, py + 2, t > 66 && t < 72);
        if (t < 26 && t > 14) Draw.centred(c, "guide.relicforge.ui.emblem.rest", x + 62, y + h - 10, Draw.MUTED);
        // With the menu closed: the HUD's member pips, and the Next-in-emblem key stepping through them.
        if (t >= 84) {
            int step = (int) ((t - 84) / 24), member = (PICK + step) % MEMBERS.length;
            boolean down = t >= 108 && (t - 84) % 24 < 4;
            int hx = x + 150, hy = y + 34;
            ForgeFrame.plaque(c::fill, hx - 4, hy - 4, 72, 52, RGB);
            c.icon(Icon.relic(MEMBERS[member]), hx + 30, hy + 10, 1.5f);
            for (int m = 0; m < MEMBERS.length; m++) {
                int py0 = hy + 4 + m * 9;
                c.fill(hx + 14, py0, hx + 20, py0 + 6, m == member ? Draw.rank(MEMBERS[m]) : Draw.alpha(Draw.rank(MEMBERS[m]), 0.35));
                if (m == member) c.fill(hx + 12, py0 + 2, hx + 13, py0 + 4, Draw.WHITE);
            }
            c.text(Canvas.literal((member + 1) + "/" + MEMBERS.length), hx + 50, hy + 4, Draw.TEXT);
            Draw.key(c, "guide.relicforge.ui.key.next_in_emblem", hx + 14, hy + 56, down);
            c.text("guide.relicforge.ui.emblem.next", hx + 30, hy + 58, Draw.MUTED);
        }
    }
}
