package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What an Exosuit relic carries (on the relic stack, so it travels with it): its rack of modules, and which of them are
 * fitted to which slot. Modules come in from the inventory and go back out as the same items; fitting only points at the
 * rack, so it never spends anything. Immutable: the item keeps it as JSON and every change returns a new one.
 */
public record ExoFrame(List<ModuleStack> rack, Map<ExoSlot, Integer> fitted) {
    public static final ExoFrame EMPTY = new ExoFrame(List.of(), Map.of());

    public ExoFrame {
        rack = List.copyOf(rack);
        Map<ExoSlot, Integer> f = new EnumMap<>(ExoSlot.class);
        for (Map.Entry<ExoSlot, Integer> e : fitted.entrySet()) {
            int i = e.getValue();
            if (e.getKey() != null && i >= 0 && i < rack.size() && !f.containsValue(i)
                    && rack.get(i).kind().fits(e.getKey())) f.put(e.getKey(), i);
        }
        fitted = java.util.Collections.unmodifiableMap(f);
    }

    public boolean isEmpty() {
        return rack.isEmpty();
    }

    /** The module in {@code slot}, or null. */
    public ModuleStack in(ExoSlot slot) {
        Integer i = fitted.get(slot);
        return i == null ? null : rack.get(i);
    }

    /** The slot rack entry {@code index} is fitted to, or null. */
    public ExoSlot slotOf(int index) {
        for (Map.Entry<ExoSlot, Integer> e : fitted.entrySet()) if (e.getValue() == index) return e.getKey();
        return null;
    }

    /** Takes {@code m} onto the rack if there's room under {@code capacity} (null when there isn't). */
    public ExoFrame load(ModuleStack m, int capacity) {
        if (rack.size() >= capacity) return null;
        List<ModuleStack> r = new ArrayList<>(rack);
        r.add(m);
        return new ExoFrame(r, fitted);
    }

    /** Takes rack entry {@code index} off (unfitting it); the others keep their slots. */
    public ExoFrame eject(int index) {
        if (index < 0 || index >= rack.size()) return this;
        List<ModuleStack> r = new ArrayList<>(rack);
        r.remove(index);
        Map<ExoSlot, Integer> f = new EnumMap<>(ExoSlot.class);
        for (Map.Entry<ExoSlot, Integer> e : fitted.entrySet()) {
            int i = e.getValue();
            if (i == index) continue;
            f.put(e.getKey(), i > index ? i - 1 : i);
        }
        return new ExoFrame(r, f);
    }

    /**
     * Fits rack entry {@code index} to {@code slot} on a suit of rank {@code suit} (moving it from another slot if it was in
     * one), or returns this unchanged when it can't go there: the slot isn't open at that rank, the module doesn't fit it,
     * or it needs a better suit.
     */
    public ExoFrame fit(ExoSlot slot, int index, Rarity suit) {
        if (index < 0 || index >= rack.size() || !suit.atLeast(slot.opens)) return this;
        ModuleStack m = rack.get(index);
        if (!m.kind().fits(slot) || !suit.atLeast(m.kind().suit)) return this;
        Map<ExoSlot, Integer> f = new EnumMap<>(ExoSlot.class);
        for (Map.Entry<ExoSlot, Integer> e : fitted.entrySet()) if (e.getValue() != index && e.getKey() != slot) f.put(e.getKey(), e.getValue());
        f.put(slot, index);
        return new ExoFrame(rack, f);
    }

    public ExoFrame unfit(ExoSlot slot) {
        if (!fitted.containsKey(slot)) return this;
        Map<ExoSlot, Integer> f = new EnumMap<>(ExoSlot.class);
        f.putAll(fitted);
        f.remove(slot);
        return new ExoFrame(rack, f);
    }

    /** Fills each open empty slot with the first rack module that fits it and isn't fitted yet (what loading does). */
    public ExoFrame autoFit(Rarity suit) {
        ExoFrame out = this;
        for (ExoSlot s : ExoSlot.values()) {
            if (out.fitted.containsKey(s) || !suit.atLeast(s.opens)) continue;
            for (int i = 0; i < out.rack.size(); i++) {
                if (out.slotOf(i) != null) continue;
                ExoFrame next = out.fit(s, i, suit);
                if (next != out) {
                    out = next;
                    break;
                }
            }
        }
        return out;
    }

    /** The modules that are fitted and work on a suit of rank {@code suit} (a frame moved to a lesser relic keeps its rack). */
    public Map<ExoSlot, ModuleStack> worn(Rarity suit) {
        Map<ExoSlot, ModuleStack> out = new EnumMap<>(ExoSlot.class);
        for (Map.Entry<ExoSlot, Integer> e : fitted.entrySet()) {
            ModuleStack m = rack.get(e.getValue());
            if (suit.atLeast(e.getKey().opens) && suit.atLeast(m.kind().suit)) out.put(e.getKey(), m);
        }
        return out;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> list = new ArrayList<>();
        for (ModuleStack s : rack) list.add(s.toMap());
        m.put("rack", list);
        Map<String, Object> f = new LinkedHashMap<>();
        for (Map.Entry<ExoSlot, Integer> e : fitted.entrySet()) f.put(e.getKey().id(), (double) e.getValue());
        m.put("fitted", f);
        return Json.write(m);
    }

    public static ExoFrame fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<ModuleStack> rack = new ArrayList<>();
            List<Integer> remap = new ArrayList<>();
            if (m.get("rack") instanceof List<?> l) {
                for (Object o : l) {
                    ModuleStack s = o instanceof Map<?, ?> mm ? ModuleStack.fromMap(mm) : null;
                    remap.add(s == null ? -1 : rack.size());
                    if (s != null) rack.add(s);
                }
            }
            Map<ExoSlot, Integer> fitted = new EnumMap<>(ExoSlot.class);
            if (m.get("fitted") instanceof Map<?, ?> f) {
                for (Map.Entry<?, ?> e : f.entrySet()) {
                    ExoSlot s = ExoSlot.byId(String.valueOf(e.getKey()));
                    if (s == null || !(e.getValue() instanceof Number n)) continue;
                    int i = n.intValue();
                    if (i >= 0 && i < remap.size() && remap.get(i) >= 0) fitted.put(s, remap.get(i));
                }
            }
            return new ExoFrame(rack, fitted);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
