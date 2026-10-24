package com.jams.relicforge.core.ritual;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Ritualist relic's grimoire (cornerstone 32, core.rite.RitualistRite), kept on its stack: the pages it holds, the
 * ritual its casts perform, the rituals performed (pages of the higher rituals come with practice: see
 * {@link #PAGE_AT}) and, at Mythic, the land the great rite makes. Pure and immutable.
 */
public record Grimoire(List<String> pages, String chosen, int performed, String biome) {
    /** Rituals performed before a page of each tier comes to the grimoire by itself. */
    public static final Map<Rarity, Integer> PAGE_AT = Map.of(Rarity.RARE, 0, Rarity.FABLED, 3, Rarity.MYTHIC, 8);
    /** Lands the great rite can make. */
    public static final List<String> BIOMES = List.of("minecraft:cherry_grove", "minecraft:flower_forest", "minecraft:desert", "minecraft:snowy_plains",
            "minecraft:jungle", "minecraft:mushroom_fields", "minecraft:badlands", "minecraft:dark_forest");

    public static final Grimoire EMPTY = new Grimoire(List.of(), "", 0, BIOMES.get(0));

    public Grimoire {
        List<String> p = new ArrayList<>();
        if (pages != null) for (String s : pages) if (Ritual.byId(s) != null && !p.contains(s)) p.add(s);
        pages = List.copyOf(p);
        chosen = chosen == null ? "" : chosen;
        performed = Math.max(0, performed);
        biome = BIOMES.contains(biome) ? biome : BIOMES.get(0);
    }

    public boolean knows(Ritual r) {
        return pages.contains(r.id());
    }

    /**
     * The grimoire with every page it has earned by now for a relic of {@code rarity}: the rituals of each tier the relic
     * reaches, once it has performed enough; the chosen ritual falls back to the first page.
     */
    public Grimoire fitted(Rarity rarity) {
        List<String> p = new ArrayList<>(pages);
        p.removeIf(s -> rarity.ordinal() < Ritual.byId(s).tier().ordinal());
        for (Ritual r : Ritual.within(rarity)) {
            if (!p.contains(r.id()) && performed >= PAGE_AT.getOrDefault(r.tier(), 0)) p.add(r.id());
        }
        String c = p.contains(chosen) ? chosen : p.isEmpty() ? "" : p.get(0);
        Grimoire g = new Grimoire(p, c, performed, biome);
        return g.equals(this) ? this : g;
    }

    /** With a page given by another performer (if this relic's rarity reaches it). */
    public Grimoire taught(Ritual r, Rarity rarity) {
        if (knows(r) || rarity.ordinal() < r.tier().ordinal()) return this;
        List<String> p = new ArrayList<>(pages);
        p.add(r.id());
        return new Grimoire(p, chosen, performed, biome);
    }

    public Grimoire choosing(String ritual) {
        return pages.contains(ritual) ? new Grimoire(pages, ritual, performed, biome) : this;
    }

    public Grimoire landing(String biome) {
        return new Grimoire(pages, chosen, performed, biome);
    }

    public Grimoire done() {
        return new Grimoire(pages, chosen, performed + 1, biome);
    }

    public Ritual chosenRitual() {
        return Ritual.byId(chosen);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pages", new ArrayList<Object>(pages));
        m.put("chosen", chosen);
        m.put("performed", (double) performed);
        m.put("biome", biome);
        return Json.write(m);
    }

    public static Grimoire fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<String> p = new ArrayList<>();
            if (m.get("pages") instanceof List<?> l) for (Object o : l) p.add(String.valueOf(o));
            return new Grimoire(p, m.get("chosen") == null ? "" : String.valueOf(m.get("chosen")),
                    m.get("performed") instanceof Number n ? n.intValue() : 0, m.get("biome") == null ? "" : String.valueOf(m.get("biome")));
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
