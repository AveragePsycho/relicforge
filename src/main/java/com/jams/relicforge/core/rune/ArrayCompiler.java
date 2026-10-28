package com.jams.relicforge.core.rune;

import com.jams.relicforge.core.ui.panel.Txt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the strokes carved on a face into a {@link Program} (rf85), or says what's wrong with them.
 * The grammar is the four clauses in order (WHEN, WHO, WHAT, HOW): at least one trigger and one
 * action; "and" sits between two triggers, "not" before one; one pick at most. Then the awl must cut
 * every rune (tier, family, how many) and the focus must suit the runes that borrow it.
 */
public final class ArrayCompiler {
    private ArrayCompiler() {}

    /** Most copies a firing can make (repeats times forks). */
    public static final int MAX_COPIES = 6;
    /** Least ticks between firings, whatever quickens it. */
    public static final int MIN_REST = 5, BASE_REST = 10;
    /** A focus action costs this share of the focus's own cast: an array is charged ahead, so it's cheaper. */
    public static final double FOCUS_COST_SHARE = 0.6;
    /** The longest a Sustain rune holds its focus on, in seconds, however extended. */
    public static final double MAX_HOLD_SECONDS = 10;

    /** What's wrong: the stroke it's about (-1: the whole array), a key under rune.relicforge.error, its arguments. */
    public record Problem(int stroke, String key, List<Object> args) {
        public Map<String, Object> text() {
            return Txt.of("rune.relicforge.error." + key, args.toArray());
        }
    }

    /** The runes read (null where a stroke reads as none), and the program or the problems. */
    public record Result(List<RuneDef> runes, Program program, List<Problem> problems) {
        public boolean ok() {
            return program != null;
        }
    }

    /**
     * @param focus the relic set in the array, or null for none (an array can be carved before it has one;
     *              runes that borrow it are then a problem)
     */
    public static Result compile(List<Stroke> strokes, RuneBook book, Awl awl, Focus focus) {
        return compile(strokes, book, awl, focus, Ground.FACE);
    }

    /** As {@link #compile(List, RuneBook, Awl, Focus)}, for an array carved into {@code ground} (BodyRunes). */
    public static Result compile(List<Stroke> strokes, RuneBook book, Awl awl, Focus focus, Ground ground) {
        List<RuneDef> runes = new ArrayList<>();
        List<Problem> problems = new ArrayList<>();
        for (int i = 0; i < strokes.size(); i++) {
            Stroke s = strokes.get(i);
            String bad = s.problem();
            RuneDef r = bad == null ? book.read(s) : null;
            runes.add(r);
            if (bad != null) problems.add(new Problem(i, "stroke_" + bad, List.of()));
            else if (r == null) problems.add(new Problem(i, "unknown", List.of()));
        }
        if (strokes.size() > ground.maxRunes(awl)) problems.add(new Problem(-1, "too_many", List.of((double) ground.maxRunes(awl))));

        // Order, and what the awl and focus allow.
        Clause last = Clause.WHEN;
        for (int i = 0; i < runes.size(); i++) {
            RuneDef r = runes.get(i);
            if (r == null) continue;
            if (r.clause().ordinal() < last.ordinal()) {
                problems.add(new Problem(i, "order", List.of(Txt.of("rune.relicforge.clause." + r.clause().id()),
                        Txt.of("rune.relicforge.clause." + last.id()))));
            }
            if (r.clause().ordinal() > last.ordinal()) last = r.clause();
            if (r.tier() > awl.tier()) problems.add(new Problem(i, "tier", List.of(Txt.of("rune.relicforge.tier." + r.tier()))));
            else if (!r.family().isEmpty() && !awl.families().contains(r.family())) {
                problems.add(new Problem(i, "family", List.of(Txt.of("rune.relicforge.family." + r.family()))));
            }
            RuneTypes.Type t = r.kind();
            String misplaced = misplaced(r, ground);
            if (misplaced != null) problems.add(new Problem(i, misplaced, List.of()));
            if (t.focus() && focus != null && focus.brew()) problems.add(new Problem(i, "focus_brew", List.of()));
            else if (t.focus() && focus == null) problems.add(new Problem(i, "no_focus", List.of()));
            else if (focus != null && !focus.hasAny(r.requiresAny())) {
                problems.add(new Problem(i, "focus_lacks", List.of(String.join(", ", r.requiresAny()))));
            } else if (focus == null && !r.requiresAny().isEmpty()) problems.add(new Problem(i, "no_focus", List.of()));
        }

        // A works face (Runeworks): a module's keystone, a port or a groove. Its own grammar, below.
        for (RuneDef r : runes) {
            if (r != null && r.clause() == Clause.WHAT && com.jams.relicforge.core.rune.works.Works.isWorksRune(r.type())) {
                return works(strokes, runes, problems, ground);
            }
        }

        // WHEN: triggers, "and" between two, "not" before one.
        List<Program.Step> triggers = new ArrayList<>();
        boolean all = false, negateNext = false;
        RuneDef prevWhen = null;
        List<Integer> whenIdx = new ArrayList<>();
        for (int i = 0; i < runes.size(); i++) if (runes.get(i) != null && runes.get(i).clause() == Clause.WHEN) whenIdx.add(i);
        for (int k = 0; k < whenIdx.size(); k++) {
            int i = whenIdx.get(k);
            RuneDef r = runes.get(i);
            switch (r.type()) {
                case "and" -> {
                    boolean between = prevWhen != null && !logic(prevWhen) && k + 1 < whenIdx.size() && !"and".equals(runes.get(whenIdx.get(k + 1)).type());
                    if (!between) problems.add(new Problem(i, "and", List.of()));
                    all = true;
                }
                case "not" -> {
                    boolean before = k + 1 < whenIdx.size() && !logic(runes.get(whenIdx.get(k + 1)));
                    if (!before) problems.add(new Problem(i, "not", List.of()));
                    negateNext = true;
                }
                default -> {
                    triggers.add(new Program.Step(r.type(), negateNext, params(r)));
                    negateNext = false;
                }
            }
            prevWhen = r;
        }
        if (triggers.isEmpty()) problems.add(new Problem(-1, "no_trigger", List.of()));
        if (!triggers.isEmpty() && triggers.stream().allMatch(Program.Step::negated)) problems.add(new Problem(-1, "only_not", List.of()));

        // WHO.
        List<String> filters = new ArrayList<>();
        String pick = null;
        int max = 1;
        for (int i = 0; i < runes.size(); i++) {
            RuneDef r = runes.get(i);
            if (r == null || r.clause() != Clause.WHO) continue;
            if (RuneTypes.PICKS.contains(r.type())) {
                if (pick != null) problems.add(new Problem(i, "two_picks", List.of()));
                pick = r.type();
                if (r.type().equals("all")) max = (int) Math.max(1, Math.min(12, r.num("max", 6)));
            } else if (com.jams.relicforge.core.rune.works.Works.PORT_WHO.contains(r.type())) {
                problems.add(new Problem(i, "filter_port", List.of()));
            } else if (!filters.contains(r.type())) {
                filters.add(r.type());
            }
        }

        // WHAT.
        List<Program.Step> actions = new ArrayList<>();
        List<RuneDef> actionRunes = new ArrayList<>();
        for (RuneDef r : runes) {
            if (r == null || r.clause() != Clause.WHAT) continue;
            actions.add(new Program.Step(r.type(), false, params(r)));
            actionRunes.add(r);
        }
        if (actions.isEmpty()) problems.add(new Problem(-1, "no_action", List.of()));
        boolean targets = actionRunes.stream().anyMatch(r -> r.kind().targets())
                || triggers.stream().anyMatch(t -> t.type().equals("ward") || t.type().equals("sight") || t.type().equals("tripwire"));
        if (targets && filters.isEmpty()) filters.add("enemies");
        if (pick == null) pick = "nearest";

        // HOW, folded.
        double power = 1, costMul = 1, widen = 1, extend = 1, quicken = 1;
        int repeats = 1, forks = 1, delay = 0, every = 1;
        boolean lead = false, hidden = false, muffled = false;
        for (RuneDef r : runes) {
            if (r == null || r.clause() != Clause.HOW) continue;
            switch (r.type()) {
                case "amplify" -> {
                    power *= r.num("power", 1.5);
                    costMul *= r.num("cost", 2);
                }
                case "repeat" -> repeats *= (int) Math.max(1, r.num("times", 2));
                case "delay" -> delay += (int) Math.round(r.num("seconds", 1) * 20);
                case "fork" -> {
                    forks *= (int) Math.max(1, r.num("count", 2));
                    costMul *= r.num("cost", 1.6);
                }
                case "lead" -> lead = true;
                case "widen" -> widen *= r.num("mult", 1.5);
                case "extend" -> extend *= r.num("mult", 1.5);
                case "quicken" -> quicken *= r.num("mult", 0.6);
                case "hidden" -> hidden = true;
                case "muffle" -> muffled = true;
                case "every" -> every = Math.max(every, (int) Math.max(2, Math.min(8, r.num("n", 3))));
                default -> {}
            }
        }
        if (repeats * forks > MAX_COPIES) problems.add(new Problem(-1, "too_much", List.of((double) MAX_COPIES)));
        // A held cast is already held: repeating it would only start it over.
        if (repeats > 1) {
            for (int i = 0; i < runes.size(); i++) {
                if (runes.get(i) != null && runes.get(i).clause() == Clause.WHAT && runes.get(i).type().equals("sustain")) {
                    problems.add(new Problem(i, "sustain_repeat", List.of()));
                }
            }
        }

        if (!problems.isEmpty()) return new Result(runes, null, problems);

        triggers = scale(triggers, widen, extend, quicken, true);
        actions = scale(actions, widen, extend, quicken, false);
        double cost = 0;
        int hold = 0;
        for (int i = 0; i < actions.size(); i++) {
            RuneTypes.Type t = actionRunes.get(i).kind();
            // A sustained focus's cast cost is one second of it: a Sustain pays for every second it holds.
            double seconds = actions.get(i).type().equals("sustain") ? holdTicks(actions.get(i)) / 20.0 : 1;
            if (actions.get(i).type().equals("sustain")) hold = Math.max(hold, holdTicks(actions.get(i)));
            cost += t.cost() + (t.focus() && focus != null ? focus.castCost() * actions.get(i).num("share", 1) * FOCUS_COST_SHARE * seconds : 0);
        }
        cost = Math.max(0.5, Math.round(cost * costMul * repeats * 10) / 10.0);
        if (ground == Ground.FLESH) power *= BodyRunes.FLESH_POWER;
        int rest = Math.max(MIN_REST, (int) Math.round(BASE_REST * quicken * (ground == Ground.FLESH ? BodyRunes.FLESH_REST : 1)));
        if (hold > 0 && focus != null) rest = sustainRest(rest, hold, focus);
        Program.Mods mods = new Program.Mods(power, repeats, delay, forks, lead, hidden, every, muffled);
        Program p = new Program(triggers, all, filters, pick, max, actions, mods, cost, rest, strokes.size(), List.of());
        return new Result(runes, new Program(triggers, all, filters, pick, max, actions, mods, cost, rest, strokes.size(), lines(p, ground)),
                List.of());
    }

    /**
     * A works face's program (Runeworks, core.rune.works.Works): one works rune as its only action. A groove takes
     * nothing else; a keystone only gating triggers; a port gating triggers, Filter, and Split or Overflow. It
     * needs no trigger and costs no charge (a module pays its Mana as it works).
     */
    private static Result works(List<Stroke> strokes, List<RuneDef> runes, List<Problem> problems, Ground ground) {
        RuneDef what = null;
        for (int i = 0; i < runes.size(); i++) {
            RuneDef r = runes.get(i);
            if (r == null || r.clause() != Clause.WHAT) continue;
            if (what == null && com.jams.relicforge.core.rune.works.Works.isWorksRune(r.type())) what = r;
            else problems.add(new Problem(i, "works_alone", List.of()));
        }
        com.jams.relicforge.core.rune.works.Works.Role role = com.jams.relicforge.core.rune.works.Works.role(what.type());
        List<Program.Step> triggers = new ArrayList<>();
        boolean all = false, negateNext = false, split = false, overflow = false, muffled = false;
        List<String> who = new ArrayList<>();
        List<Integer> whenIdx = new ArrayList<>();
        for (int i = 0; i < runes.size(); i++) if (runes.get(i) != null && runes.get(i).clause() == Clause.WHEN) whenIdx.add(i);
        for (int i = 0; i < runes.size(); i++) {
            RuneDef r = runes.get(i);
            if (r == null || r == what) continue;
            if (role.groove()) {
                problems.add(new Problem(i, "groove_alone", List.of()));
                continue;
            }
            switch (r.clause()) {
                case WHEN -> {
                    if (!com.jams.relicforge.core.rune.works.Works.GATES.contains(r.type())) problems.add(new Problem(i, "works_gate", List.of()));
                    int k = whenIdx.indexOf(i);
                    switch (r.type()) {
                        case "and" -> {
                            boolean between = k > 0 && !logic(runes.get(whenIdx.get(k - 1))) && k + 1 < whenIdx.size()
                                    && !"and".equals(runes.get(whenIdx.get(k + 1)).type());
                            if (!between) problems.add(new Problem(i, "and", List.of()));
                            all = true;
                        }
                        case "not" -> {
                            if (!(k + 1 < whenIdx.size() && !logic(runes.get(whenIdx.get(k + 1))))) problems.add(new Problem(i, "not", List.of()));
                            negateNext = true;
                        }
                        default -> {
                            triggers.add(new Program.Step(r.type(), negateNext, params(r)));
                            negateNext = false;
                        }
                    }
                }
                case WHO -> {
                    if (role.sorts() && com.jams.relicforge.core.rune.works.Works.PORT_WHO.contains(r.type())) {
                        if (!who.contains(r.type())) who.add(r.type());
                    } else problems.add(new Problem(i, "works_who", List.of()));
                }
                case HOW -> {
                    if (role == com.jams.relicforge.core.rune.works.Works.Role.OUTFLOW && r.type().equals("split")) split = true;
                    else if (role.port() && r.type().equals("overflow")) overflow = true;
                    // Muffle beside a module's own rune: it makes no sound (Jams 2026-10-28).
                    else if (role == com.jams.relicforge.core.rune.works.Works.Role.MODULE && r.type().equals("muffle")) muffled = true;
                    else problems.add(new Problem(i, "works_how", List.of()));
                }
                default -> { }
            }
        }
        if (!triggers.isEmpty() && triggers.stream().allMatch(Program.Step::negated)) problems.add(new Problem(-1, "only_not", List.of()));
        if (ground != Ground.FACE) problems.add(new Problem(-1, "body_what", List.of()));
        if (!problems.isEmpty()) return new Result(runes, null, problems);

        Map<String, Double> params = params(what);
        if (split) params.put("split", 1.0);
        if (overflow) params.put("overflow", 1.0);
        List<Program.Step> actions = List.of(new Program.Step(what.type(), false, params));
        if (who.contains("appraise") && who.contains("cull")) problems.add(new Problem(-1, "appraise_cull", List.of()));
        if (!problems.isEmpty()) return new Result(runes, null, problems);
        List<String> filters = List.copyOf(who);
        List<Map<String, Object>> lines = new ArrayList<>();
        Map<String, Object> when = null;
        for (Program.Step t : triggers) {
            Map<String, Object> one = stepText(Clause.WHEN, t);
            if (t.negated()) one = Txt.of("rune.relicforge.not", one);
            when = when == null ? one : Txt.of(all ? "rune.relicforge.join.and" : "rune.relicforge.join.or", when, one);
        }
        if (when != null) lines.add(Txt.of("rune.relicforge.line.only_when", when));
        for (String f : who) lines.add(Txt.of("rune.relicforge.who." + f));
        lines.add(stepText(Clause.WHAT, actions.get(0)));
        if (split) lines.add(Txt.of("rune.relicforge.how.split"));
        if (overflow) lines.add(Txt.of("rune.relicforge.how.overflow"));
        if (muffled) lines.add(Txt.of("rune.relicforge.how.muffle"));
        lines.add(Txt.of(role == com.jams.relicforge.core.rune.works.Works.Role.MODULE ? "rune.relicforge.line.module" : "rune.relicforge.line.works"));
        Program.Mods mods = muffled ? new Program.Mods(1, 1, 0, 1, false, false, 1, true) : Program.Mods.NONE;
        return new Result(runes, new Program(triggers, all, filters, "nearest", 1, actions, mods, 0, BASE_REST, strokes.size(), lines),
                List.of());
    }

    /** How long a Sustain step holds its focus on, in ticks. */
    public static int holdTicks(Program.Step sustain) {
        return (int) Math.round(Math.max(0.25, Math.min(MAX_HOLD_SECONDS, sustain.num("seconds", 3))) * 20);
    }

    /**
     * An array that holds its focus on rests as long as a player holding it would be locked out (core.cast.CooldownRules):
     * the hold itself, then the relic's own lockout (a sustained focus's cast cost is half its base cost a second), then
     * the share of the hold a held cast waits. Quicken shortens only the array's own rest, never the relic's.
     */
    static int sustainRest(int rest, int holdTicks, Focus focus) {
        com.jams.relicforge.core.cast.CastMode mode = focus.tags().contains("toggle")
                ? com.jams.relicforge.core.cast.CastMode.TOGGLE : com.jams.relicforge.core.cast.CastMode.CHANNEL;
        int lockout = com.jams.relicforge.core.cast.CooldownRules.base(mode, focus.castCost() * 2);
        return holdTicks + Math.max(rest, lockout) + com.jams.relicforge.core.cast.CooldownRules.held(mode, holdTicks);
    }

    /** Why rune {@code r} can't go into {@code ground} (a problem key), or null when it can. */
    static String misplaced(RuneDef r, Ground ground) {
        String t = r.type();
        if (!ground.body()) {
            if (r.clause() == Clause.WHEN && BodyRunes.BEARER_WHEN.contains(t)) return "seal_only";
            if (r.clause() == Clause.WHAT && BodyRunes.BEARER_WHAT.contains(t)) return "body_only";
            return null;
        }
        return switch (r.clause()) {
            case WHEN -> BodyRunes.BLOCK_WHEN.contains(t) ? "body_when" : null;
            case WHO -> t.equals("items") || com.jams.relicforge.core.rune.works.Works.PORT_WHO.contains(t) ? "body_who" : null;
            case WHAT -> BodyRunes.BLOCK_WHAT.contains(t) ? "body_what" : null;
            case HOW -> null;
        };
    }

    private static boolean logic(RuneDef r) {
        return r.type().equals("and") || r.type().equals("not");
    }

    private static Map<String, Double> params(RuneDef r) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (String k : r.kind().args()) m.put(k, r.num(k, 0));
        return m;
    }

    private static List<Program.Step> scale(List<Program.Step> steps, double widen, double extend, double quicken, boolean when) {
        List<Program.Step> out = new ArrayList<>();
        for (Program.Step s : steps) {
            Map<String, Double> p = new LinkedHashMap<>(s.params());
            for (String k : List.of("radius", "length", "range")) if (p.containsKey(k)) p.put(k, round(p.get(k) * widen));
            if (p.containsKey("seconds")) {
                if (when && s.type().equals("pulse")) p.put("seconds", Math.max(MIN_REST / 20.0, round(p.get("seconds") * quicken)));
                else if (!when) p.put("seconds", round(p.get("seconds") * extend));
            }
            out.add(new Program.Step(s.type(), s.negated(), p));
        }
        return out;
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    /** The program in plain words: a line for when, who, each action, each twist, and the cost. */
    static List<Map<String, Object>> lines(Program p, Ground ground) {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> when = null;
        for (Program.Step t : p.triggers()) {
            Map<String, Object> one = stepText(Clause.WHEN, t);
            if (t.negated()) one = Txt.of("rune.relicforge.not", one);
            when = when == null ? one : Txt.of(p.all() ? "rune.relicforge.join.and" : "rune.relicforge.join.or", when, one);
        }
        if (when != null) out.add(Txt.of("rune.relicforge.line.when", when));
        if (p.picks()) {
            Map<String, Object> kinds = null;
            for (String f : p.filters()) {
                Map<String, Object> one = Txt.of("rune.relicforge.who." + f);
                kinds = kinds == null ? one : Txt.of("rune.relicforge.join.or", kinds, one);
            }
            out.add(p.pick().equals("all")
                    ? Txt.of("rune.relicforge.line.who_all", (double) p.max(), kinds)
                    : Txt.of("rune.relicforge.line.who", Txt.of("rune.relicforge.pick." + p.pick()), kinds));
        }
        for (Program.Step a : p.actions()) out.add(stepText(Clause.WHAT, a));
        Program.Mods m = p.mods();
        if (m.power() != 1) out.add(Txt.of("rune.relicforge.how.amplify", Math.round(m.power() * 100) / 100.0));
        if (m.repeats() > 1) out.add(Txt.of("rune.relicforge.how.repeat", (double) m.repeats()));
        if (m.forks() > 1) out.add(Txt.of("rune.relicforge.how.fork", (double) m.forks()));
        if (m.delay() > 0) out.add(Txt.of("rune.relicforge.how.delay", m.delay() / 20.0));
        if (m.lead()) out.add(Txt.of("rune.relicforge.how.lead"));
        if (m.hidden()) out.add(Txt.of("rune.relicforge.how.hidden"));
        if (m.muffled()) out.add(Txt.of("rune.relicforge.how.muffle"));
        if (m.every() > 1) out.add(Txt.of("rune.relicforge.how.every", (double) m.every()));
        out.add(ground == Ground.FLESH ? Txt.of("rune.relicforge.line.blood", BodyRunes.bloodCost(p), p.restTicks() / 20.0)
                : Txt.of("rune.relicforge.line.cost", p.cost(), p.restTicks() / 20.0));
        return out;
    }

    private static Map<String, Object> stepText(Clause c, Program.Step s) {
        RuneTypes.Type t = RuneTypes.get(c, s.type());
        List<Object> args = new ArrayList<>();
        if (t != null) for (String k : t.args()) args.add(s.num(k, 0));
        return Txt.of("rune.relicforge." + c.id() + "." + s.type(), args.toArray());
    }
}
