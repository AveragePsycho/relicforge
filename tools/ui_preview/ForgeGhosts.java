import com.jams.relicforge.core.guide.Icon;
import com.jams.relicforge.core.workshop.*;
import com.jams.relicforge.core.workshop.view.*;
import java.util.List;

/** The ghosts that play each forge game for {@link ForgeGamePreview}. */
final class ForgeGhosts {
    static ForgeGamePreview.Ghost of(String game) {
        return switch (game) {
            case "melt" -> new Melt(false);
            case "melt_alloy" -> new Melt(true);
            case "skim" -> new Skim();
            case "pour" -> new Pour(false);
            case "pour_lumen" -> new Pour(true);
            case "shape" -> new Shape();
            case "quench" -> new Quench();
            case "grind" -> new Grind();
            case "planish" -> new Planish();
            case "balance" -> new Balance(false);
            case "dress" -> new Balance(true);
            case "lathe" -> new Lathe();
            case "stitch" -> new Stitch();
            case "wire" -> new Wire();
            default -> throw new IllegalArgumentException(game);
        };
    }

    static final class Melt implements ForgeGamePreview.Ghost {
        final HeatGame g;
        final MeltView v = new MeltView(7);
        int t;
        Melt(boolean alloy) {
            g = alloy ? HeatGame.alloy(0.4, 1, 11, 2) : new HeatGame(0.4, 1, 11);
            if (alloy) v.alloy(new int[] {0xD8D8D8, 0xE8B048}, List.of(Icon.of("minecraft:iron_ingot"), Icon.of("minecraft:gold_ingot")));
        }
        public String title() { return "workshop.relicforge.stage.cast"; }
        public String hint() { return "screen.relicforge.workshop.hint.cast.melt"; }
        public int panelH() { return 220; }
        int[] scene = BenchFrame();
        static int[] BenchFrame() { return com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 220); }
        public void tick() {
            t++;
            if (!g.done() && g.temperature() < g.centre() - 0.02 && t % 3 == 0) { g.pump(); v.pumped(); }
            g.tick();
            v.tick(g, scene);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, p, time); }
    }

    static final int[] SCENE = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 220);

    static final class Skim implements ForgeGamePreview.Ghost {
        final CastView v = new CastView(5);
        final double[][] d = new double[6][4];
        final boolean[] gone = new boolean[6];
        final int[] pool = {8 + 30, 6 + 40, 200, 110};
        int t, target;
        double mx = 200, my = 150;
        Skim() {
            java.util.Random r = new java.util.Random(3);
            for (double[] x : d) { x[0] = r.nextDouble(); x[1] = r.nextDouble(); x[2] = (r.nextDouble() - .5) * .006; x[3] = (r.nextDouble() - .5) * .006; }
        }
        public String title() { return "workshop.relicforge.stage.cast"; }
        public String hint() { return "screen.relicforge.workshop.hint.cast.skim"; }
        public int panelH() { return 220; }
        public void tick() {
            t++;
            for (int i = 0; i < d.length; i++) if (!gone[i]) { d[i][0] += d[i][2]; d[i][1] += d[i][3];
                if (d[i][0] < .05 || d[i][0] > .95) d[i][2] = -d[i][2]; if (d[i][1] < .05 || d[i][1] > .95) d[i][3] = -d[i][3]; }
            while (target < d.length && gone[target]) target++;
            if (target < d.length) {
                double[] p = CastView.fleck(pool, d[target][0], d[target][1]);
                mx += (p[0] - mx) * 0.15; my += (p[1] - my) * 0.15;
                if (Math.hypot(p[0] - mx, p[1] - my) < 2 && t % 6 == 0) { gone[target] = true; v.skimmed(mx, my); }
            }
            v.aim(mx, my);
            v.tickSkim(pool);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.drawSkim(c, s, pool, d, gone, 0.8, 1 - t / 240.0, p, time); }
        public int[] mouse() { return new int[] {(int) mx - 8, (int) my - 6, 0}; }
    }

    static final class Pour implements ForgeGamePreview.Ghost {
        final CastGame g;
        final CastView v = new CastView(9);
        final double[] prof;
        double tilt;
        int t;
        Pour(boolean lumen) {
            g = lumen ? CastGame.matrix("melee", 1) : new CastGame(com.jams.relicforge.core.artifact.ArtifactKind.BLADE, 1);
            prof = lumen ? Matrix.profile("melee") : Mold.profile(com.jams.relicforge.core.artifact.ArtifactKind.BLADE);
            v.lumen(lumen);
        }
        public String title() { return "workshop.relicforge.stage.cast"; }
        public String hint() { return "screen.relicforge.workshop.hint.cast.pour"; }
        public int panelH() { return 220; }
        public void tick() {
            t++;
            double want = Math.pow(Math.max(0.05, g.ideal() / CastGame.MAX_FLOW), 2 / 3.0);
            if (t < 30) want = 0; else if (t < 70) want = Math.min(1, want * 1.5); else if (t > 120 && t < 150) want *= 0.4;
            tilt = Math.max(0, Math.min(1, tilt + Math.signum(want - tilt) * 0.05));
            if (!g.done()) g.tick(Math.round(tilt * 20) / 20.0);
            v.tickPour(g, g.done() ? 0 : tilt, SCENE);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.drawPour(c, s, g, prof, p, time); }
    }

    static final class Shape implements ForgeGamePreview.Ghost {
        final ShapeGame g = new ShapeGame(com.jams.relicforge.core.artifact.ArtifactKind.BLADE, 4, 0.5, 10, 1, 0.9,
                new ShapeGame.Anvil(3, true, true, 2, true, false));
        final ShapeView v = new ShapeView(3);
        int t, col = 6, liftAt = -1, next = 20;
        public String title() { return "workshop.relicforge.stage.shape"; }
        public String hint() { return "screen.relicforge.workshop.hint.shape_cast"; }
        public int panelH() { return 220; }
        double meter() { return liftAt < 0 ? 0 : (t - liftAt) / (double) ShapeGame.LIFT; }
        public void tick() {
            t++;
            if (g.done()) { v.tick(g, t, false, 0, col, SCENE); return; }
            if (liftAt < 0 && t >= next) {
                // Aim at the worst column.
                double worst = -1;
                for (int i = 0; i < Mold.COLUMNS; i++) { double e = Math.abs(g.width(i) - g.target(i)); if (e > worst) { worst = e; col = i; } }
                liftAt = t;
            }
            int hold = (t / 50) % 3 == 0 ? 14 : 18;
            if (liftAt >= 0 && t - liftAt >= hold) {
                ShapeGame.Strike s = new ShapeGame.Strike(t, col, meter());
                ShapeGame.Blow b = g.strike(s);
                if (b != null) v.blow(g, b, col, t, SCENE);
                liftAt = -1; next = t + 10;
            }
            v.tick(g, t, liftAt >= 0, meter(), col, SCENE);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) {
            v.draw(c, s, g, t, meter(), col, ShapeGame.Stroke.PLAIN, ShapeGame.Hammer.HAND, liftAt >= 0, p, time);
        }
    }

    static final class Quench implements ForgeGamePreview.Ghost {
        final QuenchGame g = new QuenchGame(Medium.WATER, 0.95, 1);
        final QuenchView v = new QuenchView(2);
        int t;
        public String title() { return "workshop.relicforge.stage.quench"; }
        public String hint() { return "screen.relicforge.workshop.hint.quench"; }
        public int panelH() { return 224; }
        public void tick() {
            t++;
            if (t > 20 && !g.done()) {
                boolean was = g.dipped();
                if (!was && g.gap() <= g.line() * QuenchGame.EASE) g.dip(true);
                else if (was && g.gap() >= g.line() * 0.97) g.dip(false);
                if (g.dipped() != was) v.plunged(g.dipped(), g.skin(), Medium.WATER);
                g.tick();
            }
            v.tick(t > 20 ? g : null, Medium.WATER, 0.95, SCENE2);
        }
        static final int[] SCENE2 = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 224);
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, t > 20 ? g : null, Medium.WATER, 0.95, QuenchGame.Trough.BARE, p, time); }
    }

    static final class Grind implements ForgeGamePreview.Ghost {
        final GrindGame g = new GrindGame(5, new GrindGame.Mill(false, true, false, 0), 1);
        final GrindView v = new GrindView(5);
        int t, x = 4, dir = 1;
        static final int[] SC = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 210);
        public String title() { return "workshop.relicforge.stage.finish"; }
        public String hint() { return "screen.relicforge.workshop.hint.grind"; }
        public int panelH() { return 210; }
        public void tick() {
            t++;
            int angle = (int) Math.round(g.bevel * (GrindGame.ANGLE_STEPS - 1));
            if (t % 6 == 0) { x += dir; if (x <= 2 || x >= GrindGame.X_STEPS - 3) dir = -dir; }
            boolean press = t > 15;
            if (!g.done()) g.tick(new GrindGame.Input(t % 2 == 0 ? 8 : 6, false, press, x, angle));
            v.tick(g, x, angle, press, 1, SC);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, GrindGame.Grit.MEDIUM, p, time); }
    }

    static final int[] SC210 = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 210);

    static final class Planish implements ForgeGamePreview.Ghost {
        final PlanishGame g = new PlanishGame(3, 0.6, 1);
        final PlanishView v = new PlanishView(3);
        int t; double mx = 100, my = 80;
        public String title() { return "workshop.relicforge.stage.finish"; }
        public String hint() { return "screen.relicforge.workshop.hint.planish"; }
        public int panelH() { return 210; }
        public void tick() {
            t++;
            int[] p = PlanishView.plate(SC210);
            int target = -1; double tx = mx, ty = my;
            for (int i = 0; i < g.rivetCount(); i++) if (g.strikes(i) < PlanishGame.STRIKES) { target = PlanishGame.RIVET + i; tx = PlanishView.rivetX(p, i); ty = PlanishView.rivetY(p, i); break; }
            if (target < 0) for (int i = 0; i < g.dents().size(); i++) if (!g.dents().get(i).flat()) { target = i; tx = p[0] + g.dents().get(i).x * p[2]; ty = p[1] + g.dents().get(i).y * p[3]; break; }
            mx += (tx - mx) * 0.3; my += (ty - my) * 0.3;
            if (target >= 0 && g.onBeat(t) && Math.hypot(tx - mx, ty - my) < 3 && !g.done()) {
                boolean good = g.tap(t, target);
                v.tapped((int) tx, (int) ty, good, target >= PlanishGame.RIVET);
            }
            v.aim(mx, my);
            v.tick(SC210);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, t, p, time); }
    }

    static final class Balance implements ForgeGamePreview.Ghost {
        final BalanceGame g = new BalanceGame(4, 1, new BalanceGame.Beam(3, 2, true));
        final BalanceView v = new BalanceView(4);
        final boolean dress;
        int t, filing, side, sweep;
        final StringBuilder presses = new StringBuilder();
        Balance(boolean dress) { this.dress = dress; }
        public String title() { return "workshop.relicforge.stage.finish"; }
        public String hint() { return dress ? "screen.relicforge.workshop.hint.dress" : "screen.relicforge.workshop.hint.balance"; }
        public int panelH() { return 210; }
        public void tick() {
            t++;
            boolean bearing = false;
            if (dress) {
                if (sweep < BalanceGame.DRESS_TICKS) {
                    int cell = sweep * BalanceGame.CELLS / BalanceGame.DRESS_TICKS;
                    bearing = g.flash(cell);
                    presses.append(bearing ? '1' : '0');
                    sweep++;
                }
            } else if (t > 10 && t % 50 < 30 && Math.abs(g.imbalance()) > 0.02) {
                side = g.imbalance() > 0 ? 1 : -1;
                filing++;
                if (filing > 20) { g.file(side, filing); filing = 0; }
            } else if (filing > 0) { g.file(side, filing); filing = 0; }
            double shown = g.imbalance() - (filing > 0 ? side * BalanceGame.FILE_RATE * filing : 0);
            v.tick(g, shown, filing, side, dress, bearing, sweep, SC210);
            last = bearing;
        }
        boolean last;
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, dress, last, sweep, presses.toString(), filing, side, p, time); }
    }

    static final class Lathe implements ForgeGamePreview.Ghost {
        final LatheGame g = new LatheGame(9, FittingSlot.GRIP, LatheGame.Turner.level(2), 1);
        final LatheView v = new LatheView(9);
        int t, col = 2, dir = 1;
        public String title() { return "workshop.relicforge.stage.fit"; }
        public String hint() { return "screen.relicforge.workshop.hint.lathe"; }
        public int panelH() { return 210; }
        public void tick() {
            t++;
            if (t % 5 == 0) { col += dir; if (col <= 1 || col >= LatheGame.COLUMNS - 2) dir = -dir; }
            int aim = 0; double best = 1e9;
            for (int a = 0; a < LatheGame.AIM_STEPS; a++) {
                double d = Math.abs(LatheGame.aimRadius(a) - Math.max(g.target(col), g.radius(col) - 0.08));
                if (d < best) { best = d; aim = a; }
            }
            boolean press = t > 20;
            if (!g.done()) g.tick(new LatheGame.Input(t % 12 == 0 ? 15 : 0, press, col, aim, LatheGame.Chisel.GOUGE));
            v.tick(g, col, aim, press, SC210);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, LatheGame.Chisel.GOUGE, p, time); }
    }

    static final class Stitch implements ForgeGamePreview.Ghost {
        final StitchGame g = new StitchGame(StitchGame.Frame.level(3), 1);
        final StitchView v = new StitchView(4);
        int t, pullFrom = -1;
        public String title() { return "workshop.relicforge.stage.fit"; }
        public String hint() { return "screen.relicforge.workshop.hint.stitch"; }
        public int panelH() { return 210; }
        public void tick() {
            t++;
            v.tick(SC210);
            if (g.done()) return;
            if (!g.driven() && g.onBeat(t)) {
                boolean good = g.drive(t);
                int[] h = StitchView.hide(SC210);
                double gap = h[2] / (double) (g.holes() + 1);
                v.drove(good, h[0] + (g.hole() + 1) * gap, h[1] + h[3] / 2.0);
            } else if (g.driven() && pullFrom < 0) {
                pullFrom = t;
            } else if (pullFrom >= 0 && t - pullFrom >= 20 + (g.hole() % 3 == 2 ? 10 : 0)) {
                v.pulled(g.pull(t - pullFrom));
                pullFrom = -1;
            }
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) {
            v.draw(c, s, g, t, pullFrom >= 0 ? (t - pullFrom + p) / StitchGame.PULL : -1, p, time);
        }
    }

    static final class Wire implements ForgeGamePreview.Ghost {
        final WireGame g = new WireGame(6, 3, 1, WireGame.Drawbench.level(3));
        final WireView v = new WireView(6);
        int t; boolean pull;
        static final int[] SC200 = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 200);
        public String title() { return "workshop.relicforge.stage.fit"; }
        public String hint() { return "screen.relicforge.workshop.hint.wire.anneal"; }
        public int panelH() { return 200; }
        public void tick() {
            t++;
            if (g.tension() > 0.8) pull = false; else if (g.tension() < 0.5) pull = true;
            boolean anneal = g.hardness() > 0.8 && !g.annealing();
            if (!g.done()) g.tick(t > 10 && pull, anneal);
            v.tick(g, t > 10 && pull, SC200);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, 0xFFD9824A, p, time); }
    }
}
