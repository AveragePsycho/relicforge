package com.jams.relicforge.core.rune;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every kind of rune the runtime can carry out (rf85), like core.compose.Primitives for payloads. A
 * rune (a datapack entry, {@link RuneDef}) names one of these as its type and may change its numbers;
 * new runes need no code unless they need a new type. Parameters in brackets, with defaults.
 *
 * <pre>
 * WHEN (triggers; any of them fires the array, or all with "and")
 *   ward      [radius 3]      a creature the array would pick comes within radius
 *   tripwire  [length 8]      a creature crosses the line straight out from the face
 *   pressure  []              something stands on the carved block
 *   sight     [range 16]      a creature the array would pick is in plain sight of the face
 *   pulse     [seconds 2]     on its own, every so often
 *   signal    []              another of its carver's arrays signals it (within 8 blocks)
 *   struck    []              the carved block is hit, by a blow or a projectile
 *   powered   []              the carved block gains redstone power
 *   stocked   []              the container it's carved on holds something
 *   ripe      [radius 4]      a crop within radius is fully grown
 *   and       []              (logic) every trigger must hold at once
 *   not       []              (logic) the next trigger counts when it does NOT hold
 *   wounded   [share 0.4]     (seals only) the bearer falls below this share of their health
 *   cast      []              (seals only) the bearer casts a relic
 *   burning   []              (seals only) the bearer catches fire
 *   hit       []              (worn and flesh arrays only) the bearer lands a blow
 *   measure   [level 8]       what the face meets (the container in front, else its own module or container)
 *                             reads below level, of 15 as a comparator reads it ("not" first: at level or above)
 *   (worn and flesh arrays also take wounded, cast and burning; never a block's triggers. See BodyRunes.)
 * WHO (selectors; never the carver, their allies or their thralls)
 *   enemies   []   monsters, and players only where PvP is on      monsters []   players []   animals []
 *   undead    []   items [] (item entities, for machines)
 *   filter    []   (ports only) items like those in the item frames hung on the carved block
 *   appraise  []   (ports only) gear that hits the mark framed on the carved block, at the bar set on its Works page
 *   cull      []   (ports only) gear that misses that mark (and anything that isn't gear): Appraise's other half
 *   nearest   []   weakest []   strongest []   all [max 6]           how many, and which, it picks
 * WHAT (actions, all of them each firing)
 *   emit      [share 1]       the focus relic's hit (payloads, damage, stacks) lands on each target
 *   bolt      [share 1]       the focus's projectile flies from the face at each target (a turret)
 *   spike     [share 0.8]     a spike of the focus's element bursts up under each target
 *   sustain   [seconds 3, share 1]  the focus's channel or toggle is held on each target, pulsing as its bearer's would
 *                             (a beam stays on); paid for every second held, and the array waits out the hold and its lockout
 *   snare     [seconds 3]     each target is rooted        slow [seconds 4]   each target is slowed
 *   pull      [strength 1]    push [strength 1]
 *   signal    []              sends a signal to the carver's nearest 4 listening arrays within 8 blocks (heard next tick)
 *   pulse_out [ticks 10]      the carved block gives redstone power for a moment
 *   latch     []              the carved block's redstone power flips on or off
 *   shove     [distance 1]    the block in front of the face slides away from it (a piston)
 *   ferry     [count 16]      items move from the container it's carved on to the container it faces (up to 8 blocks)
 *   harvest   [radius 4]      ripe crops within radius are reaped and replanted; drops go to the carved container if any
 *   sow       [radius 4]      empty farmland within radius is planted from the carved container
 *   craft     []              the item framed on the carved block is crafted from the carved container, into it
 *   kindle    [seconds 10]    the face sheds light
 *   dose      [share 1]       the brew set as the focus touches each target, and one of its doses is spent (rf114)
 *   mend      [health 4]      (worn and flesh arrays) the bearer heals
 *   harden    [seconds 4]     (worn and flesh arrays) the bearer takes less harm (Resistance I)
 *   surge     [seconds 3]     (worn and flesh arrays) the bearer runs faster (Speed II)
 *   (Runeworks, core.rune.works.Works: alone on their face, no trigger needed, no charge)
 *   crush, wash, sift, kiln, cistern, anchor, mill, press, mould, chill, still, cauldron, etcher, reliquary
 *                             a module's keystone (core.rune.works.ModuleKind)
 *   intake    []              items come in to the module or container it's carved on
 *   outflow   []              what's in the module or container goes out, to the container in front or along channels
 *   channel   []              an item groove        conduit []   a Mana groove        trough []   a fluid groove
 * HOW (modifiers on the whole array)
 *   amplify   [power 1.5, cost 2]    repeat [times 2]    delay [seconds 1]    fork [count 2, cost 1.6]
 *   lead      []   aims ahead of moving targets       widen [mult 1.5]  radius, length and range
 *   extend    [mult 1.5]  durations                    quicken [mult 0.6] pulse period and rest
 *   hidden    []   the carving can't be seen until it fires       every [n 3]  fires on every nth trigger
 *   split     []   (Outflow) items go to its intakes in turn       overflow []  (ports) the last resort
 * </pre>
 */
public final class RuneTypes {
    private RuneTypes() {}

    /**
     * One type.
     *
     * @param args      the parameters its line fills in, in order
     * @param focus     needs a focus relic to work (its hit, projectile or element)
     * @param targets   acts on what the WHO clause picks
     * @param cost      charge per firing (for a focus type, plus the focus's own cast cost x share)
     */
    public record Type(String id, Clause clause, Map<String, Object> defaults, List<String> args, boolean focus, boolean targets,
                       double cost) {}

    private static final Map<String, Type> TYPES = new LinkedHashMap<>();

    private static void t(String id, Clause c, boolean focus, boolean targets, double cost, Object... kv) {
        Map<String, Object> d = new LinkedHashMap<>();
        java.util.List<String> args = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            d.put((String) kv[i], kv[i + 1]);
            args.add((String) kv[i]);
        }
        TYPES.put(c.id() + ":" + id, new Type(id, c, d, args, focus, targets, cost));
    }

    static {
        t("ward", Clause.WHEN, false, false, 0, "radius", 3.0);
        t("tripwire", Clause.WHEN, false, false, 0, "length", 8.0);
        t("pressure", Clause.WHEN, false, false, 0);
        t("sight", Clause.WHEN, false, false, 0, "range", 16.0);
        t("pulse", Clause.WHEN, false, false, 0, "seconds", 2.0);
        t("signal", Clause.WHEN, false, false, 0);
        t("struck", Clause.WHEN, false, false, 0);
        t("powered", Clause.WHEN, false, false, 0);
        t("stocked", Clause.WHEN, false, false, 0);
        t("ripe", Clause.WHEN, false, false, 0, "radius", 4.0);
        t("and", Clause.WHEN, false, false, 0);
        t("not", Clause.WHEN, false, false, 0);
        t("wounded", Clause.WHEN, false, false, 0, "share", 0.4);
        t("cast", Clause.WHEN, false, false, 0);
        t("burning", Clause.WHEN, false, false, 0);
        t("hit", Clause.WHEN, false, false, 0);
        t("measure", Clause.WHEN, false, false, 0, "level", 8.0);

        for (String f : List.of("enemies", "monsters", "players", "animals", "undead", "items", "nearest", "weakest", "strongest")) {
            t(f, Clause.WHO, false, false, 0);
        }
        t("all", Clause.WHO, false, false, 0, "max", 6.0);
        t("filter", Clause.WHO, false, false, 0);
        t("appraise", Clause.WHO, false, false, 0);
        t("cull", Clause.WHO, false, false, 0);

        t("emit", Clause.WHAT, true, true, 0, "share", 1.0);
        t("bolt", Clause.WHAT, true, true, 0, "share", 1.0);
        t("spike", Clause.WHAT, true, true, 0, "share", 0.8);
        t("sustain", Clause.WHAT, true, true, 0, "seconds", 3.0, "share", 1.0);
        t("snare", Clause.WHAT, false, true, 3, "seconds", 3.0);
        t("slow", Clause.WHAT, false, true, 2, "seconds", 4.0);
        t("pull", Clause.WHAT, false, true, 2, "strength", 1.0);
        t("push", Clause.WHAT, false, true, 2, "strength", 1.0);
        t("signal", Clause.WHAT, false, false, 0.5);
        t("pulse_out", Clause.WHAT, false, false, 0.5, "ticks", 10.0);
        t("latch", Clause.WHAT, false, false, 0.5);
        t("shove", Clause.WHAT, false, false, 4, "distance", 1.0);
        t("ferry", Clause.WHAT, false, false, 2, "count", 16.0);
        t("harvest", Clause.WHAT, false, false, 3, "radius", 4.0);
        t("sow", Clause.WHAT, false, false, 2, "radius", 4.0);
        t("craft", Clause.WHAT, false, false, 5);
        t("kindle", Clause.WHAT, false, false, 1, "seconds", 10.0);
        t("dose", Clause.WHAT, false, true, 1, "share", 1.0);
        t("mend", Clause.WHAT, false, false, 4, "health", 4.0);
        t("harden", Clause.WHAT, false, false, 3, "seconds", 4.0);
        t("surge", Clause.WHAT, false, false, 2, "seconds", 3.0);
        // Runeworks (core.rune.works): modules' keystones, ports and grooves.
        for (String w : List.of("crush", "wash", "sift", "kiln", "cistern", "anchor", "mill", "press", "mould", "chill", "still", "cauldron",
                "etcher", "reliquary", "bore", "reaper", "concord", "tap", "tender", "ticker", "conservator", "governor",
                "intake", "outflow", "gather", "channel", "conduit", "trough")) {
            t(w, Clause.WHAT, false, false, 0);
        }
        // Grand works (rf401): keystones like any module's.
        for (com.jams.relicforge.core.rune.works.ModuleKind k : com.jams.relicforge.core.rune.works.ModuleKind.values()) {
            if (k.grand()) t(k.id, Clause.WHAT, false, false, 0);
        }

        t("amplify", Clause.HOW, false, false, 0, "power", 1.5, "cost", 2.0);
        t("repeat", Clause.HOW, false, false, 0, "times", 2.0);
        t("delay", Clause.HOW, false, false, 0, "seconds", 1.0);
        t("fork", Clause.HOW, false, false, 0, "count", 2.0, "cost", 1.6);
        t("lead", Clause.HOW, false, false, 0);
        t("widen", Clause.HOW, false, false, 0, "mult", 1.5);
        t("extend", Clause.HOW, false, false, 0, "mult", 1.5);
        t("quicken", Clause.HOW, false, false, 0, "mult", 0.6);
        t("hidden", Clause.HOW, false, false, 0);
        t("muffle", Clause.HOW, false, false, 0);
        t("every", Clause.HOW, false, false, 0, "n", 3.0);
        t("split", Clause.HOW, false, false, 0);
        t("overflow", Clause.HOW, false, false, 0);
    }

    /** The type {@code id} of a clause, or null if there's none. */
    public static Type get(Clause clause, String id) {
        return TYPES.get(clause.id() + ":" + id);
    }

    public static java.util.Collection<Type> all() {
        return java.util.Collections.unmodifiableCollection(TYPES.values());
    }

    /** Selectors that say which kind of thing (the rest say how many and which). */
    public static final List<String> FILTERS = List.of("enemies", "monsters", "players", "animals", "undead", "items", "filter", "appraise", "cull");
    public static final List<String> PICKS = List.of("nearest", "weakest", "strongest", "all");
    /** Triggers about a flask's bearer: a seal's (core.alchemy.SealRunes), never an array's (rf114). */
    public static final List<String> SEAL_ONLY = List.of("wounded", "cast", "burning");
    /** Triggers a seal may use: its own, and the array ones that make sense for a bearer. */
    public static final List<String> SEAL_WHEN = List.of("wounded", "cast", "burning", "struck", "pulse", "sight");
    /** Twists a seal may take. */
    public static final List<String> SEAL_HOW = List.of("amplify", "delay", "every");
}
