package com.jams.relicforge.client.archivist.inside;

import static com.jams.relicforge.client.archivist.inside.InsideVfx.*;

import com.jams.relicforge.archivist.inside.guardian.CuratorCues;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The Curator's cues drawn with Lodestone (archivist.inside.guardian.CuratorCues), using {@link InsideVfx}'s palette and
 * builders. {@code a} is the cue's anchor, {@code b} its first extra point, {@code p} all extra points as offsets.
 */
final class CuratorVfx {
    private CuratorVfx() {}

    /** Its lamp's pale light, and the blue of its lattice and its drawer's lit cards. */
    static final int LAMP = 0xEAF6FF, LATTICE = 0x2E9CFF, LATTICE_TIP = 0x9FD8FF;

    static void play(Level level, int cue, Vec3 a, Vec3 b, float[] p, float x, float y, int c) {
        switch (cue) {
            case CuratorCues.CONE -> cone(level, a, b, x);
            case CuratorCues.SILENCED -> silenced(level, a);
            case CuratorCues.TOSS_TELL -> tossTell(level, a);
            case CuratorCues.BOOK_TRAIL -> bookTrail(level, a, b);
            case CuratorCues.BOOK_HIT -> bookHit(level, a);
            case CuratorCues.RESHELVE_TELL -> reshelveTell(level, a, b, c == 1);
            case CuratorCues.RESHELVE_SHOVE -> reshelveShove(level, a, b, c == 1);
            case CuratorCues.DRAWER_OPEN -> drawerOpen(level, a, b);
            case CuratorCues.DRAWER_CARDS -> drawerCards(level, a);
            case CuratorCues.REFUSE -> refuse(level, a);
            case CuratorCues.WEAK_HIT -> weakHit(level, a);
            case CuratorCues.RIDE -> ride(level, a, x);
            default -> {}
        }
    }

    /** Its gaze: a pale cone of drifting motes from its lamp, brightest along its edge, a soft glare at the lens. */
    static void cone(Level level, Vec3 apex, Vec3 end, float half) {
        Vec3 axis = end.subtract(apex);
        double range = axis.length();
        if (range < 1e-3) return;
        Vec3 d = axis.scale(1 / range);
        // two directions across the axis
        Vec3 side = Math.abs(d.y) < 0.9 ? d.cross(new Vec3(0, 1, 0)).normalize() : d.cross(new Vec3(1, 0, 0)).normalize();
        Vec3 up = side.cross(d).normalize();
        double tan = Math.tan(half);
        for (int i = 0; i < n(6); i++) {
            double t = range * (0.12 + 0.88 * Math.sqrt(R.nextDouble())), r = t * tan * Math.sqrt(R.nextDouble()), ang = R.nextDouble() * Math.PI * 2;
            Vec3 at = apex.add(d.scale(t)).add(side.scale(Math.cos(ang) * r)).add(up.scale(Math.sin(ang) * r));
            mote(LAMP, SKY, 0.18f + R.nextFloat() * 0.14f, 16).setTransparencyData(fade(0.35f)).setMotion(d.scale(0.02).add(0, -0.004, 0))
                    .spawn(level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(3); i++) {
            double t = range * (0.3 + 0.7 * R.nextDouble()), r = t * tan, ang = R.nextDouble() * Math.PI * 2;
            Vec3 at = apex.add(d.scale(t)).add(side.scale(Math.cos(ang) * r)).add(up.scale(Math.sin(ang) * r));
            glint(LAMP, STEEL, 0.14f, 10).spawn(level, at.x, at.y, at.z);
        }
        if (R.nextInt(3) == 0) flare(LAMP, SKY, 0.5f, 6).spawn(level, apex.x + d.x * 0.3, apex.y + d.y * 0.3, apex.z + d.z * 0.3);
    }

    /** A pour it silenced: the Font gutters at the hand like a snuffed wick, a curl of grey. */
    static void silenced(Level level, Vec3 at) {
        smoke(ASH, 0.45f, 0.5f, 18).setMotion(0, 0.04, 0).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(5); i++) {
            mote(FONT_GOLD, ASH, 0.12f, 10).setMotion(jitter(0.03), -0.03, jitter(0.03)).spawn(level, at.x + jitter(0.2), at.y + jitter(0.2), at.z + jitter(0.2));
        }
    }

    /** A book drawn back overhead: it catches the lamp's light, a glint on its gilt. */
    static void tossTell(Level level, Vec3 at) {
        flare(PAGE, FONT_GOLD, 0.7f, 12).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(4); i++) glint(FONT_GOLD, PAGE, 0.18f, 14).spawn(level, at.x + jitter(0.4), at.y + jitter(0.4), at.z + jitter(0.4));
    }

    /** A thrown book: loose pages and letters peeling off behind it. */
    static void bookTrail(Level level, Vec3 at, Vec3 ahead) {
        Vec3 v = ahead.subtract(at);
        for (int i = 0; i < n(3); i++) {
            Vec3 o = at.subtract(v.scale(R.nextDouble()));
            glyph(PAGE, ASH, 0.18f + R.nextFloat() * 0.08f, 16).setMotion(jitter(0.02), -0.02, jitter(0.02)).spawn(level, o.x, o.y, o.z);
        }
        if (R.nextInt(2) == 0) smoke(PAGE, 0.25f, 0.3f, 10).spawn(level, at.x, at.y, at.z);
    }

    /** A book landing: it bursts open, its pages fluttering out. */
    static void bookHit(Level level, Vec3 at) {
        for (int i = 0; i < n(10); i++) {
            Vec3 v = randomDir().scale(0.12 + R.nextDouble() * 0.1);
            glyph(PAGE, ASH, 0.25f, 26).setMotion(v.x, Math.abs(v.y) * 0.6 + 0.04, v.z).spawn(level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(3); i++) smoke(ASH, 0.6f, 0.4f, 18).setMotion(jitter(0.03), 0.02, jitter(0.03)).spawn(level, at.x + jitter(0.3), at.y, at.z + jitter(0.3));
    }

    /** A wall about to move: the shelves grind, page-dust sifting at their feet; where one will shelve shut, a line of light. */
    static void reshelveTell(Level level, Vec3 a, Vec3 b, boolean shut) {
        double w = Math.max(1, b.x - a.x), d = Math.max(1, b.z - a.z), h = Math.max(1, b.y - a.y);
        for (int i = 0; i < n(10); i++) {
            smoke(ASH, 0.5f + R.nextFloat() * 0.4f, 0.4f, 22).setMotion(jitter(0.02), 0.03, jitter(0.02))
                    .spawn(level, a.x + R.nextDouble() * w, a.y + 0.1, a.z + R.nextDouble() * d);
        }
        if (shut) {
            for (int i = 0; i < n(8); i++) {
                glint(FONT_DEEP, PAGE, 0.2f, 14).setMotion(0, 0.04, 0).spawn(level, a.x + R.nextDouble() * w, a.y + R.nextDouble() * h, a.z + R.nextDouble() * d);
            }
        } else {
            for (int i = 0; i < n(4); i++) glyph(PAGE, ASH, 0.25f, 22).setMotion(0, -0.03, 0).spawn(level, a.x + R.nextDouble() * w, b.y, a.z + R.nextDouble() * d);
        }
    }

    /** A wall moving: a burst of dust along it, chips of books, letters thrown up. */
    static void reshelveShove(Level level, Vec3 a, Vec3 b, boolean shut) {
        BlockState books = Blocks.BOOKSHELF.defaultBlockState();
        double w = Math.max(1, b.x - a.x), d = Math.max(1, b.z - a.z), h = Math.max(1, b.y - a.y);
        for (int i = 0; i < n(16); i++) {
            smoke(ASH, 0.8f + R.nextFloat() * 0.6f, 0.5f, 28).setMotion(jitter(0.05), 0.03, jitter(0.05))
                    .spawn(level, a.x + R.nextDouble() * w, a.y + R.nextDouble() * h * 0.5, a.z + R.nextDouble() * d);
        }
        for (int i = 0; i < n(10); i++) {
            terrain(books, 0.15f + R.nextFloat() * 0.1f, 22 + R.nextInt(8)).setMotion(jitter(0.15), 0.2 + R.nextDouble() * 0.15, jitter(0.15))
                    .spawn(level, a.x + R.nextDouble() * w, a.y + R.nextDouble() * h, a.z + R.nextDouble() * d);
        }
        for (int i = 0; i < n(6); i++) {
            glyph(PAGE, shut ? FONT_DEEP : ASH, 0.3f, 26).setMotion(jitter(0.05), 0.08, jitter(0.05)).spawn(level, a.x + R.nextDouble() * w, b.y, a.z + R.nextDouble() * d);
        }
    }

    /** Its card drawer springs open: cards spill out of it in a fan, its lattice flashes. */
    static void drawerOpen(Level level, Vec3 at, Vec3 outAt) {
        Vec3 out = outAt.subtract(at);
        flare(LATTICE_TIP, LATTICE, 1.2f, 14).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(16); i++) {
            Vec3 v = out.scale(0.12 + R.nextDouble() * 0.12).add(jitter(0.1), 0.06 + R.nextDouble() * 0.12, jitter(0.1));
            glyph(PAGE, LATTICE_TIP, 0.3f, 30).setMotion(v).spawn(level, at.x + jitter(0.3), at.y + jitter(0.2), at.z + jitter(0.3));
        }
        for (int i = 0; i < n(8); i++) glint(LATTICE_TIP, FONT, 0.22f, 18).spawn(level, at.x + jitter(0.5), at.y + jitter(0.4), at.z + jitter(0.5));
    }

    /** Its open drawer's cards riffling, their index tabs lit; one now and then flutters loose. */
    static void drawerCards(Level level, Vec3 at) {
        for (int i = 0; i < n(3); i++) glint(LATTICE_TIP, LATTICE, 0.18f, 12).spawn(level, at.x + jitter(0.35), at.y + 0.2 + jitter(0.15), at.z + jitter(0.35));
        if (R.nextInt(2) == 0) glyph(PAGE, LATTICE_TIP, 0.25f, 30).setMotion(jitter(0.04), 0.05, jitter(0.04)).spawn(level, at.x, at.y + 0.3, at.z);
        mote(LATTICE_TIP, LATTICE, 0.4f, 10).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y, at.z);
    }

    /** A hit off its drawer, turned by its oak: a dull grey flash, chips. */
    static void refuse(Level level, Vec3 at) {
        flare(ASH, STEEL, 0.4f, 6).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(4); i++) spark(ASH, STEEL, 0.4f, 0.05f, 6).setMotion(randomDir().scale(0.18)).spawn(level, at.x, at.y, at.z);
        smoke(ASH, 0.3f, 0.35f, 12).spawn(level, at.x, at.y, at.z);
    }

    /** A hit on its drawer: cards and gold glints burst out of it. */
    static void weakHit(Level level, Vec3 at) {
        flare(FONT_GOLD, FONT_DEEP, 0.9f, 10).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(8); i++) glint(FONT_GOLD, LATTICE_TIP, 0.2f, 14).setMotion(randomDir().scale(0.08)).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(5); i++) glyph(PAGE, FONT_GOLD, 0.25f, 24).setMotion(randomDir().scale(0.1).add(0, 0.05, 0)).spawn(level, at.x, at.y, at.z);
    }

    /** Riding its ladder up or down a floor: brass sparks off the rails, dust shaken down. */
    static void ride(Level level, Vec3 at, float height) {
        for (int i = 0; i < n(4); i++) {
            double s = R.nextBoolean() ? 1 : -1;
            spark(FONT_GOLD, WAX_DEEP, 0.5f, 0.06f, 8).setMotion(jitter(0.1), -0.15, jitter(0.1))
                    .spawn(level, at.x + s * 0.95 + jitter(0.2), at.y + R.nextDouble() * 8, at.z + jitter(1.2));
        }
        for (int i = 0; i < n(3); i++) smoke(ASH, 0.6f, 0.35f, 24).setMotion(0, -0.04, 0).spawn(level, at.x + jitter(1.2), at.y + R.nextDouble() * Math.max(4, height), at.z + jitter(1.2));
    }
}
