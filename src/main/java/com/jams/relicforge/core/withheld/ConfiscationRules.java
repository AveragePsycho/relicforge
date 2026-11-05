package com.jams.relicforge.core.withheld;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * The Confiscation suite's rules (Withheld Index S2, behind the Renovation): denial, not copying. A take tags one thing a
 * creature has and holds it on the bearer's Lost Property shelf: its best potion effect, else a trait its kind is known
 * for (a blaze's fire, a spider's climb, a phantom's flight, a creeper's fuse, an enderman's blink), else the use of what
 * it holds. Off the shelf a thing is reissued (worn a while by the bearer or an ally) or returned to an owner as a
 * hurtful version of itself. Unclaimed property goes to auction (is lost) after three in-game days. Pure.
 */
public final class ConfiscationRules {
    private ConfiscationRules() {}

    /** What kind of thing a take holds. */
    public enum Kind {
        /** A potion effect (its id and amplifier). */
        EFFECT,
        /** A fireproof hide. */
        FIRE,
        /** Climbing walls. */
        CLIMB,
        /** Flight (reissued as a slow fall and a high jump). */
        FLIGHT,
        /** A creeper's fuse (reissued as an exploding punch). */
        FUSE,
        /** An enderman's blink (reissued as one blink forward). */
        BLINK,
        /** The use of what it holds (reissued as strength). */
        HELD;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        @Nullable
        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return k;
            return null;
        }
    }

    /** The traits creature kinds are known for (by entity type id). */
    static final Map<String, Kind> TRAITS = Map.ofEntries(
            Map.entry("minecraft:blaze", Kind.FIRE), Map.entry("minecraft:magma_cube", Kind.FIRE), Map.entry("minecraft:strider", Kind.FIRE),
            Map.entry("minecraft:ghast", Kind.FLIGHT), Map.entry("minecraft:phantom", Kind.FLIGHT), Map.entry("minecraft:bee", Kind.FLIGHT),
            Map.entry("minecraft:vex", Kind.FLIGHT), Map.entry("minecraft:bat", Kind.FLIGHT), Map.entry("minecraft:parrot", Kind.FLIGHT),
            Map.entry("minecraft:spider", Kind.CLIMB), Map.entry("minecraft:cave_spider", Kind.CLIMB),
            Map.entry("minecraft:creeper", Kind.FUSE),
            Map.entry("minecraft:enderman", Kind.BLINK), Map.entry("minecraft:endermite", Kind.BLINK), Map.entry("minecraft:shulker", Kind.BLINK));

    /** The trait a creature kind is known for, or null. */
    @Nullable
    public static Kind trait(String entityType) {
        return TRAITS.get(entityType);
    }

    /**
     * What a take holds from a creature: its best potion effect if it has a good one, else its kind's trait, else the
     * use of what it holds (if it holds anything), else nothing.
     */
    @Nullable
    public static Kind pick(boolean goodEffect, String entityType, boolean holding) {
        if (goodEffect) return Kind.EFFECT;
        Kind t = trait(entityType);
        if (t != null) return t;
        return holding ? Kind.HELD : null;
    }

    /** Shelf slots by tier (Rare, Fabled, Mythic), one more standing alone. */
    public static int slots(int tierFromRare, boolean alone) {
        int[] by = {2, 5, 5};
        return by[Math.max(0, Math.min(2, tierFromRare))] + (alone ? 1 : 0);
    }

    /** Ticks a take keeps its thing from the creature (30 s at Rare, up to 60 at Mythic). */
    public static int heldTicks(int tierFromRare) {
        return 20 * (30 + 15 * Math.max(0, Math.min(2, tierFromRare)));
    }

    /** Ticks a reissue lasts on whoever wears it. */
    public static final int REISSUE_TICKS = 30 * 20;
    /** Ticks before unclaimed property goes to auction: three in-game days. */
    public static final long AUCTION = 3 * 24000L;
    /** A claim ticket's reach: the thing comes to you when the ticketed creature gets this far off (or dies). */
    public static final double TICKET_REACH = 20;
    /** Ticks a claim ticket sticks. */
    public static final int TICKET_TICKS = 30 * 20;
    /** Ticks an impounded item stays in its cage before it's handed back. */
    public static final int IMPOUND_TICKS = 10 * 20;
    /** Amnesty's reach (Mythic): everyone near takes a reissue of something off the shelf. */
    public static final double AMNESTY_REACH = 12;

    /** The harmful version of a good effect, for a Return to Owner (by effect id); null for none (it's plain damage). */
    @Nullable
    public static String harmful(String effect) {
        return HARMFUL.get(effect);
    }

    static final Map<String, String> HARMFUL = Map.ofEntries(
            Map.entry("minecraft:speed", "minecraft:slowness"), Map.entry("minecraft:haste", "minecraft:mining_fatigue"),
            Map.entry("minecraft:strength", "minecraft:weakness"), Map.entry("minecraft:regeneration", "minecraft:poison"),
            Map.entry("minecraft:jump_boost", "minecraft:slowness"), Map.entry("minecraft:night_vision", "minecraft:blindness"),
            Map.entry("minecraft:health_boost", "minecraft:wither"), Map.entry("minecraft:absorption", "minecraft:wither"),
            Map.entry("minecraft:luck", "minecraft:unluck"), Map.entry("minecraft:invisibility", "minecraft:glowing"),
            Map.entry("minecraft:resistance", "relicforge:vulnerable"), Map.entry("minecraft:saturation", "minecraft:hunger"));

    /** One thing on the shelf: what it is, its effect and amplifier (an EFFECT's), where it came from and when it auctions. */
    public record Lot(Kind kind, String effect, int amplifier, String from, long auction) {
        public Lot {
            effect = effect == null ? "" : effect;
            from = from == null ? "" : from;
        }
    }

    /** The shelf after {@code lot} is put on it: the oldest falls off a full shelf. */
    public static List<Lot> shelve(List<Lot> shelf, Lot lot, int slots) {
        java.util.ArrayList<Lot> out = new java.util.ArrayList<>(shelf);
        out.add(lot);
        while (out.size() > Math.max(1, slots)) out.remove(0);
        return List.copyOf(out);
    }

    /** The shelf without what has gone to auction by {@code now}. */
    public static List<Lot> unclaimed(List<Lot> shelf, long now) {
        return shelf.stream().filter(l -> l.auction() > now).toList();
    }
}
