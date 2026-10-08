package com.jams.relicforge.core.shape;

import java.util.ArrayList;
import java.util.List;

/**
 * The shapes a player has out now: at most one per slot. Chosen on the shape wheel; selecting the shape a slot already
 * wears takes it off. Written as a short comma list ("claws,carapace") for saving and syncing.
 */
public record Worn(Shape arms, Shape hide, Shape senses, Shape legs) {
    public static final Worn NONE = new Worn(null, null, null, null);

    public Shape in(Shape.Slot slot) {
        return switch (slot) {
            case ARMS -> arms;
            case HIDE -> hide;
            case SENSES -> senses;
            case LEGS -> legs;
        };
    }

    public Worn with(Shape.Slot slot, Shape s) {
        return switch (slot) {
            case ARMS -> new Worn(s, hide, senses, legs);
            case HIDE -> new Worn(arms, s, senses, legs);
            case SENSES -> new Worn(arms, hide, s, legs);
            case LEGS -> new Worn(arms, hide, senses, s);
        };
    }

    /** Puts {@code s} on in its slot, or takes it off if that slot already wears it. */
    public Worn toggle(Shape s) {
        return with(s.slot, in(s.slot) == s ? null : s);
    }

    public boolean has(Shape s) {
        return in(s.slot) == s;
    }

    public boolean empty() {
        return arms == null && hide == null && senses == null && legs == null;
    }

    public List<Shape> list() {
        List<Shape> out = new ArrayList<>(4);
        if (arms != null) out.add(arms);
        if (hide != null) out.add(hide);
        if (senses != null) out.add(senses);
        if (legs != null) out.add(legs);
        return out;
    }

    public int count() {
        return list().size();
    }

    /** Only the shapes the relic actually carries (a relic swapped for another keeps nothing it can't grow). */
    public Worn within(List<Shape> carried) {
        // (An immutable list's contains throws on null, and an empty slot is null.)
        return new Worn(arms != null && carried.contains(arms) ? arms : null, hide != null && carried.contains(hide) ? hide : null,
                senses != null && carried.contains(senses) ? senses : null, legs != null && carried.contains(legs) ? legs : null);
    }

    /** Switching on with nothing chosen: the first shape the relic has in each slot. */
    public static Worn firstOfEach(List<Shape> carried) {
        Worn w = NONE;
        for (Shape s : carried) if (w.in(s.slot) == null) w = w.with(s.slot, s);
        return w;
    }

    public String encode() {
        StringBuilder b = new StringBuilder();
        for (Shape s : list()) {
            if (!b.isEmpty()) b.append(',');
            b.append(s.id);
        }
        return b.toString();
    }

    public static Worn decode(String text) {
        Worn w = NONE;
        if (text == null || text.isEmpty()) return w;
        for (String id : text.split(",")) {
            Shape s = Shape.byId(id.trim()).orElse(null);
            if (s != null) w = w.with(s.slot, s);
        }
        return w;
    }
}
