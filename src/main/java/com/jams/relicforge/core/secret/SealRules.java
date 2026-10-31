package com.jams.relicforge.core.secret;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * How clues reach players and seals are answered in game (secrets step 6). Pure.
 *
 * <p><b>Carriers built so far.</b> Torn Pages (in chests), Backrooms notices (signage) and service bells (sound). A clue
 * rolled onto a carrier not built yet rides the nearest built one ({@link #inGame}) so every Fact can still be found;
 * as carriers are built they take their own clues back.
 *
 * <p><b>Answers.</b> A seal checks acts, never items. At a seal's site (its {@link Site}) a House Script panel takes a
 * Fact's whole line, glyph by glyph: any two of its clues show all of it (S5 A). A knock pattern is knocked on the site
 * instead: groups of knocks, the counts its line gives. A seal opens once every Fact it checks has been answered there.
 */
public final class SealRules {
    private SealRules() {}

    /** The carriers drawn in game now. */
    public static final Set<Carrier> BUILT = Set.of(Carrier.TORN_PAGE, Carrier.SIGNAGE, Carrier.SOUND);

    /** What a clue rides on in game: its own carrier if built, else the nearest one that is. */
    public static Carrier inGame(Carrier c) {
        if (BUILT.contains(c)) return c;
        return switch (c) {
            case LEDGER, BINDER, INDEX -> Carrier.TORN_PAGE;
            case FACSIMILE, MIMIC -> Carrier.SOUND;
            default -> Carrier.SIGNAGE;
        };
    }

    /** Where a seal is answered. */
    public enum Site {
        /** The Staff Lifts in the Lobby's walls. */
        STAFF_LIFT,
        /** The service lifts in the Lobby's walls and the Research Floor's testing wing door. */
        SERVICE_LIFT,
        /** The door with no handle (the Staff Lounge). */
        LOUNGE_DOOR,
        /** The Hive culture's release valve on the Containment gallery. */
        VALVE,
        /** Step 10: the world wall's stonework up under the build limit (the top of a stair pillar): the Sky Hatch. */
        HATCH,
        /** Step 10: a shut Breach Gate's frame: the Breach word. */
        BREACH_GATE,
        /** Step 10: a page of the Archivist's own journal, before Act 1: its name. */
        JOURNAL,
        /** Step 10: a Forge Anvil, struck: a canon recipe. */
        ANVIL,
        /** Step 10: a specimen case in the Annex's Index: the author. */
        INDEX
    }

    /** Where a seal is answered, or null for one with no site built yet (it can't open yet). */
    @Nullable
    public static Site site(SealKind k) {
        return switch (k) {
            case RESEARCH_DOOR -> Site.STAFF_LIFT;
            case OFF_PLAN_DOOR -> Site.SERVICE_LIFT;
            case STAFF_LOUNGE -> Site.LOUNGE_DOOR;
            case HIVE_CELL -> Site.VALVE;
            case SKY_HATCH -> Site.HATCH;
            case BREACH_WORD -> Site.BREACH_GATE;
            case ARCHIVIST_NAME -> Site.JOURNAL;
            case CANON_RECIPE -> Site.ANVIL;
            case THE_AUTHOR -> Site.INDEX;
            default -> null;
        };
    }

    /**
     * Whether a clue can be placed now: not behind a shut seal. A clue behind a seal with no site yet is placed as if it
     * weren't (that seal can't open, and the clue mustn't wait on it forever).
     */
    public static boolean reachable(SecretWeb w, SecretWeb.Clue c, Set<Integer> open) {
        if (c.behind() < 0 || open.contains(c.behind())) return true;
        return site(w.seals.get(c.behind()).kind()) == null;
    }

    /**
     * Whether a Fact is answered by knocking rather than on the panel. A forging rhythm is struck on the anvil the same
     * way: a group of one is a light blow, two a middling one, three a heavy one.
     */
    public static boolean knocked(FactKind k) {
        return k == FactKind.KNOCK_PATTERN || k == FactKind.FORGE_SEQUENCE;
    }

    /** A Fact's line as the panel wants it: its glyphs, in order. */
    public static int[] answer(SecretWeb w, SecretWeb.Fact f) {
        int[] out = new int[f.line().length];
        for (int i = 0; i < out.length; i++) out[i] = FactKind.glyph(w.script, f.line()[i]);
        return out;
    }

    /** A knock pattern's groups (the counts after the KNOCK word), or a forging rhythm's blows. */
    public static int[] knocks(SecretWeb.Fact f) {
        List<Integer> out = new ArrayList<>();
        for (int t : f.line()) {
            if (FactKind.raw(t)) continue;
            Word w = Word.values()[t];
            if (w.ordinal() <= Word.NINE.ordinal()) out.add(w.ordinal());
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Ticks of quiet that end one group of knocks; that end the whole pattern. */
    public static final int GROUP_GAP = 14, PATTERN_END = 50;

    /** Knock times (ticks) grouped: a gap of {@link #GROUP_GAP} or more starts a new group. Returns each group's count. */
    public static int[] group(List<Long> times) {
        List<Integer> out = new ArrayList<>();
        long last = Long.MIN_VALUE;
        for (long t : times) {
            if (out.isEmpty() || t - last >= GROUP_GAP) out.add(1);
            else out.set(out.size() - 1, out.get(out.size() - 1) + 1);
            last = t;
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * The Fact of the seals answered at {@code site} that {@code entered} answers (a panel line, or with {@code knocked}
     * a knock pattern's groups), not yet answered; -1 for none.
     */
    public static int match(SecretWeb w, Site site, int[] entered, boolean knocked, Set<Integer> answered, Set<Integer> open) {
        for (SecretWeb.Seal s : w.seals) {
            if (site(s.kind()) != site || open.contains(s.id())) continue;
            for (int f : s.facts()) {
                SecretWeb.Fact fact = w.facts.get(f);
                if (answered.contains(f) || knocked(fact.kind()) != knocked) continue;
                int[] want = knocked ? knocks(fact) : answer(w, fact);
                if (java.util.Arrays.equals(want, entered)) return f;
            }
        }
        return -1;
    }

    /** Whether every Fact a seal checks is answered. */
    public static boolean complete(SecretWeb.Seal s, Set<Integer> answered) {
        for (int f : s.facts()) if (!answered.contains(f)) return false;
        return true;
    }

    /** The shut seals answered at {@code site} (an unopened site shows one lamp per Fact of these). */
    public static List<SecretWeb.Seal> at(SecretWeb w, Site site, Set<Integer> open) {
        List<SecretWeb.Seal> out = new ArrayList<>();
        for (SecretWeb.Seal s : w.seals) if (site(s.kind()) == site && !open.contains(s.id())) out.add(s);
        return out;
    }

    /** Where a placed clue goes when its seal's behind the Research Floor's or the Off-Plan's door. */
    public static final String RESEARCH_FLOOR = "research_floor", OFF_PLAN = "off_plan";

    /**
     * Where a clue set into the world belongs: behind the Staff Lift's seal, on the Research Floor; behind the service
     * lift's, on an Off-Plan floor; otherwise the Backrooms level its Fact's line names first, if it names one; null for
     * anywhere in the Backrooms.
     */
    @Nullable
    public static String home(SecretWeb w, SecretWeb.Clue c) {
        if (c.behind() >= 0) {
            SealKind k = w.seals.get(c.behind()).kind();
            if (k == SealKind.RESEARCH_DOOR) return RESEARCH_FLOOR;
            if (k == SealKind.OFF_PLAN_DOOR) return OFF_PLAN;
        }
        for (int t : w.facts.get(c.fact()).line()) {
            if (FactKind.raw(t)) continue;
            int o = t - Word.LOBBY.ordinal();
            if (o >= 0 && o < Word.LEVEL_IDS.length) return Word.LEVEL_IDS[o];
        }
        return null;
    }

    /** Whether a clue is set into the world (a notice or a bell) rather than turning up in a chest. */
    public static boolean placed(SecretWeb.Clue c) {
        return inGame(c.carrier()) != Carrier.TORN_PAGE;
    }
}
