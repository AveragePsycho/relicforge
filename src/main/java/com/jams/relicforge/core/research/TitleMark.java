package com.jams.relicforge.core.research;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Research (rf402): a mark, the power only titles carry: a multiplier on one thing, rolled between {@code min} and
 * {@code max} (as shares: 0.08 is +8%, -0.1 is -10%) at Uncommon and scaled hard by the title's rank ({@link #RANK}).
 * <ul>
 *   <li>{@code dealt}: damage the wearer deals, of a kind ({@link #KINDS}, a damage type id such as
 *       "relicforge:cold") or to a kind of creature ("vs:undead", "vs:boss": the deed tags creatures carry);</li>
 *   <li>{@code taken}: damage the wearer takes, of a kind or from a kind of creature ("from:undead");</li>
 *   <li>{@code attribute}: an attribute, multiplied ("minecraft:generic.max_health", "relicforge:might").</li>
 * </ul>
 * A title carries one mark at Uncommon and Rare, two at Fabled, three at Mythic, and a First one more; they sleep with
 * its boon when its conduct is broken.
 */
public record TitleMark(Kind kind, String of, double min, double max) {
    public enum Kind {
        DEALT, TAKEN, ATTRIBUTE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return k;
            return null;
        }
    }

    /** The damage kinds a mark can name besides a damage type id. */
    public static final List<String> KINDS = List.of("any", "melee", "projectile", "fire", "magic", "explosion", "fall", "drown", "freeze",
            "wither", "lightning", "sonic", "relic");

    /** How much a rank multiplies a mark's roll: Uncommon x1, Rare x1.6, Fabled x2.5, Mythic x3.6. */
    public static double rank(Rarity r) {
        return switch (r) {
            case COMMON, UNCOMMON -> 1.0;
            case RARE -> 1.6;
            case FABLED -> 2.5;
            case MYTHIC -> 3.6;
        };
    }

    /** How many marks a title of this rank carries (a First one more). */
    public static int count(Rarity r, boolean first) {
        int n = switch (r) {
            case COMMON, UNCOMMON, RARE -> 1;
            case FABLED -> 2;
            case MYTHIC -> 3;
        };
        return n + (first ? 1 : 0);
    }

    /** Damage taken never drops below this share of what it was, however many marks stack. */
    public static final double TAKEN_FLOOR = 0.25;

    /**
     * P13 (Q17 A): damage-taken marks multiply, one after another, rather than add: three Mythic "any damage" marks of
     * -29%, -25% and -25% leave 40% taken, not the 25% floor. {@code taken} is the share so far (1 to start).
     */
    public static double stackTaken(double taken, double share) {
        return taken * Math.max(0, 1 + share);
    }

    /** A mark as worn: its kind and target, and the share it adds (rank applied). */
    public record Worn(Kind kind, String of, double share) {}

    public static TitleMark read(Map<String, Object> m) {
        Kind k = Kind.byId(m.get("mark") instanceof String s ? s : "");
        if (k == null) throw new IllegalArgumentException("unknown mark \"" + m.get("mark") + "\"");
        String of = m.get("of") instanceof String s ? s : "";
        if (of.isEmpty()) throw new IllegalArgumentException("a mark needs \"of\"");
        if (k != Kind.ATTRIBUTE && !KINDS.contains(of) && !of.startsWith("vs:") && !of.startsWith("from:") && !of.contains(":"))
            throw new IllegalArgumentException("unknown damage kind \"" + of + "\"");
        if (k == Kind.DEALT && of.startsWith("from:")) throw new IllegalArgumentException("dealt marks name \"vs:\", not \"from:\"");
        if (k == Kind.TAKEN && of.startsWith("vs:")) throw new IllegalArgumentException("taken marks name \"from:\", not \"vs:\"");
        double min = m.get("min") instanceof Number n ? n.doubleValue() : 0, max = m.get("max") instanceof Number n ? n.doubleValue() : min;
        return new TitleMark(k, of, min, max);
    }

    /** The marks a title wears: which of its theme's, rolled and scaled by rank (fixed by its key). */
    public static List<Worn> of(Title t, TitleTheme theme) {
        List<Worn> out = new ArrayList<>();
        if (theme == null || theme.marks().isEmpty()) return out;
        SeededRandom r = new SeededRandom(Seeds.ofString(t.key())).fork("marks");
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < theme.marks().size(); i++) order.add(i);
        // A fixed shuffle: growing a title adds marks after the ones it had.
        for (int i = order.size() - 1; i > 0; i--) {
            int j = r.fork("shuffle" + i).nextInt(i + 1);
            int x = order.get(i);
            order.set(i, order.get(j));
            order.set(j, x);
        }
        double scale = rank(t.rank());
        int n = Math.min(order.size(), count(t.rank(), t.first()));
        for (int i = 0; i < n; i++) {
            TitleMark m = theme.marks().get(order.get(i));
            double roll = r.fork("roll" + order.get(i)).nextDouble();
            out.add(new Worn(m.kind(), m.of(), (m.min() + (m.max() - m.min()) * roll) * scale));
        }
        return out;
    }
}
