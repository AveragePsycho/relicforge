package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Works page of a works face's slate (Runeworks): what the face is, whether its module has formed and why not,
 * what it's doing or why it's stalled, its buffers, Mana, heat and pace.
 */
public final class WorksPanel {
    private WorksPanel() {}

    public static final String PAGE = "works";
    private static final int GOOD = 0x9CCB7A, BAD = 0xFF6B5E, MUTED = 0x8A8070, MANA = 0x7FA8D8, HEAT = 0xE08A3C;

    /**
     * A works face as it stands.
     *
     * @param kind     the module, for a keystone (null for a port or groove)
     * @param status   a lang key: a shape problem (works.relicforge.problem.*) or what it's doing (works.relicforge.status.*)
     * @param size     its shape's size (0 when not formed)
     * @param tier     0 Crude to 2 Resonant (-1 when not formed)
     * @param perMinute items worked in the last minute
     * @param ports    ports its tier allows
     * @param tanks    the fluids it holds
     * @param notes    anything else worth a line: its focus's bend, its neighbours, a Cauldron's purifier, warmth
     * @param settings what's been picked on the page (rf353): an Etcher's operation, an Appraise or Cull port's bar
     * @param appraise it's an Appraise or Cull port (its bar is set here)
     * @param split    it's a Split Outflow (its ratio is set here, rf391)
     * @param links    a Gatehouse's pairings (rf401), one line each, picked by its setting {@link #GATE}
     * @param scores   a writ-language writ's score charts ({@link WritScore#encode}), null when there are none yet
     */
    public record Status(Works.Role role, ModuleKind kind, String status, int size, int tier, double charge, double cap, int in, int out,
                         int heat, int perMinute, int ports, List<Tank> tanks, List<Map<String, Object>> notes, Map<String, String> settings,
                         boolean appraise, boolean split, List<Map<String, Object>> links, String scores) {
        public Status(Works.Role role, ModuleKind kind, String status, int size, int tier, double charge, double cap, int in, int out,
                      int heat, int perMinute, int ports, List<Tank> tanks, List<Map<String, Object>> notes, Map<String, String> settings,
                      boolean appraise, boolean split) {
            this(role, kind, status, size, tier, charge, cap, in, out, heat, perMinute, ports, tanks, notes, settings, appraise, split, List.of(), null);
        }

        public Status(Works.Role role, ModuleKind kind, String status, int size, int tier, double charge, double cap, int in, int out,
                      int heat, int perMinute, int ports, List<Tank> tanks, List<Map<String, Object>> notes, Map<String, String> settings,
                      boolean appraise, boolean split, List<Map<String, Object>> links) {
            this(role, kind, status, size, tier, charge, cap, in, out, heat, perMinute, ports, tanks, notes, settings, appraise, split, links, null);
        }
    }

    /** One candidate of a hand etching (rf353): what it would do, and whether the player can pay for it now. */
    public record Hand(Map<String, Object> text, boolean affordable) {}

    /** Widgets on the page that change something: an Etcher's operation, a port's bar, a hand etching's candidates ("hand:N"). */
    public static final String OP = "op", BAR = "bar", HAND = "hand:", RATIO = "ratio";
    /** An Intake's or Outflow's numeral (design automation/writ-language): a writ's Take or Give with it uses only this port. */
    public static final String NUMERAL = "numeral";
    /** The preview type of a writ's score charts, and how tall they stand. */
    public static final String SCORES = "scores";
    public static final int SCORES_HEIGHT = 58;

    /** A numeral setting as 1 to 4, or 0 for none. */
    public static int numeral(String value) {
        int n = (int) Math.round(number(value, 0));
        return n < 1 || n > 4 ? 0 : n;
    }
    /** A Gatehouse's picked pairing (rf401), and the button that unpairs it. */
    public static final String GATE = "gate", UNLINK = "gate_unlink";
    /** A Scrying Orrery's buttons (rf404): scry (or come back), fix a bearing, sense. */
    public static final String SCRY = "orrery_scry", FIX = "orrery_fix", SENSE = "orrery_sense";
    /** rf407: a Stormspire's sky calls. */
    public static final String STORM = "spire_storm", CLEAR = "spire_clear", DAWN = "spire_dawn", DUSK = "spire_dusk";
    /** rf408: an Aegis Ward's radius, and each effect's switch ("ward_" + its name). */
    public static final String WARD_RADIUS = "ward_radius", WARD = "ward_";
    /** rf409: a Quickening Engine's radius and rate. */
    public static final String QUICK_RADIUS = "quick_radius", QUICK_RATE = "quick_rate";
    /** A Deed Hall's page (rf412): how many chunks its estate grows to, its sky, and regrowing its land. */
    public static final String DEMESNE_SIZE = "demesne_size", DEMESNE_TIME = "demesne_time", DEMESNE_WEATHER = "demesne_weather",
            DEMESNE_REGROW = "demesne_regrow";
    /**
     * P4: setting that a first Regrow press is waiting for its second, naming the land it would regrow as (a
     * {@code biome.relicforge.demesne_<id>} id); the button turns red and asks while it's there. Demesnes clears it.
     */
    public static final String DEMESNE_ARMED_TO = "regrow_to";
    /** Transcendent: an Apotheosis Engine's Kindle, shown once its Empyrean Array stands ready (rune.Transcendences). */
    public static final String TRANSCEND_KINDLE = "transcend_kindle";

    /** A Split Outflow's ratios (rf391): 1 sends alike to each Intake in turn; k, k to each of the rest for 1 to the nearest. */
    public static final int MAX_RATIO = 4;

    /** The ratio a Split Outflow's setting holds, 1 to {@link #MAX_RATIO} (1 when unset). */
    public static int ratio(String setting) {
        try {
            return setting == null ? 1 : Math.max(1, Math.min(MAX_RATIO, Integer.parseInt(setting)));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** One tank: what's in it (null when empty), how much and how much it holds (mB), and its colour. */
    public record Tank(Map<String, Object> fluid, int amount, int cap, int colour) {}

    public static Page page(Status s) {
        return page(s, null, List.of());
    }

    /**
     * The page, with an Etcher's hand etching when the player holds gear: {@code cost} what it costs (null when they hold
     * none) and {@code hand} its candidates.
     */
    public static Page page(Status s, Map<String, Object> cost, List<Hand> hand) {
        List<Widget> col = new ArrayList<>();
        String what = s.kind() != null ? "works.relicforge.module." + s.kind().id : "works.relicforge.role." + s.role().name().toLowerCase(java.util.Locale.ROOT);
        col.add(Widgets.heading(Txt.of(what)));
        if (s.kind() != null) {
            boolean formed = s.tier() >= 0;
            col.add(Widgets.text(formed ? Txt.of("works.relicforge.formed", Txt.of("works.relicforge.tier." + s.tier()), (double) s.size())
                    : Txt.colored(Txt.of("works.relicforge.unformed"), BAD)));
            boolean problem = s.status().startsWith("works.relicforge.problem.");
            boolean ok = s.status().endsWith(".working") || s.status().endsWith(".anchoring") || s.status().endsWith(".conserving");
            col.add(Widgets.text(Txt.colored(Txt.of(s.status()), problem ? BAD : ok ? GOOD : MUTED)));
            if (formed) {
                if (s.kind().handlesItems) {
                    col.add(Widgets.text(Txt.of("works.relicforge.buffers", (double) s.in(), (double) s.out(), (double) WorksRules.BUFFER)));
                    col.add(Widgets.text(Txt.of("works.relicforge.pace", (double) s.perMinute(),
                            Math.round(WorksRules.rate(s.kind(), s.size(), s.tier()) * 600) / 10.0)));
                    col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.ports", (double) s.ports()), MUTED)));
                }
                col.add(Widgets.gauge(Txt.of("works.relicforge.mana", Math.round(s.charge()), Math.round(s.cap())), s.charge(), Math.max(1, s.cap()), MANA));
                if (s.kind() == ModuleKind.KILN) {
                    col.add(Widgets.gauge(Txt.of("works.relicforge.heat", (double) (s.heat() / WorksRules.SMELT_HEAT)), s.heat(), WorksRules.MAX_HEAT, HEAT));
                }
                for (Tank t : s.tanks()) {
                    Map<String, Object> label = t.fluid() == null ? Txt.of("works.relicforge.tank_empty", (double) t.cap())
                            : Txt.of("works.relicforge.tank", t.fluid(), (double) t.amount(), (double) t.cap());
                    col.add(Widgets.gauge(label, t.amount(), Math.max(1, t.cap()), t.fluid() == null ? MUTED : t.colour()));
                }
                for (Map<String, Object> note : s.notes()) col.add(Widgets.text(Txt.colored(note, MUTED)));
                if (s.scores() != null) col.add(Widgets.preview(SCORES, s.scores(), SCORES_HEIGHT));
                if (s.kind() == ModuleKind.ETCHER) etcher(col, s, cost, hand);
                if (s.kind().grand() && !s.links().isEmpty()) gate(col, s);
                if (s.kind() == ModuleKind.ORRERY) {
                    // rf404: sitting on its plinth, scry; out of your body, fix a bearing or sense where your sight is.
                    col.add(Widgets.button(SCRY, Txt.of("works.relicforge.orrery.scry"), true));
                    col.add(Widgets.button(FIX, Txt.of("works.relicforge.orrery.fix", (double) Math.round(GrandRules.SCRY_FIX)), true));
                    col.add(Widgets.button(SENSE, Txt.of("works.relicforge.orrery.sense", (double) Math.round(GrandRules.SCRY_SENSE)), true));
                }
                if (s.kind() == ModuleKind.QUICKENING) {
                    col.add(Widgets.slider(QUICK_RADIUS, Txt.of("works.relicforge.quick.radius"), GrandRules.QUICK_MIN_R, GrandRules.QUICK_MAX_R,
                            GrandRules.QUICK_STEP, GrandRules.quickRadius(number(s.settings().get(QUICK_RADIUS), GrandRules.QUICK_MIN_R)), true));
                    col.add(Widgets.slider(QUICK_RATE, Txt.of("works.relicforge.quick.rate"), GrandRules.QUICK_MIN_RATE, GrandRules.QUICK_MAX_RATE,
                            1, GrandRules.quickRate(number(s.settings().get(QUICK_RATE), GrandRules.QUICK_MIN_RATE)), true));
                }
                if (s.kind() == ModuleKind.DEMESNE) {
                    col.add(Widgets.slider(DEMESNE_SIZE, Txt.of("works.relicforge.demesne.size"), 1, Estates.MOST, 1,
                            demesneSize(s.settings().get(DEMESNE_SIZE)), true));
                    List<Map<String, Object>> times = new ArrayList<>();
                    for (String t : GrandRules.DEMESNE_TIMES) times.add(Widgets.option(t, Txt.of("works.relicforge.demesne.time." + t)));
                    col.add(Widgets.cycle(DEMESNE_TIME, Txt.of("works.relicforge.demesne.time"), times,
                            GrandRules.demesneSky(s.settings().get(DEMESNE_TIME), GrandRules.DEMESNE_TIMES), true));
                    List<Map<String, Object>> weathers = new ArrayList<>();
                    for (String w : GrandRules.DEMESNE_WEATHERS) weathers.add(Widgets.option(w, Txt.of("works.relicforge.demesne.weather." + w)));
                    col.add(Widgets.cycle(DEMESNE_WEATHER, Txt.of("works.relicforge.demesne.weather"), weathers,
                            GrandRules.demesneSky(s.settings().get(DEMESNE_WEATHER), GrandRules.DEMESNE_WEATHERS), true));
                    String armed = s.settings().get(DEMESNE_ARMED_TO);
                    col.add(Widgets.button(DEMESNE_REGROW, armed == null
                            ? Txt.of("works.relicforge.demesne.regrow", (double) Math.round(GrandRules.DEMESNE_REGROW))
                            : Txt.colored(Txt.of("works.relicforge.demesne.regrow_confirm", Txt.of("biome.relicforge.demesne_" + armed)), 0xFF5A4A), true));
                }
                if (s.kind() == ModuleKind.WARD) {
                    col.add(Widgets.slider(WARD_RADIUS, Txt.of("works.relicforge.ward.radius"), GrandRules.WARD_MIN_R, GrandRules.WARD_MAX_R,
                            GrandRules.WARD_STEP, GrandRules.wardRadius(number(s.settings().get(WARD_RADIUS), GrandRules.WARD_MIN_R)), true));
                    for (String e : GrandRules.WARD_EFFECTS) {
                        col.add(Widgets.toggle(WARD + e, Txt.of("works.relicforge.ward." + e), "true".equals(s.settings().get(WARD + e)), true));
                    }
                }
                if (s.kind() == ModuleKind.CONSERVATOR) {
                    for (ConservatorRules.Order o : ConservatorRules.Order.values()) {
                        String id = ConservatorRules.SETTING + o.id();
                        col.add(Widgets.toggle(id, Txt.of("works.relicforge.conserve." + o.id()), "true".equals(s.settings().get(id)), true));
                    }
                }
                if (s.kind() == ModuleKind.APOTHEOSIS && "1".equals(s.settings().get("tr_ready"))) {
                    col.add(Widgets.button(TRANSCEND_KINDLE, Txt.of("works.relicforge.transcend.kindle"), true));
                }
                if (s.kind() == ModuleKind.SPIRE) {
                    col.add(Widgets.button(STORM, Txt.of("works.relicforge.spire.storm", (double) Math.round(GrandRules.SPIRE_STORM)), true));
                    col.add(Widgets.button(CLEAR, Txt.of("works.relicforge.spire.clear", (double) Math.round(GrandRules.SPIRE_CLEAR)), true));
                    col.add(Widgets.button(DAWN, Txt.of("works.relicforge.spire.dawn", (double) Math.round(GrandRules.SPIRE_DAY)), true));
                    col.add(Widgets.button(DUSK, Txt.of("works.relicforge.spire.dusk", (double) Math.round(GrandRules.SPIRE_DAY)), true));
                }
            }
            col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.how." + s.kind().id), MUTED)));
        } else {
            boolean problem = s.status().startsWith("works.relicforge.problem.");
            boolean ok = s.status().endsWith(".port_moving");
            if (s.role().port()) col.add(Widgets.text(Txt.colored(Txt.of(s.status()), problem || s.status().endsWith(".port_spare") ? BAD : ok ? GOOD : MUTED)));
            col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.how." + s.role().name().toLowerCase(java.util.Locale.ROOT)), MUTED)));
            if (s.role() == Works.Role.INTAKE || s.role() == Works.Role.OUTFLOW) {
                List<Map<String, Object>> nums = new ArrayList<>();
                nums.add(Widgets.option("0", Txt.of("works.relicforge.port.numeral.none")));
                for (int k = 1; k <= 4; k++) nums.add(Widgets.option(String.valueOf(k), Txt.of("glyph.relicforge.num_" + k)));
                col.add(Widgets.cycle(NUMERAL, Txt.of("works.relicforge.port.numeral"), nums, String.valueOf(numeral(s.settings().get(NUMERAL))), true));
            }
            if (s.split()) {
                List<Map<String, Object>> ratios = new ArrayList<>();
                for (int k = 1; k <= MAX_RATIO; k++) ratios.add(Widgets.option(String.valueOf(k), Txt.of("works.relicforge.split.ratio." + k)));
                col.add(Widgets.cycle(RATIO, Txt.of("works.relicforge.split.ratio"), ratios, String.valueOf(ratio(s.settings().get(RATIO))), true));
                col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.split.how"), MUTED)));
            }
            if (s.appraise()) {
                double bar = Appraisal.bar(s.settings().get(BAR));
                col.add(Widgets.slider(BAR, Txt.of("works.relicforge.appraise.bar"), Appraisal.MIN_BAR * 100, Appraisal.MAX_BAR * 100,
                        Appraisal.STEP * 100, Math.round(bar * 100), true));
                col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.appraise.how"), MUTED)));
            }
        }
        return new Page(PAGE, Txt.of("works.relicforge.page"), Widgets.column(col));
    }

    /** A Gatehouse's pairings (rf401): which one it opens onto, and a button to unpair it. */
    private static void gate(List<Widget> col, Status s) {
        List<Map<String, Object>> options = new ArrayList<>();
        for (int i = 0; i < s.links().size(); i++) options.add(Widgets.option(String.valueOf(i), s.links().get(i)));
        int pick = gatePick(s.settings().get(GATE), s.links().size());
        boolean lode = s.kind() == ModuleKind.LODESTAR;
        col.add(Widgets.cycle(GATE, Txt.of(lode ? "works.relicforge.lode.pick" : "works.relicforge.gate.pick"), options, String.valueOf(pick), true));
        col.add(Widgets.button(UNLINK, Txt.of(lode ? "works.relicforge.lode.forget" : "works.relicforge.gate.unlink"), true));
    }

    /** The pairing a Gatehouse's setting picks, 0 to {@code links} - 1. */
    public static int gatePick(String setting, int links) {
        try {
            int i = setting == null ? 0 : Integer.parseInt(setting);
            return i < 0 || i >= links ? 0 : i;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void etcher(List<Widget> col, Status s, Map<String, Object> cost, List<Hand> hand) {
        List<Map<String, Object>> ops = new ArrayList<>();
        for (Etching.Op o : Etching.Op.values()) ops.add(Widgets.option(o.id(), Txt.of("works.relicforge.etch.op." + o.id())));
        col.add(Widgets.cycle(OP, Txt.of("works.relicforge.etch.op"), ops, Etching.Op.byId(s.settings().get(OP)).id(), true));
        if (cost == null) {
            col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.etch.hold"), MUTED)));
            return;
        }
        col.add(Widgets.text(cost));
        if (hand.isEmpty()) col.add(Widgets.text(Txt.colored(Txt.of("works.relicforge.etch.nothing"), MUTED)));
        for (int i = 0; i < hand.size(); i++) col.add(Widgets.button(HAND + i, hand.get(i).text(), hand.get(i).affordable()));
    }

    /** How many chunks a Deed Hall grows its estate to: 1 to {@link Estates#MOST}. */
    public static int demesneSize(String value) {
        return (int) Math.max(1, Math.min(Estates.MOST, Math.round(number(value, 1))));
    }

    /** A number from a setting, or {@code fallback}. */
    public static double number(String value, double fallback) {
        if (value == null) return fallback;
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * A setting a page action picks ({@link #OP} or {@link #BAR}), as the value to store, or null when the action isn't
     * a setting (a hand etching is the game side's).
     */
    public static String setting(String widget, String value) {
        if (OP.equals(widget)) return Etching.Op.byId(value).id();
        if (RATIO.equals(widget)) return String.valueOf(ratio(value));
        if (NUMERAL.equals(widget)) return String.valueOf(numeral(value));
        if (QUICK_RADIUS.equals(widget)) return String.valueOf(GrandRules.quickRadius(number(value, GrandRules.QUICK_MIN_R)));
        if (QUICK_RATE.equals(widget)) return String.valueOf(GrandRules.quickRate(number(value, GrandRules.QUICK_MIN_RATE)));
        if (DEMESNE_SIZE.equals(widget)) return String.valueOf(demesneSize(value));
        if (DEMESNE_TIME.equals(widget)) return GrandRules.demesneSky(value, GrandRules.DEMESNE_TIMES);
        if (DEMESNE_WEATHER.equals(widget)) return GrandRules.demesneSky(value, GrandRules.DEMESNE_WEATHERS);
        if (WARD_RADIUS.equals(widget)) return String.valueOf(GrandRules.wardRadius(number(value, GrandRules.WARD_MIN_R)));
        if (widget.startsWith(WARD) && GrandRules.WARD_EFFECTS.contains(widget.substring(WARD.length()))) return String.valueOf("true".equals(value));
        if (widget.startsWith(ConservatorRules.SETTING) && ConservatorRules.Order.byId(widget.substring(ConservatorRules.SETTING.length())) != null) {
            return String.valueOf("true".equals(value));
        }
        if (GATE.equals(widget)) return String.valueOf(gatePick(value, Math.max(GrandRules.GATE_LINKS[2], GrandRules.LODE_BEARINGS)));
        if (BAR.equals(widget)) {
            try {
                return String.valueOf(Appraisal.bar(String.valueOf(Double.parseDouble(value) / 100)));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
