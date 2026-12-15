package com.jams.relicforge.core.dressing;

/** What the dresser may ask about the world round a section (block coordinates). */
public interface DressView {
    /** A full, solid face to grow on (stone, planks, concrete...). */
    boolean solid(int x, int y, int z);

    /** Plain air: growth may go here. */
    boolean air(int x, int y, int z);

    /** Under a roof (something above blocks the sky): indoors, metro, sewer. Growth never goes under open sky. */
    boolean covered(int x, int y, int z);

    /** A block players put down, or a claimed/settled chunk: never grown on or next to. */
    default boolean guarded(int x, int y, int z) {
        return false;
    }
}
