package com.jams.relicforge.core.role;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Set;

/**
 * The rules of the role axis: how a relic is used.
 * <ul>
 *   <li><b>active</b>: cast, as relics always were;</li>
 *   <li><b>reactive</b>: fires by itself when its {@linkplain Triggers trigger} happens, through its
 *       usual delivery, payloads and elements, then waits out a cooldown;</li>
 *   <li><b>passive</b>: always on while equipped, with a {@linkplain Boons boon} in place of a
 *       delivery.</li>
 * </ul>
 * Rare and up may carry two roles: active and reactive (a bolt you cast that also fires when you're
 * struck), or passive and reactive (a glide that bursts when you land). Never active and passive.
 */
public final class Roles {
    private Roles() {}

    public static final String ACTIVE = "active", REACTIVE = "reactive", PASSIVE = "passive";
    public static final List<String> ALL = List.of(ACTIVE, REACTIVE, PASSIVE);
    /** What a relic that predates the role axis (or names none) is. */
    public static final List<String> DEFAULT = List.of(ACTIVE);

    /** Chance of a second role, by rarity ordinal (Common, Uncommon, Rare, Fabled, Mythic). */
    private static final double[] SECOND_ROLE = {0, 0, 0.2, 0.4, 0.6};

    public static double secondRoleChance(Rarity r) {
        return SECOND_ROLE[r.ordinal()];
    }

    /** The tag each role adds to the relic, so other entries can gate on it. */
    public static String tag(String role) {
        return "role:" + role;
    }

    /** Whether these roles may share a relic. */
    public static boolean compatible(String a, String b) {
        if (a.equals(b)) return false;
        return !(Set.of(a, b).equals(Set.of(ACTIVE, PASSIVE)));
    }

    /** Whether a relic with these roles has a delivery (anything cast or fired; a pure passive doesn't). */
    public static boolean needsDelivery(List<String> roles) {
        return roles.contains(ACTIVE) || roles.contains(REACTIVE);
    }

    /**
     * A reactive relic fires once, by itself: it can't be held (beams), switched on (auras, orbits,
     * domains) or handed to you as an item (conjured).
     */
    public static final Set<String> REACTIVE_EXCLUDES = Set.of("channel", "toggle", "conjured");

    /**
     * rf259: what a modifier provides to say it changes a boon, so a pure passive rolls it (written as data, not a fixed
     * list): {@link #BOON_MODIFIER} changes any boon, {@link #RADIAL_BOON_MODIFIER} one that reaches (its magnitude is a
     * radius), {@link #TIMED_BOON_MODIFIER} one paid as it's used. A modifier whose tweaks change a stat in
     * {@link #BOON_STATS} changes the boons that read it without a tag. A tag does what the built-in does (RoleProfile):
     * boon_modifier costs 30% less, :radial reaches 50% further, :timed costs a quarter less while in use. Tagged
     * modifiers carry an "explain...modifier.passive.&lt;id&gt;" line.
     */
    public static final String BOON_MODIFIER = "boon_modifier", RADIAL_BOON_MODIFIER = "boon_modifier:radial",
            TIMED_BOON_MODIFIER = "boon_modifier:timed";
    public static final Set<String> BOON_MODIFIER_TAGS = Set.of(BOON_MODIFIER, RADIAL_BOON_MODIFIER, TIMED_BOON_MODIFIER);
    /** The profile stats a boon reads (core.role.RoleProfile). */
    public static final Set<String> BOON_STATS = Set.of("boon_magnitude", "reserve");

    /** Tag on a relic that is passive and nothing else (no delivery, no payloads, and no motifs but its boon's own). */
    public static final String PASSIVE_ONLY = "passive_only";

    /**
     * What a motif provides to say it belongs to a boon (the minimap's map motifs, core.nav.MapMotif): it needs a tag
     * that boon provides, and it is the only kind of motif a pure passive rolls, in {@link #boonMotifSlots} slots.
     */
    public static final String BOON_MOTIF = "boon_motif";

    /** A pure passive has no payloads, so its boon's motifs take those slots and one more: 2/2/3/5/6 by rank. */
    public static int boonMotifSlots(com.jams.relicforge.core.relic.Rarity rarity) {
        return rarity.payloadSlots + rarity.motifSlots + 1;
    }

    /** The roles in their canonical order (primary first is kept; this only sorts the rest). */
    public static List<String> normalise(List<String> roles) {
        if (roles == null || roles.isEmpty()) return DEFAULT;
        return List.copyOf(roles);
    }
}
