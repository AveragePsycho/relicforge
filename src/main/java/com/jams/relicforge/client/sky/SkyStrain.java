package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.network.SkyStrainPacket;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static com.jams.relicforge.client.sky.IndoorSky.*;

/**
 * The sky screens feel the Blight (E3, mid-game plan). The server says how much strain there is round the place you
 * stand ({@code blight.PlaceStrain}); the screens slip oftener the more there is. Under a Convergence they now and then
 * stop pretending for a beat and show the Lattice, the Annex's ribbed shell, seams lit in the Convergence's colour, a
 * pulse running out from the crown.
 *
 * <p>Place beats (P1a): the slips are rolled from the level's clock and the {@link #PLACE}-block square you stand in,
 * so players standing together see the same slip at the same moment.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SkyStrain {
    private SkyStrain() {}

    /** How coarse a place is for the rolls. */
    static final int PLACE = 256;
    /** Strain that adds one more of the big glitch's base rate; the most it multiplies by. */
    static final float PER = 25, MOST = 10;
    /** Under a Convergence: the Lattice about every minute and a half. */
    static final float LATTICE_CHANCE = 1 / 1800f;

    private static int strain;
    private static boolean lattice;
    private static int colour = Aspect.ANNEX.colour;

    public static void apply(SkyStrainPacket msg) {
        strain = Math.max(0, msg.strain());
        lattice = msg.lattice();
        if (msg.lattice()) colour = msg.colour();
    }

    /** The strain round here, as last told. */
    public static int strain() {
        return strain;
    }

    /** How many times the base rate the big glitch comes at here: 1 with no Blight about. */
    static float rate(ClientLevel level) {
        return Math.min(MOST, 1 + strain / PER);
    }

    static boolean lattice(ClientLevel level) {
        return lattice;
    }

    /** The place key for a camera at ({@code x}, {@code z}). */
    static long place(double x, double z) {
        return Math.floorDiv((long) Math.floor(x), PLACE) * 0x9E3779B97F4A7C15L ^ Math.floorDiv((long) Math.floor(z), PLACE) * 0xC2B2AE3D27D4EB4FL;
    }

    /** A roll from 0 to 1 that every client in the same place makes alike on the same tick. */
    static double roll(long tick, long place, int salt) {
        long h = tick * 0xD6E8FEB86659FD93L + place + salt * 0x632BE59BD9B4E019L;
        h ^= h >>> 32;
        h *= 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Hex cells this wide on the dome, and their seams this wide. */
    static final float CELL = WALL / 9, SEAM = 22 * S;

    /**
     * The Lattice over the whole dome, {@code t} ticks into its beat: near-black plates, hex seams lit faintly in the
     * Convergence's colour, and one swell of light running out from the crown to the rim over the beat.
     */
    static void drawLattice(BufferBuilder b, Matrix4f pose, float floor, double t, ClientLevel level) {
        float[] plate = rgb(0x05070C);
        for (int ring = 0; ring < SkyScreens.RINGS_P; ring++) {
            for (int seg = 0; seg < SkyScreens.SEGS; seg++) {
                float k = 0.85f + 0.3f * hash(ring, seg, 91);
                SkyScreens.flat(b, pose, floor, ring, seg, 0, 1, 0, 1, scale(plate, k), 1);
            }
        }
        float[] lit = rgb(colour);
        float phase = (float) Math.min(1, t / SkyScreens.Events.LATTICE_TICKS);
        float h = CELL;
        int n = (int) (WALL / h) + 2;
        for (int q = -n; q <= n; q++) {
            for (int r = -n; r <= n; r++) {
                float cx = h * 1.5f * q, cz = h * (float) Math.sqrt(3) * (r + q / 2f);
                for (int e = 0; e < 3; e++) {
                    double a0 = Math.PI / 3 * e, a1 = Math.PI / 3 * (e + 1);
                    float x0 = cx + h * (float) Math.cos(a0), z0 = cz + h * (float) Math.sin(a0);
                    float x1 = cx + h * (float) Math.cos(a1), z1 = cz + h * (float) Math.sin(a1);
                    float mid = (float) Math.hypot((x0 + x1) / 2, (z0 + z1) / 2) / WALL;
                    if (mid > 0.98f) continue;
                    float wave = Math.max(0, 1 - Math.abs(mid - phase) * 6);
                    float glow = 0.3f + 0.9f * wave;
                    seam(b, pose, floor, x0, z0, x1, z1, scale(lit, glow), Math.min(1, 0.55f + wave));
                }
            }
        }
    }

    /** One seam from ({@code x0}, {@code z0}) to ({@code x1}, {@code z1}), laid on the dome in a few pieces. */
    private static void seam(BufferBuilder b, Matrix4f pose, float floor, float x0, float z0, float x1, float z1, float[] c, float a) {
        float dx = x1 - x0, dz = z1 - z0, len = (float) Math.hypot(dx, dz);
        float nx = -dz / len * SEAM, nz = dx / len * SEAM;
        int steps = 3;
        for (int i = 0; i < steps; i++) {
            float f0 = (float) i / steps, f1 = (float) (i + 1) / steps;
            float ax = x0 + dx * f0, az = z0 + dz * f0, bx = x0 + dx * f1, bz = z0 + dz * f1;
            SkyScreens.put(b, pose, onDome(ax - nx, az - nz, floor), c, a);
            SkyScreens.put(b, pose, onDome(ax + nx, az + nz, floor), c, a);
            SkyScreens.put(b, pose, onDome(bx + nx, bz + nz, floor), c, a);
            SkyScreens.put(b, pose, onDome(bx - nx, bz - nz, floor), c, a);
        }
    }

    private static float[] onDome(float x, float z, float floor) {
        float r = Math.min(WALL - 1, (float) Math.hypot(x, z));
        return SkyScreens.point(r, (float) Math.atan2(z, x), floor);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        strain = 0;
        lattice = false;
    }
}
