package com.jams.relicforge.core;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.assembly.*;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Assemblies step 6: Drive and Tool rigs seated on a forged piece. */
class RigsTest {
    static Part seat(String enchantment, int level, String... runes) {
        Part p = new Part(PartKind.SEAT, "enchant", Mount.STANDARD, EnchantSeat.material(enchantment, level), 0.6, 3,
                java.util.List.of(), "", Seat.SNUG, false);
        for (String r : runes) p = p.cut(new Cut(r, 1));
        return p;
    }

    @Test
    void meleeKindsTakeADriveAndToolsAToolFrame() {
        assertEquals(Family.DRIVE, Rigs.family(ArtifactKind.GREATSWORD));
        assertEquals(Family.DRIVE, Rigs.family(ArtifactKind.HAMMER));
        assertEquals(Family.TOOL, Rigs.family(ArtifactKind.PICKAXE));
        assertNull(Rigs.family(ArtifactKind.HELMET));
        assertNull(Rigs.family(ArtifactKind.LOCKWORK));
        assertNull(Rigs.family(ArtifactKind.BOW));
    }

    @Test
    void aBarePieceHoldsItsOwnHeadSoASeatFitsAndTheHeadNeverComesOff() {
        Assembly a = Rigs.bare(Family.TOOL, Rarity.RARE, "minecraft:iron_ingot", 0.5);
        assertTrue(a.has("head"));
        assertEquals(Assembly.Fit.OK, a.fits("seat", seat("minecraft:efficiency", 5), 2));
        assertFalse(Rigs.slots(Family.TOOL).contains("head"));
        assertFalse(Rigs.slots(Family.DRIVE).contains("head"));
        assertFalse(Rigs.slots(Family.DRIVE).contains("grip"), "a Drive piece's grip is its own fitting");
        Assembly back = Assembly.decode(a.encode());
        assertEquals(a, back);
    }

    @Test
    void boltLiftsALevelPastTheCapWhichThenCostsCharge() {
        Assembly a = Rigs.bare(Family.TOOL, Rarity.RARE, "minecraft:iron_ingot", 0.5).with("seat", seat("minecraft:fortune", 3, "bolt"));
        Profile p = AssemblyCompiler.compile(a);
        assertEquals(4, Rigs.level(p));
        assertTrue(Rigs.pastCap(p));
        assertEquals(3, Rigs.dryLevel(p));
        Profile plain = AssemblyCompiler.compile(Rigs.bare(Family.TOOL, Rarity.RARE, "", 0.5).with("seat", seat("minecraft:fortune", 3)));
        assertEquals(3, Rigs.level(plain));
        assertFalse(Rigs.pastCap(plain));
    }

    @Test
    void widenOnEfficiencyMinesASquare() {
        Profile p = AssemblyCompiler.compile(Rigs.bare(Family.TOOL, Rarity.RARE, "", 0.5).with("seat", seat("minecraft:efficiency", 5, "widen")));
        assertEquals(1, Rigs.area(p));
        assertTrue(Rigs.mines(p));
        Profile silk = AssemblyCompiler.compile(Rigs.bare(Family.TOOL, Rarity.RARE, "", 0.5).with("seat", seat("minecraft:silk_touch", 1, "widen")));
        assertFalse(Rigs.mines(silk));
    }

    @Test
    void eachDriveReadsAsItself() {
        for (String d : new String[]{"chain", "piston", "flywheel", "arc_coil"}) {
            Assembly a = Rigs.bare(Family.DRIVE, Rarity.RARE, "", 0.5)
                    .with("drive", AssembliesCoreTest.part(PartKind.DRIVE, d, Mount.STANDARD));
            Profile p = AssemblyCompiler.compile(a);
            assertTrue(p.ready(), d + " " + p.missing);
            assertEquals(d, Rigs.drive(p));
        }
        assertFalse(AssemblyCompiler.compile(Rigs.bare(Family.DRIVE, Rarity.RARE, "", 0.5)).ready());
    }

    @Test
    void aPistonNeedsHalfItsChargeAndAFlywheelLandsEveryFourthHit() {
        Profile p = AssemblyCompiler.compile(Rigs.bare(Family.DRIVE, Rarity.RARE, "", 0.5)
                .with("drive", AssembliesCoreTest.part(PartKind.DRIVE, "piston", Mount.STANDARD)));
        int need = (int) p.get("charge");
        assertEquals(0, Rigs.blow(p, 10, need / 2 - 1));
        assertTrue(Rigs.blow(p, 10, need) > Rigs.blow(p, 10, need / 2));
        Profile f = AssemblyCompiler.compile(Rigs.bare(Family.DRIVE, Rarity.RARE, "", 0.5)
                .with("drive", AssembliesCoreTest.part(PartKind.DRIVE, "flywheel", Mount.STANDARD)));
        assertEquals(1, Rigs.spin(f, 3));
        assertTrue(Rigs.spin(f, 4) > 1);
        assertTrue(Rigs.spin(f, 8) > 1);
    }

    @Test
    void aMilledReservoirHoldsChargeAndACoilRefillsFaster() {
        Profile vial = AssemblyCompiler.compile(Rigs.bare(Family.TOOL, Rarity.RARE, "", 0.5)
                .with("reservoir", AssembliesCoreTest.part(PartKind.RESERVOIR, "vial", Mount.STANDARD)));
        Profile coil = AssemblyCompiler.compile(Rigs.bare(Family.TOOL, Rarity.RARE, "", 0.5)
                .with("reservoir", AssembliesCoreTest.part(PartKind.RESERVOIR, "coil", Mount.STANDARD)));
        assertTrue(Rigs.capacity(vial) > 0);
        assertTrue(Rigs.capacity(coil) > Rigs.capacity(vial));
        assertTrue(Rigs.refillTicks(coil) < Rigs.refillTicks(vial));
        assertEquals(0, Rigs.capacity(AssemblyCompiler.compile(Rigs.bare(Family.TOOL, Rarity.RARE, "", 0.5))));
    }
}
