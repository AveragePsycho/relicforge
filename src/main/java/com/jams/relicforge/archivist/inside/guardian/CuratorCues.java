package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideCues;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The Curator's own visual cues, server side (ids from {@link InsideCues#CURATOR_CUES}, twenty of them), sent through
 * {@link InsideCues#near}/{@link InsideCues#to} and drawn by client.archivist.inside.CuratorVfx.
 */
public final class CuratorCues {
    private CuratorCues() {}

    static final int BASE = InsideCues.CURATOR_CUES;
    /** Its lamp's gaze; a pour it silenced; a book drawn back; a book flying; a book landing. */
    public static final int CONE = BASE, SILENCED = BASE + 1, TOSS_TELL = BASE + 2, BOOK_TRAIL = BASE + 3, BOOK_HIT = BASE + 4;
    /** A wall about to move (grinding); a wall moving; its drawer springing open; cards fluttering from it. */
    public static final int RESHELVE_TELL = BASE + 5, RESHELVE_SHOVE = BASE + 6, DRAWER_OPEN = BASE + 7, DRAWER_CARDS = BASE + 8;
    /** A hit its oak turns; a hit on its drawer; riding its ladder up or down a floor. */
    public static final int REFUSE = BASE + 9, WEAK_HIT = BASE + 10, RIDE = BASE + 11;

    static final double NEAR = 48;

    /** Its gaze: a pale cone from its lamp at {@code apex} along {@code dir}, {@code range} long and {@code half} radians wide. */
    static void cone(ServerLevel level, Vec3 apex, Vec3 dir, double range, double half) {
        InsideCues.near(level, CONE, apex, NEAR, (float) half, (float) range, 0, apex.add(dir.scale(range)));
    }

    /** A pour that didn't come: the Font snuffed at the hand. */
    static void silenced(ServerLevel level, Vec3 at) {
        InsideCues.near(level, SILENCED, at, 24, 0, 0, 0);
    }

    /** The wind-up of a throw: the book drawn back overhead catches the light. */
    static void tossTell(ServerLevel level, Vec3 hand) {
        InsideCues.near(level, TOSS_TELL, hand, NEAR, 0, 0, 0);
    }

    /** A book in flight at {@code at}, going {@code v}: a trail of paper. */
    static void bookTrail(ServerLevel level, Vec3 at, Vec3 v) {
        InsideCues.near(level, BOOK_TRAIL, at, NEAR, 0, 0, 0, at.add(v));
    }

    /** A book landing: pages bursting out. */
    static void bookHit(ServerLevel level, Vec3 at) {
        InsideCues.near(level, BOOK_HIT, at, NEAR, 0, 0, 0);
    }

    /** A wall about to move, from {@code a} to {@code b}: page-dust where the shelves grind ({@code shut}: shelving shut, else sliding open). */
    static void reshelveTell(ServerLevel level, Vec3 a, Vec3 b, boolean shut) {
        InsideCues.near(level, RESHELVE_TELL, a, NEAR, 0, 0, shut ? 1 : 0, b);
    }

    /** A wall moving, from {@code a} to {@code b}. */
    static void reshelveShove(ServerLevel level, Vec3 a, Vec3 b, boolean shut) {
        InsideCues.near(level, RESHELVE_SHOVE, a, NEAR, 0, 0, shut ? 1 : 0, b);
    }

    /** Its card drawer springs open at {@code at}, pulled out along {@code out}: cards spill and flutter. */
    static void drawerOpen(ServerLevel level, Vec3 at, Vec3 out) {
        InsideCues.near(level, DRAWER_OPEN, at, NEAR, 0, 0, 0, at.add(out));
    }

    /** Its open drawer's cards riffling, lit. */
    static void drawerCards(ServerLevel level, Vec3 at) {
        InsideCues.near(level, DRAWER_CARDS, at, NEAR, 0, 0, 0);
    }

    /** A hit off its drawer, turned by its oak: dull chips and a grey flash. */
    static void refuse(ServerLevel level, Vec3 at) {
        InsideCues.near(level, REFUSE, at, 32, 0, 0, 0);
    }

    /** A hit on its drawer: cards and gold glints burst out. */
    static void weakHit(ServerLevel level, Vec3 at) {
        InsideCues.near(level, WEAK_HIT, at, NEAR, 0, 0, 0);
    }

    /** Riding its ladder {@code height} up or down a floor from its feet at {@code at}: brass sparks off the rails, dust. */
    static void ride(ServerLevel level, Vec3 at, float height) {
        InsideCues.near(level, RIDE, at, NEAR, height, 0, 0);
    }
}
