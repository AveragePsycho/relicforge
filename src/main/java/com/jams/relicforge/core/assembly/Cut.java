package com.jams.relicforge.core.assembly;

/**
 * Assemblies: one rune cut into a component's groove at the Inlay Bench, with how well it was drawn (RuneScript's
 * strength: 1.25 over-inscribed, about 0.7-1 right, {@code 0.1} broken). A broken rune barely holds and shows as a
 * ragged groove on the model.
 */
public record Cut(String rune, double strength) {
    public Cut {
        rune = rune == null ? "" : rune;
        strength = Math.max(0, Math.min(1.25, strength));
    }

    public boolean broken() {
        return strength <= 0.1 + 1e-9;
    }

    /** "rune*strength". */
    public String encode() {
        return rune + "*" + Math.round(strength * 100) / 100.0;
    }

    public static Cut decode(String s) {
        if (s == null || s.isEmpty()) return null;
        int i = s.indexOf('*');
        try {
            return i < 0 ? new Cut(s, 1) : new Cut(s.substring(0, i), Double.parseDouble(s.substring(i + 1)));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
