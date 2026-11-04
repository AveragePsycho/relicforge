package com.jams.relicforge.core.research;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Research (rf398): everything the Ledger knows of one player's research: their fund and what it owes them, how hot each
 * deed is, their Findings, their lines of inquiry and what their Findings have been about, and their titles and which
 * they wear. {@link #record} is the whole decision for one deed; the Minecraft side saves this and hands out what it
 * says.
 */
public final class Dossier {
    /** Findings kept, newest first. */
    public static final int KEPT = 100;
    /** Game ticks a worn-title slot waits after a swap (an in-game day). */
    public static final long SWAP_COOLDOWN = 24000;
    /** How many titles a slot count allows at most. */
    public static final int MAX_WORN = 3;

    public double fund = Double.NaN; // NaN: not yet set (a new dossier starts full); below 0 is a deficit (P13)
    public long fundAt;
    public double owed;
    public Set<String> owedTags = new LinkedHashSet<>();
    public final Map<String, Double> heat = new HashMap<>();
    public final Map<String, Long> heatAt = new HashMap<>();
    public final List<Finding> findings = new ArrayList<>();
    public final List<String> inquiries = new ArrayList<>();
    public final Map<String, Integer> history = new HashMap<>();
    public final List<Title> titles = new ArrayList<>();
    /** Title keys worn, slot by slot ("" for an empty slot); the first is shown after the name. */
    public final List<String> worn = new ArrayList<>();
    public final List<Long> swappedAt = new ArrayList<>();
    /** New Leaf, Deep Inkwell: the fund's size, times (set by the game side before each use; not saved). */
    public double fundScale = 1;

    /** How many titles a Renown rank may wear (R6A): one at unknown, two from trusted, three from storied. */
    public static int slots(int renownRank) {
        return renownRank >= SLOT_RANKS[2] ? 3 : renownRank >= SLOT_RANKS[1] ? 2 : 1;
    }

    /** New Leaf, Many Names: slots with {@code extra} more (the Echo's slot comes after the Renown ones). */
    public static int slots(int renownRank, int extra) {
        return slots(renownRank) + Math.max(0, extra);
    }

    /** The Renown rank each slot opens at (unknown, trusted, storied). */
    public static final int[] SLOT_RANKS = {0, 2, 4};

    /** What one deed came to. */
    public record Outcome(Notability.Score score, Grade grade, Grade bag, double owed, Title earned, Title grown, String closed,
                          String opened, Finding finding) {
        public boolean notable() {
            return grade != null;
        }
    }

    /** Sets up a new player's lines of inquiry (seeded from them alone) and fills their fund. */
    public void start(long playerSeed, int level, long now) {
        if (inquiries.isEmpty()) inquiries.addAll(Inquiry.first(playerSeed));
        if (Double.isNaN(fund)) {
            fund = Fund.capacity(level, fundScale);
            fundAt = now;
        }
    }

    public void refill(long now, int level) {
        if (Double.isNaN(fund)) {
            fund = Fund.capacity(level, fundScale);
        } else {
            fund = Fund.refilled(fund, now - fundAt, level, fundScale);
        }
        fundAt = now;
    }

    /** The lines of inquiry a deed lies on. */
    public List<String> onInquiry(Set<String> tags) {
        List<String> out = new ArrayList<>();
        for (String id : inquiries) {
            Inquiry i = Inquiry.byId(id);
            if (i != null && i.matches(tags)) out.add(id);
        }
        return out;
    }

    /**
     * Records a deed: scores it, pays it from the fund (owing the rest), may earn or grow a title, may close a line of
     * inquiry, and writes the Finding.
     *
     * @param themes    the title themes
     * @param firstFor  whether this signature has never been made on the server (asked only for Breakthrough and up)
     * @param deedText  the write-up, for the title's card
     */
    public Outcome record(Deed d, long now, long playerSeed, int renownRank, Map<String, TitleTheme> themes, Predicate<String> firstFor,
                          String deedText, long day, String place) {
        start(playerSeed, d.playerLevel(), now);
        refill(now, d.playerLevel());
        String sig = d.signature();
        double h = Novelty.cooled(heat.getOrDefault(sig, 0.0), now - heatAt.getOrDefault(sig, now));
        double novelty = Novelty.factor(h);
        heat.put(sig, h + 1);
        heatAt.put(sig, now);
        prune(now);
        Set<String> tags = d.allTags();
        List<String> lines = onInquiry(tags);
        Notability.Score s = Notability.score(d, novelty, !lines.isEmpty());
        Grade g = s.grade();
        if (g == null) return new Outcome(s, null, null, 0, null, null, null, null, null);

        Fund.Payment pay = Fund.pay(fund, s.total(), d.playerLevel(), fundScale);
        double cap = Fund.capacity(d.playerLevel(), fundScale);
        Grade bag;
        if (g.at > cap && fund >= 0) {
            // P13: a deed bigger than this player's fund could ever hold (a Legend below level ~55) pays its own grade's
            // bag now; the fund goes into deficit for it, at most one fund's worth below empty, and refills from there.
            // While it's in deficit, deeds pay the old way (nothing now, the rest owed), so it can't be done again at once.
            bag = g;
            fund = Math.max(-cap, fund - s.total());
            pay = new Fund.Payment(s.total(), 0);
        } else {
            fund -= pay.paid();
            if (pay.owed() > 0) {
                owed = Math.min(owed + pay.owed(), cap); // P13: debt capped at one fund's worth
                owedTags = new LinkedHashSet<>(d.tags());
            }
            bag = Grade.of(pay.paid());
        }
        for (String t : tags) history.merge(t, 1, Integer::sum);

        SeededRandom r = new SeededRandom(Seeds.combine(playerSeed, Seeds.combine(now, Seeds.ofString(sig))));
        Title earned = null, grown = null;
        Title held = null;
        for (Title t : titles) if (t.signature().equals(sig)) held = t;
        if (held != null) {
            Rarity to = TitleRoller.grown(held.rank(), g);
            if (to != held.rank()) {
                grown = held.withRank(to);
                titles.set(titles.indexOf(held), grown);
            }
        } else if (g.atLeast(Grade.FINDING) && (d.dangerous() || g.atLeast(Grade.DISCOVERY) || d.odd())
                && r.fork("chance").chance(Math.min(1, g.titleChance * (lines.isEmpty() ? 1 : 2)))) {
            boolean first = g.atLeast(Grade.BREAKTHROUGH) && firstFor.test(sig);
            Set<String> heldThemes = new HashSet<>();
            for (Title t : titles) heldThemes.add(t.theme());
            earned = TitleRoller.roll(themes, d, g, playerSeed, heldThemes, first, deedText, day);
            if (earned != null) {
                titles.add(earned);
                autoWear(earned.key(), renownRank);
            }
        }

        String closed = null, opened = null;
        if (!lines.isEmpty() && g.atLeast(Grade.DISCOVERY)) {
            closed = lines.get(0);
            Set<String> heldLines = new HashSet<>(inquiries);
            Inquiry next = Inquiry.roll(r.fork("inquiry"), heldLines, history, d.allTags().contains(com.jams.relicforge.core.archivist.PostDoc.TAG));
            int at = inquiries.indexOf(closed);
            if (next != null) {
                inquiries.set(at, next.id());
                opened = next.id();
            } else inquiries.remove(at);
        }
        List<String> qs = new ArrayList<>();
        for (Qualifier q : d.heaviest()) qs.add(q.id());
        String titleName = earned != null ? earned.name() : grown != null ? grown.name() : "";
        Finding f = new Finding(d.verb(), d.subjectName(), qs, g, s.total(), pay.paid(), day, place, !lines.isEmpty(), titleName);
        findings.add(0, f);
        while (findings.size() > KEPT) findings.remove(findings.size() - 1);
        return new Outcome(s, g, bag, pay.owed(), earned, grown, closed, opened, f);
    }

    /** Pays from what is owed if the fund now can: the grade of the bag it pays, or null. */
    public Grade payOwed(long now, int level) {
        refill(now, level);
        owed = Math.min(owed, Fund.capacity(level, fundScale)); // P13: older saves' debts capped too
        if (Fund.forgiven(owed)) {
            owed = 0;
            return null;
        }
        double chunk = Fund.owedNow(fund, owed, level, fundScale);
        if (chunk <= 0) return null;
        fund -= chunk;
        owed -= chunk;
        if (owed < Grade.NOTE.at) owed = 0;
        return Grade.of(chunk);
    }

    /** Drops heat that has cooled off, so the map doesn't grow without end. */
    private void prune(long now) {
        heat.entrySet().removeIf(e -> Novelty.cooled(e.getValue(), now - heatAt.getOrDefault(e.getKey(), now)) <= 0);
        heatAt.keySet().retainAll(heat.keySet());
    }

    public Title title(String key) {
        for (Title t : titles) if (t.key().equals(key)) return t;
        return null;
    }

    /** A new title goes into the first empty slot the player has. */
    private void autoWear(String key, int renownRank) {
        int slots = slots(renownRank);
        while (worn.size() < slots) {
            worn.add("");
            swappedAt.add(Long.MIN_VALUE);
        }
        for (int i = 0; i < slots; i++) {
            if (worn.get(i).isEmpty()) {
                worn.set(i, key);
                return;
            }
        }
    }

    /** Whether slot {@code i} may be changed now. */
    public boolean canSwap(int i, long now) {
        return i >= swappedAt.size() || swappedAt.get(i) == Long.MIN_VALUE || now - swappedAt.get(i) >= SWAP_COOLDOWN;
    }

    /**
     * Puts title {@code key} (or "" to empty it) in slot {@code i}. A title worn in another slot moves. False when the
     * slot isn't open to this rank, is cooling down, or the title isn't theirs.
     */
    public boolean wear(int i, String key, int renownRank, long now) {
        return wear(i, key, renownRank, 0, now);
    }

    /** {@link #wear(int, String, int, long)} with {@code extra} slots past the rank's (New Leaf, Many Names). */
    public boolean wear(int i, String key, int renownRank, int extra, long now) {
        if (i < 0 || i >= slots(renownRank, extra) || !canSwap(i, now)) return false;
        if (!key.isEmpty() && title(key) == null) return false;
        while (worn.size() <= i) {
            worn.add("");
            swappedAt.add(Long.MIN_VALUE);
        }
        if (worn.get(i).equals(key)) return true;
        int was = worn.indexOf(key);
        if (!key.isEmpty() && was >= 0) worn.set(was, "");
        worn.set(i, key);
        swappedAt.set(i, now);
        return true;
    }

    /** The titles worn now, in slot order, within what the rank allows. */
    public List<Title> wearing(int renownRank) {
        return wearing(renownRank, 0);
    }

    /** The titles worn now, with {@code extra} slots past the rank's (New Leaf, Many Names); an empty slot is skipped. */
    public List<Title> wearing(int renownRank, int extra) {
        List<Title> out = new ArrayList<>();
        for (int i = 0; i < Math.min(worn.size(), slots(renownRank, extra)); i++) {
            Title t = worn.get(i).isEmpty() ? null : title(worn.get(i));
            if (t != null) out.add(t);
        }
        return out;
    }

    /** The title shown after the name: the first worn, or null. */
    public Title shown(int renownRank) {
        List<Title> w = wearing(renownRank);
        return w.isEmpty() ? null : w.get(0);
    }
}
