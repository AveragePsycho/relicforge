package com.jams.relicforge.core.rune.works;

/**
 * The numbers of the grand works (rf401, design automation/grand-runeworks-design.md). A grand work is a module like
 * any other, carved at Fabled awl rank or better, with three costs, all Mana: a charge that wakes it the first time,
 * an upkeep while it runs, and a cost per use. Mana is what limits them (Jams): nothing here caps what they give back.
 */
public final class GrandRules {
    private GrandRules() {}

    /** The Mana a grand keystone holds: room for its wake and some running. */
    public static double cap(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> 4000;
            default -> 0;
        };
    }

    /** The Mana that wakes a grand work the first time (spent once; the keystone stays awake while it's carved). */
    public static double wake(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> 2000;
            default -> 0;
        };
    }

    /** The weakest frame tier a grand work runs at (0 Crude, 1 Tempered, 2 Resonant). */
    public static int minTier(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> 1;
            default -> 0;
        };
    }

    /** The least rarity (0 Common to 4 Mythic) of the relic set in a grand keystone as its core; -1 when it needs none. */
    public static int coreRarity(ModuleKind kind) {
        return switch (kind) {
            case GATEHOUSE -> 2;
            default -> -1;
        };
    }

    /**
     * Whether a player who has formed {@code built} of the {@code ordinary} kinds of ordinary module has the Smith's
     * Guide's Grand Works pages (Jams: only after building at least half of them).
     */
    public static boolean guideOpens(int built, int ordinary) {
        return ordinary > 0 && built * 2 >= ordinary;
    }

    // --- Gatehouse ---------------------------------------------------------------------------------------

    /** Mana a Gatehouse spends opening onto its twin. */
    public static final double GATE_OPEN = 400;
    /** Mana a second an open Gatehouse costs: this, plus {@link #GATE_PER_THOUSAND} a thousand blocks apart. */
    public static final double GATE_HOLD = 2, GATE_PER_THOUSAND = 1;
    /** How much more holding a gate costs when its twin is in another dimension. */
    public static final double GATE_ACROSS = 3;
    /** Mana each living thing costs to cross, and each stack of items or bucket of fluid sent through. */
    public static final double GATE_CROSSING = 10, GATE_PER_STACK = 1, GATE_PER_BUCKET = 1;
    /** Pairings a Gatehouse may keep (switched on its page or by a signal), by tier: Crude, Tempered, Resonant. */
    public static final int[] GATE_LINKS = {1, 1, 3};
    /** Items and fluid (mB) a Gatehouse passes through each cycle, each way. */
    public static final int GATE_ITEMS = 64, GATE_FLUID = 1000;
    /** Ticks a creature that just came out of a gate is let be before another can take it. */
    public static final int GATE_REST_TICKS = 10;

    /**
     * Mana a second a Gatehouse costs held open with its twin {@code blocks} away (counted at the overworld's scale, so
     * the Nether's are worth eight), {@code across} dimensions.
     */
    public static double gateHold(double blocks, boolean across) {
        return (GATE_HOLD + GATE_PER_THOUSAND * Math.max(0, blocks) / 1000.0) * (across ? GATE_ACROSS : 1);
    }

    /**
     * How far apart two points are at the overworld's scale: horizontal distances times each dimension's scale (the
     * Nether's is 8), heights as they are.
     */
    public static double apart(double ax, double ay, double az, double aScale, double bx, double by, double bz, double bScale) {
        double dx = ax * aScale - bx * bScale, dz = az * aScale - bz * bScale, dy = ay - by;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
