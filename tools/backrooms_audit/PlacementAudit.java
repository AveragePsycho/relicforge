import com.jams.relicforge.core.backrooms.*;

import java.util.*;

/**
 * Prints the decor audit ({@link DecorAudit}: wall-hung things on real wall and in sight, ceiling-hung things under a
 * ceiling, furniture on a floor) per level with example spots to take a preview shot at, or dumps the tiles round one.
 *
 * <pre>  tools/backrooms_audit/run.sh [seed] [regions] [epochs] [level...]
 *  tools/backrooms_audit/run.sh dump level seed x y z [epoch]</pre>
 */
public class PlacementAudit {
    public static void main(String[] a) {
        if (a.length > 0 && a[0].equals("dump")) { dump(a); return; }
        long seed = a.length > 0 ? Long.parseLong(a[0]) : 7;
        int regions = a.length > 1 ? Integer.parseInt(a[1]) : 4;
        int epochs = a.length > 2 ? Integer.parseInt(a[2]) : 2;
        List<String> ids = a.length > 3 ? Arrays.asList(a).subList(3, a.length)
                : List.of("lobby", "parkade", "boiler_rooms", "pool_rooms", "mall", "hotel", "school", "library");
        for (String id : ids) audit(plan(id, seed), regions, epochs);
    }

    /** dump level seed x y z [epoch]: the tiles round a block, a slice per storey y-1..y+1 (kind.part@facing). */
    static void dump(String[] a) {
        LevelPlan plan = plan(a[1], Long.parseLong(a[2]));
        int x = Integer.parseInt(a[3]), y = Integer.parseInt(a[4]), z = Integer.parseInt(a[5]);
        int e = a.length > 6 ? Integer.parseInt(a[6]) : 0;
        Epochs eps = (rx, rz) -> e;
        for (int dy = 1; dy >= -1; dy--) {
            System.out.println("y " + (y + dy) + "   (rows z " + (z - 4) + ".." + (z + 4) + ", columns x " + (x - 4) + ".." + (x + 4) + ")");
            for (int dz = -4; dz <= 4; dz++) {
                StringBuilder b = new StringBuilder();
                for (int dx = -4; dx <= 4; dx++) {
                    int t = plan.tile(x + dx, y + dy, z + dz, eps);
                    String c = t == Tile.AIR ? "." : Tile.kind(t) + (Tile.kind(t) >= 67 ? "." + Tile.piecePart(t) : "") + "@" + (Tile.variant(t) & 7);
                    if (dx == 0 && dz == 0) c = "[" + c + "]";
                    b.append(String.format("%10s", c));
                }
                System.out.println(b);
            }
        }
    }

    static LevelPlan plan(String id, long seed) {
        return switch (id) {
            case "parkade" -> new ParkadeLevel(seed);
            case "boiler_rooms" -> new BoilerLevel(seed);
            case "pool_rooms" -> new PoolLevel(seed);
            case "mall" -> new MallLevel(seed);
            case "hotel" -> new HotelLevel(seed);
            case "school" -> new SchoolLevel(seed);
            case "library" -> new LibraryLevel(seed);
            case "abyss" -> new AbyssLevel(seed);
            default -> new BackroomsLayout(seed);
        };
    }

    static void audit(LevelPlan plan, int regions, int epochs) {
        DecorAudit.Report r = DecorAudit.run(plan, regions, epochs);
        System.out.println("== " + plan.id() + " (" + regions + "x" + regions + " regions, " + epochs + " epochs)");
        r.placed().forEach((k, v) -> System.out.println("   placed " + k + ": " + v));
        if (r.clean()) System.out.println("   no problems");
        r.problems().forEach((k, v) -> System.out.println("   " + k + ": " + v + "  e.g. " + r.where().get(k)));
    }
}
