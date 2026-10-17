package com.jams.relicforge.core.archivist;

/**
 * The client's copy of the world's finale state (from {@code ArchivistPacket}), for the sky, the Ledger's glitches
 * and anything else drawn on the client. {@link #corruption} is how far the journal has got, 0 (none surfaced) to
 * {@link Journal#ENTRIES} (the last), which is what the prelude's glitches scale with; {@link #since} is the game time
 * the stage began.
 */
public final class ArchivistClient {
    private ArchivistClient() {}

    private static volatile Stage stage = Stage.DORMANT;
    private static volatile int corruption;
    private static volatile long since;
    private static volatile int armsBlighted, armsFreed, anchorsCut;
    private static volatile int tearX, tearZ, strikes;

    public static void set(Stage s, int c, long at, int blighted, int freed, int anchors) {
        stage = s;
        corruption = c;
        since = at;
        armsBlighted = blighted;
        armsFreed = freed;
        anchorsCut = anchors;
    }

    /** Where the sky is struck open, and how many blows the dome has taken since it burst. */
    public static void tear(int x, int z, int blows) {
        tearX = x;
        tearZ = z;
        strikes = blows;
    }

    public static int tearX() {
        return tearX;
    }

    public static int tearZ() {
        return tearZ;
    }

    public static int strikes() {
        return strikes;
    }

    public static Stage stage() {
        return stage;
    }

    public static int corruption() {
        return corruption;
    }

    /** Corruption as 0 to 1. */
    public static double corruption01() {
        return Math.min(1.0, corruption / (double) Journal.ENTRIES);
    }

    public static long since() {
        return since;
    }

    public static int armsBlighted() {
        return armsBlighted;
    }

    public static int armsFreed() {
        return armsFreed;
    }

    /** Whether anchor {@code i} beyond the wall is cut (its thread hangs slack). */
    public static boolean anchorCut(int i) {
        return (anchorsCut & (1 << i)) != 0;
    }

    public static int anchorsCutMask() {
        return anchorsCut;
    }
}
