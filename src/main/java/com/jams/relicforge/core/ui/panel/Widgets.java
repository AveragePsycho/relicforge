package com.jams.relicforge.core.ui.panel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every kind of panel widget and what it takes (rf83). Texts are {@link Txt}s. Widgets with an id
 * send a {@link PanelAction} when used; its value is described with each kind.
 *
 * <pre>
 *   column   [gap, card, title]    children stacked top to bottom; card: drawn as a plate with its title over them
 *   row      [weights, gap]        children side by side, widths in proportion to weights (default equal)
 *   heading  [text]                a carved title line
 *   text     [text, item]          wrapped text; item: an item id drawn as an icon before it
 *   button   [text, confirm, style]   value "": pressed. confirm: asks twice. style: "primary", "danger"
 *   choice   [label, options, selected, style, view]   value: the picked option's value.
 *                                  style "list" (rows, default) or "cycle" (one line, click to step)
 *   toggle   [text, on]            value "true" / "false"
 *   slider   [label, min, max, step, value]   value: the number
 *   input    [label, value, max]   value: the text typed (at most max characters)
 *   gauge    [text, value, max, color]    a filled bar
 *   pips     [count, at, color]    a row of small squares, the first {@code at} lit (a writ's beats)
 *   preview  [type, data, height]  type "body": a Facsimile body (data: its genome as JSON), turning with the mouse;
 *                                  "clay": a clay figure (data: design id|rgb), turning likewise; "map": an Atlas map
 *   strip    [options, selected, view, height]   tiles side by side (option "w": relative width); value: a tile's value
 *   spacer   [height]
 *   slate    [block, carved, draft, height]   the rune lattice over a block face (core.rune.Slate): carved and
 *                                  draft strokes (Stroke.encode); value: one new stroke, encoded
 *   writ     [block, wall, carved, marks, draft, height]   a module's whole wall (core.rune.works.WritLattice): its
 *                                  blocks ("a,b" spots), lines cut with how each reads (Writs.LIT...), lines pencilled;
 *                                  value: one new line, encoded
 *   writgrid [block, wall, cells, path, picked, error, seal, height]   a writ-language writ's wall
 *                                  (core.rune.works.WritPage): blocks ("a,b"), cells cut ("c,r,look,stroke"), the quill's
 *                                  path ("c,r" in order), the picked, failing and seal cells; value: a cell, "c,r"
 * </pre>
 *
 * Any widget takes "enabled" (false: shown greyed, refuses actions). A choice or strip with "view"
 * true only changes what the panel shows (which room is open, say): the server keeps it for this
 * player's panel instead of changing the relic.
 */
public final class Widgets {
    private Widgets() {}

    public static final String COLUMN = "column", ROW = "row", HEADING = "heading", TEXT = "text", BUTTON = "button",
            CHOICE = "choice", TOGGLE = "toggle", SLIDER = "slider", INPUT = "input", GAUGE = "gauge", PREVIEW = "preview",
            STRIP = "strip", SPACER = "spacer", SLATE = "slate", WRIT = "writ", WRIT_GRID = "writgrid", PIPS = "pips";

    /** Kinds a player can act on. */
    public static final List<String> ACTIVE = List.of(BUTTON, CHOICE, TOGGLE, SLIDER, INPUT, STRIP, SLATE, WRIT, WRIT_GRID);

    private static Widget w(String kind, String id, Object... kv) {
        Map<String, Object> p = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) p.put((String) kv[i], kv[i + 1]);
        return new Widget(kind, id, p, List.of());
    }

    public static Widget column(Widget... children) {
        return new Widget(COLUMN, "", Map.of(), Arrays.asList(children));
    }

    public static Widget column(List<Widget> children) {
        return new Widget(COLUMN, "", Map.of(), children);
    }

    /** A column drawn as a titled plate (the writ page's cards). */
    public static Widget card(Map<String, Object> title, List<Widget> children) {
        return new Widget(COLUMN, "", Map.of("card", true, "title", title), children);
    }

    public static Widget pips(int count, int at, int rgb) {
        return w(PIPS, "", "count", (double) count, "at", (double) at, "color", (double) (rgb & 0xFFFFFF));
    }

    public static Widget row(Widget... children) {
        return new Widget(ROW, "", Map.of(), Arrays.asList(children));
    }

    /** Side by side with these relative widths (one per child). */
    public static Widget row(double[] weights, Widget... children) {
        List<Object> ws = new ArrayList<>();
        for (double d : weights) ws.add(d);
        return new Widget(ROW, "", Map.of("weights", ws), Arrays.asList(children));
    }

    public static Widget heading(Map<String, Object> text) {
        return w(HEADING, "", "text", text);
    }

    public static Widget text(Map<String, Object> text) {
        return w(TEXT, "", "text", text);
    }

    public static Widget button(String id, Map<String, Object> text, boolean enabled) {
        return w(BUTTON, id, "text", text, "enabled", enabled);
    }

    /** One option of a choice, or one tile of a strip. */
    public static Map<String, Object> option(String value, Map<String, Object> text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", value);
        m.put("text", text);
        return m;
    }

    public static Widget choice(String id, Map<String, Object> label, List<Map<String, Object>> options, String selected,
            boolean enabled) {
        return w(CHOICE, id, "label", label, "options", List.copyOf(options), "selected", selected, "enabled", enabled);
    }

    /** A choice shown as one line that steps through its options. */
    public static Widget cycle(String id, Map<String, Object> label, List<Map<String, Object>> options, String selected,
            boolean enabled) {
        return choice(id, label, options, selected, enabled).with("style", "cycle");
    }

    public static Widget toggle(String id, Map<String, Object> text, boolean on, boolean enabled) {
        return w(TOGGLE, id, "text", text, "on", on, "enabled", enabled);
    }

    public static Widget slider(String id, Map<String, Object> label, double min, double max, double step, double value,
            boolean enabled) {
        return w(SLIDER, id, "label", label, "min", min, "max", max, "step", step, "value", value, "enabled", enabled);
    }

    public static Widget input(String id, Map<String, Object> label, String value, int max, boolean enabled) {
        return w(INPUT, id, "label", label, "value", value, "max", (double) max, "enabled", enabled);
    }

    public static Widget gauge(Map<String, Object> text, double value, double max, int rgb) {
        return w(GAUGE, "", "text", text, "value", value, "max", max, "color", (double) (rgb & 0xFFFFFF));
    }

    public static Widget preview(String type, String data, int height) {
        return w(PREVIEW, "", "type", type, "data", data, "height", (double) height);
    }

    /** Tiles side by side; each option may carry "w" (relative width) and "color". */
    public static Widget strip(String id, List<Map<String, Object>> tiles, String selected, int height) {
        return w(STRIP, id, "options", List.copyOf(tiles), "selected", selected, "height", (double) height);
    }

    /** A slate showing block {@code block}'s face (its registry id) with strokes cut and pencilled in. */
    public static Widget slate(String id, String block, List<String> carved, List<String> draft, int height, boolean enabled) {
        return w(SLATE, id, "block", block, "carved", List.copyOf(carved), "draft", List.copyOf(draft), "height", (double) height,
                "enabled", enabled);
    }

    /** A writ's wall (design automation/inscriptions/writs-design.md): its blocks, its lines cut and how they read, lines pencilled in. */
    public static Widget writ(String id, String block, List<String> wall, List<String> carved, List<Object> marks, List<String> draft, int height,
                              boolean enabled) {
        return writ(id, block, wall, carved, marks, draft, List.of(), height, enabled);
    }

    /** {@link #writ}, with a stencil's lines laid faintly under it to trace ({@code ghost}). */
    public static Widget writ(String id, String block, List<String> wall, List<String> carved, List<Object> marks, List<String> draft,
                              List<String> ghost, int height, boolean enabled) {
        return w(WRIT, id, "block", block, "wall", List.copyOf(wall), "carved", List.copyOf(carved), "marks", List.copyOf(marks),
                "draft", List.copyOf(draft), "ghost", List.copyOf(ghost), "height", (double) height, "enabled", enabled);
    }

    /** A writ-language writ's wall: its cells and their glyphs, the quill's path, the picked cell. */
    public static Widget writGrid(String id, String block, List<String> wall, List<String> cells, List<String> path, String picked, String error,
                                  String seal, int height, boolean enabled) {
        return w(WRIT_GRID, id, "block", block, "wall", List.copyOf(wall), "cells", List.copyOf(cells), "path", List.copyOf(path),
                "picked", picked, "error", error, "seal", seal, "height", (double) height, "enabled", enabled);
    }

    public static Widget spacer(int height) {
        return w(SPACER, "", "height", (double) height);
    }
}
