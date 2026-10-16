package com.jams.relicforge.core.research;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Research (rf398): rolls a title from a deed. Two players doing the same thing get titles of the same theme with
 * different names and effects: the seed is the player's own with the deed's signature.
 */
public final class TitleRoller {
    private TitleRoller() {}

    /** A theme the player already holds a title of is this much less likely (out of 4). */
    static final int HELD_WEIGHT = 1;

    /**
     * @param held  themes the player already holds titles of
     * @param first a server First (R8A): the name starts "First" and it carries a second quirk
     * @return null when no theme fits
     */
    public static Title roll(Map<String, TitleTheme> themes, Deed d, Grade g, long seed, Set<String> held, boolean first, String deedText,
                             long day) {
        if (g == null || g.titleRank == null) return null;
        SeededRandom r = new SeededRandom(seed).fork("title:" + d.signature());
        Set<String> tags = d.allTags();
        List<TitleTheme> options = new ArrayList<>();
        for (TitleTheme t : themes.values()) if (t.fit(tags, d.verb()) > 0) options.add(t);
        TitleTheme theme = r.fork("theme").pickWeighted(options, t -> {
            int fit = t.fit(tags, d.verb());
            // A matched theme beats an "any" one by far; each extra matched tag counts.
            int w = t.weight() * (t.match().isEmpty() || !matchesAny(t, tags) ? 1 : 4 * fit);
            return held.contains(t.id()) ? Math.max(1, w * HELD_WEIGHT / 4) : w;
        });
        if (theme == null) return null;
        // An advancement deed's subject is a lang key: only names without a {subject} fit it.
        List<String> names = theme.names();
        if (d.subjectName().startsWith("research.relicforge.deed.")) {
            List<String> plain = new ArrayList<>();
            for (String n : names) if (!n.contains("{subject}")) plain.add(n);
            if (!plain.isEmpty()) names = plain;
        }
        String name = name(r.fork("name").pick(names), d.subjectName().startsWith("research.relicforge.deed.") ? "the Deed" : d.subjectName());
        if (first) name = "First " + strip(name);
        int boon = r.fork("boon").nextInt(theme.boons().size());
        List<Integer> quirks = new ArrayList<>();
        SeededRandom qr = r.fork("quirk");
        int want = first ? Math.min(2, theme.quirks().size()) : 1;
        while (quirks.size() < want) {
            int q = qr.nextInt(theme.quirks().size());
            if (!quirks.contains(q)) quirks.add(q);
        }
        String key = theme.id() + "#" + Long.toHexString(r.fork("key").nextLong() & 0xFFFFFFFFL);
        return new Title(key, theme.id(), name, boon, quirks, g.titleRank, first, d.signature(), deedText, day);
    }

    /**
     * A title of exactly {@code theme} (the test command's): rolled from a deed that fits it, with the theme's own match
     * tags and its first verb, so a theme that only answers some deeds still gives one.
     */
    public static Title of(TitleTheme theme, Grade g, long seed, String subjectName, int level, String deedText, long day) {
        Verb verb = theme.verbs().isEmpty() ? Verb.SLAY : theme.verbs().iterator().next();
        Deed d = new Deed(verb, "test:" + theme.id(), subjectName, g.at, level, level, Set.of(), Set.copyOf(theme.match()), 1, 1);
        return roll(Map.of(theme.id(), theme), d, g, seed, Set.of(), false, deedText, day);
    }

    private static boolean matchesAny(TitleTheme t, Set<String> tags) {
        for (String m : t.match()) if (tags.contains(m)) return true;
        return false;
    }

    /** A name template with its subject: "Bane of {subject}" with "a Hive Lord" is "Bane of Hive Lord". */
    static String name(String template, String subject) {
        return template.replace("{subject}", bare(subject));
    }

    /** "a Hive Lord" is "Hive Lord"; "the Custodian" is "Custodian". */
    static String bare(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        for (String a : new String[]{"a ", "an ", "the "}) if (l.startsWith(a)) return s.substring(a.length());
        return s;
    }

    /** "the Unarmoured" is "Unarmoured", for a First. */
    static String strip(String name) {
        return name.toLowerCase(Locale.ROOT).startsWith("the ") ? name.substring(4) : name;
    }

    /** The rank a title grows to when its deed is done again at {@code g}: never down, never past Mythic. */
    public static Rarity grown(Rarity now, Grade g) {
        if (g == null || g.titleRank == null) return now;
        return g.titleRank.ordinal() > now.ordinal() ? g.titleRank : now;
    }
}
