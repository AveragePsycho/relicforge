package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CastProfileTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    @Test
    void castModesFollowTheDelivery() {
        assertEquals(CastMode.TOGGLE, profile("aura").mode());
        assertEquals(CastMode.TOGGLE, profile("orbiting_constructs").mode());
        assertEquals(CastMode.CHANNEL, profile("beam").mode());
        assertEquals(CastMode.INSTANT, profile("bolt").mode());
        assertEquals(CastMode.INSTANT, profile("ground_eruption").mode());
    }

    @Test
    void physicalDeliveriesUseStamina() {
        assertEquals(ResourceKind.STAMINA, profile("touch").resource());
        assertEquals(ResourceKind.STAMINA, profile("thrown_spear").resource());
        assertEquals(ResourceKind.MANA, profile("bolt").resource());
    }

    @Test
    void sustainedEffectsDrainContinuously() {
        CastProfile aura = profile("aura");
        assertTrue(aura.costPerSecond() > 0);
        assertEquals(aura.costPerSecond(), aura.cost(), 1e-9);
        assertEquals(0.0, profile("bolt").costPerSecond(), 1e-9);
    }

    @Test
    void everyGeneratedRelicHasASaneProfile() {
        for (Rarity r : Rarity.values()) {
            for (long s = 0; s < 1000; s++) {
                CastProfile p = CastProfile.of(generator.generate(r, Seeds.mix(s), Set.of()), pool);
                assertTrue(p.cost() > 0 && p.cost() < 200, "cost " + p.cost());
                assertTrue(p.damage() > 0);
                assertTrue(p.cooldownTicks() > 0);
                assertTrue(p.range() > 0 && p.radius() > 0);
            }
        }
    }

    @Test
    void modifiersChangeTheNumbers() {
        RelicGenome base = with(relicWithDelivery("bolt"), List.of());
        RelicGenome cheap = with(base, List.of("reduced_cost"));
        RelicGenome costly = with(base, List.of("costly_amplify"));
        RelicGenome quick = with(base, List.of("quick_cast"));
        assertTrue(CastProfile.of(cheap, pool).cost() < CastProfile.of(base, pool).cost());
        assertTrue(CastProfile.of(costly, pool).damage() > CastProfile.of(base, pool).damage());
        assertTrue(CastProfile.of(quick, pool).cooldownTicks() < CastProfile.of(base, pool).cooldownTicks());
        assertTrue(CastProfile.of(base.withLevel(10), pool).damage() > CastProfile.of(base, pool).damage());
    }

    @Test
    void resourcePoolBehaves() {
        ResourcePool p = new ResourcePool(10);
        assertFalse(p.trySpend(11));
        assertEquals(10.0, p.current(), 1e-9);
        assertTrue(p.trySpend(4));
        assertEquals(6.0, p.current(), 1e-9);
        assertEquals(6.0, p.drain(50), 1e-9);
        for (int i = 0; i < 40; i++) p.regen(10, 15);
        assertEquals(15.0, p.current(), 1e-9);
    }

    private CastProfile profile(String delivery) {
        return CastProfile.of(relicWithDelivery(delivery), pool);
    }

    private RelicGenome relicWithDelivery(String delivery) {
        RelicGenome g = generator.generate(Rarity.RARE, 42, Set.of());
        return new RelicGenome(g.seed(), g.rarity(), 1, 1.0, delivery, List.of("burst_damage"), List.of(),
                List.of(), g.elements(), List.of(), List.of(), g.name());
    }

    private static RelicGenome with(RelicGenome g, List<String> modifiers) {
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.payloads(), g.motifs(),
                modifiers, g.elements(), g.dormant(), g.lineage(), g.name());
    }
}
