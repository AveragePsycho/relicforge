package com.jams.relicforge.core.release;

import com.jams.relicforge.core.rite.ReleaseRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Release relic's spirit page (G, core.rite.ReleaseRite): who the spirit is (once it has told you), the stages you've
 * learned and what the next one asks, the duel that teaches it (or a spar for one more technique), and which techniques
 * the blade's presses use. Pure, like the ossuary page: built and applied here, so tests prove each action does what it
 * says. Challenges and seals are handed back as a {@link Result#command} for the runtime to carry out.
 */
public final class SpiritPanel {
    private SpiritPanel() {}

    public static final String PAGE = "spirit";
    public static final String CHALLENGE = "challenge", SPAR = "spar", SEAL = "seal", PRIMARY = "primary", SECONDARY = "secondary",
            FULL = "full", STAGES = "stages";
    /** What the runtime must do after an action: start a duel for a stage, start a spar, seal the blade, or nothing. */
    public static final String DO_CHALLENGE = "challenge:", DO_SPAR = "spar:", DO_SEAL = "seal";
    private static final int LEARNED = 0xF2D27A, NEXT = 0xCFC6B4, LOCKED = 0x6E665A, MUTED = 0x8A8070;

    /**
     * Where the player stands, for the page.
     *
     * @param level    the relic's level
     * @param now      game time
     * @param active   the stage released now (0: sealed)
     * @param duelHere the spirit can be fought from here (not inside the mod's own dimensions, not in a fight already)
     */
    public record Info(int level, long now, int active, boolean duelHere) {}

    /** The stage a challenge would teach, or 0 when there's none left to learn. */
    public static int nextStage(SpiritBond bond, Rite rite) {
        int next = bond.learned() + 1;
        return next <= ReleaseRite.stages(rite) ? next : 0;
    }

    /** Whether a challenge can start now; otherwise the reason (a lang key under panel.relicforge.spirit.why.). */
    public static String challengeRefusal(SpiritBond bond, Rite rite, Info info) {
        int next = nextStage(bond, rite);
        if (next == 0) return "mastered";
        if (info.level() < ReleaseRules.STAGE_LEVEL[next]) return "level";
        return common(bond, info);
    }

    public static String sparRefusal(SpiritBond bond, Rite rite, Info info) {
        if (bond.learned() == 0) return "unlearned";
        if (bond.sparStage(rite.flag("alone")) == 0) return "full";
        return common(bond, info);
    }

    private static String common(SpiritBond bond, Info info) {
        if (info.active() > 0) return "released";
        if (bond.resting(info.now())) return "resting";
        if (!info.duelHere()) return "here";
        return "";
    }

    public static Page page(SpiritBond bond, Rite rite, Info info) {
        boolean alone = rite.flag("alone");
        int stages = ReleaseRite.stages(rite), next = nextStage(bond, rite);

        // The spirit: its name once it has given it, the duels so far, the stages.
        List<Widget> spirit = new ArrayList<>();
        spirit.add(Widgets.heading(bond.named() ? Txt.of("panel.relicforge.spirit.named", rite.str("name", "")) : Txt.of("panel.relicforge.spirit.nameless")));
        if (bond.named()) spirit.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.spirit.call", rite.str("call", ""), rite.str("name", "")), MUTED)));
        spirit.add(Widgets.text(Txt.of("panel.relicforge.spirit.bond", bond.wins(), bond.losses())));
        List<Map<String, Object>> track = new ArrayList<>();
        for (int s = ReleaseRules.SEALED; s <= stages; s++) {
            Map<String, Object> tile = Widgets.option(Integer.toString(s), Txt.of("release.relicforge.stage." + ReleaseRules.STAGES.get(s)));
            tile.put("color", (double) (s <= bond.learned() ? LEARNED : s == next ? NEXT : LOCKED));
            track.add(tile);
        }
        spirit.add(Widgets.strip(STAGES, track, Integer.toString(Math.max(info.active(), 0)), 18).with("view", true));
        if (next > 0) {
            spirit.add(Widgets.text(Txt.of("panel.relicforge.spirit.next", Txt.of("release.relicforge.stage." + ReleaseRules.STAGES.get(next)),
                    ReleaseRules.STAGE_LEVEL[next])));
        }
        String why = challengeRefusal(bond, rite, info);
        spirit.add(Widgets.button(CHALLENGE, next > 0 ? Txt.of("panel.relicforge.spirit.challenge",
                Txt.of("release.relicforge.stage." + ReleaseRules.STAGES.get(next))) : Txt.of("panel.relicforge.spirit.mastered"), why.isEmpty()));
        String sparWhy = sparRefusal(bond, rite, info);
        spirit.add(Widgets.button(SPAR, Txt.of("panel.relicforge.spirit.spar"), sparWhy.isEmpty()));
        String shown = !why.isEmpty() && !why.equals("mastered") ? why : !sparWhy.isEmpty() && bond.learned() > 0 ? sparWhy : "";
        if (shown.equals("resting")) {
            double left = (bond.restUntil() - info.now()) / 20.0;
            spirit.add(Widgets.gauge(Txt.of("panel.relicforge.spirit.why.resting", (long) Math.ceil(left)), left, ReleaseRules.DUEL_REST_SECONDS, MUTED));
        } else if (!shown.isEmpty()) {
            spirit.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.spirit.why." + shown,
                    next > 0 ? ReleaseRules.STAGE_LEVEL[next] : 0), MUTED)));
        }

        // The techniques its presses use.
        List<Widget> arts = new ArrayList<>();
        arts.add(Widgets.heading(Txt.of("panel.relicforge.spirit.techniques")));
        if (bond.learned() == 0) arts.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.spirit.no_techniques"), MUTED)));
        if (bond.learned() >= ReleaseRules.RELEASE) {
            arts.add(Widgets.text(Txt.of("panel.relicforge.spirit.slots", Txt.of("release.relicforge.stage.release"),
                    bond.release().size(), ReleaseRules.slots(ReleaseRules.RELEASE, alone))));
            arts.add(Widgets.cycle(PRIMARY, Txt.of("panel.relicforge.spirit.primary"), options(bond.release(), false),
                    bond.primaryArt(), bond.release().size() > 1));
            // With the Full Release learned, sneak-cast climbs to it, so the second technique moves to the Full Release's
            // sneak-cast (until Union takes that too).
            boolean climbs = bond.learned() >= ReleaseRules.FULL, lost = bond.learned() >= ReleaseRules.UNION;
            List<String> others = new ArrayList<>(bond.release());
            others.remove(bond.primaryArt());
            arts.add(Widgets.cycle(SECONDARY, Txt.of(lost ? "panel.relicforge.spirit.secondary.union"
                    : climbs ? "panel.relicforge.spirit.secondary.climbs" : "panel.relicforge.spirit.secondary"),
                    options(others, true), bond.secondaryArt(), !lost && !others.isEmpty()));
        }
        if (bond.learned() >= ReleaseRules.FULL) {
            arts.add(Widgets.text(Txt.of("panel.relicforge.spirit.slots", Txt.of("release.relicforge.stage.full"),
                    bond.full().size(), ReleaseRules.slots(ReleaseRules.FULL, alone))));
            arts.add(Widgets.cycle(FULL, Txt.of("panel.relicforge.spirit.full"), options(bond.full(), false), bond.fullArt(), bond.full().size() > 1));
        }
        if (bond.learned() >= ReleaseRules.UNION) {
            arts.add(Widgets.text(Txt.of("panel.relicforge.spirit.union", art(bond.unionArt()))));
        }
        arts.add(Widgets.spacer(4));
        arts.add(Widgets.button(SEAL, Txt.of("panel.relicforge.spirit.seal"), info.active() > 0).with("style", "danger"));

        return new Page(PAGE, Txt.of("panel.relicforge.spirit"), Widgets.row(new double[] {1.1, 1.2}, Widgets.column(spirit), Widgets.column(arts)));
    }

    private static List<Map<String, Object>> options(List<String> arts, boolean none) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (none) out.add(Widgets.option("", Txt.of("panel.relicforge.spirit.secondary.none")));
        for (String a : arts) out.add(Widgets.option(a, art(a)));
        return out;
    }

    /** A technique's name: the martial art's delivery name. */
    private static Map<String, Object> art(String id) {
        return Txt.of("relicforge.delivery." + id);
    }

    /** What an action did: the bond after it, and what the runtime must do ("" for nothing). */
    public record Result(SpiritBond bond, String command) {}

    /** {@code action} (already checked against the page) applied. */
    public static Result apply(SpiritBond bond, Rite rite, PanelAction action, Info info) {
        String w = action.widget(), v = action.value();
        return switch (w) {
            case CHALLENGE -> challengeRefusal(bond, rite, info).isEmpty()
                    ? new Result(bond, DO_CHALLENGE + nextStage(bond, rite)) : new Result(bond, "");
            case SPAR -> sparRefusal(bond, rite, info).isEmpty()
                    ? new Result(bond, DO_SPAR + bond.sparStage(rite.flag("alone"))) : new Result(bond, "");
            case SEAL -> new Result(bond, info.active() > 0 ? DO_SEAL : "");
            case PRIMARY -> new Result(bond.release().contains(v) ? bond.withPrimary(v) : bond, "");
            case SECONDARY -> new Result(v.isEmpty() || (bond.release().contains(v) && !v.equals(bond.primaryArt()))
                    ? bond.withSecondary(v) : bond, "");
            case FULL -> new Result(bond.full().contains(v) ? bond.withFull(v) : bond, "");
            default -> new Result(bond, "");
        };
    }
}
