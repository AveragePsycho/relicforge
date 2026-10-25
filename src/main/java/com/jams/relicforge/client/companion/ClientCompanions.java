package com.jams.relicforge.client.companion;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.CompanionPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The client half of support.CompanionMarks (polish P10): which creatures near you are cornerstone companions, and the
 * look each kind wears. Facsimile companions (puppets, spirits) are drawn by client.facsimile.CompanionLayer; a Warband
 * soldier (a villager, golem or wolf, whose vanilla renderers draw no armour) is dressed here after it's drawn: a tabard
 * in the company's red with a stripe per rank, and on its head the helmet it was handed, or a plain one from veteran up.
 * Blocky, as every model in the mod; it's the creature's own animation that moves under it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientCompanions {
    private ClientCompanions() {}

    /** A companion as last heard of: its kind, tier and until when (game time) it stays marked. */
    public record Mark(byte kind, byte tier, long until) {}

    /** A mark lasts this long past the last packet that named it (packets come once a second). */
    static final int KEEP_TICKS = 50;
    private static final Map<Integer, Mark> MARKS = new ConcurrentHashMap<>();

    public static void receive(CompanionPacket msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long until = level.getGameTime() + KEEP_TICKS;
        for (int i = 0; i < msg.ids().length; i++) MARKS.put(msg.ids()[i], new Mark(msg.kinds()[i], msg.tiers()[i], until));
        long now = level.getGameTime();
        MARKS.values().removeIf(m -> m.until() < now);
    }

    /** The mark on entity {@code id}, or null. */
    public static Mark mark(int id) {
        Mark m = MARKS.get(id);
        var level = Minecraft.getInstance().level;
        if (m == null || level == null) return null;
        return m.until() < level.getGameTime() ? null : m;
    }

    // --- the soldier's kit -------------------------------------------------------------------------------------------

    static final ResourceLocation CLOTH = new ResourceLocation("textures/block/white_wool.png");
    static final ResourceLocation METAL = new ResourceLocation("textures/block/iron_block.png");
    /** The company's red, and the rank stripes' brass. */
    static final int TABARD_RGB = 0xA8302C, STRIPE_RGB = 0xD8B048, CAPTAIN_HELM_RGB = 0xE8C060, HELM_RGB = 0xC8C8D0;

    @SubscribeEvent
    public static void drawn(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity e = event.getEntity();
        Mark m = mark(e.getId());
        if (m == null || m.kind() != CompanionPacket.SOLDIER || e.isInvisible()) return;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        float body = net.minecraft.util.Mth.rotLerp(event.getPartialTick(), e.yBodyRotO, e.yBodyRot);
        float scale = e.isBaby() ? 0.5f : 1f;
        pose.pushPose();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - body));
        pose.scale(scale, scale, scale);
        Fit f = fit(e);
        // The tabard: a cloth panel down the chest and the back, a band over each shoulder; a stripe per rank on the front.
        VertexConsumer cloth = buffers.getBuffer(RenderType.entityCutoutNoCull(CLOTH));
        float hw = f.halfWidth, top = f.chestTop, bottom = f.chestBottom, front = f.front, back = f.back;
        box(pose, cloth, -hw, bottom, -front - 0.04f, hw, top, -front, TABARD_RGB, light);
        box(pose, cloth, -hw, bottom, back, hw, top, back + 0.04f, TABARD_RGB, light);
        for (int i = 0; i < m.tier(); i++) {
            float y = top - 0.08f - i * 0.09f;
            box(pose, cloth, -hw * 0.7f, y - 0.05f, -front - 0.06f, hw * 0.7f, y, -front - 0.04f, STRIPE_RGB, light);
        }
        // The helmet: what it was handed (vanilla draws none on these bodies), or a plain cap from veteran up.
        ItemStack helmet = e.getItemBySlot(EquipmentSlot.HEAD);
        if (!helmet.isEmpty()) {
            pose.pushPose();
            pose.translate(0, f.headTop - 0.25f, f.headForward);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
            pose.scale(0.6f * f.headScale, 0.6f * f.headScale, 0.6f * f.headScale);
            Minecraft.getInstance().getItemRenderer().renderStatic(helmet, ItemDisplayContext.HEAD, light, OverlayTexture.NO_OVERLAY, pose,
                    buffers, e.level(), e.getId());
            pose.popPose();
        } else if (m.tier() >= 2) {
            VertexConsumer metal = buffers.getBuffer(RenderType.entityCutoutNoCull(METAL));
            float h = 0.27f * f.headScale, z = f.headForward;
            int rgb = m.tier() >= 3 ? CAPTAIN_HELM_RGB : HELM_RGB;
            box(pose, metal, -h, f.headTop - 0.06f, z - h, h, f.headTop + 0.06f, z + h, rgb, light);
            box(pose, metal, -h * 0.25f, f.headTop + 0.06f, z - h * 0.25f, h * 0.25f, f.headTop + 0.16f, z + h * 0.25f, rgb, light);
        }
        pose.popPose();
    }

    /** Where the kit sits on a body (blocks, in the body's own frame: -z is its front). */
    record Fit(float halfWidth, float chestTop, float chestBottom, float front, float back, float headTop, float headForward, float headScale) {}

    static Fit fit(LivingEntity e) {
        if (e instanceof IronGolem) return new Fit(0.5f, 2.2f, 1.25f, 0.38f, 0.38f, 2.75f, -0.1f, 1.1f);
        if (e instanceof SnowGolem) return new Fit(0.32f, 1.25f, 0.75f, 0.32f, 0.32f, 1.9f, 0, 1.1f);
        if (e instanceof Wolf) return new Fit(0.2f, 0.95f, 0.55f, 0.22f, 0.22f, 0.95f, -0.55f, 0.75f);
        if (e instanceof AbstractVillager) return new Fit(0.26f, 1.45f, 0.75f, 0.2f, 0.2f, 2.0f, 0, 1f);
        float h = e.getBbHeight(), w = e.getBbWidth() * 0.5f;
        return new Fit(w * 0.8f, h * 0.72f, h * 0.38f, w * 0.7f, w * 0.7f, h + 0.02f, 0, Math.max(0.6f, w * 1.6f));
    }

    /** A box in entity vertex format, every face lit as {@code light} and tinted {@code rgb}, the texture across each face. */
    static void box(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int light) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        quad(vc, m, n, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, 0, 0, -1, r, g, b, light);
        quad(vc, m, n, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, 0, 0, 1, r, g, b, light);
        quad(vc, m, n, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, -1, 0, 0, r, g, b, light);
        quad(vc, m, n, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, 1, 0, 0, r, g, b, light);
        quad(vc, m, n, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0, 1, 0, r, g, b, light);
        quad(vc, m, n, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0, -1, 0, r, g, b, light);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz,
                             float r, float g, float b, int light) {
        vertex(vc, m, n, ax, ay, az, 0, 1, nx, ny, nz, r, g, b, light);
        vertex(vc, m, n, bx, by, bz, 1, 1, nx, ny, nz, r, g, b, light);
        vertex(vc, m, n, cx, cy, cz, 1, 0, nx, ny, nz, r, g, b, light);
        vertex(vc, m, n, dx, dy, dz, 0, 0, nx, ny, nz, r, g, b, light);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float v,
                               float nx, float ny, float nz, float r, float g, float b, int light) {
        vc.vertex(m, x, y, z).color(r, g, b, 1f).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }
}
