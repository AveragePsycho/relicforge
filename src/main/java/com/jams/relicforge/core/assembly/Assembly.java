package com.jams.relicforge.core.assembly;

import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Assemblies: a frame and the parts seated on its tree. The frame is a forged piece (Q6 A): its rank, from the Soul
 * Font, sets the strain budget; components never raise rank. Immutable: {@link #with} and {@link #without} return new
 * assemblies.
 */
public record Assembly(Family family, FrameSize size, Rarity rank, String material, double quality, String maker,
                       Map<String, Part> parts) {
    public Assembly {
        size = family.sized() && size != null ? size : FrameSize.STANDARD;
        rank = rank == null ? Rarity.COMMON : rank;
        material = material == null ? "" : material;
        maker = maker == null ? "" : maker.replace(";", "");
        quality = Math.max(0, Math.min(1, quality));
        Map<String, Part> m = new LinkedHashMap<>();
        // keep tree order so encode and iteration are stable
        for (Family.Slot s : family.slots()) if (parts != null && parts.get(s.id()) != null) m.put(s.id(), parts.get(s.id()));
        parts = Collections.unmodifiableMap(m);
    }

    public static Assembly frame(Family family, FrameSize size, Rarity rank, String material, double quality) {
        return new Assembly(family, size, rank, material, quality, "", Map.of());
    }

    public Mount mount() {
        return size.mount;
    }

    public Part part(String slot) {
        return parts.get(slot);
    }

    public boolean has(String slot) {
        return parts.containsKey(slot);
    }

    /** Why a part won't seat; {@link #OK} when it will. Nothing of this is ever told to the player (no spoon-feeding). */
    public enum Fit { OK, NO_SLOT, WRONG_KIND, WRONG_FAMILY, WRONG_MOUNT, NO_PARENT, TOO_DEEP, TAKEN }

    /**
     * Whether {@code p} seats in {@code slot}, on a vise that holds a tree {@code depth} deep (Crude 2, Tempered 3,
     * Resonant 4). A sight fits any mount: every frame has the same rail.
     */
    public Fit fits(String slot, Part p, int depth) {
        Family.Slot s = family.slot(slot);
        if (s == null) return Fit.NO_SLOT;
        if (p == null || p.kind() != s.kind()) return Fit.WRONG_KIND;
        PartKind.Variant v = p.shape();
        if (v != null && !v.families().contains(family)) return Fit.WRONG_FAMILY;
        if (p.kind() != PartKind.SIGHT && p.kind() != PartKind.HEAD && p.mount() != mount()) return Fit.WRONG_MOUNT;
        if (v != null && !v.in(mount()) && p.kind() != PartKind.HEAD) return Fit.WRONG_MOUNT;
        if (!s.parent().isEmpty() && !has(s.parent())) return Fit.NO_PARENT;
        if (s.depth() > depth) return Fit.TOO_DEEP;
        if (has(slot)) return Fit.TAKEN;
        return Fit.OK;
    }

    public Assembly with(String slot, Part p) {
        Map<String, Part> m = new LinkedHashMap<>(parts);
        m.put(slot, p);
        return new Assembly(family, size, rank, material, quality, maker, m);
    }

    /** Takes {@code slot}'s part off, and everything that hangs off it (a barrel takes its muzzle with it). */
    public Assembly without(String slot) {
        Map<String, Part> m = new LinkedHashMap<>(parts);
        for (String s : under(slot)) m.remove(s);
        return new Assembly(family, size, rank, material, quality, maker, m);
    }

    /** {@code slot} and every slot below it, parents first. */
    public List<String> under(String slot) {
        List<String> out = new ArrayList<>();
        out.add(slot);
        for (int i = 0; i < out.size(); i++)
            for (Family.Slot s : family.slots()) if (s.parent().equals(out.get(i))) out.add(s.id());
        return out;
    }

    /** The slot's parent's part, or null for a slot that hangs off the frame. */
    public Part parent(String slot) {
        Family.Slot s = family.slot(slot);
        return s == null || s.parent().isEmpty() ? null : parts.get(s.parent());
    }

    /** "family|size|rank|material|quality|maker" then ";slot=part" for each seated part. */
    public String encode() {
        StringBuilder b = new StringBuilder();
        b.append(family.id()).append('|').append(size.id()).append('|').append(rank.name()).append('|')
                .append(material.replace("|", "").replace(";", "")).append('|').append(Math.round(quality * 1000) / 1000.0)
                .append('|').append(maker.replace("|", ""));
        for (Map.Entry<String, Part> e : parts.entrySet()) b.append(';').append(e.getKey()).append('=').append(e.getValue().encode());
        return b.toString();
    }

    public static Assembly decode(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] parts = s.split(";");
        String[] h = parts[0].split("\\|", -1);
        if (h.length != 6) return null;
        Family f = Family.byId(h[0]);
        if (f == null) return null;
        Rarity r;
        try {
            r = Rarity.valueOf(h[2]);
        } catch (IllegalArgumentException e) {
            r = Rarity.COMMON;
        }
        double q;
        try {
            q = Double.parseDouble(h[4]);
        } catch (NumberFormatException e) {
            q = 0.5;
        }
        Map<String, Part> m = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            if (eq < 0) continue;
            Part p = Part.decode(parts[i].substring(eq + 1));
            if (p != null) m.put(parts[i].substring(0, eq), p);
        }
        return new Assembly(f, FrameSize.byId(h[1]), r, h[3], q, h[5], m);
    }
}
