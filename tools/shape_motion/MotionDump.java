import com.jams.relicforge.core.shape.GraftMotion;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRules;

/** Runs GraftMotion through idle, walk, a strike, a jump and a landing, as ShapeRig does, and prints poses per half tick. */
public class MotionDump {
    public static void main(String[] a) {
        Shape arms = a[0].equals("-") ? null : Shape.byId(a[0]).orElseThrow();
        Shape legs = a[1].equals("-") ? null : Shape.byId(a[1]).orElseThrow();
        boolean sprint = a.length > 2 && a[2].equals("sprint");
        GraftMotion.Spring al = new GraftMotion.Spring(), ar = new GraftMotion.Spring(), ll = new GraftMotion.Spring(), lr = new GraftMotion.Spring();
        double swing = 0, amount = 0, y = 0, vy = 0, lastVy = 0;
        boolean ground = true, wasGround = true;
        int strikeStart = -1;
        double squash = 0, squashO = 0, lean = 0, leanO = 0;
        StringBuilder out = new StringBuilder("[");
        int total = 78;
        for (int t = 0; t < total; t++) {
            boolean walking = t >= 8 && t < 66;
            amount += ((walking ? 1 : 0) - amount) * 0.4;
            swing += amount * (sprint ? 1.3 : 1.0);
            if (t == 26) strikeStart = t;
            if (t == 44) { vy = sprint ? 0.5 : 0.42; ground = false; }
            if (!ground) {
                y += vy;
                vy = (vy - 0.08 - ShapeRules.FALL_PULL) * 0.98;
                if (y <= 0) { y = 0; ground = true; }
            }
            double v = ground && wasGround ? 0 : vy;
            int st = arms == null ? 9 : GraftMotion.strikeTicks(arms);
            double sT = strikeStart < 0 ? -1 : (t - strikeStart) / (double) st;
            if (sT > 1) { strikeStart = -1; sT = -1; }
            GraftMotion.Input in = new GraftMotion.Input(swing, Math.min(1, amount), sprint && walking, !ground, v, false, false, 0, t);
            double[] w = GraftMotion.spring(arms);
            double[] ws = sT >= 0 ? new double[]{w[0] * 1.35, w[1]} : w;
            al.step(GraftMotion.arm(arms, true, false, sT, in), w);
            ar.step(GraftMotion.arm(arms, false, true, sT, in), ws);
            double[] lw = GraftMotion.spring(legs);
            ll.step(GraftMotion.leg(legs, true, in), lw);
            lr.step(GraftMotion.leg(legs, false, in), lw);
            if (ground && !wasGround && lastVy < -ShapeRules.LAND_MIN_SPEED) {
                double hard = Math.min(1, -lastVy / ShapeRules.LAND_FULL_SPEED);
                GraftMotion.Limb fling = new GraftMotion.Limb(22 * hard, -10 * hard, 0, -16 * hard);
                al.kick(fling); ar.kick(fling);
                GraftMotion.Limb squat = new GraftMotion.Limb(-14 * hard, 0, 0, 46 * hard);
                ll.kick(squat); lr.kick(squat);
                squash = Math.max(squash, hard);
            }
            wasGround = ground;
            lastVy = vy;
            squashO = squash; squash *= 0.72;
            leanO = lean;
            double want = sprint && walking && ground ? ShapeRules.SPRINT_LEAN : 0;
            if (sT >= 0) want += ShapeRules.STRIKE_LEAN * Math.max(0, Math.sin(Math.PI * Math.min(1, sT * 1.6)));
            lean += (want - lean) * 0.22;
            for (float p : new float[]{0f, 0.5f}) {
                out.append(String.format("{\"y\":%.3f,\"lean\":%.2f,\"squash\":%.3f,\"swing\":%.3f,\"amount\":%.3f,", y * 16,
                        leanO + (lean - leanO) * p, squashO + (squash - squashO) * p, swing, amount));
                out.append("\"al\":").append(j(al.at(p))).append(",\"ar\":").append(j(ar.at(p)))
                        .append(",\"ll\":").append(j(ll.at(p))).append(",\"lr\":").append(j(lr.at(p))).append("},\n");
            }
        }
        out.setLength(out.length() - 2);
        System.out.println(out.append("]"));
    }

    static String j(GraftMotion.Limb l) {
        return String.format("[%.2f,%.2f,%.2f,%.2f]", l.pitch(), l.abd(), l.twist(), l.bend());
    }
}
