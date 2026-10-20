package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.archivist.inside.heart.HeartCues;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartArena;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.archivist.inside.InsideVfx.*;

/**
 * The Heart's fight polished (blight/archivist-inside-design.md P6A), drawn with Lodestone from
 * archivist.inside.heart.HeartCues, in {@link InsideVfx}'s palette and builders: the Blight's violet marks what will
 * hurt you, the Font's white-gold what helps; the room's plate shows as its own chips and dust. Plus the room's own
 * life, drawn here from the Heart's ticks with no packets ({@link #ambient}): the pupil and the rib lamps swelling on
 * its beat, the vault dripping, dust hanging in the pupil's light, its open eye pulsing.
 */
public final class HeartVfx {
    private HeartVfx() {}

    static final double CX = Bands.HEART_X + 0.5, CZ = Bands.HEART_Z + 0.5;
    static final int FLOOR = RingPlan.FLOOR;

    static void play(Level level, int cue, Vec3 a, Vec3 b, float[] p, float x, float y, int c) {
        switch (cue) {
            case HeartCues.PLATE_TELL -> plateTell(level, c, (int) x);
            case HeartCues.PLATE_GRIND -> plateGrind(level, c, (int) x);
            case HeartCues.PLATE_HEAVE -> plateHeave(level, a, c);
            case HeartCues.PUPIL_TELL -> pupilTell(level, x);
            case HeartCues.PUPIL_OPEN -> pupilOpen(level, (int) x, c == 1);
            case HeartCues.PIT_WASH -> pitWash(level, (int) x);
            case HeartCues.RAM_TELL -> ramTell(level, c, (int) x, y);
            case HeartCues.RAM_STRIKE -> ramStrike(level, c, (int) x);
            case HeartCues.CHARGE_LINE -> chargeLine(level, a, b, x);
            case HeartCues.SLAM_TELL, HeartCues.LEAP_TELL, HeartCues.THROW_TELL -> ringTell(level, a, x, y, cue == HeartCues.THROW_TELL);
            case HeartCues.LASH_TELL -> lashTell(level, a, x, y);
            case HeartCues.SLAB_TRAIL -> slabTrail(level, a);
            case HeartCues.SLAB_SHATTER -> slabShatter(level, a, x);
            case HeartCues.LASH -> lash(level, a, x);
            case HeartCues.STARE_UP -> stareUp(level, a, y);
            case HeartCues.STARE_BEAM -> stareBeam(level, a, b);
            case HeartCues.EYE_HIT -> eyeHit(level, a, c == 1);
            case HeartCues.LANCE_SCAR -> lanceScar(level, a, b);
            case HeartCues.LEDGE_HUM -> ledgeHum(level, a, (int) x);
            case HeartCues.BAR_SNAP -> barSnap(level, a, c);
            case HeartCues.ROOT_TEAR -> rootTear(level, a);
            case HeartCues.DRAG -> drag(level, a, b);
            case HeartCues.FINALE -> finale(level, a, p);
            case HeartCues.THRASH -> thrash(level, a);
            case HeartCues.SHAKE -> shake(a, x, y);
            default -> {}
        }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    private static Vec3 along(Vec3 a, Vec3 b, double k) {
        return a.add(b.subtract(a).scale(k));
    }

    /** Points round a plate's outline on the floor ({@code y} high), about a block apart. */
    static List<Vec3> outline(int plate, double y) {
        List<Vec3> out = new ArrayList<>();
        int k = HeartArena.ringOf(plate), s = HeartArena.sectorOf(plate);
        double a0 = HeartArena.sectorFrom(s) + 0.012, a1 = a0 + Math.PI * 2 / HeartArena.SECTORS - 0.024;
        double r0 = HeartArena.RING_IN[k] + 0.1, r1 = HeartArena.RING_OUT[k] + 0.9;
        for (double r : new double[] {r0, r1}) {
            int steps = Math.max(2, (int) Math.round((a1 - a0) * r));
            for (int i = 0; i <= steps; i++) {
                double a = a0 + (a1 - a0) * i / steps;
                out.add(new Vec3(CX + Math.cos(a) * r, y, CZ + Math.sin(a) * r));
            }
        }
        for (double a : new double[] {a0, a1}) {
            int steps = (int) Math.round(r1 - r0);
            for (int i = 1; i < steps; i++) {
                double r = r0 + (r1 - r0) * i / steps;
                out.add(new Vec3(CX + Math.cos(a) * r, y, CZ + Math.sin(a) * r));
            }
        }
        return out;
    }

    static Vec3 inPlate(int plate, double y) {
        int k = HeartArena.ringOf(plate), s = HeartArena.sectorOf(plate);
        double a = HeartArena.sectorFrom(s) + R.nextDouble() * Math.PI * 2 / HeartArena.SECTORS;
        double r = HeartArena.RING_IN[k] + R.nextDouble() * (HeartArena.RING_OUT[k] + 1 - HeartArena.RING_IN[k]);
        return new Vec3(CX + Math.cos(a) * r, y, CZ + Math.sin(a) * r);
    }

    static BlockState plateState(Level level, int plate, int height) {
        double[] m = HeartArena.middle(plate);
        BlockState st = level.getBlockState(BlockPos.containing(m[0], FLOOR + height, m[1]));
        return st.isAir() ? Blocks.GOLD_BLOCK.defaultBlockState() : st;
    }

    // ---- the room ---------------------------------------------------------------------------------------------------

    /** A plate about to move: its outline lit (violet if it rises against you, gold as cover, dim if it sinks), dust lifting off it. */
    static void plateTell(Level level, int plate, int look) {
        int col = look == HeartCues.COVERS ? FONT_GOLD : look == HeartCues.RISES ? BLIGHT : BLIGHT_DEEP;
        int deep = look == HeartCues.COVERS ? FONT_DEEP : BLUE;
        double y = FLOOR + 1.08;
        for (Vec3 at : outline(plate, y)) {
            if (ClientConfig.particles(1, R) == 0 || R.nextInt(3) != 0) continue;
            glint(col, deep, 0.24f, 8).spawn(level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(4); i++) {
            Vec3 at = inPlate(plate, y);
            smoke(ASH, 0.5f, 0.3f, 18).setMotion(0, 0.04 + R.nextDouble() * 0.03, 0).spawn(level, at.x, at.y, at.z);
        }
        if (look == HeartCues.RISES) {
            for (int i = 0; i < n(3); i++) {
                Vec3 at = inPlate(plate, y);
                mote(BLIGHT, BLIGHT_DEEP, 0.3f, 12).setMotion(0, 0.06, 0).spawn(level, at.x, at.y, at.z);
            }
        }
    }

    /** A plate grinding a block up or down: chips of its plate spat from its edges, dust rolling off. */
    static void plateGrind(Level level, int plate, int height) {
        BlockState st = plateState(level, plate, height);
        List<Vec3> edge = outline(plate, FLOOR + 1 + Math.max(0, height) - 0.2);
        for (int i = 0; i < n(Math.min(14, edge.size() / 3)); i++) {
            Vec3 at = edge.get(R.nextInt(edge.size()));
            terrain(st, 0.12f + R.nextFloat() * 0.08f, 16 + R.nextInt(8)).setMotion(jitter(0.08), 0.12 + R.nextDouble() * 0.1, jitter(0.08))
                    .spawn(level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(3); i++) {
            Vec3 at = edge.get(R.nextInt(edge.size()));
            smoke(ASH, 1.0f, 0.3f, 24).setMotion(jitter(0.02), 0.02, jitter(0.02)).spawn(level, at.x, FLOOR + 1.2, at.z);
        }
    }

    /** A plate heaves up under people: a burst at its middle, chips flung out of it, a violet shock along its rim. */
    static void plateHeave(Level level, Vec3 at, int plate) {
        BlockState st = plateState(level, plate, 1);
        flare(BLIGHT, BLIGHT_DEEP, 2.2f, 10).spawn(level, at.x, at.y + 0.5, at.z);
        for (int i = 0; i < n(18); i++) {
            Vec3 p = inPlate(plate, at.y + 0.2);
            terrain(st, 0.16f + R.nextFloat() * 0.1f, 22 + R.nextInt(10)).setMotion(jitter(0.1), 0.35 + R.nextDouble() * 0.2, jitter(0.1)).spawn(level, p.x, p.y, p.z);
        }
        for (Vec3 p : outline(plate, at.y + 0.1)) {
            if (R.nextInt(4) != 0 || ClientConfig.particles(1, R) == 0) continue;
            spark(BLIGHT, SCULK, 0.8f, 0.1f, 8).setMotion(0, 0.35, 0).spawn(level, p.x, p.y, p.z);
        }
    }

    /** The pupil about to open: cracks spreading over its glass, the Blight's light leaking up through them. */
    static void pupilTell(Level level, float k) {
        for (int i = 0; i < n(2 + (int) (k * 4)); i++) {
            double a = R.nextDouble() * Math.PI * 2, r = R.nextDouble() * (HeartPlan.PUPIL - 1);
            crack(1.2f + R.nextFloat(), 30).spawn(level, CX + Math.cos(a) * r, FLOOR + 1.03, CZ + Math.sin(a) * r);
            mote(BLUE, BLIGHT, 0.3f, 18).setMotion(0, 0.05, 0).spawn(level, CX + Math.cos(a) * r, FLOOR + 1.1, CZ + Math.sin(a) * r);
        }
        if (R.nextInt(3) == 0) ring(BLIGHT, HeartArena.PUPIL_OPEN, 14).setTransparencyData(fade(0.4f + 0.4f * k)).spawn(level, CX, FLOOR + 1.05, CZ);
    }

    /** The pupil opening (or shutting) a step: shards of its glass and plate dropping into the pit's dark round its rim. */
    static void pupilOpen(Level level, int radius, boolean opening) {
        int k = n(Math.min(30, radius * 2));
        for (int i = 0; i < k; i++) {
            double a = R.nextDouble() * Math.PI * 2;
            double x = CX + Math.cos(a) * radius, z = CZ + Math.sin(a) * radius;
            sprite(ModParticles.SHARD, FONT_GOLD, WAX_DEEP, 0.18f, 26).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setGravityStrength(1.1f).setMotion(-Math.cos(a) * 0.05, opening ? 0.05 : 0.15, -Math.sin(a) * 0.05).spawn(level, x, FLOOR + 1, z);
        }
        for (int i = 0; i < n(3); i++) {
            double a = R.nextDouble() * Math.PI * 2;
            smoke(BLIGHT_DEEP, 1.4f, 0.45f, 30).setMotion(0, 0.05, 0).spawn(level, CX + Math.cos(a) * radius, FLOOR + 0.5, CZ + Math.sin(a) * radius);
        }
    }

    /** The pit's Blight: sculk flame licking its bottom, violet motes and dark smoke rising off it. */
    static void pitWash(Level level, int radius) {
        double bottom = FLOOR - HeartArena.PIT_DEEP + 1;
        double flat = Math.max(2, radius - HeartArena.PIT_DEEP);
        for (int i = 0; i < n(10); i++) {
            double a = R.nextDouble() * Math.PI * 2, r = Math.sqrt(R.nextDouble()) * flat;
            double x = CX + Math.cos(a) * r, z = CZ + Math.sin(a) * r;
            sprite(ModParticles.FLAME, SCULK, BLIGHT, 0.4f, 14).setMotion(0, 0.05, 0).spawn(level, x, bottom + 0.2, z);
            if ((i & 1) == 0) mote(BLIGHT, BLIGHT_DEEP, 0.35f, 30).setMotion(jitter(0.01), 0.07, jitter(0.01)).spawn(level, x, bottom + 0.5, z);
        }
        for (int i = 0; i < n(2); i++) {
            double a = R.nextDouble() * Math.PI * 2, r = R.nextDouble() * flat;
            smoke(BLIGHT_DEEP, 1.8f, 0.4f, 40).setMotion(0, 0.04, 0).spawn(level, CX + Math.cos(a) * r, bottom + 0.6, CZ + Math.sin(a) * r);
        }
    }

    /** A ram about to beat: its frame in the wall glowing at the seams, and the floor it will sweep marked out in violet. */
    static void ramTell(Level level, int ram, int out, float k) {
        double ang = HeartArena.ramAngle(ram), c = Math.cos(ang), s = Math.sin(ang);
        double half = HeartArena.RAM_HALF + 0.5;
        int rest = Math.max(0, out - HeartArena.THRUST);
        double face = Bands.HEART_R - rest;
        // the face's frame: its sides and top
        for (int i = 0; i < n(10); i++) {
            double across, up;
            switch (R.nextInt(3)) {
                case 0 -> { across = -half; up = R.nextDouble() * HeartArena.RAM_H; }
                case 1 -> { across = half; up = R.nextDouble() * HeartArena.RAM_H; }
                default -> { across = (R.nextDouble() * 2 - 1) * half; up = HeartArena.RAM_H; }
            }
            double x = CX + face * c - across * s, z = CZ + face * s + across * c;
            glint(FONT_GOLD, EMBER, 0.3f, 8).spawn(level, x - c * 0.3, FLOOR + 1 + up, z - s * 0.3);
        }
        // the path it sweeps, filling in as the beat comes
        for (int i = 0; i < n(4 + (int) (k * 10)); i++) {
            double al = face - R.nextDouble() * (out - rest), ac = (R.nextDouble() * 2 - 1) * half;
            double x = CX + al * c - ac * s, z = CZ + al * s + ac * c;
            mote(BLIGHT, BLIGHT_DEEP, 0.24f, 8).spawn(level, x, FLOOR + 1.1, z);
        }
    }

    /** A ram's blow: dust and chips burst off its face, a shock along the floor in front of it. */
    static void ramStrike(Level level, int ram, int out) {
        double ang = HeartArena.ramAngle(ram), c = Math.cos(ang), s = Math.sin(ang);
        double face = Bands.HEART_R - out - 0.6;
        BlockState st = Blocks.GOLD_BLOCK.defaultBlockState();
        for (int i = 0; i < n(20); i++) {
            double ac = (R.nextDouble() * 2 - 1) * (HeartArena.RAM_HALF + 0.5), up = R.nextDouble() * HeartArena.RAM_H;
            double x = CX + face * c - ac * s, z = CZ + face * s + ac * c;
            terrain(st, 0.14f + R.nextFloat() * 0.08f, 20).setMotion(-c * 0.25 + jitter(0.08), 0.1 + R.nextDouble() * 0.15, -s * 0.25 + jitter(0.08))
                    .spawn(level, x, FLOOR + 1 + up, z);
        }
        for (int i = 0; i < n(8); i++) {
            double ac = (R.nextDouble() * 2 - 1) * (HeartArena.RAM_HALF + 1);
            double x = CX + face * c - ac * s, z = CZ + face * s + ac * c;
            smoke(ASH, 1.6f, 0.4f, 26).setMotion(-c * 0.12, 0.02, -s * 0.12).spawn(level, x, FLOOR + 1.3, z);
        }
        flare(FONT_GOLD, WAX_DEEP, 2f, 8).spawn(level, CX + face * c, FLOOR + 3.5, CZ + face * s);
        ScreenFx.impact(new Vec3(CX + face * c, FLOOR + 2, CZ + face * s), 0, 0.25f, 16);
    }

    // ---- marks before a blow ----------------------------------------------------------------------------------------

    /** A charge's line laid on the floor ahead of it: violet dots running out from its feet, thicker as it comes. */
    static void chargeLine(Level level, Vec3 a, Vec3 b, float k) {
        double len = a.distanceTo(b);
        int dots = n((int) Math.round(len * (0.4 + 0.9 * k)));
        for (int i = 0; i < dots; i++) {
            Vec3 at = along(a, b, R.nextDouble() * Math.min(1, 0.3 + k));
            mote(BLIGHT, BLIGHT_DEEP, 0.26f + 0.12f * k, 8).spawn(level, at.x + jitter(0.4), at.y + 0.1, at.z + jitter(0.4));
        }
        if (k > 0.6f && R.nextInt(2) == 0) ring(BLIGHT, 2.2f, 8).setTransparencyData(fade(0.5f)).spawn(level, b.x, b.y + 0.05, b.z);
    }

    /** A ring on the floor where a blow will land: its rim, and a disc filling in from the middle as it comes (gold-tipped for a throw). */
    static void ringTell(Level level, Vec3 at, float r, float k, boolean thrown) {
        int rim = thrown ? EMBER : BLIGHT;
        int dots = Math.max(10, (int) (r * 4));
        for (int i = 0; i < dots; i++) {
            if (ClientConfig.particles(1, R) == 0 || R.nextInt(2) != 0) continue;
            double a = i * Math.PI * 2 / dots;
            mote(rim, BLIGHT_DEEP, 0.24f, 6).spawn(level, at.x + Math.cos(a) * r, at.y + 0.12, at.z + Math.sin(a) * r);
        }
        double fill = r * Math.max(0.1, Math.min(1, k));
        for (int i = 0; i < n(3 + (int) (r * k)); i++) {
            double a = R.nextDouble() * Math.PI * 2, d = Math.sqrt(R.nextDouble()) * fill;
            glint(BLIGHT, BLUE, 0.2f, 7).spawn(level, at.x + Math.cos(a) * d, at.y + 0.1, at.z + Math.sin(a) * d);
        }
    }

    /** The lash winding up: the ring it will sweep, and the root on its back throwing sparks. */
    static void lashTell(Level level, Vec3 at, float r, float k) {
        ringTell(level, at, r, k, false);
        for (int i = 0; i < n(2); i++) spark(BLIGHT, SCULK, 0.8f, 0.1f, 8).setMotion(upward(0.6).scale(0.3)).spawn(level, at.x, at.y + 4.2, at.z);
    }

    static void slabTrail(Level level, Vec3 at) {
        smoke(ASH, 1.2f, 0.35f, 18).spawn(level, at.x + jitter(0.6), at.y, at.z + jitter(0.6));
        if (R.nextInt(2) == 0) spark(FONT_GOLD, WAX_DEEP, 0.6f, 0.1f, 8).setMotion(randomDir().scale(0.2)).spawn(level, at.x, at.y, at.z);
    }

    /** The slab lands and shatters: plate chips everywhere, a flare, dust rolling out across its reach. */
    static void slabShatter(Level level, Vec3 at, float r) {
        BlockState st = Blocks.GOLD_BLOCK.defaultBlockState();
        flare(WAX, WAX_DEEP, 2.4f, 10).spawn(level, at.x, at.y + 0.6, at.z);
        ring(FONT_GOLD, r, 12).spawn(level, at.x, at.y + 0.08, at.z);
        crack(1.8f, 50).spawn(level, at.x, at.y + 0.03, at.z);
        for (int i = 0; i < n(28); i++) {
            terrain(st, 0.16f + R.nextFloat() * 0.14f, 26 + R.nextInt(12)).setMotion(upward(0.3).scale(0.25 + R.nextDouble() * 0.2))
                    .spawn(level, at.x + jitter(1.2), at.y + 0.5, at.z + jitter(1.2));
        }
        for (int i = 0; i < n(6); i++) smoke(ASH, 1.8f, 0.4f, 30).setMotion(randomDir().scale(0.08)).spawn(level, at.x + jitter(1), at.y + 0.4, at.z + jitter(1));
        ScreenFx.impact(at, 0, 0.3f, 20);
    }

    /** The root whipping round it: a wheel of violet streaks at shin height, sparks thrown off its tip. */
    static void lash(Level level, Vec3 at, float r) {
        int k = n(36);
        for (int i = 0; i < k; i++) {
            double a = i * Math.PI * 2 / Math.max(1, k), rr = r * (0.6 + 0.4 * R.nextDouble());
            double x = at.x + Math.cos(a) * rr, z = at.z + Math.sin(a) * rr;
            spark(BLIGHT, SCULK, 1.4f, 0.14f, 8).setMotion(-Math.sin(a) * 0.6, 0, Math.cos(a) * 0.6).spawn(level, x, at.y + 0.7, z);
        }
        ring(BLIGHT, r, 10).spawn(level, at.x, at.y + 0.1, at.z);
    }

    // ---- the caged stare --------------------------------------------------------------------------------------------

    /** Its eye fixing: the Blight's light drawn into it, a flare swelling. */
    static void stareUp(Level level, Vec3 eye, float k) {
        for (int i = 0; i < n(4); i++) {
            Vec3 o = randomDir().scale(2.5 + R.nextDouble());
            mote(BLUE, BLIGHT, 0.3f, 10).setMotion(o.scale(-0.1)).spawn(level, eye.x + o.x, eye.y + o.y, eye.z + o.z);
        }
        flare(BLUE, BLIGHT, 0.8f + 1.6f * k, 6).spawn(level, eye.x, eye.y, eye.z);
    }

    /** The stare's beam: a line of the Blight's light from its eye to its spot on the floor, the floor scorching there. */
    static void stareBeam(Level level, Vec3 eye, Vec3 spot) {
        double len = eye.distanceTo(spot);
        int k = n(Math.min(40, (int) (len * 0.9)));
        for (int i = 0; i < k; i++) {
            Vec3 at = along(eye, spot, (i + R.nextDouble()) / Math.max(1, k));
            mote(BLUE, BLIGHT, 0.4f, 4).spawn(level, at.x, at.y, at.z);
        }
        flare(BLUE, BLIGHT, 1.4f, 6).spawn(level, spot.x, spot.y + 0.2, spot.z);
        if (R.nextInt(3) == 0) crack(1.2f, 60).spawn(level, spot.x, spot.y + 0.02, spot.z);
        smoke(BLIGHT_DEEP, 0.9f, 0.4f, 20).setMotion(0, 0.05, 0).spawn(level, spot.x + jitter(0.4), spot.y + 0.2, spot.z + jitter(0.4));
        for (int i = 0; i < n(2); i++) spark(BLUE, BLIGHT, 0.6f, 0.1f, 6).setMotion(upward(0.4).scale(0.3)).spawn(level, spot.x, spot.y + 0.1, spot.z);
    }

    // ---- weak points ------------------------------------------------------------------------------------------------

    /** A hit on its open eye: a white-gold flash, glints scattering, a splash of the Blight's light (bigger in the pit). */
    static void eyeHit(Level level, Vec3 eye, boolean pit) {
        flare(FONT, FONT_GOLD, pit ? 2.6f : 1.8f, 8).spawn(level, eye.x, eye.y, eye.z);
        for (int i = 0; i < n(pit ? 12 : 8); i++) glint(FONT, FONT_GOLD, 0.3f, 12).setMotion(randomDir().scale(0.15)).spawn(level, eye.x, eye.y, eye.z);
        for (int i = 0; i < n(6); i++) spark(BLUE, BLIGHT, 0.8f, 0.1f, 8).setMotion(randomDir().scale(0.4)).spawn(level, eye.x, eye.y, eye.z);
    }

    /** Where a lance passed: a scar of light hanging in the air a few seconds, drifting and fading. */
    static void lanceScar(Level level, Vec3 from, Vec3 to) {
        double len = from.distanceTo(to);
        int k = n(Math.min(50, (int) (len * 1.2)));
        for (int i = 0; i < k; i++) {
            Vec3 at = along(from, to, R.nextDouble());
            mote(FONT_GOLD, FONT_DEEP, 0.22f, 50 + R.nextInt(30)).setTransparencyData(GenericParticleData.create(0f, 0.6f, 0f).setEasing(Easing.SINE_OUT, Easing.QUAD_IN).build())
                    .setMotion(jitter(0.008), 0.004, jitter(0.008)).spawn(level, at.x + jitter(0.1), at.y + jitter(0.1), at.z + jitter(0.1));
        }
    }

    /** A ledge battery near full: Font rising off its top, brighter when its lance is ready. */
    static void ledgeHum(Level level, Vec3 at, int charge) {
        for (int i = 0; i < n(charge >= 3 ? 5 : 2); i++) {
            mote(FONT, FONT_GOLD, 0.26f, 26).setMotion(jitter(0.01), 0.06 + R.nextDouble() * 0.04, jitter(0.01)).spawn(level, at.x + jitter(0.9), at.y, at.z + jitter(0.9));
        }
        if (charge >= 3) glint(FONT, FONT_GOLD, 0.4f, 10).spawn(level, at.x + jitter(1), at.y - 1 + jitter(1.5), at.z + jitter(1));
    }

    // ---- form changes -----------------------------------------------------------------------------------------------

    /** A bar of the cage snaps: its chips spray, sparks, a crack of violet. */
    static void barSnap(Level level, Vec3 at, int state) {
        BlockState st = state(state);
        for (int i = 0; i < n(20); i++) {
            terrain(st, 0.16f + R.nextFloat() * 0.1f, 30 + R.nextInt(15)).setMotion(randomDir().scale(0.3))
                    .spawn(level, at.x + jitter(0.4), at.y + jitter(5), at.z + jitter(0.4));
        }
        flare(BLIGHT, BLIGHT_DEEP, 2f, 8).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(8); i++) spark(BLUE, BLIGHT, 1.2f, 0.12f, 10).setMotion(randomDir().scale(0.5)).spawn(level, at.x, at.y, at.z);
        ScreenFx.impact(at, 0, 0.15f, 70);
    }

    /** The root tears: a violet flash, its stuff spraying down, dark smoke rolling out of the wound. */
    static void rootTear(Level level, Vec3 at) {
        flare(BLIGHT, BLIGHT_DEEP, 5f, 16).spawn(level, at.x, at.y, at.z);
        flare(FONT, BLUE, 2.4f, 10).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(30); i++) spark(BLIGHT, SCULK, 2f, 0.16f, 14).setMotion(randomDir().scale(0.7)).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(16); i++) {
            Vec3 o = randomDir();
            smoke(BLIGHT_DEEP, 2.2f, 0.55f, 50).setMotion(o.scale(0.1)).spawn(level, at.x + o.x * 1.5, at.y + o.y * 1.5, at.z + o.z * 1.5);
        }
        for (int i = 0; i < n(16); i++) {
            sprite(ModParticles.DROPLET, BLIGHT, BLIGHT_DEEP, 0.16f, 40).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setGravityStrength(0.8f)
                    .setMotion(jitter(0.1), -0.05, jitter(0.1)).spawn(level, at.x + jitter(1.5), at.y, at.z + jitter(1.5));
        }
    }

    /** Dragged to the pupil: its feet ploughing the floor, chips and sparks thrown, a smear of the Blight behind. */
    static void drag(Level level, Vec3 at, Vec3 toward) {
        BlockState st = level.getBlockState(BlockPos.containing(at).below());
        if (st.isAir()) st = Blocks.GOLD_BLOCK.defaultBlockState();
        Vec3 d = toward.subtract(at).multiply(1, 0, 1);
        Vec3 back = d.lengthSqr() < 1e-4 ? Vec3.ZERO : d.normalize().scale(-0.2);
        for (int i = 0; i < n(8); i++) {
            terrain(st, 0.14f, 20).setMotion(back.x + jitter(0.1), 0.2 + R.nextDouble() * 0.1, back.z + jitter(0.1)).spawn(level, at.x + jitter(1.2), at.y + 0.1, at.z + jitter(1.2));
        }
        for (int i = 0; i < n(2); i++) spark(FONT_GOLD, EMBER, 0.8f, 0.1f, 8).setMotion(back.scale(2).add(0, 0.2, 0)).spawn(level, at.x, at.y + 0.2, at.z);
        mote(BLIGHT, BLIGHT_DEEP, 0.5f, 60).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.1, at.z);
    }

    /**
     * The finale: the six lances bend in and braid into one column of light rising out of the Heart, the hall flashes
     * white, and the Blight is wrung out of it in a dark spiral.
     */
    static void finale(Level level, Vec3 c, float[] p) {
        for (int i = 0; i + 2 < p.length; i += 3) {
            Vec3 from = c.add(p[i], p[i + 1], p[i + 2]);
            int k = n(30);
            for (int j = 0; j < k; j++) {
                double t = (j + R.nextDouble()) / k;
                // a curve that bends upward into the column as it nears the Heart
                Vec3 at = along(from, c, t).add(0, Math.sin(t * Math.PI) * 4 + t * t * 3, 0);
                mote(FONT, FONT_GOLD, 0.5f, 20 + R.nextInt(10)).setMotion(0, 0.05, 0).spawn(level, at.x, at.y, at.z);
            }
        }
        for (int i = 0; i < n(60); i++) {
            double h = R.nextDouble() * 40, a = R.nextDouble() * Math.PI * 2, r = 0.6 + R.nextDouble() * 1.2;
            mote(FONT, FONT_GOLD, 0.7f, 30 + R.nextInt(20)).setMotion(0, 0.25, 0).spawn(level, c.x + Math.cos(a) * r, c.y + h, c.z + Math.sin(a) * r);
        }
        for (int i = 0; i < n(40); i++) {
            double t = i / 40.0, a = t * Math.PI * 8, r = 7 * (1 - t) + 0.5;
            smoke(BLIGHT_DEEP, 2f, 0.6f, 40).setMotion(-Math.sin(a) * 0.15 - Math.cos(a) * 0.08, 0.12, Math.cos(a) * 0.15 - Math.sin(a) * 0.08)
                    .spawn(level, c.x + Math.cos(a) * r, c.y - 2 + t * 6, c.z + Math.sin(a) * r);
        }
        ScreenFx.flash(FONT, 0.85f, 30);
        ScreenFx.impact(c, FONT, 1f, 150);
    }

    /** A cut tendril's stump thrashing where it fell: sparks and chips whipped about, a little smoke. */
    static void thrash(Level level, Vec3 at) {
        for (int i = 0; i < n(10); i++) {
            double a = R.nextDouble() * Math.PI * 2;
            spark(BLIGHT, SCULK, 1.2f, 0.12f, 10).setMotion(Math.cos(a) * 0.5, 0.15, Math.sin(a) * 0.5).spawn(level, at.x, at.y + 0.6, at.z);
        }
        shockChunks(level, at, 2.5, Blocks.GOLD_BLOCK.defaultBlockState(), 10);
        smoke(BLIGHT_DEEP, 1.4f, 0.45f, 30).setMotion(0, 0.04, 0).spawn(level, at.x, at.y + 0.5, at.z);
    }

    static void shake(Vec3 at, float power, float range) {
        var player = Minecraft.getInstance().player;
        if (player == null || range <= 0) return;
        double d = player.position().distanceTo(at);
        if (d > range) return;
        float k = (float) (1 - d / range);
        ScreenFx.shake(power * k, 8 + (int) (power * 16));
    }

    // ---- the room's own life, from the Heart's client ticks ---------------------------------------------------------

    /** The heights of the rib lamps (over the floor) that face the hall under the vault. */
    private static final int[] LAMPS = {6, 18, 30, 42};

    /**
     * A tick of the room's life while the Heart is near: on its beat the pupil and the rib lamps swell; the vault drips the
     * Blight; dust hangs in the light coming up through the pupil. {@code eye} is its open eye in the world (or null),
     * pulsing white-gold.
     */
    public static void ambient(Level level, int tick, boolean caged, Vec3 eye) {
        if (Math.floorMod(tick, HeartMoves.BEAT) == 0) {
            boolean pit = level.getBlockState(BlockPos.containing(CX, FLOOR, CZ)).isAir();
            if (pit) flare(BLUE, BLIGHT, 5f, 18).setTransparencyData(fade(0.35f)).spawn(level, CX, FLOOR - 4, CZ);
            else {
                flare(FONT_GOLD, FONT_DEEP, 7f, 18).setTransparencyData(fade(0.3f)).spawn(level, CX, FLOOR + 1.3, CZ);
                ring(FONT_GOLD, HeartPlan.PUPIL, 20).setTransparencyData(fade(0.35f)).spawn(level, CX, FLOOR + 1.06, CZ);
            }
            for (int i = 0; i < HeartPlan.RIBS; i++) {
                double a = HeartPlan.ribAngle(i), r = Bands.HEART_R + 0.4;
                for (int y : LAMPS) {
                    if (ClientConfig.particles(1, R) == 0) continue;
                    flare(FONT_GOLD, WAX, 1.3f, 10).setTransparencyData(fade(0.55f)).spawn(level, CX + Math.cos(a) * r, FLOOR + y + 0.5, CZ + Math.sin(a) * r);
                }
            }
        }
        if ((tick & 1) == 0 && ClientConfig.particles(1, R) > 0) {
            double a = R.nextDouble() * Math.PI * 2, r = Math.sqrt(R.nextDouble()) * 46;
            double dome = FLOOR + Bands.HEART_HIGH - Bands.HEART_HIGH * 0.35 * (r / Bands.HEART_R) * (r / Bands.HEART_R) - 0.6;
            sprite(ModParticles.DROPLET, BLIGHT, BLIGHT_DEEP, 0.12f, 60).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setGravityStrength(0.5f)
                    .spawn(level, CX + Math.cos(a) * r, dome, CZ + Math.sin(a) * r);
        }
        if (tick % 3 == 0 && ClientConfig.particles(1, R) > 0) {
            double a = R.nextDouble() * Math.PI * 2, r = Math.sqrt(R.nextDouble()) * (HeartPlan.PUPIL - 1);
            mote(FONT_GOLD, ASH, 0.22f, 70).setTransparencyData(GenericParticleData.create(0f, 0.35f, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                    .setMotion(jitter(0.005), 0.03, jitter(0.005)).spawn(level, CX + Math.cos(a) * r, FLOOR + 1.5 + R.nextDouble() * 14, CZ + Math.sin(a) * r);
        }
        if (eye != null && tick % 5 == 0) {
            flare(FONT, SKY, 1.1f, 6).spawn(level, eye.x, eye.y, eye.z);
            if (R.nextInt(2) == 0) glint(FONT, FONT_GOLD, 0.25f, 10).setMotion(randomDir().scale(0.05)).spawn(level, eye.x, eye.y, eye.z);
        }
    }
}
