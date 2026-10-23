package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.DamageScales;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.WoundRules;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.mimicry.MoveBook;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The damage payloads (2026-10-23, relic-powers/damage-payloads/damage-payloads-design.md). */
class DamagePayloadsTest {
    private final AxisPool pool = DefaultAxisPool.create();

    static final List<String> NEW = List.of("rupture", "impact", "barbs", "lacerate", "shrapnel", "hone", "haymaker",
            "coup_de_grace", "ambush", "giantsbane", "isolate", "catalyst", "spillover", "breach", "grievous", "aftershock");

    private static DamageScales.Facts facts(double missing, boolean unaware, double size, boolean isolated, int statuses,
                                            double waited, int streak, boolean boss) {
        return new DamageScales.Facts(missing, unaware, size, isolated, statuses, waited, streak, boss);
    }

    private static final DamageScales.Facts NOTHING = facts(0, false, 0, false, 0, 0, 0, false);

    @Test
    void everyNewPayloadHitsAndIsKnown() {
        for (String id : NEW) {
            AxisEntry e = pool.get(AxisType.PAYLOAD, id).orElseThrow(() -> new AssertionError("missing " + id));
            assertTrue(e.provides().contains("damage"), id + " provides damage");
            assertTrue(e.excludes().contains("self_only"), id + " needs something to hit");
            assertTrue(EffectProfile.hitShare(List.of(id), pool) > 0, id + " has a hit of its own");
            for (EffectSpec fx : e.effects()) assertTrue(Primitives.known(fx.type()), id + ": " + fx.type());
            assertTrue(TestLang.has("relicforge.payload." + id), id + " name");
        }
    }

    @Test
    void scaledHitsGrowWithTheMomentWithinTheirCeiling() {
        EffectSpec coup = pool.get(AxisType.PAYLOAD, "coup_de_grace").orElseThrow().effects().get(0);
        assertEquals(0.5, DamageScales.share(coup, NOTHING), 1e-9);
        assertEquals(1.1, DamageScales.share(coup, facts(0.5, false, 0, false, 0, 0, 0, false)), 1e-9);
        assertEquals(1.7, DamageScales.share(coup, facts(1, false, 0, false, 0, 0, 0, false)), 1e-9);
        assertEquals(1.3, DamageScales.share(coup, facts(1, false, 0, false, 0, 0, 0, true)), 1e-9, "a boss caps it (4A)");
        assertEquals(1.7, DamageScales.ceiling(coup), 1e-9);

        EffectSpec ambush = pool.get(AxisType.PAYLOAD, "ambush").orElseThrow().effects().get(0);
        assertEquals(0.6, DamageScales.share(ambush, NOTHING), 1e-9);
        assertEquals(1.6, DamageScales.share(ambush, facts(0, true, 0, false, 0, 0, 0, false)), 1e-9);

        EffectSpec catalyst = pool.get(AxisType.PAYLOAD, "catalyst").orElseThrow().effects().get(0);
        assertEquals(1.6, DamageScales.share(catalyst, facts(0, false, 0, false, 2, 0, 0, false)), 1e-9);
        assertEquals(2.1, DamageScales.share(catalyst, facts(0, false, 0, false, 9, 0, 0, false)), 1e-9, "three statuses count");

        EffectSpec hone = pool.get(AxisType.PAYLOAD, "hone").orElseThrow().effects().get(0);
        assertEquals(0.7, DamageScales.share(hone, NOTHING), 1e-9);
        assertEquals(1.45, DamageScales.share(hone, facts(0, false, 0, false, 0, 0, 5, false)), 1e-9);
        assertEquals(1.45, DamageScales.share(hone, facts(0, false, 0, false, 0, 0, 40, false)), 1e-9);

        EffectSpec haymaker = pool.get(AxisType.PAYLOAD, "haymaker").orElseThrow().effects().get(0);
        assertEquals(0.5, DamageScales.share(haymaker, NOTHING), 1e-9);
        assertEquals(1.15, DamageScales.share(haymaker, facts(0, false, 0, false, 0, 4, 0, false)), 1e-9);
        assertEquals(1.8, DamageScales.share(haymaker, facts(0, false, 0, false, 0, 1e6, 0, false)), 1e-9, "never fired: fully wound");

        EffectSpec isolate = pool.get(AxisType.PAYLOAD, "isolate").orElseThrow().effects().get(0);
        assertEquals(1.4, DamageScales.share(isolate, facts(0, false, 0, true, 0, 0, 0, false)), 1e-9);
    }

    @Test
    void sizeReadsBodyOrHealthAgainstTheCaster() {
        // A player against a zombie: the same.
        assertEquals(0, DamageScales.size(1.95, 0.6, 20, 1.8, 0.6, 20), 0.05);
        // A ravager (2.2 tall, 1.95 wide, 100 health) is as big as it gets.
        assertEquals(1, DamageScales.size(2.2, 1.95, 100, 1.8, 0.6, 20), 1e-9);
        // Smaller than you never goes below nothing.
        assertEquals(0, DamageScales.size(0.5, 0.4, 8, 1.8, 0.6, 20), 1e-9);
        // A wither: small body, a world of health.
        assertEquals(1, DamageScales.size(3.5, 0.9, 300, 1.8, 0.6, 20), 1e-9);
    }

    @Test
    void woundMaths() {
        assertEquals(0.9, WoundRules.rupturePop(0.9, 0.2, 0, 3), 1e-9);
        assertEquals(1.5, WoundRules.rupturePop(0.9, 0.2, 7, 3), 1e-9, "at most three adds");
        assertEquals(8, WoundRules.spill(10, 0.8), 1e-9);
        assertEquals(0, WoundRules.spill(-3, 0.8), 1e-9);
        assertEquals(0.18, WoundRules.bleed(0.06, 0.18, 1.0), 1e-9);
        assertEquals(0.06, WoundRules.bleed(0.06, 0.18, 0.1), 1e-9);
        assertTrue(WoundRules.inCone(3, 0.5, 6, 30));
        assertFalse(WoundRules.inCone(3, 2.5, 6, 30), "too far off the line");
        assertFalse(WoundRules.inCone(-1, 0, 6, 30), "in front of the target");
        assertFalse(WoundRules.inCone(7, 0, 6, 30), "out of reach");
    }

    @Test
    void hollowFinishersHitAndBuffsAreBuffs() {
        assertTrue(EffectProfile.hitShare(List.of("eviscerate"), pool) > 0);
        assertTrue(EffectProfile.hitShare(List.of("unload"), pool) > 0);
        for (String buff : List.of("keen_edge", "titans_grip", "berserk")) {
            assertFalse(pool.get(AxisType.PAYLOAD, buff).orElseThrow().provides().contains("damage"), buff + " is a buff");
        }
    }

    @Test
    void mostCastRelicsThatStrikeNowHit() {
        RelicGenerator gen = new RelicGenerator(pool);
        for (Rarity r : List.of(Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE)) {
            int striking = 0, hitting = 0, full = 0;
            for (long seed = 0; seed < 3000; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                if (!g.isActive() || !g.hasDelivery()) continue;
                boolean selfOnly = pool.get(AxisType.DELIVERY, g.delivery()).map(e -> e.provides().contains("self_only")).orElse(false);
                if (selfOnly) continue;
                striking++;
                double share = EffectProfile.hitShare(g.payloads(), pool);
                if (share > 0) hitting++;
                if (share >= 0.8 || g.payloads().stream().anyMatch(p -> pool.get(AxisType.PAYLOAD, p)
                        .map(e -> e.effects().stream().anyMatch(DamageScales::scaled)).orElse(false))) full++;
            }
            double rate = hitting / (double) striking;
            System.out.printf("%s: %d striking relics, %.0f%% hit, %.0f%% at full strength or scaling%n", r, striking, rate * 100, full * 100.0 / striking);
            assertTrue(rate >= 0.6, r + ": only " + rate + " of striking relics hit");
        }
    }

    @Test
    void mimicryMovesLandAsTheyShould() {
        assertEquals(List.of("impact"), MoveBook.vanilla("minecraft:ravager", MoveBook.Event.STRIKE).payloads());
        for (String key : MoveBook.vanillaKeys()) {
            String[] parts = key.split("/");
            var t = MoveBook.vanilla(parts[0], MoveBook.Event.valueOf(parts[1].toUpperCase(java.util.Locale.ROOT)));
            for (String p : t.payloads()) assertTrue(pool.get(AxisType.PAYLOAD, p).isPresent(), key + " " + p);
        }
    }
}
