package com.jams.relicforge.client.gun;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.assembly.Hands;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Assemblies step 4c, reworked after Jams's first playtest (2026-12-10): how a gun sits in the hands, from the parts
 * it's built of. A Compact frame with no stock is held out in one hand; a stocked gun is shouldered with the off hand on
 * its foregrip or handguard; a Heavy frame is carried low at the hip. In first person both arms are drawn on the gun (the
 * grip hand on the grip, the off hand on {@link GunModels.GunModel#fore}), it sits close and large as a held gun does,
 * aiming brings the sight's line to the middle of the screen, a shot throws it back and up, it drifts as held weight does (sway), and a reload
 * rolls it over while the off hand swaps the magazine or feeds the tube.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GunPoses {
    private GunPoses() {}

    // --- third person ----------------------------------------------------------------------------------

    /**
     * Shouldered (Jams's 2026-12-10 third-person shots): the grip arm turned in across the chest as a rifle is held, the gun
     * turned back to point along the look, and the off arm laid along the line to the foregrip (or as near it as an arm of
     * fixed length can come).
     */
    static final HumanoidModel.ArmPose SHOULDER = HumanoidModel.ArmPose.create("RELICFORGE_GUN_SHOULDER", true, (model, entity, arm) -> {
        float pitch = model.head.xRot, yaw = model.head.yRot;
        hold(model, entity, arm, -Mth.HALF_PI + pitch + 0.05f, yaw, 0.35f, pitch, yaw);
    });

    /** One arm straight out along the look. */
    static final HumanoidModel.ArmPose OUT = HumanoidModel.ArmPose.create("RELICFORGE_GUN_OUT", false, (model, entity, arm) -> {
        var main = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        main.yRot = model.head.yRot;
        main.xRot = -Mth.HALF_PI + model.head.xRot - (model.crouching ? 0.4f : 0);
        HELD = null;
        drawing = entity.getId();
    });

    /** Both arms low and forward, the gun at the hip pointing ahead, following the look only a little. */
    static final HumanoidModel.ArmPose HIP = HumanoidModel.ArmPose.create("RELICFORGE_GUN_HIP", true, (model, entity, arm) -> {
        float pitch = model.head.xRot, yaw = model.head.yRot;
        hold(model, entity, arm, -0.75f + pitch * 0.35f, yaw * 0.5f, 0.15f, pitch * 0.35f, yaw * 0.6f);
    });

    /**
     * The turn (item space) the held gun needs to point along the aim rather than along the grip arm, for the entity the
     * arm pose was just worked out for; taken once by {@link GunModels.GunModel}'s third-person transform.
     */
    @org.jetbrains.annotations.Nullable
    private static Quaternionf HELD;
    /** The entity whose arms were last posed for a gun, so the gun drawn next knows whose it is. */
    static int drawing = -1;

    @org.jetbrains.annotations.Nullable
    static Quaternionf takeHeld() {
        Quaternionf q = HELD;
        HELD = null;
        return q;
    }

    /** item space to arm space, as ItemInHandLayer turns a held item */
    private static final Quaternionf IN_HAND = new Quaternionf().rotationX(-Mth.HALF_PI).rotateY(Mth.PI);

    private static void hold(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm, float mainX, float mainY, float inward,
                             float aimPitch, float aimYaw) {
        drawing = entity.getId(); // the gun about to be drawn is this one's (GunModel's third-person transform reads it)
        boolean right = arm == HumanoidArm.RIGHT;
        var main = right ? model.rightArm : model.leftArm;
        var off = right ? model.leftArm : model.rightArm;
        float side = right ? 1 : -1;
        float crouch = model.crouching ? 0.4f : 0; // setupAnim adds this to both arms after the pose
        main.xRot = mainX - crouch;
        main.yRot = mainY - inward * side;
        main.zRot = 0;
        // where the gun should point (model space: y down, -z ahead)
        Vector3f aim = new Vector3f(-Mth.cos(aimPitch) * Mth.sin(aimYaw), Mth.sin(aimPitch), -Mth.cos(aimPitch) * Mth.cos(aimYaw));
        Quaternionf arm3 = new Quaternionf().rotationZYX(0, main.yRot, main.xRot + crouch);
        Vector3f along = arm3.transform(new Vector3f(0, 1, 0));
        Quaternionf turn = new Quaternionf().rotationTo(along, aim);
        Quaternionf rc = new Quaternionf(arm3).mul(IN_HAND);
        HELD = new Quaternionf(rc).conjugate().mul(turn).mul(rc);
        // the off hand: along the gun from the grip to the foregrip, as far as the arm reaches
        GunModels.GunModel g = GunModels.of(entity.getMainHandItem());
        if (g == null) return;
        double s = g.scaleWorn() * 16; // model pixels per gun pixel
        Vector3f grip = arm3.transform(new Vector3f(-side, 10, -2)).add(-5 * side, 2, 0);
        Vector3f up = new Quaternionf(turn).mul(rc).transform(new Vector3f(0, 1, 0));
        float u = (float) ((g.fore[1] - g.hold[1]) * s);
        float tMax = (float) Math.max(2, (g.fore[0] - g.hold[0]) * s);
        Vector3f shoulder = new Vector3f(5 * side, 2, 0);
        float reach = 10.5f, t = -1;
        for (float k = tMax; k >= 2; k -= 0.5f) {
            Vector3f f = new Vector3f(aim).mul(k).add(grip).add(new Vector3f(up).mul(u));
            if (f.distance(shoulder) <= reach) {
                t = k;
                break;
            }
        }
        if (t < 0) {
            Vector3f rel = new Vector3f(shoulder).sub(grip).sub(new Vector3f(up).mul(u));
            t = Mth.clamp(rel.dot(aim), 2, tMax);
        }
        Vector3f d = new Vector3f(aim).mul(t).add(grip).add(new Vector3f(up).mul(u)).sub(shoulder).normalize();
        off.xRot = (float) -Math.acos(Mth.clamp(d.y, -1, 1)) - crouch;
        off.yRot = (float) Math.atan2(-d.x, -d.z);
        off.zRot = 0;
    }

    public static IClientItemExtensions extensions() {
        return new IClientItemExtensions() {
            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                GunModels.GunModel g = GunModels.of(stack);
                if (g == null || hand != InteractionHand.MAIN_HAND) return null;
                return g.hands == Hands.HIP ? HIP : g.hands == Hands.ONE ? OUT : SHOULDER;
            }

            @Override
            public boolean applyForgeHandTransform(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, float pt,
                                                   float equip, float swing) {
                GunModels.GunModel g = GunModels.of(stack);
                if (g == null) return false;
                place(ps, player, arm, stack, g, pt, equip);
                return true;
            }
        };
    }

    // --- first person ----------------------------------------------------------------------------------

    /** Where the held gun's grip goes in first person: close at the hip, or with its sight on the middle of the screen. */
    static void place(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, GunModels.GunModel g, float pt, float equip) {
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float a = GunClient.aim(pt);
        double s = g.scale();
        // at the hip: low on the hand's side and out ahead, so the gun reads without walling off the view
        double hx = side * (g.hands == Hands.ONE ? 0.30 : g.hands == Hands.HIP ? 0.28 : 0.26);
        double hy = g.hands == Hands.HIP ? -0.36 : g.hands == Hands.ONE ? -0.28 : -0.27;
        double hz = g.hands == Hands.HIP ? -0.55 : g.hands == Hands.ONE ? -0.62 : -0.55;
        // sighted (Jams 2026-12-10, second ADS shots): the eye on the rear sight's top edge and far enough behind it that
        // the receiver and stock fall below the view; the gun turned on the eye only enough to put the post on the line
        double relief = g.scoped() ? 0.22 : g.optic.equals("reflex") ? 0.24 : 0.42; // the mini reflex close in, its thin frame round the dot
        if (g.hands == Hands.ONE) relief += 0.18;
        if (g.optic.equals("bead")) relief += 0.1; // a sidearm is held out at arm's length, not at the cheek
        float fix = g.post == null ? 0 : (float) Mth.clamp(-Math.atan2(g.post[1] - g.eye[1], g.post[0] - g.eye[0]), -0.09, 0.09);
        if (g.hands == Hands.HIP) a *= 0.35; // a heavy frame is never brought to the eye, only raised a little
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        // a shot: back and up, settling over a few ticks
        double since = GunClient.since(player.getId(), 0, now) + pt;
        float kick = (float) Math.exp(-since / 2.2) * (since < 12 ? 1 : 0);
        double weight = g.hands == Hands.HIP ? 1.4 : g.hands == Hands.ONE ? 0.8 : 1.0;
        double kickBack = 0.07 * kick * weight * (1 - 0.5 * a);
        // a rack: a quick twist
        double racked = GunClient.since(player.getId(), 1, now) + pt;
        float twist = racked < 10 ? (float) Math.sin(racked / 10 * Math.PI) : 0;
        // a reload, in beats (GunModels.MAG_OUT/MAG_IN): the gun comes down off the eye and rolls over to show its well,
        // bumps as the new feed seats, and a rack at the end
        float r = GunModels.reloadProgress(stack, pt);
        float tilt = 0, seat = 0, rack = 0;
        if (singles(stack)) {
            // a round at a time: held rolled over for as long as rounds go in, eased in and out (onRenderHand keeps it)
            a *= 1 - singlesEase;
            tilt = singlesEase;
        } else if (r >= 0) {
            a *= 1 - smooth(Math.min(r / 0.1f, (1 - r) / 0.1f));
            tilt = smooth(Math.min(r / 0.15f, (1 - r) / 0.12f));
            float d = (r - GunModels.MAG_IN) / 0.025f;
            seat = (float) Math.exp(-d * d);
            if (r > 0.8f && r < 0.95f) rack = (float) Math.sin((r - 0.8f) / 0.15f * Math.PI);
        }
        // how far up the sight really is once reloads have taken it off the eye (SightOverlay keeps the dot to it)
        aimShown = g.hands == Hands.HIP ? 0 : a * (1 - Math.min(1, tilt * 3));
        // sway (Insurgency-style drift, GunRules.sway): the whole gun turned about the eye. Shots go where it points, so
        // its turn on screen is matched to the world's field of view (the hand is drawn at 70).
        double[] sw = GunClient.sway(pt);
        double k = Math.tan(Math.toRadians(35)) / Math.tan(Math.toRadians(Math.max(5, GunClient.fov()) / 2));
        ps.mulPose(Axis.YP.rotationDegrees((float) (-sw[0] * k)));
        ps.mulPose(Axis.XP.rotationDegrees((float) (-sw[1] * k)));
        ps.translate(Mth.lerp(a, hx, 0) - side * 0.07 * tilt, Mth.lerp(a, hy, 0) - equip * 0.6 + 0.03 * tilt + 0.015 * seat,
                Mth.lerp(a, hz, -relief) + kickBack + 0.03 * rack);
        ps.mulPose(Axis.XP.rotation(fix * a));
        ps.translate(0, -(g.eye[1] - g.hold[1]) * s * a, (g.eye[0] - g.hold[0]) * s * a);
        // at the hip the muzzle toes in a little toward the crosshair
        ps.mulPose(Axis.YP.rotationDegrees(side * 4 * (1 - a)));
        ps.mulPose(Axis.XP.rotationDegrees(7 * kick * (float) weight + 12 * tilt - 4 * seat));
        ps.mulPose(Axis.ZP.rotationDegrees(-side * 22 * tilt + side * 12 * twist + side * 8 * rack));
        ps.mulPose(Axis.YP.rotationDegrees(side * 6 * twist));
    }

    /** The sight's aim as drawn this frame (aim less any reload pose), for overlays that must sit on the sight. */
    static float aimShown;

    /**
     * Vanilla's hand lag (ItemInHandRenderer turns the held item by a tenth of how far the view has run ahead of the
     * player's bob angles), as the screen offset of the sight's middle in GUI pixels for a screen {@code h} high, so an
     * overlay on the sight moves with the gun while the mouse turns (Jams's clip: the dot stayed put).
     */
    static double[] handLag(LocalPlayer player, float pt, int h) {
        float tx = (player.getViewXRot(pt) - Mth.lerp(pt, player.xBobO, player.xBob)) * 0.1f;
        float ty = (player.getViewYRot(pt) - Mth.lerp(pt, player.yBobO, player.yBob)) * 0.1f;
        double f = (h / 2.0) / Math.tan(Math.toRadians(35));
        return new double[]{-f * Math.tan(Math.toRadians(ty)), -f * Math.tan(Math.toRadians(tx))};
    }

    /** How far a singly loaded gun is rolled over for loading, eased each frame so rounds run on without a bob. */
    private static float singlesEase;
    private static long lastLoading;
    private static long easedAt;

    static boolean singles(ItemStack stack) {
        var p = com.jams.relicforge.workshop.Frames.profile(stack);
        return p != null && com.jams.relicforge.core.assembly.GunRules.singles(p);
    }

    private static void ease(boolean loading) {
        long t = System.nanoTime();
        float dt = easedAt == 0 ? 0 : Math.min(0.1f, (t - easedAt) / 1e9f);
        easedAt = t;
        float target = loading ? 1 : 0;
        singlesEase += (target - singlesEase) * (1 - (float) Math.exp(-dt * 9));
        if (Math.abs(target - singlesEase) < 0.002f) singlesEase = target;
    }

    private static float smooth(float u) {
        u = Mth.clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** Whether the view is down a scope now: a scoped, shoulderable gun brought nearly all the way up. */
    static boolean looksThrough(GunModels.GunModel g, float pt) {
        return g != null && g.scoped() && g.hands != Hands.HIP && GunClient.aim(pt) > 0.85f && !ScopeView.pip();
    }

    /** Where the muzzle was drawn last frame, in camera space (x right, y up, -z ahead), or null. */
    static Vector3f muzzleSeen;
    static long muzzleAt;

    /**
     * Both arms on the gun in first person. Vanilla draws no arm under a held item, so the grip hand and (two-handed) the
     * off hand are drawn here from the same pose the gun is, each arm laid along the line from below the screen's edge to
     * its hold. Also notes where the muzzle is, so shots leave the barrel that's on screen.
     */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        ItemStack stack = event.getItemStack();
        GunModels.GunModel g = GunModels.of(stack);
        if (g == null) return;
        // looking through a scope: its picture takes the view (SightOverlay), the gun and hands drop out of it
        if (looksThrough(g, event.getPartialTick())) {
            event.setCanceled(true);
            return;
        }
        HumanoidArm arm = player.getMainArm();
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float r = GunModels.reloadProgress(stack, event.getPartialTick());
        boolean singles = singles(stack);
        if (singles) {
            // between rounds the server starts the next a tick late: hold the hand low through the gap, not a hop
            long t = System.nanoTime();
            if (r >= 0) lastLoading = t;
            else if (t - lastLoading < 300_000_000L) r = 0.999f;
            ease(r >= 0);
        }
        PoseStack local = new PoseStack();
        place(local, player, arm, stack, g, event.getPartialTick(), event.getEquipProgress());
        Matrix4f m = local.last().pose();
        Vector3f grip = g.firstPerson(m, g.hold);
        Vector3f fore = g.firstPerson(m, g.fore);
        Vector3f muzzle = g.firstPerson(m, g.muzzle);
        PoseStack ps = event.getPoseStack();
        Vector4f seen = new Vector4f(muzzle, 1);
        ps.last().pose().transform(seen);
        muzzleSeen = new Vector3f(seen.x, seen.y, seen.z);
        muzzleAt = mc.level == null ? 0 : mc.level.getGameTime();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        // the moving parts (bolt, carrier, forend, charging handle, a jammed case), where they are this frame
        GunActions.Pose ap = GunActions.pose(player, stack, g, event.getPartialTick());
        GunActions.draw(ps, buffers, light, stack, g, m, ap);
        if (player.isInvisible()) return;
        boolean working = singles ? singlesEase > 0.01f : r >= 0;
        Vector3f off = fore;
        if (singles && working) off = singlesHand(ps, buffers, light, g, m, fore, r);
        else if (working) off = reloadHand(ps, buffers, light, stack, g, m, fore, r);
        // the palm under the handguard, not through it (Jams 2026-12-10 shots): the hand's middle set below the gun's
        // underside by half the arm's breadth, along the gun's own down
        // Jams 2026-12-12: on a thin barrel the hand closes round it (its middle just under the barrel's centre line,
        // the fingers up its sides) instead of hanging a gap below; a thick handguard keeps the palm under it
        Vector3f down = g.firstPerson(m, new double[]{g.fore[0], g.fore[1] - 1, g.fore[2]}).sub(fore);
        if (down.lengthSquared() > 1e-8f) {
            down.normalize();
            double[] mid = g.foreMid == null ? g.fore : g.foreMid;
            Vector3f centre = g.firstPerson(m, mid);
            float half = Math.max(0, new Vector3f(fore).sub(centre).dot(down)); // centre to the gripped underside
            float drop = half < 0.06f ? Math.max(0.03f, half + 0.075f - 0.06f) : half + 0.075f - 0.015f;
            off = new Vector3f(off).add(new Vector3f(centre).sub(fore)).add(down.mul(drop));
        }
        // working the action: the hand rides the pump's forend, or goes to the bolt's knob or the charging handle
        float[] reach = {0};
        if (!working) {
            float back = GunActions.handBack(g, ap);
            if (back != 0) off = new Vector3f(off).add(g.firstPerson(m, new double[]{g.fore[0] - back, g.fore[1], g.fore[2]}).sub(fore));
            Vector3f to = GunActions.hand(g, m, ap, reach);
            if (to != null && ap.boltHand() > 0) {
                // Jams 2026-12-13: a bolt is worked by the grip hand; the off hand stays on the gun
                boltReach = reach[0];
                boltKnob = to;
                reach[0] = 0;
            } else if (to != null) off = new Vector3f(off).lerp(to, reach[0]);
        }
        // Jams 2026-12-13: hands set by touch points; each fist's upper corner sits on the part's own touch point, so no
        // part needs a pose of its own (GunModels.mainTouch/offTouch, from tools/gen_assembly_models.py touch())
        Vector3f mainShoulder = new Vector3f(side * 0.55f, -0.8f, 0.15f), offShoulder = new Vector3f(-side * 0.42f, -0.95f, 0.2f);
        Vector3f mainHand = g.mainTouch != null ? touchHand(g, m, g.mainTouch, 0, mainShoulder, 0) : grip;
        if (boltReach > 0 && boltKnob != null) mainHand = new Vector3f(mainHand).lerp(boltKnob, boltReach);
        boltReach = 0;
        boltKnob = null;
        arm(ps, buffers, light, player, arm, mainHand, mainShoulder, 0);
        // the off arm comes up from the lower corner on its own side, so it never crosses the receiver
        if (g.hands != Hands.ONE || working || reach[0] > 0) {
            if (g.offTouch != null && !working && reach[0] <= 0)
                armAt(ps, buffers, light, player, arm.getOpposite(), g, m, g.offTouch, GunActions.handBack(g, ap), offShoulder, side * Mth.HALF_PI);
            else arm(ps, buffers, light, player, arm.getOpposite(), off, offShoulder, side * Mth.HALF_PI);
        }
    }

    /**
     * Where the off hand is during a reload (Jams 2026-12-10 asked for more than a dip), and what it carries. A box, stick
     * or drum magazine is pulled down out of the well and away, a full one brought up, slid in and seated; a tube is fed
     * a round at a time from below; anything else is worked at the feed. Beats match {@link GunModels#MAG_OUT} and
     * {@link GunModels#MAG_IN}, when the gun's own model drops and regains its feed.
     */
    private static Vector3f reloadHand(PoseStack ps, MultiBufferSource buffers, int light, ItemStack stack, GunModels.GunModel g,
                                       Matrix4f m, Vector3f fore, float r) {
        GunModels.Bounds f = g.feed;
        Vector3f well = f == null
                ? g.firstPerson(m, new double[]{g.hold[0] + 3, g.hold[1] - 1, g.hold[2]})
                : g.firstPerson(m, new double[]{(f.min[0] + f.max[0]) / 2, f.min[1], (f.min[2] + f.max[2]) / 2});
        if (g.magazine && f != null && !g.feedQuads.isEmpty()) {
            Vector3f lift = null; // how far the carried magazine is from its seat (camera space)
            Vector3f hand;
            if (r < 0.1f) hand = new Vector3f(fore).lerp(well, smooth(r / 0.1f));
            else if (r < GunModels.MAG_OUT) hand = new Vector3f(well);
            else if (r < 0.3f) {
                float u = (r - GunModels.MAG_OUT) / (0.3f - GunModels.MAG_OUT);
                lift = new Vector3f(0, -0.45f * u * u, 0.05f * u);
                hand = new Vector3f(well).add(lift);
            } else if (r < 0.45f) {
                lift = new Vector3f(0, -0.6f, 0.1f);
                hand = new Vector3f(well).add(lift);
            } else if (r < 0.65f) {
                float u = smooth((r - 0.45f) / 0.2f);
                lift = new Vector3f(0, Mth.lerp(u, -0.5f, -0.06f), Mth.lerp(u, 0.08f, 0));
                hand = new Vector3f(well).add(lift);
            } else if (r < GunModels.MAG_IN) {
                float u = (r - 0.65f) / (GunModels.MAG_IN - 0.65f);
                lift = new Vector3f(0, Mth.lerp(u * u, -0.06f, 0), 0);
                hand = new Vector3f(well).add(lift);
            } else if (r < 0.9f) hand = new Vector3f(well).lerp(fore, smooth((r - GunModels.MAG_IN) / (0.9f - GunModels.MAG_IN)));
            else hand = new Vector3f(fore);
            if (lift != null) magazine(ps, buffers, light, stack, g, m, lift);
            return hand;
        }
        // a belt, hopper or coil: the hand goes to the feed and works it
        float in = smooth(Math.min(r / 0.12f, (1 - r) / 0.12f));
        float jig = 0.02f * (float) Math.sin(r * 40);
        return new Vector3f(fore).lerp(new Vector3f(well).add(0, jig, 0), in);
    }

    /**
     * A feed loaded a round at a time: the hand drops below the feed for a round and pushes it up in, once per round, for
     * as long as rounds go in; it eases in and back out with the gun's roll.
     */
    private static Vector3f singlesHand(PoseStack ps, MultiBufferSource buffers, int light, GunModels.GunModel g, Matrix4f m,
                                        Vector3f fore, float r) {
        GunModels.Bounds f = g.feed;
        Vector3f well = f == null
                ? g.firstPerson(m, new double[]{g.hold[0] + 3, g.hold[1] - 1, g.hold[2]})
                : g.firstPerson(m, new double[]{Math.min(f.max[0], g.hold[0] + 4), f.min[1], (f.min[2] + f.max[2]) / 2});
        Vector3f hand = new Vector3f(well);
        if (r >= 0) {
            float down = -0.2f * (float) (Math.cos(r * Math.PI * 2) + 1) / 2;
            hand.add(0, down, 0.02f);
            if (r < 0.55f) shell(ps, buffers, light, hand);
        }
        return new Vector3f(fore).lerp(hand, smooth(singlesEase));
    }

    /** The magazine out of the gun, drawn from its own quads where the gun would have it, moved by {@code lift}. */
    private static void magazine(PoseStack ps, MultiBufferSource buffers, int light, ItemStack stack, GunModels.GunModel g,
                                 Matrix4f m, Vector3f lift) {
        double s = g.scale();
        ps.pushPose();
        ps.translate(lift.x, lift.y, lift.z);
        ps.mulPoseMatrix(m);
        ps.mulPose(Axis.YP.rotationDegrees(90));
        ps.scale((float) (s * 16), (float) (s * 16), (float) (s * 16));
        ps.translate(-g.hold[0] / 16, -g.hold[1] / 16, -g.hold[2] / 16);
        var vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (BakedQuad q : g.feedQuads) {
            int c = q.isTinted() ? GunModels.tint(stack, q.getTintIndex()) : -1;
            float red = (c >> 16 & 255) / 255f, green = (c >> 8 & 255) / 255f, blue = (c & 255) / 255f;
            vc.putBulkData(ps.last(), q, red, green, blue, light, OverlayTexture.NO_OVERLAY);
        }
        ps.popPose();
    }

    private static final ItemStack ROUND = new ItemStack(Items.GOLD_NUGGET);

    /** A round in the hand, small, as it's pushed into a tube. */
    private static void shell(PoseStack ps, MultiBufferSource buffers, int light, Vector3f at) {
        Minecraft mc = Minecraft.getInstance();
        ps.pushPose();
        ps.translate(at.x, at.y + 0.03, at.z);
        ps.mulPose(Axis.ZP.rotationDegrees(90));
        ps.scale(0.18f, 0.18f, 0.18f);
        mc.getItemRenderer().renderStatic(ROUND, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, ps, buffers, mc.level, 0);
        ps.popPose();
    }

    /**
     * One arm whose fist meets a touch point (Jams 2026-12-13): {@code t} holds the point (model pixels) and the unit way
     * into the part. Of the four corners of the fist's end, the one lying furthest into the part is set on the point; the
     * arm's angle depends on where the hand ends up, so this settles in a few passes. {@code back} moves the point back
     * along the gun (a pump's forend carrying the hand).
     */
    private static void armAt(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player, HumanoidArm side,
                              GunModels.GunModel g, Matrix4f m, double[] t, float back, Vector3f shoulder, float roll) {
        arm(ps, buffers, light, player, side, touchHand(g, m, t, back, shoulder, roll), shoulder, roll);
    }

    /** Where the hand's middle goes for its fist's corner to sit on touch point {@code t} (see {@link #armAt}). */
    private static Vector3f touchHand(GunModels.GunModel g, Matrix4f m, double[] t, float back, Vector3f shoulder, float roll) {
        double[] p = {t[0] - back, t[1], t[2]};
        Vector3f touch = g.firstPerson(m, p);
        Vector3f into = g.firstPerson(m, new double[]{p[0] + t[3], p[1] + t[4], p[2] + t[5]}).sub(touch);
        if (into.lengthSquared() < 1e-12f) return touch;
        into.normalize();
        float hw = 2 / 16f * ARM_K;
        Vector3f hand = new Vector3f(touch);
        for (int it = 0; it < 4; it++) {
            Vector3f d = new Vector3f(hand).sub(shoulder);
            if (d.lengthSquared() < 1e-6f) break;
            d.normalize();
            Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, d.x, d.y, d.z);
            if (roll != 0) q.premul(new Quaternionf().rotationAxis(roll, d.x, d.y, d.z));
            Vector3f best = null;
            float bestDot = -1e9f;
            for (int c = 0; c < 4; c++) {
                Vector3f corner = q.transform(new Vector3f((c & 1) == 0 ? -hw : hw, 1 / 16f, (c & 2) == 0 ? -hw : hw));
                float dot = corner.dot(into);
                if (dot > bestDot) {
                    bestDot = dot;
                    best = corner;
                }
            }
            hand = new Vector3f(touch).sub(best);
        }
        return hand;
    }

    private static float boltReach;
    @org.jetbrains.annotations.Nullable
    private static Vector3f boltKnob;

    /** How much slimmer than the body's arm the first-person arms are drawn. */
    static final float ARM_K = 0.7f;

    /** One arm, its hand at {@code hand}, its length along the line from {@code shoulder}, turned {@code roll} about it. */
    private static void arm(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer player, HumanoidArm side,
                            Vector3f hand, Vector3f shoulder, float roll) {
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer r)) return;
        boolean right = side == HumanoidArm.RIGHT;
        // the arm as PlayerRenderer draws it: pivot at the shoulder, the hand 9 pixels down its length
        // drawn slimmer than the body's arm (Jams 2026-12-10: the off arm walled off the bottom of the view)
        float k = ARM_K;
        Vector3f end = new Vector3f((right ? -6 / 16f : 6 / 16f) * k, 11 / 16f, 0);
        Vector3f d = new Vector3f(hand).sub(shoulder);
        if (d.lengthSquared() < 1e-6f) return;
        d.normalize();
        Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, d.x, d.y, d.z);
        if (roll != 0) q.premul(new Quaternionf().rotationAxis(roll, d.x, d.y, d.z));
        Vector3f at = q.transform(new Vector3f(end));
        ps.pushPose();
        ps.translate(hand.x - at.x, hand.y - at.y, hand.z - at.z);
        ps.mulPose(q);
        ps.scale(k, 1, k);
        if (right) r.renderRightHand(ps, buffers, light, player);
        else r.renderLeftHand(ps, buffers, light, player);
        ps.popPose();
    }
}
