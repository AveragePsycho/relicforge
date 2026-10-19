package com.jams.relicforge.core.transmute;

import com.jams.relicforge.core.visual.ConjureMotion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Where a shape's blocks go, in the circle's own frame: x across the aim (right positive), y up from the ground the
 * circle was drawn on, z along the aim. Each cell rises at its own tick ({@link ConjureMotion}), so walls ripple out
 * from the middle and climb, a lance races away from you and a dome grows ring by ring. Spears and Petrify's shell
 * are placed round the creatures they're for, in the world (transmute.TransmuteService), so they have no plan.
 */
public final class Plan {
    private Plan() {}

    /** One block of a shape: where, and when it starts to rise (ticks after the clap). */
    public record Cell(int x, int y, int z, int delay) {}

    /** A cannon's body: two legs, a breech and a barrel four blocks long; its muzzle is past the last. */
    public static final int CANNON_BODY = 7;
    /** Petrify's shell round a creature two blocks tall: the eight round its feet, the eight round its head, a lid. */
    public static final int ENCASE = 17;
    /** A cannon's muzzle, in the frame: blocks along and up. */
    public static final double MUZZLE_Z = 3.5, MUZZLE_Y = 1.5;

    public static List<Cell> of(Shape shape, int size) {
        Shape.Dims d = shape.dims(size);
        List<Cell> out = new ArrayList<>();
        switch (shape) {
            case WALL -> {
                int half = d.width() / 2;
                for (int x = -half; x <= half; x++) {
                    for (int y = 0; y < d.height(); y++) out.add(new Cell(x, y, 0, ConjureMotion.riseDelay(x, y)));
                }
            }
            case PILLAR -> {
                for (int y = 0; y < d.height(); y++) out.add(new Cell(0, y, 0, y * ConjureMotion.ROW_TICKS));
            }
            case LANCE -> {
                for (int z = 1; z <= d.length(); z++) {
                    for (int y = 0; y < d.height(); y++) out.add(new Cell(0, y, z, (z - 1) * LANCE_TICKS + y));
                }
            }
            case CANNON -> {
                out.add(new Cell(-1, 0, 0, 0));
                out.add(new Cell(1, 0, 0, 0));
                out.add(new Cell(0, 1, -1, 2));
                for (int z = 0; z < 4; z++) out.add(new Cell(0, 1, z, 3 + z * 2));
            }
            case DOME -> {
                double r = d.radius();
                int ri = (int) Math.ceil(r) + 1;
                for (int y = 0; y <= ri; y++) {
                    for (int x = -ri; x <= ri; x++) {
                        for (int z = -ri; z <= ri; z++) {
                            double dist = Math.sqrt(x * x + y * y + z * z);
                            if (dist >= r - 0.5 && dist < r + 0.5) out.add(new Cell(x, y, z, ConjureMotion.growDelay(y)));
                        }
                    }
                }
            }
            default -> {}
        }
        out.sort(Comparator.comparingInt(Cell::delay).thenComparingInt(Cell::y));
        return out;
    }

    /** Ticks between one of a lance's spikes and the next along. */
    public static final int LANCE_TICKS = 2;

    /**
     * The shape as far as {@code blocks} of ground go (equivalent exchange): the cells that rise first, so a wall
     * comes out lower, a lance shorter and a dome open at the top.
     */
    public static List<Cell> truncate(List<Cell> cells, int blocks) {
        return blocks >= cells.size() ? cells : List.copyOf(cells.subList(0, Math.max(0, blocks)));
    }

    /** The columns a shape stands on (x, z), which the ground for it is never taken from. */
    public static Set<Long> footprint(List<Cell> cells) {
        Set<Long> out = new LinkedHashSet<>();
        for (Cell c : cells) out.add(((long) c.x() << 32) ^ (c.z() & 0xFFFFFFFFL));
        return out;
    }

    /** The blocks of ground a circle draws on, nearest first: a ring at a time out to {@code radius}. */
    public static List<int[]> harvestOrder(int radius) {
        List<int[]> out = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) if (x * x + z * z <= radius * radius + radius) out.add(new int[] {x, z});
        }
        out.sort(Comparator.comparingInt(p -> p[0] * p[0] + p[1] * p[1]));
        return out;
    }
}
