package com.jams.relicforge.core.blight.works;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * Sets a Hive's plan on the land (part 4, the Works, step 2): each Work's shape and the height of its terrace, and the
 * conduits between them. Pure, so the game's builder and the offline pictures place a Hive the same way. Positions
 * are blocks from the Heart; the Apex stands on the Heart (its apron at the Heart's feet), the others on terraces cut
 * level at the middle height of the ground under them.
 */
public final class HiveLayout {
    private HiveLayout() {}

    /** A Work's shape at the given strain (only the Apex changes with it). */
    public static Shape shape(HivePlan.Plan p, HivePlan.Kind k, int strain) {
        return switch (k) {
            case APEX -> HivePlan.apex(p, strain);
            case SIPHON -> HivePlan.siphon(p);
            case FOUNDRY -> {
                HivePlan.Site s = p.site(k);
                yield HivePlan.foundry(p, Math.atan2(-s.z(), -s.x()));
            }
        };
    }

    /**
     * The height of a Work's terrace floor from the Heart: the Apex's is the Heart's own (0); another's is the middle
     * (median) of the ground's top under its terrace, {@code ground(x, z)} giving the top solid block's height there.
     */
    public static int terraceY(HivePlan.Plan p, HivePlan.Site s, IntBinaryOperator ground) {
        if (s.kind() == HivePlan.Kind.APEX) return 0;
        int n = p.order(), r = s.radius(), reach = Shape.reach(n, r);
        List<Integer> hs = new ArrayList<>();
        for (int x = -reach; x <= reach; x += 2)
            for (int z = -reach; z <= reach; z += 2)
                if (Shape.poly(x, z, n, p.turn()) <= r) hs.add(ground.applyAsInt(s.x() + x, s.z() + z));
        int[] a = hs.stream().mapToInt(Integer::intValue).toArray();
        Arrays.sort(a);
        return a.length == 0 ? 0 : a[a.length / 2];
    }

    /** The conduit from the Apex to a Work whose terrace floor is at {@code y}: on the apron, climbing to stand on the terrace. */
    public static List<int[]> conduit(HivePlan.Plan p, HivePlan.Site s, int y) {
        return HivePlan.conduit(p, s, 0, y + 1);
    }
}
