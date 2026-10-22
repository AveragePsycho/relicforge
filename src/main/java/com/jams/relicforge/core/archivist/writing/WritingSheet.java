package com.jams.relicforge.core.archivist.writing;

import java.util.List;
import java.util.Map;

/**
 * A draft read through the rules: every line of the writing in order, what each may take now, and the draft with
 * whatever no longer fits taken out ({@link #draft}). The screen draws it; the server only writes a draft whose sheet is
 * {@link #complete} and which needed nothing taken out.
 *
 * @param draft    the draft as the rules leave it
 * @param lines    every line, in the order they are written
 * @param complete every required line is filled
 */
public record WritingSheet(WritingDraft draft, List<Line> lines, boolean complete) {
    public WritingSheet {
        lines = List.copyOf(lines);
    }

    /** How a line is written. */
    public enum Form {
        /** One of {@link Line#options}. */
        CHOICE,
        /** A number from {@link Line#min} to {@link Line#max}. */
        NUMBER,
        /** One of a run of candidates, 0 to {@link Line#max}: the signature, turned through like pages. */
        CYCLE,
        /** Free text: the name. */
        TEXT
    }

    /** What a line's options name, so the screen can word them (an axis entry, a rank, a calamity...). */
    public enum Topic {
        RANK, ROLE, DELIVERY, FORM, TRIGGER, BOON, PAYLOAD, MOTIF, MODIFIER, ELEMENT, SHIFT, POTENCY, CALAMITY, BARGAIN,
        SIGNATURE, NAME,
        KIND, BASE, MATERIAL, QUALITY, AFFIX, ROLL,
        /** rf490: a material alloyed in besides the base metal, and how many units of each. */
        ALLOY, UNITS
    }

    /**
     * One line.
     *
     * @param id       its key in the draft
     * @param topic    what it is
     * @param slot     which of its topic's lines it is (payload 0, 1...; a roll's stat line), 0 for most
     * @param form     how it's written
     * @param options  for a choice, what it may take now, in the pool's order
     * @param chosen   its value now ("" for nothing)
     * @param required the piece can't be written while it's empty
     * @param open     every required line above it is filled (the screen greys the rest: their options follow from
     *                 what's above)
     * @param min      for a number, its least; for a cycle, 0
     * @param max      for a number, its most; for a cycle, the last candidate
     * @param detail   extra words for the line: a roll's stat id, a shift's level ("5"), or ""
     */
    public record Line(String id, Topic topic, int slot, Form form, List<String> options, String chosen, boolean required, boolean open,
                       double min, double max, String detail) {
        public Line {
            options = List.copyOf(options);
            chosen = chosen == null ? "" : chosen;
            detail = detail == null ? "" : detail;
        }

        public boolean filled() {
            return !chosen.isEmpty();
        }

        public static Line choice(String id, Topic topic, int slot, List<String> options, String chosen, boolean required) {
            return new Line(id, topic, slot, Form.CHOICE, options, chosen, required, true, 0, 0, "");
        }

        public static Line number(String id, Topic topic, int slot, double min, double max, double value, String detail) {
            return new Line(id, topic, slot, Form.NUMBER, List.of(), WritingDraft.format(value), false, true, min, max, detail);
        }

        Line opened(boolean open) {
            return new Line(id, topic, slot, form, options, chosen, required, open, min, max, detail);
        }

        Line withDetail(String d) {
            return new Line(id, topic, slot, form, options, chosen, required, open, min, max, d);
        }
    }

    /** The line with this id, or null. */
    public Line line(String id) {
        for (Line l : lines) if (l.id().equals(id)) return l;
        return null;
    }

    /** Builds a sheet, working out which lines are open: those with every required line above them filled. */
    static WritingSheet of(WritingDraft.Kind kind, long seed, Map<String, String> cleaned, List<Line> lines) {
        java.util.ArrayList<Line> out = new java.util.ArrayList<>();
        boolean open = true, complete = true;
        for (Line l : lines) {
            out.add(l.opened(open));
            if (l.required() && !l.filled()) {
                open = false;
                complete = false;
            }
        }
        return new WritingSheet(new WritingDraft(kind, seed, cleaned), out, complete);
    }
}
