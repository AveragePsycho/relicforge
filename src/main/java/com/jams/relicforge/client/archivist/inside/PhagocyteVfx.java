package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.archivist.inside.guardian.PhagocyteCues;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.archivist.inside.InsideVfx.*;

/**
 * The Phagocyte's cues drawn with Lodestone (archivist.inside.guardian.PhagocyteCues), using {@link InsideVfx}'s palette and
 * builders. {@code a} is the cue's anchor, {@code b} its first extra point, {@code p} all extra points as offsets.
 * Its own colours: the Blight's blue lattice and a blue-white for its shockwave, the gold of its plate.
 */
final class PhagocyteVfx {
    private PhagocyteVfx() {}

    /** Its lattice blue, and the blue-white of its shockwave and lit lips. */
    static final int LATTICE = 0x3FB8FF, WHITE_BLUE = 0xDDF2FF, MEMBRANE = 0xC98A86;

    static void play(Level level, int cue, Vec3 a, Vec3 b, float[] p, float x, float y, int c) {
        switch (cue) {
            case PhagocyteCues.ROLL_TELL -> rollTell(level, a, x, (int) Math.signum(y), state(c));
            case PhagocyteCues.ROLL_DUST -> rollDust(level, a, x, (int) Math.signum(y), state(c));
            case PhagocyteCues.ROLL_HIT -> rollHit(level, a, (int) Math.signum(y));
            case PhagocyteCues.ROLL_STOP -> rollStop(level, a, x, state(c));
            case PhagocyteCues.SLAM_TELL -> slamTell(level, a, x, y);
            case PhagocyteCues.SLAM -> slam(level, a, x, state(c));
            case PhagocyteCues.IRIS_OPEN -> irisOpen(level, a, b.subtract(a));
            case PhagocyteCues.IRIS_GLOW -> irisGlow(level, a, b.subtract(a));
            case PhagocyteCues.IRIS_SHUT -> irisShut(level, a);
            case PhagocyteCues.REFUSE -> refuse(level, a);
            case PhagocyteCues.LUNGE_TELL -> lungeTell(level, a, x, y);
            case PhagocyteCues.SWALLOW -> swallow(level, a);
            case PhagocyteCues.NUCLEUS_HIT -> nucleusHit(level, a, x);
            case PhagocyteCues.INSIDE -> inside(level, a, x);
            case PhagocyteCues.SPIT -> spit(level, a, b.subtract(a), c != 0);
            case PhagocyteCues.DIGEST -> digest(level, a);
            default -> {}
        }
    }

    /** Winding up a roll: its front edge grinding the floor, chips kicked back, a few sparks off its plate. */
    static void rollTell(Level level, Vec3 a, float half, int dir, BlockState under) {
        for (int i = 0; i < n(6); i++) {
            terrain(under, 0.14f + R.nextFloat() * 0.08f, 18 + R.nextInt(8)).setMotion(-dir * (0.1 + R.nextDouble() * 0.15), 0.2 + R.nextDouble() * 0.15, jitter(0.08))
                    .spawn(level, a.x + jitter(half * 0.5), a.y + 0.1, a.z + jitter(half * 0.8));
        }
        for (int i = 0; i < n(3); i++) spark(WAX, EMBER, 0.8f, 0.1f, 8).setMotion(-dir * 0.3, 0.15, jitter(0.2)).spawn(level, a.x, a.y + 0.2, a.z + jitter(half * 0.6));
        smoke(ASH, 1.2f, 0.3f, 22).setMotion(-dir * 0.03, 0.02, jitter(0.02)).spawn(level, a.x - dir * half, a.y + 0.3, a.z + jitter(half * 0.6));
    }

    /** Rolling: a dust trail left behind it and chips of floor thrown up. */
    static void rollDust(Level level, Vec3 a, float half, int dir, BlockState under) {
        double bx = a.x - dir * half * 0.8;
        for (int i = 0; i < n(5); i++) {
            terrain(under, 0.13f + R.nextFloat() * 0.08f, 20 + R.nextInt(10)).setMotion(-dir * R.nextDouble() * 0.15, 0.2 + R.nextDouble() * 0.2, jitter(0.1))
                    .spawn(level, bx + jitter(0.5), a.y + 0.1, a.z + jitter(half * 0.8));
        }
        for (int i = 0; i < n(3); i++) {
            smoke(ASH, 1.6f, 0.32f, 30).setMotion(jitter(0.02), 0.02 + R.nextDouble() * 0.02, jitter(0.02))
                    .spawn(level, bx + jitter(0.8), a.y + 0.3 + R.nextDouble() * 0.5, a.z + jitter(half));
        }
        if (R.nextInt(3) == 0) mote(LATTICE, BLUE, 0.3f, 12).setMotion(-dir * 0.05, 0.05, 0).spawn(level, bx, a.y + 1 + R.nextDouble() * 3, a.z + jitter(half));
    }

    /** It rolls through someone: a gold flash and sparks thrown the way it runs. */
    static void rollHit(Level level, Vec3 a, int dir) {
        flare(FONT_GOLD, WAX_DEEP, 1.6f, 10).spawn(level, a.x, a.y, a.z);
        for (int i = 0; i < n(10); i++) {
            Vec3 v = randomDir().scale(0.3).add(dir * 0.4, 0.15, 0);
            spark(WAX, EMBER, 1.0f, 0.12f, 10).setMotion(v).spawn(level, a.x, a.y, a.z);
        }
        for (int i = 0; i < n(3); i++) smoke(ASH, 1.2f, 0.3f, 20).setMotion(randomDir().scale(0.05)).spawn(level, a.x, a.y, a.z);
    }

    /** It brakes: floor ploughed up in front of it, sparks off its plate, a puff of dust. */
    static void rollStop(Level level, Vec3 a, float half, BlockState under) {
        for (int i = 0; i < n(16); i++) {
            terrain(under, 0.16f + R.nextFloat() * 0.1f, 24 + R.nextInt(10)).setMotion(jitter(0.2), 0.25 + R.nextDouble() * 0.25, jitter(0.2))
                    .spawn(level, a.x + jitter(0.6), a.y + 0.2, a.z + jitter(half));
        }
        for (int i = 0; i < n(8); i++) spark(WAX, EMBER, 1.0f, 0.12f, 10).setMotion(upward(0.4).scale(0.4)).spawn(level, a.x, a.y + 0.4, a.z + jitter(half * 0.7));
        for (int i = 0; i < n(5); i++) smoke(ASH, 1.8f, 0.35f, 30).setMotion(randomDir().scale(0.05)).spawn(level, a.x + jitter(0.6), a.y + 0.6, a.z + jitter(half));
    }

    /** Rearing to slam: the shockwave's reach drawn on the floor (fainter early, sharper as it comes), motes sucked up under it. */
    static void slamTell(Level level, Vec3 a, float r, float k) {
        ring(LATTICE, r, 10).setTransparencyData(fade(0.25f + 0.45f * k)).spawn(level, a.x, a.y + 0.08, a.z);
        for (int i = 0; i < n(6); i++) {
            double ang = R.nextDouble() * Math.PI * 2, rr = r * (0.6 + R.nextDouble() * 0.4);
            mote(LATTICE, WHITE_BLUE, 0.3f, 14).setMotion(-Math.cos(ang) * rr / 16, 0.06, -Math.sin(ang) * rr / 16)
                    .spawn(level, a.x + Math.cos(ang) * rr, a.y + 0.2, a.z + Math.sin(ang) * rr);
        }
    }

    /** The slam lands: a blue-white shockwave ring racing out, a second inside it, a crack, the floor thrown up. */
    static void slam(Level level, Vec3 a, float r, BlockState under) {
        flare(WHITE_BLUE, LATTICE, 3f, 12).spawn(level, a.x, a.y + 0.6, a.z);
        crack(3.4f, 70).spawn(level, a.x, a.y + 0.03, a.z);
        ring(WHITE_BLUE, r, 12).spawn(level, a.x, a.y + 0.1, a.z);
        ring(LATTICE, r * 0.6f, 16).setTransparencyData(fade(0.6f)).spawn(level, a.x, a.y + 0.12, a.z);
        shockChunks(level, a, r * 0.7, under, 18);
        shockChunks(level, a, r * 0.4, Blocks.GOLD_BLOCK.defaultBlockState(), 6);
        for (int i = 0; i < n(16); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            spark(WHITE_BLUE, LATTICE, 1.4f, 0.13f, 10).setMotion(Math.cos(ang) * 0.6, 0.05, Math.sin(ang) * 0.6).spawn(level, a.x, a.y + 0.3, a.z);
        }
        for (int i = 0; i < n(8); i++) smoke(ASH, 1.8f, 0.35f, 30).setMotion(randomDir().scale(0.07)).spawn(level, a.x + jitter(2), a.y + 0.4, a.z + jitter(2));
    }

    /** Its iris shield slides open: the lattice light pours out of the aperture, a ring of lit lips. */
    static void irisOpen(Level level, Vec3 a, Vec3 face) {
        flare(WHITE_BLUE, LATTICE, 2.2f, 14).spawn(level, a.x, a.y, a.z);
        Vec3 u = new Vec3(face.z, 0, -face.x);
        for (int i = 0; i < n(14); i++) {
            double ang = i * Math.PI * 2 / 14;
            Vec3 o = u.scale(Math.cos(ang) * 1.6).add(0, Math.sin(ang) * 1.6, 0);
            glint(WHITE_BLUE, LATTICE, 0.35f, 16).spawn(level, a.x + o.x, a.y + o.y, a.z + o.z);
        }
        for (int i = 0; i < n(10); i++) {
            Vec3 v = face.scale(0.12 + R.nextDouble() * 0.1).add(randomDir().scale(0.05));
            mote(LATTICE, BLUE, 0.4f, 20).setMotion(v).spawn(level, a.x + jitter(0.8), a.y + jitter(0.8), a.z + jitter(0.8));
        }
    }

    /** Its iris stays open: a soft lattice glow breathing out of it, now and then a twinkle on its lips. */
    static void irisGlow(Level level, Vec3 a, Vec3 face) {
        for (int i = 0; i < n(3); i++) {
            Vec3 v = face.scale(0.05 + R.nextDouble() * 0.05).add(0, 0.01, 0);
            mote(LATTICE, BLUE, 0.35f, 18).setMotion(v).spawn(level, a.x + jitter(1), a.y + jitter(1), a.z + jitter(1));
        }
        if (R.nextInt(2) == 0) {
            Vec3 u = new Vec3(face.z, 0, -face.x);
            double ang = R.nextDouble() * Math.PI * 2;
            Vec3 o = u.scale(Math.cos(ang) * 1.5).add(0, Math.sin(ang) * 1.5, 0);
            glint(WHITE_BLUE, LATTICE, 0.25f, 12).spawn(level, a.x + o.x, a.y + o.y, a.z + o.z);
        }
    }

    /** It shuts: a last puff of lattice light snuffed. */
    static void irisShut(Level level, Vec3 a) {
        for (int i = 0; i < n(6); i++) mote(BLUE, BLIGHT_DEEP, 0.3f, 12).setMotion(randomDir().scale(0.04)).spawn(level, a.x + jitter(0.8), a.y + jitter(0.8), a.z + jitter(0.8));
        smoke(BLIGHT_DEEP, 1.2f, 0.3f, 18).spawn(level, a.x, a.y, a.z);
    }

    /** A blow turned by its shut shield: gold sparks off the plate and a small flash. */
    static void refuse(Level level, Vec3 a) {
        flare(FONT_GOLD, WAX_DEEP, 0.8f, 6).spawn(level, a.x, a.y, a.z);
        for (int i = 0; i < n(6); i++) spark(WAX, FONT_GOLD, 0.7f, 0.09f, 7).setMotion(randomDir().scale(0.35)).spawn(level, a.x, a.y, a.z);
    }

    /** Its pods reaching for the grab point: where they'll catch marked on the floor, motes drawn in toward it. */
    static void lungeTell(Level level, Vec3 a, float r, float k) {
        ring(MEMBRANE, r, 10).setTransparencyData(fade(0.3f + 0.5f * k)).spawn(level, a.x, a.y + 0.06, a.z);
        for (int i = 0; i < n(4); i++) {
            Vec3 o = randomDir().scale(r);
            mote(MEMBRANE, BLIGHT, 0.3f, 12).setMotion(o.scale(-1 / 14.0)).spawn(level, a.x + o.x, a.y + 1 + o.y * 0.5, a.z + o.z);
        }
    }

    /** It swallows someone: a gulp of membrane and violet goo, a flare. */
    static void swallow(Level level, Vec3 a) {
        flare(MEMBRANE, BLIGHT, 1.8f, 12).spawn(level, a.x, a.y, a.z);
        engulf(level, a);
        for (int i = 0; i < n(10); i++) mote(MEMBRANE, BLIGHT_DEEP, 0.4f, 16).setMotion(randomDir().scale(0.1)).spawn(level, a.x, a.y, a.z);
    }

    /** Its nucleus struck from inside: a blue-white flash, sparks, brighter the nearer they are to bursting out. */
    static void nucleusHit(Level level, Vec3 a, float k) {
        flare(WHITE_BLUE, LATTICE, 1.2f + 1.2f * k, 10).spawn(level, a.x, a.y, a.z);
        for (int i = 0; i < n(6 + (int) (8 * k)); i++) spark(WHITE_BLUE, LATTICE, 0.8f, 0.1f, 8).setMotion(randomDir().scale(0.3)).spawn(level, a.x, a.y, a.z);
    }

    /** Inside it (only the swallowed one sees this): motes circling the nucleus, lighting the membrane round them. */
    static void inside(Level level, Vec3 a, float k) {
        for (int i = 0; i < n(6); i++) {
            double ang = R.nextDouble() * Math.PI * 2, rr = 0.9 + R.nextDouble() * 0.8;
            mote(LATTICE, WHITE_BLUE, 0.25f + 0.15f * k, 16).setMotion(-Math.sin(ang) * 0.04, jitter(0.01), Math.cos(ang) * 0.04)
                    .spawn(level, a.x + Math.cos(ang) * rr, a.y + jitter(0.8), a.z + Math.sin(ang) * rr);
        }
        if (R.nextInt(2) == 0) glint(WHITE_BLUE, LATTICE, 0.3f, 10).spawn(level, a.x + jitter(0.5), a.y + jitter(0.5), a.z + jitter(0.5));
    }

    /** Someone out of its front: goo and membrane sprayed the way they go; bursting out, a blue-white flash too. */
    static void spit(Level level, Vec3 a, Vec3 face, boolean burst) {
        engulf(level, a);
        for (int i = 0; i < n(12); i++) {
            Vec3 v = face.scale(0.2 + R.nextDouble() * 0.2).add(randomDir().scale(0.1));
            mote(MEMBRANE, BLIGHT_DEEP, 0.35f, 14).setMotion(v).spawn(level, a.x, a.y, a.z);
        }
        if (burst) {
            flare(WHITE_BLUE, LATTICE, 2.6f, 12).spawn(level, a.x, a.y, a.z);
            for (int i = 0; i < n(12); i++) spark(WHITE_BLUE, LATTICE, 1.2f, 0.12f, 10).setMotion(randomDir().scale(0.45)).spawn(level, a.x, a.y, a.z);
        }
    }

    /** It digests whoever it holds: goo dripping round them. */
    static void digest(Level level, Vec3 a) {
        engulf(level, a);
    }
}
