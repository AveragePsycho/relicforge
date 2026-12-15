package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.CorpseRest;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.gore.GorePlans;
import com.jams.relicforge.gore.Limbs;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Deaths that keep the body (gore impact pass step 5; Jams V7 A). A creature that dies no longer tips over red and
 * puffs away: it collapses limp the way the killing blow pushed it (or onto its side, on four or more legs), lands
 * with a little bounce, a pool of its blood spreads under it, and after about 4 seconds it sinks into the ground.
 * Client only: the server removes the creature after its usual second (loot, XP and the death all happen as ever);
 * the client keeps drawing what it had for the rest, at most {@link #CAP} at once, oldest first to go.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GoreCorpses {
    private GoreCorpses() {}

    static final int KEEP = 80, FALL = 10, SINK = 20, CAP = 24;
    private static final RandomSource RANDOM = RandomSource.create();

    private static final class Corpse {
        final long diedAt;
        final float dx, dz;
        /** Model-space push (which way its limbs fly as it goes). */
        final float mx, mz;
        /** How far over it goes (radians from upright), whether it sits slumped against a wall, its turn to put its back there. */
        final float rest;
        final boolean sit;
        final float turn;
        /** Draped (bipeds): legs, body and head angles from upright; null to lie stiff. */
        float[] drape;
        int pooled;
        /** A body kept after the server let it go still falls if there's nothing under it. */
        double vy;

        Corpse(long diedAt, float dx, float dz, float mx, float mz, float rest, boolean sit, float turn) {
            this.diedAt = diedAt;
            this.dx = dx;
            this.dz = dz;
            this.mx = mx;
            this.mz = mz;
            this.rest = rest;
            this.sit = sit;
            this.turn = turn;
        }
    }

    private static final Map<LivingEntity, Corpse> DYING = new WeakHashMap<>();
    private static final List<LivingEntity> KEPT = new ArrayList<>();
    /** Death and hurt times taken off the creature being drawn (vanilla's tip-over and red), put back after. */
    private static LivingEntity held;
    private static int heldDeath, heldHurt;

    /** Whether this creature's body is kept when it dies. */
    /** A body dying (or kept) that this system poses: its parts are snapshotted and put back like a wounded one's. */
    public static boolean dying(LivingEntity e) {
        return e.isDeadOrDying() && keeps(e);
    }

    public static boolean keeps(LivingEntity e) {
        if (!(e instanceof Mob) || ClientGore.setting() == GoreSetting.OFF) return false;
        Limbs l = Limbs.get(e);
        // (Bosses have no plan: their deaths are their own.)
        return l != null && GorePlans.resolve(e) != null;
    }

    private static Corpse start(LivingEntity e) {
        Limbs l = Limbs.get(e);
        // Falls the way the last blow pushed it; on four or more legs, over onto its side.
        float[] push = {0, 0, 1};
        if (l != null) {
            int last = -1;
            for (int i = 0; i < LimbState.MAX; i++) if (l.lastHitTick[i] != 0 && (last < 0 || l.lastHitTick[i] > l.lastHitTick[last])) last = i;
            if (last >= 0) push = GoreFlinch.push(l.lastHitFace[last]);
        }
        float mx = push[0], mz = push[2];
        if (l != null && l.plan() != null && l.plan().kind() != BodyPlan.Kind.BIPED) {
            mx = mx >= 0 ? 1 : -1;
            mz = 0;
        }
        if (Math.abs(mx) + Math.abs(mz) < 1e-3) mz = 1;
        // Model space to the world (the renderer turns the model by 180 - body yaw after flipping x and y).
        float th = (180 - e.yBodyRot) * Mth.DEG_TO_RAD;
        float c = Mth.cos(th), s = Mth.sin(th);
        float wx = -mx * c + mz * s, wz = mx * s + mz * c;
        float len = Mth.sqrt(wx * wx + wz * wz);
        wx /= len;
        wz /= len;
        // What stands in its way (Jams playtest 2026-12-10): a wall stops it partway, and a biped slumps down it.
        // Pushed into a tree or an edge it can't lie against (2026-12-15), it goes down another way: the ways nearest
        // the push first, each read as three lanes the body's width apart. Read once, at death (a few hundred blocks).
        double step = 0.25, h = com.jams.relicforge.gore.GoreEvents.standingHeight(e);
        int n = (int) Math.ceil(h / step) + 2;
        boolean biped = l != null && l.plan() != null && l.plan().kind() == BodyPlan.Kind.BIPED;
        float[] turns = biped ? BIPED_WAYS : BEAST_WAYS;
        double half = e.getBbWidth() * 0.4;
        float bx0 = wx, bz0 = wz;
        double[][] read = new double[turns.length][];
        CorpseRest.Pick pick = CorpseRest.choose(i -> {
            float a = turns[i] * Mth.DEG_TO_RAD, ca = Mth.cos(a), sa = Mth.sin(a);
            double ux = bx0 * ca - bz0 * sa, uz = bx0 * sa + bz0 * ca;
            double[] ground = new double[n];
            for (int k = 0; k < n; k++) {
                double d = step * (k + 1), g = -3;
                for (int lane = -1; lane <= 1; lane++) {
                    g = Math.max(g, groundAt(e, e.getX() + ux * d - uz * half * lane, e.getZ() + uz * d + ux * half * lane, h));
                }
                ground[k] = g;
            }
            read[i] = ground;
            return ground;
        }, turns.length, step, h, e.getBbWidth() * 0.35, biped);
        CorpseRest.Rest rest = pick.rest();
        if (pick.way() != 0) {
            float a = turns[pick.way()] * Mth.DEG_TO_RAD, ca = Mth.cos(a), sa = Mth.sin(a);
            float ux = wx * ca - wz * sa, uz = wx * sa + wz * ca;
            wx = ux;
            wz = uz;
            // Its limbs fly the way it now goes (world back to model space: the same turn, its own inverse).
            push = new float[]{-wx * c + wz * s, 0, wx * s + wz * c};
        }
        float turn = 0;
        if (rest.sit()) {
            // Back to the wall: turn it so its back faces the way it fell.
            float bx = s, bz = c;
            turn = (float) (Math.atan2(wx, wz) - Math.atan2(bx, bz));
        }
        Corpse corpse = new Corpse(e.level().getGameTime(), wx, wz, push[0], push[2], (float) rest.angle(), rest.sit(), turn);
        // A humanoid lying down drapes over what's under it (2026-12-15): legs, body and head each meet the ground.
        if (biped && !rest.sit() && read[pick.way()] != null && e instanceof Mob
                && net.minecraft.client.Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e) instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> lr
                && lr.getModel() instanceof HumanoidModel<?>) {
            double[] d = CorpseRest.drape(read[pick.way()], step, h, e.getBbWidth() * 0.35);
            corpse.drape = new float[]{(float) d[0], (float) d[1], (float) d[2]};
        }
        return corpse;
    }

    /** Ways a body may go down instead of the way it was pushed, nearest first (degrees off the push). */
    private static final float[] BIPED_WAYS = {0, 35, -35, 70, -70, 110, -110, 180};
    /** A beast goes over onto a side: the push's side first, then a little off it, then the other side. */
    private static final float[] BEAST_WAYS = {0, 25, -25, 180, 155, -155};

    /** How high the world stands at x, z, in blocks above the creature's feet (very low for a drop). */
    private static double groundAt(LivingEntity e, double x, double z, double h) {
        net.minecraft.world.level.Level level = e.level();
        double feet = e.getY();
        int top = Mth.floor(feet + h), bottom = Mth.floor(feet - 2);
        for (int y = top; y >= bottom; y--) {
            net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(x, y, z);
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(bp);
            if (st.isAir()) continue;
            net.minecraft.world.phys.shapes.VoxelShape shape = st.getCollisionShape(level, bp);
            if (shape.isEmpty()) continue;
            return y + shape.max(net.minecraft.core.Direction.Axis.Y) - feet;
        }
        return -3;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity e = event.getEntity();
        if (!e.isDeadOrDying() || !keeps(e)) return;
        Corpse c = DYING.computeIfAbsent(e, GoreCorpses::start);
        float t = (float) (e.level().getGameTime() - c.diedAt) + event.getPartialTick();
        held = e;
        heldDeath = e.deathTime;
        heldHurt = e.hurtTime;
        e.deathTime = 0;
        e.hurtTime = 0;
        collapse(event.getPoseStack(), c, t, e.getBbWidth(), e.getBbHeight());
        // Cut across the waist (Jams 2026-12-11): what's left slides down its own length onto its stump, so the upper
        // half lands where the legs stood instead of hanging in the air where they were.
        com.jams.relicforge.gore.Limbs l = com.jams.relicforge.gore.Limbs.get(e);
        if (l != null && l.cut != null && l.cut.axis() == 1 && l.cut.keepPositive() && l.plan() != null && !c.sit) {
            float drop = (float) (l.cut.at() / Math.max(1, l.plan().height())) * (float) com.jams.relicforge.gore.GoreEvents.standingHeight(e);
            float u = Mth.clamp(t / 4, 0, 1);
            event.getPoseStack().translate(0, -drop * u, 0);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        if (held != event.getEntity()) return;
        held.deathTime = heldDeath;
        held.hurtTime = heldHurt;
        held = null;
    }

    /**
     * Over about its feet the way it fell, as far as the world lets it (a wall stops it leaning), a bounce as it
     * lands, then down into the ground. A biped against a wall turns its back to it and slides down it to sit.
     */
    private static void collapse(PoseStack pose, Corpse c, float t, float width, float height) {
        float sink = t > KEEP - SINK ? (t - (KEEP - SINK)) / SINK * (width * 0.6f + 0.3f) : 0;
        if (c.sit) {
            float u = Mth.clamp(t / FALL, 0, 1);
            u = u * u;
            // Hips to the ground (a biped's legs are about 3/8 of it), leaning back against the wall a little.
            pose.translate(0, -height * 0.36f * u - sink, 0);
            pose.mulPose(new Quaternionf().rotateY(c.turn * Math.min(1, t / 4)));
            pose.mulPose(new Quaternionf().rotateAxis(0.18f * u, c.dz, 0, -c.dx));
            return;
        }
        float rest = c.rest;
        float fall = FALL * Mth.sqrt(Math.max(0.15f, rest / Mth.HALF_PI));
        float angle;
        if (t < fall) {
            float u = t / fall;
            angle = rest * u * u;
        } else {
            angle = rest - 0.12f * (rest / Mth.HALF_PI) * Math.max(0, Mth.sin((t - fall) / 7 * Mth.PI)) * Mth.clamp(1 - (t - fall) / 7, 0, 1);
        }
        if (c.drape != null && rest > 1e-3) {
            // Draped: the figure turns about its hips to the body's angle, the hips where the legs put them.
            float f = angle / rest, legs = c.drape[0] * f, body = c.drape[1] * f, hips = (float) CorpseRest.HIPS * height;
            pose.translate(c.dx * hips * Mth.sin(legs), hips * Mth.cos(legs) + width * 0.35f * Mth.sin(body) - sink, c.dz * hips * Mth.sin(legs));
            pose.mulPose(new Quaternionf().rotateAxis(body, c.dz, 0, -c.dx));
            pose.translate(0, -hips, 0);
            return;
        }
        pose.translate(0, width * 0.35f * Mth.sin(angle) - sink, 0);
        pose.mulPose(new Quaternionf().rotateAxis(angle, c.dz, 0, -c.dx));
    }

    /** How far legs and head bend off the body's line (radians, toward the fall), 0 when stiff; {@code k} the fall's progress. */
    private static float bend(Corpse c, int piece, float k) {
        if (c == null || c.drape == null) return 0;
        return (c.drape[piece] - c.drape[1]) * k;
    }

    /**
     * A dead humanoid goes limp. As it goes over its arms fly the other way and swing back (they lag the body), then
     * flop out loose; a seated one's legs stick out in front, its head drops on its chest.
     */
    static void limp(HumanoidModel<?> m, LivingEntity e) {
        if (!e.isDeadOrDying() || !keeps(e)) return;
        Corpse c = DYING.get(e);
        float t = c == null ? 0 : (float) (e.level().getGameTime() - c.diedAt) + Minecraft.getInstance().getFrameTime();
        float k = Mth.clamp(t / FALL, 0, 1);
        int seed = e.getId();
        // The lag: pushed back, it goes over backwards and its arms fly up in front; swinging, settling by the landing.
        float fling = c == null ? 0 : Mth.sin(Mth.clamp(t / (FALL + 4), 0, 1) * Mth.PI) * 1.4f;
        float back = c == null ? 0 : Math.signum(c.mz);
        float side = c == null ? 0 : c.mx;
        if (c != null && c.sit) {
            m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, -Mth.HALF_PI + 0.1f);
            m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, -Mth.HALF_PI - 0.05f);
            m.rightLeg.yRot = Mth.lerp(k, m.rightLeg.yRot, 0.25f);
            m.leftLeg.yRot = Mth.lerp(k, m.leftLeg.yRot, -0.2f);
            m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -0.35f);
            m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -0.25f);
            m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, 0.12f);
            m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, -0.12f);
            m.head.xRot = Mth.lerp(k, m.head.xRot, 0.7f);
            m.head.yRot = Mth.lerp(k, m.head.yRot, ((seed >> 2) & 1) == 0 ? 0.35f : -0.35f);
            m.hat.copyFrom(m.head);
            m.attackTime = 0;
            return;
        }
        m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -0.3f - 0.3f * ((seed & 1))) - back * fling;
        m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, 0.5f) + 0.5f * side * fling;
        m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -0.2f - 0.4f * ((seed >> 1) & 1)) - back * fling * 0.8f;
        m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, -0.5f) + 0.5f * side * fling;
        // The legs kick up as it lands, then lie.
        float kick = Mth.clamp(1 - Math.abs(t - FALL) / 4, 0, 1) * 0.35f;
        m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, 0.05f) - back * kick;
        m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, -0.05f) - back * kick * 0.6f;
        m.rightLeg.zRot = Mth.lerp(k, m.rightLeg.zRot, 0.1f);
        m.leftLeg.zRot = Mth.lerp(k, m.leftLeg.zRot, -0.1f);
        m.head.yRot = Mth.lerp(k, m.head.yRot, ((seed >> 2) & 1) == 0 ? 0.6f : -0.6f);
        m.head.xRot = Mth.lerp(k, m.head.xRot, 0.2f) + back * fling * 0.4f;
        if (c != null && c.drape != null) {
            // Draped: legs and head turn off the body's line toward the ground under them (toward the fall: a rigid
            // turn toward model-space (mx, mz) is xRot -mz, zRot +mx, for a leg's pivot at the hip as a head's at the neck).
            float fl = Mth.sqrt(c.mx * c.mx + c.mz * c.mz), fx = fl < 1e-3 ? 0 : c.mx / fl, fz = fl < 1e-3 ? 1 : c.mz / fl;
            float legs = bend(c, 0, k), head = bend(c, 2, k);
            m.rightLeg.xRot -= legs * fz;
            m.leftLeg.xRot -= legs * fz;
            m.rightLeg.zRot += legs * fx;
            m.leftLeg.zRot += legs * fx;
            m.head.xRot -= head * fz;
            m.head.zRot += head * fx;
        }
        m.hat.copyFrom(m.head);
        m.attackTime = 0;
    }

    /** Any other dead body: its legs stiffen out and its head drops, a little differently each. */
    static void limpAny(net.minecraft.client.model.EntityModel<?> model, LivingEntity e, Limbs l) {
        if (!e.isDeadOrDying() || !keeps(e) || l.plan() == null) return;
        Corpse c = DYING.get(e);
        float t = c == null ? 0 : (float) (e.level().getGameTime() - c.diedAt);
        float k = Mth.clamp(t / FALL, 0, 1);
        com.jams.relicforge.client.blight.ModelAnatomy ma = com.jams.relicforge.client.blight.ModelAnatomy.of(model);
        int[] match = GoreBodies.match(ma, l.plan());
        if (match == null) return;
        int n = 0;
        for (int i : l.plan().of(BodyPlan.Role.LEG)) {
            if (match[i] < 0) continue;
            net.minecraft.client.model.geom.ModelPart p = ma.parts.get(match[i]);
            float to = p.getInitialPose().xRot + ((n++ & 1) == 0 ? 0.35f : -0.25f) + ((e.getId() >> n) & 1) * 0.2f;
            p.xRot = Mth.lerp(k, p.xRot, to);
        }
        for (int i : l.plan().of(BodyPlan.Role.HEAD)) {
            if (match[i] < 0) continue;
            net.minecraft.client.model.geom.ModelPart p = GoreBodies.headPivot(ma, match[i]);
            p.xRot = Mth.lerp(k, p.xRot, p.getInitialPose().xRot + 0.4f);
        }
    }

    /** The server took it away: keep drawing the body until its time is up. */
    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity e) || !e.isDeadOrDying()) return;
        Corpse c = DYING.get(e);
        if (c == null || e.level().getGameTime() - c.diedAt >= KEEP) return;
        e.walkAnimation.setSpeed(0);
        KEPT.add(e);
        while (KEPT.size() > CAP) KEPT.remove(0);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || KEPT.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            KEPT.clear();
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        EntityRenderDispatcher d = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        long now = level.getGameTime();
        for (int i = KEPT.size() - 1; i >= 0; i--) {
            LivingEntity e = KEPT.get(i);
            Corpse c = DYING.get(e);
            if (c == null || now - c.diedAt >= KEEP || e.level() != level || ClientGore.setting() == GoreSetting.OFF) {
                KEPT.remove(i);
                continue;
            }
            if (cam.distanceToSqr(e.position()) > 96 * 96) continue;
            int light = d.getPackedLightCoords(e, partial);
            d.render(e, e.getX() - cam.x, e.getY() - cam.y, e.getZ() - cam.z, e.getYRot(), partial, pose, buf, light);
        }
        buf.endBatch();
    }

    /** The pool under it: a splash where it falls, spreading as it lies there. */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DYING.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            DYING.clear();
            KEPT.clear();
            return;
        }
        long now = level.getGameTime();
        // A body kept after the server let it go still falls if there's nothing under it (knocked off a ledge).
        for (LivingEntity e : KEPT) {
            Corpse c = DYING.get(e);
            if (c == null) continue;
            net.minecraft.world.phys.AABB below = e.getBoundingBox().move(0, -0.05, 0);
            if (level.noCollision(below)) {
                c.vy = Math.min(1.5, c.vy + 0.08);
                double drop = c.vy;
                for (; drop > 0.01; drop *= 0.5) if (level.noCollision(e.getBoundingBox().move(0, -drop, 0))) break;
                e.setOldPosAndRot();
                e.setPos(e.getX(), e.getY() - drop, e.getZ());
            } else {
                e.setOldPosAndRot();
                c.vy = 0;
            }
        }
        for (var it = DYING.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            LivingEntity e = en.getKey();
            Corpse c = en.getValue();
            long t = now - c.diedAt;
            if (t > KEEP + 20) {
                it.remove();
                continue;
            }
            Limbs l = Limbs.get(e);
            if (l == null || !l.fluid().drips() || ClientGore.setting() == GoreSetting.OFF || ClientGore.distance(e) > GoreStains.RANGE) continue;
            // Three spreads: as it lands, and twice more, wider.
            int due = t >= FALL + 30 ? 3 : t >= FALL + 12 ? 2 : t >= FALL ? 1 : 0;
            while (c.pooled < due) {
                c.pooled++;
                double reach = 0.4 + 0.45 * c.pooled;
                double cx = e.getX() + c.dx * e.getBbHeight() * 0.45, cz = e.getZ() + c.dz * e.getBbHeight() * 0.45;
                int n = ClientGore.setting() == GoreSetting.FULL ? 4 : 2;
                for (int i = 0; i < n; i++) {
                    double a = RANDOM.nextDouble() * Mth.TWO_PI, r = RANDOM.nextDouble() * reach;
                    Vec3 from = new Vec3(cx + Math.cos(a) * r, e.getY() + 0.4, cz + Math.sin(a) * r);
                    GoreStains.throwAt(level, e, from, new Vec3(0, -1, 0), 1.5, 0.5 + 0.2 * c.pooled, l.fluid().rgb(), RANDOM.nextLong());
                }
            }
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        DYING.clear();
        KEPT.clear();
        held = null;
    }
}
