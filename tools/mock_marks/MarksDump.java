import com.jams.relicforge.core.visual.BoneShape;
import com.jams.relicforge.core.visual.ScorchShape;
import com.jams.relicforge.core.visual.TabletShape;

import java.util.List;
import java.util.Random;

/**
 * Prints the rf133 element marks' real layouts (from core/visual) as JSON for tools/mock_element_marks.py,
 * so the mockups draw exactly what the game would. Run through tools/mock_element_marks.sh.
 */
public final class MarksDump {
    public static void main(String[] args) {
        StringBuilder o = new StringBuilder("{");
        // Fire: a soot blotch sampled on a grid, and its embers.
        double fr = 1.4;
        long seed = 77;
        o.append("\"fire\":{\"radius\":").append(fr).append(",\"cells\":[");
        double cell = 0.1;
        boolean first = true;
        for (double x = -fr * 1.2; x <= fr * 1.2; x += cell) {
            for (double z = -fr * 1.2; z <= fr * 1.2; z += cell) {
                double a = ScorchShape.blotch(x, z, fr, seed);
                if (!first) o.append(',');
                first = false;
                o.append(String.format("[%.3f,%.3f,%.3f]", x, z, a));
            }
        }
        o.append("],\"embers\":[");
        List<ScorchShape.Ember> embers = ScorchShape.embers(new Random(5), fr);
        for (int i = 0; i < embers.size(); i++) {
            ScorchShape.Ember e = embers.get(i);
            if (i > 0) o.append(',');
            o.append(String.format("{\"x\":%.3f,\"z\":%.3f,\"s\":%.3f,\"glow\":[", e.x(), e.z(), e.size()));
            for (int t = 0; t < 200; t++) o.append(t > 0 ? "," : "").append(String.format("%.3f", ScorchShape.emberGlow(e, t)));
            o.append("]}");
        }
        o.append("],\"presence\":[");
        for (int t = 0; t < ScorchShape.LIFE_TICKS; t++) o.append(t > 0 ? "," : "").append(String.format("%.3f", ScorchShape.presence(t)));
        o.append("]},");

        // Lightning: the Lichtenberg figure and its cooling.
        o.append("\"lightning\":{\"burns\":[");
        List<ScorchShape.Burn> burns = ScorchShape.lichtenberg(new Random(11), 2.2);
        for (int i = 0; i < burns.size(); i++) {
            ScorchShape.Burn b = burns.get(i);
            if (i > 0) o.append(',');
            o.append(String.format("[%.3f,%.3f,%.3f,%.3f,%.4f,%d]", b.x0(), b.z0(), b.x1(), b.z1(), b.width(), b.depth()));
        }
        o.append("],\"heat\":[");
        for (int t = 0; t < 64; t++) o.append(t > 0 ? "," : "").append(String.format("%.3f", ScorchShape.heat(t)));
        o.append("]},");

        // Necrotic: a cluster at the impact and a ribcage round the edge, as rings of points per spur.
        o.append("\"necrotic\":{\"cluster\":");
        spurs(o, BoneShape.cluster(new Random(3), 1.5));
        o.append(",\"ribs\":");
        spurs(o, BoneShape.ribcage(new Random(4), 3.0, 1.7));
        o.append(",\"risen\":[");
        for (int t = 0; t < 70; t++) o.append(t > 0 ? "," : "").append(String.format("%.3f", BoneShape.risen(t, 34)));
        o.append("]},");

        // Psychic: tablets, their glyphs and poses each tick.
        o.append("\"psychic\":{\"life\":64,\"tablets\":[");
        List<TabletShape.Tablet> tabs = TabletShape.cluster(new Random(9), 1.5);
        tabs.addAll(TabletShape.circle(new Random(10), 3.4, 1.5));
        for (int i = 0; i < tabs.size(); i++) {
            TabletShape.Tablet t = tabs.get(i);
            if (i > 0) o.append(',');
            o.append(String.format("{\"ring\":%b,\"w\":%.3f,\"h\":%.3f,\"d\":%.3f,\"yaw\":%.3f,\"tilt\":%.3f,\"glyph\":[",
                    i >= tabs.size() - TabletShape.circle(new Random(10), 3.4, 1.5).size(), t.width(), t.height(), t.thick(), t.yaw(), t.tilt()));
            for (int k = 0; k < t.glyph().size(); k++) {
                double[] p = t.glyph().get(k);
                o.append(k > 0 ? "," : "").append(Double.isNaN(p[0]) ? "null" : String.format("[%.3f,%.3f]", p[0], p[1]));
            }
            o.append("],\"pose\":[");
            for (int a = 0; a < 64; a++) {
                double[] p = TabletShape.pose(t, a, 64);
                o.append(a > 0 ? "," : "").append(String.format("[%.3f,%.3f,%.3f,%.3f,%.3f]", p[0], p[1], p[2], p[3], p[4]));
            }
            o.append("]}");
        }
        o.append("]}}");
        System.out.println(o);
    }

    private static void spurs(StringBuilder o, List<BoneShape.Spur> spurs) {
        o.append('[');
        for (int i = 0; i < spurs.size(); i++) {
            BoneShape.Spur s = spurs.get(i);
            if (i > 0) o.append(',');
            o.append(String.format("{\"o\":[%.3f,%.3f],\"tw\":%.3f,\"spine\":[", s.ox(), s.oz(), s.twist()));
            for (int k = 0; k <= BoneShape.SEGMENTS; k++) {
                double t = k / (double) BoneShape.SEGMENTS;
                double[] p = BoneShape.spine(s, t);
                o.append(k > 0 ? "," : "").append(String.format("[%.3f,%.3f,%.3f,%.4f]", p[0], p[1], p[2], BoneShape.thickness(s, t)));
            }
            o.append("]}");
        }
        o.append(']');
    }
}
