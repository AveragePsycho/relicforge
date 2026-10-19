package com.jams.relicforge.core;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MobRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** rf223: taunt, pacify, tame and shapes. */
class MobRulesTest {
    @Test
    void aShapeIsLeftBeByItsKindOrWhoItNames() {
        EffectSpec wolf = EffectSpec.of("shape", "entity", "wolf");
        assertEquals(List.of("minecraft:wolf"), MobRules.ignoredBy(wolf));
        assertTrue(MobRules.ignores(MobRules.ignoredBy(wolf), "minecraft:wolf", List.of()));
        assertFalse(MobRules.ignores(MobRules.ignoredBy(wolf), "minecraft:zombie", List.of()));
        EffectSpec undead = EffectSpec.of("shape", "entity", "zombie", "ignored_by", List.of("#minecraft:skeletons", "husk"));
        assertTrue(MobRules.ignores(MobRules.ignoredBy(undead), "minecraft:stray", List.of("minecraft:skeletons")));
        assertTrue(MobRules.ignores(MobRules.ignoredBy(undead), "minecraft:husk", List.of()));
        assertFalse(MobRules.ignores(MobRules.ignoredBy(undead), "minecraft:zombie", List.of()), "the list replaces the kind");
    }
}
