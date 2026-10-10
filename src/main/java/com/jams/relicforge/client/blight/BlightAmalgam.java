package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.Amalgam;
import com.jams.relicforge.core.blight.Strain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Draws Amalgams (layer 4 of project files blight/blight-design.md): the bodies a creature's Hive has eaten, grown
 * into its back and flanks. Each is a posed dummy of the victim's own type drawn by its own renderer (so modded victims
 * work too), half sunk in, leaning out and writhing, darkened, with the Blight's own look on it ({@link BlightLayer}
 * draws it, from a look lent here) and a collar of chitin and lit threads where it enters its host. A Hive Lord also
 * wears a crown: hex rings of its light turning over its head, ringed with chitin spines.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BlightAmalgam {
    private BlightAmalgam() {}

    private static final class Worn {
        final String type;
        final LivingEntity dummy;
        int lastTick = -1;

        Worn(String type, LivingEntity dummy) {
            this.type = type;
            this.dummy = dummy;
        }
    }

    /** Dummies by host id, by place. */
    private static final Int2ObjectOpenHashMap<Worn[]> BODIES = new Int2ObjectOpenHashMap<>();
    private static final IntOpenHashSet DUMMIES = new IntOpenHashSet();
    /** Kinds that can't be made or drawn on the client: never tried again. */
    private static final Set<String> BROKEN = new HashSet<>();
    private static boolean drawing;

    static void forget(int hostId) {
        Worn[] w = BODIES.remove(hostId);
        if (w == null) return;
        for (Worn x : w) {
            if (x == null) continue;
            DUMMIES.remove(x.dummy.getId());
            ClientBlight.forget(x.dummy.getId());
        }
    }

    static void clear() {
        for (int id : BODIES.keySet().toIntArray()) forget(id);
        BODIES.clear();
        DUMMIES.clear();
    }

    private static Worn worn(LivingEntity host, ClientBlight.Look look, int index, int places, String type) {
        Worn[] w = BODIES.get(host.getId());
        if (w == null || w.length != places) {
            forget(host.getId());
            w = new Worn[places];
            BODIES.put(host.getId(), w);
        }
        if (w[index] != null && w[index].type.equals(type)) return w[index];
        if (w[index] != null) {
            DUMMIES.remove(w[index].dummy.getId());
            ClientBlight.forget(w[index].dummy.getId());
            w[index] = null;
        }
        if (BROKEN.contains(type)) return null;
        try {
            Entity e = EntityType.byString(type).map(t -> t.create(host.level())).orElse(null);
            if (!(e instanceof LivingEntity dummy)) {
                BROKEN.add(type);
                return null;
            }
            w[index] = new Worn(type, dummy);
            DUMMIES.add(dummy.getId());
            // Its own Blight look: lightly blighted (its host's colour and beat), so it reads as part of the same thing.
            ClientBlight.lend(dummy.getId(), new ClientBlight.Look(Strain.BLIGHTED, Math.min(25, look.strain() / 2),
                    look.seed() * 31 + index, look.hive(), look.colour()));
            ClientBlight.skin(dummy.getId(), Strain.SALVAGED); // a part it uses, never in its raw skin (rf217)
            return w[index];
        } catch (Throwable t) {
            RelicForge.LOGGER.debug("Blight: can't draw a worn {}: {}", type, t.toString());
            BROKEN.add(type);
            return null;
        }
    }

    /** Last, after {@link BlightMangler} has put its host's model back (a worn body may share that model). */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity host = event.getEntity();
        if (drawing || DUMMIES.contains(host.getId()) || host.isInvisible()) return;
        ClientBlight.Form f = ClientBlight.form(host.getId());
        if (f == null) return;
        ClientBlight.Look look = ClientBlight.get(host.getId());
        if (look == null || look.stage() < Strain.BLIGHTED) return;
        float pt = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        float time = host.tickCount + pt;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(pt, host.yBodyRotO, host.yBodyRot)));
        drawing = true;
        try {
            List<String> worn = f.worn();
            int places = Math.max(f.grown(), worn.size());
            for (int i = 0; i < worn.size(); i++) {
                Worn w = worn(host, look, i, places, worn.get(i));
                if (w != null) body(host, look, w, Amalgam.anchor(look.seed(), i, places), pose, buffers, light, time, pt);
            }
            if (f.lord() || f.warden()) crown(host, look, pose, buffers, light, time, f.lord());
        } finally {
            drawing = false;
            pose.popPose();
        }
    }

    /** One worn body, half sunk into its host where its anchor says, leaning out and writhing. */
    private static void body(LivingEntity host, ClientBlight.Look look, Worn w, Amalgam.Anchor a, PoseStack pose, MultiBufferSource buffers,
                             int light, float time, float pt) {
        LivingEntity d = w.dummy;
        float hostH = host.getBbHeight(), hostW = host.getBbWidth();
        float dH = d.getBbHeight(), dW = d.getBbWidth();
        float sc = (float) Amalgam.scale(hostH, dH);
        // Its own life: it moves as its host moves, looks about, and flinches when its host is hit.
        if (w.lastTick != host.tickCount) {
            w.lastTick = host.tickCount;
            d.tickCount = host.tickCount;
            d.walkAnimation.update(Math.min(1, host.walkAnimation.speed() * 1.4f + 0.15f), 0.4f);
        }
        d.hurtTime = host.hurtTime;
        d.yBodyRot = d.yBodyRotO = 0;
        float look1 = (float) Math.sin(time * 0.06 + a.phase()) * 30;
        d.yHeadRot = d.yHeadRotO = look1;
        d.setYRot(0);
        d.setXRot((float) Math.sin(time * 0.045 + a.phase() * 2) * 20);
        d.xRotO = d.getXRot();
        d.setPos(host.getX(), host.getY(), host.getZ());

        double az = Math.toRadians(a.azimuth());
        float out = hostW * 0.42f;
        pose.pushPose();
        pose.translate(Math.sin(az) * out, hostH * a.height(), -Math.cos(az) * out);
        pose.mulPose(Axis.YP.rotation((float) (Math.PI - az)));
        float tilt = (float) (a.tilt() + Math.sin(time * 0.07 + a.phase()) * 7);
        float roll = (float) (a.roll() + Math.sin(time * 0.05 + a.phase() * 1.3) * 6);
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        // The collar where it comes out of its host: a hex of chitin, lit threads running down into the host.
        collar(pose, buffers, light, Math.max(0.12f, dW * sc * 0.6f), look.colour(), (float) (time + a.phase() * 10));
        pose.translate(0, -dH * sc * a.sink(), 0);
        pose.scale(sc, sc, sc);
        @SuppressWarnings("unchecked")
        EntityRenderer<LivingEntity> r = (EntityRenderer<LivingEntity>) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(d);
        try {
            r.render(d, 0, pt, pose, darkened(buffers), light);
        } catch (Throwable t) {
            BROKEN.add(w.type);
        }
        pose.popPose();
    }

    private static void collar(PoseStack pose, MultiBufferSource buffers, int light, float radius, int colour, float time) {
        float cr = ((colour >> 16) & 255) / 255f, cg = ((colour >> 8) & 255) / 255f, cb = (colour & 255) / 255f;
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        Vector3f[] ring = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + 0.3;
            ring[i] = new Vector3f((float) Math.cos(a) * radius, 0, (float) Math.sin(a) * radius);
        }
        for (int i = 0; i < 6; i++) {
            BlightDraw.thread(pose, chitin, ring[i], ring[(i + 1) % 6], 0.07f, 0.09f, 0.08f, 0.11f, light, OverlayTexture.NO_OVERLAY);
            // A plate jutting up and out at each corner.
            Vector3f tip = new Vector3f(ring[i]).mul(1.35f).add(0, radius * 0.6f, 0);
            BlightDraw.thread(pose, chitin, ring[i], tip, 0.05f, 0.09f, 0.08f, 0.11f, light, OverlayTexture.NO_OVERLAY);
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        float pulse = 0.7f + 0.3f * Mth.sin(time * 0.2f);
        for (int i = 0; i < 6; i += 2) {
            Vector3f down = new Vector3f(ring[i]).mul(0.4f).add(0, -radius * 1.6f, 0);
            BlightDraw.thread(pose, lit, ring[i], down, 0.025f, cr * pulse, cg * pulse, cb * pulse, 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
        for (int i = 0; i < 6; i++) {
            BlightDraw.thread(pose, lit, new Vector3f(ring[i]).mul(0.85f).add(0, 0.02f, 0), new Vector3f(ring[(i + 1) % 6]).mul(0.85f).add(0, 0.02f, 0),
                    0.02f, cr, cg, cb, 0xF000F0, OverlayTexture.NO_OVERLAY);
        }
    }

    /** The Lord's crown (a Warden's has one ring): two hex rings of light turning opposite ways over its head, ringed with chitin spines. */
    private static void crown(LivingEntity host, ClientBlight.Look look, PoseStack pose, MultiBufferSource buffers, int light, float time, boolean lord) {
        int c = look.colour();
        float cr = ((c >> 16) & 255) / 255f, cg = ((c >> 8) & 255) / 255f, cb = (c & 255) / 255f;
        float h = host.getBbHeight() + 0.25f + Mth.sin(time * 0.08f) * 0.06f;
        float r = Math.max(0.35f, host.getBbWidth() * 0.45f);
        VertexConsumer chitin = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + time * 0.01;
            Vector3f base = new Vector3f((float) Math.cos(a) * r, h - 0.1f, (float) Math.sin(a) * r);
            Vector3f tip = new Vector3f((float) Math.cos(a) * r * 1.25f, h + 0.45f + (i % 2) * 0.2f, (float) Math.sin(a) * r * 1.25f);
            BlightDraw.thread(pose, chitin, base, tip, 0.07f, 0.09f, 0.08f, 0.11f, light, OverlayTexture.NO_OVERLAY);
        }
        VertexConsumer lit = buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE));
        for (int ring = 0; ring < (lord ? 2 : 1); ring++) { // a Warden wears one ring, a Lord two
            float rr = ring == 0 ? r : r * 0.6f;
            float spin = (ring == 0 ? 1 : -1.6f) * time * 0.04f;
            float y = h + ring * 0.18f;
            for (int i = 0; i < 6; i++) {
                double a0 = spin + i * Math.PI / 3, a1 = spin + (i + 1) * Math.PI / 3;
                BlightDraw.thread(pose, lit, new Vector3f((float) Math.cos(a0) * rr, y, (float) Math.sin(a0) * rr),
                        new Vector3f((float) Math.cos(a1) * rr, y, (float) Math.sin(a1) * rr), 0.035f, cr, cg, cb, 0xF000F0, OverlayTexture.NO_OVERLAY);
            }
        }
        pose.pushPose();
        pose.translate(0, h + 0.09f, 0);
        pose.mulPose(Axis.YP.rotation(time * 0.05f));
        pose.mulPose(Axis.XP.rotation(0.6f));
        pose.scale(0.14f, 0.14f, 0.14f);
        BlightDraw.cube(pose, lit, Mth.lerp(0.5f, cr, 1), Mth.lerp(0.5f, cg, 1), Mth.lerp(0.5f, cb, 1), 1, 0xF000F0, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** Draws a worn body darker (its lit passes left alone), so it reads as taken. */
    private static MultiBufferSource darkened(MultiBufferSource buffers) {
        return type -> {
            VertexConsumer vc = buffers.getBuffer(type);
            return type.toString().contains("eyes") ? vc : new Tinted(vc, 0.55f, 0.5f, 0.58f);
        };
    }

    private record Tinted(VertexConsumer vc, float r, float g, float b) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            vc.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            vc.color((int) (red * r), (int) (green * g), (int) (blue * b), alpha);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            vc.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            vc.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            vc.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            vc.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            vc.endVertex();
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            vc.defaultColor((int) (red * r), (int) (green * g), (int) (blue * b), alpha);
        }

        @Override
        public void unsetDefaultColor() {
            vc.unsetDefaultColor();
        }
    }
}
