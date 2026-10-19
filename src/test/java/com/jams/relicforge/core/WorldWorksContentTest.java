package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf254: the world, damage, sky and item powers and the new condition motifs roll only where they can work. */
class WorldWorksContentTest {
    private final AxisPool pool = DefaultAxisPool.create();

    /** What the pass added; each has a demo note. */
    static final List<String> PAYLOADS = List.of("vex_swarm", "iron_sentinel", "earthen_pillar", "bulwark_wall", "dome_of_stone",
            "blink_bolt", "titans_grip", "swift_hands", "leaden", "waystone", "featherfall", "lightning_rod", "witchward", "hex_of_ruin",
            "martyr", "blood_oath", "moonrise", "day_of_reckoning", "fortunes_favour", "keen_edge", "frost_stride", "philosophers_stone");
    static final List<String> MOTIFS = List.of("underdark", "inferno", "outer_dark", "dunes", "tundra", "hunters_moon", "unravelling",
            "adrenal", "vigour", "bounty", "tempest");

    @Test
    void everyEntryHasADemoNote() {
        for (List<String> ids : List.of(PAYLOADS, MOTIFS)) for (String id : ids) TestLang.assertHas("demo.relicforge." + id);
    }

    @Test
    void skyPowersAreRareAndOnlyOnASneakMoveOrAnAim() {
        for (String id : List.of("moonrise", "day_of_reckoning")) {
            AxisEntry e = pool.require(AxisType.PAYLOAD, id);
            assertEquals(Rarity.RARE, e.minRarity(), id);
            assertTrue(e.provides().contains("sky"), id);
            assertTrue(e.excludes().containsAll(Set.of("toggle", "channel")), id);
            e.effects().stream().filter(f -> f.type().equals("weather") || f.type().equals("time"))
                    .forEach(f -> assertTrue("sneak".equals(f.params().get("input"))
                            || e.effects().stream().anyMatch(a -> a.type().equals("aim")), id + " calls the sky on a plain cast"));
        }
    }

    @Test
    void theyRollOnlyWhereTheyWork() {
        RelicGenerator gen = new RelicGenerator(pool);
        Set<String> placed = Set.of("iron_sentinel", "earthen_pillar", "bulwark_wall");
        Set<String> onTheHit = Set.of("leaden", "hex_of_ruin", "blood_oath", "lightning_rod");
        Set<String> sky = Set.of("moonrise", "day_of_reckoning");
        // Each three times likelier, so they come up often.
        Set<String> leaning = new HashSet<>(placed);
        leaning.addAll(onTheHit);
        leaning.addAll(sky);
        leaning.add("blink_bolt");
        int checked = 0;
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 1000; seed++) {
                RelicGenome g = gen.generate(r, seed, leaning);
                // What it rolled with: its delivery and form (a bow or a thrown form lands like a shot).
                Set<String> delivery = new HashSet<>(pool.get(AxisType.DELIVERY, g.delivery()).map(AxisEntry::provides).orElse(Set.of()));
                if (g.form() != null && !g.form().isEmpty()) pool.get(AxisType.FORM, g.form()).ifPresent(f -> delivery.addAll(f.provides()));
                for (String p : g.payloads()) {
                    if (!leaning.contains(p)) continue;
                    checked++;
                    if (placed.contains(p)) {
                        for (String never : List.of("self_only", "centered", "toggle", "channel")) assertFalse(delivery.contains(never), p + " on " + g.delivery());
                    }
                    if (p.equals("blink_bolt")) assertTrue(delivery.contains("projectile") || delivery.contains("missile"), g.delivery());
                    if (onTheHit.contains(p)) assertFalse(delivery.contains("self_only"), p);
                    if (sky.contains(p)) assertTrue(r.atLeast(Rarity.RARE), p);
                }
            }
        }
        assertTrue(checked > 100, "checked " + checked);
    }

}
