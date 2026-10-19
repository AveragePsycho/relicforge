package com.jams.relicforge.core.hemo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A hemomancy relic's reservoir (rf449): the blood it has drunk, by type, kept on the relic stack so it travels with
 * it, plus the two things its panel page sets: which blood a cast spends first ({@code attune}) and which form a
 * bloodshaping cast takes. Immutable; saved as a short string ({@link #encode}).
 */
public record Reservoir(Map<BloodType, Double> blood, BloodType attune, BloodForm form) {

    public static final Reservoir EMPTY = new Reservoir(Map.of(), BloodType.RED, BloodForm.LANCE);

    public Reservoir {
        EnumMap<BloodType, Double> m = new EnumMap<>(BloodType.class);
        if (blood != null) blood.forEach((k, v) -> {
            if (k != null && v != null && v > 1e-6) m.put(k, v);
        });
        blood = Collections.unmodifiableMap(m);
        attune = attune == null ? BloodType.RED : attune;
        form = form == null ? BloodForm.LANCE : form;
    }

    public double total() {
        double t = 0;
        for (double v : blood.values()) t += v;
        return t;
    }

    public double of(BloodType type) {
        return blood.getOrDefault(type, 0.0);
    }

    /** {@code amount} of {@code type} poured in, as far as {@code capacity} allows. */
    public Reservoir fill(BloodType type, double amount, double capacity) {
        double room = Math.max(0, capacity - total());
        double add = Math.min(room, Math.max(0, amount));
        if (add <= 1e-6) return this;
        EnumMap<BloodType, Double> m = copy();
        m.merge(type, add, Double::sum);
        return new Reservoir(m, attune, form);
    }

    /** What a draw took, what's left, and the blood most of it was. */
    public record Draw(Reservoir after, double taken, BloodType main) {}

    /**
     * Takes up to {@code amount}: the attuned blood first, then the most plentiful of the rest.
     */
    public Draw draw(double amount) {
        double want = Math.max(0, amount);
        EnumMap<BloodType, Double> m = copy();
        List<BloodType> order = new ArrayList<>();
        order.add(attune);
        List<BloodType> rest = new ArrayList<>(m.keySet());
        rest.remove(attune);
        rest.sort((a, b) -> Double.compare(m.getOrDefault(b, 0.0), m.getOrDefault(a, 0.0)));
        order.addAll(rest);
        double taken = 0, most = 0;
        BloodType main = attune;
        for (BloodType t : order) {
            if (want - taken <= 1e-9) break;
            double have = m.getOrDefault(t, 0.0);
            double take = Math.min(have, want - taken);
            if (take <= 0) continue;
            m.put(t, have - take);
            taken += take;
            if (take > most) {
                most = take;
                main = t;
            }
        }
        return new Draw(new Reservoir(m, attune, form), taken, main);
    }

    /** Everything poured out (the Blood Moon). */
    public Reservoir emptied() {
        return new Reservoir(Map.of(), attune, form);
    }

    /** Over {@code capacity} (a smaller relic forged from a bigger one): the extra spills away, evenly. */
    public Reservoir within(double capacity) {
        double t = total();
        if (t <= capacity + 1e-9) return this;
        double k = capacity / t;
        EnumMap<BloodType, Double> m = new EnumMap<>(BloodType.class);
        blood.forEach((type, v) -> m.put(type, v * k));
        return new Reservoir(m, attune, form);
    }

    public Reservoir withAttune(BloodType t) {
        return new Reservoir(blood, t, form);
    }

    public Reservoir withForm(BloodForm f) {
        return new Reservoir(blood, attune, f);
    }

    public boolean isDefault() {
        return blood.isEmpty() && attune == BloodType.RED && form == BloodForm.LANCE;
    }

    private EnumMap<BloodType, Double> copy() {
        EnumMap<BloodType, Double> m = new EnumMap<>(BloodType.class);
        m.putAll(blood);
        return m;
    }

    // --- saving ---------------------------------------------------------------------------------

    /** "attune=red;form=lance;red=3.25;blight=1.5" */
    public String encode() {
        StringBuilder sb = new StringBuilder("attune=").append(attune.id()).append(";form=").append(form.id());
        blood.forEach((t, v) -> sb.append(';').append(t.id()).append('=').append(String.format(Locale.ROOT, "%.3f", v)));
        return sb.toString();
    }

    public static Reservoir decode(String s) {
        if (s == null || s.isEmpty()) return EMPTY;
        EnumMap<BloodType, Double> m = new EnumMap<>(BloodType.class);
        BloodType attune = BloodType.RED;
        BloodForm form = BloodForm.LANCE;
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq), v = part.substring(eq + 1);
            if (k.equals("attune")) attune = BloodType.of(v);
            else if (k.equals("form")) form = BloodForm.of(v);
            else {
                BloodType t = BloodType.orNull(k);
                if (t == null) continue;
                try {
                    double d = Double.parseDouble(v);
                    if (Double.isFinite(d) && d > 0) m.put(t, d);
                } catch (NumberFormatException ignored) {
                    // a hand-edited stack: that blood is lost
                }
            }
        }
        return new Reservoir(m, attune, form);
    }
}
