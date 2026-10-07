package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ShellShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Shared drawing for support visuals (barrier plates, healing chips, buff tablets): what an element's
 * pieces are made of ({@link ShellShape#material}), how they sound, and the two solids they're built
 * from, a many-sided slab and a box, either wearing a block's texture (lit like an entity, in
 * {@code Sheets.cutoutBlockSheet()}) or as tinted glass ({@link RelicRenderTypes#GLASSY}).
 */
public final class SupportDraw {
    private SupportDraw() {}

    /** An element's pieces, resolved for drawing. {@code state} and {@code sprite} are null for glass. */
    record Mat(ShellShape.Material spec, BlockState state, TextureAtlasSprite sprite) {
        boolean glass() {
            return sprite == null;
        }

        int rgb() {
            return spec.rgb();
        }
    }

    private static final Map<String, Mat> CACHE = new HashMap<>();

    static Mat of(String element) {
        return CACHE.computeIfAbsent(element == null ? "" : element, e -> {
            ShellShape.Material m = ShellShape.material(e);
            if (m.glass()) return new Mat(m, null, null);
            Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(m.block()));
            if (block == null || block == Blocks.AIR) block = Blocks.POLISHED_ANDESITE;
            BlockState state = block.defaultBlockState();
            TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
            return new Mat(m, state, sprite);
        });
    }

    /** Resource packs reloaded, or the world left: sprites may have moved. */
    public static void forget() {
        CACHE.clear();
    }

    // --- sounds --------------------------------------------------------------------------------

    enum Cue { PLACE, HIT, BREAK }

    static SoundEvent sound(Mat m, Cue cue) {
        return switch (m.spec().sound()) {
            case "glass" -> cue == Cue.PLACE ? SoundEvents.AMETHYST_BLOCK_PLACE : cue == Cue.HIT ? SoundEvents.AMETHYST_BLOCK_HIT : SoundEvents.GLASS_BREAK;
            case "metal" -> cue == Cue.PLACE ? SoundEvents.COPPER_PLACE : cue == Cue.HIT ? SoundEvents.COPPER_HIT : SoundEvents.COPPER_BREAK;
            case "bone" -> cue == Cue.PLACE ? SoundEvents.BONE_BLOCK_PLACE : cue == Cue.HIT ? SoundEvents.BONE_BLOCK_HIT : SoundEvents.BONE_BLOCK_BREAK;
            case "wood" -> cue == Cue.PLACE ? SoundEvents.MANGROVE_ROOTS_PLACE : cue == Cue.HIT ? SoundEvents.MANGROVE_ROOTS_HIT : SoundEvents.MANGROVE_ROOTS_BREAK;
            case "flesh" -> cue == Cue.PLACE ? SoundEvents.SLIME_BLOCK_PLACE : cue == Cue.HIT ? SoundEvents.SLIME_BLOCK_HIT : SoundEvents.SLIME_BLOCK_BREAK;
            default -> cue == Cue.PLACE ? SoundEvents.STONE_PLACE : cue == Cue.HIT ? SoundEvents.STONE_HIT : SoundEvents.STONE_BREAK;
        };
    }

    static void play(ClientLevel level, Vec3 at, Mat m, Cue cue, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound(m, cue), SoundSource.PLAYERS, volume, pitch + Fx.RANDOM.nextFloat() * 0.1f, false);
    }

    /** Knocks a piece loose: a chunk of its block, or a glass shard, flying off at {@code vel}. */
    static void debris(ClientLevel level, Mat m, Vec3 at, Vec3 vel, float size) {
        if (m.glass()) Rubble.throwShard(at, vel, size, m.rgb());
        else Rubble.throwChunk(level, m.state(), BlockPos.containing(at), at, vel, size, 30 + Fx.RANDOM.nextInt(30));
    }

    // --- solids --------------------------------------------------------------------------------

    /**
     * A slab with {@code sides} edges (a hexagon for plates and chips): centred on {@code c}, facing
     * {@code n}, turned so its first corner points along {@code u} (any vector not parallel to n),
     * {@code radius} centre to corner, {@code thick} through. Positions in world space.
     */
    static void slab(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Mat m, int light, float alpha,
                     Vec3 c, Vec3 n, Vec3 u, double radius, double thick, int sides) {
        Vec3 a = u.subtract(n.scale(u.dot(n)));
        if (a.lengthSqr() < 1e-9) a = Math.abs(n.y) < 0.9 ? new Vec3(0, 1, 0).cross(n) : new Vec3(1, 0, 0).cross(n);
        a = a.normalize();
        Vec3 b = n.cross(a);
        Vec3 top = c.add(n.scale(thick / 2)), bottom = c.subtract(n.scale(thick / 2));
        Vec3[] ti = new Vec3[sides], bi = new Vec3[sides];
        double[] cu = new double[sides], cv = new double[sides];
        for (int k = 0; k < sides; k++) {
            double q = k * Math.PI * 2 / sides;
            double x = Math.cos(q), y = Math.sin(q);
            Vec3 o = a.scale(x * radius).add(b.scale(y * radius));
            // The outer face is a touch smaller, so edges read as bevelled.
            ti[k] = top.add(o.scale(0.86));
            bi[k] = bottom.add(o);
            cu[k] = 8 + x * 7;
            cv[k] = 8 + y * 7;
        }
        for (int k = 0; k < sides; k++) {
            int j = (k + 1) % sides;
            // Caps as fans of quads (triangles with a doubled corner), sides as quads.
            quad(vc, pose, cam, m, light, alpha, n, new Vec3[]{top, ti[k], ti[j], ti[j]}, new double[]{8, cu[k], cu[j], cu[j]},
                    new double[]{8, cv[k], cv[j], cv[j]});
            quad(vc, pose, cam, m, light, alpha, n.scale(-1), new Vec3[]{bottom, bi[j], bi[k], bi[k]},
                    new double[]{8, cu[j], cu[k], cu[k]}, new double[]{8, cv[j], cv[k], cv[k]});
            Vec3 side = bi[k].add(bi[j]).scale(0.5).subtract(bottom).normalize();
            quad(vc, pose, cam, m, light, alpha, side, new Vec3[]{bi[k], bi[j], ti[j], ti[k]},
                    new double[]{cu[k], cu[j], cu[j], cu[k]}, new double[]{0, 0, 2, 2});
        }
    }

    /** A box {@code w} by {@code h} by {@code d} centred on {@code c}, its width along {@code x} and height along {@code y}. */
    static void box(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Mat m, int light, float alpha,
                    Vec3 c, Vec3 x, Vec3 y, double w, double h, double d) {
        Vec3 z = x.cross(y);
        Vec3 hx = x.scale(w / 2), hy = y.scale(h / 2), hz = z.scale(d / 2);
        double[] us = {2, 14, 14, 2}, vs = {1, 1, 15, 15};
        face(vc, pose, cam, m, light, alpha, c.add(hz), hx, hy, z, us, vs);
        face(vc, pose, cam, m, light, alpha, c.subtract(hz), hx.scale(-1), hy, z.scale(-1), us, vs);
        double[] thinU = {0, 2, 2, 0};
        face(vc, pose, cam, m, light, alpha, c.add(hx), hz.scale(-1), hy, x, thinU, vs);
        face(vc, pose, cam, m, light, alpha, c.subtract(hx), hz, hy, x.scale(-1), thinU, vs);
        face(vc, pose, cam, m, light, alpha, c.add(hy), hx, hz.scale(-1), y, us, new double[]{0, 0, 2, 2});
        face(vc, pose, cam, m, light, alpha, c.subtract(hy), hx, hz, y.scale(-1), us, new double[]{0, 0, 2, 2});
    }

    /** One rectangle centred on {@code c} with half-edges {@code a} (rightward) and {@code b} (upward), facing {@code n}. */
    static void face(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Mat m, int light, float alpha,
                     Vec3 c, Vec3 a, Vec3 b, Vec3 n, double[] us, double[] vs) {
        Vec3[] p = {c.subtract(a).add(b), c.add(a).add(b), c.add(a).subtract(b), c.subtract(a).subtract(b)};
        // Wind so the quad faces n (the cutout sheet culls back faces).
        if (p[1].subtract(p[0]).cross(p[2].subtract(p[0])).dot(n) < 0) {
            p = new Vec3[]{p[3], p[2], p[1], p[0]};
            us = new double[]{us[3], us[2], us[1], us[0]};
            vs = new double[]{vs[3], vs[2], vs[1], vs[0]};
        }
        quad(vc, pose, cam, m, light, alpha, n, p, us, vs);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Mat m, int light, float alpha, Vec3 n,
                             Vec3[] p, double[] us, double[] vs) {
        if (m.glass()) {
            Crystals.facet(vc, pose, cam, light, m.rgb(), alpha, p);
            return;
        }
        TextureAtlasSprite s = m.sprite();
        for (int k = 0; k < 4; k++) {
            Vec3 q = p[k];
            vc.vertex(pose.pose(), (float) (q.x - cam.x), (float) (q.y - cam.y), (float) (q.z - cam.z))
                    .color(220, 220, 220, 255).uv(s.getU(us[k]), s.getV(vs[k]))
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                    .normal(pose.normal(), (float) n.x, (float) n.y, (float) n.z).endVertex();
        }
    }
}
