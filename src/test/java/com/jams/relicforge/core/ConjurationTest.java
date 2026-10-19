package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.conjure.OrbitSpec;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ConjurationTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(pool);

    private static RelicGenome conjured(Rarity r, String delivery, String form, List<String> modifiers) {
        return new RelicGenome(7, r, 1, 1.0, delivery, form, List.of("burst_damage"), List.of(), modifiers,
                List.of("ice"), List.of(), List.of(), "x");
    }

    @Test
    void conjuredDeliveriesAlwaysRollAFittingFormAndOthersNever() {
        Set<String> seen = new HashSet<>();
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 3000; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                if (!g.hasDelivery()) continue; // a pure passive: nothing to conjure
                Set<String> tags = pool.require(AxisType.DELIVERY, g.delivery()).provides();
                boolean conjured = tags.contains("conjured");
                // rf89: orbits roll what they carry too, from their own forms.
                assertEquals(conjured || tags.contains("orbiting"), g.hasForm(), g.toString());
                if (!g.hasForm()) continue;
                seen.add(g.form());
                if (!conjured) {
                    assertTrue(OrbitSpec.FORMS.contains(g.form()), g.toString());
                    continue;
                }
                assertNotNull(ConjuredSpec.of(g, pool), g.toString());
                assertFalse(g.activeMotifs().contains("echo_recast"), "echoes never roll on conjured relics");
            }
        }
        // (rf281: a floor's forms roll only on its own relics, FloorStockTest.)
        for (AxisEntry f : pool.entries(AxisType.FORM)) if (!f.hasOrigin()) assertTrue(seen.contains(f.id()), f.id() + " never rolled");
    }

    @Test
    void conjuredRelicsAreNamedForTheirForm() {
        int checked = 0;
        for (long seed = 0; seed < 2000 && checked < 50; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed, Set.of("conjured_armament"));
            if (!g.hasForm()) continue;
            checked++;
            List<String> nouns = pool.require(AxisType.FORM, g.form()).words();
            assertTrue(nouns.stream().anyMatch(n -> g.name().contains(n)), g.name() + " should name its " + g.form());
        }
        assertTrue(checked > 10);
    }

    @Test
    void fusionKeepsASharedForm() {
        RelicGenome a = null, b = null;
        for (long seed = 0; seed < 20000 && b == null; seed++) {
            RelicGenome g = gen.generate(Rarity.UNCOMMON, seed, Set.of("conjured_armament", "greataxe"));
            if (!g.form().equals("greataxe")) continue;
            if (a == null) a = g;
            else b = g;
        }
        assertNotNull(b);
        RelicGenome fused = new Fusion(pool).fuse(List.of(a, b), 99);
        assertEquals("conjured_armament", fused.delivery());
        assertEquals("greataxe", fused.form());
        assertNull(CoreTestSupport.firstIncoherence(pool, fused));
    }

    @Test
    void weaponsLastTwentyToThirtySecondsByRarity() {
        int common = ConjuredSpec.of(conjured(Rarity.COMMON, "conjured_armament", "blade", List.of()), pool).lifetimeTicks();
        int mythic = ConjuredSpec.of(conjured(Rarity.MYTHIC, "conjured_armament", "blade", List.of()), pool).lifetimeTicks();
        assertTrue(common >= 20 * 20 && mythic <= 30 * 20 && mythic > common, common + " to " + mythic);
        ConjuredSpec honed = ConjuredSpec.of(conjured(Rarity.COMMON, "conjured_armament", "blade", List.of("honed")), pool);
        assertTrue(honed.lifetimeTicks() < common, "honed: sharper but shorter-lived");
        assertTrue(honed.weaponDamage() > ConjuredSpec.of(conjured(Rarity.COMMON, "conjured_armament", "blade", List.of()), pool).weaponDamage());
    }

    @Test
    void heavyWeaponsHitHarderAndSlowerAndDeliverMorePerHit() {
        ConjuredSpec blade = ConjuredSpec.of(conjured(Rarity.RARE, "conjured_armament", "blade", List.of()), pool);
        ConjuredSpec axe = ConjuredSpec.of(conjured(Rarity.RARE, "conjured_armament", "greataxe", List.of()), pool);
        assertTrue(axe.weaponDamage() > blade.weaponDamage());
        assertTrue(axe.attackSpeed() < blade.attackSpeed());
        assertTrue(axe.hitIntensity() > blade.hitIntensity());
        // Relic damage per second is roughly even across melee forms.
        assertEquals(blade.hitIntensity() * blade.attackSpeed(), axe.hitIntensity() * axe.attackSpeed(), 0.05);
        assertTrue(ConjuredSpec.of(conjured(Rarity.RARE, "conjured_armament", "spear", List.of()), pool).reachBonus() > 0);
    }

    @Test
    void chargesComeFromRarityAndStockpiled() {
        ConjuredSpec javelins = ConjuredSpec.of(conjured(Rarity.UNCOMMON, "thrown_spear", "javelin", List.of()), pool);
        assertEquals(ConjuredSpec.Kind.THROWABLE, javelins.kind());
        assertTrue(javelins.charges() > 1);
        assertTrue(ConjuredSpec.of(conjured(Rarity.UNCOMMON, "thrown_spear", "javelin", List.of("stockpiled")), pool).charges() > javelins.charges());
        assertTrue(ConjuredSpec.of(conjured(Rarity.MYTHIC, "thrown_spear", "javelin", List.of()), pool).charges() >= javelins.charges());
        ConjuredSpec traps = ConjuredSpec.of(conjured(Rarity.RARE, "conjured_trap", "glyph", List.of("stockpiled")), pool);
        assertEquals(ConjuredSpec.Kind.TRAP, traps.kind());
        assertTrue(traps.charges() > ConjuredSpec.of(conjured(Rarity.RARE, "conjured_trap", "glyph", List.of()), pool).charges());
        assertTrue(traps.maxDevices() >= traps.charges(), "every stockpiled trap can stand at once");
        assertEquals(ConjuredSpec.Kind.PLACEABLE, ConjuredSpec.of(conjured(Rarity.RARE, "conjured_structure", "dome", List.of()), pool).kind());
    }

    @Test
    void sharedConjuringOnlyWhenRolled() {
        assertFalse(ConjuredSpec.of(conjured(Rarity.RARE, "conjured_armament", "blade", List.of()), pool).shared());
        assertTrue(ConjuredSpec.of(conjured(Rarity.RARE, "conjured_armament", "blade", List.of("shared_conjuring")), pool).shared());
        assertNull(ConjuredSpec.of(conjured(Rarity.RARE, "bolt", "", List.of()), pool), "bolts conjure nothing");
    }

    @Test
    void formMotifsOnlyRollOnTheirForms() {
        for (long seed = 0; seed < 6000; seed++) {
            RelicGenome g = gen.generate(Rarity.FABLED, seed, Set.of());
            List<String> m = g.activeMotifs();
            if (m.contains("volley")) assertEquals("bow", g.form());
            if (m.contains("riposte")) assertEquals("shield", g.form());
            if (m.contains("tripwire")) assertEquals("conjured_trap", g.delivery());
            if (m.contains("last_rites")) assertTrue(g.hasForm());
        }
    }
}
