package com.jams.relicforge.client.archivist;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.archivist.fight.FightClient;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.jams.relicforge.core.archivist.inside.InsideClient;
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
 *   <li>PRELUDE: glitches that come oftener as the journal surfaces: the sun flickers out and the Archivist's eye looks in through its hole; a screen repairs itself
 *   and then un-repairs in the Annex's blue; something knocks on the dome from outside, three times on the beat; and,
 *   late, for a frame or two the screens thin and far behind them is a dark shape with a few eyes in it.</li>
 *   <li>OPENING: the three blows as the server lands them, the burst, the claws ripping it open and holding the flaps;
 *   the body far off until it is open, then coming down to it; its arms reaching for the ground as Act 1's reaches say.
 *   Every later blow widens the wound.</li>
 *   <li>RETURN: the same, with freed arms going back to gold and Act 3's pieces steering the hands. In the INSIDE piece
 *   its arms keep reaching for ground (boarders ride it up), and its inner rings show as the ring worlds they are inside,
 *   ring one won back district by district as the fight inside goes.</li>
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
        /** Ticks into the sun going out (flickering off, the eye behind it, flickering back), or negative for none. */
        public float blink = -1;
        /** Ticks into the blue un-repair of the screen the last repair picked, or negative for none. */
        public float blue = -1;
        /** The game time this frame was made for. */
        public double now;
        /**
         * Where the core was for the tick's mesh (the arms and hands are placed from it); {@link #core} is where it is
         * this frame, so the body glides between ticks.
         */
        public float[] built;

        public boolean any() {
            return tear != null || look != null || blink >= 0 || blue >= 0;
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

    /** Where the camera was when the look began (dome units): the look stays put there, shake or walk as you will. */
    private record Test(String what, double at, float x, float z) {}

    static final float KNOCK_LEN = 330, GLIMPSE_LEN = 14, BLINK_LEN = 46, BLUE_LEN = 360;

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
        mc.player.playSound(ArchivistSounds.BURST, 0.6f, 0.25f);
        mc.player.playSound(ArchivistSounds.HEARTBEAT, 1.6f, 0.5f);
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
        // rf435: the sun flickers out, the eye shows behind it, and the sun flickers back
        double bt = test != null && what.equals("blink") ? now - t0 : now - blinkAt;
        if (bt >= 0 && bt < BLINK_LEN) f.blink = (float) bt;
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
                s.cx = test.x + 2600;
                s.cz = test.z;
            } else {
                s.cx = knockX;
                s.cz = knockZ;
            }
            s.t = Math.floor(kt);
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
        float[] centre = test != null ? new float[] {test.x + 1800, 0, test.z + 1200}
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
            // rf437: the server's blows come further apart than the tear's own; what each threw down keeps falling
            s.landed = new double[3];
            for (int i = 0; i < 3; i++) s.landed[i] = Double.isNaN(BLOWS[i]) ? -1 : now - BLOWS[i];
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
        if (test == null && inside(stage)) {
            // the fight inside it, as the server has it: its inner rings are the ring worlds people are on, and ring
            // one's districts turn gold and its great eyes open as they are won (rings two and three not yet fought)
            l.worlds = 1;
            l.cleansed = new int[] {0, 0, InsideClient.cleanMask() & 63};
            l.eyesOpen = new int[] {0, 0, InsideClient.eyeMask() & 63};
            l.grafts = InsideClient.grafts();
        }
        // the body glides; everything torn moves on the tick (its pieces are built once a tick)
        f.core = new float[] {s.cx, FingerSky.core(coreY(s.t, s.wound)), s.cz};
        s.t = Math.floor(s.t);
        l.reach = clamp(since / 16);
        // hands on the flaps, worked out where the tick's core is (the body's mesh is built there)
        // (half a tick on, so the gliding body is never more than half a tick from its arms)
        float[] built = {s.cx, FingerSky.core(coreY(s.t + 0.5, s.wound)), s.cz};
        WitnessMesh.placeHands(s, l, built);
        for (int j = 0; j < WitnessMesh.ARMS; j++) l.reachTo[j] = add(l.reachTo[j], built);
        l.via = new float[WitnessMesh.ARMS][][];
        l.point = new float[WitnessMesh.ARMS];
        java.util.Arrays.fill(l.point, -1);
        float[][] was = l.reachTo.clone();
        if (stage != Stage.AFTERMATH) {
            // the Return's INSIDE piece: takings carry on, now for boarding, so its arms reach for ground as in Act 1
            if (test == null && (stage == Stage.OPENING || inside(stage))) reaches(s, l, now, mc);
            if (test == null && stage == Stage.RETURN) setPieces(s, l);
        }
        for (int j = 0; j < WitnessMesh.ARMS; j++) {
            // an arm sent elsewhere has let go of its flap
            if (l.reachTo[j] != was[j]) l.hold[j] = null;
            l.reachTo[j] = new float[] {l.reachTo[j][0] - built[0], l.reachTo[j][1] - built[1], l.reachTo[j][2] - built[2]};
            if (l.via[j] != null) {
                for (int k = 0; k < l.via[j].length; k++) l.via[j][k] = new float[] {l.via[j][k][0] - built[0], l.via[j][k][1] - built[1], l.via[j][k][2] - built[2]};
            }
        }
        aim(l, built, eye);
        if (test == null && stage == Stage.RETURN) FingerSky.after(l, built);
        f.look = l;
        f.built = built;
    }

    /** The Return's INSIDE piece: people riding the ground it takes up into it, and fighting in its outer ring. */
    private static boolean inside(Stage stage) {
        return stage == Stage.RETURN && ReturnClient.piece() == SetPiece.INSIDE;
    }

    private static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    /** Ticks into the tear on {@link DomeTear}'s own clock, from the blows as they landed (the server spaces them wider). */
    private static double blowTime(double now) {
        if (Double.isNaN(BLOWS[0])) return -1;
        if (Double.isNaN(BLOWS[1])) return Math.min(now - BLOWS[0], DomeTear.KNOCK_2 - 1);
        if (Double.isNaN(BLOWS[2])) return DomeTear.KNOCK_2 + Math.min(now - BLOWS[1], DomeTear.KNOCK_2 - 1);
        return DomeTear.BURST + (now - BLOWS[2]);
    }

    /**
     * Far off while it breaks in; once the hole is open it comes down to it in one long glide, easing in and easing
     * to a stop over the hole, then hangs there breathing slowly on the beat.
     */
    static float coreY(double t, float wound) {
        float far = 30000, near = 13500 - 4000 * clamp(wound);
        double since = t - DomeTear.OPENED;
        if (since <= 0) return far;
        float k = clamp((float) (since / DESCENT));
        // smootherstep: no jolt at either end
        float e = k * k * k * (k * (k * 6 - 15) + 10);
        float breath = 120 * (float) Math.sin(Math.PI * 2 * since / (WitnessMesh.BEAT * 4)) * e;
        return far + (near - far) * e + breath;
    }

    /** Ticks the body takes to come down to the hole. */
    static final float DESCENT = 600;

    /**
     * Act 1's reaches: an arm lets go of its flap, comes in over the hole and down through it, and hovers its hand
     * over the ground with one finger down; it taps, and goes back up the way it came with what it took hanging from
     * that fingertip ({@link ReachPath}, which the lifted ground follows too).
     */
    private static void reaches(DomeTear.State s, WitnessMesh.Look l, double now, Minecraft mc) {
        long tick = (long) Math.floor(now);
        float partial = (float) (now - tick);
        for (FightClient.Reach r : FightClient.reaches()) {
            float ph = r.phase(tick, partial);
            if (ph >= 2) continue;
            int j = Math.floorMod(r.id(), WitnessMesh.ARMS);
            ReachPath.Pose p = ReachPath.pose(r, ph, l.reachTo[j]);
            l.reachTo[j] = p.wrist;
            l.via[j] = p.via;
            l.point[j] = p.flick;
        }
    }

    /**
     * Act 3: the Fingers' arm points its finger down into the world ({@link FingerSky}); at the Rim two of its freed arms
     * (gold again) heave under the dome's edge where they hold it; in the Falling Sky each pinned limb hangs from its
     * hub down to where the thrown ground has to hit it.
     */
    private static void setPieces(DomeTear.State s, WitnessMesh.Look l) {
        SetPiece piece = ReturnClient.piece();
        int[] p = ReturnClient.points();
        if (piece == null || p == null) return;
        if (piece == SetPiece.FINGERS) {
            FingerSky.hand(l, p);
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
                l.via[arm] = ReachPath.into(l.reachTo[arm]);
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
            float[] eye = eyeDome(mc);
            test = new Test(what, now, eye[0], eye[2]);
            if (what.equals("blue")) com.jams.relicforge.client.sky.TornSky.repair(now);
            if (what.equals("smash")) {
                ScreenFx.shake(0.6f, 30);
            }
        }
        if (mc.player != null) mc.player.displayClientMessage(Component.translatable("message.relicforge.archivistsky", what), true);
        return 1;
    }

    /** The tear's clock as last ticked, for the rips' cues. */
    private static double cuedAt = Double.NaN;

    /**
     * Blows in the local smash land as the real ones do (shake and sound), on DomeTear's own clock; and in the local
     * smash and the real one alike, each claw's rip lands with a crack and a jolt on the tick its hand slams down.
     */
    @SubscribeEvent
    public static void cues(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        double now = mc.level.getGameTime();
        double t;
        if (test != null && test.what.equals("smash")) {
            t = now - test.at;
            if (t == DomeTear.KNOCK_2 || t == DomeTear.BURST) {
                boolean burst = t == DomeTear.BURST;
                ScreenFx.shake(burst ? 1.1f : 0.6f, burst ? 60 : 30);
                mc.player.playSound(ArchivistSounds.BURST, 2, 0.2f);
                if (burst) mc.player.playSound(SoundEvents.GLASS_BREAK, 2, 0.4f);
            }
        } else if (test == null && stage() == Stage.OPENING) {
            t = blowTime(now);
        } else {
            cuedAt = Double.NaN;
            return;
        }
        double was = cuedAt;
        cuedAt = t;
        if (Double.isNaN(was) || t < was) return;
        for (int i = 0; i < DomeTear.RIPS; i++) {
            double r = DomeTear.ripTime(i);
            if (was < r && t >= r) {
                mc.player.playSound(SoundEvents.GLASS_BREAK, 1.4f, 0.5f + 0.05f * i);
                mc.player.playSound(ArchivistSounds.BURST, 0.8f, 0.6f);
                ScreenFx.shake(0.35f, 12);
            }
        }
    }
}
