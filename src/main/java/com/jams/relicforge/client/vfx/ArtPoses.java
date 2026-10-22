package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.form.ClientScales;
import com.jams.relicforge.core.martial.ArtMotion;
import com.jams.relicforge.core.martial.ArtMotion.Pose;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.martial.WeaponClass;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.network.ArtPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Martial arts on the client: the body moves through the art's keyframes ({@link ArtMotion}) and the weapon leaves a
 * trail along the path its tip actually takes, so the slash you see is the swing itself. Arms and legs are set through
 * a custom arm pose (it runs inside the model's own animation, so sleeves, held items and armour follow); the lean, the
 * spin and the crouch turn the whole body about the hips. Your own first-person hand sweeps with the art too.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ArtPoses {
    private ArtPoses() {}

    /** Ticks a new motion takes to ease out of whatever the body was doing. */
    private static final float BLEND_IN = 2f;
    /** Ticks a finished (or stopped) motion takes to hand the body back to its ordinary animation. */
    private static final float BLEND_OUT = 4f;
    /** How long a cut's trail lingers, in ticks. */
    private static final float TRAIL_TICKS = 5f;
    /** A held motion nobody stops is dropped after this long, in case its stop was lost. */
    private static final float HELD_LIMIT = 600f;
    private static final float HIP = 0.75f;

    private static final class Playing {
        final MartialArt art;
        final ArtMotion motion;
        final long start;
        final Pose from;
        final float length;
        final WeaponClass weapon;
        final int color, edge;

        Playing(MartialArt art, ArtMotion motion, long start, Pose from, WeaponClass weapon, int color, int edge) {
            this.art = art;
            this.motion = motion;
            this.start = start;
            this.from = from;
            this.weapon = weapon;
            this.length = (float) weapon.length;
            this.color = color;
            this.edge = edge;
        }

        float age(float now) {
            return Math.max(0, now - start);
        }

        Pose pose(float now) {
            float t = age(now);
            if (motion == null) return from;
            Pose p = motion.pose(t);
            if (from != null && t < BLEND_IN) p = from.lerp(p, smooth(t / BLEND_IN));
            return p;
        }

        /** How much the art holds the body: 1 while it plays, easing to 0 as it hands the body back. */
        float weight(float now) {
            float t = age(now);
            if (motion == null) return 1 - Mth.clamp(t / BLEND_OUT, 0, 1);
            float w = from == null ? Mth.clamp(t / BLEND_IN, 0, 1) : 1;
            if (!motion.loops() && t > motion.duration()) w *= 1 - Mth.clamp((t - motion.duration()) / BLEND_OUT, 0, 1);
            return smooth(w);
        }

        boolean done(float now) {
            float t = age(now);
            if (motion == null) return t > BLEND_OUT;
            return motion.loops() ? t > HELD_LIMIT : t > motion.duration() + BLEND_OUT + TRAIL_TICKS;
        }
    }

    private static final Map<Integer, Playing> PLAYING = new HashMap<>();
    /** Entities whose body this frame's render pushed a transform for (popped in Post). */
    private static final Set<Integer> PUSHED = new HashSet<>();
    /** Weapons taken out of a thrower's hand for this frame's render (it's flying; MartialFx draws it), put back in Post. */
    private static final Map<Integer, ItemStack> TAKEN = new HashMap<>();

    /** The arm pose every art uses; it reads the entity's motion when the model animates. */
    private static final HumanoidModel.ArmPose ART_POSE = HumanoidModel.ArmPose.create("RELICFORGE_MARTIAL_ART", false,
            (model, entity, arm) -> apply(model, entity, arm));
    /** The partial tick of the frame being drawn, for the arm pose (which isn't told it). */
    private static float framePartial;

    public static void receive(ArtPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        MartialArt art = MartialArt.byOrdinal(msg.art());
        if (art == null) return;
        ArtMotion.Phase[] phases = ArtMotion.Phase.values();
        ArtMotion.Phase phase = phases[Mth.clamp(msg.phase(), 0, phases.length - 1)];
        long now = mc.level.getGameTime();
        Playing old = PLAYING.get(msg.entityId());
        Pose from = old == null || old.weight(now) < 0.5f ? null : old.pose(now);
        if (phase == ArtMotion.Phase.STOP) {
            if (old != null && from != null) PLAYING.put(msg.entityId(), new Playing(art, null, now, from, old.weapon, old.color, old.edge));
            else PLAYING.remove(msg.entityId());
            return;
        }
        VisualProfile v = VisualProfile.of(msg.seed(), msg.elements(), art.id, msg.rarity());
        WeaponClass weapon = WeaponClass.byOrdinal(msg.weapon());
        ArtMotion motion = ArtMotion.of(art, phase, Math.max(1, msg.hits()), msg.twoHanded());
        PLAYING.put(msg.entityId(), new Playing(art, motion, now, from, weapon == null ? WeaponClass.OTHER : weapon,
                v.primary(), ColorMath.mix(v.highlight(), 0xFFFFFF, 0.35f)));
    }

    /** The weapon class this entity last swung an art with, if it's mid-art (MartialFx: a spear flies point first). */
    static WeaponClass weaponOf(int entityId) {
        Playing p = PLAYING.get(entityId);
        return p == null ? null : p.weapon;
    }

    private static float now(float partial) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime() + partial;
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    // --- the body -------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void preRender(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity e = event.getEntity();
        if (e instanceof Player player && MartialFx.thrown(e.getId())) {
            // The weapon is in the air: take it out of the hand for this frame.
            int slot = player.getInventory().selected;
            ItemStack held = player.getInventory().items.get(slot);
            if (!held.isEmpty()) {
                TAKEN.put(e.getId(), held);
                player.getInventory().items.set(slot, ItemStack.EMPTY);
            }
        }
        Playing p = PLAYING.get(e.getId());
        if (p == null) return;
        float partial = event.getPartialTick();
        framePartial = partial;
        float now = now(partial);
        if (event.getRenderer().getModel() instanceof HumanoidModel<?> model) {
            model.rightArmPose = ART_POSE;
            model.leftArmPose = ART_POSE;
        }
        Pose pose = p.pose(now);
        float w = p.weight(now);
        if (w <= 0 || (Math.abs(pose.lean()) < 0.5f && Math.abs(pose.spin()) < 0.5f && Math.abs(pose.crouch()) < 0.05f)) return;
        float yaw = (float) Math.toRadians(Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot));
        float scale = ClientScales.scale(e, partial);
        float hip = HIP * scale;
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(0, -pose.crouch() / 16f * scale * w, 0);
        ps.translate(0, hip, 0);
        // Forward about the body's left (cos yaw, 0, sin yaw): the top tips towards where it faces.
        if (Math.abs(pose.lean()) >= 0.5f)
            ps.mulPose(new Quaternionf().rotateAxis((float) Math.toRadians(pose.lean() * w), (float) Math.cos(yaw), 0, (float) Math.sin(yaw)));
        ps.translate(0, -hip, 0);
        if (Math.abs(pose.spin()) >= 0.5f) ps.mulPose(Axis.YP.rotationDegrees(-pose.spin() * w));
        PUSHED.add(e.getId());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void postRender(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity e = event.getEntity();
        if (PUSHED.remove(e.getId())) event.getPoseStack().popPose();
        ItemStack taken = TAKEN.remove(e.getId());
        if (taken != null && e instanceof Player player) {
            int slot = player.getInventory().selected;
            if (player.getInventory().items.get(slot).isEmpty()) player.getInventory().items.set(slot, taken);
        }
    }

    /** Sets one arm (and, with the right arm, the torso and legs) from the motion, inside the model's own animation. */
    private static void apply(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        Playing p = PLAYING.get(entity.getId());
        if (p == null) return;
        float now = now(framePartial);
        Pose pose = p.pose(now);
        float w = p.weight(now);
        if (w <= 0) return;
        float twist = (float) Math.toRadians(pose.twist()) * w;
        if (arm == HumanoidArm.RIGHT) {
            model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, rad(pose.rx()));
            model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, rad(pose.ry())) + twist;
            model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, rad(pose.rz()));
            model.body.yRot = twist;
            model.rightArm.z = Mth.sin(twist) * 5;
            model.rightArm.x = -Mth.cos(twist) * 5;
            if (Math.abs(pose.kick()) > 0.5f) model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, rad(-pose.kick()));
        } else {
            model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, rad(pose.lx()));
            model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, rad(pose.ly())) + twist;
            model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, rad(pose.lz()));
            model.leftArm.z = -Mth.sin(twist) * 5;
            model.leftArm.x = Mth.cos(twist) * 5;
        }
    }

    private static float rad(float deg) {
        return deg * Mth.DEG_TO_RAD;
    }

    // --- first person ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (MartialFx.thrown(mc.player.getId())) {
            event.setCanceled(true);
            return;
        }
        Playing p = PLAYING.get(mc.player.getId());
        if (p == null) return;
        float now = now(event.getPartialTick());
        float w = p.weight(now);
        if (w <= 0) return;
        // The held item turns exactly as the blade turns in the swing (measured against the rest pose, so a resting
        // arm leaves the vanilla hand alone), pivoting on the hand, and the hand drifts part way with the grip.
        float pitch = mc.player.getViewXRot(event.getPartialTick());
        Pose now0 = p.pose(now);
        double[] at = ArtMotion.weapon(now0, Math.max(0.35, p.length), false);
        double[] rest = ArtMotion.weapon(Pose.REST, Math.max(0.35, p.length), false);
        Vector3f gripNow = camera(now0, at[0], at[1], at[2], pitch), tipNow = camera(now0, at[3], at[4], at[5], pitch);
        Vector3f gripRest = camera(Pose.REST, rest[0], rest[1], rest[2], pitch), tipRest = camera(Pose.REST, rest[3], rest[4], rest[5], pitch);
        Vector3f from = new Vector3f(tipRest).sub(gripRest).normalize(), to = new Vector3f(tipNow).sub(gripNow).normalize();
        Quaternionf turn = new Quaternionf().rotationTo(from, to);
        Quaternionf q = new Quaternionf().slerp(turn, w);
        Vector3f drift = new Vector3f(gripNow).sub(gripRest).mul(0.45f * w);
        drift.set(Mth.clamp(drift.x, -0.45f, 0.45f), Mth.clamp(drift.y, -0.35f, 0.35f), Mth.clamp(drift.z, -0.4f, 0.25f));
        PoseStack ps = event.getPoseStack();
        ps.translate(drift.x, drift.y, drift.z);
        ps.translate(HAND.x, HAND.y, HAND.z);
        ps.mulPose(q);
        ps.translate(-HAND.x, -HAND.y, -HAND.z);
    }

    /** Where the first-person right hand sits, in camera space (ItemInHandRenderer's arm transform). */
    private static final Vector3f HAND = new Vector3f(0.56f, -0.52f, -0.72f);

    /**
     * A point of the body's frame (x left, y up from the feet, z forward) in first-person camera space (x right, y up,
     * looking down -z), through the art's lean and spin and the camera's pitch, relative to the eye.
     */
    private static Vector3f camera(Pose pose, double x, double y, double z, float pitchDeg) {
        Vec3 world = place(x, y, z, pose, 0, 1, Vec3.ZERO);
        Vector3f v = new Vector3f((float) -world.x, (float) (world.y - 1.62), (float) -world.z);
        return v.rotateX((float) Math.toRadians(pitchDeg));
    }

    // --- the trail ------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void renderTrails(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || PLAYING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        float now = now(partial);
        WorldFx.Draw d = new WorldFx.Draw(event.getPoseStack(), com.jams.relicforge.client.ShaderPacks.levelBuffers(), event.getCamera(), now);
        boolean drew = false;
        for (Map.Entry<Integer, Playing> en : PLAYING.entrySet()) {
            Playing p = en.getValue();
            if (p.motion == null) continue;
            Entity e = mc.level.getEntity(en.getKey());
            if (!(e instanceof LivingEntity living)) continue;
            drew |= trail(d, p, living, partial, now);
        }
        if (drew) d.finish();
    }

    /** The surface the blade sweeps over the last few ticks: from part way up the blade to its point, fading with age. */
    private static boolean trail(WorldFx.Draw d, Playing p, LivingEntity e, float partial, float now) {
        float t = p.age(now);
        float from = Math.max(0, t - TRAIL_TICKS);
        Vec3 base = e.getPosition(partial);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float scale = ClientScales.scale(e, partial);
        List<List<Vec3[]>> strokes = new ArrayList<>();
        List<Vec3[]> stroke = null;
        float step = 0.2f;
        for (float s = from; s <= t + 1e-3f; s += step) {
            if (!p.motion.cutting(s)) {
                stroke = null;
                continue;
            }
            if (stroke == null) strokes.add(stroke = new ArrayList<>());
            Pose pose = p.motion.pose(s);
            double[] w = ArtMotion.weapon(pose, Math.max(0.35, p.length), false);
            Vec3 grip = place(w[0], w[1], w[2], pose, yaw, scale, base);
            Vec3 tip = place(w[3], w[4], w[5], pose, yaw, scale, base);
            Vec3 inner = grip.add(tip.subtract(grip).scale(p.length < 0.4 ? 0.0 : 0.3));
            stroke.add(new Vec3[]{inner, tip, new Vec3(t - s, 0, 0)});
        }
        boolean drew = false;
        VertexConsumer sheet = d.buffer(RelicRenderTypes.WHITE);
        for (List<Vec3[]> st : strokes) {
            if (st.size() < 2) continue;
            drew = true;
            for (int i = 0; i < st.size() - 1; i++) {
                Vec3[] a = st.get(i), b = st.get(i + 1);
                float fa = fade(a[2].x), fb = fade(b[2].x);
                d.vertex(sheet, a[0].x, a[0].y, a[0].z, p.color, 0, 0, 0);
                d.vertex(sheet, a[1].x, a[1].y, a[1].z, p.color, fa * 0.7f, 0, 1);
                d.vertex(sheet, b[1].x, b[1].y, b[1].z, p.color, fb * 0.7f, 1, 1);
                d.vertex(sheet, b[0].x, b[0].y, b[0].z, p.color, 0, 1, 0);
            }
            // A bright edge along the point's path.
            List<Vec3> edge = new ArrayList<>(st.size());
            for (Vec3[] q : st) edge.add(q[1]);
            float head = fade(st.get(st.size() - 1)[2].x), tail = fade(st.get(0)[2].x);
            d.ribbon(d.buffer(RelicRenderTypes.BEAM), edge, 0.05f, 0.16f, p.edge, tail, head, 0, 0.5f);
        }
        return drew;
    }

    private static float fade(double age) {
        float k = 1 - (float) Mth.clamp(age / TRAIL_TICKS, 0, 1);
        return k * k;
    }

    /** A point of the body's own frame (ArtMotion.weapon) into the world, through the lean, the spin and the facing. */
    static Vec3 place(double x, double y, double z, Pose pose, float yaw, float scale, Vec3 base) {
        double lean = Math.toRadians(pose.lean());
        if (lean != 0) {
            double dy = y - HIP, c = Math.cos(lean), s = Math.sin(lean);
            double nz = z * c + dy * s, ny = HIP + dy * c - z * s;
            y = ny;
            z = nz;
        }
        double[] w = ArtMotion.toWorld(x * scale, y * scale, z * scale, yaw + pose.spin());
        return base.add(w[0], w[1], w[2]);
    }

    // --- upkeep ---------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PLAYING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            PLAYING.clear();
            return;
        }
        float now = mc.level.getGameTime();
        Iterator<Map.Entry<Integer, Playing>> it = PLAYING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Playing> en = it.next();
            Entity e = mc.level.getEntity(en.getKey());
            if (e == null || !e.isAlive() || en.getValue().done(now)) it.remove();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            PLAYING.clear();
            PUSHED.clear();
            TAKEN.clear();
        }
    }
}
