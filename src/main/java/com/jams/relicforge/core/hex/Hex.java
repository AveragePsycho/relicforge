package com.jams.relicforge.core.hex;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a Hexcraft relic carries (core.rite.HexcraftRite), kept on its stack: the shelf of effigies, the pouch of locks
 * not yet made into one, which effigy a cast works and what it does, and the curse a Fabled relic lays. Pure and
 * immutable: the runtime asks it what a moment comes to and saves what comes back.
 *
 * <p>The rules:
 * <ul>
 *   <li>Hits take locks of what they strike (the lock_of_hair payload always, the relic's own hits by chance); a sneak-cast
 *       up close snips a tooth, and anything near death gives heart's blood. A lock waits in the pouch ({@link #POUCH}
 *       at most: a better one pushes the worst out) until it's made into an effigy, if the shelf has room.</li>
 *   <li>One creature, one effigy: a better lock of it remakes it, fresh.</li>
 *   <li>Every act spends charges; at none the effigy falls apart. A boss's crumbles after a minute and a half whatever
 *       it has left, a place's after ten.</li>
 * </ul>
 */
public record Hex(List<Effigy> shelf, List<Effigy> pouch, int readied, String act, String curse) {

    public static final Hex EMPTY = new Hex(List.of(), List.of(), 0, HexAct.PIN.id(), HexCurse.FRAILTY.id());
    /** Locks waiting at most. */
    public static final int POUCH = 4;

    public Hex {
        shelf = List.copyOf(shelf == null ? List.of() : shelf);
        pouch = List.copyOf(pouch == null ? List.of() : pouch);
        readied = shelf.isEmpty() ? 0 : Math.max(0, Math.min(shelf.size() - 1, readied));
        act = HexAct.byId(act) == null ? HexAct.PIN.id() : act;
        curse = HexCurse.byId(curse).id();
    }

    /** Fitted to {@code spec}: no more effigies than it shelves (the newest go), no acts it can't do, nothing expired. */
    public Hex fitted(HexSpec spec, long now) {
        List<Effigy> s = new ArrayList<>();
        for (Effigy e : shelf) if (!e.expired(now) && e.charges() > 0 && (!e.place() || spec.mythic())) s.add(e);
        while (s.size() > spec.shelf()) s.remove(0);
        List<Effigy> p = new ArrayList<>();
        for (Effigy e : pouch) if (!e.expired(now)) p.add(e);
        HexAct a = HexAct.byId(act);
        String keepAct = a != null && spec.can(a) ? act : HexAct.PIN.id();
        return new Hex(s, p, readied, keepAct, curse);
    }

    /** The effigy a cast works, or null with an empty shelf. */
    public Effigy readiedEffigy() {
        return shelf.isEmpty() ? null : shelf.get(readied);
    }

    public HexAct readiedAct() {
        return HexAct.byId(act);
    }

    /**
     * A lock taken: into the pouch, unless an effigy of the same creature at least as good is already made, or a lock of
     * it at least as good waits. A full pouch drops its worst lock for a better one, and turns away one no better.
     * Returns this unchanged when the lock is turned away.
     */
    public Hex withLock(Effigy lock) {
        for (Effigy e : shelf) if (e.sameAs(lock) && e.grade() >= lock.grade()) return this;
        List<Effigy> p = new ArrayList<>(pouch);
        for (int i = 0; i < p.size(); i++) {
            if (!p.get(i).sameAs(lock)) continue;
            if (p.get(i).grade() >= lock.grade()) return this;
            p.remove(i);
            break;
        }
        if (p.size() >= POUCH) {
            int worst = 0;
            for (int i = 1; i < p.size(); i++) if (p.get(i).grade() < p.get(worst).grade()) worst = i;
            if (p.get(worst).grade() >= lock.grade()) return this;
            p.remove(worst);
        }
        p.add(lock);
        return new Hex(shelf, p, readied, act, curse);
    }

    /** Whether lock {@code index} could be made now: it exists and there's room (or it remakes its creature's effigy). */
    public boolean canMake(int index, HexSpec spec) {
        if (index < 0 || index >= pouch.size()) return false;
        Effigy lock = pouch.get(index);
        for (Effigy e : shelf) if (e.sameAs(lock)) return true;
        return shelf.size() < spec.shelf();
    }

    /** Lock {@code index} made into an effigy (replacing an older one of the same creature), readied. */
    public Hex make(int index, HexSpec spec, long now) {
        if (!canMake(index, spec)) return this;
        Effigy lock = pouch.get(index);
        List<Effigy> p = new ArrayList<>(pouch);
        p.remove(index);
        List<Effigy> s = new ArrayList<>(shelf);
        s.removeIf(e -> e.sameAs(lock));
        s.add(lock.made(spec, now));
        return new Hex(s, p, s.size() - 1, act, curse);
    }

    /** A place effigy made (Mythic), readied; the oldest effigy makes room on a full shelf. */
    public Hex withPlace(Effigy place, HexSpec spec) {
        List<Effigy> s = new ArrayList<>(shelf);
        s.removeIf(e -> e.sameAs(place));
        while (s.size() >= spec.shelf() && !s.isEmpty()) s.remove(0);
        s.add(place);
        return new Hex(s, pouch, s.size() - 1, act, curse);
    }

    /** Effigy {@code index} after spending {@code cost} charges: gone at none. */
    public Hex spend(int index, int cost) {
        if (index < 0 || index >= shelf.size()) return this;
        List<Effigy> s = new ArrayList<>(shelf);
        Effigy e = s.get(index).spent(cost);
        if (e.charges() <= 0) s.remove(index);
        else s.set(index, e);
        return new Hex(s, pouch, readied, act, curse);
    }

    /** Effigy {@code index} unmade (thrown away). */
    public Hex unmake(int index) {
        if (index < 0 || index >= shelf.size()) return this;
        List<Effigy> s = new ArrayList<>(shelf);
        s.remove(index);
        return new Hex(s, pouch, readied > index ? readied - 1 : readied, act, curse);
    }

    /** Lock {@code index} thrown away. */
    public Hex discard(int index) {
        if (index < 0 || index >= pouch.size()) return this;
        List<Effigy> p = new ArrayList<>(pouch);
        p.remove(index);
        return new Hex(shelf, p, readied, act, curse);
    }

    public Hex withReadied(int index) {
        return new Hex(shelf, pouch, index, act, curse);
    }

    public Hex withAct(HexAct a) {
        return new Hex(shelf, pouch, readied, a.id(), curse);
    }

    public Hex withCurse(HexCurse c) {
        return new Hex(shelf, pouch, readied, act, c.id());
    }

    /** Whether {@code effigy} has charges enough for {@code act} and this relic can do it. */
    public static boolean affords(Effigy effigy, HexAct act, HexSpec spec) {
        return effigy != null && spec.can(act) && effigy.charges() >= act.cost;
    }

    /**
     * A lock's grade for a hit on a creature at {@code healthShare} of its health: heart's blood near death, else
     * {@code base} ({@link Effigy#LOCK} from a hit, {@link Effigy#TOOTH} snipped up close).
     */
    public static int gradeFor(int base, double healthShare) {
        return healthShare <= BLOOD_HEALTH ? Effigy.BLOOD : base;
    }

    /** At or below this share of its health, a creature gives heart's blood. */
    public static final double BLOOD_HEALTH = 0.3;

    // --- saving ----------------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> s = new ArrayList<>(), p = new ArrayList<>();
        for (Effigy e : shelf) s.add(e.toMap());
        for (Effigy e : pouch) p.add(e.toMap());
        m.put("shelf", s);
        m.put("pouch", p);
        m.put("readied", (double) readied);
        m.put("act", act);
        m.put("curse", curse);
        return Json.write(m);
    }

    public static Hex fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            return new Hex(list(m.get("shelf")), list(m.get("pouch")), m.get("readied") instanceof Number n ? n.intValue() : 0,
                    m.get("act") instanceof String a ? a : HexAct.PIN.id(), m.get("curse") instanceof String c ? c : HexCurse.FRAILTY.id());
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }

    private static List<Effigy> list(Object o) {
        List<Effigy> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) if (x instanceof Map<?, ?> mm) out.add(Effigy.fromMap(mm));
        return out;
    }
}
