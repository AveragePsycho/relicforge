package com.jams.relicforge.core.signature;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Plain-language lines for a signature, as translation keys ({@code signature.relicforge.*}) with
 * their arguments already formatted, so tooltips and the guide say what it does with real numbers.
 */
public final class SignatureText {
    private SignatureText() {}

    public record Line(String key, List<Object> args) {
        static Line of(String key, Object... args) {
            return new Line("signature.relicforge." + key, List.of(args));
        }

        /** A rite's line (rf58): key under {@code rite.relicforge.}. */
        public static Line rite(String key, Object... args) {
            return new Line("rite.relicforge." + key, List.of(args));
        }
    }

    /**
     * @param refDamage the relic's damage per hit (for rot, shatter, reap, siphon and nova numbers)
     */
    public static List<Line> explain(Signature s, double refDamage) {
        List<Line> out = new ArrayList<>();
        if (s.riteOnly()) {
            // A lone rite (rf61): its own lines are the whole story.
            com.jams.relicforge.core.rite.Rites.get(s.rite().kind())
                    .ifPresent(k -> out.addAll(k.explain(s.rite(), s.name(), refDamage)));
            return out;
        }
        out.add(Line.of(s.side().id() + ".gain." + s.trigger(), s.name(), s.maxStacks()));
        for (Signature.Facet f : s.facets()) {
            String v = switch (f.kind()) {
                case "rot" -> whole(f.atFull() * refDamage);
                default -> percent(f.atFull());
            };
            out.add(Line.of("facet." + f.kind(), v));
        }
        if (!s.scaling().equals(SignatureParts.STEADY)) out.add(Line.of("scaling." + s.scaling()));
        if (s.hasConsume()) {
            double p = s.consumePower();
            String v = switch (s.consume()) {
                case "shatter", "reap", "siphon", "nova" -> whole(p * refDamage);
                case "seize" -> String.format(Locale.ROOT, "%.1f", p);
                default -> percent(p);
            };
            out.add(Line.of("consume." + s.consume(), v));
        }
        out.add(Line.of("decay." + s.decay(), String.format(Locale.ROOT, "%.0f", s.durationTicks() / 20.0)));
        if (!s.twist().isEmpty()) out.add(Line.of(s.side().id() + ".twist." + s.twist()));
        if (s.hasRite()) {
            com.jams.relicforge.core.rite.Rites.get(s.rite().kind())
                    .ifPresent(k -> out.addAll(k.explain(s.rite(), s.name(), refDamage)));
        }
        return out;
    }

    public static String percent(double share) {
        double p = share * 100;
        return (p < 10 && Math.abs(p - Math.round(p)) > 0.05 ? String.format(Locale.ROOT, "%.1f", p)
                : String.format(Locale.ROOT, "%.0f", p)) + "%";
    }

    private static String whole(double v) {
        return String.format(Locale.ROOT, "%.0f", v);
    }
}
