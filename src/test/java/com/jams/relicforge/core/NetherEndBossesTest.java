package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.jams.relicforge.core.fight.BossSpoils;
import com.jams.relicforge.core.interstice.KnotPull;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Nether/End step 8: the Dragon's and the Wither's rules (spoils, the cage check, the Knot step). */
class NetherEndBossesTest {

    @Test
    void aCageGetsNoRolls() {
        assertFalse(BossSpoils.real(2, true, 400), "a Wither that never moved");
        assertTrue(BossSpoils.real(40, true, 20));
        assertFalse(BossSpoils.real(40, false, 20), "moved, never reached anyone, over in seconds");
        assertTrue(BossSpoils.real(40, false, BossSpoils.LONG_ENOUGH), "a careful Crew that kept out of its way");
    }

    @Test
    void repeatsHalveTheRolls() {
        assertEquals(1, BossSpoils.chance(0));
        assertEquals(0.5, BossSpoils.chance(1));
        assertEquals(0.125, BossSpoils.chance(3));
        assertTrue(BossSpoils.material(0, 0.99), "the first fight always pays its material");
        assertFalse(BossSpoils.material(2, 0.3));
        assertEquals(BossSpoils.FABLED_BASE, BossSpoils.fabled(0), 1e-9);
        assertEquals(BossSpoils.FABLED_BASE + BossSpoils.FABLED_TOP, BossSpoils.fabled(500), 1e-9);
    }

    @Test
    void theKnotIsASideDoor() {
        assertTrue(Step.KNOT.side());
        assertEquals(Step.KNOT, Step.byId("knot"));
        assertEquals(10, SpineRules.mentorRenown(Step.KNOT));
        assertTrue(SpineRules.mentorWords(Step.KNOT).contains("Dragon"));
    }

    @Test
    void aPullTearsOntoWhereThePlayersHaveBeen() {
        assertEquals(Room.OVERWORLD, KnotPull.pick(Set.of(), null, 1), "a fresh Crew draws the overworld");
        assertEquals(Room.PLENUM, KnotPull.pick(EnumSet.of(Room.PLENUM), Room.PLENUM, 1), "the only room there is, again");
        for (long seed = 0; seed < 40; seed++) {
            Room r = KnotPull.pick(EnumSet.of(Room.LOBBY, Room.ANNEX, Room.MALL), Room.LOBBY, seed);
            assertEquals(Room.ANNEX, r, "never the last while there's a choice, never a room it can't spill");
        }
        assertEquals(EnumSet.of(Room.ABYSS), KnotPull.rooms(Set.of("abyss", "mall", "nonsense")));
    }

    @Test
    void aTearOpensOnItsRoomsSide() {
        for (long seed : new long[] {3, 77, 123456}) {
            StrandWeb web = StrandWeb.of(seed);
            for (Room r : KnotPull.PULLED) {
                double[] w = KnotPull.way(web, r);
                assertEquals(1, Math.hypot(w[0], w[1]), 1e-9);
                assertArrayEquals(w, KnotPull.way(StrandWeb.of(seed), r), 1e-12, "the same every time");
            }
        }
        assertEquals(1, KnotPull.wave(1));
        assertEquals(4, KnotPull.wave(20));
    }

    @Test
    void everyHallHangsAnIncineratorUnderItsControlRoom() {
        long seed = 0x1234ABCDL;
        int with = 0, without = 0;
        for (int i = -20; i < 20; i++) {
            for (int j = -20; j < 20; j++) {
                ValveHalls.Hall h = ValveHalls.of(seed, new Mains.Edge(0, i, j));
                if (h == null) continue;
                if (!h.incinerator()) {
                    without++;
                    assertEquals(h.bottom(), h.base());
                    continue;
                }
                with++;
                assertTrue(h.base() >= ValveHalls.INC_MIN, "over the bedrock");
                assertEquals(2, Integer.bitCount(h.hotFlues(seed)), "two flues fed, two dead");
                Map<String, ValveHalls.Part> parts = new HashMap<>();
                Map<String, Integer> extras = new HashMap<>();
                for (int cx = (h.x() - 8) >> 4; cx <= (h.x() + 8) >> 4; cx++) {
                    for (int cz = (h.z() - 8) >> 4; cz <= (h.z() + 8) >> 4; cz++) {
                        ValveHalls.slice(seed, cx, cz, (x, y, z, p, f, e) -> {
                            parts.put(x + "," + y + "," + z, p);
                            extras.put(x + "," + y + "," + z, e);
                        });
                    }
                }
                int sockets = 0;
                for (Map.Entry<String, ValveHalls.Part> e : parts.entrySet()) if (e.getValue() == ValveHalls.Part.SOCKET) sockets++;
                assertEquals(4, sockets, "the Wither's T");
                for (int f = 0; f < ValveHalls.FLUES; f++) {
                    int[] w = h.flue(f), g = h.flueGauge(f);
                    assertEquals(ValveHalls.Part.VALVE, parts.get(w[0] + "," + w[1] + "," + w[2]));
                    assertEquals(ValveHalls.FLUE + f, extras.get(w[0] + "," + w[1] + "," + w[2]));
                    assertEquals(ValveHalls.Part.GAUGE, parts.get(g[0] + "," + g[1] + "," + g[2]));
                    assertEquals(f, h.flueAt(w[0], w[1], w[2]));
                    assertNull(h.wheelAt(w[0], w[1], w[2]), "not a puzzle wheel");
                    assertTrue(h.inIncinerator(w[0] + 0.5, w[1] + 0.5, w[2] + 0.5));
                }
                int[] m = h.incineratorMiddle();
                assertEquals(ValveHalls.Part.GRATE, parts.get(m[0] + "," + (m[1] - 1) + "," + m[2]));
                assertEquals(ValveHalls.Part.FIREBED, parts.get(m[0] + "," + (m[1] - 2) + "," + m[2]));
                assertFalse(h.inIncinerator(m[0] + 0.5, h.bottom() + 1.5, m[2] + 0.5), "the control room isn't");
            }
        }
        assertTrue(with > 0 && without == 0, "every hall has one: " + with + " with, " + without + " without");
    }

    @Test
    void aNetherStarIsAFabledRelicsWorthOfEssence() {
        assertEquals(com.jams.relicforge.core.rune.works.GrandRules.essence(com.jams.relicforge.core.relic.Rarity.FABLED),
                com.jams.relicforge.core.rune.works.GrandRules.STAR_ESSENCE);
        assertEquals(0.5, com.jams.relicforge.core.rune.works.GrandRules.REACTOR_STAR);
    }
}
