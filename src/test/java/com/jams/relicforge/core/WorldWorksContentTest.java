package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rfNNN: the world, damage, sky and item powers and the new condition motifs roll only where they can work. */
class WorldWorksContentTest {
    private final AxisPool pool = DefaultAxisPool.create();

    static final List<String> PAYLOADS = List.of("vex_swarm", "iron_sentinel", "earthen_pillar", "bulwark_wall", "dome_of_stone",
            "blink_bolt", "titans_grip", "swift_hands", "leaden", "waystone", "featherfall", "lightning_rod", "witchward", "hex_of_ruin",
            "martyr", "blood_oath", "moonrise", "day_of_reckoning", "fortunes_favour", "keen_edge", "frost_stride", "philosophers_stone");
    static final List<String> MOTIFS = List.of("underdark", "inferno", "outer_dark", "dunes", "tundra", "hunters_moon", "unravelling",
            "adrenal", "vigour", "bounty", "tempest");

    @Test
    void everyEntryIsNamedAndHasADemoNote() throws IOException {
        String lang = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        for (String id : PAYLOADS) {
            assertTrue(pool.get(AxisType.PAYLOAD, id).isPresent(), id);
            assertTrue(lang.contains("\"relicforge.payload." + id + "\""), "no name for " + id);
            assertTrue(lang.contains("\"demo.relicforge." + id + "\""), "no demo note for " + id);
        }
        for (String id : MOTIFS) {
            assertTrue(pool.get(AxisType.MOTIF, id).isPresent(), id);
            assertTrue(lang.contains("\"relicforge.motif." + id + "\""), "no name for " + id);
            assertTrue(lang.contains("\"demo.relicforge." + id + "\""), "no demo note for " + id);
            for (MotifRule r : pool.require(AxisType.MOTIF, id).rules()) assertNull(Conditions.problem(r.conditions()), id);
        }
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
    void theyRollAndOnlyWhereTheyWork() {
        RelicGenerator gen = new RelicGenerator(pool);
        Set<String> seen = new HashSet<>();
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 4000; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                // What it rolled with: its delivery and form (a bow or a thrown form lands like a shot).
                Set<String> delivery = new HashSet<>(pool.get(AxisType.DELIVERY, g.delivery()).map(AxisEntry::provides).orElse(Set.of()));
                if (g.form() != null && !g.form().isEmpty()) pool.get(AxisType.FORM, g.form()).ifPresent(f -> delivery.addAll(f.provides()));
                for (String p : g.payloads()) {
                    seen.add(p);
                    if (Set.of("iron_sentinel", "earthen_pillar", "bulwark_wall").contains(p)) {
                        for (String never : List.of("self_only", "centered", "toggle", "channel")) assertFalse(delivery.contains(never), p + " on " + g.delivery());
                    }
                    if (p.equals("blink_bolt")) assertTrue(delivery.contains("projectile") || delivery.contains("missile"), g.delivery());
                    if (Set.of("leaden", "hex_of_ruin", "blood_oath", "lightning_rod").contains(p)) assertFalse(delivery.contains("self_only"), p);
                    if (p.equals("moonrise") || p.equals("day_of_reckoning")) assertTrue(r.ordinal() >= Rarity.RARE.ordinal(), p);
                }
                seen.addAll(g.motifs());
            }
        }
        for (String id : PAYLOADS) assertTrue(seen.contains(id), id + " never rolls");
        for (String id : MOTIFS) assertTrue(seen.contains(id), id + " never rolls");
    }
}
