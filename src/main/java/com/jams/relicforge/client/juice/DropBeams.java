package com.jams.relicforge.client.juice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.juice.JuiceItems;
import com.jams.relicforge.registry.ModSounds;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ranked drops on the ground (rf442): a relic, an artifact, a shard or a sigil stone glows in its rank's colour, giving off
 * sparks from Uncommon and standing a beam from Rare (taller with rank), and lands with its rank's sting, so a good drop
 * reads from across a fight. Ranks are read from the stack once per item and kept.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class DropBeams {
    private DropBeams() {}

    private static final class Drop {
        final Rarity rarity;
        /** A Transcendent relic (core.rank.Transcendence): white gold, a taller beam, always sparking. */
        final boolean transcendent;
        boolean landed;

        Drop(Rarity rarity, boolean transcendent) {
            this.rarity = rarity;
            this.transcendent = transcendent;
        }

        int rgb() {
            return transcendent ? com.jams.relicforge.item.RelicItem.TRANSCENDENT_RGB : JuiceItems.color(rarity);
        }
    }

    /** Each ranked item entity in sight, by id; an unranked one maps to null so it is read once. */
    private static final Map<Integer, Drop> DROPS = new HashMap<>();
    private static final List<ItemEntity> BEAMS = new ArrayList<>();
    private static final double RANGE = 64;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        BEAMS.clear();
        if (level == null || mc.player == null || !ClientConfig.dropBeams() || mc.isPaused()) return;
        Map<Integer, Drop> seen = new HashMap<>();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ItemEntity item) || e.distanceToSqr(mc.player) > RANGE * RANGE) continue;
            Drop d = DROPS.containsKey(e.getId()) ? DROPS.get(e.getId()) : read(item);
            seen.put(e.getId(), d);
            if (d == null) continue;
            if (d.rarity.atLeast(Rarity.RARE)) BEAMS.add(item);
            sparks(level, item, d);
            if (!d.landed && item.onGround()) {
                d.landed = true;
                String sting = JuiceRules.landSound(d.rarity);
                // Only something seen falling stings: walking up to items already lying there stays quiet.
                if (sting != null && item.getAge() < 100) {
                    float v = ClientConfig.feedbackVolume() * (0.5f + 0.15f * d.rarity.ordinal());
                    if (v > 0.001f) level.playLocalSound(item.getX(), item.getY(), item.getZ(), ModSounds.juice(sting), SoundSource.NEUTRAL, v, 1f, false);
                }
            }
        }
        DROPS.clear();
        DROPS.putAll(seen);
    }

    private static Drop read(ItemEntity item) {
        Rarity r = JuiceItems.rarity(item.getItem());
        return r == null || r == Rarity.COMMON ? null : new Drop(r, JuiceItems.transcendent(item.getItem()));
    }

    private static void sparks(ClientLevel level, ItemEntity item, Drop d) {
        var rng = level.random;
        Rarity r = d.rarity;
        if (rng.nextInt(20) >= ClientConfig.particles(JuiceRules.dropSparks(r), rng)) return;
        int rgb = d.rgb();
        Vector3f c = new Vector3f(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f);
        level.addParticle(new DustParticleOptions(c, 0.6f), item.getX() + (rng.nextDouble() - 0.5) * 0.4, item.getY() + 0.2 + rng.nextDouble() * 0.3,
                item.getZ() + (rng.nextDouble() - 0.5) * 0.4, 0, 0.04, 0);
        if (r == Rarity.MYTHIC && (d.transcendent || rng.nextInt(3) == 0)) {
            level.addParticle(ParticleTypes.END_ROD, item.getX(), item.getY() + 0.4, item.getZ(),
                    (rng.nextDouble() - 0.5) * 0.02, 0.05 + rng.nextDouble() * 0.04, (rng.nextDouble() - 0.5) * 0.02);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BEAMS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.additive(RelicRenderTypes.WHITE);
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f m = event.getPoseStack().last().pose();
        float time = (mc.level == null ? 0 : mc.level.getGameTime()) + pt;
        for (ItemEntity item : BEAMS) {
            Drop d = DROPS.get(item.getId());
            if (d == null || item.isRemoved()) continue;
            Vec3 at = item.getPosition(pt).subtract(cam);
            float h = JuiceRules.beamHeight(d.rarity) * (d.transcendent ? 1.6f : 1f);
            int rgb = d.rgb();
            float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
            // Faded close up (it shouldn't blind the one stood on it), breathing slowly.
            float near = Mth.clamp((float) (at.length() - 1.5) / 4f, 0.25f, 1f);
            float breathe = 0.8f + 0.2f * Mth.sin(time * 0.12f + item.getId());
            float alpha = 0.55f * near * breathe;
            // Turned to face the camera about its own upright.
            double yaw = Math.atan2(at.x, at.z);
            float sx = (float) Math.cos(yaw), sz = (float) -Math.sin(yaw);
            quad(vc, m, at, sx, sz, 0.16f, h, r, g, b, alpha);
            quad(vc, m, at, sx, sz, 0.05f, h * 0.9f, 1, 1, 1, alpha * 0.8f);   // a white core
        }
        buffers.endBatch(type);
    }

    /** An upright strip {@code half} wide each side, full at its foot and gone at its top. */
    private static void quad(VertexConsumer vc, Matrix4f m, Vec3 at, float sx, float sz, float half, float h,
                             float r, float g, float b, float a) {
        float x = (float) at.x, y = (float) at.y + 0.1f, z = (float) at.z;
        int light = LightTexture.FULL_BRIGHT;
        vc.vertex(m, x - sx * half, y, z - sz * half).color(r, g, b, a).uv(0, 1).uv2(light).endVertex();
        vc.vertex(m, x + sx * half, y, z + sz * half).color(r, g, b, a).uv(1, 1).uv2(light).endVertex();
        vc.vertex(m, x + sx * half, y + h, z + sz * half).color(r, g, b, 0).uv(1, 0).uv2(light).endVertex();
        vc.vertex(m, x - sx * half, y + h, z - sz * half).color(r, g, b, 0).uv(0, 0).uv2(light).endVertex();
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        DROPS.clear();
        BEAMS.clear();
    }
}
