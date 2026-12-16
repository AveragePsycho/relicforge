package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.dress.BloomFilmBlock;
import com.jams.relicforge.bloom.dress.GrowthBlock;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.dressing.FilmPattern;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The Bloom film's near detail (thread G v3, Jams V1 A): within {@link #RADIUS} blocks of the player the mould grows
 * raised specks (one- and two-pixel tufts standing off the deep middle of each patch, at the same texels the flat film
 * shows) and sheds slow drifting spores. Everything further off is the flat film alone. Off with the client setting
 * {@code bloomFilmDetail} (flat only).
 *
 * <p>The tufts are one static mesh round the player, rebuilt when they have moved two blocks or the film round them has
 * changed (checked every second, sections without film skipped), and drawn with the solid chunk shader, lit from the
 * film's own cell. Nothing is built per frame.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FilmDetail {
    private FilmDetail() {}

    static final int RADIUS = 12;
    static final int MAX_TUFTS = 24000;
    static final int CHECK_EVERY = 20;
    static final int MOTES_PER_TICK = 3;

    private static final ResourceLocation FIELD = new ResourceLocation(RelicForge.MODID, "bloom/film_field.bin");
    private static final ResourceLocation GROWTH = new ResourceLocation(RelicForge.MODID, "block/bloom/growth");
    private static final ResourceLocation GROWTH_ASHEN = new ResourceLocation(RelicForge.MODID, "block/bloom/growth_ashen");
    private static byte[] field;

    private static VertexBuffer mesh;
    private static BlockPos origin;
    private static BlockPos builtAt;
    private static long builtSignature;
    private static final List<long[]> cells = new ArrayList<>();   // film cells near the player: {pos, ashen 0/1}
    private static BufferBuilder builder;

    // ------------------------------------------------------------------------------------------ field

    static float field(int u, int v) {
        if (field == null) {
            field = new byte[256 * 256];
            try {
                var res = Minecraft.getInstance().getResourceManager().getResource(FIELD);
                if (res.isPresent()) try (InputStream in = res.get().open()) {
                    int n = 0, r;
                    while (n < field.length && (r = in.read(field, n, field.length - n)) > 0) n += r;
                }
            } catch (Exception e) {
                RelicForge.LOGGER.warn("Bloom film field unreadable: {}", e.toString());
            }
        }
        return (field[(v & 255) * 256 + (u & 255)] & 255) / 256f;
    }

    // ------------------------------------------------------------------------------------------ tick: rebuild, motes

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !ClientConfig.bloomFilmDetail()) {
            clear();
            return;
        }
        BlockPos at = mc.player.blockPosition();
        boolean moved = builtAt == null || builtAt.distManhattan(at) >= 2;
        if (moved || level.getGameTime() % CHECK_EVERY == 0) {
            long sig = signature(level, at);
            if (moved || sig != builtSignature) {
                build(level, at);
                builtSignature = sig;
            }
        }
        if (!cells.isEmpty() && !mc.isPaused()) motes(level, level.random);
    }

    /** A cheap fingerprint of the film round {@code at}: which film states sit where (only sections that hold film). */
    static long signature(ClientLevel level, BlockPos at) {
        long sig = 1;
        int found = 0;
        for (int sx = SectionPos.blockToSectionCoord(at.getX() - RADIUS); sx <= SectionPos.blockToSectionCoord(at.getX() + RADIUS); sx++)
            for (int sz = SectionPos.blockToSectionCoord(at.getZ() - RADIUS); sz <= SectionPos.blockToSectionCoord(at.getZ() + RADIUS); sz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, false);
                if (chunk == null) continue;
                for (int sy = SectionPos.blockToSectionCoord(at.getY() - RADIUS); sy <= SectionPos.blockToSectionCoord(at.getY() + RADIUS); sy++) {
                    int i = level.getSectionIndexFromSectionY(sy);
                    if (i < 0 || i >= chunk.getSectionsCount()) continue;
                    LevelChunkSection s = chunk.getSection(i);
                    if (s.hasOnlyAir() || !s.maybeHas(st -> st.getBlock() instanceof BloomFilmBlock)) continue;
                    for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                        BlockState st = s.getBlockState(x, y, z);
                        if (!(st.getBlock() instanceof BloomFilmBlock)) continue;
                        sig = sig * 31 + (((long) (sx * 16 + x) * 73856093L) ^ ((long) (sy * 16 + y) * 19349663L) ^ ((long) (sz * 16 + z) * 83492791L)) + st.hashCode();
                        found++;
                    }
                }
            }
        return sig * 31 + found;
    }

    static void clear() {
        if (mesh != null) {
            mesh.close();
            mesh = null;
        }
        cells.clear();
        builtAt = null;
        builtSignature = 0;
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) clear();
    }

    // ------------------------------------------------------------------------------------------ the mesh

    private static final float[] SHADE = {0.5f, 1.0f, 0.8f, 0.8f, 0.6f, 0.6f};   // by Direction 3D value

    static void build(ClientLevel level, BlockPos at) {
        cells.clear();
        if (builder == null) builder = new BufferBuilder(1 << 16);   // one for the whole game: its memory is never handed back
        if (builder.building()) builder.end().release();
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        var atlas = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite[] sprites = {atlas.getSprite(GROWTH), atlas.getSprite(GROWTH_ASHEN)};
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int tufts = 0;
        float[][] around = new float[3][3];
        outer:
        for (int dy = -RADIUS; dy <= RADIUS; dy++) for (int dx = -RADIUS; dx <= RADIUS; dx++) for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            if (dx * dx + dy * dy + dz * dz > RADIUS * RADIUS) continue;
            m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
            BlockState st = level.getBlockState(m);
            if (!(st.getBlock() instanceof BloomFilmBlock)) continue;
            boolean ashen = st.getValue(GrowthBlock.ASHEN);
            cells.add(new long[]{m.asLong(), ashen ? 1 : 0});
            int light = LevelRenderer.getLightColor(level, m);
            for (int f = 0; f < 6; f++) {
                Direction d = Direction.from3DDataValue(f);
                if (!st.getValue(MultifaceBlock.getFaceProperty(d))) continue;
                float[] c = corners(level, m, st, f, around);
                int[] cell = FilmPattern.cell(f, m.getX(), m.getY(), m.getZ());
                tufts += face(builder, m, at, f, c, cell, light, sprites[ashen ? 1 : 0], ashen);
                if (tufts >= MAX_TUFTS) break outer;
            }
        }
        if (mesh != null) {
            mesh.close();
            mesh = null;
        }
        BufferBuilder.RenderedBuffer r = builder.end();
        builtAt = at;
        origin = at;
        if (tufts == 0) {
            r.release();
            return;
        }
        mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
        mesh.bind();
        mesh.upload(r);
        VertexBuffer.unbind();
    }

    /** The face's corner thresholds, as {@link FilmModel} blends them. */
    static float[] corners(ClientLevel level, BlockPos pos, BlockState state, int f, float[][] around) {
        Direction d = Direction.from3DDataValue(f);
        int[] ax = FilmPattern.axes(f);
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();
        for (int db = -1; db <= 1; db++) for (int da = -1; da <= 1; da++) {
            int[] o = new int[3];
            o[ax[0]] += da;
            o[ax[1]] += db;
            n.set(pos.getX() + o[0], pos.getY() + o[1], pos.getZ() + o[2]);
            BlockState s = da == 0 && db == 0 ? state : level.getBlockState(n);
            around[db + 1][da + 1] = s.getBlock() instanceof BloomFilmBlock && s.getValue(MultifaceBlock.getFaceProperty(d))
                    ? FilmPattern.threshold(s.getValue(BloomFilmBlock.LEVEL))
                    : s.getBlock() instanceof GrowthBlock ? Float.NaN : FilmPattern.NONE;
        }
        float own = around[1][1];
        for (float[] row : around) for (int k = 0; k < 3; k++) if (Float.isNaN(row[k])) row[k] = own;
        return FilmPattern.corners(around);
    }

    /** How far each tuft's sides sit in from its pixel cell. */
    static final float INSET = 0.15f / 16f;

    /** The tufts on one face; returns how many. */
    static int face(BufferBuilder b, BlockPos pos, BlockPos origin, int f, float[] c, int[] cell, int light, TextureAtlasSprite sprite, boolean ashen) {
        Direction support = Direction.from3DDataValue(f);
        int[] ax = FilmPattern.axes(f);
        int n = support.getAxis().ordinal();
        boolean positive = support.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        float base = positive ? 1 - FilmModel.LIFT : FilmModel.LIFT;
        float out = positive ? -1 : 1;   // tufts stand away from the support
        int count = 0;
        for (int vb = 0; vb < 16; vb++) for (int ua = 0; ua < 16; ua++) {
            float fa = (ua + 0.5f) / 16, fb = (vb + 0.5f) / 16;
            float thr = (c[0] * (1 - fa) + c[1] * fa) * (1 - fb) + (c[2] * (1 - fa) + c[3] * fa) * fb;
            int u = cell[0] * 16 + ua, v = cell[1] * 16 + vb;
            int h = FilmPattern.tuft(thr, field(u, v), u, v);
            if (h == 0) continue;
            float[] lo = new float[3], hi = new float[3];
            // sides pulled in a little, so a tuft at a face's edge never shares a plane with a tuft or film quad on
            // the face round the corner (that was the shimmer Jams saw at inner corners)
            lo[ax[0]] = ua / 16f + INSET;
            hi[ax[0]] = (ua + 1) / 16f - INSET;
            lo[ax[1]] = vb / 16f + INSET;
            hi[ax[1]] = (vb + 1) / 16f - INSET;
            float top = base + out * h / 16f;
            lo[n] = Math.min(base, top);
            hi[n] = Math.max(base, top);
            boolean spot = FilmPattern.spot(u, v);
            // the growth texture's light mould (m3) or pale spot cell, sampled at its middle
            // half-texel centres: on a texel edge nearest filtering flips between the two neighbours pixel by pixel (shimmer)
            float su = spot ? 14.5f : 10.5f, sv = 2.5f;
            box(b, pos.getX() - origin.getX(), pos.getY() - origin.getY(), pos.getZ() - origin.getZ(), lo, hi, support,
                    sprite.getU(su), sprite.getV(sv), light);
            count++;
        }
        return count;
    }

    private static void box(BufferBuilder b, int ox, int oy, int oz, float[] lo, float[] hi, Direction support, float u, float v, int light) {
        for (Direction d : Direction.values()) {
            if (d == support) continue;   // the side against the film
            float s = SHADE[d.get3DDataValue()];
            int col = (int) (s * 255);
            float[][] q = quad(lo, hi, d);
            for (float[] p : q) {
                b.vertex(ox + p[0], oy + p[1], oz + p[2]).color(col, col, col, 255).uv(u, v).uv2(light)
                        .normal(d.getStepX(), d.getStepY(), d.getStepZ()).endVertex();
            }
        }
    }

    /** The four corners of a box's face, counter-clockwise seen from outside. */
    static float[][] quad(float[] lo, float[] hi, Direction d) {
        float x0 = lo[0], y0 = lo[1], z0 = lo[2], x1 = hi[0], y1 = hi[1], z1 = hi[2];
        return switch (d) {
            case DOWN -> new float[][]{{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}};
            case UP -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}};
            case NORTH -> new float[][]{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}};
            case SOUTH -> new float[][]{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}};
            case WEST -> new float[][]{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}};
            case EAST -> new float[][]{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}};
        };
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || mesh == null || origin == null) return;
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f mv = new Matrix4f(event.getPoseStack().last().pose());
        mv.translate((float) (origin.getX() - cam.x), (float) (origin.getY() - cam.y), (float) (origin.getZ() - cam.z));
        RenderType layer = RenderType.solid();
        layer.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0f, 0f, 0f);
            mesh.bind();
            mesh.drawWithShader(mv, event.getProjectionMatrix(), shader);
            VertexBuffer.unbind();
        }
        layer.clearRenderState();
    }

    // ------------------------------------------------------------------------------------------ motes

    private static final DustParticleOptions MOTE = new DustParticleOptions(new Vector3f(0.86f, 0.84f, 0.66f), 0.45f);
    private static final DustParticleOptions MOTE_ASHEN = new DustParticleOptions(new Vector3f(0.93f, 0.66f, 0.38f), 0.45f);

    /** A few spores a tick lift off film cells near the player and drift. */
    static void motes(ClientLevel level, RandomSource r) {
        for (int i = 0; i < MOTES_PER_TICK; i++) {
            long[] c = cells.get(r.nextInt(cells.size()));
            BlockPos p = BlockPos.of(c[0]);
            double x = p.getX() + r.nextDouble(), y = p.getY() + r.nextDouble() * 0.6, z = p.getZ() + r.nextDouble();
            level.addParticle(c[1] == 1 ? MOTE_ASHEN : MOTE, x, y, z, (r.nextDouble() - 0.5) * 0.01, 0.004 + r.nextDouble() * 0.01, (r.nextDouble() - 0.5) * 0.01);
        }
    }
}
