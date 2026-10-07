package com.jams.relicforge.core.form;

/** What the form simulations need to know about the world: which points are inside solid blocks. */
@FunctionalInterface
public interface FormWorld {
    boolean solid(double x, double y, double z);

    /** Open air everywhere, with a floor at y = 0 (tests and previews). */
    FormWorld FLAT = (x, y, z) -> y < 0;
}
