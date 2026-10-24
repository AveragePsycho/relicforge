package com.jams.relicforge.core.mind;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Mindlink relic's web of linked minds (cornerstone 38, core.rite.MindlinkRite), kept on its stack: who is in it and
 * what each link carries. Pure and immutable.
 *
 * @param links in the order they were made
 */
public record Web(List<Link> links) {
    public static final Web EMPTY = new Web(List.of());
    /** Ticks of being linked (and near) until a link reaches its full strength: half an hour of play together. */
    public static final int FULL_TICKS = 20 * 60 * 30;
    /** A fresh link carries this share of what a full one does. */
    public static final double FRESH_STRENGTH = 0.5;

    /**
     * One linked mind.
     *
     * @param id       the creature's UUID
     * @param name     what it was called when linked (shown on the panel)
     * @param kind     its entity type id
     * @param held     ticks it has been linked and near
     * @param sight    whether it shares sight (Fabled up)
     * @param pain     whether it shares blows
     * @param strength whether it shares buffs
     */
    public record Link(String id, String name, String kind, int held, boolean sight, boolean pain, boolean strength) {
        public Link {
            name = name == null ? "?" : name;
            kind = kind == null ? "" : kind;
            held = Math.max(0, held);
        }

        public static Link fresh(String id, String name, String kind) {
            return new Link(id, name, kind, 0, true, true, true);
        }

        /** How much of a full link's effect it carries, 0.5 fresh up to 1 after {@link #FULL_TICKS}. */
        public double strengthShare() {
            return FRESH_STRENGTH + (1 - FRESH_STRENGTH) * Math.min(1, held / (double) FULL_TICKS);
        }

        public boolean carries(String channel) {
            return switch (channel) {
                case "sight" -> sight;
                case "pain" -> pain;
                case "strength" -> strength;
                default -> false;
            };
        }

        Link with(String channel, boolean on) {
            return switch (channel) {
                case "sight" -> new Link(id, name, kind, held, on, pain, strength);
                case "pain" -> new Link(id, name, kind, held, sight, on, strength);
                case "strength" -> new Link(id, name, kind, held, sight, pain, on);
                default -> this;
            };
        }
    }

    public Web {
        links = links == null ? List.of() : List.copyOf(links);
    }

    public int size() {
        return links.size();
    }

    public int indexOf(String id) {
        for (int i = 0; i < links.size(); i++) if (links.get(i).id().equals(id)) return i;
        return -1;
    }

    public boolean has(String id) {
        return indexOf(id) >= 0;
    }

    /** With {@code link} added (if there's room under {@code max} and it isn't in already). */
    public Web linked(Link link, int max) {
        if (has(link.id()) || links.size() >= max) return this;
        List<Link> l = new ArrayList<>(links);
        l.add(link);
        return new Web(l);
    }

    public Web unlinked(String id) {
        int i = indexOf(id);
        return i < 0 ? this : without(i);
    }

    public Web without(int i) {
        if (i < 0 || i >= links.size()) return this;
        List<Link> l = new ArrayList<>(links);
        l.remove(i);
        return new Web(l);
    }

    /** Link {@code i} with {@code channel} turned on or off. */
    public Web tuned(int i, String channel, boolean on) {
        if (i < 0 || i >= links.size()) return this;
        List<Link> l = new ArrayList<>(links);
        l.set(i, l.get(i).with(channel, on));
        return new Web(l);
    }

    /** The links in {@code near} held {@code ticks} longer. */
    public Web held(java.util.Collection<String> near, int ticks) {
        if (ticks <= 0 || near.isEmpty()) return this;
        List<Link> l = new ArrayList<>();
        boolean any = false;
        for (Link k : links) {
            if (near.contains(k.id()) && k.held() < FULL_TICKS) {
                l.add(new Link(k.id(), k.name(), k.kind(), Math.min(FULL_TICKS, k.held() + ticks), k.sight(), k.pain(), k.strength()));
                any = true;
            } else {
                l.add(k);
            }
        }
        return any ? new Web(l) : this;
    }

    /** The web cut down to {@code max} links (the newest go first), after a rarity or modifier change. */
    public Web fitted(int max) {
        return links.size() <= max ? this : new Web(links.subList(0, Math.max(0, max)));
    }

    public String toJson() {
        List<Object> l = new ArrayList<>();
        for (Link k : links) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", k.id());
            m.put("name", k.name());
            m.put("kind", k.kind());
            m.put("held", (double) k.held());
            m.put("sight", k.sight());
            m.put("pain", k.pain());
            m.put("strength", k.strength());
            l.add(m);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("links", l);
        return Json.write(m);
    }

    public static Web fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Link> out = new ArrayList<>();
            if (m.get("links") instanceof List<?> l) {
                for (Object o : l) {
                    if (!(o instanceof Map<?, ?> k) || !(k.get("id") instanceof String id)) continue;
                    out.add(new Link(id, str(k.get("name")), str(k.get("kind")), k.get("held") instanceof Number n ? n.intValue() : 0,
                            !Boolean.FALSE.equals(k.get("sight")), !Boolean.FALSE.equals(k.get("pain")), !Boolean.FALSE.equals(k.get("strength"))));
                }
            }
            return new Web(out);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
