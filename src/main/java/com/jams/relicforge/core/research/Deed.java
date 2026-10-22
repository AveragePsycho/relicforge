package com.jams.relicforge.core.research;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Research (rf398): something a player did, and everything about how. Made on the server at the moment it happened
 * (the snapshot), scored by {@link Notability}.
 *
 * @param subject     what it was done to or in, by id ("minecraft:warden", "relicforge:hegemon", "backrooms:pool_rooms")
 * @param subjectName what the write-up calls it ("a Warden"), already in words
 * @param base        how big a thing it is at all (a zombie 1, a Hive Lord 30, a Hegemon 120)
 * @param targetLevel the level of what was beaten (mob scaling, strain), or -1 when that means nothing
 * @param playerLevel the doer's Assimilation level
 * @param tags        where and what: "backrooms", "blight", "undead", "boss", "element:fire"... (inquiries and title
 *                    themes match these and the qualifiers' tags)
 * @param party       how many shared it (1 alone); the score is split between them
 * @param legitimacy  0..1: the chunk budget's share for kills, 0 for a spawner's mobs
 * @param gap         a player killed in the Backrooms: their Standing minus the doer's (core.pvp.Standing), which sets
 *                    the threat in place of the levels; NaN for anything else
 */
public record Deed(Verb verb, String subject, String subjectName, double base, int targetLevel, int playerLevel,
                   Set<Qualifier> qualifiers, Set<String> tags, int party, double legitimacy, double gap) {
    public Deed(Verb verb, String subject, String subjectName, double base, int targetLevel, int playerLevel,
                Set<Qualifier> qualifiers, Set<String> tags, int party, double legitimacy) {
        this(verb, subject, subjectName, base, targetLevel, playerLevel, qualifiers, tags, party, legitimacy, Double.NaN);
    }

    public Deed {
        Objects.requireNonNull(verb);
        subject = Objects.requireNonNullElse(subject, "");
        subjectName = Objects.requireNonNullElse(subjectName, subject);
        qualifiers = qualifiers.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(qualifiers));
        tags = Set.copyOf(tags);
        party = Math.max(1, party);
        legitimacy = Math.max(0, Math.min(1, legitimacy));
    }

    /** Every tag it carries: its own and its qualifiers'. */
    public Set<String> allTags() {
        Set<String> out = new LinkedHashSet<>(tags);
        for (Qualifier q : qualifiers) out.add(q.tag);
        return out;
    }

    /** Its qualifiers, heaviest first (ties by order). */
    public List<Qualifier> heaviest() {
        List<Qualifier> qs = new ArrayList<>(qualifiers);
        qs.sort(Comparator.comparingDouble((Qualifier q) -> -q.weight).thenComparing(Enum::ordinal));
        return qs;
    }

    /**
     * What makes it the same deed again: verb, subject and its two heaviest qualifiers. Doing it harder (more or other
     * qualifiers) is a new signature, so pushing yourself keeps paying.
     */
    public String signature() {
        StringBuilder s = new StringBuilder(verb.id()).append('|').append(subject);
        // Backrooms PvP: each victim is one signature however it was done, so killing the same player again halves.
        if (verb == Verb.SLAY_PLAYER) return s.toString();
        List<Qualifier> h = heaviest();
        List<String> top = new ArrayList<>();
        for (int i = 0; i < Math.min(2, h.size()); i++) top.add(h.get(i).id());
        top.sort(null);
        for (String t : top) s.append('|').append(t);
        return s.toString();
    }

    public Deed withQualifier(Qualifier q) {
        Set<Qualifier> qs = qualifiers.isEmpty() ? EnumSet.noneOf(Qualifier.class) : EnumSet.copyOf(qualifiers);
        qs.add(q);
        return new Deed(verb, subject, subjectName, base, targetLevel, playerLevel, qs, tags, party, legitimacy, gap);
    }

    /** The same deed with more tags (rf423: what a cured world adds). */
    public Deed withTags(Set<String> more) {
        if (more.isEmpty()) return this;
        Set<String> t = new LinkedHashSet<>(tags);
        t.addAll(more);
        return new Deed(verb, subject, subjectName, base, targetLevel, playerLevel, qualifiers, t, party, legitimacy, gap);
    }

    public Deed withLegitimacy(double l) {
        return new Deed(verb, subject, subjectName, base, targetLevel, playerLevel, qualifiers, tags, party, l, gap);
    }

    public Deed withParty(int n) {
        return new Deed(verb, subject, subjectName, base, targetLevel, playerLevel, qualifiers, tags, n, legitimacy, gap);
    }

    /** Two or more Body qualifiers, or something far above you. */
    public boolean dangerous() {
        int body = 0;
        for (Qualifier q : qualifiers) if (q.group == Qualifier.Group.BODY) body++;
        return body >= 2 || threat() >= 2;
    }

    /** How outmatched the doer was: the levels' threat, or for a player the Standing gap's (core.pvp.PvpRules). */
    public double threat() {
        return Double.isNaN(gap) ? Notability.threat(targetLevel, playerLevel) : com.jams.relicforge.core.pvp.PvpRules.disparity(gap);
    }

    /** Ended in an odd way, or done with an odd tool. */
    public boolean odd() {
        for (Qualifier q : qualifiers) if (q.group == Qualifier.Group.MANNER || q == Qualifier.ODD_TOOL) return true;
        return false;
    }
}
