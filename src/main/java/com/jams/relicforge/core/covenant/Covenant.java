package com.jams.relicforge.core.covenant;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.summon.Remains;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The spirits a covenant relic holds (rf443), kept on the relic stack as JSON so they travel with it. Immutable: every
 * change returns a new one. Where necromancy's ossuary is a store of remains to raise from again and again, a covenant
 * is a roster of individuals: each is tamed once, can fall once, and two can become one.
 *
 * @param spirits the living spirits, in the order they joined
 * @param lead    the spirit a cast calls first (its id; -1 for the first in line)
 * @param fallen  the names of the dead, newest last (at most {@link #REMEMBERED}): "epithet|kind key"
 * @param nextId  the id the next spirit gets
 */
public record Covenant(List<Spirit> spirits, int lead, List<String> fallen, int nextId) {
    public static final Covenant EMPTY = new Covenant(List.of(), -1, List.of(), 1);
    /** How many of the fallen the covenant remembers by name. */
    public static final int REMEMBERED = 6;
    /** A spirit at rest in the relic mends this share of its health each second. */
    public static final double MEND_PER_SECOND = 0.004;

    /** Names a spirit can take when it joins (rolled from its seed). */
    public static final List<String> EPITHETS = List.of("Ash", "Briar", "Cinder", "Dusk", "Ember", "Fable", "Gale", "Hollow", "Ivy",
            "Jinx", "Kestrel", "Lumen", "Moth", "Nettle", "Onyx", "Pike", "Quill", "Rook", "Sable", "Thistle", "Umber", "Vesper",
            "Wisp", "Yarrow", "Zephyr", "Bramble", "Cobalt", "Flint", "Hazel", "Marrow", "Sorrel", "Tallow");

    public Covenant {
        spirits = List.copyOf(spirits);
        fallen = List.copyOf(fallen.size() > REMEMBERED ? fallen.subList(fallen.size() - REMEMBERED, fallen.size()) : fallen);
        nextId = Math.max(nextId, 1);
        for (Spirit s : spirits) nextId = Math.max(nextId, s.id() + 1);
        int l = lead;
        if (spirits.stream().noneMatch(s -> s.id() == l)) lead = -1;
    }

    public boolean isEmpty() {
        return spirits.isEmpty() && fallen.isEmpty();
    }

    public int size() {
        return spirits.size();
    }

    public Spirit get(int id) {
        for (Spirit s : spirits) if (s.id() == id) return s;
        return null;
    }

    /** The spirits a cast calls, up to {@code count}: the lead first, then the rest in order. */
    public List<Spirit> callOrder(int count) {
        List<Spirit> out = new ArrayList<>();
        Spirit l = get(lead);
        if (l != null) out.add(l);
        for (Spirit s : spirits) if (s != l) out.add(s);
        return out.subList(0, Math.min(Math.max(0, count), out.size()));
    }

    /**
     * A creature won in a trial joins, with a name rolled from {@code seed}, or null when the covenant already holds
     * {@code capacity} spirits.
     */
    public Covenant join(Remains remains, List<String> traits, long seed, int capacity) {
        if (spirits.size() >= capacity) return null;
        List<Spirit> out = new ArrayList<>(spirits);
        out.add(new Spirit(nextId, epithet(seed), remains, "", traits, 0, 1, 0));
        return new Covenant(out, lead, fallen, nextId + 1);
    }

    /** A name no living spirit in this covenant has, if there is one. */
    String epithet(long seed) {
        SeededRandom rng = new SeededRandom(seed);
        String pick = EPITHETS.get(rng.nextInt(EPITHETS.size()));
        for (int i = 0; i < EPITHETS.size() && taken(pick); i++) pick = EPITHETS.get(rng.nextInt(EPITHETS.size()));
        return pick;
    }

    private boolean taken(String epithet) {
        return spirits.stream().anyMatch(s -> s.epithet().equals(epithet));
    }

    public Covenant withLead(int id) {
        return new Covenant(spirits, get(id) == null ? -1 : id, fallen, nextId);
    }

    public Covenant with(Spirit s) {
        List<Spirit> out = new ArrayList<>(spirits);
        out.replaceAll(o -> o.id() == s.id() ? s : o);
        return new Covenant(out, lead, fallen, nextId);
    }

    /** Bond it earned while out, added. */
    public Covenant addBond(int id, double bond) {
        Spirit s = get(id);
        return s == null || bond <= 0 ? this : with(s.withBond(s.bond() + bond));
    }

    /** Every spirit at rest mends for {@code seconds} (the ones out mend nothing: {@code out} are their ids). */
    public Covenant mend(double seconds, java.util.Set<Integer> out) {
        List<Spirit> next = new ArrayList<>(spirits);
        boolean changed = false;
        for (int i = 0; i < next.size(); i++) {
            Spirit s = next.get(i);
            if (out.contains(s.id()) || s.vigour() >= 1) continue;
            next.set(i, s.withVigour(s.vigour() + MEND_PER_SECOND * seconds));
            changed = true;
        }
        return changed ? new Covenant(next, lead, fallen, nextId) : this;
    }

    /** Set free from the panel: it leaves, nothing passes on and nobody mourns it. */
    public Covenant release(int id) {
        List<Spirit> out = new ArrayList<>(spirits);
        if (!out.removeIf(s -> s.id() == id)) return this;
        return new Covenant(out, lead, fallen, nextId);
    }

    /**
     * {@code id} died: it is gone for good, its name goes on the remembered, and its bond passes to the rest.
     *
     * @param share    the share of its bond the survivors split between them (0.5; the inheritance motif makes it 1)
     * @param heirship the survivor with the most bond also takes one trait it lacks (inheritance motif), if it has room
     * @param maxTraits how many traits a spirit can carry
     */
    public Covenant fall(int id, double share, boolean heirship, int maxTraits) {
        Spirit dead = get(id);
        if (dead == null) return this;
        List<Spirit> out = new ArrayList<>(spirits);
        out.removeIf(s -> s.id() == id);
        if (!out.isEmpty()) {
            double each = dead.bond() * share / out.size();
            out.replaceAll(s -> s.withBond(s.bond() + each));
            if (heirship) {
                int heir = 0;
                for (int i = 1; i < out.size(); i++) if (out.get(i).bond() > out.get(heir).bond()) heir = i;
                Spirit h = out.get(heir);
                for (String t : dead.traits()) {
                    if (!h.traits().contains(t) && h.traits().size() < maxTraits) {
                        List<String> ts = new ArrayList<>(h.traits());
                        ts.add(t);
                        out.set(heir, h.withTraits(ts));
                        break;
                    }
                }
            }
        }
        List<String> mourned = new ArrayList<>(fallen);
        mourned.add(dead.epithet() + "|" + dead.remains().name());
        return new Covenant(out, lead == id ? -1 : lead, mourned, nextId);
    }

    /**
     * {@code a} and {@code b} become one new spirit wearing {@code body} (a BodyGenome as JSON, grafted from both):
     * the stronger of each's numbers and a little more, both their traits up to {@code maxTraits}, and most of their
     * bond. Both are gone; the new one takes {@code a}'s place in line. Null if either is missing or they're the same.
     */
    public Covenant fuse(int a, int b, String body, long seed, int maxTraits) {
        Spirit x = get(a), y = get(b);
        if (x == null || y == null || a == b) return null;
        Remains rx = x.remains(), ry = y.remains();
        Remains r = new Remains("relicforge:fused_spirit", rx.name(), Math.max(rx.health(), ry.health()) * 1.1,
                Math.max(rx.attack(), ry.attack()) * 1.1, Math.max(rx.width(), ry.width()), Math.max(rx.height(), ry.height()),
                rx.habitat(), body == null ? "" : body, seed);
        String kin = !x.kin().isEmpty() ? x.kin() : ry.name();
        Spirit fused = new Spirit(nextId, x.epithet(), r, kin, SpiritTraits.union(x.traits(), y.traits(), maxTraits),
                (x.bond() + y.bond()) * 0.75, Math.min(1, (x.vigour() + y.vigour()) / 2 + 0.25), Math.max(x.fused(), y.fused()) + 1);
        List<Spirit> out = new ArrayList<>();
        for (Spirit s : spirits) {
            if (s.id() == a) out.add(fused);
            else if (s.id() != b) out.add(s);
        }
        int l = lead == a || lead == b ? fused.id() : lead;
        return new Covenant(out, l, fallen, nextId + 1);
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        for (Spirit s : spirits) list.add(s.toMap());
        m.put("spirits", list);
        m.put("lead", lead);
        m.put("fallen", new ArrayList<Object>(fallen));
        m.put("next", nextId);
        return Json.write(m);
    }

    public static Covenant fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Spirit> ss = new ArrayList<>();
            if (m.get("spirits") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> sm) ss.add(Spirit.fromMap(sm));
            List<String> fallen = new ArrayList<>();
            if (m.get("fallen") instanceof List<?> l) for (Object o : l) if (o instanceof String s) fallen.add(s);
            int lead = m.get("lead") instanceof Number n ? n.intValue() : -1;
            int next = m.get("next") instanceof Number n ? n.intValue() : 1;
            return new Covenant(ss, lead, fallen, next);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
