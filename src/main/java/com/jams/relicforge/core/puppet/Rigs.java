package com.jams.relicforge.core.puppet;

import java.util.ArrayList;
import java.util.List;

/**
 * What a puppet is loaded with. Every rig changes how hard it hits and how much it takes, and gives its strings
 * something to do (puppet.PuppetService carries them out):
 * <ul>
 *   <li><b>blades</b> (Rare): knives on every limb, it hits harder;</li>
 *   <li><b>launcher</b> (Rare): a bolt thrower in its chest, it shoots what it's sent at and hits softly up close;</li>
 *   <li><b>poison_tank</b> (Fabled): its blows burst a cloud of poison round what they hit, now and then;</li>
 *   <li><b>shield</b> (Fabled): a heavy shell, it has more health and, guarding you, takes a share of your hurts;</li>
 *   <li><b>grapnel</b> (Mythic): sent at something, it hooks it and drags it to itself first.</li>
 * </ul>
 */
public final class Rigs {
    private Rigs() {}

    public static final String BLADES = "blades", LAUNCHER = "launcher", POISON_TANK = "poison_tank", SHIELD = "shield",
            GRAPNEL = "grapnel";
    public static final List<String> ALL = List.of(BLADES, LAUNCHER, POISON_TANK, SHIELD, GRAPNEL);

    /** The hidden blade's second strike, as a share of the puppet's attack. */
    public static final double HIDDEN_BLADE = 0.5;
    /** The share of its owner's hurt a guarding shield puppet takes instead. */
    public static final double SHIELD_SHARE = 0.4;
    /** A shield puppet only takes hurts for an owner this close, blocks. */
    public static final double SHIELD_REACH = 4;
    /** Ticks between a launcher's shots, and how far it shoots. */
    public static final int LAUNCH_TICKS = 30;
    public static final double LAUNCH_RANGE = 18;
    /** Ticks between a poison tank's bursts. */
    public static final int POISON_TICKS = 100;

    /** Lowest rarity ordinal that fits each rig (Rare 2, Fabled 3, Mythic 4). */
    public static int minRank(String rig) {
        return switch (rig) {
            case POISON_TANK, SHIELD -> 3;
            case GRAPNEL -> 4;
            default -> 2;
        };
    }

    public static boolean allowed(String rig, int rank) {
        return ALL.contains(rig) && rank >= minRank(rig);
    }

    public static List<String> allowedFor(int rank) {
        List<String> out = new ArrayList<>();
        for (String r : ALL) if (allowed(r, rank)) out.add(r);
        return out;
    }

    /** Plain names, for the rite's explanation. */
    public static List<String> namesFor(int rank) {
        List<String> out = new ArrayList<>();
        for (String r : allowedFor(rank)) out.add(name(r));
        return out;
    }

    public static String name(String rig) {
        return switch (rig) {
            case BLADES -> "blades";
            case LAUNCHER -> "a launcher";
            case POISON_TANK -> "a poison tank";
            case SHIELD -> "a shield";
            case GRAPNEL -> "a grapnel";
            default -> rig;
        };
    }

    public static double attack(String rig) {
        return switch (rig) {
            case BLADES -> 1.3;
            case LAUNCHER -> 0.6;
            case SHIELD -> 0.8;
            default -> 1.0;
        };
    }

    public static double health(String rig) {
        return rig.equals(SHIELD) ? 1.5 : 1.0;
    }

    /** A rig the relic can fit, falling back to blades. */
    public static String orDefault(String rig, int rank) {
        return allowed(rig, rank) ? rig : BLADES;
    }
}
