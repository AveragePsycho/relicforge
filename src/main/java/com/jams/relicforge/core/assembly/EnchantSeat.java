package com.jams.relicforge.core.assembly;

import java.util.Map;

/**
 * Assemblies Q10 A: a Tool frame's Enchant Seat holds one enchantment lifted off a book at the Inlay Bench (the book is
 * used up). The seat's material keeps it as "namespace:enchantment@level". Runes cut round the seat bend it; anything
 * past the vanilla cap costs Mana from a coil in the reservoir.
 */
public final class EnchantSeat {
    private EnchantSeat() {}

    public record Held(String enchantment, int level) {}

    public static String material(String enchantment, int level) {
        return enchantment + "@" + Math.max(1, level);
    }

    public static Held held(Part seat) {
        if (seat == null || seat.kind() != PartKind.SEAT || seat.material().isEmpty()) return null;
        String m = seat.material();
        int at = m.lastIndexOf('@');
        if (at < 0) return new Held(m, 1);
        try {
            return new Held(m.substring(0, at), Math.max(1, Integer.parseInt(m.substring(at + 1))));
        } catch (NumberFormatException e) {
            return new Held(m.substring(0, at), 1);
        }
    }

    /** Pairings the strain gauge refuses outright (Kindle on Silk Touch: smelting what silk touch keeps whole). */
    public static boolean clashes(Part seat) {
        Held h = held(seat);
        return h != null && h.enchantment().endsWith("silk_touch") && seat.has("kindle");
    }

    /** Vanilla caps of the enchantments a seat bends most often; others cap at their book's level. */
    public static final Map<String, Integer> CAPS = Map.of("minecraft:efficiency", 5, "minecraft:fortune", 3,
            "minecraft:unbreaking", 3, "minecraft:silk_touch", 1, "minecraft:mending", 1, "minecraft:sharpness", 5);

    public static int cap(Held h) {
        return h == null ? 0 : CAPS.getOrDefault(h.enchantment(), h.level());
    }
}
