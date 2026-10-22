package com.jams.relicforge.core.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingSheet.Line;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactNames;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.element.ElementBook;

import java.util.Locale;
import java.util.function.Function;

/**
 * The words the writing screen uses, from a lang table: the game passes its translations, the offline preview the
 * en_us file. Entries go by the lang keys their tooltips use, falling back to a prettied id as the tooltips do.
 */
public class WritingWords implements WritingView.Words {
    private final Function<String, String> lang;
    private final ArtifactPool artifacts;

    /** @param lang a key's text with "%s" left in, or null when it has none */
    public WritingWords(Function<String, String> lang, ArtifactPool artifacts) {
        this.lang = lang;
        this.artifacts = artifacts;
    }

    @Override
    public String text(String key, Object... args) {
        String v = lang.apply(key);
        if (v == null) v = key;
        for (Object a : args) v = v.replaceFirst("%s", java.util.regex.Matcher.quoteReplacement(String.valueOf(a)));
        return v.replace("%%", "%");
    }

    private String or(String key, String fallback) {
        String v = lang.apply(key);
        return v == null ? fallback : v;
    }

    @Override
    public String label(Line line) {
        String t = line.topic().name().toLowerCase(Locale.ROOT);
        return switch (line.topic()) {
            case ROLE -> text(line.slot() == 0 ? "writing.relicforge.line.role" : "writing.relicforge.line.second_role");
            case PAYLOAD, MOTIF, MODIFIER, AFFIX, ALLOY -> text("writing.relicforge.line." + t + "_n", line.slot() + 1);
            // rf490: units of the base metal, or of an alloyed material, by name.
            case UNITS -> text("writing.relicforge.line.units", or("artifact.relicforge.material." + line.detail().replace(':', '.'), pretty(line.detail())));
            // A relic's elements are numbered slots; an artifact has its one.
            case ELEMENT -> line.id().contains(":") ? text("writing.relicforge.line.element_n", line.slot() + 1) : text("writing.relicforge.line.element");
            case SHIFT -> text("writing.relicforge.line.shift", line.detail());
            case ROLL -> {
                String[] parts = line.detail().split("\\|");
                yield text(parts.length > 1 && parts[1].equals("material") ? "writing.relicforge.line.roll_material" : "writing.relicforge.line.roll",
                        statName(parts[0]));
            }
            default -> text("writing.relicforge.line." + t);
        };
    }

    @Override
    public String option(Line line, String value) {
        return switch (line.topic()) {
            case RANK -> or("rarity.relicforge." + value, pretty(value));
            case ROLE -> or("relicforge.role." + value, pretty(value));
            case DELIVERY, FORM, TRIGGER, BOON, PAYLOAD, MOTIF, MODIFIER -> entry(line.topic().name().toLowerCase(Locale.ROOT), value);
            case ELEMENT -> line.id().startsWith(ArtifactWriting.ELEMENT) && !line.id().contains(":")
                    ? elementName(value) : entry("element", value);
            case SHIFT -> {
                if (value.startsWith(RelicWriting.MOTIF + ":")) yield text("writing.relicforge.gains", entry("motif", value.substring(6)));
                if (value.startsWith(RelicWriting.MODIFIER + ":")) yield text("writing.relicforge.gains", entry("modifier", value.substring(9)));
                yield or("mutation.relicforge." + value, pretty(value));
            }
            case CALAMITY -> or("calamity.relicforge." + value, pretty(value));
            case BARGAIN -> or("bargain.relicforge." + value, pretty(value));
            case KIND -> or("artifact.relicforge.kind." + value, pretty(value));
            case BASE -> artifacts.base(value).map(b -> b.words().isEmpty() ? pretty(value) : b.words().get(0)).orElse(pretty(value));
            case MATERIAL, ALLOY -> or("artifact.relicforge.material." + value.replace(':', '.'), pretty(value));
            case QUALITY -> or("artifact.relicforge.quality." + value, pretty(value));
            case AFFIX -> affix(value);
            default -> value;
        };
    }

    @Override
    public String number(Line line, double value) {
        if (line.topic() == WritingSheet.Topic.UNITS) return String.valueOf(Math.round(value));
        if (line.topic() == WritingSheet.Topic.POTENCY) {
            String v = String.format(Locale.ROOT, "%.2f", value);
            return value >= line.max() - 1e-9 ? text("writing.relicforge.at_top", v) : v;
        }
        return Math.round(value * 100) + "%";
    }

    private String entry(String axis, String id) {
        String fallback = axis.equals("element") ? ElementBook.name(id) : pretty(id);
        return or("relicforge." + axis + "." + id, fallback);
    }

    private String elementName(String id) {
        return or("relicforge.element." + id, ElementBook.name(id));
    }

    private String statName(String stat) {
        String v = lang.apply("attribute.name.relicforge." + stat);
        return v != null ? v : or("stat.relicforge." + stat, pretty(stat));
    }

    /** An affix by its prefix or suffix ("Spirited", "of Hindering"), and the element it names for itself, if any. */
    private String affix(String value) {
        String id = ArtifactWriting.affixId(value);
        String element = value.contains("@") ? value.substring(value.indexOf('@') + 1) : "";
        ArtifactAffix a = artifacts.affix(id).orElse(null);
        String word = a == null ? pretty(id) : !a.prefix().isEmpty() ? ArtifactNames.fill(a.prefix(), element)
                : !a.suffix().isEmpty() ? ArtifactNames.fill(a.suffix(), element) : pretty(id);
        return element.isEmpty() ? word : word + " (" + elementName(element) + ")";
    }

    public static String pretty(String id) {
        StringBuilder sb = new StringBuilder();
        for (String word : id.replace(':', '_').split("_")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }
}
