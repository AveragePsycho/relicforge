package com.jams.relicforge.core.mimicry;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The rules of Mimicry (rf443), pure: how many sightings a copy takes, how strong a copy fires, and what fusing two
 * copies makes. {@link Library} keeps the copies; the Minecraft side ({@code rite.MimicryService}) watches for moves
 * and casts them.
 */
public final class MimicryRules {
    private MimicryRules() {}

    /** Mastery a copy can reach: each cast of it and each fresh sighting of the move adds one. */
    public static final int MASTERY_MAX = 12;
    /** Boss trophies kept on top of the library's count. */
    public static final int TROPHIES = 8;
    /** Fused copies a Mythic library can hold at once. */
    public static final int FUSED_MAX = 3;
    /** Mastery both parents need before they can be fused. */
    public static final int FUSE_MASTERY = 6;
    /** A creature the relic's {@code read} payload hit counts this many times per sighting. */
    public static final int READ_WEIGHT = 3;
    /** How long a {@code read} hit lasts, ticks. */
    public static final int READ_TICKS = 200;
    /** Payloads a copy carries at most (a fused copy too). */
    public static final int PAYLOADS_MAX = 3;
    /** What a relic payload can't pass on to a copy: borrowing and reading are the mimic's own business. */
    public static final Set<String> UNCOPYABLE_PAYLOADS = Set.of("usurp", "read");

    /** Whether a library of this spec can copy a move from this source. */
    public static boolean canCopy(MimicrySpec spec, String source) {
        return Technique.MOB.equals(source) || spec.bosses() && (Technique.BOSS.equals(source) || Technique.PLAYER.equals(source));
    }

    /** Sightings a move from {@code source} takes to copy: a boss's one more, a perfect copier's one fewer. */
    public static int sightingsNeeded(MimicrySpec spec, String source, boolean perfect) {
        int n = spec.sightings() + (Technique.BOSS.equals(source) ? 1 : 0) - (perfect ? 1 : 0);
        return Math.max(1, n);
    }

    /**
     * How strong a copy fires, as a share of the mimic relic's own power: three quarters unmastered, the rite's full
     * {@code power} at full mastery (always, with the {@code perfect_copy} modifier); trophies and fused copies hit
     * harder, and {@code counterfeit} copies a little harder again.
     */
    public static double power(MimicrySpec spec, Technique t, boolean perfect, boolean counterfeit) {
        double mastery = perfect ? 1.0 : 0.75 + 0.25 * t.mastery() / (double) MASTERY_MAX;
        double p = spec.power() * mastery;
        if (t.trophy()) p *= 1.15;
        if (t.fused()) p *= 1.2;
        if (counterfeit) p *= 1.1;
        return Math.round(p * 1000) / 1000.0;
    }

    /** The elements a copy is cast with: with {@code counterfeit}, the relic's own lead element joins it (first). */
    public static List<String> elements(Technique t, List<String> own, boolean counterfeit) {
        Set<String> out = new LinkedHashSet<>();
        if (counterfeit && !own.isEmpty()) out.add(own.get(0));
        out.addAll(t.elements());
        if (out.isEmpty()) out.addAll(own);
        return List.copyOf(new ArrayList<>(out).subList(0, Math.min(2, out.size())));
    }

    /** Whether {@code a} and {@code b} can be fused: two different plain copies, both mastered enough. */
    public static boolean fusable(Technique a, Technique b) {
        return a != null && b != null && !a.id().equals(b.id()) && !a.fused() && !b.fused()
                && a.mastery() >= FUSE_MASTERY && b.mastery() >= FUSE_MASTERY;
    }

    /**
     * {@code a} fused with {@code b} (Mythic): {@code a}'s way of reaching the world with what both carry, both
     * elements, unmastered. The parents stay in the library; the fused copy remembers them.
     */
    public static Technique fuse(Technique a, Technique b) {
        Set<String> payloads = new LinkedHashSet<>();
        int i = 0;
        // Alternate, so a fused copy carries some of each when both bring several.
        while (payloads.size() < PAYLOADS_MAX && (i < a.payloads().size() || i < b.payloads().size())) {
            if (i < a.payloads().size()) payloads.add(a.payloads().get(i));
            if (payloads.size() < PAYLOADS_MAX && i < b.payloads().size()) payloads.add(b.payloads().get(i));
            i++;
        }
        Set<String> elements = new LinkedHashSet<>();
        if (!a.elements().isEmpty()) elements.add(a.elements().get(0));
        if (!b.elements().isEmpty()) elements.add(b.elements().get(0));
        return new Technique("fused:" + a.id() + "+" + b.id(), "", false, Technique.FUSED, Technique.FUSED, a.delivery(), a.form(),
                List.copyOf(payloads), List.copyOf(elements), 0, List.of(a.withMastery(0), b.withMastery(0)));
    }
}
