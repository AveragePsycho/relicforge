package com.jams.relicforge.core.workshop;

/**
 * rf753 (forging rework step 3): one fitting: its slot, what it's made of (an item or material id, for its name), the
 * element it carries ("" for none: a gem's comes from the stone) and how well it was made, 0..1.
 *
 * <p>Assemblies (Q17, Q19 A): it also has a {@code shape}, chosen at its station ({@link FittingShape}; "" reads as the
 * slot's default), and its {@code maker}, so a party's sword shows who turned the guard. Fittings come off at the
 * Assembly Bench whole, at a little {@link #worn wear}.
 */
public record Fitting(FittingSlot slot, String material, String element, double quality, String shape, String maker,
                      com.jams.relicforge.core.assembly.Seat seat) {
    public Fitting {
        material = material == null ? "" : material;
        element = element == null ? "" : element;
        shape = shape == null ? "" : shape.replace("|", "");
        maker = maker == null ? "" : maker.replace("|", "").replace(";", "");
        quality = Math.max(0, Math.min(1, quality));
    }

    public Fitting(FittingSlot slot, String material, String element, double quality) {
        this(slot, material, element, quality, "", "", null);
    }

    public Fitting(FittingSlot slot, String material, String element, double quality, String shape, String maker) {
        this(slot, material, element, quality, shape, maker, null);
    }

    /** How much of its quality a seat lets a fitting give: all snug (or never seated at the bench), less loose. */
    public double seated() {
        if (seat == null) return quality;
        return quality * switch (seat) {
            case SNUG -> 1.0;
            case FAIR -> 0.95;
            case LOOSE -> 0.85;
        };
    }

    /** This fitting seated at the bench. */
    public Fitting seatedAs(com.jams.relicforge.core.assembly.Seat s) {
        return new Fitting(slot, material, element, quality, shape, maker, s);
    }

    /** What a fitting loses each time it comes off a piece. */
    public static final double WEAR = 0.1;

    /** This fitting as it comes off a piece at the bench: whole, a little worn. */
    public Fitting worn() {
        return new Fitting(slot, material, element, quality * (1 - WEAR), shape, maker, null);
    }

    public Fitting shaped(String s) {
        return new Fitting(slot, material, element, quality, s, maker, seat);
    }

    public Fitting made(String by) {
        return new Fitting(slot, material, element, quality, shape, by, seat);
    }

    /** The shape it's drawn with: its own, or the slot's default (Q20 A for older pieces). */
    public String look() {
        return shape.isEmpty() ? FittingShape.fallback(slot) : shape;
    }

    /** "slot|material|element|quality", plus "|shape|maker" once either is set and "|seat" once seated: the form it's kept in on a piece. */
    public String encode() {
        String base = slot.id() + "|" + material + "|" + element + "|" + Math.round(quality * 1000) / 1000.0;
        if (seat != null) return base + "|" + shape + "|" + maker + "|" + seat.id();
        return shape.isEmpty() && maker.isEmpty() ? base : base + "|" + shape + "|" + maker;
    }

    /** The fitting {@link #encode} wrote, or null for anything else. */
    public static Fitting decode(String s) {
        if (s == null) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 4 && p.length != 6 && p.length != 7) return null;
        FittingSlot slot = FittingSlot.byId(p[0]);
        if (slot == null) return null;
        try {
            return p.length == 4 ? new Fitting(slot, p[1], p[2], Double.parseDouble(p[3]))
                    : new Fitting(slot, p[1], p[2], Double.parseDouble(p[3]), p[4], p[5],
                    p.length == 7 ? com.jams.relicforge.core.assembly.Seat.byId(p[6]) : null);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
