package com.jams.relicforge.core.warband;

import java.util.List;

/** Names soldiers serve under (core.warband.Roster), drawn by the relic and how many it has taken in. Pure. */
public final class SoldierNames {
    private SoldierNames() {}

    static final List<String> FIRST = List.of("Aldric", "Bram", "Cora", "Dunstan", "Edda", "Fenn", "Garrick", "Hale", "Isolde", "Jory",
            "Kester", "Linnet", "Maud", "Nell", "Osric", "Perrin", "Quill", "Rowan", "Sabine", "Tamsin", "Ulric", "Vesna", "Wynn", "Yorick",
            "Ansel", "Bryn", "Corin", "Dagny", "Ewan", "Freya", "Gideon", "Hilde", "Ivo", "Juniper", "Kit", "Lark", "Merrick", "Odile");
    static final List<String> BY = List.of("the Bold", "the Steady", "Ironhand", "the Younger", "the Elder", "Quickfoot", "the Grey",
            "Oakheart", "the Quiet", "Stonejaw", "the Lucky", "of the Ford", "of the Hill", "Longstride", "the Patient", "Redcloak");

    /** The name of the {@code n}th soldier a relic with {@code seed} takes in. */
    public static String name(long seed, int n) {
        long h = seed * 0x9E3779B97F4A7C15L + n * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 31;
        int a = (int) Math.floorMod(h, FIRST.size());
        int b = (int) Math.floorMod(h >>> 17, BY.size());
        return FIRST.get(a) + " " + BY.get(b);
    }
}
