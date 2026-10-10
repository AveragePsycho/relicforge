package com.jams.relicforge.core.alchemy.scene;

import com.jams.relicforge.core.alchemy.GrindGame;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Icon;

import java.util.ArrayList;
import java.util.List;

/**
 * The Mortar's panel (rf113, polished rf207): a stone mortar on the bench with the reagent's own powder in it, a
 * pace gauge over the bowl (steady circles grind best), the fineness dial with its band and the band's gold heart,
 * and a dish the ground reagents are tipped into, layer on layer. Tips are named as they land ("Perfect!").
 */
public final class MortarScene extends LabScene<MortarScene.Cue> {
    public enum Cue { GRIND, SCATTER, BAND, HEART, PAST, TIP_PERFECT, TIP_GOOD, TIP_POOR, SCORCHED, DONE }

    public static final int H = 214;
    /** The Tip out button: x, y, w, h. */
    public static final int[] TIP = {150, 156, 96, 16};
    private static final int BX = 64, BY = 106, BR = 46, DX = 196, DY = 70, DR = 40;
    private static final int DISH_X = 126, DISH_Y = 166;
    /** The band's heart on the dial. */
    static final int HEART = 0xFFFFF0A0;

    private final GrindGame game;
    private double autoAngle, shown, pace;
    private int lastZone = -1, tipAt = -100, tipColour;
    private final List<Integer> layers = new ArrayList<>();

    public MortarScene(List<Double> targets, double window, List<String> names, List<Icon> icons, int brewColour) {
        super(names, icons, brewColour);
        game = new GrindGame(targets, window);
    }

    public GrindGame game() {
        return game;
    }

    @Override
    public int bowlX() {
        return BX;
    }

    @Override
    public int bowlY() {
        return BY;
    }

    @Override
    public int bowlR() {
        return BR;
    }

    @Override
    public int height() {
        return H;
    }

    @Override
    public double score() {
        return game.score();
    }

    @Override
    public boolean done() {
        return game.done();
    }

    @Override
    public com.jams.relicforge.core.workshop.StageReport report() {
        return game.report();
    }

    /** The reagent's powder: coarse (0) to fine (1), tinted by the reagent, darkening as it scorches. */
    private int powder(int i, double fineness, double scorch) {
        double h = hash(i + 1, names.size() > i && i >= 0 ? names.get(i).hashCode() : 7);
        int tint = hue(h, 0.5f, 0.85f);
        int coarse = lerp(0xFF8A6A44, tint, 0.16), fine = lerp(0xFFE8DCC4, tint, 0.12);
        return lerp(lerp(coarse, fine, fineness), 0xFF2E2018, scorch);
    }

    private double scorchShare() {
        if (game.done()) return 0;
        double over = game.fineness() - (game.target(game.index()) + game.half);
        return Math.max(0, Math.min(1, over / GrindGame.SCORCH));
    }

    /** Tips the current reagent out. */
    public void tip() {
        if (game.done()) return;
        int i = game.index();
        double f = game.fineness();
        tipColour = powder(i, f, scorchShare());
        game.tip();
        landed(i, false, f);
    }

    /** A reagent left the bowl (tipped, timed out or scorched): the pour, the dish, the word. */
    private void landed(int i, boolean scorched, double f) {
        tipAt = t;
        layers.add(tipColour);
        double s = game.scoreOf(i);
        int px = DISH_X, py = DISH_Y - 14;
        if (scorched) {
            pop("screen.relicforge.alchemy.pop.scorched", px, py, BAD);
            cue(Cue.SCORCHED);
            for (int k = 0; k < 10; k++) bit(BX + (hash(k, t) - 0.5) * 30, BY, (hash(k, t + 1) - 0.5) * 0.6, -0.6 - hash(k, t + 2), 30, 0xA0404040, 3, -0.01);
        } else if (game.perfect(i)) {
            pop("screen.relicforge.alchemy.pop.perfect", px, py, GOLD);
            cue(Cue.TIP_PERFECT);
            for (int k = 0; k < 12; k++) {
                double a = k / 12.0 * Math.PI * 2;
                bit(px, DISH_Y - 2, Math.cos(a) * 1.4, Math.sin(a) * 0.8 - 0.6, 14, GOLD, 1, 0.04);
            }
        } else if (s >= 0.85) {
            pop("screen.relicforge.alchemy.pop.good", px, py, GOOD);
            cue(Cue.TIP_GOOD);
        } else {
            pop(f > game.target(i) ? "screen.relicforge.alchemy.pop.fine" : "screen.relicforge.alchemy.pop.coarse", px, py, WARN);
            cue(Cue.TIP_POOR);
        }
        lastZone = -1;
        shown = 0;
        if (game.done()) cue(Cue.DONE);
    }

    /** One tick with the pestle moving {@code speed} radians round the bowl. */
    public void tick(double speed) {
        tickBits();
        if (game.done()) return;
        autoAngle += speed;
        pace += (Math.abs(speed) - pace) * 0.25;
        int i = game.index();
        double f = game.fineness();
        int before = powder(i, f, scorchShare());
        game.grind(speed);
        game.tick();
        if (game.index() != i) {
            // Scorched past saving, or out of time: it goes in the dish as it is.
            tipColour = before;
            landed(i, game.burnt(i), f);
            return;
        }
        if (speed > 0.05 && t % 6 == 0) cue(Cue.GRIND);
        double[] head = toolAt(0, 0, autoAngle);
        if (GrindGame.pace(speed) == 3) {
            if (t % 4 == 0) cue(Cue.SCATTER);
            double a = Math.atan2(head[1] - BY, head[0] - BX);
            for (int k = 0; k < 2; k++) {
                double sp = 1.4 + hash(t * 2 + k, 3) * 1.6, aa = a + (hash(t * 2 + k, 5) - 0.5) * 1.2;
                bit(BX + Math.cos(a) * (BR - 4), BY + Math.sin(a) * (BR - 4) * 0.8, Math.cos(aa) * sp, Math.sin(aa) * sp - 0.8, 18,
                        powder(i, game.fineness(), 0), 1 + (int) (hash(t + k, 9) * 2), 0.12);
            }
        }
        int zone = game.zone();
        if (zone != lastZone) {
            if (zone == 0 && lastZone < 0) cue(Cue.BAND);
            if (zone == 1) cue(Cue.HEART);
            if (zone == 2 && lastZone < 2) cue(Cue.PAST);
            lastZone = zone;
        }
        if (zone >= 2 && t % 3 == 0) {
            bit(BX - 14 + hash(t, 11) * 28, BY + 4, (hash(t, 12) - 0.5) * 0.4, -0.5 - hash(t, 13) * 0.5, 34,
                    zone == 3 ? 0xB0302826 : 0x80807A78, 2 + (int) (hash(t, 14) * 2), -0.01);
        }
    }

    @Override
    public void draw(Canvas c, int x, int y, float partial) {
        int cx = x + BX, cy = y + BY, r = BR;
        double f = game.done() ? 1 : game.fineness();
        shown += (f - shown) * 0.3;
        int i = game.index();
        double scorch = scorchShare();
        int powder = powder(game.done() ? Math.max(0, i - 1) : i, shown, scorch);

        // The bench, the mortar's foot and its shadow.
        c.fill(x + 6, cy + r + 6, x + 144, cy + r + 12, 0xFF6A4628);
        c.fill(x + 6, cy + r + 12, x + 144, cy + r + 14, 0xFF3A2614);
        c.fill(x + 6, cy + r + 6, x + 144, cy + r + 7, 0xFF8A603A);
        oval(c, cx, cy + r + 4, r * 0.8, 5, 0x60000000);
        oval(c, cx, cy + r - 2, r * 0.7, 9, 0xFF5E5A64);
        oval(c, cx, cy + r - 4, r * 0.7, 8, 0xFF76727C);
        // The bowl: a stone rim lit from the top left, the hollow, the powder in it.
        disc(c, cx, cy + 3, r + 5, 0xFF2A2630);
        disc(c, cx, cy, r + 4, 0xFF8C8A90);
        arc(c, cx, cy, r + 4, Math.PI * 1.05, Math.PI * 1.6, 0xFFB4B2B8, 2);
        arc(c, cx, cy, r + 4, Math.PI * 0.1, Math.PI * 0.6, 0xFF6A6870, 2);
        disc(c, cx, cy, r, 0xFF4A4650);
        disc(c, cx, cy + 2, r - 6, 0xFF3A3640);
        disc(c, cx, cy + 4, r - 14, 0xFF34303A);
        if (!game.done()) {
            int dots = 70 + (int) (shown * 180);
            for (int k = 0; k < dots; k++) {
                double a = hash(k, i * 31 + 1) * Math.PI * 2;
                double d = Math.sqrt(hash(k, i * 31 + 2)) * (r - 12) * (0.6 + 0.4 * shown);
                int px = cx + (int) (Math.cos(a) * d), py = cy + 6 + (int) (Math.sin(a) * d * 0.55);
                int sz = shown > 0.6 ? 1 : shown > 0.3 ? 2 : 3;
                int col = (k & 3) == 0 ? lerp(powder, 0xFF000000, 0.25) : (k & 7) == 1 ? lerp(powder, 0xFFFFFFFF, 0.2) : powder;
                c.fill(px, py, px + sz, py + sz, col);
            }
            // The reagent itself, whole at first, breaking up as it's ground.
            Icon icon = icon(i);
            if (icon != null && shown < 0.22) {
                float s = (float) (1.25 * (1 - shown / 0.22) + 0.25);
                int half = Math.round(8 * s);
                c.iconQuiet(icon, cx - half, cy + 4 - half, s);
            }
        }
        // Scattered powder over the rim.
        int lost = (int) (game.scatter() * 200);
        for (int k = 0; k < lost; k++) {
            double a = hash(k, 77) * Math.PI * 2, d = r + 6 + hash(k, 78) * 18;
            int px = cx + (int) (Math.cos(a) * d), py = cy + (int) (Math.sin(a) * d * 0.7);
            c.fill(px, py, px + 1, py + 1, 0xFFB8A888);
        }

        // The pace up the bowl's left side: grey slow, green steady, amber brisk, red wild.
        double a0 = Math.PI * 0.72, a1 = Math.PI * 1.28, top = 1.0;
        int pr = r + 11;
        for (int k = 0; k <= 60; k++) {
            double v = k / 60.0 * top, a = a0 + (a1 - a0) * k / 60.0;
            int p = GrindGame.pace(v);
            boolean lit = v <= pace;
            int col = switch (p) {
                case 0 -> lit ? 0xFFA8A0B8 : 0xFF3A3448;
                case 1 -> lit ? GOOD : 0xFF24482E;
                case 2 -> lit ? WARN : 0xFF4A4424;
                default -> lit ? BAD : 0xFF4A2424;
            };
            for (int d = 0; d < 4; d++) {
                int px = cx + (int) Math.round(Math.cos(a) * (pr - d)), py = cy + (int) Math.round(Math.sin(a) * (pr - d));
                c.fill(px, py, px + 1, py + 1, col);
            }
        }
        double pa = a0 + (a1 - a0) * Math.min(1, pace / top);
        line(c, cx + Math.cos(pa) * (pr - 6), cy + Math.sin(pa) * (pr - 6), cx + Math.cos(pa) * (pr + 2), cy + Math.sin(pa) * (pr + 2), WHITE, 2);
        int paceCol = switch (GrindGame.pace(pace)) {
            case 1 -> GOOD;
            case 2 -> WARN;
            case 3 -> BAD;
            default -> MUTED;
        };
        c.text("screen.relicforge.alchemy.pace", x + 6, cy + (int) (Math.sin(a1) * pr) - 13, paceCol);

        // The pestle: a wooden haft from beyond the rim to a stone head.
        double[] head = toolAt(x, y, autoAngle);
        double hx = cx + 44, hy = y + 22;
        line(c, hx, hy, head[0], head[1] - 4, 0xFF4A2E1A, 5);
        line(c, hx, hy, head[0], head[1] - 4, 0xFF8A5A32, 3);
        line(c, hx - 1, hy, head[0] - 1, head[1] - 5, 0xFFA8764A, 1);
        disc(c, (int) head[0], (int) head[1] + 1, 7, 0xFF4A4650);
        disc(c, (int) head[0], (int) head[1], 7, 0xFF6E6A72);
        disc(c, (int) head[0] - 1, (int) head[1] - 1, 5, 0xFFA8A4AC);
        c.fill((int) head[0] - 3, (int) head[1] - 3, (int) head[0] - 1, (int) head[1] - 2, 0xFFD8D4DC);

        // The dish on the bench, a layer for each reagent tipped in, and the pour on its way.
        int dx0 = x + DISH_X, dy0 = y + DISH_Y;
        oval(c, dx0, dy0 + 3, 17, 4, 0x60000000);
        oval(c, dx0, dy0, 16, 6, 0xFF6E6458);
        oval(c, dx0, dy0 - 1, 16, 5, 0xFFA89C8A);
        oval(c, dx0, dy0 - 2, 13, 3, 0xFF3E3830);
        for (int k = 0; k < layers.size(); k++) {
            int ly = dy0 - 2 - k;
            oval(c, dx0, ly, 12 - k, 3, lerp(layers.get(k), 0xFF000000, 0.15));
            oval(c, dx0, ly - 1, 11 - k, 2, layers.get(k));
        }
        int since = t - tipAt;
        if (since >= 0 && since < 14) {
            double sx = cx + r - 4, sy = cy - 8;
            for (int k = 0; k < 24; k++) {
                double u = k / 23.0, wob = Math.sin(t * 0.8 + k) * 0.8;
                double px = sx + (dx0 - sx) * u + wob, py = sy + (dy0 - 6 - sy) * u - Math.sin(u * Math.PI) * 16;
                if (u * 12 < since - 4 || u * 12 > since + 2) continue;
                c.fill((int) px - 1, (int) py - 1, (int) px + 2, (int) py + 2, lerp(tipColour, 0xFF000000, 0.2));
                c.fill((int) px, (int) py - 1, (int) px + 1, (int) py, lerp(tipColour, 0xFFFFFFFF, 0.3));
            }
        }

        // The dial: coarse on the left, fine on the right; the band green with its gold heart, the scorch zone red.
        int ox = x + DX, oy = y + DY;
        for (int dy = -DR - 5; dy <= 3; dy++) {
            int w = (int) Math.sqrt(Math.max(0, (DR + 5) * (DR + 5) - dy * dy));
            c.fill(ox - w, oy + dy, ox + w + 1, oy + dy + 1, dy > 0 ? 0xFF5A4630 : 0xFF17141E);
        }
        arc(c, ox, oy, DR + 5, Math.PI, Math.PI * 2, 0xFF8A6A3A, 1);
        if (!game.done()) {
            double cc = game.target(i), lo = cc - game.half, hi = cc + game.half, sc = hi + GrindGame.SCORCH, heart = game.half * GrindGame.PERFECT;
            int zone = game.zone();
            for (int k = 0; k <= 120; k++) {
                double v = k / 120.0, a = Math.PI + v * Math.PI;
                int colour = Math.abs(v - cc) <= heart ? HEART : v >= lo && v <= hi ? GOOD : v > sc ? BAD : v > hi ? EMBER : 0xFF3A3150;
                for (int d = 0; d < 6; d++) {
                    double rr = DR - d;
                    int px = ox + (int) (Math.cos(a) * rr), py = oy + (int) (Math.sin(a) * rr);
                    c.fill(px, py, px + 1, py + 1, colour);
                }
                if (k % 12 == 0) {
                    int px = ox + (int) (Math.cos(a) * (DR + 2)), py = oy + (int) (Math.sin(a) * (DR + 2));
                    c.fill(px, py, px + 1, py + 1, MUTED);
                }
            }
            if (zone == 0 || zone == 1) {
                double pulse = 0.35 + 0.25 * Math.sin((t + partial) * 0.5);
                arc(c, ox, oy, DR + 4, Math.PI, Math.PI * 2, alpha(zone == 1 ? HEART : GOOD, pulse), 2);
            }
            double jitter = zone >= 2 ? Math.sin((t + partial) * 2.3) * 0.02 : 0;
            double na = Math.PI + Math.max(0, Math.min(1, shown + jitter)) * Math.PI;
            line(c, ox + 1, oy + 1, ox + 1 + Math.cos(na) * (DR - 2), oy + 1 + Math.sin(na) * (DR - 2), 0x90000000, 2);
            line(c, ox, oy, ox + Math.cos(na) * (DR - 2), oy + Math.sin(na) * (DR - 2), WHITE, 2);
            disc(c, ox, oy, 4, 0xFF8A6A3A);
            disc(c, ox, oy, 3, EMBER);
            centred(c, "screen.relicforge.alchemy.fineness", ox, oy + 7, MUTED, x);
            String word = switch (zone) {
                case 1 -> "screen.relicforge.alchemy.zone.heart";
                case 0 -> "screen.relicforge.alchemy.zone.band";
                case 2 -> "screen.relicforge.alchemy.zone.past";
                case 3 -> "screen.relicforge.alchemy.zone.scorch";
                default -> "screen.relicforge.alchemy.zone.coarse";
            };
            centred(c, word, ox, oy + 18, zone == 1 ? GOLD : zone == 0 ? GOOD : zone >= 2 ? BAD : TEXT, x);
        }
        reagentList(c, x + 146, y + 104, W - 152, i, game::scoreOf, 4);
        drawBits(c, x, y);
        drawPops(c, x, y, partial);
        meter(c, x + 10, y + 196, 120, game.done() ? 0 : (double) game.left() / GrindGame.PER_REAGENT, MUTED, "screen.relicforge.workshop.time");
        meter(c, x + 150, y + 196, 96, 1 - Math.min(0.5, game.scatter()) * 2, game.scatter() > 0.1 ? WARN : GOOD, "screen.relicforge.alchemy.yield");
    }
}
