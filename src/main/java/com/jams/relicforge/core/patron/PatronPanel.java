package com.jams.relicforge.core.patron;

import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.ui.panel.Widget;
import com.jams.relicforge.core.ui.panel.Widgets;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * A patron relic's page on its relic panel (the G key): who it is and its mood, its favour, beseeching a boon (and at
 * Mythic calling it), what it likes and the offerings you carry, the deed it asks for, and its gifts. Pure: the
 * runtime (patron.PatronService) says what it knows and carries out the button pressed.
 */
public final class PatronPanel {
    private PatronPanel() {}

    public static final String PAGE = "patron";
    public static final String BOON = "boon", CALL = "call", PETITION = "petition", ACCEPT = "accept", REFUSE = "refuse",
            ABANDON = "abandon", OFFER = "offer_";
    /** Offerings listed at most. */
    public static final int MAX_OFFERS = 6;
    private static final int MUTED = 0x8A8070, GOOD = 0x8FD07F, WARN = 0xE0A040, BAD = 0xD05050;

    /** An offering the bearer carries: the item, how many, and what one is worth. */
    public record Carried(String item, int count, double each) {}

    /**
     * @param carried what they carry that it likes (the runtime looks), best first
     * @param called  whether it's out on the field now
     */
    public static Page page(PatronSpec spec, Pact pact, long now, List<Carried> carried, boolean called) {
        PatronKind k = spec.patron();
        double favour = pact.favourAt(now, spec);
        Pact.Mood mood = pact.mood(now, spec);
        List<Widget> col = new ArrayList<>();
        col.add(Widgets.heading(Txt.lit(spec.fullName())));
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.about." + k.id()), MUTED)));
        col.add(Widgets.gauge(Txt.of("panel.relicforge.patron.favour", (int) Math.floor(favour), (int) PatronSpec.MAX,
                Txt.of("panel.relicforge.patron.mood." + mood.id())), favour, PatronSpec.MAX, k.tint()));
        if (pact.grievance() > 0) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.grievance", pact.grievance()), BAD)));

        // Boon and call.
        boolean wrathful = mood == Pact.Mood.WRATHFUL;
        Widget boon = Widgets.button(BOON, Txt.of("panel.relicforge.patron.beseech", Txt.number(spec.boonCost())),
                !wrathful && favour + 1e-9 >= spec.boonCost()).with("style", "primary");
        if (spec.callable()) {
            Widget call = Widgets.button(CALL, Txt.of("panel.relicforge.patron.call", Txt.number(spec.callCost())),
                    !wrathful && !called && favour + 1e-9 >= spec.callCost());
            col.add(Widgets.row(boon, call));
        } else {
            col.add(boon);
        }
        col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.boon", (int) Math.round(spec.boonSeconds() * mood.boon)), MUTED)));
        for (PatronKind.Effect e : k.boon()) col.add(Widgets.text(effect(e, spec.boonBoost())));
        if (wrathful) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.wrathful"), BAD)));

        // What it likes.
        col.add(Widgets.heading(Txt.of("panel.relicforge.patron.likes")));
        col.add(Widgets.text(Txt.of("panel.relicforge.patron.kills", category(k.likes().get(0)), category(k.likes().get(1)))));
        if (carried.isEmpty()) {
            List<String> best = k.offerings().entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()
                    .thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).limit(3).toList();
            col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.bring", item(best.get(0)), item(best.get(1)), item(best.get(2))), MUTED)));
        } else {
            for (int i = 0; i < Math.min(MAX_OFFERS, carried.size()); i++) {
                Carried c = carried.get(i);
                col.add(Widgets.button(OFFER + i, Txt.of("panel.relicforge.patron.offer", item(c.item()), c.count(),
                        Txt.number(Math.round(c.each() * c.count() * spec.gain() * 10) / 10.0)), true));
            }
        }

        // Its deed.
        if (spec.requests()) {
            col.add(Widgets.heading(Txt.of("panel.relicforge.patron.deeds", pact.done())));
            PatronRequest r = pact.request();
            if (r == null) {
                col.add(Widgets.button(PETITION, Txt.of("panel.relicforge.patron.petition"), true));
            } else {
                col.add(Widgets.text(ask(r)));
                if (!r.accepted()) {
                    col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.reward", Txt.number(r.reward() * spec.gain())), MUTED)));
                    col.add(Widgets.row(Widgets.button(ACCEPT, Txt.of("panel.relicforge.patron.accept"), true).with("style", "primary"),
                            Widgets.button(REFUSE, Txt.of("panel.relicforge.patron.refuse", Txt.number(Pact.REFUSED)), true)));
                } else {
                    double got = r.type().equals(PatronRequest.KEEP) ? r.progress() / 60.0 : r.progress();
                    double need = r.type().equals(PatronRequest.KEEP) ? r.needed() / 60.0 : r.needed();
                    col.add(Widgets.gauge(Txt.of("panel.relicforge.patron.progress", Txt.number(Math.floor(got * 10) / 10.0), Txt.number(need)),
                            r.fraction(now), 1, GOOD));
                    long left = Math.max(0, r.deadline() - now);
                    col.add(Widgets.row(new double[] {1.6, 1},
                            Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.left", Txt.number(Math.ceil(left / 1200.0))), MUTED)),
                            Widgets.button(ABANDON, Txt.of("panel.relicforge.patron.abandon"), true).with("style", "danger").with("confirm", true)));
                }
            }
        }

        // Its gifts.
        int max = Math.min(spec.gifts(), k.gifts().size());
        if (max > 0) {
            int active = pact.giftsActive(now, spec);
            col.add(Widgets.heading(Txt.of("panel.relicforge.patron.gifts", Math.min(pact.gifts(), max), max)));
            for (int i = 0; i < max; i++) {
                Map<String, Object> name = effect(k.gifts().get(i), 0);
                if (i < active) col.add(Widgets.text(Txt.colored(name, GOOD)));
                else if (i < pact.gifts()) col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.withheld", name), WARN)));
                else col.add(Widgets.text(Txt.colored(Txt.of("panel.relicforge.patron.locked", name), MUTED)));
            }
        }
        return new Page(PAGE, Txt.of("panel.relicforge.patron"), Widgets.column(col));
    }

    /** "Slay 8 undead", "Go to the Nether", "Take no damage for 4 minutes", "Bring 9 Cod". */
    public static Map<String, Object> ask(PatronRequest r) {
        return switch (r.type()) {
            case PatronRequest.SLAY -> Txt.of("panel.relicforge.patron.ask.slay", r.needed(), category(r.target()));
            case PatronRequest.VISIT -> Txt.of("panel.relicforge.patron.ask.visit", Txt.of("patron.relicforge.place." + r.target()));
            case PatronRequest.KEEP -> Txt.of("panel.relicforge.patron.ask.keep." + r.target(), Txt.number(r.needed() / 60.0));
            default -> Txt.of("panel.relicforge.patron.ask.offer", r.needed(), item(r.target()));
        };
    }

    public static Map<String, Object> category(String c) {
        return Txt.of("patron.relicforge.category." + c);
    }

    /** An item by id, by its vanilla translation key. */
    public static Map<String, Object> item(String id) {
        int colon = id.indexOf(':');
        return Txt.of("item." + id.substring(0, Math.max(0, colon)) + "." + id.substring(colon + 1));
    }

    /** "Strength II". */
    public static Map<String, Object> effect(PatronKind.Effect e, int boost) {
        int colon = e.id().indexOf(':');
        Map<String, Object> name = Txt.of("effect." + e.id().substring(0, Math.max(0, colon)) + "." + e.id().substring(colon + 1));
        int level = e.amplifier() + boost + 1;
        return level <= 1 ? name : Txt.of("panel.relicforge.patron.effect", name, Txt.of("enchantment.level." + level));
    }

    /** Offerings best first (most favour in all). */
    public static List<Carried> sorted(List<Carried> carried) {
        List<Carried> out = new ArrayList<>(carried);
        out.sort(Comparator.comparingDouble((Carried c) -> -c.each() * c.count()).thenComparing(Carried::item));
        return out;
    }
}
