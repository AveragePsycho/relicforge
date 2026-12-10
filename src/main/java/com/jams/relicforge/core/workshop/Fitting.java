package com.jams.relicforge.core.workshop;

/**
 * rf753 (forging rework step 3): one fitting: its slot, what it's made of (an item or material id, for its name), the
 * element it carries ("" for none: a gem's comes from the stone) and how well it was made, 0..1.
 *
 * <p>Assemblies (Q17, Q19 A): it also has a {@code shape}, chosen at its station ({@link FittingShape}; "" reads as the
 * slot's default), and its {@code maker}, so a party's sword shows who turned the guard. Fittings come off at the
 * Assembly Bench whole, at a little {@link #worn wear}.
 */
public record Fitting(FittingSlot slot, String material, String element, double quality, String shape, String maker) {
    public Fitting {
        material = material == null ? "" : material;
        element = element == null ? "" : element;
        shape = shape == null ? "" : shape.replace("|", "");
        maker = maker == null ? "" : maker.replace("|", "").replace(";", "");
        quality = Math.max(0, Math.min(1, quality));
    }

    public Fitting(FittingSlot slot, String material, String element, double quality) {
        this(slot, material, element, quality, "", "");
    }

    /** What a fitting loses each time it comes off a piece. */
    public static final double WEAR = 0.1;

    /** This fitting as it comes off a piece at the bench: whole, a little worn. */
    public Fitting worn() {
        return new Fitting(slot, material, element, quality * (1 - WEAR), shape, maker);
    }

    public Fitting shaped(String s) {
        return new Fitting(slot, material, element, quality, s, maker);
    }

    public Fitting made(String by) {
        return new Fitting(slot, material, element, quality, shape, by);
    }

    /** The shape it's drawn with: its own, or the slot's default (Q20 A for older pieces). */
    public String look() {
        return shape.isEmpty() ? FittingShape.fallback(slot) : shape;
    }

    /** "slot|material|element|quality", plus "|shape|maker" once either is set, the form it's kept in on a piece. */
    public String encode() {
        String base = slot.id() + "|" + material + "|" + element + "|" + Math.round(quality * 1000) / 1000.0;
        return shape.isEmpty() && maker.isEmpty() ? base : base + "|" + shape + "|" + maker;
    }

    /** The fitting {@link #encode} wrote, or null for anything else. */
    public static Fitting decode(String s) {
        if (s == null) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 4 && p.length != 6) return null;
        FittingSlot slot = FittingSlot.byId(p[0]);
        if (slot == null) return null;
        try {
            return p.length == 4 ? new Fitting(slot, p[1], p[2], Double.parseDouble(p[3]))
                    : new Fitting(slot, p[1], p[2], Double.parseDouble(p[3]), p[4], p[5]);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
