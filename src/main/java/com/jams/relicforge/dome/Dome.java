package com.jams.relicforge.dome;

import com.jams.relicforge.config.ServerConfig;

/**
 * The overworld's dome (rf333): a real wall rings the world {@link #radius()} blocks out from 0,0, and the indoor
 * sky ({@code client/sky/IndoorSky}) is fixed to the world so the wall it paints above the build limit stands on the
 * blocks below it. Below y320 the wall is building: storeys, pilasters, service doors and a lit gantry along the top
 * ({@link WallFace}); a flattened service apron runs along its foot; beyond it there is nothing.
 *
 * <p>The server's settings ({@code [dome]} in the server config) decide; clients are told on login and on a config
 * reload ({@code DomePacket}) and keep their copy here. With the wall off, the sky travels with you as before.
 */
public final class Dome {
    private Dome() {}

    /** The wall's thickness, the flat apron at its foot, and the slope from the land down (or up) to the apron. */
    public static final int THICK = 48, APRON = 72, BLEND = 60;
    /** The bottom row of the wall's pattern, where you stand on the apron (its top block is the one below). */
    public static final int APRON_Y = 64;

    private static volatile boolean clientWall;
    private static volatile int clientRadius = 15000;

    /** Server side: whether the wall is up. */
    public static boolean wall() {
        return ServerConfig.domeWall();
    }

    /** Server side: the wall's inner face, in blocks from 0,0. */
    public static int radius() {
        return ServerConfig.domeRadius();
    }

    /** Client side: what the server last said. */
    public static boolean clientWall() {
        return clientWall;
    }

    public static int clientRadius() {
        return clientRadius;
    }

    public static void setClient(boolean wall, int radius) {
        clientWall = wall;
        clientRadius = radius;
    }

    /** Distance from the dome's centre of a point, or of a block column's middle. */
    public static double r(double x, double z) {
        return Math.sqrt(x * x + z * z);
    }

    public static double column(int x, int z) {
        return r(x + 0.5, z + 0.5);
    }

    /** Along the wall: the block column's place round the circle, in blocks of arc from the +x axis. */
    public static int around(int x, int z, int radius) {
        return (int) Math.floor(Math.atan2(z + 0.5, x + 0.5) * radius);
    }
}
