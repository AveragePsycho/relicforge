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
    public static final Set<Carrier> BUILT = java.util.EnumSet.allOf(Carrier.class);   // the carriers pass (rf653-654): every one

    /** What a clue rides on in game: its own carrier if built, else the nearest one that is. */
    public static Carrier inGame(Carrier c) {
        if (BUILT.contains(c)) return c;
        return switch (c) {
            case LEDGER, BINDER, INDEX -> Carrier.TORN_PAGE;
            case FACSIMILE -> Carrier.SOUND;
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
        INDEX,
        /** A Department Head's portrait, hung in its own level: its weakness. */
        HEAD,
        /** A wall in one level that is thin (knocked at its hour): a thin place. */
        THIN,
        /** A Bellows Furnace, crouched at: a named alloy. */
        FURNACE,
        /** An Athanor, crouched at: a hidden brew. */
        ATHANOR,
        /** An Inscription Table, crouched at: the unwritten glyphs. */
        TABLE,
        /** The Withheld Index (core.withheld.Suite): each Vault's door. */
        VAULT_DOME, VAULT_RENOVATION, VAULT_BLIND_MAIN, VAULT_KNOT, VAULT_BATHYSPHERE, VAULT_LINE, VAULT_CELL_ZERO, VAULT_DRAWER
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
            case HEAD_WEAKNESS -> Site.HEAD;
            case THIN_PLACE -> Site.THIN;
            case NAMED_ALLOY -> Site.FURNACE;
            case HIDDEN_BREW -> Site.ATHANOR;
            case UNWRITTEN_GLYPHS -> Site.TABLE;
            case VAULT_DOME -> Site.VAULT_DOME;
            case VAULT_RENOVATION -> Site.VAULT_RENOVATION;
            case VAULT_BLIND_MAIN -> Site.VAULT_BLIND_MAIN;
            case VAULT_KNOT -> Site.VAULT_KNOT;
            case VAULT_BATHYSPHERE -> Site.VAULT_BATHYSPHERE;
            case VAULT_LINE -> Site.VAULT_LINE;
            case VAULT_CELL_ZERO -> Site.VAULT_CELL_ZERO;
            case VAULT_DRAWER -> Site.VAULT_DRAWER;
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

    /** Whether a Fact is keyed on a panel (not done out in the world, not knocked). */
    public static boolean typed(FactKind k) {
        return !knocked(k) && !ActRules.act(k);
    }

    /**
     * The audit (rf675): the part of a keyed Fact's line that is its answer, the rest saying where to look ("in the Hotel,
     * door ...") or being words round it. {first index, end index} into the line. Never under {@link #MIN_KEYED} glyphs,
     * so no answer falls to trying every key.
     */
    public static int[] answerSpan(FactKind k, int length) {
        return switch (k) {
            case REGION_CODE -> new int[] {1, length};             // level, then the code
            case ROOM_NUMBER, COUNT -> new int[] {2, length};      // level, DOOR, then the digits
            case MISSING_FLOOR -> new int[] {1, 3};                // level, FLOOR and the digit, NOT OPEN
            case LIFT_CALL -> new int[] {1, length};               // level, then UP/DOWN and the floors
            case STAR_LINE -> new int[] {0, Math.max(0, length - 1)};   // the digits, then the hour to look
            case SHADOW -> new int[] {Math.max(0, length - 2), length}; // hour, way, then WALL and the glyph
            default -> new int[] {0, length};                      // names and words: all of it
        };
    }

    public static final int MIN_KEYED = 2;

    /** A keyed Fact's answer as the panel takes it: only the glyphs of {@link #answerSpan}. */
    public static int[] keyed(SecretWeb w, SecretWeb.Fact f) {
        int[] all = answer(w, f), span = answerSpan(f.kind(), all.length);
        return java.util.Arrays.copyOfRange(all, span[0], span[1]);
    }

    /** Whether any Fact still wanted at {@code site} is keyed (else its panel is lamps only). */
    public static boolean keys(SecretWeb w, Site site, Set<Integer> answered, Set<Integer> open) {
        for (SecretWeb.Seal s : at(w, site, open))
            for (int f : s.facts()) if (!answered.contains(f) && typed(w.facts.get(f).kind())) return true;
        return false;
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
                // The tactile pass: a Fact that says to do something is only answered by doing it (ActRules).
                if (answered.contains(f) || knocked(fact.kind()) != knocked || ActRules.act(fact.kind())) continue;
                if (knocked ? java.util.Arrays.equals(knocks(fact), entered)
                        : java.util.Arrays.equals(answer(w, fact), entered) || java.util.Arrays.equals(keyed(w, fact), entered)) return f;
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

    /**
     * The Backrooms level a placed site (a Head's portrait, a thin wall) stands in: the level its {@code prefer} Fact names,
     * else the first level any of its Facts names, else the Lobby.
     */
    public static String siteLevel(SecretWeb w, SecretWeb.Seal s, FactKind prefer) {
        String any = null;
        for (int f : s.facts()) {
            SecretWeb.Fact fact = w.facts.get(f);
            String l = level(fact);
            if (l == null) continue;
            if (fact.kind() == prefer) return l;
            if (any == null) any = l;
        }
        return any != null ? any : Word.LEVEL_IDS[0];
    }

    /** The first Backrooms level a Fact's line names, or null. */
    @Nullable
    public static String level(SecretWeb.Fact f) {
        for (int t : f.line()) {
            if (FactKind.raw(t)) continue;
            int o = t - Word.LOBBY.ordinal();
            if (o >= 0 && o < Word.LEVEL_IDS.length) return Word.LEVEL_IDS[o];
        }
        return null;
    }

    /** A Head's weakness: the level of the Head, which of its room moves (by index in name order) leaves it open, for how long. */
    /**
     * {@code not} (audit Q1 A): the tell said NOT, so every move but that one leaves the Head open, each for half as
     * long ({@link #opens}).
     */
    public record Weakness(String level, int move, int seconds, boolean not) {
        /** Whether landing move {@code landed} (of {@code moves}) leaves it open, and for how many seconds (0: not). */
        public int opens(int landed, int moves) {
            if (moves <= 0) return 0;
            boolean named = Math.floorMod(move, moves) == landed;
            if (!not) return named ? seconds : 0;
            return named ? 0 : Math.max(1, seconds / 2);
        }
    }

    /** What a weakness seal lays bare, from its HEAD_TELL Fact (the move's digit, then the open time's). */
    public static Weakness weakness(SecretWeb w, SecretWeb.Seal s) {
        String level = siteLevel(w, s, FactKind.HEAD_TELL);
        for (int f : s.facts()) {
            SecretWeb.Fact fact = w.facts.get(f);
            if (fact.kind() != FactKind.HEAD_TELL) continue;
            int[] l = fact.line();
            return new Weakness(level, Word.values()[l[1]].ordinal(), 2 + Word.values()[l[3]].ordinal(), l[2] == Word.NOT.ordinal());
        }
        return new Weakness(level, 0, 3, false);
    }

    /** Extra damage a Head takes while open. */
    public static final float OPEN_DAMAGE = 1.75f;

    /** The time of day (0 dawn .. 3 midnight) a thin place's wall is thin, from its THIN_WALL Fact; -1 for any time. */
    public static int thinHour(SecretWeb w, SecretWeb.Seal s) {
        for (int f : s.facts()) {
            SecretWeb.Fact fact = w.facts.get(f);
            if (fact.kind() != FactKind.THIN_WALL) continue;
            return fact.line()[3] - Word.DAWN.ordinal();
        }
        return -1;
    }

    /** The time of day (0 dawn .. 3 midnight) a day time (0-23999) falls in: dawn 0-6000 round sunrise, and so on. */
    public static int timeOfDay(long dayTime) {
        long t = Math.floorMod(dayTime + 1000, 24000);   // dawn from 23000
        return (int) (t / 6000);
    }

    /** Whether a clue is set into the world (a notice or a bell) rather than turning up in a chest. */
    /** The time of day (0 dawn .. 3 midnight) a clue that keeps hours shows at: its Fact's own time word, else one of its own. */
    public static int clueHour(SecretWeb w, SecretWeb.Clue c) {
        for (int t : w.facts.get(c.fact()).line()) {
            if (FactKind.raw(t)) continue;
            int o = t - Word.DAWN.ordinal();
            if (o >= 0 && o < 4) return o;
        }
        return Math.floorMod(c.id() * 7 + 3, 4);
    }

    /** Carriers set into a wall or floor near players by the placing pass. */
    public static final Set<Carrier> PLACED = Set.of(Carrier.SIGNAGE, Carrier.SOUND, Carrier.PLAQUE, Carrier.WRIT_WALL, Carrier.LIGHT, Carrier.MIMIC);

    /** Whether a clue is set into the world by the placing pass (the rest ride pages, Facsimiles, the sky, books). */
    public static boolean placed(SecretWeb.Clue c) {
        return PLACED.contains(inGame(c.carrier()));
    }

    /** Whether a clue turns up on a Torn Page. */
    public static boolean paged(SecretWeb.Clue c) {
        return inGame(c.carrier()) == Carrier.TORN_PAGE;
    }
}
