package com.jams.relicforge.core.guide.visual;

import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.SealGame;
import com.jams.relicforge.core.guide.Anim;
import com.jams.relicforge.core.guide.Canvas;
import com.jams.relicforge.core.guide.Draw;

/**
 * The Sealing Bench's game, played on the real {@link SealGame} (rf114): the ghost picks the form, holds the pour
 * until the wax reaches the line, then presses the stamp as it swings over the mark. The seal sets how many days the
 * brew keeps.
 */
public final class SealBenchDemo extends Anim {
    private static final String[] FORMS = {"draught", "splash", "oil"};
    private static final int CHOOSE = 24;
    private SealGame game;
    private int rest, run, runs, form = 1, pressed = -20;

    public SealBenchDemo() {
        game = new SealGame(1.2, 0x5EA1L);
    }

    @Override
    public void tick() {
        super.tick();
        int t = ticks - run;
        if (t < CHOOSE) return;
        if (game.done()) {
            if (++rest > 50) {
                run = ticks;
                form = ++runs % 3 == 0 ? 1 : runs % 3 == 1 ? 0 : 2;
                game = new SealGame(1.2, 0x5EA1L + ticks);
                rest = 0;
            }
            return;
        }
        game.pour(!game.poured() && game.wax() < SealGame.POUR_TARGET - 0.02);
        if (game.poured() && !game.setting() && !game.done() && Math.abs(game.cursor() - SealGame.MARK) < game.pressHalf * 0.3) {
            game.pressDown();
            pressed = ticks;
        }
        // Held while the wax sets, lifted on the green arc (rf191).
        if (game.setting() && game.held() >= SealGame.SET) game.pressUp();
        game.tick();
    }

    @Override
    public void draw(Canvas c, int x, int y, int w, int h, float partial) {
        int t = ticks - run;
        // The form, chosen first.
        for (int f = 0; f < 3; f++) {
            int fx = x + 8 + f * 44, fy = y + 6;
            boolean on = f == form && t >= CHOOSE - 6;
            Draw.box(c, fx, fy, 40, 12, on ? 0xFF6B4A1E : Draw.CARD, on ? Draw.EMBER : Draw.FRAME);
            AlchemyArt.small(c, "guide.relicforge.ui.alchemy.form." + FORMS[f], fx + 20, fy + 3, 0.6f, on ? Draw.WHITE : Draw.TEXT);
        }
        if (t < CHOOSE) Draw.cursor(c, x + 30 + form * 44, y + 14, t > CHOOSE - 8);
        // The flask's neck and the wax rising in the mould to the line.
        int mx = x + 36, my = y + 92;
        AlchemyArt.flask(c, mx, my, AlchemyArt.HEALTH, 0.8, game.done());
        if (!game.done() && game.wax() > 0) {
            int cap = (int) Math.round(Math.min(1, game.wax() / SealGame.POUR_TARGET) * 4);
            c.fill(mx - 3, my - 23 - cap, mx + 4, my - 23, AlchemyArt.WAX);
        }
        int gx = x + 70, gy = y + 30, gh = 74;
        Draw.box(c, gx, gy, 14, gh, Draw.DEEP, Draw.FRAME);
        int line = gy + gh - (int) Math.round(SealGame.POUR_TARGET * gh);
        c.fill(gx, line - (int) Math.round(game.pourHalf * gh), gx + 14, line + (int) Math.round(game.pourHalf * gh), 0x506BE08A);
        int wh = (int) Math.round(game.wax() * gh);
        c.fill(gx, gy + gh - wh, gx + 14, gy + gh, AlchemyArt.WAX);
        c.fill(gx - 3, line, gx + 17, line + 1, Draw.WHITE);
        if (game.pouring()) {
            c.fill(gx + 6, gy - 12, gx + 9, gy + gh - wh, AlchemyArt.WAX);
            Draw.pill(c, "guide.relicforge.ui.alchemy.pour", gx + 7, gy - 22, Draw.WARN);
        }
        Draw.key(c, "guide.relicforge.ui.alchemy.hold", x + 4, y + 106, game.pouring());
        // The stamp swinging over its track, and the mark to press on.
        int tx = x + 110, ty = y + 64, tw = 128;
        Draw.box(c, tx, ty, tw, 8, Draw.DEEP, Draw.FRAME);
        int mark = tx + (int) Math.round(SealGame.MARK * tw);
        int half = (int) Math.round(game.pressHalf * tw);
        c.fill(mark - half, ty, mark + half, ty + 8, 0x606BE08A);
        c.fill(mark, ty - 4, mark + 1, ty + 12, Draw.WHITE);
        if (game.poured()) {
            int sx = tx + (int) Math.round(game.cursor() * tw);
            boolean down = game.setting() || ticks - pressed < SealGame.SET + 6;
            int drop = down ? 6 : 0;
            c.fill(sx - 5, ty - 26 + drop, sx + 6, ty - 12 + drop, 0xFF8A6A3A);
            c.fill(sx - 7, ty - 12 + drop, sx + 8, ty - 8 + drop, 0xFFC9A23A);
            if (game.setting()) {
                // The setting ring fills; lift on its green arc.
                double f = game.held() / (2.0 * SealGame.SET);
                for (int k = 0; k < 24; k++) {
                    double a = -Math.PI / 2 + k / 24.0 * Math.PI * 2, at = k / 24.0;
                    boolean green = Math.abs(at - 0.5) * 2 * SealGame.SET <= game.setHalf;
                    int col = at <= f ? (green ? Draw.GOOD : Draw.EMBER) : green ? 0x606BE08A : 0x40FFFFFF;
                    int px = sx + 16 + (int) Math.round(Math.cos(a) * 7), py = ty - 20 + (int) Math.round(Math.sin(a) * 7);
                    c.fill(px, py, px + 2, py + 2, col);
                }
            } else if (down) {
                Draw.sparkle(c, sx, ty + 4, 5, Draw.WHITE);
            }
        } else {
            AlchemyArt.small(c, "guide.relicforge.ui.alchemy.then_press", tx + tw / 2, ty - 18, 0.6f, Draw.MUTED);
        }
        Draw.key(c, "guide.relicforge.ui.alchemy.press", x + 110, y + 106, game.setting());
        if (game.done()) {
            Draw.pill(c, "guide.relicforge.ui.alchemy.keeps", x + 190, y + 92, Draw.GOOD, Brewing.keepDays(game.score()));
        }
    }
}
