package com.jams.relicforge.core.leaf.ascend;

import com.jams.relicforge.core.leaf.margin.MarginContent;

import java.util.Map;

/**
 * One place on a Path's Ascendancy (New Leaf depth pass, step 5, Jams all A): a root node, or one of a branch's five,
 * the fifth a capstone. What it does is its stats (holding while {@code when} does), its proc, and for most a rule
 * coded by id in {@code leaf.ascend}.
 *
 * @param id     unique across every Path (lang "ascend.relicforge.node.<id>" and ".desc")
 * @param branch 0-2, or -1 for a root node
 * @param tier   a root node's place (0-2), or its step down the branch (0-4, 4 the capstone)
 * @param when   when its stats hold
 * @param stats  what it gives while they do
 * @param proc   what it does on its event (the Glosses' procs)
 * @param value  the proc's number
 */
public record AscendNode(String id, int branch, int tier, MarginContent.Cond when, Map<String, Double> stats, MarginContent.Proc proc,
                         double value) {
    public boolean root() {
        return branch < 0;
    }

    public boolean capstone() {
        return branch >= 0 && tier == AscendTree.BRANCH - 1;
    }
}
