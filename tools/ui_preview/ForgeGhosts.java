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
            case "facet" -> new Facet();
            case "inscribe" -> new Inscribe();
            case "resonance" -> new Resonance(false);
            case "soul" -> new Resonance(true);
            case "anvil" -> new Anvil();
            case "attune" -> new Attune();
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
        boolean held;
        static int[] BenchFrame() { return com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 220); }
        public void tick() {
            t++;
            // Strokes: squeeze while the fire is under the band, and only start one on a decent lungful.
            boolean cold = !g.done() && g.temperature() < g.centre() - 0.02;
            held = cold && (held ? g.air() > 0 : g.air() > 0.5);
            double before = g.air();
            g.squeeze(held);
            v.squeezed(1 - g.air(), held && before > 0);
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
        final int[] pool = {8 + 18, 6 + 36, 260 - 92, 130};
        int t, target;
        boolean carrying;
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
            if (carrying) {
                int[] b = CastView.bucket(pool);
                double bx = b[0] + b[2] / 2.0, by = b[1] + 2;
                mx += (bx - mx) * 0.2; my += (by - my) * 0.2;
                if (Math.hypot(bx - mx, by - my) < 4) { carrying = false; v.dropped(pool); }
            } else if (target < d.length) {
                double[] p = CastView.fleck(pool, d[target][0], d[target][1]);
                mx += (p[0] - mx) * 0.25; my += (p[1] - my) * 0.25;
                if (Math.hypot(p[0] - mx, p[1] - my) < 2) { gone[target] = true; carrying = true; v.picked(mx, my); }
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
        double tilt, x = 0.8;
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
            // A hand that carries the pot in over the cup, leans it, overdoes it once (the stream throws past the cup and
            // splashes) and slides back to catch it.
            double want = g.tiltFor(g.ideal());
            if (t < 25) want = 0; else if (t > 70 && t < 95) want = Math.min(1, want * 1.35);
            tilt = want;
            double wantX = t < 12 ? 0.8 : g.steady(g.tilt());
            if (t > 70 && t < 88) wantX += 0.05;
            x += (wantX - x) * 0.25;
            if (!g.done()) g.tick(Math.round(tilt * CastGame.TILT_STEPS) / (double) CastGame.TILT_STEPS, Math.round(x * CastGame.X_STEPS) / (double) CastGame.X_STEPS);
            v.tickPour(g, g.tilt(), SCENE);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.drawPour(c, s, g, prof, p, time); }
    }

    static final class Shape implements ForgeGamePreview.Ghost {
        final ShapeGame g = new ShapeGame(com.jams.relicforge.core.artifact.ArtifactKind.BLADE, 4, 0.5, 10, 1, 0.9,
                new ShapeGame.Anvil(3, true, true, 2, true, false));
        final ShapeView v = new ShapeView(3);
        int t, liftAt = -1, next = 24;
        double ax = 30, ay = 3, tx = ax, ty = ay;
        public String title() { return "workshop.relicforge.stage.shape"; }
        public String hint() { return "screen.relicforge.workshop.hint.shape_cast"; }
        public int panelH() { return 220; }
        double meter() { return liftAt < 0 ? 0 : (t - liftAt) / (double) ShapeGame.LIFT; }
        public void tick() {
            t++;
            if (g.done()) { v.tick(g, t, false, 0, SCENE); return; }
            if (liftAt < 0 && t >= next - 12 && t < next) {
                double[] a = com.jams.relicforge.core.guide.visual.ForgeShapeDemo.aim(g, 0.85);
                if (a != null) { tx = a[0]; ty = a[1]; }
            }
            ax += (tx - ax) * 0.3;
            ay += (ty - ay) * 0.3;
            if (liftAt < 0 && t >= next) liftAt = t;
            int hold = (t / 60) % 4 == 0 ? 11 : 19;
            if (liftAt >= 0 && t - liftAt >= hold) {
                double m = meter();
                ShapeGame.Strike s = new ShapeGame.Strike(t, tx, ty, m);
                ShapeGame.Blow b = g.strike(s);
                if (b != null) v.blow(g, b, s.x(), s.y(), g.radius(ShapeGame.Hammer.HAND, m), t, SCENE);
                liftAt = -1; next = t + 22;
            }
            v.tick(g, t, liftAt >= 0, meter(), SCENE);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) {
            v.draw(c, s, g, t, meter(), ax, ay, ShapeGame.Stroke.PLAIN, ShapeGame.Hammer.HAND, liftAt >= 0, p, time);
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

    static final class Facet implements ForgeGamePreview.Ghost {
        final FacetGame g = new FacetGame(12, 3, 1, new boolean[] {false, true, false, false}, FacetGame.Lapidary.level(3));
        final FacetView v = new FacetView(12);
        final int[] colours = {0xFFFFD86B, 0xFF7FD6E8, 0xFF8AE07A, 0xFFE6E0F0, 0xFFE6E0F0, 0xFFE6E0F0};
        int t, step, hold, wait;
        boolean grinding;
        static final int[] SC220 = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 220);
        public String title() { return "workshop.relicforge.stage.facet"; }
        public String hint() { return "screen.relicforge.workshop.hint.facet"; }
        public int panelH() { return 220; }
        double ang() { return Math.toRadians(step * 180.0 / g.bench.steps()); }
        double faceAngle() { return -Math.PI / 2 + (g.face() + 0.5) * 2 * Math.PI / g.faces; }
        public void tick() {
            t++;
            if (!g.done()) {
                if (!g.cleaved()) {
                    int best = 0; double be = 1e9;
                    for (int k = 0; k < g.bench.steps(); k++) if (g.error(g.face(), k) < be) { be = g.error(g.face(), k); best = k; }
                    if (step != best && t % 2 == 0) step += Integer.signum(best - step);
                    else if (step == best && ++wait > 20) {
                        wait = 0;
                        g.strike(step, false);
                        v.struck(g.chipped(g.face()) ? 1 : 0, ang(), SC220);
                    }
                } else {
                    grinding = true;
                    hold++;
                    if (g.shine(g.face(), hold, FacetGame.Lap.PLAIN) >= FacetGame.PEAK) {
                        int f = g.face();
                        g.grind(hold, FacetGame.Lap.PLAIN);
                        v.polished(colours[f], true, -Math.PI / 2 + (f + 0.5) * 2 * Math.PI / g.faces, SC220);
                        hold = 0;
                        grinding = false;
                    }
                }
            }
            v.tick(g, ang(), grinding, grinding ? g.shine(g.face(), hold, FacetGame.Lap.PLAIN) : 0, faceAngle(), FacetGame.Lap.PLAIN, SC220);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) {
            v.draw(c, s, g, false, grinding, grinding ? g.shine(g.face(), hold, FacetGame.Lap.PLAIN) : 0, FacetGame.Lap.PLAIN, colours, 0, p, time);
        }
    }

    /** The Inscription Table: the quill tracing two runes over their guides, the second over-inscribed. */
    static final class Inscribe implements ForgeGamePreview.Ghost {
        static final int[] SC = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 380, 250);
        final InscriptionView v = new InscriptionView(5);
        final String[] shapes = {"wdwqw", "aqaa"};
        int t, rune, step, verdict, judged = -100;
        java.util.List<double[]> last = java.util.List.of(), ink = new java.util.ArrayList<>();
        double mx = 60, my = 80;
        public String title() { return "workshop.relicforge.stage.inscribe"; }
        public String hint() { return "screen.relicforge.workshop.hint.inscribe"; }
        public int panelH() { return 250; }
        public int panelW() { return 380; }
        java.util.List<double[]> guide() {
            java.util.List<double[]> out = new java.util.ArrayList<>();
            for (com.jams.relicforge.core.rune.Hex h : RuneScript.place(shapes[rune % 2]).points()) {
                double[] uv = com.jams.relicforge.core.rune.Slate.uv(h);
                out.add(new double[] {SC[0] + 5 + uv[0] * 156, SC[1] + 2 + uv[1] * 156});
            }
            return out;
        }
        public void tick() {
            t++;
            java.util.List<double[]> g = guide();
            if (t - judged > 16 && step < g.size()) {
                double[] p = g.get(step);
                mx += (p[0] - mx) * 0.5; my += (p[1] - my) * 0.5;
                if (Math.hypot(p[0] - mx, p[1] - my) < 1.5) { ink.add(p); step++; }
            } else if (step >= g.size()) {
                verdict = rune % 2;
                v.inked(verdict, ink);
                last = ink; ink = new java.util.ArrayList<>(); step = 0; rune++; judged = t;
            }
            v.quill(mx, my, !ink.isEmpty());
            v.tick(SC);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) {
            java.util.List<double[]> dots = new java.util.ArrayList<>();
            for (com.jams.relicforge.core.rune.Hex h : com.jams.relicforge.core.rune.Slate.dots()) {
                double[] uv = com.jams.relicforge.core.rune.Slate.uv(h);
                dots.add(new double[] {s[0] + 5 + uv[0] * 156, s[1] + 2 + uv[1] * 156});
            }
            int rx = s[0] + 5 + 156 + 14;
            int[] pad = {rx - 6, s[1] - 2, s[0] + s[2] - rx + 3, s[3] - 24 + 2};
            double alpha = ink.isEmpty() ? 1 : Math.max(0, 1 - ink.size() * 0.25);
            v.draw(c, s, new int[] {s[0] + 5, s[1] + 2, 156}, pad, dots, null, guide(), alpha, ink, false, 0, 0, last, verdict, t - judged, true, p, time);
        }
    }

    /** The Resonance Altar (or the Soul Font): the ghost turns each ring true in turn, a clash pulling against it. */
    static final class Resonance implements ForgeGamePreview.Ghost {
        static final int[] SC = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 260, 230);
        final boolean soul;
        final ResonanceGame g;
        final ResonanceView v = new ResonanceView(8);
        final int[] colours = {0xFFE0603A, 0xFF5FD4A0, 0xFF7FA8D8, 0xFFC77DFF};
        int t, ring;
        Resonance(boolean soul) {
            this.soul = soul;
            com.jams.relicforge.core.axis.SynergyTable st = new com.jams.relicforge.core.axis.SynergyTable()
                    .set("fire", "earth", 1).set("fire", "water", -1).set("water", "void", 1);
            g = new ResonanceGame(List.of("fire", "earth", "water", "void"), st, 1.0, 21);
        }
        public String title() { return soul ? "workshop.relicforge.stage.soul" : "workshop.relicforge.stage.resonance"; }
        public String hint() { return "screen.relicforge.workshop.hint.resonance"; }
        public int panelH() { return 230; }
        public void tick() {
            t++;
            if (!g.done()) {
                double a = ((g.angle(ring) % 360) + 540) % 360 - 180;
                if (Math.abs(a) > 4) g.turn(ring, -Math.signum(a) * Math.min(6, Math.abs(a)));
                else if (t % 4 == 0) ring = (ring + 1) % g.rings();
                g.tick();
            }
            v.tick(g, colours, SC);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, colours, ring, soul, p, time); }
    }

    /** The relic Anvil: the ghost strikes as the rider crosses the mark, missing now and then. */
    static final class Anvil implements ForgeGamePreview.Ghost {
        final AnvilGame g = new AnvilGame(1, 4);
        final AnvilView v = new AnvilView(4);
        final java.util.List<AnvilGame.Hit> hits = new java.util.ArrayList<>();
        int t;
        public String title() { return "workshop.relicforge.stage.shape"; }
        public String hint() { return "screen.relicforge.workshop.hint.shape"; }
        public int panelH() { return 210; }
        void rec(AnvilGame.Hit h) {
            if (h == null) return;
            hits.add(h);
            v.struck(h, g.heavy(), g.perfectRun() >= 3, Math.max(0.3, 0.9 - hits.size() * 0.04), SC210);
        }
        public void tick() {
            t++;
            if (!g.done()) {
                rec(g.advance(1));
                boolean on = Math.abs(g.marker() - g.mark()) < g.window / 4;
                if (hits.size() == 3 ? t % 37 == 0 : on) rec(g.strike(g.heavy()));
            }
            v.tick(g, SC210);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) {
            v.draw(c, s, g, hits, Math.max(0.3, 0.9 - hits.size() * 0.04), false, new int[] {0xFFE0A040}, p, time);
        }
    }

    /** The Concord's Attunement: the ghost strikes as each carriage passes the top. */
    static final class Attune implements ForgeGamePreview.Ghost {
        static final int[] SC = com.jams.relicforge.core.workshop.bench.BenchFrame.scene(8, 6, 320, 262);
        final com.jams.relicforge.core.emblem.AttunementGame g = new com.jams.relicforge.core.emblem.AttunementGame(List.of(
                new com.jams.relicforge.core.emblem.AttunementGame.Ring(2, "fire"), new com.jams.relicforge.core.emblem.AttunementGame.Ring(3, "water"),
                new com.jams.relicforge.core.emblem.AttunementGame.Ring(4, "earth")),
                new com.jams.relicforge.core.axis.SynergyTable().set("fire", "earth", 1).set("fire", "water", -1), 1.2, 3);
        final AttunementView v = new AttunementView(3);
        final int[] colours = {0xFF55AAFF, 0xFFAA55FF, 0xFFFFAA00};
        int t;
        public String title() { return "screen.relicforge.attunement.practice"; }
        public String hint() { return "screen.relicforge.attunement.hint"; }
        public int panelH() { return 262; }
        public int panelW() { return 320; }
        public void tick() {
            t++;
            if (!g.done()) {
                boolean any = false;
                for (int i = 0; i < g.rings(); i++) if (g.open(i) && (!g.bound(i) || g.phase(i) < 0.6)) any = true;
                if (any && t % 3 == 0) v.struck(g.strike(), SC);
                g.tick();
            }
            v.tick(SC);
        }
        public void draw(GuidePreview.Img c, int[] s, float p, float time) { v.draw(c, s, g, colours, 0xFFC8CCD4, p, time); }
    }
}
