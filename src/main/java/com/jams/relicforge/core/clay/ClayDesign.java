package com.jams.relicforge.core.clay;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Locale;

/**
 * The designs in a Clay Art relic's sculpture book (core.rite.ClayArtRite). Each is sculpted once on the panel (core.clay
 * .ClayBook's grid, matched against its {@link #silhouette}) before it can be loosed; the design decides how the figure
 * moves and bursts, and what it costs in clay.
 * <ul>
 *   <li>{@link #SPARROW}: flies straight for what you aimed at; a small, quick blast.</li>
 *   <li>{@link #SPIDER}: scuttles over the ground and up walls to it; a wider blast.</li>
 *   <li>{@link #SNAKE}: slithers fast and low, then leaps; a blast that throws.</li>
 *   <li>{@link #CENTIPEDE} (Fabled): crawls to it and bursts segment by segment, a string of blasts.</li>
 *   <li>{@link #OWL} (Fabled): a bird big enough to ride; you fly it by looking, and it bursts under you on your word.</li>
 *   <li>{@link #PORTRAIT} (Mythic): a clay likeness of you that walks out, swells and wipes the area. Once a day.</li>
 * </ul>
 */
public enum ClayDesign {
    SPARROW(1, Move.FLY, 2, 2.0, 0.9, 0.55, 100, Rarity.RARE, new String[] {
            "..##...",
            ".#o##..",
            "######.",
            ".##o##.",
            "..###..",
            "..#.#..",
            "......."}),
    SPIDER(1, Move.CRAWL, 2, 2.5, 1.0, 0.32, 160, Rarity.RARE, new String[] {
            "#.....#",
            ".#.#.#.",
            "..o#o..",
            "#######",
            "..###..",
            ".#.#.#.",
            "#.....#"}),
    SNAKE(1, Move.SLITHER, 2, 2.0, 0.9, 0.42, 140, Rarity.RARE, new String[] {
            ".....#o",
            ".....#.",
            ".####..",
            ".#.....",
            "..#o##.",
            ".....#.",
            "..###.."}),
    CENTIPEDE(2, Move.CRAWL, 4, 2.0, 0.7, 0.3, 200, Rarity.FABLED, new String[] {
            ".#.#.#.",
            "o######",
            ".#.#.#.",
            "...#...",
            ".#.#.#.",
            "######o",
            ".#.#.#."}),
    OWL(3, Move.RIDE, 8, 4.5, 2.5, 0.7, 600, Rarity.FABLED, new String[] {
            "#.....#",
            ".#####.",
            ".o.#.o.",
            "#######",
            ".#####.",
            "..###..",
            "..#.#.."}),
    PORTRAIT(4, Move.WALK, 16, 10.0, 5.0, 0.18, 200, Rarity.MYTHIC, new String[] {
            "..o#o..",
            "..###..",
            ".#####.",
            "#.#o#.#",
            "..###..",
            "..#.#..",
            ".##.##."});

    /** How a figure gets where it's going. */
    public enum Move { FLY, CRAWL, SLITHER, RIDE, WALK }

    /** The sculpting grid's side. */
    public static final int GRID = 7;

    /** 1 small, 2 medium, 3 large, 4 huge. */
    public final int size;
    public final Move move;
    /** Clay it takes. */
    public final int cost;
    /** Blocks its blast reaches. */
    public final double radius;
    /** Its blast as a share of a relic hit, at quality 1 (before the relic's own multipliers). */
    public final double share;
    /** Blocks a tick it moves at full pace. */
    public final double speed;
    /** Ticks it lasts before it bursts anyway. */
    public final int life;
    /** The lowest rarity whose book has it. */
    public final Rarity min;
    private final String[] silhouette;

    ClayDesign(int size, Move move, int cost, double radius, double share, double speed, int life, Rarity min, String[] silhouette) {
        this.size = size;
        this.move = move;
        this.cost = cost;
        this.radius = radius;
        this.share = share;
        this.speed = speed;
        this.life = life;
        this.min = min;
        this.silhouette = silhouette;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static ClayDesign byId(String id) {
        for (ClayDesign d : values()) if (d.id().equals(id)) return d;
        return null;
    }

    /** Whether cell (row, col) is clay in this design's silhouette. */
    public boolean cell(int row, int col) {
        return row >= 0 && row < GRID && col >= 0 && col < GRID && silhouette[row].charAt(col) != '.';
    }

    /** Whether cell (row, col) has a line scored in it (an eye, a wing's edge). */
    public boolean detail(int row, int col) {
        return row >= 0 && row < GRID && col >= 0 && col < GRID && silhouette[row].charAt(col) == 'o';
    }

    /** The scored lines as a grid mask. */
    public long details() {
        long m = 0;
        for (int r = 0; r < GRID; r++) for (int c = 0; c < GRID; c++) if (detail(r, c)) m |= 1L << (r * GRID + c);
        return m;
    }

    /** Cells of clay the design takes. */
    public int cells() {
        return Long.bitCount(mask());
    }

    /**
     * The lump a sculpt starts from: as many cells as the design takes, packed round the grid's middle (nearest first,
     * then top to bottom, left to right).
     */
    public long lump() {
        Integer[] order = new Integer[GRID * GRID];
        for (int i = 0; i < order.length; i++) order[i] = i;
        int mid = GRID / 2;
        java.util.Arrays.sort(order, java.util.Comparator.comparingInt((Integer i) -> {
            int dr = i / GRID - mid, dc = i % GRID - mid;
            return dr * dr + dc * dc;
        }).thenComparingInt(i -> i));
        long m = 0;
        for (int k = 0; k < cells(); k++) m |= 1L << order[k];
        return m;
    }

    /** Lump cells outside the silhouette: the fewest moves that can shape it. */
    public int misplaced() {
        return Long.bitCount(lump() & ~mask());
    }

    /** The silhouette as a grid mask (bit row * GRID + col). */
    public long mask() {
        long m = 0;
        for (int r = 0; r < GRID; r++) for (int c = 0; c < GRID; c++) if (cell(r, c)) m |= 1L << (r * GRID + c);
        return m;
    }

    /** Whether a relic of rarity {@code r} has it in its book. */
    public boolean opensAt(Rarity r) {
        return r.ordinal() >= min.ordinal();
    }

    /**
     * How well {@code sculpted} (a grid mask) matches the silhouette: the cells they share over the cells either has
     * (1 is exact, 0 is nothing alike).
     */
    public double match(long sculpted) {
        long want = mask();
        int both = Long.bitCount(want & sculpted), either = Long.bitCount(want | sculpted);
        return either == 0 ? 0 : both / (double) either;
    }
}
