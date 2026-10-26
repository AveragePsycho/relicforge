package com.jams.relicforge.core.ui.panel;

import java.util.Map;

/**
 * A player used a widget (rf83): which page, which widget, and the value (see {@link Widgets}). The
 * server checks it against the panel it would build right now ({@link #check}) before the part that
 * owns the page applies it, so a stale or forged click can never do what the panel doesn't offer.
 */
public record PanelAction(String page, String widget, String value) {
    /** Longest value accepted at all (inputs are capped lower by their own max; a writ's line is the longest). */
    public static final int MAX_VALUE = 2400;

    /**
     * Null when {@code panel} offers this action as it stands, else why not: no such page or widget,
     * a widget nobody can act on, a disabled one, or a value it doesn't offer.
     */
    public String check(Panel panel) {
        Page p = panel.page(page);
        if (p == null) return "no page " + page;
        Widget w = p.body().find(widget);
        if (w == null) return "no widget " + widget;
        if (!Widgets.ACTIVE.contains(w.kind())) return widget + " can't be used";
        if (!w.enabled()) return widget + " is disabled";
        if (value == null || value.length() > (Widgets.WRIT.equals(w.kind()) ? MAX_VALUE : 256)) return "bad value";
        return switch (w.kind()) {
            case Widgets.BUTTON -> null;
            case Widgets.TOGGLE -> value.equals("true") || value.equals("false") ? null : "not a toggle value";
            case Widgets.CHOICE, Widgets.STRIP -> {
                for (Map<String, Object> o : w.options()) {
                    if (value.equals(o.get("value")) && !Boolean.FALSE.equals(o.get("enabled"))) yield null;
                }
                yield "not an option: " + value;
            }
            case Widgets.SLIDER -> {
                double v;
                try {
                    v = Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    yield "not a number";
                }
                double min = w.num("min", 0), max = w.num("max", 1), step = w.num("step", 0);
                if (!(v >= min && v <= max)) yield "out of range";
                if (step > 0 && Math.abs((v - min) / step - Math.rint((v - min) / step)) > 1e-6) yield "off the step";
                yield null;
            }
            case Widgets.INPUT -> value.length() <= (int) w.num("max", 32) && value.chars().noneMatch(Character::isISOControl)
                    ? null : "too long";
            case Widgets.SLATE -> com.jams.relicforge.core.rune.Stroke.decode(value) != null ? null : "not a stroke";
            case Widgets.WRIT -> com.jams.relicforge.core.rune.Stroke.decode(value, com.jams.relicforge.core.rune.works.WritPanel.LINE_CHARS) != null
                    ? null : "not a stroke";
            case Widgets.WRIT_GRID -> value.matches("-?\\d{1,3},-?\\d{1,3}") ? null : "not a cell";
            default -> "can't be used";
        };
    }

    /** The widget it names in {@code panel} (after {@link #check} passed). */
    public Widget target(Panel panel) {
        Page p = panel.page(page);
        return p == null ? null : p.body().find(widget);
    }

    /** Whether it only changes what the panel shows (a "view" choice or strip). */
    public boolean viewOnly(Panel panel) {
        Widget w = target(panel);
        return w != null && w.bool("view", false);
    }
}
