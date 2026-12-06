package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.client.vfx.Rubble;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Grooves;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.rune.WorksTerrain;
import com.jams.relicforge.client.vfx.Heave;
import com.jams.relicforge.network.ArrayFxPacket;
import com.jams.relicforge.network.InscriptionSyncPacket;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.model.data.ModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Carved faces as the client knows them (rf90), and their grooves. A rune is cut into the stone, not
 * painted on it: each line is the block's own texture sunk dark, with a shadowed upper wall and a lit
 * lower lip, so it takes the world's light like the block does. The charge lies in the grooves as the
 * focus's colour, filling them in the order they were cut and draining back as it's spent. Newly cut
 * lines throw chips of the block off the face.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientInscriptions {
    private ClientInscriptions() {}

    /** {@code works}: its Runeworks role (core.rune.works.Works.Role#code, 0 for none); {@code size}: its module's, when formed. */
    record Face(BlockPos pos, Direction dir, List<Stroke> strokes, float fill, int color, boolean hidden, int owner, boolean turret, byte works,
                int size, net.minecraft.world.phys.AABB muffle) {
        Face(BlockPos pos, Direction dir, List<Stroke> strokes, float fill, int color, boolean hidden, int owner, boolean turret, byte works, int size) {
            this(pos, dir, strokes, fill, color, hidden, owner, turret, works, size, null);
        }
    }

    private static final Map<Long, Map<Long, EnumMap<Direction, Face>>> CHUNKS = new HashMap<>();
    private static final double RANGE = 48;
    /** Half the groove's width, and its walls', in blocks. */
    static final double HALF = 0.021, WALL = 0.009;
    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static final RenderType FILL = RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE);
    private static final Random RANDOM = new Random();

    public static void receive(InscriptionSyncPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (msg.full()) {
            CHUNKS.remove(msg.chunk());
            ClientWrits.unload(msg.chunk());
        }
        Map<Long, EnumMap<Direction, Face>> chunk = CHUNKS.computeIfAbsent(msg.chunk(), k -> new HashMap<>());
        for (InscriptionSyncPacket.Entry e : msg.entries()) {
            BlockPos pos = BlockPos.of(e.pos());
            Direction dir = Direction.from3DDataValue(e.face());
            List<Stroke> strokes = new ArrayList<>();
            if (!e.strokes().isEmpty()) {
                for (String s : e.strokes().split("\\|")) {
                    Stroke st = Stroke.decode(s);
                    if (st != null) strokes.add(st);
                }
            }
            ClientWrits.receive(level, msg.chunk(), pos, dir, e.writ(), !msg.full());
            EnumMap<Direction, Face> faces = chunk.computeIfAbsent(e.pos(), k -> new EnumMap<>(Direction.class));
            Face old = faces.get(dir);
            int had = old == null ? 0 : old.strokes().size();
            if (!msg.full()) {
                if (strokes.size() > had) chips(level, pos, dir, strokes.subList(had, strokes.size()), 3);
                else if (strokes.size() < had && old != null) chips(level, pos, dir, old.strokes().subList(strokes.size(), had), 1);
            }
            if (!msg.full() && e.turret() && (old == null || !old.turret())) ClientTurrets.rise(e.pos());
            // rf355: a module forming or breaking in view lights or gutters its frame's inscriptions.
            if (!msg.full() && e.works() == Works.Role.MODULE.code()) {
                int was = old == null ? 0 : old.size();
                if (was == 0 && e.size() > 0) ClientWorksFrames.formed(pos, dir);
                else if (was > 0 && e.size() == 0) ClientWorksFrames.broke(pos, dir);
            }
            if (strokes.isEmpty() && e.color() == 0) faces.remove(dir);
            else faces.put(dir, new Face(pos, dir, strokes, e.fill(), e.color(), e.hidden(), e.owner(), e.turret(), e.works(), e.size(),
                    e.muffled() ? new net.minecraft.world.phys.AABB(BlockPos.of(e.muffleFrom()), BlockPos.of(e.muffleTo()).offset(1, 1, 1)).inflate(0.5) : null));
            if (faces.isEmpty()) chunk.remove(e.pos());
        }
        if (chunk.isEmpty()) CHUNKS.remove(msg.chunk());
        muffles = null;
    }

    /** The boxes of the modules whose keystones carry a Muffle rune, gathered again after faces change (null: stale). */
    private static List<net.minecraft.world.phys.AABB> muffles;

    /** Whether a sound at (x, y, z) comes from a module whose keystone carries a Muffle rune. */
    public static boolean muffled(double x, double y, double z) {
        if (muffles == null) {
            List<net.minecraft.world.phys.AABB> out = new ArrayList<>();
            for (Map<Long, EnumMap<Direction, Face>> c : CHUNKS.values())
                for (EnumMap<Direction, Face> faces : c.values())
                    for (Face f : faces.values()) if (f.muffle() != null) out.add(f.muffle());
            muffles = out;
        }
        for (net.minecraft.world.phys.AABB box : muffles) if (box.contains(x, y, z)) return true;
        return false;
    }

    /** Every turret face known (rf94). */
    static List<Face> turrets() {
        List<Face> out = new ArrayList<>();
        for (Map<Long, EnumMap<Direction, Face>> c : CHUNKS.values()) {
            for (EnumMap<Direction, Face> faces : c.values()) {
                Face f = faces.get(Direction.UP);
                if (f != null && f.turret()) out.add(f);
            }
        }
        return out;
    }

    /** Every formed module keystone known (Runeworks: its moving part is drawn by ClientWorks). */
    static List<Face> modules() {
        List<Face> out = new ArrayList<>();
        byte module = Works.Role.MODULE.code();
        for (Map<Long, EnumMap<Direction, Face>> c : CHUNKS.values()) {
            for (EnumMap<Direction, Face> faces : c.values()) {
                for (Face f : faces.values()) if (f.works() == module && f.size() > 0) out.add(f);
            }
        }
        return out;
    }

    /** Every module keystone known that hasn't formed (rf391: an awl shows the shape it could complete). */
    static List<Face> unformedModules() {
        List<Face> out = new ArrayList<>();
        byte module = Works.Role.MODULE.code();
        for (Map<Long, EnumMap<Direction, Face>> c : CHUNKS.values()) {
            for (EnumMap<Direction, Face> faces : c.values()) {
                for (Face f : faces.values()) if (f.works() == module && f.size() == 0) out.add(f);
            }
        }
        return out;
    }

    /** The face known at {@code pos, dir}, or null. */
    static Face face(BlockPos pos, Direction dir) {
        Map<Long, EnumMap<Direction, Face>> chunk = CHUNKS.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Face> faces = chunk == null ? null : chunk.get(pos.asLong());
        return faces == null ? null : faces.get(dir);
    }

    // --- Runeworks grooves ---------------------------------------------------------------------------

    /**
     * The lines cut into a face, as (u0, v0, u1, v1) on the face: its runes' strokes and, for a groove or a port, a
     * line from the middle to each edge where it joins the next groove (a Channel's to Channels and ports, a Trough's to
     * Troughs and ports, a Conduit's to Conduits), so a run reads as one cut.
     */
    private static List<double[]> segments(ClientLevel level, Face f) {
        List<double[]> out = new ArrayList<>();
        Works.Role role = Works.Role.byCode(f.works());
        if (role == null || role == Works.Role.MODULE || role.port()) strokes(f, out);
        if (role == null || role == Works.Role.MODULE) return out;
        if (role.port() && f.size() > 0) numeral(f.size(), out);
        boolean conduit = role == Works.Role.CONDUIT;
        // Troughs join troughs and ports, as channels do; a port joins both kinds of groove.
        Works.Role groove = role == Works.Role.TROUGH ? Works.Role.TROUGH : Works.Role.CHANNEL;
        java.util.function.Predicate<Cell.Face> joins = c -> {
            Face o = face(WorksTerrain.pos(c.cell()), WorksTerrain.dir(c.side()));
            Works.Role r = o == null ? null : Works.Role.byCode(o.works());
            if (r == null) return false;
            if (conduit) return r == Works.Role.CONDUIT;
            // As the server routes: Outflow, then Channels, then an Intake (an Outflow beside an Intake joins it too).
            if (r == groove || role.port() && r == Works.Role.TROUGH) return true;
            if (role == Works.Role.CHANNEL || role == Works.Role.TROUGH) return r.port();
            boolean sends = role == Works.Role.OUTFLOW || role == Works.Role.GATHER, sent = r == Works.Role.OUTFLOW || r == Works.Role.GATHER;
            return (sends && r == Works.Role.INTAKE) || (role == Works.Role.INTAKE && sent);
        };
        Cell.Face me = WorksTerrain.face(f.pos(), f.dir());
        WorksTerrain terrain = new WorksTerrain(level);
        int joined = 0;
        for (Side edge : me.side().across()) {
            if (Grooves.link(me, edge, joins, terrain) == null) continue;
            double[] e = edgeUv(f.dir(), edge);
            out.add(new double[] {0.5, 0.5, e[0], e[1]});
            joined++;
        }
        // rf355: a joined groove is cut as its run alone; its rune, drawn whichever way it was carved, used to cross
        // the run (a cross-bar on every block of a wall channel). A groove on its own still shows its rune.
        if (!role.port() && joined == 0) strokes(f, out);
        return out;
    }

    /** A port's numeral (writ language), cut in the face's lower corner: a square cartouche round 1 to 4 strokes. */
    private static void numeral(int n, List<double[]> out) {
        double u0 = 0.72, v0 = 0.72, u1 = 0.92, v1 = 0.92;
        out.add(new double[] {u0, v0, u1, v0});
        out.add(new double[] {u1, v0, u1, v1});
        out.add(new double[] {u1, v1, u0, v1});
        out.add(new double[] {u0, v1, u0, v0});
        double step = (u1 - u0) / (n + 1);
        for (int i = 1; i <= n; i++) out.add(new double[] {u0 + i * step, v0 + 0.04, u0 + i * step, v1 - 0.04});
    }

    private static void strokes(Face f, List<double[]> out) {
        for (Stroke s : f.strokes()) {
            for (int i = 0; i + 1 < s.points().size(); i++) {
                double[] a = Slate.uv(s.points().get(i)), b = Slate.uv(s.points().get(i + 1));
                out.add(new double[] {a[0], a[1], b[0], b[1]});
            }
        }
    }

    private static final Map<Long, double[]> EDGE_UV = new HashMap<>();

    /** Where on face {@code dir} the middle of its edge toward {@code edge} lies, as (u, v). */
    static double[] edgeUv(Direction dir, Side edge) {
        return EDGE_UV.computeIfAbsent((long) dir.ordinal() * 6 + edge.ordinal(), k -> {
            double[] c = Slate.point(dir.getName(), 0.5, 0.5);
            double[] want = {c[0] + edge.dx * 0.5, c[1] + edge.dy * 0.5, c[2] + edge.dz * 0.5};
            double[] best = null;
            double bestD = Double.MAX_VALUE;
            for (double[] uv : new double[][] {{0.5, 0}, {0.5, 1}, {0, 0.5}, {1, 0.5}}) {
                double[] p = Slate.point(dir.getName(), uv[0], uv[1]);
                double d = (p[0] - want[0]) * (p[0] - want[0]) + (p[1] - want[1]) * (p[1] - want[1]) + (p[2] - want[2]) * (p[2] - want[2]);
                if (d < bestD) {
                    bestD = d;
                    best = uv;
                }
            }
            return best;
        });
    }

    // --- firing (rf92) -------------------------------------------------------------------------------

    /** Faces jolting out after firing (pos * 6 + face), and when they fired. */
    private static final Map<Long, Long> JOLTS = new HashMap<>();
    private static final float JOLT_TICKS = 9, JOLT = 0.2f;
    /** Hidden faces that just fired (pos * 6 + face), and when; they show for {@link #REVEAL_TICKS}. */
    private static final Map<Long, Long> REVEALED = new HashMap<>();
    private static final long REVEAL_TICKS = 100;

    private static long key(BlockPos pos, Direction dir) {
        return pos.asLong() * 6 + dir.ordinal();
    }

    /** An array fired: its block jolts out of its wall and settles, and its grooves spit grit. */
    public static void fired(ArrayFxPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockPos pos = BlockPos.of(msg.pos());
        Direction dir = Direction.from3DDataValue(msg.face());
        BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, pos);
        if (state.isAir()) return;
        Map<Long, EnumMap<Direction, Face>> chunk = CHUNKS.get(ChunkPos.asLong(pos));
        EnumMap<Direction, Face> faces = chunk == null ? null : chunk.get(pos.asLong());
        Face f = faces == null ? null : faces.get(dir);
        if (f != null && f.turret()) {
            ClientTurrets.recoil(msg.pos());
            return;
        }
        JOLTS.put(key(pos, dir), level.getGameTime());
        // A hidden array gives itself away as it fires: its grooves show for a few seconds (rf148).
        REVEALED.put(key(pos, dir), level.getGameTime());
        if (f != null && !f.hidden()) chips(level, pos, dir, f.strokes(), 1);
        Vec3 c = Vec3.atCenterOf(pos).add(dir.getStepX() * 0.55, dir.getStepY() * 0.55, dir.getStepZ() * 0.55);
        for (int i = 0; i < 10; i++) {
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), c.x + (RANDOM.nextDouble() - 0.5) * 0.8,
                    c.y + (RANDOM.nextDouble() - 0.5) * 0.8, c.z + (RANDOM.nextDouble() - 0.5) * 0.8,
                    dir.getStepX() * 0.1, 0.05 + dir.getStepY() * 0.1, dir.getStepZ() * 0.1);
        }
        if (dir == Direction.UP) Heave.start(level, Vec3.atCenterOf(pos).add(0, 0.5, 0), 2.4f, 0.14f);
        level.playLocalSound(pos, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 1f, 0.6f, false);
    }

    private static boolean revealed(ClientLevel level, long key) {
        Long at = REVEALED.get(key);
        if (at == null) return false;
        if (level.getGameTime() - at <= REVEAL_TICKS && level.getGameTime() >= at) return true;
        REVEALED.remove(key);
        return false;
    }

    /** How far the face stands out of its block now (0 when still). */
    private static float jolt(long key, float now) {
        Long born = JOLTS.get(key);
        if (born == null) return 0;
        float age = now - born;
        if (age > JOLT_TICKS || age < 0) {
            JOLTS.remove(key);
            return 0;
        }
        // Out fast, back slower with a small bounce.
        float t = age / JOLT_TICKS;
        return JOLT * (float) (Math.sin(Math.PI * Math.min(1, t * 1.6)) * (t < 0.625 ? 1 : 0)
                + (t >= 0.625 ? 0.18 * Math.sin(Math.PI * (t - 0.625) / 0.375) : 0));
    }

    /** The jolting block itself: a copy drawn pushed out along the face (the real one never moves). */
    private static void joltBlock(ClientLevel level, PoseStack stack, MultiBufferSource.BufferSource buffers, Vec3 cam, BlockPos pos,
                                  Direction dir, float out, java.util.Set<RenderType> used) {
        BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, pos);
        if (state.getRenderShape() != RenderShape.MODEL) return;
        BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
        stack.pushPose();
        stack.translate(pos.getX() - cam.x + 0.5 + dir.getStepX() * out, pos.getY() - cam.y + 0.5 + dir.getStepY() * out,
                pos.getZ() - cam.z + 0.5 + dir.getStepZ() * out);
        // A hair larger across, so its sides don't flicker against the real block's.
        float a = 1.004f;
        stack.scale(dir.getStepX() != 0 ? 1 : a, dir.getStepY() != 0 ? 1 : a, dir.getStepZ() != 0 ? 1 : a);
        stack.translate(-0.5, -0.5, -0.5);
        BakedModel model = blocks.getBlockModel(state);
        RandomSource random = RandomSource.create(state.getSeed(pos));
        for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
            RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
            used.add(type);
            blocks.renderBatched(state, pos, level, stack, buffers.getBuffer(type), false, random, ModelData.EMPTY, chunkType);
        }
        stack.popPose();
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        CHUNKS.remove(event.getChunk().getPos().toLong());
        muffles = null;
        ClientWrits.unload(event.getChunk().getPos().toLong());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            CHUNKS.clear();
            MESHES.clear();
            muffles = null;
            ClientWrits.clear();
            JOLTS.clear();
            REVEALED.clear();
        }
    }

    /** Where face point {@code u, v} lies in the world, lifted {@code lift} off the face. */
    static Vec3 at(Face f, double u, double v, double lift) {
        double[] p = Slate.point(f.dir().getName(), u, v);
        return new Vec3(f.pos().getX() + p[0] + f.dir().getStepX() * lift, f.pos().getY() + p[1] + f.dir().getStepY() * lift,
                f.pos().getZ() + p[2] + f.dir().getStepZ() * lift);
    }

    /** Chips of the block flicked off along {@code strokes} (more for a cut, fewer for a scrape). */
    private static void chips(ClientLevel level, BlockPos pos, Direction dir, List<Stroke> strokes, int perSegment) {
        BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, pos);
        if (state.isAir()) return;
        Face f = new Face(pos, dir, strokes, 0, 0, false, 0, false, (byte) 0, 0);
        int budget = 48;
        for (Stroke s : strokes) {
            for (int i = 0; i + 1 < s.points().size() && budget > 0; i++) {
                double[] a = Slate.uv(s.points().get(i)), b = Slate.uv(s.points().get(i + 1));
                for (int k = 0; k < perSegment && budget-- > 0; k++) {
                    double t = RANDOM.nextDouble();
                    Vec3 p = at(f, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, 0.04);
                    Vec3 out = new Vec3(dir.getStepX(), dir.getStepY(), dir.getStepZ());
                    Vec3 vel = out.scale(0.06 + RANDOM.nextDouble() * 0.08)
                            .add((RANDOM.nextDouble() - 0.5) * 0.12, 0.04 + RANDOM.nextDouble() * 0.06, (RANDOM.nextDouble() - 0.5) * 0.12);
                    Rubble.throwChunk(level, state, pos, p, vel, 0.035f + RANDOM.nextFloat() * 0.035f, 10 + RANDOM.nextInt(20));
                    level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), p.x, p.y, p.z, vel.x, vel.y, vel.z);
                }
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || CHUNKS.isEmpty()) return;
        // Oculus runs the block stages again for its shadow pass, in the shadow's pose: drawn there, the cuts
        // could land out in the air in the next frame (rf359).
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose last = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        float now = level.getGameTime() + event.getPartialTick();
        if (!JOLTS.isEmpty()) {
            java.util.Set<RenderType> used = new java.util.HashSet<>();
            for (Long k : List.copyOf(JOLTS.keySet())) {
                float out = jolt(k, now);
                if (out > 0.005f) joltBlock(level, event.getPoseStack(), buffers, cam, BlockPos.of(Math.floorDiv(k, 6)),
                        Direction.values()[(int) Math.floorMod(k, 6L)], out, used);
            }
            for (RenderType t : used) buffers.endBatch(t);
        }
        VertexConsumer blocks = buffers.getBuffer(BLOCKS);
        List<Face> filled = new ArrayList<>(), fills = new ArrayList<>();
        Map<Face, Float> outs = new HashMap<>();
        Map<Face, Mesh> keep = new java.util.IdentityHashMap<>();
        int camChunkX = ((int) Math.floor(cam.x)) >> 4, camChunkZ = ((int) Math.floor(cam.z)) >> 4, reach = (int) (RANGE / 16) + 1;
        for (Map.Entry<Long, Map<Long, EnumMap<Direction, Face>>> c : CHUNKS.entrySet()) {
            if (Math.abs(ChunkPos.getX(c.getKey()) - camChunkX) > reach || Math.abs(ChunkPos.getZ(c.getKey()) - camChunkZ) > reach) continue;
            for (EnumMap<Direction, Face> faces : c.getValue().values()) {
                for (Face f : faces.values()) {
                    if (f.strokes().isEmpty() || f.pos().distToCenterSqr(cam) > RANGE * RANGE) continue;
                    // A keystone under its own writ's seal shows the seal alone (ClientWrits draws it).
                    if (f.works() == Works.Role.MODULE.code() && ClientWrits.covers(f.pos(), f.dir())) continue;
                    // A hidden array shows only to whoever cut it.
                    if (f.hidden() && (mc.player == null || mc.player.getUUID().hashCode() != f.owner())
                            && !com.jams.relicforge.client.form.ClientTruesight.sees(Vec3.atCenterOf(f.pos()))
                            && !revealed(level, key(f.pos(), f.dir()))) continue;
                    BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, f.pos());
                    if (state.isAir()) continue;
                    // Faces turned away can't be seen.
                    Vec3 n = new Vec3(f.dir().getStepX(), f.dir().getStepY(), f.dir().getStepZ());
                    Vec3 toCam = cam.subtract(at(f, 0.5, 0.5, 0));
                    if (toCam.dot(n) <= 0) continue;
                    TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
                    int light = LevelRenderer.getLightColor(level, f.pos().relative(f.dir()));
                    float out = JOLTS.isEmpty() ? 0 : jolt(key(f.pos(), f.dir()), now);
                    if (out > 0) outs.put(f, out);
                    double dist = Math.sqrt(toCam.lengthSqr());
                    // A plain array (no works run to join, not shaken): its cut is built once and drawn from the cache
                    // (rf700: the Research Floor's thousands of House carvings were rebuilt and reallocated every frame).
                    if (out <= 0 && f.works() == 0) {
                        Mesh mesh = mesh(level, f, state, sprite, dist);
                        keep.put(f, mesh);
                        mesh.draw(blocks, mesh.groove, last, cam, f, light);
                        if (mesh.fill != null) fills.add(f);
                        continue;
                    }
                    List<double[]> segs = segments(level, f);
                    SEGMENTS.put(f, segs);
                    grooves(blocks, last, cam, f, segs, sprite, light, lift(dist) + out, step(dist));
                    if (f.fill() > 0.001 && f.color() != 0) filled.add(f);
                }
            }
        }
        buffers.endBatch(BLOCKS);
        MESHES.clear();
        MESHES.putAll(keep);
        if (filled.isEmpty() && fills.isEmpty()) {
            SEGMENTS.clear();
            return;
        }
        VertexConsumer fill = buffers.getBuffer(FILL);
        for (Face f : fills) {
            Mesh mesh = MESHES.get(f);
            mesh.draw(fill, mesh.fill, last, cam, f, LevelRenderer.getLightColor(level, f.pos().relative(f.dir())));
        }
        for (Face f : filled) {
            Vec3 toCam = cam.subtract(at(f, 0.5, 0.5, 0));
            double dist = Math.sqrt(toCam.lengthSqr());
            // Above the groove's three layers.
            fillGrooves(fill, last, cam, f, SEGMENTS.getOrDefault(f, List.of()), LevelRenderer.getLightColor(level, f.pos().relative(f.dir())),
                    lift(dist) + 3 * step(dist) + outs.getOrDefault(f, 0f), step(dist));
        }
        buffers.endBatch(FILL);
        SEGMENTS.clear();
    }

    // --- cuts drawn outside the world (rf790) ----------------------------------------------------------

    /**
     * rf790: a carved face drawn somewhere other than the level (a Ponder scene, in its own block space): the block at
     * {@code pos} cut with {@code strokes}, as far as {@code drawn} (0-1) of their length (a rune being carved), its grooves
     * {@code fill} full of {@code color}. The same grooves the world draws, seen from about {@code dist} blocks.
     */
    public static void drawCut(net.minecraft.client.renderer.MultiBufferSource buffers, PoseStack.Pose pose, BlockPos pos, Direction dir,
                               List<Stroke> strokes, double drawn, float fill, int color, BlockState state, int light, double dist) {
        if (strokes.isEmpty() || drawn <= 0) return;
        Face f = new Face(pos, dir, strokes, fill, color & 0xFFFFFF, false, 0, false, (byte) 0, 0);
        List<double[]> all = new ArrayList<>();
        strokes(f, all);
        drawLines(buffers, pose, pos, dir, all, drawn, fill, color, state, light, dist);
    }

    /**
     * rf792: lines cut into a face (u0, v0, u1, v1 on it: a groove's run to the edges it joins), drawn somewhere other
     * than the level as {@link #drawCut} draws runes: as far as {@code drawn} (0-1) of their length, {@code fill} full.
     */
    public static void drawLines(net.minecraft.client.renderer.MultiBufferSource buffers, PoseStack.Pose pose, BlockPos pos, Direction dir,
                                 List<double[]> all, double drawn, float fill, int color, BlockState state, int light, double dist) {
        if (all.isEmpty() || drawn <= 0) return;
        Face f = new Face(pos, dir, List.of(), fill, color & 0xFFFFFF, false, 0, false, (byte) 0, 0);
        double total = 0;
        for (double[] seg : all) total += Math.hypot(seg[2] - seg[0], seg[3] - seg[1]);
        double left = total * Math.min(1, drawn);
        List<double[]> segs = new ArrayList<>();
        for (double[] seg : all) {
            if (left <= 1e-6) break;
            double len = Math.hypot(seg[2] - seg[0], seg[3] - seg[1]);
            double t = len < 1e-9 ? 1 : Math.min(1, left / len);
            segs.add(new double[] {seg[0], seg[1], seg[0] + (seg[2] - seg[0]) * t, seg[1] + (seg[3] - seg[1]) * t});
            left -= len;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
        grooves(buffers.getBuffer(BLOCKS), pose, Vec3.ZERO, f, segs, sprite, light, lift(dist), step(dist));
        if (fill > 0.001f && (color & 0xFFFFFF) != 0)
            fillGrooves(buffers.getBuffer(FILL), pose, Vec3.ZERO, f, segs, light, lift(dist) + 3 * step(dist), step(dist));
    }

    // --- cached cuts (rf700) ----------------------------------------------------------------------------

    /** Each plain face's cut as last drawn: kept while it's drawn, rebuilt when it moves to another distance band. */
    private static final Map<Face, Mesh> MESHES = new java.util.IdentityHashMap<>();

    /** Past this, a cut is drawn as its floor alone (its two walls are under a pixel by then). */
    static final double NEAR = 20;

    /**
     * A face's cut as vertices relative to its block: x, y, z, u, v, and grey (or r, g, b) per vertex, the groove and the
     * fill apart; for the distance band it was built in (lift and step are set by distance so depth never ties).
     */
    static final class Mesh {
        int band;
        BlockState state;
        float[] groove, fill;

        void draw(VertexConsumer vc, float[] v, PoseStack.Pose pose, Vec3 cam, Face f, int light) {
            Matrix4f m = pose.pose();
            Matrix3f nm = pose.normal();
            float nx = f.dir().getStepX(), ny = f.dir().getStepY(), nz = f.dir().getStepZ();
            float ox = (float) (f.pos().getX() - cam.x), oy = (float) (f.pos().getY() - cam.y), oz = (float) (f.pos().getZ() - cam.z);
            for (int i = 0; i + 8 <= v.length; i += 8)
                vc.vertex(m, ox + v[i], oy + v[i + 1], oz + v[i + 2]).color((int) v[i + 5], (int) v[i + 6], (int) v[i + 7], 255).uv(v[i + 3], v[i + 4])
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, nx, ny, nz).endVertex();
        }
    }

    private static Mesh mesh(ClientLevel level, Face f, BlockState state, TextureAtlasSprite sprite, double dist) {
        int band = dist > NEAR ? 1000 + (int) (dist / 6) : (int) (dist / 3);
        Mesh m = MESHES.get(f);
        if (m != null && m.band == band && m.state == state) return m;
        m = new Mesh();
        m.band = band;
        m.state = state;
        double mid = dist > NEAR ? (band - 1000) * 6 + 3 : band * 3 + 1.5;
        List<double[]> segs = segments(level, f);
        PoseStack.Pose id = new PoseStack().last();
        Vec3 origin = Vec3.atLowerCornerOf(f.pos());
        Capture c = new Capture();
        if (dist > NEAR) grooveLayer(c, id, origin, f, segs, sprite, 0, lift(mid) + 2 * step(mid), 2);
        else grooves(c, id, origin, f, segs, sprite, 0, lift(mid), step(mid));
        m.groove = c.done();
        if (f.fill() > 0.001 && f.color() != 0) {
            Capture d = new Capture();
            fillGrooves(d, id, origin, f, segs, 0, lift(mid) + 3 * step(mid), step(mid));
            m.fill = d.done();
        }
        return m;
    }

    /** Takes down what's drawn into it (an identity pose: the positions come as given). */
    private static final class Capture implements VertexConsumer {
        private float[] v = new float[256];
        private int n, at;

        private void room() {
            if (n + 8 > v.length) v = java.util.Arrays.copyOf(v, v.length * 2);
        }

        float[] done() {
            return java.util.Arrays.copyOf(v, n);
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            room();
            at = n;
            v[n] = (float) x;
            v[n + 1] = (float) y;
            v[n + 2] = (float) z;
            n += 8;
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            v[at + 5] = r;
            v[at + 6] = g;
            v[at + 7] = b;
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float w) {
            v[at + 3] = u;
            v[at + 4] = w;
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int w) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int w) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {}

        @Override
        public void defaultColor(int r, int g, int b, int a) {}

        @Override
        public void unsetDefaultColor() {}
    }

    /** Each drawn face's lines this frame. */
    private static final Map<Face, List<double[]>> SEGMENTS = new java.util.IdentityHashMap<>();

    /** How far grooves sit off their face, and the gap between their layers: both grow with distance so depth never ties. */
    static double lift(double dist) {
        return 0.0015 + dist * 0.00012;
    }

    static double step(double dist) {
        return 0.0006 + dist * 0.00008;
    }

    /**
     * Each segment's floor and two walls overlap the next segment's at the joints, so the three are drawn as
     * layers a step apart (lit wall, shadowed wall, floor on top) rather than all on one plane, where the
     * overlaps flickered (rf158).
     */
    static void grooves(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Face f, List<double[]> segs, TextureAtlasSprite sprite,
                                int light, double lift, double step) {
        for (int layer = 0; layer < 3; layer++) grooveLayer(vc, pose, cam, f, segs, sprite, light, lift + layer * step, layer);
    }

    private static void grooveLayer(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Face f, List<double[]> segs, TextureAtlasSprite sprite,
                                    int light, double lift, int layer) {
        for (double[] seg : segs) {
            double[] a = {seg[0], seg[1]}, b = {seg[2], seg[3]};
            double du = b[0] - a[0], dv = b[1] - a[1], len = Math.hypot(du, dv);
            if (len < 1e-6) continue;
            du /= len;
            dv /= len;
            // Across the line; "down" is the side that faces the light from above.
            double pu = -dv, pv = du;
            if (pv < 0 || (pv == 0 && pu < 0)) {
                pu = -pu;
                pv = -pv;
            }
            double ext = HALF;
            double[] a0 = {a[0] - du * ext, a[1] - dv * ext}, b0 = {b[0] + du * ext, b[1] + dv * ext};
            switch (layer) {
                // The lower wall sloping up into the light, the upper one in deep shadow, the floor sunk dark.
                case 0 -> band(vc, pose, cam, f, sprite, light, lift, a0, b0, pu, pv, HALF, HALF + WALL, 0.78f);
                case 1 -> band(vc, pose, cam, f, sprite, light, lift, a0, b0, pu, pv, -HALF - WALL, -HALF, 0.26f);
                default -> band(vc, pose, cam, f, sprite, light, lift, a0, b0, pu, pv, -HALF, HALF, 0.42f);
            }
        }
    }

    /** A strip along a segment (a, b), from {@code w0} to {@code w1} across it, textured with the block's own face. */
    private static void band(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Face f, TextureAtlasSprite sprite, int light, double lift,
                             double[] a, double[] b, double pu, double pv, double w0, double w1, float shade) {
        double[][] uv = {
                {a[0] + pu * w0, a[1] + pv * w0}, {b[0] + pu * w0, b[1] + pv * w0},
                {b[0] + pu * w1, b[1] + pv * w1}, {a[0] + pu * w1, a[1] + pv * w1}};
        int c = (int) (shade * 255);
        quad(vc, pose, cam, f, uv, lift, c, c, c, light, sprite);
    }

    static void fillGrooves(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Face f, List<double[]> segs, int light, double lift,
                                    double step) {
        double total = 0;
        for (double[] seg : segs) total += Math.hypot(seg[2] - seg[0], seg[3] - seg[1]);
        double left = total * f.fill();
        int r = (f.color() >> 16) & 0xFF, g = (f.color() >> 8) & 0xFF, bl = f.color() & 0xFF;
        // Deep where it pools, paler along the middle where it catches the light.
        int dr = r * 3 / 5, dg = g * 3 / 5, db = bl * 3 / 5;
        int hr = Math.min(255, r + 40), hg = Math.min(255, g + 40), hb = Math.min(255, bl + 40);
        for (int i = 0; i < segs.size() && left > 0; i++) {
            double[] a = {segs.get(i)[0], segs.get(i)[1]}, b = {segs.get(i)[2], segs.get(i)[3]};
            double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (len < 1e-6) continue;
            double t = Math.min(1, left / len);
            left -= len;
            double du = (b[0] - a[0]) / len, dv = (b[1] - a[1]) / len, pu = -dv, pv = du;
            double ext = HALF * 0.7;
            double[] a0 = {a[0] - du * ext, a[1] - dv * ext}, b0 = {a[0] + (b[0] - a[0]) * t + du * ext * t, a[1] + (b[1] - a[1]) * t + dv * ext * t};
            double w = HALF * 0.78;
            quad(vc, pose, cam, f, new double[][] {
                    {a0[0] - pu * w, a0[1] - pv * w}, {b0[0] - pu * w, b0[1] - pv * w},
                    {b0[0] + pu * w, b0[1] + pv * w}, {a0[0] + pu * w, a0[1] + pv * w}}, lift, dr, dg, db, light, null);
            double h = HALF * 0.28;
            quad(vc, pose, cam, f, new double[][] {
                    {a0[0] - pu * h, a0[1] - pv * h}, {b0[0] - pu * h, b0[1] - pv * h},
                    {b0[0] + pu * h, b0[1] + pv * h}, {a0[0] + pu * h, a0[1] + pv * h}}, lift + step, hr, hg, hb, light, null);
        }
    }

    static void quad(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Face f, double[][] uv, double lift, int r, int g, int b,
                             int light, TextureAtlasSprite sprite) {
        Matrix4f m = pose.pose();
        Matrix3f nm = pose.normal();
        float nx = f.dir().getStepX(), ny = f.dir().getStepY(), nz = f.dir().getStepZ();
        for (double[] p : uv) {
            Vec3 w = at(f, p[0], p[1], lift).subtract(cam);
            float tu = sprite == null ? 0.5f : sprite.getU(Math.max(0, Math.min(16, p[0] * 16)));
            float tv = sprite == null ? 0.5f : sprite.getV(Math.max(0, Math.min(16, p[1] * 16)));
            vc.vertex(m, (float) w.x, (float) w.y, (float) w.z).color(r, g, b, 255).uv(tu, tv)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, nx, ny, nz).endVertex();
        }
    }
}
