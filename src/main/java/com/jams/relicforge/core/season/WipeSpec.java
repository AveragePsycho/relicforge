package com.jams.relicforge.core.season;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What one season wipe takes: which players ({@link PlayerFilter}), which sections ({@link WipeSection}) and, within
 * the item sections, which items ({@link ItemFilter}). Written as the words after the player names:
 * <pre>
 *   where level&gt;=40 and power&gt;=70     players
 *   only level,leaf,relics             sections (all of them when left out)
 *   keep advancements                  sections left alone
 *   items rank&gt;=fabled kind=relic      items
 *   claims                             also purge those items from their land claims (season.ClaimPurge)
 *   erase                              items taken out in the world vanish instead of fading into keepsakes
 * </pre>
 * {@link #encode} writes it back the same way, so a wipe queued for an offline player is kept as its words. Pure.
 */
public record WipeSpec(Set<WipeSection> sections, ItemFilter items, PlayerFilter where, boolean claims, boolean erase) {
    public static final WipeSpec ALL = new WipeSpec(WipeSection.all(), ItemFilter.ANY, PlayerFilter.ANY);

    public WipeSpec {
        sections = sections.isEmpty() ? EnumSet.noneOf(WipeSection.class) : EnumSet.copyOf(sections);
    }

    public WipeSpec(Set<WipeSection> sections, ItemFilter items, PlayerFilter where) {
        this(sections, items, where, false, false);
    }

    /** Whether the claim purge takes anything: it only looks for items, so it needs an item section. */
    public boolean purgesClaims() {
        return claims && (has(WipeSection.RELICS) || has(WipeSection.ARTIFACTS) || has(WipeSection.MATERIALS));
    }

    public boolean has(WipeSection s) {
        return sections.contains(s);
    }

    /** Whether an item of this class and tier goes. */
    public boolean takes(ItemClass cls, int tier) {
        return has(cls.section) && items.matches(cls, tier);
    }

    public static WipeSpec parse(String words) {
        Set<WipeSection> sections = null;
        Set<WipeSection> kept = EnumSet.noneOf(WipeSection.class);
        ItemFilter items = ItemFilter.ANY;
        PlayerFilter where = PlayerFilter.ANY;
        boolean claims = false, erase = false;
        String mode = null;
        for (String raw : words.trim().split("\\s+")) {
            if (raw.isEmpty()) continue;
            String w = raw.toLowerCase(Locale.ROOT);
            switch (w) {
                case "where", "only", "keep", "items" -> {
                    mode = w;
                    if (w.equals("only") && sections == null) sections = EnumSet.noneOf(WipeSection.class);
                    continue;
                }
                case "and" -> {
                    continue;
                }
                case "claims" -> {
                    claims = true;
                    mode = null;
                    continue;
                }
                case "erase" -> {
                    erase = true;
                    mode = null;
                    continue;
                }
                default -> { }
            }
            if (mode == null) throw new IllegalArgumentException("'" + raw + "': start with where, only, keep, items, claims or erase");
            switch (mode) {
                case "where" -> where = where.with(w);
                case "items" -> items = items.with(w);
                default -> {
                    Set<WipeSection> into = mode.equals("only") ? sections : kept;
                    for (String s : w.split(",")) {
                        if (s.isEmpty()) continue;
                        WipeSection ws = WipeSection.byId(s);
                        if (ws == null) throw new IllegalArgumentException("No section '" + s + "' (" + String.join(", ",
                                WipeSection.all().stream().map(WipeSection::id).toList()) + ")");
                        into.add(ws);
                    }
                }
            }
        }
        Set<WipeSection> out = sections == null ? WipeSection.all() : sections;
        out.removeAll(kept);
        return new WipeSpec(out, items, where, claims, erase);
    }

    /** The spec as words {@link #parse} reads back. */
    public String encode() {
        List<String> w = new ArrayList<>();
        if (!where.conds().isEmpty()) {
            w.add("where");
            for (Cond c : where.conds()) w.add(c.toString());
        }
        if (!sections.equals(WipeSection.all())) {
            w.add("only");
            w.add(sections.isEmpty() ? "" : String.join(",", sections.stream().map(WipeSection::id).toList()));
        }
        if (!items.equals(ItemFilter.ANY)) {
            w.add("items");
            if (!items.kinds().isEmpty()) w.add("kind=" + String.join(",", items.kinds().stream().map(ItemClass::id).toList()));
            if (items.minTier() != Ranks.NONE) w.add("rank>=" + Ranks.name(items.minTier()));
            if (items.maxTier() != Ranks.NONE) w.add("rank<=" + Ranks.name(items.maxTier()));
        }
        if (claims) w.add("claims");
        if (erase) w.add("erase");
        return String.join(" ", w).trim();
    }

    public String describe() {
        String s = sections.equals(WipeSection.all()) ? "everything" : String.join(", ", sections.stream().map(WipeSection::id).toList());
        return s + (items.equals(ItemFilter.ANY) ? "" : " (items: " + items.describe() + ")")
                + (claims ? ", and from their land claims" : "") + (erase ? " (erased, no keepsakes)" : "")
                + (where.conds().isEmpty() ? "" : ", players where " + where.describe());
    }
}
