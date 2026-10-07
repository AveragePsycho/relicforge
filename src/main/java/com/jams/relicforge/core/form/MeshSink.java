package com.jams.relicforge.core.form;

/**
 * Where a form's shapes are drawn (rf87). The game sends quads to a lit entity render type; the offline
 * previews rasterise them. Corners are world-space points; the sink works out the facing.
 */
public interface MeshSink {
    /** A lit quad (two-sided) of colour {@code rgb} at {@code alpha}, corners in order around its edge. */
    void quad(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha);

    /**
     * A quad that gives its own light (lightning, embers, glyph grooves), drawn full bright. Defaults to a
     * lit quad for sinks that don't tell them apart.
     */
    default void glow(double[] a, double[] b, double[] c, double[] d, int rgb, float alpha) {
        quad(a, b, c, d, rgb, alpha);
    }

    /** A soft round puff of radius {@code r} facing the viewer, shaded lighter on top (gas). */
    void puff(double[] centre, double r, int rgb, float alpha);
}
