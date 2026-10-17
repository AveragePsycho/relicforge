package com.jams.relicforge.client.archivist;

/** Takes the Archivist sky's vertices four at a time, one quad each ({@link SkyQuads}, or the game's buffer). Plain Java. */
public interface SkySink {
    void v(float x, float y, float z, float r, float g, float b, float a);

    /** A quad in one colour. */
    default void quad(float[] p0, float[] p1, float[] p2, float[] p3, float[] c, float a) {
        v(p0[0], p0[1], p0[2], c[0], c[1], c[2], a);
        v(p1[0], p1[1], p1[2], c[0], c[1], c[2], a);
        v(p2[0], p2[1], p2[2], c[0], c[1], c[2], a);
        v(p3[0], p3[1], p3[2], c[0], c[1], c[2], a);
    }

    /** A triangle, as a quad with its last corner doubled. */
    default void tri(float[] p0, float[] p1, float[] p2, float[] c, float a) {
        quad(p0, p1, p2, p2, c, a);
    }
}

