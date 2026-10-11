package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.role.Triggers;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.visual.ProcTheme;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The look a rule goes off in, read from the rule (rf256), and the cues' wire format. */
class ProcThemeTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private ProcTheme motif(String id) {
        List<MotifRule> rules = pool.require(AxisType.MOTIF, id).rules();
        assertFalse(rules.isEmpty(), id + " has rules");
        return ProcTheme.of(rules.get(0));
    }

    private ProcTheme modifier(String id) {
        return ProcTheme.of(pool.require(AxisType.MODIFIER, id).rules().get(0));
    }

    @Test
    void conditionMotifsGoOffInTheirOwnLook() {
        assertEquals(ProcTheme.HOLY, motif("smiting"));
        assertEquals(ProcTheme.SHADOW, motif("ambush"));
        assertEquals(ProcTheme.GIANT, motif("giantsbane"));
        assertEquals(ProcTheme.FIRE, motif("kindling"));
        assertEquals(ProcTheme.BLOOD, motif("first_blood"));
        assertEquals(ProcTheme.HUNT, motif("predation"));
        assertEquals(ProcTheme.FARSIGHT, motif("long_shot"));
        assertEquals(ProcTheme.POINT_BLANK, motif("point_blank"));
        assertEquals(ProcTheme.SKY, motif("skyfall"));
        assertEquals(ProcTheme.MOON, motif("nocturne"));
        assertEquals(ProcTheme.SUN, motif("high_noon"));
        assertEquals(ProcTheme.STORM, motif("squall"));
        assertEquals(ProcTheme.TIDE, motif("riptide"));
        assertEquals(ProcTheme.GLOOM, motif("gloom"));
    }

    @Test
    void ruleModifiersTakeTheLookOfWhatTheyDo() {
        assertEquals(ProcTheme.FIRE, modifier("smouldering"), "a chance carries no look; the ignite does");
        assertEquals(ProcTheme.MANA, modifier("thrifty"));
        assertEquals(ProcTheme.STAGGER, modifier("staggering"));
    }

    @Test
    void aDatapackRuleGetsALookWithNoJava() {
        assertEquals(ProcTheme.INFERNO, ProcTheme.of(MotifRule.of("cast", Map.of("dimension", "minecraft:the_nether"))));
        assertEquals(ProcTheme.VOID, ProcTheme.of(MotifRule.of("cast", Map.of("dimension", "minecraft:the_end"))));
        assertEquals(ProcTheme.DEEP, ProcTheme.of(MotifRule.of("cast", Map.of("y_below", 0))));
        assertEquals(ProcTheme.FROST, ProcTheme.of(MotifRule.of("cast", Map.of("biome", "#minecraft:is_taiga"))));
        assertEquals(ProcTheme.SUN, ProcTheme.of(MotifRule.of("cast", Map.of("biome", "minecraft:desert"))));
        assertEquals(ProcTheme.RUNE, ProcTheme.of(MotifRule.of("hit", Map.of("target_stacks", 3))));
        // Only exclusions say nothing about the look; nor does a bare chance with an action that has none.
        assertEquals(ProcTheme.NONE, ProcTheme.of(MotifRule.of("hit", Map.of("target", "!undead"))));
        assertEquals(ProcTheme.NONE, ProcTheme.of(MotifRule.of("hit", Map.of("chance", 0.5), EffectSpec.of("damage", "share", 1))));
    }

    @Test
    void dataTriggersFlashInTheirOwnLook() {
        Triggers.Spec nocturnal = Triggers.of("nocturnal", pool), cratering = Triggers.of("cratering", pool);
        assertEquals(ProcTheme.MOON, ProcTheme.ofTrigger(nocturnal.event(), nocturnal.conditions(), nocturnal.fall(), Triggers.LANDING_FALL));
        assertEquals(ProcTheme.CRATER, ProcTheme.ofTrigger(cratering.event(), cratering.conditions(), cratering.fall(), Triggers.LANDING_FALL));
        Triggers.Spec landing = Triggers.of("landing", pool);
        assertEquals(ProcTheme.NONE, ProcTheme.ofTrigger(landing.event(), landing.conditions(), landing.fall(), Triggers.LANDING_FALL),
                "the built-in triggers keep their own chime and flash");
    }

    @Test
    void theNewLooksAreValidSettings() {
        assertNull(DeliverySpec.problem(DeliverySpec.of("arc", "swing", "angle", 220)));
        assertNull(DeliverySpec.problem(DeliverySpec.of("area", "cataclysm", "radius", 4)));
        assertEquals("swing", pool.require(AxisType.DELIVERY, "cleave").settings().look());
        assertEquals("cataclysm", pool.require(AxisType.DELIVERY, "cataclysm").settings().look());
    }

    @Test
    void aCueAndItsThemeSurviveTheWire() {
        // Visuals packs cue + 256 * theme into a float; every pair must come back whole.
        for (PowerCue cue : PowerCue.values()) {
            assertTrue(cue.ordinal() < 256);
            for (int theme : new int[]{0, ProcTheme.values().length - 1, 100, 360}) {
                int code = Math.round((float) (cue.ordinal() + 256f * theme));
                assertEquals(cue, PowerCue.of(code & 255));
                assertEquals(theme, code >> 8);
            }
        }
    }
}
