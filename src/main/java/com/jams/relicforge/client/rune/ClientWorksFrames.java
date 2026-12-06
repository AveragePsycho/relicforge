package com.jams.relicforge.client.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.FrameGlyphs;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.rune.WorksTerrain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Formed machines wear their inscriptions (Runeworks polish, rf355). Every open face of a formed module's frame blocks
 * is cut with {@link FrameGlyphs}' trim and sigil, the cuts burning in the module's colour: dim while it idles, nearly
 * dark when its keystone has no Mana, and bright while it works, a pulse running out from the keystone through the
 * frame each cycle. When a module forms, the cuts race out across the frame from its keystone with a chime; when it
 * breaks they gutter out in smoke. Runes stream into a working keystone. Client only, worked out from the frame
 * blocks the client sees (the shape is looked for again every few seconds).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientWorksFrames {
    private ClientWorksFrames() {}

    private static final double RANGE = 40;
    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    private static final RenderType FILL = RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE);
    private static final ResourceKeyHolder HALO = new ResourceKeyHolder();
    private static final int FULL_BRIGHT = 0xF000F0;
    /** Ticks a working module stays lit after its last cycle, and how often the shape is looked for again. */
    private static final float LIT = 30, RESHAPE = 80;
    /** How fast forming races out (ticks per block from the keystone) and how long each face takes to cut. */
    private static final float RACE = 2.5f, CUT = 10;
    private static final Random RANDOM = new Random();

    private record Glyph(ClientInscriptions.Face face, List<double[]> segs, double dist, List<double[]> trim) {
        /** P14b: under a writ the face keeps its trim and drops the sigil (the writ is that face's inscription). */
        List<double[]> shown() {
            return ClientWrits.lies(face.pos(), face.dir()) ? trim : segs;
        }
    }

    private static final class Machine {
        final BlockPos pos;
        final Direction dir;
        ModuleKind kind;
        int size = -1, tier;
        float shaped = -1e9f, formedAt = -1e9f;
        float fill;
        List<Glyph> glyphs = List.of();

        Machine(BlockPos pos, Direction dir) {
            this.pos = pos;
            this.dir = dir;
        }
    }

    private static final Map<Long, Machine> MACHINES = new HashMap<>();
    /** Keystones that formed while in view (from a change, not a chunk coming into view): they race and chime. */
    private static final Map<Long, Long> FORMING = new HashMap<>();
    /** A forming that hasn't been drawn this long (it formed out of view) is forgotten. */
    private static final long FORMING_FOR = 40;

    private static long key(BlockPos pos, Direction dir) {
        return pos.asLong() * 6 + dir.ordinal();
    }

    /** A keystone's module just formed (rf355: ClientInscriptions saw its size go from nothing). */
    static void formed(BlockPos pos, Direction dir) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) FORMING.put(key(pos, dir), level.getGameTime());
    }

    /** A keystone's module just broke: its cuts gutter out. */
    static void broke(BlockPos pos, Direction dir) {
        FORMING.remove(key(pos, dir));
        Machine m = MACHINES.remove(key(pos, dir));
        ClientLevel level = Minecraft.getInstance().level;
        if (m == null || level == null) return;
        int budget = 40;
        for (Glyph g : m.glyphs) {
            if (budget-- <= 0) break;
            Vec3 c = ClientInscriptions.at(g.face(), 0.5, 0.5, 0.05);
            level.addParticle(ParticleTypes.SMOKE, c.x, c.y, c.z, 0, 0.02, 0);
        }
        level.playLocalSound(pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3f, 0.7f, false);
    }

    // --- keeping up with the modules -----------------------------------------------------------------

    private static void refresh(ClientLevel level, Vec3 cam, float now) {
        Set<Long> seen = new HashSet<>();
        int rebuilds = 0;
        FORMING.values().removeIf(t -> now - t > FORMING_FOR);
        for (ClientInscriptions.Face f : ClientInscriptions.modules()) {
            long k = key(f.pos(), f.dir());
            // Kept a little past the range they're picked up at, so one at the edge isn't rebuilt every step.
            double reach = MACHINES.containsKey(k) ? RANGE + 8 : RANGE;
            if (f.pos().distToCenterSqr(cam) > reach * reach) continue;
            seen.add(k);
            Machine m = MACHINES.computeIfAbsent(k, x -> new Machine(f.pos(), f.dir()));
            m.fill = f.fill();
            boolean stale = m.size != f.size() || now - m.shaped > RESHAPE;
            if (stale && rebuilds < 3) {
                rebuilds++;
                boolean first = m.size < 0;
                build(level, m, f, now);
                if (FORMING.remove(k) != null) {
                    m.formedAt = now;
                    level.playLocalSound(m.pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 0.7f, false);
                    level.playLocalSound(m.pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.35f, 1.6f, false);
                } else if (first) {
                    m.formedAt = now - 1000; // already standing when it came into view
                }
            }
        }
        for (Iterator<Map.Entry<Long, Machine>> it = MACHINES.entrySet().iterator(); it.hasNext(); ) {
            if (!seen.contains(it.next().getKey())) it.remove();
        }
    }

    private static void build(ClientLevel level, Machine m, ClientInscriptions.Face f, float now) {
        m.size = f.size();
        m.shaped = now;
        m.kind = ModuleKind.byId(ClientWorks.kind(f));
        m.glyphs = List.of();
        if (m.kind == null) return;
        WorksTerrain terrain = new WorksTerrain(level);
        Shapes.Shape shape = Shapes.find(m.kind, terrain, WorksTerrain.cell(f.pos()), WorksTerrain.side(f.dir()));
        if (!shape.ok()) return;
        m.tier = shape.tier();
        Set<BlockPos> blocks = new HashSet<>(), inside = new HashSet<>();
        for (Cell c : shape.blocks()) blocks.add(WorksTerrain.pos(c));
        for (Cell c : shape.space()) inside.add(WorksTerrain.pos(c));
        blocks.add(f.pos());
        List<Glyph> out = new ArrayList<>();
        for (BlockPos b : blocks) {
            if (level.getBlockState(b).isAir()) continue;
            for (Direction d : Direction.values()) {
                // Faces looking into the machine's own hollow (a basin, a kiln's chamber) stay plain.
                if (inside.contains(b.relative(d)) || !open(level, blocks, b, d) || ClientInscriptions.face(b, d) != null) continue;
                Side side = WorksTerrain.side(d);
                boolean top = false, bottom = false, left = false, right = false;
                for (Side e : side.across()) {
                    BlockPos next = b.offset(e.dx, e.dy, e.dz);
                    // The machine's face ends here: the next block along isn't the machine's, or its face is covered.
                    if (blocks.contains(next) && open(level, blocks, next, d)) continue;
                    double[] uv = ClientInscriptions.edgeUv(d, e);
                    if (uv[1] == 0) top = true;
                    else if (uv[1] == 1) bottom = true;
                    else if (uv[0] == 0) left = true;
                    else right = true;
                }
                FrameGlyphs.Edges edges = new FrameGlyphs.Edges(top, bottom, left, right);
                List<double[]> segs = FrameGlyphs.face(key(b, d), edges, m.tier);
                ClientInscriptions.Face face = new ClientInscriptions.Face(b, d, List.of(), 0, 0, false, 0, false, (byte) 0, 0);
                out.add(new Glyph(face, segs, Math.sqrt(b.distSqr(f.pos())), FrameGlyphs.trimOnly(edges, m.tier)));
            }
        }
        out.sort((a, c) -> Double.compare(a.dist(), c.dist()));
        m.glyphs = out;
    }

    /** Face {@code d} of {@code b} shows: not against another of the machine's blocks, nor a solid block. */
    private static boolean open(ClientLevel level, Set<BlockPos> blocks, BlockPos b, Direction d) {
        BlockPos n = b.relative(d);
        if (blocks.contains(n)) return false;
        BlockState s = level.getBlockState(n);
        return !s.isSolidRender(level, n);
    }

    // --- how bright -----------------------------------------------------------------------------------

    /** How much of a face is cut yet (0 to 1) as forming races out across the frame. */
    private static float cut(Machine m, Glyph g, float now) {
        return Math.max(0, Math.min(1, (now - m.formedAt - (float) g.dist() * RACE) / CUT));
    }

    /** How bright a face's cuts burn now, 0 to about 1.3. */
    private static float glow(Machine m, Glyph g, float now) {
        float since = ClientWorks.sinceWorked(m.pos, m.dir, now);
        float b;
        if (m.fill < 0.01f) b = 0.1f; // no Mana: nearly dark
        else if (since < LIT) {
            // A pulse runs out from the keystone each cycle (a second apart), fading as it goes.
            double phase = now / 20.0 - g.dist() / 5.0;
            double wave = Math.pow(Math.max(0, Math.cos(phase * Math.PI * 2)), 6);
            b = 0.55f + 0.5f * (float) wave * (float) Math.max(0.35, 1 - g.dist() / 12.0);
            b *= Math.min(1, 1.5f - since / LIT);
            b = Math.max(b, 0.35f);
        } else {
            // Idling: a slow breath.
            b = 0.32f + 0.06f * (float) Math.sin(now / 30.0 + g.dist());
        }
        // Forming: each face flares as the race reaches it.
        float age = now - m.formedAt - (float) g.dist() * RACE;
        if (age >= 0 && age < 30) b = Math.max(b, 1.3f - age / 30f);
        return b;
    }

    // --- drawing --------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) return;
        // Oculus runs the block stages again for its shadow pass, in the shadow's pose: drawn there, the cuts
        // could land out in the air in the next frame (rf358, rf359).
        if (com.jams.relicforge.client.ShaderPacks.inShadowPass()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        float now = level.getGameTime() + event.getPartialTick();
        refresh(level, cam, now);
        if (MACHINES.isEmpty()) return;
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        List<Object[]> lit = new ArrayList<>();
        VertexConsumer cutVc = buffers.getBuffer(BLOCKS);
        for (Machine m : MACHINES.values()) {
            for (Glyph g : m.glyphs) {
                ClientInscriptions.Face f = g.face();
                Vec3 mid = ClientInscriptions.at(f, 0.5, 0.5, 0);
                Vec3 toCam = cam.subtract(mid);
                if (toCam.dot(new Vec3(f.dir().getStepX(), f.dir().getStepY(), f.dir().getStepZ())) <= 0) continue;
                double dist = toCam.length();
                if (dist > RANGE) continue;
                float cut = cut(m, g, now);
                if (cut <= 0) continue;
                List<double[]> all = g.shown();
                if (all.isEmpty()) continue;
                List<double[]> segs = cut >= 1 ? all : all.subList(0, (int) Math.ceil(all.size() * cut));
                BlockState state = com.jams.relicforge.block.coupling.CouplingBlock.seen(level, f.pos());
                if (state.isAir()) continue;
                TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
                int light = LevelRenderer.getLightColor(level, f.pos().relative(f.dir()));
                ClientInscriptions.grooves(cutVc, pose, cam, f, segs, sprite, light, ClientInscriptions.lift(dist), ClientInscriptions.step(dist));
                lit.add(new Object[] {m, g, segs, dist});
            }
        }
        buffers.endBatch(BLOCKS);
        if (lit.isEmpty()) return;
        VertexConsumer fill = buffers.getBuffer(FILL);
        for (Object[] o : lit) {
            Machine m = (Machine) o[0];
            Glyph g = (Glyph) o[1];
            @SuppressWarnings("unchecked") List<double[]> segs = (List<double[]>) o[2];
            double dist = (double) o[3];
            float b = Math.min(1, glow(m, g, now));
            int c = FrameGlyphs.colour(m.kind);
            int r = (int) (((c >> 16) & 255) * b), gr = (int) (((c >> 8) & 255) * b), bl = (int) ((c & 255) * b);
            double lift = ClientInscriptions.lift(dist) + 3 * ClientInscriptions.step(dist);
            for (double[] s : segs) strip(fill, pose, cam, g.face(), s, ClientInscriptions.HALF * 0.55, lift, r, gr, bl);
        }
        buffers.endBatch(FILL);
        // A soft halo over the brightest cuts.
        RenderType haloType = HALO.get();
        VertexConsumer halo = buffers.getBuffer(haloType);
        Matrix4f mat = pose.pose();
        for (Object[] o : lit) {
            Machine m = (Machine) o[0];
            Glyph g = (Glyph) o[1];
            float b = glow(m, g, now);
            if (b < 0.3f) continue;
            @SuppressWarnings("unchecked") List<double[]> segs = (List<double[]>) o[2];
            double dist = (double) o[3];
            int c = FrameGlyphs.colour(m.kind);
            int alpha = (int) Math.min(255, 150 * (b - 0.2f));
            double lift = ClientInscriptions.lift(dist) + 5 * ClientInscriptions.step(dist);
            for (double[] s : segs) haloStrip(halo, mat, cam, g.face(), s, 0.07, lift, c, alpha);
        }
        buffers.endBatch(haloType);
    }

    /** A flat strip along a line, {@code w} either side, in one colour (lit as if by itself). */
    private static void strip(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, ClientInscriptions.Face f, double[] s, double w, double lift,
                              int r, int g, int b) {
        double du = s[2] - s[0], dv = s[3] - s[1], len = Math.hypot(du, dv);
        if (len < 1e-6) return;
        du /= len;
        dv /= len;
        double pu = -dv * w, pv = du * w, eu = du * w, ev = dv * w;
        ClientInscriptions.quad(vc, pose, cam, f, new double[][] {
                {s[0] - eu - pu, s[1] - ev - pv}, {s[2] + eu - pu, s[3] + ev - pv},
                {s[2] + eu + pu, s[3] + ev + pv}, {s[0] - eu + pu, s[1] - ev + pv}}, lift, r, g, b, FULL_BRIGHT, null);
    }

    /** A soft additive strip along a line, the beam texture's falloff across it. */
    private static void haloStrip(VertexConsumer vc, Matrix4f mat, Vec3 cam, ClientInscriptions.Face f, double[] s, double w, double lift,
                                  int colour, int alpha) {
        double du = s[2] - s[0], dv = s[3] - s[1], len = Math.hypot(du, dv);
        if (len < 1e-6) return;
        du /= len;
        dv /= len;
        double pu = -dv * w, pv = du * w, eu = du * w * 0.5, ev = dv * w * 0.5;
        double[][] uv = {
                {s[0] - eu - pu, s[1] - ev - pv}, {s[2] + eu - pu, s[3] + ev - pv},
                {s[2] + eu + pu, s[3] + ev + pv}, {s[0] - eu + pu, s[1] - ev + pv}};
        float[] tv = {0, 0, 1, 1};
        int r = (colour >> 16) & 255, g = (colour >> 8) & 255, b = colour & 255;
        for (int i = 0; i < 4; i++) {
            Vec3 p = ClientInscriptions.at(f, uv[i][0], uv[i][1], lift).subtract(cam);
            vc.vertex(mat, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, alpha).uv(i == 0 || i == 3 ? 0 : 1, tv[i])
                    .uv2(FULL_BRIGHT).endVertex();
        }
    }

    /** Runes drawn in to a working keystone from its frame. */
    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused() || MACHINES.isEmpty()) return;
        float now = level.getGameTime();
        for (Machine m : MACHINES.values()) {
            if (m.glyphs.isEmpty() || ClientWorks.sinceWorked(m.pos, m.dir, now) > LIT || RANDOM.nextFloat() > 0.5f) continue;
            Glyph g = m.glyphs.get(RANDOM.nextInt(m.glyphs.size()));
            Vec3 from = ClientInscriptions.at(g.face(), 0.5, 0.5, 0.1);
            Vec3 to = Vec3.atCenterOf(m.pos).add(m.dir.getStepX() * 0.6, m.dir.getStepY() * 0.6, m.dir.getStepZ() * 0.6);
            // The enchanting particle flies from (pos + velocity) to pos.
            level.addParticle(ParticleTypes.ENCHANT, to.x, to.y, to.z, from.x - to.x, from.y - to.y, from.z - to.z);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            MACHINES.clear();
            FORMING.clear();
        }
    }

    /** The halo's render type, made on first use (render types can't be built before the client is up). */
    private static final class ResourceKeyHolder {
        private RenderType type;

        RenderType get() {
            if (type == null) type = RelicRenderTypes.additive(new net.minecraft.resources.ResourceLocation(RelicForge.MODID, "textures/vfx/beam.png"));
            return type;
        }
    }
}
