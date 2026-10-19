package com.jams.relicforge.core.transmute;

import com.jams.relicforge.core.relic.Rarity;

import java.util.Locale;
import java.util.Optional;

/**
 * What a transmutation circle turns the ground into. Rare relics learn small shapes (spears, a wall, a pillar),
 * Fabled ones big and moving ones (a lance running along your aim, a cannon that fires the ground, a dome), and
 * Mythic ones the forbidden circles that transmute flesh: Petrify (a creature's body to stone) and Rebuild (the
 * ground into your own body), each learned for a part of you ({@link Toll}).
 *
 * <p>Sizes run 1 to 3. {@link #dims} gives the numbers; {@link #cost} the blocks of ground the shape needs, which
 * is what equivalent exchange charges: a circle on poor ground comes out smaller ({@link Plan#truncate}).
 *
 * @param min      the lowest rarity whose relic can learn it
 * @param insight  what learning it costs on the panel
 * @param hit      how hard it hits, times the relic's hit (before the ground's own power)
 */
public enum Shape {
    SPEAR(Rarity.RARE, 3, 1.0),
    WALL(Rarity.RARE, 3, 0.4),
    PILLAR(Rarity.RARE, 3, 0.6),
    LANCE(Rarity.FABLED, 5, 0.9),
    CANNON(Rarity.FABLED, 5, 0.7),
    DOME(Rarity.FABLED, 5, 0.0),
    PETRIFY(Rarity.MYTHIC, 8, 1.5),
    REBUILD(Rarity.MYTHIC, 8, 0.0);

    public final Rarity min;
    public final int insight;
    public final double hit;

    Shape(Rarity min, int insight, double hit) {
        this.min = min;
        this.insight = insight;
        this.hit = hit;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Shape> byId(String id) {
        for (Shape s : values()) if (s.id().equals(id)) return Optional.of(s);
        return Optional.empty();
    }

    /** A forbidden circle: it transmutes flesh, and learning it takes a {@link Toll}. */
    public boolean forbidden() {
        return min == Rarity.MYTHIC;
    }

    /** Whether it needs a creature to work on (where you aim) rather than a place. */
    public boolean targeted() {
        return this == PETRIFY;
    }

    /**
     * A shape's numbers at a size. Unused ones are 0.
     *
     * @param count  spears, or a cannon's shells
     * @param width  across your aim (walls)
     * @param height up (spears, walls, pillars, a lance's spikes)
     * @param length along your aim (a lance)
     * @param radius a dome's, a spear circle's reach, a cannon shell's blast
     * @param share  a heal's share of max health (Rebuild) or a hold in seconds (Petrify)
     */
    public record Dims(int count, int width, int height, int length, double radius, double share) {}

    public Dims dims(int size) {
        int s = Math.max(1, Math.min(3, size)) - 1;
        return switch (this) {
            case SPEAR -> new Dims(new int[] {3, 5, 8}[s], 1, new int[] {2, 3, 3}[s], 0, new double[] {4, 5, 6.5}[s], 0);
            case WALL -> new Dims(0, new int[] {5, 7, 9}[s], new int[] {3, 3, 4}[s], 0, 0, 0);
            case PILLAR -> new Dims(0, 1, new int[] {4, 6, 9}[s], 0, 0, 0);
            case LANCE -> new Dims(0, 1, 2, new int[] {8, 12, 16}[s], 0, 0);
            case CANNON -> new Dims(new int[] {3, 5, 7}[s], 0, 0, 0, new double[] {2.5, 2.75, 3}[s], 0);
            case DOME -> new Dims(0, 0, 0, 0, new double[] {3, 4, 5}[s], 0);
            case PETRIFY -> new Dims(0, 0, 0, 0, 0, new double[] {3, 4.5, 6}[s]);
            case REBUILD -> new Dims(0, 0, 0, 0, 0, new double[] {0.2, 0.3, 0.45}[s]);
        };
    }

    /** Blocks of ground this shape takes at {@code size}. */
    public int cost(int size) {
        Dims d = dims(size);
        return switch (this) {
            case SPEAR -> d.count() * d.height();
            case CANNON -> Plan.CANNON_BODY + d.count();
            case PETRIFY -> Plan.ENCASE;
            case REBUILD -> new int[] {10, 16, 24}[Math.max(1, Math.min(3, size)) - 1];
            default -> Plan.of(this, size).size();
        };
    }

    /** The fewest blocks it can be made from at all: less ground than this and the circle fizzles. */
    public int least(int size) {
        return switch (this) {
            case SPEAR -> dims(size).height();
            case PILLAR -> 2;
            case PETRIFY, CANNON, REBUILD -> cost(size);
            default -> Math.max(3, cost(size) / 3);
        };
    }
}
