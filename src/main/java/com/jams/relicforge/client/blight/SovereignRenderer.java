package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.entity.BlightSovereign;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Draws a Sovereign as its host (part 2, step 2): a dummy of the host's type posed as the Sovereign stands and drawn
 * by the host type's own renderer at the Sovereign's scale, so a modded host works too, with the Blight's look lent to
 * it (deep, but not past the point where you can still tell what it was). Over it: a radial crown of chitin spines
 * with turning hex rings of its light, its heart (a lit hex core on its front, the weak point), and threads of light
 * running from the heart nodes in the walls to the heart while they shield it. It kneels, rears and roars as its
 * brain says.
 */
public class SovereignRenderer extends EntityRenderer<BlightSovereign> {
    private static final class Body {
        final String type;
        final LivingEntity dummy;
        int lastTick = -1, act = -1, actTick;

        Body(String type, LivingEntity dummy) {
            this.type = type;
            this.dummy = dummy;
        }
    }

    private static final Map<BlightSovereign, Body> BODIES = new WeakHashMap<>();
    private static final Set<String> BROKEN = new HashSet<>();

    public SovereignRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightSovereign e) {
        return RelicRenderTypes.WHITE;
    }

    private static Body body(BlightSovereign s) {
        Body b = BODIES.get(s);
        if (b != null && b.type.equals(s.host())) return b;
        if (b != null) ClientBlight.forget(b.dummy.getId());
        if (BROKEN.contains(s.host())) return null;
        try {
            Entity e = EntityType.byString(s.host()).map(t -> t.create(s.level())).orElse(null);
            if (!(e instanceof LivingEntity dummy)) {
                BROKEN.add(s.host());
                return null;
            }
            b = new Body(s.host(), dummy);
            BODIES.put(s, b);
            return b;
        } catch (Throwable t) {
            RelicForge.LOGGER.debug("Blight: can't draw a Sovereign as {}: {}", s.host(), t.toString());
            BROKEN.add(s.host());
            return null;
        }
    }

    @Override
    public void render(BlightSovereign s, float yaw, float pt, PoseStack pose, MultiBufferSource buffers, int light) {
        float size = s.size();
        shadowRadius = s.getBbWidth() * 0.5f;
        ClientBlight.Look look = ClientBlight.get(s.getId());
        int colour = look != null ? look.colour() : 0x46FFC8;
        float time = s.tickCount + pt;
        Body b = body(s);
        int act = s.act();
        if (b != null) {
            if (b.act != act) {
                b.act = act;
                b.actTick = s.tickCount;
            }
            LivingEntity d = b.dummy;
            if (look != null) {
                // Deep, but not past knowing what it was: you recognise it a moment too late.
                ClientBlight.lend(d.getId(), new ClientBlight.Look(Strain.DEEP, Math.min(80, look.strain()), look.seed(), look.hive(), look.colour()));
            }
            if (b.lastTick != s.tickCount) {
                b.lastTick = s.tickCount;
                d.tickCount = s.tickCount;
                double moved = Math.hypot(s.getX() - s.xo, s.getZ() - s.zo);
                d.walkAnimation.update((float) Math.min(1, moved * 4 / Math.max(1, size)), 0.4f);
            }
            d.setPos(s.getX(), s.getY(), s.getZ());
            d.yBodyRot = s.yBodyRot;
            d.yBodyRotO = s.yBodyRotO;
            d.yHeadRot = s.yHeadRot;
            d.yHeadRotO = s.yHeadRotO;
            d.setYRot(s.getYRot());
            d.yRotO = s.yRotO;
            d.setXRot(act == BlightSovereign.ROAR || act == BlightSovereign.LISTEN ? -25 : 0);
            d.xRotO = d.getXRot();
            d.hurtTime = s.hurtTime;
            d.hurtDuration = s.hurtDuration;
            d.deathTime = s.deathTime;
            pose.pushPose();
            float since = s.tickCount - b.actTick + pt;
            float bodyYaw = Mth.rotLerp(pt, s.yBodyRotO, s.yBodyRot);
            pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            switch (act) {
                case BlightSovereign.KNEEL -> {
                    // Down on its knees: it sinks and pitches forward.
                    float k = Mth.clamp(since / 8f, 0, 1) * Mth.clamp((Sovereign.KNEEL - since) / 10f, 0, 1);
                    pose.translate(0, -s.getBbHeight() * 0.3f * k, 0);
                    pose.mulPose(Axis.XP.rotationDegrees(18 * k));
                }
                case BlightSovereign.QUAKE -> {
                    // It rears back, then slams down on each ring.
                    float rear = since < Sovereign.QUAKE_REAR ? since / Sovereign.QUAKE_REAR : Math.max(0, 1 - (since - Sovereign.QUAKE_REAR) / 4f);
                    pose.translate(0, 0, -s.getBbWidth() * 0.15f * rear);
                    pose.mulPose(Axis.XP.rotationDegrees(-22 * rear));
                }
                case BlightSovereign.STOMP -> pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(Math.min(since, Sovereign.STOMP_CHARGE) / Sovereign.STOMP_CHARGE * Mth.PI) * 6));
                default -> {}
            }
            pose.mulPose(Axis.YP.rotationDegrees(bodyYaw));
            pose.scale(size, size, size);
            @SuppressWarnings("unchecked")
            EntityRenderer<LivingEntity> r = (EntityRenderer<LivingEntity>) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(d);
            try {
                r.render(d, s.getYRot(), pt, pose, buffers, light);
            } catch (Throwable t) {
                BROKEN.add(b.type);
            }
            pose.popPose();
        }
        crown(s, pose, buffers, light, colour, time);
        heart(s, pose, buffers, colour, time, pt);
        super.render(s, yaw, pt, pose, buffers, light);
    }

    private static float[] rgb(int c) {
        return new float[]{((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    /** A radial crown over its head: spines of chitin round two counter-turning hex rings, budding smaller rings. */
    private static void crown(BlightSovereign s, PoseStack pose, MultiBufferSource buffers, int light, int colour, float time) {
        float[] c = rgb(colour);
        float h = s.getBbHeight() * (s.act() == BlightSovereign.KNEEL ? 0.75f : 1f) + 0.4f + Mth.sin(time * 0.05f) * 0.1f;
        float r = Math.max(0.8f, s.getBbWidth() * 0.32f);
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + time * 0.004;
            float len = (i % 2 == 0 ? 1.2f : 0.7f) * r;
            Vector3f base = new Vector3f((float) Math.cos(a) * r * 0.8f, h - 0.2f, (float) Math.sin(a) * r * 0.8f);
            Vector3f tip = new Vector3f((float) Math.cos(a) * (r * 0.8f + len * 0.5f), h + len, (float) Math.sin(a) * (r * 0.8f + len * 0.5f));
            BlightDraw.thread(pose, chitin, base, tip, 0.12f * r, 0.09f, 0.08f, 0.11f, light, OverlayTexture.NO_OVERLAY);
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        // Self-similar: a ring, a ring at half its size inside it, and a small ring budding at each corner.
        for (int ring = 0; ring < 2; ring++) {
            float rr = ring == 0 ? r : r * 0.5f;
            float spin = (ring == 0 ? 1 : -1.6f) * time * 0.03f;
            hexRing(pose, lit, 0, h + ring * 0.25f, 0, rr, spin, 0.06f, c);
        }
        for (int i = 0; i < 6; i++) {
            double a = time * 0.03f + i * Math.PI / 3;
            hexRing(pose, lit, (float) Math.cos(a) * r, h, (float) Math.sin(a) * r, r * 0.25f, -time * 0.05f, 0.04f, c);
        }
    }

    private static void hexRing(PoseStack pose, VertexConsumer vc, float x, float y, float z, float r, float spin, float width, float[] c) {
        for (int i = 0; i < 6; i++) {
            double a0 = spin + i * Math.PI / 3, a1 = spin + (i + 1) * Math.PI / 3;
            BlightDraw.thread(pose, vc, new Vector3f(x + (float) Math.cos(a0) * r, y, z + (float) Math.sin(a0) * r),
                    new Vector3f(x + (float) Math.cos(a1) * r, y, z + (float) Math.sin(a1) * r), width, c[0], c[1], c[2], 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
    }

    /** Its heart, and the threads from the standing nodes that shield it. */
    private static void heart(BlightSovereign s, PoseStack pose, MultiBufferSource buffers, int colour, float time, float pt) {
        float[] c = rgb(colour);
        Vec3 origin = s.getPosition(pt);
        Vec3 hv = s.heart(pt).subtract(origin);
        Vector3f h = new Vector3f((float) hv.x, (float) hv.y, (float) hv.z);
        boolean listening = s.act() == BlightSovereign.LISTEN;
        float beat = 0.75f + 0.25f * Mth.sin(time * (listening ? 0.5f : 0.2f));
        float size = Math.max(0.5f, s.getBbWidth() * 0.08f) * beat;
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        pose.pushPose();
        pose.translate(h.x, h.y, h.z);
        pose.mulPose(Axis.YP.rotation(time * 0.03f));
        pose.mulPose(Axis.XP.rotation(0.6f));
        pose.scale(size, size, size);
        BlightDraw.cube(pose, lit, Mth.lerp(0.4f, c[0], 1), Mth.lerp(0.4f, c[1], 1), Mth.lerp(0.4f, c[2], 1), 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        hexRing(pose, lit, h.x, h.y, h.z, size * 1.4f, time * 0.06f, 0.05f, c);
        // The shield: a thread from each standing node to the heart, a bead running along it.
        for (BlockPos n : s.liveNodes()) {
            Vector3f from = new Vector3f((float) (n.getX() + 0.5 - origin.x), (float) (n.getY() + 0.5 - origin.y), (float) (n.getZ() + 0.5 - origin.z));
            BlightDraw.thread(pose, lit, from, h, 0.08f, c[0], c[1], c[2], 0xF000F0, OverlayTexture.NO_OVERLAY);
            float t = (time * 0.04f + n.hashCode() * 0.001f) % 1f;
            Vector3f bead = new Vector3f(from).lerp(h, t);
            pose.pushPose();
            pose.translate(bead.x, bead.y, bead.z);
            pose.scale(0.25f, 0.25f, 0.25f);
            BlightDraw.cube(pose, lit, 1, 1, 1, 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    @Override
    public boolean shouldRender(BlightSovereign s, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(s.getBoundingBoxForCulling().inflate(s.getBbWidth() * 0.5 + 2, 4, s.getBbWidth() * 0.5 + 2)) || !s.liveNodes().isEmpty();
    }
}
