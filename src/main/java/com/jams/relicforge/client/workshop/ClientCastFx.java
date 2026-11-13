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
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * rf766: a kiln's melt seen in the world (workshop.CastFx). rf779 (Jams 2026-11-07, "currently just uses the placeholder
 * lava, pours backwards, flows in strange ways through pour channels"): drawn in our own molten metal (textures
 * block/molten_still and block/molten_flow, tools/gen_molten.py), glowing in each melt's hot colour ({@link #hot}).
 * <p>
 * The pour now runs the way metal does. The faucet opens and a straight stream falls from its nozzle; it lands in the
 * channel under it and the channel fills, cell by cell along the run ({@link Run}), the flow texture running downstream;
 * it drops through a channel's floor or a spout into a table under it, or runs off a channel's open end and falls
 * straight down, as vanilla fluid leaves a ledge, into a table a block lower. Each stream's head falls from the lip before it lands, and when the faucet shuts its tail falls after it.
 * The mold fills from its gate, glows, then sets dark; the casting is then shown lying in it until it's knocked out
 * (workshop.CastRelease, drawn by HeldItemsRenderer).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientCastFx {
    private ClientCastFx() {}

    private static final RenderType TYPE = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static final ResourceLocation STILL = new ResourceLocation(RelicForge.MODID, "block/molten_still"),
            FLOW = new ResourceLocation(RelicForge.MODID, "block/molten_flow");
    /** How long a melt left in a kiln still shows (a cast is never this long), and a filled mold takes to set. */
    private static final int KEEP = 20 * 60 * 5, COOL = 60;
    /** Ticks for a stream's head to fall to what's under it, and for metal to run one channel cell. */
    private static final int FALL = 4, STEP = 2;
    private static final double RANGE = 64;

    // The models' numbers (agreed with the workshop models generator): px from the block's floor or edge.
    /** Faucet: the down-turned nozzle's mouth, over the block's middle. */
    private static final double FAUCET_MOUTH = 4 / 16.0;
    /** Pour Channel: floor top, the metal's full depth over it, and its inner walls. */
    private static final double CH_FLOOR = 2 / 16.0, CH_DEPTH = 1.6 / 16.0, CH_IN0 = 5 / 16.0, CH_IN1 = 11 / 16.0;
    /** Casting Table: the seat a mold lies in, and a mold's cut floor over the seat. */
    private static final double SEAT = 13 / 16.0, CUT_FLOOR = (13 + 2.35) / 16.0;
    /** Casting Basin: inner floor and how high a full block of metal stands; its inner walls. */
    private static final double BASIN_FLOOR = 3 / 16.0, BASIN_TOP = 13 / 16.0, BASIN_IN = 2 / 16.0;
    /** A stream's half-width. */
    private static final double STREAM = 1.4 / 16.0; // inside the faucet nozzle's 3 px bore

    private static final class Pool {
        final List<BlockPos> cells = new ArrayList<>();
        final Set<BlockPos> set = new HashSet<>();
        int rgb, rise, drainTicks;
        float fill, from;
        long start, drainAt = -1;
    }

    private static final class Pour {
        final BlockPos hearth;
        final List<BlockPos> tables;
        final int rgb, ticks;
        final long start;
        Run run;

        Pour(BlockPos hearth, List<BlockPos> tables, int rgb, long start, int ticks) {
            this.hearth = hearth;
            this.tables = tables;
            this.rgb = rgb;
            this.start = start;
            this.ticks = ticks;
        }

        /** When everything in it has set and gone. */
        int life() {
            return ticks + run.last + COOL + 40;
        }
    }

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
                List<BlockPos> tables = new ArrayList<>(), cells = new ArrayList<>();
                for (long l : p.tables()) tables.add(BlockPos.of(l));
                for (long l : p.channels()) cells.add(BlockPos.of(l));
                Pour pour = new Pour(p.hearth(), tables, p.rgb(), now, Math.max(1, p.ticks()));
                pour.run = Run.of(level, cells, tables);
                // A pour replaces anything still showing in its molds.
                POURS.removeIf(o -> o.tables.stream().anyMatch(tables::contains));
                POURS.add(pour);
                for (BlockPos f : pour.run.faucets)
                    level.playLocalSound(f.getX() + 0.5, f.getY() + 0.3, f.getZ() + 0.5, com.jams.relicforge.registry.ModSounds.forge("pour"), SoundSource.BLOCKS, 0.6f, 0.9f, false);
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

    /**
     * rf779: whether metal still covers the mold on {@code table} (being poured or setting), so the casting it holds isn't
     * drawn yet (HeldItemsRenderer).
     */
    public static boolean covers(BlockPos table) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return false;
        long now = level.getGameTime();
        for (Pour p : POURS) {
            Integer at = p.run.tableAt.get(table);
            if (at != null && now - p.start < p.ticks + at + COOL) return true;
        }
        return false;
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

    // ---- The run: what feeds what, and when the metal reaches it ----

    private enum Role { CHANNEL, FAUCET, SPOUT, OTHER }

    /** rf770: what stands at {@code pos} along a pour. */
    private static Role role(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.is(com.jams.relicforge.registry.ModBlocks.POUR_CHANNEL.get())) return Role.CHANNEL;
        if (s.is(com.jams.relicforge.registry.ModBlocks.FAUCET.get())) return Role.FAUCET;
        if (s.is(com.jams.relicforge.registry.ModBlocks.OUTPUT_SPOUT.get())) return Role.SPOUT;
        return Role.OTHER;
    }

    /**
     * rf779: the pour's run worked out once, as it starts: each faucet, channel and spout with the tick the metal reaches it
     * and where it came from (so the channels fill in order and their flow runs downstream), and each table with the cell
     * that feeds it and when.
     */
    private static final class Run {
        final List<BlockPos> faucets = new ArrayList<>();
        final Map<BlockPos, Role> roles = new HashMap<>();
        final Map<BlockPos, Integer> at = new HashMap<>();
        final Map<BlockPos, BlockPos> from = new HashMap<>();
        /** Per table: the cell feeding it (null when it fills from a neighbouring mold), and when its metal arrives. */
        final Map<BlockPos, BlockPos> feed = new HashMap<>();
        final Map<BlockPos, Integer> tableAt = new HashMap<>();
        int last;

        static Run of(ClientLevel level, List<BlockPos> cells, List<BlockPos> tables) {
            Run r = new Run();
            Set<BlockPos> set = new HashSet<>(cells);
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            for (BlockPos c : cells) {
                Role role = role(level, c);
                r.roles.put(c, role);
                if (role == Role.FAUCET) {
                    r.faucets.add(c);
                    r.at.put(c, 0);
                    queue.add(c);
                }
            }
            while (!queue.isEmpty()) {
                BlockPos c = queue.poll();
                int t = r.at.get(c);
                List<BlockPos> next = new ArrayList<>();
                next.add(c.below());
                if (r.roles.get(c) == Role.CHANNEL) for (Direction d : Direction.Plane.HORIZONTAL) {
                    next.add(c.relative(d));
                    next.add(c.relative(d).below());
                }
                for (BlockPos n : next) {
                    if (!set.contains(n) || r.at.containsKey(n)) continue;
                    r.at.put(n, t + (n.getY() < c.getY() ? FALL : STEP));
                    r.from.put(n, c);
                    queue.add(n);
                }
            }
            // A cell the walk didn't reach (an old run shape) still runs, late.
            for (BlockPos c : cells) r.at.putIfAbsent(c, FALL * 2);
            for (BlockPos tb : tables) {
                BlockPos src = null;
                if (set.contains(tb.above())) src = tb.above();
                else for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos side = tb.above().relative(d);
                    if (set.contains(side) && r.roles.get(side) == Role.CHANNEL) {
                        src = side;
                        break;
                    }
                }
                r.feed.put(tb, src);
                if (src != null) r.tableAt.put(tb, r.at.get(src) + (r.roles.get(src) == Role.SPOUT ? STEP : FALL)
                        + (src.equals(tb.above()) ? 0 : STEP)); // off an open end: it runs over the lip first
            }
            // Molds with no cell over them fill from the mold beside them (several molds on one pour).
            for (BlockPos tb : tables) {
                if (r.tableAt.containsKey(tb)) continue;
                int best = FALL * 2;
                for (BlockPos o : tables) if (r.tableAt.containsKey(o) && o.distManhattan(tb) == 1) best = r.tableAt.get(o) + FALL;
                r.tableAt.put(tb, best);
            }
            for (int v : r.at.values()) r.last = Math.max(r.last, v);
            for (int v : r.tableAt.values()) r.last = Math.max(r.last, v);
            return r;
        }

        /** The sides of the channel at {@code c} the metal runs through: where it came in, where it goes on, its open ends. */
        Set<Direction> arms(BlockPos c, Set<BlockPos> tables) {
            Set<Direction> out = new HashSet<>();
            BlockPos f = from.get(c);
            if (f != null && f.getY() >= c.getY()) {
                Direction d = side(c, f);
                if (d != null) out.add(d);
            }
            for (Map.Entry<BlockPos, BlockPos> e : from.entrySet()) {
                if (!e.getValue().equals(c) || e.getKey().getY() > c.getY()) continue;
                Direction d = side(c, e.getKey());
                if (d != null) out.add(d);
            }
            for (Map.Entry<BlockPos, BlockPos> e : feed.entrySet()) {
                if (!c.equals(e.getValue()) || !tables.contains(e.getKey())) continue;
                Direction d = side(c, e.getKey());
                if (d != null) out.add(d);
            }
            return out;
        }

        /** The side of {@code c} that {@code o} lies on (level, or a block lower), or null if it's over or under it. */
        static Direction side(BlockPos c, BlockPos o) {
            int dx = o.getX() - c.getX(), dz = o.getZ() - c.getZ();
            if (Math.abs(dx) + Math.abs(dz) != 1) return null;
            return Direction.fromDelta(dx, 0, dz);
        }
    }

    // ---- Ticking: bubbles, splashes, steam ----

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        // Paused, the particle engine stands still but this tick still runs: spawning would pile particles up and loose
        // them all at once on unpause (Jams 2026-11-08).
        if (Minecraft.getInstance().isPaused()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || POOLS.isEmpty() && POURS.isEmpty()) return;
        long now = level.getGameTime();
        for (Iterator<Map.Entry<BlockPos, Pool>> it = POOLS.entrySet().iterator(); it.hasNext(); ) {
            Pool p = it.next().getValue();
            if (p.drainAt >= 0 ? now > p.drainAt + p.drainTicks : now > p.start + KEEP) {
                it.remove();
                continue;
            }
            // The melt bubbles: a slow blister on its surface now and then, a low blub.
            if (level.random.nextInt(8) == 0 && !p.cells.isEmpty()) {
                Surface s = surface(p, now);
                if (s != null) {
                    BlockPos c = s.cell;
                    level.addParticle(ParticleTypes.LAVA, c.getX() + 0.2 + level.random.nextDouble() * 0.6, s.y, c.getZ() + 0.2 + level.random.nextDouble() * 0.6, 0, 0, 0);
                    if (level.random.nextInt(4) == 0)
                        level.playLocalSound(c.getX() + 0.5, s.y, c.getZ() + 0.5, com.jams.relicforge.registry.ModSounds.forge("drip"), SoundSource.BLOCKS, 0.35f, 0.7f + level.random.nextFloat() * 0.3f, false);
                }
            }
        }
        for (Iterator<Pour> it = POURS.iterator(); it.hasNext(); ) {
            Pour p = it.next();
            long t = now - p.start;
            if (t > p.life()) {
                it.remove();
                continue;
            }
            for (BlockPos tb : p.tables) {
                int at = p.run.tableAt.get(tb);
                long since = t - at;
                if (since >= 0 && since < p.ticks && level.random.nextInt(3) == 0) {
                    // Where the stream lands: a spit of sparks off the filling mold.
                    level.addParticle(ParticleTypes.SMALL_FLAME, tb.getX() + 0.4 + level.random.nextDouble() * 0.2, tb.getY() + 0.98,
                            tb.getZ() + 0.4 + level.random.nextDouble() * 0.2, (level.random.nextDouble() - 0.5) * 0.04, 0.02, (level.random.nextDouble() - 0.5) * 0.04);
                }
                if (since > p.ticks && since < p.ticks + COOL + 30 && level.random.nextInt(3) == 0) {
                    // Setting: steam off the mold, thinning as it cools.
                    level.addParticle(ParticleTypes.SMOKE, tb.getX() + 0.3 + level.random.nextDouble() * 0.4, tb.getY() + 0.97, tb.getZ() + 0.3 + level.random.nextDouble() * 0.4, 0, 0.03, 0);
                }
                if (since == p.ticks + 2) level.playLocalSound(tb.getX() + 0.5, tb.getY() + 1, tb.getZ() + 0.5, com.jams.relicforge.registry.ModSounds.forge("hiss"), SoundSource.BLOCKS, 0.3f, 1.4f, false);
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

    // ---- Drawing ----

    /** What one frame draws with. */
    private record Ink(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite still, TextureAtlasSprite flow) {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || POOLS.isEmpty() && POURS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Ink ink = new Ink(buffers.getBuffer(TYPE), ps.last().pose(), ps.last().normal(),
                mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(STILL), mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(FLOW));
        for (Map.Entry<BlockPos, Pool> e : POOLS.entrySet()) {
            if (e.getKey().distToCenterSqr(cam) > RANGE * RANGE) continue;
            pool(ink, e.getValue(), now);
        }
        for (Pour p : POURS) {
            if (p.hearth.distToCenterSqr(cam) > RANGE * RANGE) continue;
            pour(ink, mc.level, p, now);
        }
        ps.popPose();
        buffers.endBatch(TYPE);
    }

    /** The melt: each hollow cell filled to its layer's height, the layers filling from the floor up. */
    private static void pool(Ink ink, Pool p, float now) {
        double v = level(p, now) * p.cells.size();
        if (v <= 0.005) return;
        int rgb = hot(p.rgb);
        // Each layer's fill, floor up; the surface is the last layer with metal in it.
        List<Map.Entry<Integer, List<BlockPos>>> layers = new ArrayList<>(layers(p).entrySet());
        List<Double> hs = new ArrayList<>();
        for (Map.Entry<Integer, List<BlockPos>> layer : layers) {
            int k = layer.getValue().size();
            double h = Math.min(1, v / k);
            if (h <= 0.001) break;
            hs.add(h);
            v -= h * k;
            if (v <= 0) break;
        }
        int surface = hs.size() - 1;
        for (int i = 0; i <= surface; i++) {
            double h = hs.get(i);
            for (BlockPos c : layers.get(i).getValue()) {
                if (i < surface) {
                    // A full layer under the surface: closed wherever it meets wall, and on top where nothing stands over it.
                    box(ink, ink.still, c.getX(), c.getY(), c.getZ(), c.getX() + 1, c.getY() + 1, c.getZ() + 1, rgb, 255,
                            d -> !p.set.contains(c.relative(d)));
                } else {
                    surfaceCell(ink, p, c, h, now, rgb);
                }
            }
        }
    }

    /**
     * rf779c (Jams 2026-11-08: no top on a full block, no sides to the ripple): a surface cell. Its top is one quad whose
     * corners take the ripple's height at those points, so neighbouring cells share their edges and the surface is one
     * unbroken sheet; where the cell meets a wall its side rises to the same corners, so it's closed all round.
     */
    private static void surfaceCell(Ink ink, Pool p, BlockPos c, double h, float now, int rgb) {
        int x = c.getX(), y = c.getY(), z = c.getZ();
        double base = y + Math.min(h, 1) - 0.04;
        float a = (float) ripple(base, x, z, now), b = (float) ripple(base, x, z + 1, now), cc = (float) ripple(base, x + 1, z + 1, now),
                d = (float) ripple(base, x + 1, z, now);
        float x0 = x, x1 = x + 1, z0 = z, z1 = z + 1, fy = y;
        // The top: (x0,z0) (x0,z1) (x1,z1) (x1,z0).
        face(ink, ink.still, x0, a, z0, x0, b, z1, x1, cc, z1, x1, d, z0, 0, 0, 1, 1, rgb, 255, 0, 1, 0);
        float v0 = (float) Math.max(0, 1 - (Math.max(Math.max(a, b), Math.max(cc, d)) - y));
        // Sides against the walls, each rising to its two corners: top-left, bottom-left, bottom-right, top-right.
        if (!p.set.contains(c.north())) face(ink, ink.still, x1, d, z0, x1, fy, z0, x0, fy, z0, x0, a, z0, 0, v0, 1, 1, rgb, 255, 0, 0, -1);
        if (!p.set.contains(c.south())) face(ink, ink.still, x0, b, z1, x0, fy, z1, x1, fy, z1, x1, cc, z1, 0, v0, 1, 1, rgb, 255, 0, 0, 1);
        if (!p.set.contains(c.west())) face(ink, ink.still, x0, a, z0, x0, fy, z0, x0, fy, z1, x0, b, z1, 0, v0, 1, 1, rgb, 255, -1, 0, 0);
        if (!p.set.contains(c.east())) face(ink, ink.still, x1, cc, z1, x1, fy, z1, x1, fy, z0, x1, d, z0, 0, v0, 1, 1, rgb, 255, 1, 0, 0);
        if (!p.set.contains(c.below())) face(ink, ink.still, x0, fy, z1, x0, fy, z0, x1, fy, z0, x1, fy, z1, 0, 0, 1, 1, rgb, 255, 0, -1, 0);
    }

    /** The ripple's height at a block corner: two slow crossing swells, the same for every cell that shares the corner. */
    private static double ripple(double base, int x, int z, float now) {
        return base + 0.022 * Math.sin(now * 0.07 + x * 1.7 + z * 2.3) + 0.013 * Math.sin(now * 0.045 - x * 2.1 + z * 1.3);
    }

    /** How full a run cell is at pour time {@code t}: filling as the metal reaches it, emptying after the faucet shuts. */
    private static float wet(Pour p, int at, float t) {
        float in = Math.min(1, (t - at) / 3f), out = Math.min(1, Math.max(0, (t - p.ticks - at) / 4f));
        return t < at ? 0 : Math.max(0, in - out);
    }

    /** The pour: streams falling, the channels running, the molds filling then setting. */
    private static void pour(Ink ink, ClientLevel level, Pour p, float now) {
        float t = now - p.start;
        Run run = p.run;
        int rgb = hot(p.rgb);
        Set<BlockPos> tables = new HashSet<>(p.tables);
        for (Map.Entry<BlockPos, Role> e : run.roles.entrySet()) {
            BlockPos c = e.getKey();
            int at = run.at.get(c);
            switch (e.getValue()) {
                case FAUCET -> {
                    // The stream from the nozzle to whatever is under it: a channel's metal, a spout's cup.
                    BlockPos b = c.below();
                    Role under = run.roles.getOrDefault(b, Role.OTHER);
                    double land = under == Role.CHANNEL ? b.getY() + CH_FLOOR + CH_DEPTH * 0.8 : under == Role.SPOUT ? b.getY() + 12 / 16.0 : Double.NaN;
                    if (!Double.isNaN(land)) stream(ink, c.getX() + 0.5, c.getZ() + 0.5, c.getY() + FAUCET_MOUTH, land, t, at, p.ticks, rgb);
                }
                case CHANNEL -> channel(ink, run, c, tables, wet(p, at, t), rgb);
                default -> {
                }
            }
            // Down a step: the metal pours off this channel's end into the lower one.
            BlockPos f = run.from.get(c);
            if (f != null && f.getY() > c.getY() && run.roles.get(f) == Role.CHANNEL && e.getValue() == Role.CHANNEL) {
                Direction d = Run.side(f, c);
                if (d != null) spill(ink, f, d, c.getY() + CH_FLOOR + CH_DEPTH * 0.8, c, t, run.at.get(f), p.ticks, rgb);
            }
        }
        for (BlockPos tb : p.tables) {
            int at = run.tableAt.get(tb);
            BlockPos src = run.feed.get(tb);
            double[] cut = cut(level, tb);
            boolean basin = level.getBlockState(tb).is(com.jams.relicforge.registry.ModBlocks.CASTING_BASIN.get());
            float fill = Math.max(0, Math.min(1, (t - at) / (float) p.ticks));
            double surface = basin ? tb.getY() + BASIN_FLOOR + (BASIN_TOP - BASIN_FLOOR) * fill
                    : tb.getY() + (cut != null ? CUT_FLOOR + 0.6 / 16 * fill : SEAT + (0.3 + 1.4 * fill) / 16);
            if (src != null) {
                Role from = run.roles.getOrDefault(src, Role.OTHER);
                int srcAt = run.at.get(src);
                if (src.equals(tb.above())) {
                    double top = switch (from) {
                        case FAUCET -> src.getY() + FAUCET_MOUTH;
                        case SPOUT -> src.getY();
                        default -> src.getY() + CH_FLOOR; // through the channel's floor
                    };
                    stream(ink, tb.getX() + 0.5, tb.getZ() + 0.5, top, surface, t, srcAt, p.ticks, rgb);
                } else {
                    Direction d = Run.side(src, tb);
                    if (d != null) spill(ink, src, d, surface, tb, t, srcAt, p.ticks, rgb);
                }
            }
            if (fill <= 0) continue;
            // Then it sets: from the pour's glow to the metal's own dark, the glow going last at the middle.
            float cool = Math.max(0, Math.min(1, (t - at - p.ticks) / COOL));
            // Set: the casting itself now lies in the mold (HeldItemsRenderer); a basin's block shows until it's knocked out.
            if (cool >= 1 && !basin || basin && t > com.jams.relicforge.workshop.CastRelease.SET) continue;
            int col = mix(rgb, cold(p.rgb), cool);
            int bright = (int) (255 - 95 * cool);
            TextureAtlasSprite s = cool > 0 ? ink.still : ink.flow;
            if (basin) {
                double i0 = BASIN_IN, i1 = 1 - BASIN_IN;
                box(ink, s, tb.getX() + i0, tb.getY() + BASIN_FLOOR, tb.getZ() + i0, tb.getX() + i1, surface, tb.getZ() + i1, col, bright, d -> d == Direction.UP);
            } else if (cut != null) {
                groove(ink, level, s, tb, cut, fill, col, bright);
            } else {
                box(ink, s, tb.getX() + 0.3, tb.getY() + SEAT, tb.getZ() + 0.3, tb.getX() + 0.7, surface, tb.getZ() + 0.7, col, bright, d -> d != Direction.DOWN);
            }
        }
    }

    /**
     * A channel cell's metal: a square in its middle and an arm to each side it runs through, at the depth it has now,
     * the flow texture running downstream along each arm (in from where it came, out to where it goes).
     */
    private static void channel(Ink ink, Run run, BlockPos c, Set<BlockPos> tables, float wet, int rgb) {
        if (wet <= 0) return;
        double y0 = c.getY() + CH_FLOOR, y1 = y0 + 0.2 / 16 + CH_DEPTH * wet;
        double x = c.getX(), z = c.getZ();
        box(ink, ink.still, x + CH_IN0, y0, z + CH_IN0, x + CH_IN1, y1, z + CH_IN1, rgb, 255, d -> d == Direction.UP);
        BlockPos f = run.from.get(c);
        Direction in = f != null && f.getY() >= c.getY() ? Run.side(c, f) : null;
        for (Direction d : run.arms(c, tables)) {
            boolean incoming = d == in;
            // The arm's rectangle, from the middle square's edge to the block's edge.
            double ax0 = x + CH_IN0, ax1 = x + CH_IN1, az0 = z + CH_IN0, az1 = z + CH_IN1;
            if (d == Direction.EAST) { ax0 = x + CH_IN1; ax1 = x + 1; }
            if (d == Direction.WEST) { ax0 = x; ax1 = x + CH_IN0; }
            if (d == Direction.SOUTH) { az0 = z + CH_IN1; az1 = z + 1; }
            if (d == Direction.NORTH) { az0 = z; az1 = z + CH_IN0; }
            // Downstream is away from the middle on an outgoing arm, towards it on the incoming one.
            Direction downstream = incoming ? d.getOpposite() : d;
            flat(ink, ax0, az0, ax1, az1, y1, downstream, rgb, 255);
        }
    }

    /**
     * Metal running off the open end of the channel at {@code c} on side {@code d} into {@code into}, a block lower beside
     * it, the way vanilla fluid leaves a ledge (Jams 2026-11-07: "a straight downward pour that mimics how vanilla fluids
     * function"): it runs flat over the lip into the open block beside the channel, to its middle, then falls straight
     * down there to {@code land}.
     */
    private static void spill(Ink ink, BlockPos c, Direction d, double land, BlockPos into, float t, int at, int ticks, int rgb) {
        float run = Math.min(1, Math.max(0, (t - at) / STEP)), gone = Math.min(1, Math.max(0, (t - ticks - at) / STEP));
        if (run <= 0 || gone >= 1) return;
        double lipY = c.getY() + CH_FLOOR + 0.2 / 16 + CH_DEPTH * (1 - gone);
        BlockPos over = c.relative(d);
        double ox = over.getX() + 0.5, oz = over.getZ() + 0.5;
        // The flat run out over the lip to the open block's middle (plus the stream's width, so the fall joins it).
        double reach = (0.5 + STREAM) * run;
        double x0 = d.getStepX() > 0 ? over.getX() : d.getStepX() < 0 ? over.getX() + 1 - reach : c.getX() + CH_IN0;
        double x1 = d.getStepX() > 0 ? over.getX() + reach : d.getStepX() < 0 ? over.getX() + 1 : c.getX() + CH_IN1;
        double z0 = d.getStepZ() > 0 ? over.getZ() : d.getStepZ() < 0 ? over.getZ() + 1 - reach : c.getZ() + CH_IN0;
        double z1 = d.getStepZ() > 0 ? over.getZ() + reach : d.getStepZ() < 0 ? over.getZ() + 1 : c.getZ() + CH_IN1;
        flat(ink, x0, z0, x1, z1, lipY, d, rgb, 255);
        box(ink, ink.flow, x0, lipY - 0.8 / 16, z0, x1, lipY, z1, rgb, 255, f -> f != Direction.UP);
        // Then straight down in the middle of that block.
        stream(ink, ox, oz, lipY, land, t, at + STEP, ticks, rgb);
    }

    /**
     * A straight falling stream from {@code top} down to {@code bottom} at (x, z): its head falls from the lip as the metal
     * reaches it ({@code at}), its tail falls away after the pour ends; the flow texture runs downward.
     */
    private static void stream(Ink ink, double x, double z, double top, double bottom, float t, int at, int ticks, int rgb) {
        if (bottom >= top) return;
        float head = Math.min(1, Math.max(0, (t - at) / FALL)), tail = Math.min(1, Math.max(0, (t - ticks - at) / FALL));
        if (head <= 0 || tail >= 1) return;
        double len = top - bottom;
        // Falling, the head speeds up (it covers the drop as t squared); the tail does too.
        double y1 = top - len * tail * tail, y0 = top - len * head * head;
        double w = STREAM * (tail > 0 ? 1 - 0.5 * tail : 1);
        // A faint wobble so it reads as a pour, not a rod.
        double wob = 0.004 * Math.sin(t * 1.3 + x * 3 + z * 5);
        column(ink, x - w + wob, z - w, x + w + wob, z + w, y0, y1, rgb);
    }

    // ---- Geometry ----

    /** A vertical column's four sides, the flow texture running down them (v from the top of each block down). */
    private static void column(Ink ink, double x0, double z0, double x1, double z1, double bottom, double top, int rgb) {
        double y = top;
        while (y > bottom + 1e-4) {
            double seg = Math.floor(y - 1e-6), lo = Math.max(bottom, seg);
            float v0 = (float) (seg + 1 - y), v1 = (float) (seg + 1 - lo);
            float r = (float) x0, s = (float) x1, a = (float) lo, b = (float) y, c = (float) z0, d = (float) z1;
            float u1 = (float) Math.min(1, (x1 - x0) * 2);
            // north, south, west, east: each corner listed top-left, bottom-left, bottom-right, top-right.
            face(ink, ink.flow, r, b, c, r, a, c, s, a, c, s, b, c, 0, v0, u1, v1, rgb, 255, 0, 0, -1);
            face(ink, ink.flow, s, b, d, s, a, d, r, a, d, r, b, d, 0, v0, u1, v1, rgb, 255, 0, 0, 1);
            face(ink, ink.flow, r, b, d, r, a, d, r, a, c, r, b, c, 0, v0, u1, v1, rgb, 255, -1, 0, 0);
            face(ink, ink.flow, s, b, c, s, a, c, s, a, d, s, b, d, 0, v0, u1, v1, rgb, 255, 1, 0, 0);
            y = lo;
        }
        face(ink, ink.still, (float) x0, (float) top, (float) z0, (float) x0, (float) top, (float) z1, (float) x1, (float) top, (float) z1,
                (float) x1, (float) top, (float) z0, 0, 0, 0.2f, 0.2f, rgb, 255, 0, 1, 0);
    }

    /** A flat top at {@code y} over the rectangle, the flow texture running towards {@code downstream}. */
    private static void flat(Ink ink, double x0, double z0, double x1, double z1, double y, Direction downstream, int rgb, int bright) {
        float a = (float) x0, b = (float) x1, c = (float) z0, d = (float) z1, h = (float) y;
        // u across the flow, v along it from the block's upstream edge (so it joins its neighbours seamlessly).
        double fx0 = x0 - Math.floor(x0 + 1e-6), fx1 = fx0 + (x1 - x0), fz0 = z0 - Math.floor(z0 + 1e-6), fz1 = fz0 + (z1 - z0);
        switch (downstream) {
            case SOUTH -> face(ink, ink.flow, a, h, c, a, h, d, b, h, d, b, h, c, (float) fx0, (float) fz0, (float) fx1, (float) fz1, rgb, bright, 0, 1, 0, true);
            case NORTH -> face(ink, ink.flow, a, h, c, a, h, d, b, h, d, b, h, c, (float) fx0, (float) (1 - fz0), (float) fx1, (float) (1 - fz1), rgb, bright, 0, 1, 0, true);
            case EAST -> face(ink, ink.flow, a, h, c, a, h, d, b, h, d, b, h, c, (float) fz0, (float) fx0, (float) fz1, (float) fx1, rgb, bright, 0, 1, 0, false);
            default -> face(ink, ink.flow, a, h, c, a, h, d, b, h, d, b, h, c, (float) fz0, (float) (1 - fx0), (float) fz1, (float) (1 - fx1), rgb, bright, 0, 1, 0, false);
        }
    }

    /** The widths cut into the mold or matrix on a table (the same Mold/Matrix profile the model is cut from), or null. */
    private static double[] cut(ClientLevel level, BlockPos tb) {
        if (!(level.getBlockEntity(tb) instanceof com.jams.relicforge.block.forge.CastingTableBlockEntity be)) return null;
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
    private static void groove(Ink ink, ClientLevel level, TextureAtlasSprite s, BlockPos tb, double[] cut, float fill, int rgb, int bright) {
        BlockState st = level.getBlockState(tb);
        Direction facing = st.hasProperty(HorizontalDirectionalBlock.FACING) ? st.getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
        double a = Math.toRadians(-facing.toYRot()), cos = Math.cos(a), sin = Math.sin(a);
        int cols = cut.length;
        double step = 12.0 / cols, front = Math.min(1, fill * 1.25) * cols;
        double depth = 0.6 / 16, rise = Math.max(0, (fill - 0.5) / 0.5);
        for (int i = 0; i < cols; i++) {
            double here = Math.max(0, Math.min(1, front - i));
            if (here <= 0) break;
            double hw = Math.max(0.5, Math.round(cut[i] * 5));
            double x0 = (8 - hw) / 16 - 0.5, x1 = (8 + hw) / 16 - 0.5, z0 = (2 + i * step) / 16 - 0.5, z1 = (2 + (i + here) * step) / 16 - 0.5;
            double top = CUT_FLOOR + 0.02 / 16 + depth * (0.35 + 0.65 * rise) * here;
            // Turn the strip's corners about the table's centre and take their bounds (quarter turns keep it a box).
            double[] xs = new double[4], zs = new double[4];
            double[][] c = {{x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}};
            for (int k = 0; k < 4; k++) {
                xs[k] = c[k][0] * cos + c[k][1] * sin;
                zs[k] = -c[k][0] * sin + c[k][1] * cos;
            }
            double ax = Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])), bx = Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3]));
            double az = Math.min(Math.min(zs[0], zs[1]), Math.min(zs[2], zs[3])), bz = Math.max(Math.max(zs[0], zs[1]), Math.max(zs[2], zs[3]));
            box(ink, s, tb.getX() + 0.5 + ax, tb.getY() + CUT_FLOOR, tb.getZ() + 0.5 + az, tb.getX() + 0.5 + bx, tb.getY() + top,
                    tb.getZ() + 0.5 + bz, rgb, bright, d -> d == Direction.UP);
        }
    }

    /** A box, its faces textured by where they lie in the block (as a block model's are), so thin strips aren't smeared. */
    private static void box(Ink ink, TextureAtlasSprite s, double x0, double y0, double z0, double x1, double y1, double z1, int rgb, int bright,
                            java.util.function.Predicate<Direction> show) {
        float a = (float) x0, b = (float) y0, c = (float) z0, d = (float) x1, e = (float) y1, f = (float) z1;
        double bx = Math.floor(x0 + 1e-6), by = Math.floor(y0 + 1e-6), bz = Math.floor(z0 + 1e-6);
        float ux0 = (float) Math.max(0, x0 - bx), ux1 = (float) Math.min(1, x1 - bx), uz0 = (float) Math.max(0, z0 - bz), uz1 = (float) Math.min(1, z1 - bz);
        float vy0 = (float) Math.max(0, 1 - (y1 - by)), vy1 = (float) Math.min(1, 1 - (y0 - by));
        if (show.test(Direction.UP)) face(ink, s, a, e, c, a, e, f, d, e, f, d, e, c, ux0, uz0, ux1, uz1, rgb, bright, 0, 1, 0, true);
        if (show.test(Direction.DOWN)) face(ink, s, a, b, f, a, b, c, d, b, c, d, b, f, ux0, uz0, ux1, uz1, rgb, bright, 0, -1, 0, true);
        if (show.test(Direction.NORTH)) face(ink, s, d, e, c, d, b, c, a, b, c, a, e, c, ux0, vy0, ux1, vy1, rgb, bright, 0, 0, -1);
        if (show.test(Direction.SOUTH)) face(ink, s, a, e, f, a, b, f, d, b, f, d, e, f, ux0, vy0, ux1, vy1, rgb, bright, 0, 0, 1);
        if (show.test(Direction.WEST)) face(ink, s, a, e, c, a, b, c, a, b, f, a, e, f, uz0, vy0, uz1, vy1, rgb, bright, -1, 0, 0);
        if (show.test(Direction.EAST)) face(ink, s, d, e, f, d, b, f, d, b, c, d, e, c, uz0, vy0, uz1, vy1, rgb, bright, 1, 0, 0);
    }

    /**
     * A quad given top-left, bottom-left, bottom-right, top-right (as seen from its front), textured u0..u1 left to right
     * and v0..v1 top to bottom.
     */
    private static void face(Ink ink, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float u0, float v0, float u1, float v1, int rgb, int bright, float nx, float ny, float nz) {
        int r = ((rgb >> 16) & 0xFF) * bright / 255, g = ((rgb >> 8) & 0xFF) * bright / 255, b = (rgb & 0xFF) * bright / 255;
        vert(ink, s, x0, y0, z0, u0, v0, r, g, b, nx, ny, nz);
        vert(ink, s, x1, y1, z1, u0, v1, r, g, b, nx, ny, nz);
        vert(ink, s, x2, y2, z2, u1, v1, r, g, b, nx, ny, nz);
        vert(ink, s, x3, y3, z3, u1, v0, r, g, b, nx, ny, nz);
    }

    /**
     * A flat quad over (x, z) corners listed (x0,z0) (x0,z1) (x1,z1) (x1,z0). With {@code vAlongZ} the texture's v runs
     * with z (from v0 at z0 to v1 at z1) and u with x; without, u runs with z and v with x.
     */
    private static void face(Ink ink, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float u0, float v0, float u1, float v1, int rgb, int bright, float nx, float ny, float nz,
                             boolean vAlongZ) {
        int r = ((rgb >> 16) & 0xFF) * bright / 255, g = ((rgb >> 8) & 0xFF) * bright / 255, b = (rgb & 0xFF) * bright / 255;
        if (vAlongZ) {
            vert(ink, s, x0, y0, z0, u0, v0, r, g, b, nx, ny, nz);
            vert(ink, s, x1, y1, z1, u0, v1, r, g, b, nx, ny, nz);
            vert(ink, s, x2, y2, z2, u1, v1, r, g, b, nx, ny, nz);
            vert(ink, s, x3, y3, z3, u1, v0, r, g, b, nx, ny, nz);
        } else {
            vert(ink, s, x0, y0, z0, u0, v0, r, g, b, nx, ny, nz);
            vert(ink, s, x1, y1, z1, u1, v0, r, g, b, nx, ny, nz);
            vert(ink, s, x2, y2, z2, u1, v1, r, g, b, nx, ny, nz);
            vert(ink, s, x3, y3, z3, u0, v1, r, g, b, nx, ny, nz);
        }
    }

    private static void vert(Ink ink, TextureAtlasSprite s, float x, float y, float z, float u, float v, int r, int g, int b, float nx, float ny, float nz) {
        ink.vc.vertex(ink.m, x, y, z).color(r, g, b, 255).uv(s.getU(u * 16), s.getV(v * 16)).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(ink.n, nx, ny, nz).endVertex();
    }

    // ---- Colour ----

    /**
     * rf779: a melt's hot colour: molten metal glows, so a grey metal (iron, silver) pours incandescent orange; a coloured
     * one (gold, copper, an essence's rank colour) keeps its hue, brightened. The texture's greys shade it.
     */
    static int hot(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float sat = max == 0 ? 0 : (max - min) / (float) max;
        // The metal's hue at full brightness, a little more saturated.
        float k = max == 0 ? 1 : 255f / max;
        int mr = Math.min(255, (int) (r * k)), mg = Math.min(255, (int) (g * k)), mb = Math.min(255, (int) (b * k));
        int metal = mix(0xFFFFFF, (mr << 16) | (mg << 8) | mb, Math.min(1, 0.4f + sat * 1.2f));
        float w = Math.max(0.12f, Math.min(0.8f, sat * 1.5f));
        return mix(0xFF8A2C, metal, w);
    }

    /** The metal set and cool: its own colour, darkened. */
    static int cold(int rgb) {
        return mix(rgb, 0x2A2626, 0.45f);
    }

    private static int mix(int a, int b, float k) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - k) + ((b >> 16) & 0xFF) * k);
        int g = (int) (((a >> 8) & 0xFF) * (1 - k) + ((b >> 8) & 0xFF) * k);
        int bl = (int) ((a & 0xFF) * (1 - k) + (b & 0xFF) * k);
        return (r << 16) | (g << 8) | bl;
    }
}
