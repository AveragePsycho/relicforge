package com.jams.relicforge.client.archivist;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.archivist.fight.FightClient;
import com.jams.relicforge.client.archivist.fight.LiftedGround;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * What the finale does to the overworld's sky, frame by frame (finale step 2): reads the finale's state
 * ({@link ArchivistClient}, Act 1's {@link FightClient}, Act 3's {@link ReturnClient}) and turns it into a tear in the
 * screens ({@link DomeTear}) and the far body over it ({@link WitnessMesh}), for {@code client.sky.TornSky} to draw.
 *
 * <ul>
 *   <li>PRELUDE: glitches that come oftener as the journal surfaces: the stepped sun blinks; a screen repairs itself
 *   and then un-repairs in the Annex's blue; something knocks on the dome from outside, three times on the beat; and,
 *   late, for a frame or two the screens thin and far behind them is a dark shape with a few eyes in it.</li>
 *   <li>OPENING: the three blows as the server lands them, the burst, the claws ripping it open and holding the flaps;
 *   the body far off until it is open, then coming down to it; its arms reaching for the ground as Act 1's reaches say.
 *   Every later blow widens the wound.</li>
 *   <li>RETURN: the same, with freed arms going back to gold and Act 3's pieces steering the hands.</li>
 *   <li>AFTERMATH: the sky still open; the body its own again. CURED: the sky is whole.</li>
 * </ul>
 *
 * Works in the dome's units ({@link DomeTear}): centred on the dome, floor at y 0, the wall at 15000 before the dome's
 * stretch to the real wall's radius. {@code /archivistsky} (ops) plays any of it locally for a look.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ArchivistSky {
    private ArchivistSky() {}

    /** What to draw this frame. */
    public static final class Frame {
        /** The tear, or null for whole screens. */
        public DomeTear.State tear;
        /** The body, or null for none; {@link #core} is where its centre is, dome units. */
        public WitnessMesh.Look look;
        public float[] core;
        /** How far the screens have thinned (a glimpse), 0..1. */
        public float glimpse;
        /** How far the stepped sun's lid is down, 0..1. */
        public float blink;
        /** Ticks into the blue un-repair of the screen the last repair picked, or negative for none. */
        public float blue = -1;
        /** The game time this frame was made for. */
        public double now;

        public boolean any() {
            return tear != null || look != null || blink > 0 || blue >= 0;
        }
    }

    // ---- what has happened ----------------------------------------------------------------------------------------

    /** Game time each of the first three blows landed, as this client saw them; NaN for not yet. */
    private static final double[] BLOWS = {Double.NaN, Double.NaN, Double.NaN};
    private static int seen = -1;
    /** The wound as it was before the last blow, and when that blow landed (it widens with a snap). */
    private static float woundFrom, woundTo;
    private static double woundAt = -1e9;

    /** The prelude's tells: when each last began (game time). */
    private static double knockAt = -1e9, glimpseAt = -1e9, blinkAt = -1e9, blueAt = -1e9;
    private static float knockX, knockZ;
    private static int knocks;

    /** A local look at a stage (the command), or null to follow the world. */
    private static Test test;

    private record Test(String what, double at) {}

    static final float KNOCK_LEN = 330, GLIMPSE_LEN = 14, BLINK_LEN = 26, BLUE_LEN = 360;

    /** Wound for {@code strikes} blows: 0 at the burst, toward 1 as later blows widen it (the agreed 1 - 0.85^n). */
    static float wound(int strikes) {
        return strikes <= Pace.STRIKES ? 0 : 1 - (float) Math.pow(0.85, strikes - Pace.STRIKES);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused() || mc.player == null) return;
        double now = level.getGameTime();
        Stage stage = stage();
        int strikes = strikes();
        if (seen < 0) {
            // joined part way: what has landed landed long ago
            seen = strikes;
            for (int i = 0; i < Math.min(3, strikes); i++) BLOWS[i] = now - 100000;
            woundFrom = woundTo = wound(strikes);
        } else if (strikes > seen) {
            for (int i = seen; i < Math.min(3, strikes); i++) BLOWS[i] = now;
            if (strikes > Pace.STRIKES) {
                woundFrom = woundNow(now);
                woundTo = wound(strikes);
                woundAt = now;
            }
            seen = strikes;
        } else if (strikes < seen) {
            // the world went back (a test, the Godbox): start again
            forget();
            seen = strikes;
        }
        if (stage == Stage.PRELUDE && test == null) prelude(level, mc, now);
        if (test != null && test.what.equals("knock")) {
            float t = (float) (now - test.at);
            if (t == 0 || t == 40 || t == 80) knockSound(mc);
        }
        if (knocks > 0 && now - knockAt >= (3 - knocks) * WitnessMesh.BEAT) {
            knocks--;
            knockSound(mc);
        }
    }

    private static void forget() {
        BLOWS[0] = BLOWS[1] = BLOWS[2] = Double.NaN;
        woundFrom = woundTo = 0;
        woundAt = -1e9;
    }

    private static float woundNow(double now) {
        float k = DomeTear.snap(now - woundAt);
        return woundFrom + (woundTo - woundFrom) * Math.min(1.1f, k);
    }

    private static Stage stage() {
        if (test != null) {
            return switch (test.what) {
                case "smash", "open" -> Stage.OPENING;
                case "return" -> Stage.RETURN;
                case "after" -> Stage.AFTERMATH;
                default -> Stage.PRELUDE;
            };
        }
        return ArchivistClient.stage();
    }

    private static int strikes() {
        return test != null ? 0 : ArchivistClient.strikes();
    }

    /** The prelude's tells, oftener as the journal surfaces (corruption 0..1). */
    private static void prelude(ClientLevel level, Minecraft mc, double now) {
        float c = (float) ArchivistClient.corruption01();
        if (c <= 0) return;
        RandomSource rng = level.getRandom();
        // at the last entry each comes every few minutes; early on, rarely
        if (now - blinkAt > 600 && rng.nextFloat() < c / 7000f) blinkAt = now;
        if (now - blueAt > BLUE_LEN && rng.nextFloat() < c / 6000f) blue(now);
        if (c > 0.3f && now - knockAt > 1200 && rng.nextFloat() < (c - 0.2f) / 8000f) knock(mc, now);
        if (c > 0.55f && now - glimpseAt > 2400 && rng.nextFloat() < (c - 0.45f) / 9000f) {
            glimpseAt = now;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BEACON_AMBIENT, 0.4f, 0.5f));
        }
    }

    private static void blue(double now) {
        blueAt = now;
        com.jams.relicforge.client.sky.TornSky.repair(now);
    }

    /** Something knocks from outside, in front of you and well up the sky: three times, on the beat. */
    private static void knock(Minecraft mc, double now) {
        knockAt = now;
        knocks = 3;
        float yaw = (float) Math.toRadians(mc.gameRenderer.getMainCamera().getYRot());
        float th = (float) Math.atan2(Math.cos(yaw), -Math.sin(yaw));
        float[] eye = eyeDome(mc);
        float d = 2200 + 1600 * mc.level.getRandom().nextFloat();
        knockX = eye[0] + d * (float) Math.cos(th);
        knockZ = eye[2] + d * (float) Math.sin(th);
    }

    private static void knockSound(Minecraft mc) {
        if (mc.player == null) return;
        mc.player.playSound(SoundEvents.GENERIC_EXPLODE, 0.6f, 0.25f);
        mc.player.playSound(SoundEvents.WARDEN_HEARTBEAT, 1.6f, 0.5f);
        ScreenFx.shake(0.25f, 10);
    }

    // ---- the frame ------------------------------------------------------------------------------------------------

    /** Where the camera is, dome units ({@code TornSky} says how the dome stands). */
    static float[] eyeDome(Minecraft mc) {
        net.minecraft.world.phys.Vec3 c = mc.gameRenderer.getMainCamera().getPosition();
        return com.jams.relicforge.client.sky.TornSky.toDome(c.x, c.y, c.z);
    }

    /** This frame, or null when the sky is as it always was. */
    public static Frame frame(ClientLevel level, float partial) {
        Minecraft mc = Minecraft.getInstance();
        double now = level.getGameTime() + (double) partial;
        Stage stage = stage();
        Frame f = new Frame();
        f.now = now;
        float[] eye = eyeDome(mc);
        if (stage == Stage.PRELUDE) prelude(f, now, eye);
        else if (stage.skyOpen()) open(f, stage, now, eye, mc);
        return f.any() ? f : null;
    }

    private static void prelude(Frame f, double now, float[] eye) {
        double t0 = test != null ? test.at : 0;
        String what = test != null ? test.what : "";
        // the sun's lid: down in steps, held, up
        double bt = test != null && what.equals("blink") ? now - t0 : now - blinkAt;
        if (bt >= 0 && bt < BLINK_LEN) {
            float t = (float) bt;
            f.blink = t < 6 ? (float) Math.floor(t / 1.5f) / 4 : t < 16 ? 1 : 1 - (float) Math.floor((t - 16) / 2.5f) / 4;
            f.blink = Math.max(0, Math.min(1, f.blink));
        }
        double ut = test != null && what.equals("blue") ? now - t0 - 190 : now - blueAt - 190;
        if (ut >= 0 && ut < BLUE_LEN - 190) f.blue = (float) ut;
        // knocks
        double kt = test != null && what.equals("knock") ? now - t0 : now - knockAt;
        if (kt >= 0 && kt < KNOCK_LEN) {
            DomeTear.State s = new DomeTear.State();
            s.knock = true;
            s.scale = 0.3f;
            s.gap = WitnessMesh.BEAT;
            if (test != null) {
                s.cx = eye[0] + 2600;
                s.cz = eye[2];
            } else {
                s.cx = knockX;
                s.cz = knockZ;
            }
            s.t = kt;
            s.heal = Math.max(0, Math.min(1, (float) (kt - 130) / 180));
            s.seed = (int) (s.cx * 7 + s.cz * 13);
            s.ex = eye[0];
            s.ey = eye[1];
            s.ez = eye[2];
            f.tear = s;
        }
        // a glimpse: the screens thin for a frame or two, and far behind them, a dark shape and a few eyes
        double gt = test != null && what.equals("glimpse") ? now - t0 : now - glimpseAt;
        if (gt >= 0 && gt < GLIMPSE_LEN) {
            float[] gl = {0, 0.22f, 0.4f, 0.12f, 0, 0, 0, 0, 0, 0.3f, 0, 0, 0, 0};
            f.glimpse = gl[Math.min(gl.length - 1, (int) gt)];
            if (f.glimpse > 0) {
                WitnessMesh.Look l = new WitnessMesh.Look();
                l.time = now;
                l.blight = 0.3f;
                l.eyes = 0.12f;
                l.open = 0;
                l.dim = 0.94f;
                l.glare = false;
                f.look = l;
                f.core = new float[] {eye[0] + 1500, 30000, eye[2] + 900};
                aim(l, f.core, eye);
            }
        }
    }

    private static void open(Frame f, Stage stage, double now, float[] eye, Minecraft mc) {
        DomeTear.State s = new DomeTear.State();
        float[] centre = test != null ? new float[] {eye[0] + 1800, 0, eye[2] + 1200}
                : com.jams.relicforge.client.sky.TornSky.toDome(ArchivistClient.tearX(), 0, ArchivistClient.tearZ());
        s.cx = centre[0];
        s.cz = centre[2];
        s.seed = 1 + ArchivistClient.tearX() * 31 + ArchivistClient.tearZ() * 17;
        s.ex = eye[0];
        s.ey = eye[1];
        s.ez = eye[2];
        if (test != null) {
            s.t = test.what.equals("smash") ? now - test.at : DomeTear.OPENED + 2000 + (now - test.at);
            s.wound = 0;
        } else {
            s.t = blowTime(now);
            s.wound = woundNow(now);
        }
        if (s.t < 0) return;
        f.tear = s;
        if (s.t < DomeTear.BURST - 1) return;

        WitnessMesh.Look l = new WitnessMesh.Look();
        l.time = now;
        float since = (float) (s.t - DomeTear.BURST);
        l.blight = stage == Stage.AFTERMATH ? 0 : 0.5f;
        l.eyes = stage == Stage.AFTERMATH ? 0.6f : 0.35f;
        l.open = clamp((since - 260) / 220);
        int blighted = test != null ? 2 : ArchivistClient.armsBlighted();
        l.armsTaken = stage == Stage.AFTERMATH ? 0 : Math.max(0, blighted - (test != null ? 0 : ArchivistClient.armsFreed()));
        if (test == null && stage == Stage.RETURN && ReturnClient.piece() != null) {
            // the Return frees arms in the order they're fought, so go by which, not how many
            l.armsTaken = blighted;
            l.freedMask = ReturnClient.freed();
        }
        l.dish = 0.6f;
        float y = coreY(s, now);
        f.core = new float[] {s.cx, y, s.cz};
        l.reach = clamp(since / 30);
        l.reachTo = new float[WitnessMesh.ARMS][];
        boolean holding = false;
        for (int j = 0; j < WitnessMesh.ARMS; j++) {
            float[] p = gripOrHover(s, j);
            if (DomeTear.grip(s, j) != null) holding = true;
            l.reachTo[j] = p;
        }
        if (stage != Stage.AFTERMATH) {
            if (test == null && stage == Stage.OPENING) reaches(s, l, now, mc);
            if (test == null && stage == Stage.RETURN) setPieces(s, l);
        }
        l.grip = holding ? 0.85f : 0.45f;
        for (int j = 0; j < WitnessMesh.ARMS; j++) l.reachTo[j] = new float[] {l.reachTo[j][0] - f.core[0], l.reachTo[j][1] - f.core[1], l.reachTo[j][2] - f.core[2]};
        aim(l, f.core, eye);
        f.look = l;
    }

    /** Ticks into the tear on {@link DomeTear}'s own clock, from the blows as they landed (the server spaces them wider). */
    private static double blowTime(double now) {
        if (Double.isNaN(BLOWS[0])) return -1;
        if (Double.isNaN(BLOWS[1])) return Math.min(now - BLOWS[0], DomeTear.KNOCK_2 - 1);
        if (Double.isNaN(BLOWS[2])) return DomeTear.KNOCK_2 + Math.min(now - BLOWS[1], DomeTear.KNOCK_2 - 1);
        return DomeTear.BURST + (now - BLOWS[2]);
    }

    /** Far off while it breaks in; once the hole is open it comes down to it, a lurch on each beat. */
    static float coreY(DomeTear.State s, double now) {
        float far = 30000, near = 13500 - 4000 * clamp(s.wound);
        double since = s.t - DomeTear.OPENED;
        if (since <= 0) return far;
        float beats = (float) (since / WitnessMesh.BEAT);
        int whole = (int) Math.floor(beats);
        float step = whole + V.smooth((beats - whole) / 0.25f);
        return far + (near - far) * V.smooth(clamp(step / 8));
    }

    /** On the flap its rip tore, or over the place its rip will tear, dome units. */
    private static float[] gripOrHover(DomeTear.State s, int j) {
        float[] g = DomeTear.grip(s, j);
        if (g != null) return new float[] {g[0] + g[3] * 140, g[1] + g[4] * 140, g[2] + g[5] * 140};
        float a = DomeTear.ripAngle(s, j);
        float e = Math.max(DomeTear.edge(s, a), DomeTear.HOLE * 0.4f) + 500;
        float x = s.cx + e * (float) Math.cos(a), z = s.cz + e * (float) Math.sin(a);
        return new float[] {x, DomeTear.vaultY((float) Math.hypot(x, z)) + 700, z};
    }

    /** Act 1's reaches: an arm lets go of its flap and comes down to the ground, and goes back up with what it took. */
    private static void reaches(DomeTear.State s, WitnessMesh.Look l, double now, Minecraft mc) {
        long tick = (long) Math.floor(now);
        float partial = (float) (now - tick);
        for (FightClient.Reach r : FightClient.reaches()) {
            float ph = r.phase(tick, partial);
            if (ph >= 2) continue;
            int j = Math.floorMod(r.id(), WitnessMesh.ARMS);
            float[] ground = com.jams.relicforge.client.sky.TornSky.toDome(r.x(), r.groundY(), r.z());
            float[] from = l.reachTo[j];
            // what it lifts goes up with it
            double lift = 0;
            for (LiftedGround.Lift g : LiftedGround.lifts()) if (g.id == r.id()) lift = g.risen(tick, partial);
            float k = ph < 1 ? V.smooth(ph) : 1 - V.smooth(ph - 1);
            float[] to = {ground[0], ground[1] + 60 + (float) lift, ground[2]};
            l.reachTo[j] = new float[] {from[0] + (to[0] - from[0]) * k, from[1] + (to[1] - from[1]) * k, from[2] + (to[2] - from[2]) * k};
        }
    }

    /**
     * Act 3: the arm the Reach is fighting comes down from its own hub to the wrist; at the Rim two of its freed arms
     * (gold again) heave under the dome's edge where they hold it; in the Falling Sky each pinned limb hangs from its
     * hub down to where the thrown ground has to hit it.
     */
    private static void setPieces(DomeTear.State s, WitnessMesh.Look l) {
        SetPiece piece = ReturnClient.piece();
        int[] p = ReturnClient.points();
        if (piece == null || p == null) return;
        if (piece == SetPiece.REACH && p.length >= 3) {
            int arm = p.length >= 4 ? Math.floorMod(p[3], WitnessMesh.ARMS) : 0;
            l.reachTo[arm] = com.jams.relicforge.client.sky.TornSky.toDome(p[0], p[1], p[2]);
        } else if (piece == SetPiece.RIM && p.length >= 4) {
            // it heaves at the rim where they hold it: two hands under the dome's edge there, lifting
            int[] arms = freedFirst(2);
            for (int i = 0; i < 2; i++) {
                float[] d = com.jams.relicforge.client.sky.TornSky.toDome(p[i * 2], 0, p[i * 2 + 1]);
                float r = (float) Math.hypot(d[0], d[2]);
                float heave = (1 - ReturnClient.progress()) * 120 * (float) Math.abs(Math.sin(l.time * 0.05));
                l.reachTo[arms[i]] = new float[] {d[0], DomeTear.vaultY(r) + heave, d[2]};
            }
        } else if (piece == SetPiece.FALLING_SKY) {
            for (int i = 3; i + 3 < p.length; i += 4) {
                int arm = Math.floorMod(p[i], WitnessMesh.ARMS);
                l.reachTo[arm] = com.jams.relicforge.client.sky.TornSky.toDome(p[i + 1], p[i + 2], p[i + 3]);
            }
        }
    }

    /** {@code n} arms for the Rim's hands: the freed ones first (they help), then the arms the Blight never took. */
    private static int[] freedFirst(int n) {
        int[] out = new int[n];
        int k = 0;
        for (int j = 0; j < WitnessMesh.ARMS && k < n; j++) if (ReturnClient.freed(j)) out[k++] = j;
        for (int j = WitnessMesh.ARMS - 1; j >= 0 && k < n; j--) if (!ReturnClient.freed(j) && j >= ArchivistClient.armsBlighted()) out[k++] = j;
        for (int j = 0; k < n; j++) out[k++] = j;
        return out;
    }

    /** The body's eyes look at the camera. */
    private static void aim(WitnessMesh.Look l, float[] core, float[] eye) {
        l.ex = eye[0] - core[0];
        l.ey = eye[1] - core[1];
        l.ez = eye[2] - core[2];
    }

    static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    // ---- hooks ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
        seen = -1;
        test = null;
    }

    /** {@code /archivistsky smash|open|return|after|knock|glimpse|blink|blue|off}: a local look (ops only). */
    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("archivistsky").requires(s -> s.hasPermission(2))
                .then(Commands.argument("what", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            for (String s : new String[] {"smash", "open", "return", "after", "knock", "glimpse", "blink", "blue", "off"}) b.suggest(s);
                            return b.buildFuture();
                        })
                        .executes(ctx -> run(StringArgumentType.getString(ctx, "what")))));
    }

    private static int run(String what) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0;
        double now = mc.level.getGameTime();
        if (what.equals("off")) test = null;
        else {
            test = new Test(what, now);
            if (what.equals("blue")) com.jams.relicforge.client.sky.TornSky.repair(now);
            if (what.equals("smash")) {
                ScreenFx.shake(0.6f, 30);
            }
        }
        if (mc.player != null) mc.player.displayClientMessage(Component.translatable("message.relicforge.archivistsky", what), true);
        return 1;
    }

    /** Blows in the local smash land as the real ones do (shake and sound), on DomeTear's own clock. */
    @SubscribeEvent
    public static void testBlows(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || test == null || !test.what.equals("smash")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        double t = mc.level.getGameTime() - test.at;
        if (t == DomeTear.KNOCK_2 || t == DomeTear.BURST) {
            boolean burst = t == DomeTear.BURST;
            ScreenFx.shake(burst ? 1.1f : 0.6f, burst ? 60 : 30);
            mc.player.playSound(SoundEvents.GENERIC_EXPLODE, 2, 0.2f);
            if (burst) mc.player.playSound(SoundEvents.GLASS_BREAK, 2, 0.4f);
        }
        for (int i = 0; i < 7; i++) if (t == DomeTear.ripTime(i)) mc.player.playSound(SoundEvents.GLASS_BREAK, 1.2f, 0.5f + 0.05f * i);
    }
}
