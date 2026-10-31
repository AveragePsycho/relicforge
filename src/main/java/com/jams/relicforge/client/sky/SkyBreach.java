package com.jams.relicforge.client.sky;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.Breach;
import com.jams.relicforge.network.SkyBreachPacket;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static com.jams.relicforge.client.sky.IndoorSky.*;

/**
 * The Blight seal in the sky screens (secrets step 7, {@link Breach}). While the Hive culture's cell fails, a few screens
 * crack top to bottom and seep ichor, more each day, and the screens slip oftener. The night after the cell breaks, the
 * screens die in a wave out from one place round the dome, ichor running in the dead glass; at dawn they start coming
 * back one at a time. Nothing is said: this is the only word anyone gets that something was let out.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SkyBreach {
    private SkyBreach() {}

    private static float failing;
    private static long tearAt = -1;
    private static float origin;

    public static void apply(SkyBreachPacket msg) {
        failing = Math.max(0, Math.min(1, msg.failing()));
        tearAt = msg.tearAt();
        origin = msg.origin();
    }

    /** {@code /skyscreen failing|tear}: this client alone sees a cell nearly gone, or tonight's tear starting now. */
    static void preview(long now, boolean tear) {
        if (tear) {
            failing = 0;
            tearAt = now;
        } else {
            failing = 0.9f;
            tearAt = -1;
        }
    }

    /** How many times oftener the screens slip while the cell fails. */
    static float rate() {
        return 1 + failing * 6;
    }

    /** Whether the tear is in the sky {@code now}. */
    static boolean tearing(double now) {
        return tearAt >= 0 && Breach.tearing(now - tearAt);
    }

    static void draw(BufferBuilder b, Matrix4f pose, float floor, double now) {
        float[] ichor = rgb(Breach.ICHOR), crack = rgb(0x050608), dead = rgb(0x07080B);
        // Failing: cracked screens, ichor beading down from the top edge, breathing slowly.
        int n = Breach.seeps(failing);
        for (int i = 0; i < n; i++) {
            int ring = 2 + (int) (hash(i, 7, 311) * (SkyScreens.RINGS_P - 4)), seg = (int) (hash(i, 13, 977) * SkyScreens.SEGS) % SkyScreens.SEGS;
            float at = 0.3f + 0.4f * hash(i, 5, 41), breathe = 0.5f + 0.5f * (float) Math.sin(now * 0.015 + i * 1.7);
            SkyScreens.flat(b, pose, floor, ring, seg, at - 0.015f, at + 0.015f, 0, 1, crack, 0.85f);
            float run = 0.2f + 0.6f * hash(i, 9, 77) * (0.6f + 0.4f * failing);
            SkyScreens.flat(b, pose, floor, ring, seg, at - 0.06f, at + 0.06f, 0, run, ichor, (0.2f + 0.4f * failing) * (0.6f + 0.4f * breathe));
        }
        // The tear: a wave of dead screens, ichor in the glass, held through the night, mended screen by screen at dawn.
        if (!tearing(now)) return;
        double t = now - tearAt;
        float ox = (float) Math.cos(origin) * WALL * 0.6f, oz = (float) Math.sin(origin) * WALL * 0.6f, widest = WALL * 1.6f;
        float front = (float) Math.min(1, t / Breach.SPREAD);
        for (int ring = 0; ring < SkyScreens.RINGS_P; ring++) {
            float r = Math.min(WALL, (ring + 0.5f) * SkyScreens.PANEL_STEP);
            for (int seg = 0; seg < SkyScreens.SEGS; seg++) {
                float th = SkyScreens.th(seg, 0.5f);
                float d = (float) Math.hypot(r * Math.cos(th) - ox, r * Math.sin(th) - oz) / widest;
                if (Breach.dead(t, d, hash(ring, seg, 733))) {
                    SkyScreens.flat(b, pose, floor, ring, seg, 0, 1, 0, 1, dead, 0.96f);
                    if (hash(ring, seg, 41) < 0.35f) {
                        float f = 0.15f + 0.7f * hash(ring, seg, 59), pulse = 0.5f + 0.5f * (float) Math.sin(now * 0.05 + ring + seg * 0.3);
                        SkyScreens.flat(b, pose, floor, ring, seg, f, f + 0.05f, 0, 0.3f + 0.7f * hash(ring, seg, 61), ichor, 0.25f + 0.35f * pulse);
                    }
                } else if (front < 1 && Math.abs(d - front) < 0.025f) {
                    // the wave's edge: a flash of ichor as each screen goes
                    SkyScreens.flat(b, pose, floor, ring, seg, 0, 1, 0, 1, ichor, 0.55f);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        failing = 0;
        tearAt = -1;
    }
}
