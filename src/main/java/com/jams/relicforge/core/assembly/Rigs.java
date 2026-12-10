package com.jams.relicforge.core.assembly;

import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;

/**
 * Assemblies step 6: Drive and Tool rigs. The head is a forged piece laid on whole, so it keeps its rank, affixes, soul
 * and Better Combat swing: the rig's parts (a drive, a reservoir, an Enchant Seat) are seated on that piece at the
 * Assembly Bench and kept on its stack. The head itself is the piece, standing in the tree as a {@link PartKind#HEAD}.
 */
public final class Rigs {
    private Rigs() {}

    /** The rig family a forged kind takes: melee weapons a Drive, the four tools a Tool frame; anything else none. */
    public static Family family(ArtifactKind kind) {
        if (kind == null) return null;
        return switch (kind) {
            case BLADE, DAGGER, GREATSWORD, KATANA, RAPIER, CLAWS, BATTLEAXE, HAMMER, SPEAR, SCYTHE, MACE, POLEARM -> Family.DRIVE;
            case PICKAXE, SHOVEL, HATCHET, HOE -> Family.TOOL;
            default -> null;
        };
    }

    /** The slots the bench offers on a rigged piece (the head is the piece; a Drive's grip is the piece's own fitting). */
    public static List<String> slots(Family family) {
        return switch (family) {
            case DRIVE -> List.of("drive", "reservoir");
            case TOOL -> List.of("seat", "reservoir");
            default -> List.of();
        };
    }

    /** A piece with no rig yet: its own head seated, nothing else. */
    public static Assembly bare(Family family, Rarity rank, String material, double quality) {
        return Assembly.frame(family, null, rank, material, quality)
                .with("head", Part.of(PartKind.HEAD, "forged", null, material, quality, 0));
    }

    /** Charge a reservoir holds (0 without one). */
    public static int capacity(Profile p) {
        return (int) Math.round(p.get("reservoir"));
    }

    /** Ticks between one charge coming back: a vial refills slowly, a Mana coil four times as fast. */
    public static int refillTicks(Profile p) {
        return p.is("mana") ? 10 : 40;
    }

    /** The level the seat's enchantment works at: the book's, plus Bolt (and Sift on Fortune). */
    public static int level(Profile p) {
        if (p.enchant.isEmpty()) return 0;
        int l = (int) Math.round(p.get("level") + p.get("level_bonus"));
        if (p.enchant.endsWith(":fortune")) l += (int) Math.round(p.get("fortune"));
        return Math.max(1, l);
    }

    /** Fortune that Sift adds when the seat holds something else. */
    public static int extraFortune(Profile p) {
        return p.enchant.endsWith(":fortune") ? 0 : (int) Math.round(p.get("fortune"));
    }

    /** Whether the seat works past its vanilla cap (so each block costs a charge). */
    public static boolean pastCap(Profile p) {
        return !p.enchant.isEmpty() && level(p) > p.get("cap");
    }

    /** The level it falls back to when the reservoir runs dry. */
    public static int dryLevel(Profile p) {
        return Math.min(level(p), Math.max(1, (int) p.get("cap")));
    }

    /** How far a Widen seat reaches each way from the struck block: 1 is 3x3, 2 is 5x5. */
    public static int area(Profile p) {
        return (int) Math.max(0, Math.min(2, p.get("area")));
    }

    /** Efficiency seats mine the square; other enchantments ignore Widen. */
    public static boolean mines(Profile p) {
        return area(p) > 0 && p.enchant.endsWith(":efficiency");
    }

    public static final int VEIN_MAX = 32;

    // --- drives ---------------------------------------------------------------------------------------------

    public static String drive(Profile p) {
        if (p.is("grind")) return "chain";
        if (p.get("charge") > 0) return "piston";
        if (p.get("combo") > 0) return "flywheel";
        if (p.get("arc") > 0) return "arc_coil";
        return "";
    }

    /** A chain drive bites every this many ticks while held against something. */
    public static int grindEvery(Profile p) {
        return Math.max(2, (int) Math.round(20 / Math.max(1, p.get("rate", 4))));
    }

    /** A chain's bite: a share of the piece's own swing. */
    public static double grindDamage(double attack) {
        return Math.max(1, attack * 0.3);
    }

    /** A piston's blow, once charged: the swing times its blow; less if let go early (nothing below half charge). */
    public static double blow(Profile p, double attack, int held) {
        int need = (int) Math.max(1, p.get("charge", 30));
        if (held < need / 2) return 0;
        double f = Math.min(1, held / (double) need);
        return attack * p.get("blow", 2) * f;
    }

    /** Hits in a row that keep a flywheel spinning: no more than this many ticks apart. */
    public static final int COMBO_GAP = 30;

    /** A flywheel's multiplier for the {@code n}th hit in a row (1-based): the combo's last hit lands at its blow. */
    public static double spin(Profile p, int n) {
        int combo = (int) Math.max(2, p.get("combo", 4));
        return n > 0 && n % combo == 0 ? p.get("blow", 2) : 1;
    }

    /** What an arc coil's jump does: half the hit. */
    public static double arc(double dealt) {
        return dealt * 0.5;
    }

    public static final double ARC_RANGE = 6;
}
