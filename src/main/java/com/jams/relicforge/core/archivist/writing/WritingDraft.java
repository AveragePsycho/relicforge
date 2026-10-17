package com.jams.relicforge.core.archivist.writing;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What a player has written so far with Original Ink or Vellum (the Archivist finale, section 8): one value per line of
 * the writing, by the line's id ("rank", "payload:1", "roll:affix:0:1", "name"...). Plain strings, so the screen, the
 * packet and the server all hold the same thing; {@link RelicWriting} and {@link ArtifactWriting} read it, drop whatever
 * no longer fits and say what each line may take.
 *
 * @param kind   a relic (Ink) or an artifact (Vellum)
 * @param seed   the written piece's seed, dealt by the server when the writing opens (its signature candidates and
 *               the numbers a calamity composes from follow it)
 * @param values line id to value; a missing or "" value is nothing chosen yet
 */
public record WritingDraft(Kind kind, long seed, Map<String, String> values) {
    public enum Kind {
        RELIC, ARTIFACT;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** The most lines a draft may carry, and the longest value (a name), so a packet can't be made huge. */
    public static final int MAX_LINES = 96, MAX_VALUE = 64;

    public WritingDraft {
        Objects.requireNonNull(kind);
        LinkedHashMap<String, String> copy = new LinkedHashMap<>();
        if (values != null) {
            for (Map.Entry<String, String> e : values.entrySet()) {
                if (copy.size() >= MAX_LINES) break;
                String v = e.getValue() == null ? "" : e.getValue();
                if (e.getKey() == null || e.getKey().isEmpty() || v.isEmpty()) continue;
                copy.put(e.getKey(), v.length() > MAX_VALUE ? v.substring(0, MAX_VALUE) : v);
            }
        }
        values = java.util.Collections.unmodifiableMap(copy);
    }

    public static WritingDraft blank(Kind kind, long seed) {
        return new WritingDraft(kind, seed, Map.of());
    }

    public String get(String line) {
        return values.getOrDefault(line, "");
    }

    /** The value of a numeric line, or {@code fallback} if it has none (or none that reads). */
    public double number(String line, double fallback) {
        try {
            String v = values.get(line);
            return v == null ? fallback : Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** The same draft with {@code line} set to {@code value} ("" clears it). */
    public WritingDraft with(String line, String value) {
        LinkedHashMap<String, String> next = new LinkedHashMap<>(values);
        if (value == null || value.isEmpty()) next.remove(line);
        else next.put(line, value);
        return new WritingDraft(kind, seed, next);
    }

    public WritingDraft with(String line, double value) {
        return with(line, format(value));
    }

    /** Numbers as the draft holds them: three places, no locale. */
    public static String format(double v) {
        return String.format(java.util.Locale.ROOT, "%.3f", v);
    }
}
