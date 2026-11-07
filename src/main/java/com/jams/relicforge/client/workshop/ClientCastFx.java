package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.CastFxPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * rf766: a kiln's melt seen in the world (workshop.CastFx). Molten metal rises in the kiln's hollow as the bellows work
 * (seen through its spy glass or any gap), bubbling; the pour runs it out along the Pour Channels and in a stream into
 * each mold, which fills, glowing, then cools dark.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientCastFx {
    private ClientCastFx() {}

    private static final RenderType TYPE = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static final ResourceLocation MOLTEN = new ResourceLocation("block/lava_still"), RUNNING = new ResourceLocation("block/lava_flow");
    /** How long a melt left in a kiln still shows (a cast is never this long), and a mold takes to cool. */
    private static final int KEEP = 20 * 60 * 5, COOL = 140;
    private static final double RANGE = 64;

    private static final class Pool {
        final List<BlockPos> cells = new ArrayList<>();
        final Set<BlockPos> set = new HashSet<>();
        int rgb, rise, drainTicks;
        float fill, from;
        long start, drainAt = -1;
    }

    private record Pour(BlockPos hearth, List<BlockPos> tables, List<BlockPos> channels, int rgb, long start, int ticks) {}

    private static final Map<BlockPos, Pool> POOLS = new HashMap<>();
    private static final List<Pour> POURS = new ArrayList<>();

    public static void take(CastFxPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        switch (p.kind()) {
            case CastFxPacket.MELT -> {
                // rf769: the kiln's store moves from where it stands now to its new level, never from empty again.
                Pool old = POOLS.get(p.hearth());
                float was = old == null || old.drainAt >= 0 ? 0 : level(old, now);
                Pool pool = new Pool();
                pool.from = was;
                for (long l : p.cells()) pool.cells.add(BlockPos.of(l));
                pool.cells.sort((a, b) -> Integer.compare(a.getY(), b.getY()));
                pool.set.addAll(pool.cells);
                pool.rgb = p.rgb();
                pool.fill = p.fill();
                pool.rise = Math.max(1, p.ticks());
                pool.start = now;
                POOLS.put(p.hearth(), pool);
            }
            case CastFxPacket.POUR -> {
                // rf769: a pour that leaves metal in the store settles the melt to what's left instead of draining it.
                Pool pool = POOLS.get(p.hearth());
                if (p.fill() > 0 && pool != null && pool.drainAt < 0) {
                    pool.from = level(pool, now);
                    pool.fill = p.fill();
                    pool.start = now;
                    pool.rise = Math.max(1, p.ticks());
                } else {
                    drain(p.hearth(), now, p.ticks());
                }
                List<BlockPos> tables = new ArrayList<>(), channels = new ArrayList<>();
                for (long l : p.tables()) tables.add(BlockPos.of(l));
                for (long l : p.channels()) channels.add(BlockPos.of(l));
                POURS.add(new Pour(p.hearth(), tables, channels, p.rgb(), now, Math.max(1, p.ticks())));
            }
            default -> drain(p.hearth(), now, p.ticks());
        }
    }

    private static void drain(BlockPos hearth, long now, int ticks) {
        Pool pool = POOLS.get(hearth);
        if (pool == null || pool.drainAt >= 0) return;
        pool.drainAt = now;
        pool.drainTicks = Math.max(1, ticks);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) {
            POOLS.clear();
            POURS.clear();
        }
    }

    /** How full the pool is now, 0-1 of its own fill. */
    private static float level(Pool p, float now) {
        float up = Math.min(1, (now - p.start) / p.rise);
        up = 1 - (1 - up) * (1 - up);
        float down = p.drainAt < 0 ? 0 : Math.min(1, (now - p.drainAt) / p.drainTicks);
        return (p.from + (p.fill - p.from) * up) * (1 - down);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || POOLS.isEmpty() && POURS.isEmpty()) return;
        long now = level.getGameTime();
        for (Iterator<Map.Entry<BlockPos, Pool>> it = POOLS.entrySet().iterator(); it.hasNext(); ) {
            Pool p = it.next().getValue();
            if (p.drainAt >= 0 ? now > p.drainAt + p.drainTicks : now > p.start + KEEP) {
                it.remove();
                continue;
            }
            // The melt bubbles: a pop of lava off its surface now and then, a low blub.
            if (level.random.nextInt(6) == 0 && !p.cells.isEmpty()) {
                Surface s = surface(p, now);
                if (s != null) {
                    BlockPos c = s.cell;
                    level.addParticle(ParticleTypes.LAVA, c.getX() + 0.2 + level.random.nextDouble() * 0.6, s.y, c.getZ() + 0.2 + level.random.nextDouble() * 0.6, 0, 0, 0);
                    if (level.random.nextInt(5) == 0)
                        level.playLocalSound(c.getX() + 0.5, s.y, c.getZ() + 0.5, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.4f, 0.8f + level.random.nextFloat() * 0.3f, false);
                }
            }
        }
        for (Iterator<Pour> it = POURS.iterator(); it.hasNext(); ) {
            Pour p = it.next();
            long t = now - p.start;
            if (t > p.ticks + COOL) {
                it.remove();
                continue;
            }
            // The molds hiss and steam as they cool.
            if (t > p.ticks && level.random.nextInt(4) == 0) {
                for (BlockPos tb : p.tables)
                    level.addParticle(ParticleTypes.SMOKE, tb.getX() + 0.3 + level.random.nextDouble() * 0.4, tb.getY() + 0.95, tb.getZ() + 0.3 + level.random.nextDouble() * 0.4, 0, 0.03, 0);
            }
        }
    }

    private record Surface(BlockPos cell, double y) {}

    /** A cell on the melt's surface now, and the surface's height there. */
    private static Surface surface(Pool p, float now) {
        double v = level(p, now) * p.cells.size();
        if (v <= 0.01) return null;
        Surface last = null;
        for (Map.Entry<Integer, List<BlockPos>> layer : layers(p).entrySet()) {
            int k = layer.getValue().size();
            double h = Math.min(1, v / k);
            last = new Surface(layer.getValue().get((int) (Math.random() * k)), layer.getKey() + h);
            v -= h * k;
            if (v <= 0) break;
        }
        return last;
    }

    private static TreeMap<Integer, List<BlockPos>> layers(Pool p) {
        TreeMap<Integer, List<BlockPos>> out = new TreeMap<>();
        for (BlockPos c : p.cells) out.computeIfAbsent(c.getY(), y -> new ArrayList<>()).add(c);
        return out;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || POOLS.isEmpty() && POURS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        TextureAtlasSprite molten = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MOLTEN);
        TextureAtlasSprite running = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(RUNNING);
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(TYPE);
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        for (Map.Entry<BlockPos, Pool> e : POOLS.entrySet()) {
            if (e.getKey().distToCenterSqr(cam) > RANGE * RANGE) continue;
            pool(vc, m, n, e.getValue(), now, molten);
        }
        for (Pour p : POURS) {
            if (p.hearth.distToCenterSqr(cam) > RANGE * RANGE) continue;
            pour(vc, m, n, p, now, molten, running);
        }
        ps.popPose();
        buffers.endBatch(TYPE);
    }

    /** The melt: each hollow cell filled to its layer's height, the layers filling from the floor up. */
    private static void pool(VertexConsumer vc, Matrix4f m, Matrix3f n, Pool p, float now, TextureAtlasSprite sprite) {
        double v = level(p, now) * p.cells.size();
        if (v <= 0.005) return;
        int rgb = tint(p.rgb, 0.55f), glow = 255;
        for (Map.Entry<Integer, List<BlockPos>> layer : layers(p).entrySet()) {
            int k = layer.getValue().size();
            double h = Math.min(1, v / k);
            for (BlockPos c : layer.getValue()) {
                // A slow swell on the surface, so it reads as liquid.
                double top = h >= 1 && p.set.contains(c.above()) ? 1 : h - 0.06 + 0.03 * Math.sin(now * 0.08 + c.getX() * 1.7 + c.getZ() * 2.3);
                box(vc, m, n, sprite, c.getX(), c.getY(), c.getZ(), c.getX() + 1, c.getY() + Math.max(0.02, top), c.getZ() + 1, rgb, glow,
                        d -> !p.set.contains(c.relative(d)) || d == Direction.UP && h < 1);
            }
            v -= h * k;
            if (v <= 0) break;
        }
    }

    /** The pour: the channels running full, a stream falling into each mold, and the mold filling then cooling. */
    private static void pour(VertexConsumer vc, Matrix4f m, Matrix3f n, Pour p, float now, TextureAtlasSprite molten, TextureAtlasSprite running) {
        float t = now - p.start;
        int rgb = tint(p.rgb, 0.55f);
        Set<BlockPos> channels = new HashSet<>(p.channels);
        boolean flowing = t < p.ticks + 6;
        if (flowing) {
            // The channels: a molten strip down the middle of each, joined to its neighbours, the hearth and the tables.
            for (BlockPos c : p.channels) {
                // rf770: a faucet pours from its lip into what's under it; a spout's metal shows only where it drops.
                Role role = role(c);
                if (role == Role.FAUCET && t > 2) {
                    BlockPos b = c.below();
                    Role under = role(b);
                    if (under == Role.CHANNEL || under == Role.SPOUT) {
                        double top = under == Role.CHANNEL ? 3.5 / 16 : 1.0;
                        float thin = t > p.ticks - 6 ? Math.max(0.2f, (p.ticks + 6 - t) / 12f) : 1;
                        stream(vc, m, n, running, lip(c), new Vec3(b.getX() + 0.5, b.getY() + top, b.getZ() + 0.5), rgb, 0.07 * thin);
                    }
                }
                if (role != Role.CHANNEL) continue;
                double y0 = c.getY() + 2 / 16.0, y1 = c.getY() + 3.5 / 16.0;
                box(vc, m, n, running, c.getX() + 0.34, y0, c.getZ() + 0.34, c.getX() + 0.66, y1, c.getZ() + 0.66, rgb, 255, d -> true);
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos o = c.relative(d);
                    if (!channels.contains(o) && !o.equals(p.hearth) && !channels.contains(o.below())) continue;
                    double x0 = c.getX() + 0.34, x1 = c.getX() + 0.66, z0 = c.getZ() + 0.34, z1 = c.getZ() + 0.66;
                    if (d.getStepX() > 0) x1 = c.getX() + 1;
                    if (d.getStepX() < 0) x0 = c.getX();
                    if (d.getStepZ() > 0) z1 = c.getZ() + 1;
                    if (d.getStepZ() < 0) z0 = c.getZ();
                    box(vc, m, n, running, x0, y0, z0, x1, y1, z1, rgb, 255, dd -> true);
                }
            }
        }
        for (BlockPos tb : p.tables) {
            // The stream: from the channel beside or over the table, else straight from the hearth's mouth.
            BlockPos from = null;
            for (BlockPos c : p.channels) {
                if (c.distManhattan(tb) == 1 && role(c) == Role.CHANNEL && (from == null || c.getY() > from.getY())) from = c;
            }
            Vec3 target = new Vec3(tb.getX() + 0.5, tb.getY() + (cut(tb) != null ? 15.6 : 13.2) / 16, tb.getZ() + 0.5);
            Vec3 source;
            Role over = role(tb.above());
            if (over == Role.SPOUT) {
                source = new Vec3(tb.getX() + 0.5, tb.getY() + 1, tb.getZ() + 0.5);
            } else if (over == Role.FAUCET) {
                source = lip(tb.above());
            } else if (from != null) {
                Vec3 mid = Vec3.atCenterOf(from);
                Vec3 toward = target.subtract(mid).multiply(1, 0, 1);
                source = new Vec3(mid.x, from.getY() + 2.5 / 16, mid.z).add(toward.lengthSqr() > 1e-4 ? toward.normalize().scale(0.5) : Vec3.ZERO);
            } else {
                Vec3 mid = Vec3.atCenterOf(p.hearth);
                Vec3 toward = target.subtract(mid).multiply(1, 0, 1);
                source = new Vec3(mid.x, p.hearth.getY() + 0.35, mid.z).add(toward.lengthSqr() > 1e-4 ? toward.normalize().scale(0.55) : Vec3.ZERO);
            }
            if (t > 3 && flowing) {
                float thin = t > p.ticks - 6 ? Math.max(0.2f, (p.ticks + 6 - t) / 12f) : 1;
                stream(vc, m, n, running, source, target, rgb, 0.07 * thin);
            }
            // The mold filling, then cooling from white-hot to dark metal.
            float fill = Math.max(0, Math.min(1, (t - 6) / (p.ticks - 6f)));
            if (fill <= 0) continue;
            float cool = Math.max(0, Math.min(1, (t - p.ticks) / COOL));
            int col = cool <= 0 ? rgb : mix(rgb, tint(p.rgb, 0f) & 0x5A5A5A | 0x202020, cool);
            int bright = (int) (255 - 120 * cool);
            double[] cut = cut(tb);
            if (cut != null) {
                groove(vc, m, n, cool > 0 ? molten : running, tb, cut, fill, col, bright);
                continue;
            }
            double y0 = tb.getY() + 13.05 / 16, y1 = y0 + (0.25 / 16) + fill * (1.6 / 16);
            box(vc, m, n, cool > 0 ? molten : running, tb.getX() + 0.2, y0, tb.getZ() + 0.2, tb.getX() + 0.8, y1, tb.getZ() + 0.8, col, bright, d -> d != Direction.DOWN);
        }
    }

    private enum Role { CHANNEL, FAUCET, SPOUT, OTHER }

    /** rf770: what stands at {@code pos} along a pour. */
    private static Role role(BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return Role.OTHER;
        net.minecraft.world.level.block.state.BlockState s = level.getBlockState(pos);
        if (s.is(com.jams.relicforge.registry.ModBlocks.POUR_CHANNEL.get())) return Role.CHANNEL;
        if (s.is(com.jams.relicforge.registry.ModBlocks.FAUCET.get())) return Role.FAUCET;
        if (s.is(com.jams.relicforge.registry.ModBlocks.OUTPUT_SPOUT.get())) return Role.SPOUT;
        return Role.OTHER;
    }

    /** The lip of the faucet at {@code pos}, where its metal leaves it (tools/gen_kiln_parts.py: 3-5 px out, 4-5 px up). */
    private static Vec3 lip(BlockPos pos) {
        net.minecraft.world.level.block.state.BlockState s = Minecraft.getInstance().level.getBlockState(pos);
        Direction f = s.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)
                ? s.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        return new Vec3(pos.getX() + 0.5 + f.getStepX() * 0.28, pos.getY() + 4.5 / 16, pos.getZ() + 0.5 + f.getStepZ() * 0.28);
    }

    /** The widths cut into the mold or matrix on a table (the same Mold/Matrix profile the model is cut from), or null. */
    private static double[] cut(BlockPos tb) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getBlockEntity(tb) instanceof com.jams.relicforge.block.forge.CastingTableBlockEntity be)) return null;
        net.minecraft.world.item.ItemStack s = be.get(0);
        if (s.getItem() instanceof com.jams.relicforge.item.MoldItem) {
            com.jams.relicforge.core.artifact.ArtifactKind k = com.jams.relicforge.item.MoldItem.kind(s);
            return k == null ? null : com.jams.relicforge.core.workshop.Mold.profile(k);
        }
        String lean = com.jams.relicforge.item.MatrixItem.lean(s);
        return lean == null ? null : com.jams.relicforge.core.workshop.Matrix.profile(lean);
    }

    /**
     * rf768: the metal running along the mold's cut from its gate end, a column at a time, and rising in it: one strip per
     * column at the cut's width (tools/gen_cast_molds.py: columns along z from 2 px, half-width 5 px x width, floor at
     * 2.35 px over the table's 13 px top), turned the way HeldItemsRenderer turns the mold.
     */
    private static void groove(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, BlockPos tb, double[] cut, float fill,
                               int rgb, int bright) {
        net.minecraft.world.level.block.state.BlockState st = Minecraft.getInstance().level.getBlockState(tb);
        Direction facing = st.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)
                ? st.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        double a = Math.toRadians(-facing.toYRot()), cos = Math.cos(a), sin = Math.sin(a);
        int cols = cut.length;
        double step = 12.0 / cols, front = Math.min(1, fill * 1.25) * cols;
        double floor = (13 + 2.35) / 16, depth = 0.6 / 16, rise = Math.max(0, (fill - 0.5) / 0.5);
        for (int i = 0; i < cols; i++) {
            double here = Math.max(0, Math.min(1, front - i));
            if (here <= 0) break;
            double hw = Math.max(0.5, Math.round(cut[i] * 5));
            double x0 = (8 - hw) / 16 - 0.5, x1 = (8 + hw) / 16 - 0.5, z0 = (2 + i * step) / 16 - 0.5, z1 = (2 + (i + here) * step) / 16 - 0.5;
            double top = floor + 0.02 / 16 + depth * (0.35 + 0.65 * rise) * here;
            // Turn the strip's corners about the table's centre and take their bounds (quarter turns keep it a box).
            double[] xs = new double[4], zs = new double[4];
            double[][] c = {{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}};
            for (int k = 0; k < 4; k++) {
                xs[k] = c[k][0] * cos + c[k][1] * sin;
                zs[k] = -c[k][0] * sin + c[k][1] * cos;
            }
            double ax = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])), bx = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
            double az = Math.min(Math.min(zs[0], zs[1]), Math.min(zs[2], zs[3])), bz = Math.max(Math.max(zs[0], zs[1]), Math.max(zs[2], zs[3]));
            box(vc, m, n, s, tb.getX() + 0.5 + ax, tb.getY() + floor, tb.getZ() + 0.5 + az, tb.getX() + 0.5 + bx, tb.getY() + top,
                    tb.getZ() + 0.5 + bz, rgb, bright, d -> d == Direction.UP);
        }
    }

    /** A falling stream from {@code a} to {@code b}: a short arc of thin boxes, as poured metal leaves a lip. */
    private static void stream(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, Vec3 a, Vec3 b, int rgb, double w) {
        int steps = 8;
        Vec3 prev = a;
        for (int i = 1; i <= steps; i++) {
            double f = i / (double) steps;
            // Out over the lip first, then falling: the horizontal leads, the drop follows f squared.
            double x = a.x + (b.x - a.x) * Math.sqrt(f), z = a.z + (b.z - a.z) * Math.sqrt(f), y = a.y + (b.y - a.y) * f * f;
            Vec3 p = new Vec3(x, y, z);
            box(vc, m, n, s, Math.min(prev.x, p.x) - w, Math.min(prev.y, p.y) - 0.01, Math.min(prev.z, p.z) - w,
                    Math.max(prev.x, p.x) + w, Math.max(prev.y, p.y) + 0.01, Math.max(prev.z, p.z) + w, rgb, 255, d -> true);
            prev = p;
        }
    }

    private static void box(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, double x0, double y0, double z0, double x1, double y1,
                            double z1, int rgb, int bright, java.util.function.Predicate<Direction> show) {
        float a = (float) x0, b = (float) y0, c = (float) z0, d = (float) x1, e = (float) y1, f = (float) z1;
        int r = ((rgb >> 16) & 0xFF) * bright / 255, g = ((rgb >> 8) & 0xFF) * bright / 255, bl = (rgb & 0xFF) * bright / 255;
        if (show.test(Direction.UP)) quad(vc, m, n, s, a, e, c, a, e, f, d, e, f, d, e, c, r, g, bl, 0, 1, 0);
        if (show.test(Direction.DOWN)) quad(vc, m, n, s, a, b, c, d, b, c, d, b, f, a, b, f, r, g, bl, 0, -1, 0);
        if (show.test(Direction.NORTH)) quad(vc, m, n, s, a, b, c, a, e, c, d, e, c, d, b, c, r, g, bl, 0, 0, -1);
        if (show.test(Direction.SOUTH)) quad(vc, m, n, s, a, b, f, d, b, f, d, e, f, a, e, f, r, g, bl, 0, 0, 1);
        if (show.test(Direction.WEST)) quad(vc, m, n, s, a, b, c, a, b, f, a, e, f, a, e, c, r, g, bl, -1, 0, 0);
        if (show.test(Direction.EAST)) quad(vc, m, n, s, d, b, c, d, e, c, d, e, f, d, b, f, r, g, bl, 1, 0, 0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3, int r, int g, int b, float nx, float ny, float nz) {
        vert(vc, m, n, s, x0, y0, z0, 0, 0, r, g, b, nx, ny, nz);
        vert(vc, m, n, s, x1, y1, z1, 0, 1, r, g, b, nx, ny, nz);
        vert(vc, m, n, s, x2, y2, z2, 1, 1, r, g, b, nx, ny, nz);
        vert(vc, m, n, s, x3, y3, z3, 1, 0, r, g, b, nx, ny, nz);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, float x, float y, float z, float u, float v,
                             int r, int g, int b, float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color(r, g, b, 255).uv(s.getU(u * 16), s.getV(v * 16)).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(n, nx, ny, nz).endVertex();
    }

    /** The melt's colour over the lava texture: mostly the glow, leaning to the metal by {@code k}. */
    private static int tint(int rgb, float k) {
        return mix(0xFFFFFF, rgb, k);
    }

    private static int mix(int a, int b, float k) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - k) + ((b >> 16) & 0xFF) * k);
        int g = (int) (((a >> 8) & 0xFF) * (1 - k) + ((b >> 8) & 0xFF) * k);
        int bl = (int) ((a & 0xFF) * (1 - k) + (b & 0xFF) * k);
        return (r << 16) | (g << 8) | bl;
    }
}
