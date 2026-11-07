package com.jams.relicforge.core.workshop;

/**
 * rf753 (forging rework step 3): one fitting: its slot, what it's made of (an item or material id, for its name), the
 * element it carries ("" for none: a gem's comes from the stone) and how well it was made, 0..1.
 */
public record Fitting(FittingSlot slot, String material, String element, double quality) {
    public Fitting {
        material = material == null ? "" : material;
        element = element == null ? "" : element;
        quality = Math.max(0, Math.min(1, quality));
    }

    /** "slot|material|element|quality", the form it's kept in on a work and a finished piece. */
    public String encode() {
        return slot.id() + "|" + material + "|" + element + "|" + Math.round(quality * 1000) / 1000.0;
    }

    /** The fitting {@link #encode} wrote, or null for anything else. */
    public static Fitting decode(String s) {
        if (s == null) return null;
        String[] p = s.split("\\|", -1);
        if (p.length != 4) return null;
        FittingSlot slot = FittingSlot.byId(p[0]);
        if (slot == null) return null;
        try {
            return new Fitting(slot, p[1], p[2], Double.parseDouble(p[3]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
