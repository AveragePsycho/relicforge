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
}
