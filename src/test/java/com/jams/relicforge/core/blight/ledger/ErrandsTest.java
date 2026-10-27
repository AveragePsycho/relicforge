package com.jams.relicforge.core.blight.ledger;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrandsTest {
    @Test
    void theDaysErrandsAreFixedPerDayAndNamed() {
        List<Board.Offer> a = Errands.daily(12, 99), b = Errands.daily(12, 99), c = Errands.daily(13, 99);
        assertEquals(a, b);
        assertTrue(!a.equals(c), "a new day posts new errands");
        Set<String> keys = new HashSet<>();
        Set<QuestKind> kinds = EnumSet.noneOf(QuestKind.class);
        for (long day = 0; day < 40; day++) {
            for (Board.Offer o : Errands.daily(day, 7)) {
                assertTrue(o.kind().errand);
                assertTrue(o.anywhere());
                assertTrue(keys.add(o.key()), "errand keys are unique across days: " + o.key());
                assertFalse(Errands.name(o).isEmpty(), "named: " + o);
                assertTrue(o.goal() >= 1);
                kinds.add(o.kind());
            }
        }
        // Everything placeless gets posted; Disarm, Delve and Plating come from the world.
        for (QuestKind k : QuestKind.values())
            if (k.errand && k != QuestKind.DISARM && k != QuestKind.DELVE && k != QuestKind.PLATING) assertTrue(kinds.contains(k), "posted: " + k);
    }

    @Test
    void asksMatchWhatTheyName() {
        Errands.Spec fire = Errands.Spec.of("rarity", "rare", "element", "fire");
        assertTrue(Errands.relic(fire, Rarity.RARE, List.of("fire", "ice"), List.of("active")));
        assertTrue(Errands.relic(fire, Rarity.FABLED, List.of("fire"), List.of()));
        assertFalse(Errands.relic(fire, Rarity.UNCOMMON, List.of("fire"), List.of()));
        assertFalse(Errands.relic(fire, Rarity.RARE, List.of("ice"), List.of()));
        Errands.Spec reactive = Errands.Spec.parse(Errands.Spec.of("rarity", "uncommon", "role", "reactive").toString());
        assertTrue(Errands.relic(reactive, Rarity.UNCOMMON, List.of(), List.of("reactive")));
        assertFalse(Errands.relic(reactive, Rarity.UNCOMMON, List.of(), List.of("active")));

        Errands.Spec weapon = Errands.Spec.of("category", "weapon", "quality", "fine");
        assertTrue(Errands.artifact(weapon, "weapon", "BLADE", Quality.MASTERWORK, "iron"));
        assertFalse(Errands.artifact(weapon, "weapon", "BLADE", Quality.PLAIN, "iron"));
        assertFalse(Errands.artifact(weapon, "armor", "HELMET", Quality.PERFECT, "iron"));
        assertTrue(Errands.artifact(Errands.Spec.of("material", "netherite"), "tool", "PICKAXE", Quality.FLAWED, "netherite"));

        assertTrue(Errands.brew(Errands.Spec.of("rarity", "rare", "aspect", "elixir"), Rarity.RARE, Set.of("elixir")));
        assertFalse(Errands.brew(Errands.Spec.of("rarity", "rare", "aspect", "elixir"), Rarity.RARE, Set.of("blessing")));

        Board.Offer o = Errands.daily(3, 3).get(0);
        assertEquals("A rare or better fire relic", Errands.name(new Board.Offer(o.key(), QuestKind.COMMISSION, o.type(), o.target(), "", 0, 0, 0, 35,
                1, 1, 1, fire.toString())));
    }

    @Test
    void worldErrandsHavePlacesAndTheHarderOnesWaitForRank() {
        Board.Offer trap = Errands.trap("minecraft:overworld", 10, 40, -20, 25);
        assertEquals(trap.target(), Errands.trapId("minecraft:overworld", 10, 40, -20));
        assertTrue(Errands.trap("minecraft:overworld", 10, 41, -20, 25).target() != trap.target());
        Board.Offer city = Errands.delve("minecraft:ancient_city", "minecraft:overworld", 400, -40, 0);
        assertEquals("An ancient city", Errands.name(city));
        assertTrue(city.strain() > Renown.maxStrain(1) - 1 || city.strain() > Renown.maxStrain(0), "an ancient city needs some standing");
        assertTrue(Errands.depth("library") > Renown.maxStrain(1));
        assertEquals(0, trap.distance("minecraft:the_nether", 0, 0) == Double.MAX_VALUE ? 0 : 1);
        assertEquals(Board.Offer.ANYWHERE, Errands.daily(1, 1).get(0).distance("minecraft:the_nether", 5, 5));
    }
}
