package com.jams.relicforge.core.season;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Which Relicforge items a wipe takes: by {@link ItemClass} ({@code kind=relic,artifact}) and by rank
 * ({@code rank>=fabled}, {@code rank=mythic}, {@code rank<rare}). An item with no rank never meets a rank bound.
 * Pure.
 */
public record ItemFilter(Set<ItemClass> kinds, int minTier, int maxTier) {
    public static final ItemFilter ANY = new ItemFilter(EnumSet.noneOf(ItemClass.class), Ranks.NONE, Ranks.NONE);

    public ItemFilter {
        kinds = kinds.isEmpty() ? EnumSet.noneOf(ItemClass.class) : EnumSet.copyOf(kinds);
    }

    public boolean ranked() {
        return minTier != Ranks.NONE || maxTier != Ranks.NONE;
    }

    /** Whether an item of this class and tier ({@link Ranks#NONE} for none) is taken. */
    public boolean matches(ItemClass cls, int tier) {
        if (!kinds.isEmpty() && !kinds.contains(cls)) return false;
        if (!ranked()) return true;
        if (tier == Ranks.NONE) return false;
        return (minTier == Ranks.NONE || tier >= minTier) && (maxTier == Ranks.NONE || tier <= maxTier);
    }

    /** Adds one condition ({@code kind=...} or {@code rank<op><name>}) to this filter. */
    public ItemFilter with(String cond) {
        Cond c = Cond.parse(cond);
        switch (c.field()) {
            case "kind", "kinds" -> {
                if (!c.op().equals("=")) throw new IllegalArgumentException("kind takes =, as in kind=relic,artifact");
                Set<ItemClass> ks = kinds.isEmpty() ? EnumSet.noneOf(ItemClass.class) : EnumSet.copyOf(kinds);
                for (String k : c.value().split(",")) {
                    ItemClass ic = ItemClass.byId(k.trim());
                    if (ic == null) throw new IllegalArgumentException("No item kind '" + k + "' (relic, emblem, artifact, shard, material)");
                    ks.add(ic);
                }
                return new ItemFilter(ks, minTier, maxTier);
            }
            case "rank" -> {
                int t = Ranks.tier(c.value());
                if (t == Ranks.NONE) throw new IllegalArgumentException("No rank '" + c.value() + "' (" + String.join(", ", Ranks.NAMES) + ")");
                int lo = minTier, hi = maxTier;
                switch (c.op()) {
                    case ">=" -> lo = t;
                    case ">" -> lo = t + 1;
                    case "<=" -> hi = t;
                    case "<" -> hi = t - 1;
                    default -> lo = hi = t;
                }
                return new ItemFilter(kinds, lo, hi);
            }
            default -> throw new IllegalArgumentException("Items are picked by kind= or rank, not '" + c.field() + "'");
        }
    }

    public String describe() {
        List<String> parts = new ArrayList<>();
        if (!kinds.isEmpty()) parts.add("kind=" + String.join(",", kinds.stream().map(ItemClass::id).toList()));
        if (minTier != Ranks.NONE && minTier == maxTier) parts.add("rank=" + Ranks.name(minTier));
        else {
            if (minTier != Ranks.NONE) parts.add("rank>=" + Ranks.name(minTier));
            if (maxTier != Ranks.NONE) parts.add("rank<=" + Ranks.name(maxTier));
        }
        return parts.isEmpty() ? "any" : String.join(" ", parts);
    }
}
