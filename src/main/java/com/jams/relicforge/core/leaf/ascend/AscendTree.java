package com.jams.relicforge.core.leaf.ascend;

import com.jams.relicforge.core.leaf.Path;

import java.util.List;

/**
 * A Path's Ascendancy: the Path's own rule at its head, three root nodes, three branches of {@link #BRANCH} ending in
 * a capstone, and four hidden trials that pay {@link Ascends#MARKS_PER_TRIAL} Marks each.
 *
 * @param path     whose it is
 * @param branches the branches' ids (lang "ascend.relicforge.branch.<id>")
 * @param nodes    roots first, then each branch in order
 * @param trials   the four trials, in the order their blots sit
 */
public record AscendTree(Path path, List<String> branches, List<AscendNode> nodes, List<Trial> trials) {
    public static final int ROOTS = 3, BRANCHES = 3, BRANCH = 5, TRIALS = 4;

    /** A hidden trial: done once its count reaches {@code goal} (lang "ascend.relicforge.trial.<id>"). */
    public record Trial(String id, int goal) {}

    public AscendNode node(String id) {
        for (AscendNode n : nodes) if (n.id().equals(id)) return n;
        return null;
    }

    public Trial trial(String id) {
        for (Trial t : trials) if (t.id().equals(id)) return t;
        return null;
    }

    public List<AscendNode> roots() {
        return nodes.stream().filter(AscendNode::root).toList();
    }

    /** Branch {@code b}'s five, in order down it. */
    public List<AscendNode> branch(int b) {
        return nodes.stream().filter(n -> n.branch() == b).sorted(java.util.Comparator.comparingInt(AscendNode::tier)).toList();
    }
}
