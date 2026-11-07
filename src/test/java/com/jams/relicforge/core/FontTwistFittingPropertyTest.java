package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProperty;
import com.jams.relicforge.core.artifact.StatLine;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.FittingSlot;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.Twist;
import com.jams.relicforge.core.workshop.Workmanship;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Forging rework leftovers: gear twists at the Soul Font, and fittings carrying their material's property. */
class FontTwistFittingPropertyTest {
    @Test
    void fabledAndMythicBindingsSpinTheAltarsWheel() {
        assertEquals(Twist.NONE, Twist.font(1, null));
        assertEquals(Twist.NONE, Twist.font(1, Rarity.RARE), "below Fabled the font meets no twist");
        List<Twist> altar = Twist.wheel(Stage.RESONANCE);
        assertEquals(altar, Twist.wheel(Stage.SOUL), "the font spins the altar's wheel");
        boolean anyLucky = false;
        for (long seed = 0; seed < 400; seed++) {
            Twist f = Twist.font(seed, Rarity.FABLED);
            assertTrue(f.any() && altar.contains(f));
            anyLucky |= f == Twist.LUCKY;
            Twist m = Twist.font(seed, Rarity.MYTHIC);
            assertTrue(m.any() && m != Twist.LUCKY, "a Mythic binding never lands on a lucky break");
            assertEquals(f, Twist.font(seed, Rarity.FABLED), "the same work always meets the same twist");
        }
        assertTrue(anyLucky, "a Fabled binding can still be lucky");
    }

    private static final ArtifactProperty CONDUCTIVE = new ArtifactProperty("conductive", "Conductive",
            List.of(StatLine.of("shock_power", 0.1, 0.2)), List.of(), List.of());

    private static Workmanship with(Fitting... f) {
        return new Workmanship(0.5, 0.5, null, 0, List.of(f));
    }

    @Test
    void aFittingCarriesPartOfItsMaterialsProperty() {
        Map<String, Double> n = Map.of("damage", 6.0, "durability", 300.0);
        java.util.function.Function<String, ArtifactProperty> props = id -> id.equals("minecraft:copper_ingot") ? CONDUCTIVE : null;
        Fitting grip = new Fitting(FittingSlot.GRIP, "minecraft:copper_ingot", "", 1.0);
        Workmanship one = with(grip);
        assertEquals(one.apply(ArtifactKind.BLADE, n, Map.of()), one.apply(ArtifactKind.BLADE, n, Map.of(), null, 1, "", ""),
                "without materials nothing changes");
        double carried = one.apply(ArtifactKind.BLADE, n, Map.of(), props, 1, "", "").stats().getOrDefault("shock_power", 0.0);
        assertEquals(0.15 * Workmanship.FITTING_PROPERTY, carried, 1e-3, "a share of the property's mid roll");
        assertEquals(0.0, one.apply(ArtifactKind.BLADE, n, Map.of(), props, 1, "", "conductive").stats().getOrDefault("shock_power", 0.0),
                "a fitting of the piece's own property adds nothing");
        Workmanship two = with(grip, new Fitting(FittingSlot.GUARD, "minecraft:copper_ingot", "", 0.5));
        assertEquals(carried, two.apply(ArtifactKind.BLADE, n, Map.of(), props, 1, "", "").stats().getOrDefault("shock_power", 0.0), 1e-9,
                "two fittings of one material carry it once");
        Workmanship poor = with(new Fitting(FittingSlot.GRIP, "minecraft:copper_ingot", "", 0.5));
        assertTrue(poor.apply(ArtifactKind.BLADE, n, Map.of(), props, 1, "", "").stats().get("shock_power") < carried,
                "a poorer fitting carries less");
    }
}
