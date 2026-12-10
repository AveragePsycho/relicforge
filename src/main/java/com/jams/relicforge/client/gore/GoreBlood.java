package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.WoundFamily;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Blood on the player's side (gore impact pass step 7; Jams V11/V12 A). Wet hit sounds under vanilla's, by family and
 * size. Weapons take blood: a stain on the held item, thickest toward its tip, that builds with every blow it lands
 * and washes off in water or rain, or fades over three minutes (kept per creature and kind of item, client side, so
 * a sword's wear never wipes it). And, in the settings and off by default, a few flecks at the edge of the screen when
 * blood gushes within 2 blocks.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GoreBlood {
    private GoreBlood() {}

    static final int FADE = 3 * 60 * 20;
    static final double SPATTER_RANGE = 2;
    private static final RandomSource RANDOM = RandomSource.create();

    /** A stain: how thick (0..1), its colour, the game time it was last added to. */
    private static final class Stain {
        float level;
        int rgb;
        long at;
    }

    private record Key(int entity, Item item) {}

    private static final Map<Key, Stain> STAINS = new HashMap<>();

    /** One blow just landed (from ClientGore.hit): its sound, the striker's weapon, spatter near the camera. */
    static void blow(ClientLevel level, LivingEntity victim, GoreFluid fluid, WoundFamily family, float share, int attackerId) {
        GoreSetting setting = ClientGore.setting();
        sound(level, victim, fluid, family, share);
        if (setting == GoreSetting.OFF || !fluid.drips() || !family.bleeds() && family != WoundFamily.CRUSH) return;
        if (attackerId >= 0 && level.getEntity(attackerId) instanceof LivingEntity a && !a.getMainHandItem().isEmpty()) {
            Stain s = STAINS.computeIfAbsent(new Key(attackerId, a.getMainHandItem().getItem()), k -> new Stain());
            float now = thickness(s, level.getGameTime());
            s.level = Math.min(1, now + 0.12f + share * 0.6f);
            s.rgb = fluid.rgb();
            s.at = level.getGameTime();
            if (STAINS.size() > 256) STAINS.clear();
        }
        if (share >= 0.15f) spatter(victim, fluid, share);
    }

    /** A limb came off near the camera: a gush. */
    static void gush(LivingEntity victim, GoreFluid fluid) {
        if (ClientGore.setting() != GoreSetting.OFF && fluid.drips()) spatter(victim, fluid, 0.6f);
    }

    private static float thickness(Stain s, long now) {
        return s.level * Mth.clamp(1 - (now - s.at) / (float) FADE, 0, 1);
    }

    /** Wet hits under vanilla's: a slap for cuts, a thud for crushing, a hiss for burns; bigger blows lower. */
    private static void sound(ClientLevel level, LivingEntity e, GoreFluid fluid, WoundFamily family, float share) {
        if (fluid == GoreFluid.NONE) return;
        SoundEvent s;
        float vol = 0.25f + 0.55f * Math.min(1, share * 2.5f), pitch = 1.25f - 0.5f * Math.min(1, share * 2.5f) + RANDOM.nextFloat() * 0.1f;
        switch (family) {
            case BURN, SHOCK -> {
                s = SoundEvents.FIRE_EXTINGUISH;
                vol *= 0.4f;
            }
            case FREEZE -> s = SoundEvents.GLASS_HIT;
            case CRUSH, BLAST -> s = fluid == GoreFluid.DUST ? SoundEvents.BONE_BLOCK_HIT : SoundEvents.MUD_HIT;
            default -> s = fluid == GoreFluid.DUST ? SoundEvents.BONE_BLOCK_HIT : SoundEvents.SLIME_SQUISH_SMALL;
        }
        level.playLocalSound(e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), s, SoundSource.HOSTILE, vol, pitch, false);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            STAINS.clear();
            FLECKS.clear();
            return;
        }
        if (level.getGameTime() % 10 == 0 && !STAINS.isEmpty()) {
            long now = level.getGameTime();
            STAINS.entrySet().removeIf(en -> {
                Entity e = level.getEntity(en.getKey().entity());
                // Washed off in water or rain; gone with its bearer, or faded out.
                return e == null || !e.isAlive() || e.isInWaterOrRain() || thickness(en.getValue(), now) <= 0.01f;
            });
        }
        FLECKS.removeIf(f -> --f.life <= 0);
    }

    /** After a held item is drawn (GoreBloodItemMixin): its stain over it, if it has one. */
    public static void drawOn(LivingEntity e, ItemStack stack, ItemDisplayContext ctx, boolean left, PoseStack pose, MultiBufferSource buffers, int light) {
        if (STAINS.isEmpty() || e == null || stack.isEmpty() || ClientGore.setting() == GoreSetting.OFF) return;
        if (stack.getItem() != e.getMainHandItem().getItem()) return;
        Stain s = STAINS.get(new Key(e.getId(), stack.getItem()));
        if (s == null) return;
        float k = thickness(s, e.level().getGameTime());
        if (k <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(stack, e.level(), e, e.getId() + ctx.ordinal());
        pose.pushPose();
        model = net.minecraftforge.client.ForgeHooksClient.handleCameraTransforms(pose, model, ctx, left);
        pose.translate(-0.5f, -0.5f, -0.5f);
        // A hair larger, so it never fights the item for the same depth.
        pose.translate(0.5f, 0.5f, 0.5f);
        pose.scale(1.002f, 1.002f, 1.002f);
        pose.translate(-0.5f, -0.5f, -0.5f);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        int rgb = GoreDraw.darken(s.rgb, 0.75f);
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        RandomSource rand = RandomSource.create(42);
        for (Direction d : new Direction[]{null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            rand.setSeed(42);
            for (BakedQuad q : model.getQuads(null, d, rand)) quad(vc, m, n, q, r, g, b, k, light);
        }
        pose.popPose();
    }

    /** One of the item's own quads again, tinted blood, thick toward its tip (top right), clear toward its grip. */
    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, BakedQuad q, float r, float g, float b, float k, int light) {
        int[] v = q.getVertices();
        int stride = v.length / 4;
        Direction dir = q.getDirection();
        for (int c = 0; c < 4; c++) {
            int o = c * stride;
            float x = Float.intBitsToFloat(v[o]), y = Float.intBitsToFloat(v[o + 1]), z = Float.intBitsToFloat(v[o + 2]);
            float u = Float.intBitsToFloat(v[o + 4]), w = Float.intBitsToFloat(v[o + 5]);
            float a = k * Mth.clamp((x + y - 0.55f) / 0.9f, 0, 1) * 0.9f;
            vc.vertex(m, x, y, z).color(r, g, b, a).uv(u, w).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(n, dir.getStepX(), dir.getStepY(), dir.getStepZ()).endVertex();
        }
    }

    // --- spatter on the screen -----------------------------------------------------------------------------------

    private static final class Fleck {
        final float x, y, size;
        final int rgb;
        int life;
        final int max;

        Fleck(float x, float y, float size, int rgb, int life) {
            this.x = x;
            this.y = y;
            this.size = size;
            this.rgb = rgb;
            this.life = life;
            this.max = life;
        }
    }

    private static final List<Fleck> FLECKS = new ArrayList<>();

    private static void spatter(LivingEntity victim, GoreFluid fluid, float share) {
        if (!ClientConfig.goreSpatter()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) return;
        if (mc.player.distanceTo(victim) > SPATTER_RANGE + victim.getBbWidth() / 2) return;
        int n = 2 + (int) (share * 6);
        for (int i = 0; i < n && FLECKS.size() < 24; i++) {
            // Toward the edges: the middle of the view stays clear.
            float x = RANDOM.nextFloat(), y = RANDOM.nextFloat();
            if (RANDOM.nextBoolean()) x = x < 0.5f ? x * 0.25f : 1 - (1 - x) * 0.25f;
            else y = y < 0.5f ? y * 0.25f : 1 - (1 - y) * 0.25f;
            FLECKS.add(new Fleck(x, y, 2 + RANDOM.nextInt(4), fluid.rgb(), 40 + RANDOM.nextInt(40)));
        }
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        if (FLECKS.isEmpty()) return;
        GuiGraphics g = event.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        for (Fleck f : FLECKS) {
            float life = (float) f.life / f.max;
            int alpha = (int) (200 * Math.min(1, life * 2));
            int px = (int) (f.x * w), py = (int) (f.y * h), s = (int) f.size;
            int c = (alpha << 24) | (f.rgb & 0xFFFFFF);
            g.fill(px, py, px + s, py + s, c);
            // A run below it, drying shorter.
            g.fill(px + s / 3, py + s, px + s / 3 + 1, py + s + (int) (s * 1.5f * (1 - life)), c);
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STAINS.clear();
        FLECKS.clear();
    }
}
