package com.jams.relicforge.core.assembly;

import java.util.ArrayList;
import java.util.List;

/**
 * Assemblies: one component, as its item keeps it and as it sits in an assembly's tree. Taking it off the bench loses
 * nothing: the runes stay cut in it, and it keeps its maker's mark, so a party's gun shows who cast the barrel and
 * who cut the chamber.
 *
 * @param quality   Workmanship from the station, 0..1
 * @param grooves   rune grooves (1-3)
 * @param seat      how it was seated, or null while it's loose in a pack
 * @param scavenged a found part (rusted, one groove, low quality)
 */
public record Part(PartKind kind, String variant, Mount mount, String material, double quality, int grooves,
                   List<Cut> runes, String maker, Seat seat, boolean scavenged) {
    public Part {
        material = material == null ? "" : material;
        maker = maker == null ? "" : maker;
        if (variant == null || variant.isEmpty()) variant = kind.variants().isEmpty() ? "" : kind.variants().get(0).id();
        mount = mount == null ? Mount.STANDARD : mount;
        quality = Math.max(0, Math.min(1, quality));
        grooves = kind.grooved() ? Math.max(0, Math.min(3, grooves)) : 0;
        runes = List.copyOf(runes == null ? List.of() : runes.size() > grooves ? runes.subList(0, grooves) : runes);
    }

    public static Part of(PartKind kind, String variant, Mount mount, String material, double quality, int grooves) {
        return new Part(kind, variant, mount, material, quality, grooves, List.of(), "", null, false);
    }

    public PartKind.Variant shape() {
        PartKind.Variant v = kind.variant(variant);
        return v != null ? v : kind.variants().isEmpty() ? null : kind.variants().get(0);
    }

    public double num(String key, double fallback) {
        PartKind.Variant v = shape();
        return v == null ? fallback : v.get(key, fallback);
    }

    /** Whether another rune can be cut ({@code rune} must mean something on a component, and a groove be free). */
    public boolean cuttable(String rune) {
        return kind.grooved() && runes.size() < grooves && Runes.takes(rune);
    }

    public Part cut(Cut c) {
        if (c == null || !cuttable(c.rune())) return this;
        List<Cut> r = new ArrayList<>(runes);
        r.add(c);
        return new Part(kind, variant, mount, material, quality, grooves, r, maker, seat, scavenged);
    }

    public Part seated(Seat s) {
        return new Part(kind, variant, mount, material, quality, grooves, runes, maker, s, scavenged);
    }

    public Part made(String by) {
        return new Part(kind, variant, mount, material, quality, grooves, runes, by, seat, scavenged);
    }

    public boolean has(String rune) {
        for (Cut c : runes) if (c.rune().equals(rune)) return true;
        return false;
    }

    /** The summed strength of every cut of {@code rune} on this part. */
    public double strength(String rune) {
        double s = 0;
        for (Cut c : runes) if (c.rune().equals(rune)) s += c.strength();
        return s;
    }

    /** kind|variant|mount|material|quality|grooves|runes(,)|maker|seat|scavenged */
    public String encode() {
        StringBuilder r = new StringBuilder();
        for (Cut c : runes) {
            if (r.length() > 0) r.append(',');
            r.append(c.encode());
        }
        return kind.id() + "|" + variant + "|" + mount.id() + "|" + material + "|" + Math.round(quality * 1000) / 1000.0
                + "|" + grooves + "|" + r + "|" + maker.replace("|", "") + "|" + (seat == null ? "" : seat.id()) + "|" + (scavenged ? 1 : 0);
    }

    public static Part decode(String s) {
        if (s == null) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 10) return null;
        PartKind k = PartKind.byId(p[0]);
        Mount m = Mount.byId(p[2]);
        if (k == null || m == null) return null;
        try {
            List<Cut> cuts = new ArrayList<>();
            if (!p[6].isEmpty()) for (String c : p[6].split(",")) {
                Cut x = Cut.decode(c);
                if (x != null) cuts.add(x);
            }
            return new Part(k, p[1], m, p[3], Double.parseDouble(p[4]), Integer.parseInt(p[5]), cuts, p[7],
                    p[8].isEmpty() ? null : Seat.byId(p[8]), "1".equals(p[9]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
