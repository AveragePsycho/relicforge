package com.jams.relicforge.core.role;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a set of equipped relics (a Spatial Core's ten slots) adds up to beyond casting: which boons
 * are on and how strong, what they reserve, which element riders apply, and which slots react to
 * what. Built the same way on server and client from the same slots, so both agree.
 *
 * <p>Reactive and passive slots can be muted from the radial menu (phase 3): a muted slot is left
 * out entirely.
 *
 * <p>The same boon twice doesn't stack: the strongest copy works and reserves, the others idle and
 * cost nothing (the radial menu and tooltip say so). Riders come from every passive relic's
 * elements, once each. Reserves combine multiplicatively per pool, never past {@link #MAX_TOTAL_RESERVE}.
 */
public record RoleLoadout(Map<String, Boon> boons, Map<ResourceKind, Double> reserves, Set<String> riders,
                          List<Reactive> reactives) {

    /** Most of a pool all relics together may hold back. */
    public static final double MAX_TOTAL_RESERVE = 0.75;

    /** A working boon: the slot it comes from and its profile. */
    public record Boon(int slot, RoleProfile profile, List<String> elements) {
        public double magnitude() {
            return profile.magnitude();
        }
    }

    /** A slot that fires by itself, and on what. */
    public record Reactive(int slot, String trigger, RoleProfile profile) {}

    public static final RoleLoadout EMPTY = new RoleLoadout(Map.of(), Map.of(), Set.of(), List.of());

    /** {@code slots[i]} is the relic in slot i, or null. */
    public static RoleLoadout of(RelicGenome[] slots, AxisPool pool) {
        return of(slots, pool, 0);
    }

    /**
     * As above, leaving out the slots set in {@code mutedMask} (bit i for seat i: a slot before emblems, see core.emblem.Seats): a muted reactive
     * doesn't fire, and a passive switched off gives no boon, rider or reserve.
     */
    public static RoleLoadout of(RelicGenome[] slots, AxisPool pool, long mutedMask) {
        return of(slots, pool, mutedMask, com.jams.relicforge.core.compose.RuleBook.EMPTY);
    }

    /** As above, with a rule book's modifiers (the wearer's stats, artifacts) applied to each relic's profile. */
    public static RoleLoadout of(RelicGenome[] slots, AxisPool pool, long mutedMask, com.jams.relicforge.core.compose.RuleBook book) {
        Map<String, Boon> boons = new LinkedHashMap<>();
        Set<String> riders = new LinkedHashSet<>();
        List<Reactive> reactives = new ArrayList<>();
        for (int i = 0; i < slots.length; i++) {
            RelicGenome g = slots[i];
            if (g == null || (mutedMask & (1L << i)) != 0) continue;
            if (g.isPassive() && !g.boon().isEmpty()) {
                RoleProfile rp = RoleProfile.of(g, pool, book);
                Boon b = new Boon(i, rp, g.elements());
                Boon held = boons.get(g.boon());
                if (held == null || stronger(b, held)) boons.put(g.boon(), b);
                // a datapack element rides as its like (rf206), unless it has a rider of its own (rf255)
                for (String e : g.elements()) riders.add(ElementBook.ridesAs(e));
            }
            if (g.isReactive() && !g.trigger().isEmpty() && g.hasDelivery()) {
                reactives.add(new Reactive(i, g.trigger(), RoleProfile.of(g, pool, book)));
            }
        }
        Map<ResourceKind, Double> reserves = new EnumMap<>(ResourceKind.class);
        for (ResourceKind k : ResourceKind.values()) {
            double kept = 1;
            for (Boon b : boons.values()) {
                if (b.profile().usage() == Boons.Usage.ALWAYS && b.profile().boonResource() == k) kept *= 1 - b.profile().reserveShare();
            }
            reserves.put(k, Math.min(MAX_TOTAL_RESERVE, 1 - kept));
        }
        return new RoleLoadout(Collections.unmodifiableMap(boons), Collections.unmodifiableMap(reserves),
                Collections.unmodifiableSet(riders), List.copyOf(reactives));
    }

    /** Stronger, or as strong and cheaper, or earlier in the core. */
    private static boolean stronger(Boon a, Boon b) {
        if (a.magnitude() != b.magnitude()) return a.magnitude() > b.magnitude();
        double pa = price(a.profile()), pb = price(b.profile());
        return pa < pb;
    }

    private static double price(RoleProfile p) {
        return p.reserveShare() + p.useCost() + p.costPerSecond();
    }

    public boolean has(String boon) {
        return boons.containsKey(boon);
    }

    /** The boon's magnitude, or 0 if it isn't on. */
    public double magnitude(String boon) {
        Boon b = boons.get(boon);
        return b == null ? 0 : b.magnitude();
    }

    public Boon boon(String boon) {
        return boons.get(boon);
    }

    /** Share of the pool held back. */
    public double reserve(ResourceKind kind) {
        return reserves.getOrDefault(kind, 0.0);
    }

    public boolean rider(String element) {
        return riders.contains(element);
    }

    /** Whether the boon in slot i is the copy that works (false for idle duplicates and non-passives). */
    public boolean working(int slot) {
        for (Boon b : boons.values()) if (b.slot() == slot) return true;
        return false;
    }

    public boolean isEmpty() {
        return boons.isEmpty() && reactives.isEmpty();
    }
}
