package com.jams.relicforge.core.blight.ledger;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Bargainer sells (rf232), for Blight Ichor (what the Ledger pays in): more as your Renown grows. A ware is an
 * item id and count, or a roll: {@code relic:<strain>} (a relic rolled at that strain) or {@code artifact:<rank>}, or a
 * Breach Key imprint ({@code imprint:add} or {@code imprint:reroll}, part 5 step 5).
 */
public final class BargainerStock {
    private BargainerStock() {}

    public record Ware(String id, int count, int price, int rank, int uses) {
        public boolean roll() {
            return id.startsWith("relic:") || id.startsWith("artifact:");
        }

        /** A roll's strain or rank. */
        public int level() {
            return Integer.parseInt(id.substring(id.indexOf(':') + 1));
        }
    }

    public static final List<Ware> ALL = List.of(
            new Ware("minecraft:golden_apple", 1, 2, 0, 4),
            new Ware("minecraft:ender_pearl", 4, 3, 0, 4),
            new Ware("minecraft:experience_bottle", 8, 4, 0, 4),
            new Ware("relicforge:sealing_bench", 1, 4, 1, 1),
            new Ware("relic:40", 1, 6, 1, 1),
            new Ware("artifact:60", 1, 10, 2, 1),
            new Ware("minecraft:enchanted_golden_apple", 1, 14, 2, 1),
            new Ware("relic:120", 1, 16, 3, 1),
            new Ware("minecraft:totem_of_undying", 1, 24, 4, 1),
            new Ware("artifact:140", 1, 20, 4, 1),
            new Ware("relic:200", 1, 32, 5, 1),
            new Ware("relicforge:hegemon_kernel", 1, 48, 6, 1),
            new Ware("imprint:add", 1, 36, 6, 2),
            new Ware("imprint:reroll", 1, 28, 6, 2));

    /** What someone of Renown rank {@code rank} is offered. */
    public static List<Ware> forRank(int rank) {
        List<Ware> out = new ArrayList<>();
        for (Ware w : ALL) if (w.rank() <= rank) out.add(w);
        return out;
    }
}
