import com.jams.relicforge.core.blight.HoldPlan;
import com.jams.relicforge.core.blight.works.HoldWorks;
import com.jams.relicforge.core.blight.works.Part;
import com.jams.relicforge.core.blight.works.Shape;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * rf222: writes a Hold floor built as Works (HoldWorks) as "x y z PART" lines for render.py, with its rooms as
 * "# room TYPE x y z rx ry" lines and its resin cells as RESIN.
 *
 * <p>Usage: java HoldDump seed index strain order out.txt
 */
public class HoldDump {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        int index = Integer.parseInt(a[1]), strain = Integer.parseInt(a[2]), order = Integer.parseInt(a[3]);
        List<HoldPlan.Mirror> works = new ArrayList<>();
        works.add(new HoldPlan.Mirror(0.3, HoldPlan.Room.LARDER));
        works.add(new HoldPlan.Mirror(0.3 + Math.PI * 2 / order * (order / 2), HoldPlan.Room.NEST));
        works.add(new HoldPlan.Mirror(0.3 + Math.PI * 2 / order, HoldPlan.Room.GUT));
        works.add(new HoldPlan.Mirror(0.3 + Math.PI * 2 / order * (order - 1), HoldPlan.Room.CHOIR));
        HoldPlan.Floor f = HoldPlan.floor(seed, index, strain, new HoldPlan.Spokes(order, 0.3, works));
        HoldWorks.Layout l = HoldWorks.floor(f);
        try (PrintWriter out = new PrintWriter(a[4])) {
            for (HoldPlan.Chamber c : f.chambers())
                out.println("# room " + c.type() + " " + c.x() + " " + c.y() + " " + c.z() + " " + c.rx() + " " + c.ry());
            java.util.Set<Long> resin = new java.util.HashSet<>();
            for (int[] r : l.resin()) {
                resin.add(Shape.key(r[0], r[1], r[2]));
                out.println(r[0] + " " + r[1] + " " + r[2] + " RESIN");
            }
            for (Shape.Cell c : l.shape().cells()) {
                if (c.part() == Part.AIR || c.part() == Part.CUT || resin.contains(Shape.key(c.x(), c.y(), c.z()))) continue;
                out.println(c.x() + " " + c.y() + " " + c.z() + " " + c.part());
            }
        }
    }
}
