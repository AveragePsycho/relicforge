package com.jams.relicforge.core.viewer;

import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.WorksRules;

import java.util.ArrayList;
import java.util.List;

/**
 * What the recipe viewer (JEI, which EMI shows too) lists for the mod's own crafts, worked out from the same data the
 * game uses (create-tier plan 02). Pure: the Minecraft side turns ids into stacks and hands JEI the rows.
 *
 * <p>The viewer shows only what a player learns by working a thing once: what goes in and what comes out, at what odds.
 * Nothing secret is listed here.
 */
public final class ViewerRecipes {
    private ViewerRecipes() {}

    /**
     * One output. {@code source} is the metal a grit-like item carries (its smelted item's id), else empty;
     * {@code chance} is 0 to 1.
     */
    public record Out(String item, String source, int count, double chance) {
        public Out {
            source = source == null ? "" : source;
        }

        public static Out of(WorksRules.Output o) {
            return new Out(o.item(), "", o.count(), o.chance());
        }

        /** The chance as the viewer prints it under the slot ("30%"), or empty for a sure thing. */
        public String chanceLabel() {
            return ViewerRecipes.chanceLabel(chance);
        }
    }

    /**
     * One Runeworks working. {@code inputs} are item ids or "#tag"s, any one of which works ({@code count} of it at a
     * time); {@code rich} when it is the module's Deed III craft, worked with a flask pressed Rich.
     */
    public record WorksRecipe(String op, boolean rich, List<String> inputs, int count, List<Out> outputs) {
        public WorksRecipe {
            inputs = List.copyOf(inputs);
            outputs = List.copyOf(outputs);
        }
    }

    /** The grit a Crushing Wheel makes from raw ore, and the dust its Deed III makes, as the game names them. */
    public static final String GRIT = "relicforge:grit", DUST = "relicforge:dust";

    /** Most outputs a Works row shows (the widest data recipe has three). */
    public static final int MAX_OUTPUTS = 4;

    /** The data's recipes for {@code op} ("crush", "press"...), plain ones first, then its "_rich" ones. */
    public static List<WorksRecipe> works(ProcessBook book, String op) {
        List<WorksRecipe> out = new ArrayList<>();
        for (ProcessBook.Recipe r : book.recipes(op)) out.add(row(op, false, r));
        for (ProcessBook.Recipe r : book.recipes(op + "_rich")) out.add(row(op, true, r));
        return out;
    }

    private static WorksRecipe row(String op, boolean rich, ProcessBook.Recipe r) {
        List<Out> outs = new ArrayList<>();
        for (WorksRules.Output o : r.outputs()) if (outs.size() < MAX_OUTPUTS) outs.add(Out.of(o));
        return new WorksRecipe(op, rich, List.of(r.input()), r.count(), outs);
    }

    /**
     * The ore rule's rows for one metal (no data: any raw ore or ore block whose furnace result is an ingot): a
     * Crushing Wheel makes {@link WorksRules#CRUSH_YIELD} grit of it, and worked Rich, one dust.
     *
     * @param ores the raw ores and ore blocks that smelt to {@code metal}
     */
    public static List<WorksRecipe> oreCrush(List<String> ores, String metal) {
        return List.of(
                new WorksRecipe("crush", false, ores, 1, yieldSlots(GRIT, metal, WorksRules.CRUSH_YIELD)),
                new WorksRecipe("crush", true, ores, 1, List.of(new Out(DUST, metal, 1, 1))));
    }

    /**
     * An average yield as slots: one sure slot per whole item, then one at the leftover's odds (1.5 is one grit, and a
     * second at 50%), the way {@link WorksRules#roll} pays it.
     */
    public static List<Out> yieldSlots(String item, String source, double average) {
        int whole = (int) Math.floor(average);
        double rest = average - whole;
        List<Out> out = new ArrayList<>();
        if (whole > 0) out.add(new Out(item, source, whole, 1));
        if (rest > 1e-9) out.add(new Out(item, source, 1, rest));
        return out;
    }

    /** "30%" for 0.3; "<1%" under one percent; empty for a sure thing. */
    public static String chanceLabel(double chance) {
        if (chance >= 1) return "";
        if (chance < 0.01) return "<1%";
        double pct = chance * 100;
        long whole = Math.round(pct);
        if (Math.abs(pct - whole) < 0.05 || pct >= 10) return whole + "%";
        return String.format(java.util.Locale.ROOT, "%.1f%%", pct);
    }
}
