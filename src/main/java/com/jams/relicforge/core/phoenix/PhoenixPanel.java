package com.jams.relicforge.core.phoenix;

import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A Phoenix relic's page on its relic panel (the G key): awake or sleeping (and how much play is left), the embers, how
 * long its bearer is still Ashen, and the ash with the resistance each cause gives (any record can be scattered). Pure:
 * the runtime passes what it knows and saves what {@link #apply} returns.
 */
public final class PhoenixPanel {
    private PhoenixPanel() {}

    public static final String PAGE = "phoenix";
    public static final String SCATTER = "scatter:";
    public static final int FLAME_RGB = 0xF28A2E, ASH_RGB = 0x9A938A, EMBER_RGB = 0xE0502A, MUTED = 0x8A8070;

    /** Damage kinds with a name of their own on the page; anything else is named from its id. */
    static final Set<String> NAMED = Set.of("fall", "lava", "fire", "drown", "starve", "magic", "explosion", "wither", "freeze",
            "lightning", "cactus", "falling", "wall", "void", "thorns", "sonic", "poison", "suffocate");

    /** @param ashenLeft ticks its bearer is still Ashen (0: not) */
    public static Page page(Ashes a, PhoenixSpec spec, int ashenLeft) {
        List<Widget> col = new ArrayList<>();
        if (a.asleep()) {
            col.add(Widgets.gauge(Txt.of("panel.relicforge.phoenix.asleep", PhoenixRules.clock(a.sleepTicks())),
                    spec.sleepTicks() - a.sleepTicks(), spec.sleepTicks(), ASH_RGB));
        } else {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.phoenix.awake"), FLAME_RGB)));
        }
        col.add(Widgets.gauge(Txt.of("panel.relicforge.phoenix.embers", a.embers(), Ashes.MAX_EMBERS,
                SignatureText.percent(spec.heat(a.embers()) - 1)), a.embers(), Ashes.MAX_EMBERS, EMBER_RGB));
        if (ashenLeft > 0) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.phoenix.ashen", PhoenixRules.clock(ashenLeft)), ASH_RGB)));
        }
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.phoenix.rebirths", a.rebirths()), MUTED)));

        col.add(Widgets.heading(Txt.of("panel.relicforge.phoenix.ash", a.ash().size(), Ashes.MAX_ASH)));
        if (!spec.gifts()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.phoenix.no_gifts"), MUTED)));
        } else if (a.ash().isEmpty()) {
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.phoenix.no_ash"), MUTED)));
        } else {
            for (int i = 0; i < a.ash().size(); i++) {
                String cause = a.ash().get(i);
                double resist = 1 - spec.resistMultiplier(a.records(cause));
                col.add(Widgets.row(new double[] {2.2, 1},
                        Widgets.text(Txt.of("panel.relicforge.phoenix.ash_line", causeName(cause), SignatureText.percent(resist))),
                        Widgets.button(SCATTER + i, Txt.of("panel.relicforge.phoenix.scatter"), true).with("confirm", true)));
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.phoenix"), Widgets.column(col));
    }

    /** The relic after {@code action} (already checked against the page). */
    public static Ashes apply(Ashes a, PanelAction action) {
        String w = action.widget();
        if (w.startsWith(SCATTER)) {
            try {
                return a.scattered(Integer.parseInt(w.substring(SCATTER.length())));
            } catch (NumberFormatException e) {
                return a;
            }
        }
        return a;
    }

    /** A cause of death as the page names it: a creature ("by:minecraft:zombie") or a kind of harm ("dmg:fall"). */
    public static Map<String, Object> causeName(String cause) {
        if (cause.startsWith("by:")) {
            String id = cause.substring(3);
            int colon = id.indexOf(':');
            return colon < 0 ? Txt.lit(id) : Txt.of("entity." + id.substring(0, colon) + "." + id.substring(colon + 1).replace('/', '.'));
        }
        String kind = cause.startsWith("dmg:") ? cause.substring(4) : cause;
        if (NAMED.contains(kind)) return Txt.of("panel.relicforge.phoenix.cause." + kind);
        String plain = kind.replace('_', ' ').replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        return Txt.lit(plain.isEmpty() ? "?" : Character.toUpperCase(plain.charAt(0)) + plain.substring(1));
    }

    /**
     * The cause a damage kind (its message id) is kept as: the names the page knows for the common ones ("inFire" and
     * "onFire" are both fire), otherwise the id itself.
     */
    public static String kindOf(String msgId) {
        return switch (msgId) {
            case "inFire", "onFire", "hotFloor", "fireworks" -> "dmg:fire";
            case "lightningBolt" -> "dmg:lightning";
            case "fallingBlock", "fallingStalactite", "anvil" -> "dmg:falling";
            case "flyIntoWall" -> "dmg:wall";
            case "outOfWorld", "outsideBorder" -> "dmg:void";
            case "sonic_boom" -> "dmg:sonic";
            case "inWall", "cramming" -> "dmg:suffocate";
            case "explosion", "explosion.player", "badRespawnPoint", "fireball", "witherSkull" -> "dmg:explosion";
            case "sweetBerryBush", "cactus", "stalagmite" -> "dmg:cactus";
            case "indirectMagic" -> "dmg:magic";
            default -> "dmg:" + msgId;
        };
    }
}
