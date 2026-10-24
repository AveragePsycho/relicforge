package com.jams.relicforge.core.warband;

import java.util.List;

/**
 * Where each soldier stands round the company's anchor (the hold point, or its commander when guarding): a slot offset
 * for soldier {@code i} of {@code n}, turned to face {@code yaw}. Loose is all Rare has; Fabled up picks a formation on
 * the panel. Pure.
 */
public final class Formation {
    private Formation() {}

    public static final String LOOSE = "loose", LINE = "line", WEDGE = "wedge", CIRCLE = "circle", COLUMN = "column";
    public static final List<String> IDS = List.of(LOOSE, LINE, WEDGE, CIRCLE, COLUMN);
    /** Blocks between soldiers in a formation. */
    public static final double GAP = 1.8;

    /** The offset {x, z} of soldier {@code i} of {@code n} in {@code formation}, facing {@code yaw} (Minecraft degrees). */
    public static double[] slot(String formation, int i, int n, float yaw) {
        n = Math.max(1, n);
        double side, back;
        switch (formation) {
            case LINE -> {
                side = (i - (n - 1) / 2.0) * GAP;
                back = 0;
            }
            case WEDGE -> {
                // The point leads; each pair after it stands a step further back and out.
                int row = (i + 1) / 2;
                side = (i == 0 ? 0 : (i % 2 == 1 ? -1 : 1)) * row * GAP;
                back = row * GAP;
            }
            case CIRCLE -> {
                double a = 2 * Math.PI * i / n;
                double r = Math.max(2, n * GAP / (2 * Math.PI));
                side = Math.cos(a) * r;
                back = Math.sin(a) * r;
            }
            case COLUMN -> {
                side = (i % 2 == 0 ? -0.5 : 0.5) * GAP;
                back = (i / 2) * GAP;
            }
            default -> {
                // Loose: a ragged ring that doesn't crowd its anchor.
                double a = 2.399963 * i;
                double r = 2 + 0.6 * Math.sqrt(i);
                side = Math.cos(a) * r;
                back = Math.sin(a) * r;
            }
        }
        // Facing yaw: forward is (-sin, cos), right is (-cos, -sin).
        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        double rx = -fz, rz = fx;
        return new double[] {rx * side - fx * back, rz * side - fz * back};
    }
}
