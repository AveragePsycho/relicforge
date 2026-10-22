package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.form.ClientReveal;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.role.RoleLoadout;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ore sense and life sense, reveals (rf225, client.form.ClientReveal) and marks: what the wearer senses through walls,
 * seen only by them. rf495 (Jams: the plain red boxes read as cheats) gave it a look that belongs in the world:
 * <ul>
 *   <li>Creatures show as their own shape, a ghost of light drawn from their real model (brightest at its edges,
 *   faint face-on), with a beating heart at the chest. The heart keeps its own time: slow for the calm, quick for
 *   anything spoiling for a fight, racing when hurt. Hostiles burn ember-red, the calm a pale green, people candle
 *   white; a relic's reveal tints them its own colour. What you can see plainly fades back to a trace, and a creature
 *   with no shape to show (invisible, vanished) is a heartbeat alone.</li>
 *   <li>Ores glint as small blocky crystals in the rock, in their metal's colour, twinkling now and then; when a sense
 *   begins, a ripple runs out through the stone and lights each vein as it passes.</li>
 *   <li>Other revealed blocks (spawners, chests and the like) show as a ghost of their own model.</li>
 * </ul>
 * All of it is flat colour added onto the finished picture after the whole level, with the depth test off, so it
 * looks the same with or without a shader pack (Oculus's pass is done by then) and needs no shader of its own.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SenseRenderer {
    private SenseRenderer() {}

    private static final int SCAN_EVERY = 10;
    private static final int MAX_ORES = 320;
    /** Revealed non-ore blocks drawn as ghosts of their model: each is a whole model, so fewer. */
    private static final int MAX_GHOST_BLOCKS = 96;
    private static final int MAX_CREATURES = 40;
    /** How far marked creatures are sensed from (the mark itself has no reach). */
    private static final double MARK_RANGE = 128;
    /** How fast the sense's ripple runs through the rock, blocks a tick. */
    private static final float WAVE_SPEED = 0.9f;

    private static final int HOSTILE = 0xE8553A, CALM = 0x8FD6A0, PEOPLE = 0xF4E3BE;

    /** A sensed block: an ore (shown as glinting crystals) or another revealed block (a ghost of its model). */
    private record Found(BlockPos pos, BlockState state, int color, boolean vein) {}

    /** A sensed creature: its colour, and how plainly it can be seen (0 hidden .. 1 in plain view), eased. */
    private static final class Sensed {
        final int id;
        int color;
        float plain, plainO;
        boolean marked;

        Sensed(int id) {
            this.id = id;
        }
    }

    private static List<Found> found = List.of();
    private static final Map<Integer, Sensed> SENSED = new HashMap<>();
    private static double creatureRange = 1;
    private static long waveStart = Long.MIN_VALUE / 2, sensingSince;
    private static boolean wasScanning, wasSensing;

    /** Our own buffer, so drawing late never flushes or disturbs the level renderer's. */
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(1 << 16));

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            found = List.of();
            SENSED.clear();
            wasScanning = wasSensing = false;
            return;
        }
        scanBlocks(player);
        senseCreatures(player);
    }

    private static void scanBlocks(LocalPlayer player) {
        RoleLoadout l = ClientCoreState.loadout();
        // rf225: a reveal of ores or blocks (client.form.ClientReveal) scans beside ore sense.
        var reveal = ClientReveal.scan();
        boolean oreSense = l.has("ore_sense");
        if (!oreSense && reveal == null) {
            found = List.of();
            wasScanning = false;
            return;
        }
        boolean fresh = ClientReveal.takeRescan() || !wasScanning;
        wasScanning = true;
        if (player.tickCount % SCAN_EVERY != 0 && !fresh) return;
        // A sense that has just begun sends its ripple out through the rock.
        if (fresh) waveStart = player.level().getGameTime();
        double oreR = oreSense ? l.magnitude("ore_sense") : 0, revealR = reveal != null ? reveal.radius() : 0;
        int r = (int) Math.ceil(Math.max(oreR, revealR));
        double r2 = Math.max(oreR, revealR) * Math.max(oreR, revealR);
        BlockPos center = player.blockPosition();
        Level level = player.level();
        List<Found> out = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 > r2) continue;
                    p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (oreSense && d2 <= oreR * oreR && s.is(Tags.Blocks.ORES)) {
                        out.add(new Found(p.immutable(), s, oreColor(s), true));
                    } else if (reveal != null && d2 <= revealR * revealR && reveal.matches(s)) {
                        boolean vein = reveal.ores() || s.is(Tags.Blocks.ORES) || s.getRenderShape() == RenderShape.INVISIBLE;
                        out.add(new Found(p.immutable(), s, reveal.ores() || s.is(Tags.Blocks.ORES) ? oreColor(s) : reveal.color() & 0xFFFFFF, vein));
                    }
                }
            }
        }
        out.sort(Comparator.comparingDouble(o -> o.pos().distSqr(center)));
        List<Found> kept = new ArrayList<>(Math.min(out.size(), MAX_ORES));
        int ghosts = 0;
        for (Found f : out) {
            if (kept.size() >= MAX_ORES) break;
            if (!f.vein() && ++ghosts > MAX_GHOST_BLOCKS) continue;
            kept.add(f);
        }
        found = List.copyOf(kept);
    }

    /** Which creatures are sensed this tick, in what colour, and whether each is in plain view. */
    private static void senseCreatures(LocalPlayer player) {
        RoleLoadout l = ClientCoreState.loadout();
        // rf122: a metamorph's many eyes see the living too.
        boolean eyes = com.jams.relicforge.client.shape.ClientShapes.seesLife();
        boolean life = l.has("life_sense") || eyes;
        // rf225: a reveal of creatures (client.form.ClientReveal) sees some or all of them, as far as it reaches.
        var reveal = ClientReveal.sight();
        var marks = ClientReveal.marks();
        if (!life && reveal == null && marks.isEmpty()) {
            SENSED.clear();
            wasSensing = false;
            return;
        }
        Level level = player.level();
        if (!wasSensing) sensingSince = level.getGameTime();
        wasSensing = true;
        double lifeRange = Math.max(l.has("life_sense") ? l.magnitude("life_sense") : 0,
                eyes ? com.jams.relicforge.core.shape.ShapeRules.SIGHT_RANGE : 0);
        double revealRange = reveal != null ? reveal.radius() : 0;
        double range = Math.max(lifeRange, revealRange);
        creatureRange = Math.max(1, range);

        List<LivingEntity> near = new ArrayList<>();
        if (range > 0) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
                    e -> e != player && e.isAlive() && !e.isSpectator())) {
                double d2 = e.distanceToSqr(player);
                if (d2 > lifeRange * lifeRange && (reveal == null || d2 > revealRange * revealRange || !reveal.sees(e))) continue;
                near.add(e);
            }
            near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
            if (near.size() > MAX_CREATURES) near = new ArrayList<>(near.subList(0, MAX_CREATURES));
        }
        Set<Integer> markedIds = new HashSet<>();
        for (var m : marks.entrySet()) {
            if (level.getEntity(m.getKey()) instanceof LivingEntity e && e != player && e.isAlive()
                    && e.distanceToSqr(player) <= MARK_RANGE * MARK_RANGE) {
                markedIds.add(e.getId());
                if (!near.contains(e)) near.add(e);
            }
        }

        Set<Integer> keep = new HashSet<>();
        Vec3 eye = player.getEyePosition();
        for (LivingEntity e : near) {
            keep.add(e.getId());
            Sensed s = SENSED.computeIfAbsent(e.getId(), Sensed::new);
            s.marked = markedIds.contains(e.getId());
            int base = kindColor(e);
            boolean bySense = life && e.distanceToSqr(player) <= lifeRange * lifeRange;
            ClientReveal.Mark mark = marks.get(e.getId());
            int tint = s.marked && mark != null ? mark.color() : !bySense && reveal != null ? reveal.color() : 0;
            s.color = (tint & 0xFFFFFF) == 0 ? base : mix(base, tint & 0xFFFFFF, 0.4f);
            // In plain view (nothing solid between the eye and its middle) the sense steps back to a trace.
            Vec3 mid = e.getBoundingBox().getCenter();
            boolean plain = level.clip(new ClipContext(eye, mid, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
                    .getType() == HitResult.Type.MISS && !e.isInvisible();
            s.plainO = s.plain;
            s.plain += ((plain ? 1 : 0) - s.plain) * 0.3f;
        }
        SENSED.keySet().retainAll(keep);
    }

    private static int kindColor(LivingEntity e) {
        return e instanceof Player ? PEOPLE : e instanceof Enemy ? HOSTILE : CALM;
    }

    /** What colour an ore glows: from its name, so other mods' ores of the same metals match. */
    static int oreColor(BlockState s) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        String n = id == null ? "" : id.getPath();
        if (n.contains("diamond")) return 0x4FE3E0;
        if (n.contains("emerald")) return 0x3BE36A;
        if (n.contains("gold")) return 0xFFD23F;
        if (n.contains("iron")) return 0xD8AF93;
        if (n.contains("copper")) return 0xE07A3C;
        if (n.contains("coal")) return 0x5A5A5A;
        if (n.contains("redstone")) return 0xFF2A2A;
        if (n.contains("lapis")) return 0x2F5BFF;
        if (n.contains("quartz")) return 0xF2EEE6;
        if (n.contains("debris") || n.contains("netherite")) return 0x8A5A44;
        return 0xE05BFF;
    }

    private static final Matrix4f view = new Matrix4f();
    private static final org.joml.Matrix3f viewNormal = new org.joml.Matrix3f();
    private static boolean haveView;

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !ShaderPacks.inShadowPass()) {
            view.set(event.getPoseStack().last().pose());
            viewNormal.set(event.getPoseStack().last().normal());
            haveView = true;
            return;
        }
        // After the whole level, Fabulous graphics' layer merge included: drawn earlier, the glow lands in
        // the translucent layer and that merge puts it back behind the walls.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || (found.isEmpty() && SENSED.isEmpty())) return;

        Vec3 cam = event.getCamera().getPosition();
        // The view is built from the camera here rather than taken from the event: at AFTER_LEVEL the
        // event's pose stack no longer carries the camera's rotation, which left the outlines turning
        // with the screen instead of sitting on what they mark.
        // rf483: the view is the one AFTER_PARTICLES saw this frame, so under a shader pack (which moves view bobbing
        // into that pose stack) the glow bobs with the world instead of holding still while it sways.
        PoseStack pose = viewPose(event);
        float pt = event.getPartialTick();
        float time = player.level().getGameTime() + pt;

        // The depth test is switched off for the whole draw (the render types' "no depth test" only skips turning it
        // on, and the level renderer leaves it on), and everything is drawn against a plain model-view: our pose
        // already holds the whole view, whatever the level renderer left there.
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        try {
            VertexConsumer glow = BUFFERS.getBuffer(RelicRenderTypes.SENSE_GLOW);
            GHOSTS.out = glow;
            List<float[]> halos = new ArrayList<>();
            drawBlocks(mc, pose, glow, cam, time);
            drawCreatures(mc, player, pose, glow, cam, pt, time, halos);
            BUFFERS.endBatch(RelicRenderTypes.SENSE_GLOW);
            if (!halos.isEmpty()) {
                VertexConsumer h = BUFFERS.getBuffer(RelicRenderTypes.SENSE_HALO);
                for (float[] o : halos) halo(h, o);
                BUFFERS.endBatch(RelicRenderTypes.SENSE_HALO);
            }
        } finally {
            GHOSTS.out = NOTHING;
            BUFFERS.endBatch();
            RenderSystem.enableDepthTest();
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static PoseStack viewPose(RenderLevelStageEvent event) {
        PoseStack pose = new PoseStack();
        if (haveView) {
            pose.last().pose().set(view);
            pose.last().normal().set(viewNormal);
        } else {
            pose.mulPose(Axis.XP.rotationDegrees(event.getCamera().getXRot()));
            pose.mulPose(Axis.YP.rotationDegrees(event.getCamera().getYRot() + 180.0f));
        }
        return pose;
    }

    // --- blocks --------------------------------------------------------------------------------------

    private static void drawBlocks(Minecraft mc, PoseStack pose, VertexConsumer glow, Vec3 cam, float time) {
        if (found.isEmpty()) return;
        RoleLoadout l = ClientCoreState.loadout();
        var scan = ClientReveal.scan();
        double range = Math.max(1, Math.max(l.magnitude("ore_sense"), scan != null ? scan.radius() : 0));
        float wave = (time - waveStart) * WAVE_SPEED;
        Vec3 eye = mc.player.getEyePosition();
        Matrix4f m = pose.last().pose();
        for (Found f : found) {
            BlockPos at = f.pos();
            double d = Math.sqrt(at.distToCenterSqr(eye));
            float fade = (float) Math.max(0.3, 1 - 0.65 * d / range);
            // The ripple: each block lights as the front passes it, and not before it has.
            float front = wave - (float) d;
            if (front < 0) continue;
            float ring = (float) Math.exp(-(front - 1.5f) * (front - 1.5f) / 3f);
            if (f.vein()) vein(m, glow, at, cam, f.color(), fade, ring, time);
            else ghostBlock(mc, pose, at, cam, f.state(), f.color(), fade, ring, time);
        }
    }

    /** A vein's glint: a few small crystals set in the block, each catching the light now and then. */
    private static void vein(Matrix4f m, VertexConsumer glow, BlockPos at, Vec3 cam, int rgb, float fade, float ring, float time) {
        long h = Mth.getSeed(at);
        int n = 2 + (int) ((h >>> 8) & 1);
        for (int i = 0; i < n; i++) {
            long k = h * 31 + i * 0x9E3779B97F4A7C15L;
            float ox = 0.22f + 0.56f * unit(k), oy = 0.22f + 0.56f * unit(k >>> 11), oz = 0.22f + 0.56f * unit(k >>> 22);
            float size = 0.07f + 0.07f * unit(k >>> 33);
            // A twinkle: mostly still, now and then a bright catch of light.
            float tw = (float) Math.pow(0.5 + 0.5 * Math.sin(time * 0.09 + unit(k >>> 44) * 6.283), 8);
            float a = fade * (0.42f + 0.45f * tw + 0.6f * ring);
            float grow = 1 + 0.5f * ring;
            cube(m, glow, (float) (at.getX() + ox - cam.x), (float) (at.getY() + oy - cam.y), (float) (at.getZ() + oz - cam.z),
                    size * grow, rgb, Math.min(1, a));
        }
    }

    /** Another revealed block: a ghost of its own model, breathing slowly. */
    private static void ghostBlock(Minecraft mc, PoseStack pose, BlockPos at, Vec3 cam, BlockState state, int rgb, float fade,
                                   float ring, float time) {
        float breathe = 0.5f + 0.5f * (float) Math.sin(time * 0.06 + (Mth.getSeed(at) & 0xFF) * 0.1);
        GHOSTS.begin(rgb, fade * (0.5f + 0.15f * breathe + 0.5f * ring));
        pose.pushPose();
        pose.translate(at.getX() - cam.x, at.getY() - cam.y, at.getZ() - cam.z);
        try {
            mc.getBlockRenderer().renderSingleBlock(state, pose, GHOSTS, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException ignored) {
            // A block that won't draw outside its world is simply not shown.
        }
        pose.popPose();
    }

    // --- creatures -----------------------------------------------------------------------------------

    private static final Set<EntityType<?>> NO_SHAPE = new HashSet<>();

    private static void drawCreatures(Minecraft mc, LocalPlayer player, PoseStack view, VertexConsumer glow, Vec3 cam, float pt,
                                      float time, List<float[]> halos) {
        if (SENSED.isEmpty()) return;
        Level level = player.level();
        float since = Mth.clamp((time - sensingSince) / 12f, 0, 1);
        var dispatcher = mc.getEntityRenderDispatcher();
        Matrix4f m = view.last().pose();
        for (Sensed s : SENSED.values()) {
            if (!(level.getEntity(s.id) instanceof LivingEntity e) || !e.isAlive()) continue;
            Vec3 at = e.getPosition(pt);
            double d = at.distanceTo(cam);
            float distFade = s.marked ? 0.85f : (float) Math.max(0.35, 1 - 0.6 * d / creatureRange);
            float plain = Mth.lerp(pt, s.plainO, s.plain);
            float a = since * distFade * (1 - 0.82f * plain);
            if (a <= 0.01f) continue;
            float beat = heartbeat(time, bpm(e), (e.getId() * 0.618f) % 1f);

            // Its shape, from its own model.
            int drawn = 0;
            if (!NO_SHAPE.contains(e.getType())) {
                GHOSTS.begin(s.color, a * (0.5f + 0.25f * beat));
                PoseStack pose = new PoseStack();
                pose.last().pose().set(view.last().pose());
                pose.last().normal().set(view.last().normal());
                try {
                    var renderer = dispatcher.getRenderer(e);
                    Vec3 off = renderer.getRenderOffset(e, pt);
                    pose.translate(at.x - cam.x + off.x, at.y - cam.y + off.y, at.z - cam.z + off.z);
                    renderer.render(e, Mth.lerp(pt, e.yRotO, e.getYRot()), pt, pose, GHOSTS, LightTexture.FULL_BRIGHT);
                } catch (RuntimeException ex) {
                    // A renderer that won't draw for us: from now on that kind of creature is a heartbeat alone.
                    NO_SHAPE.add(e.getType());
                    RelicForge.LOGGER.debug("Sense can't draw the shape of {}", e.getType(), ex);
                }
                drawn = GHOSTS.drawn;
            }

            // Its heart: a small block of light at the chest, swelling on each beat, and a soft halo round it.
            float hgt = e.getBbHeight(), wid = e.getBbWidth();
            float hx = (float) (at.x - cam.x), hy = (float) (at.y - cam.y + hgt * (e instanceof Player ? 0.68f : 0.58f)),
                    hz = (float) (at.z - cam.z);
            float size = Mth.clamp(Math.min(wid, hgt) * 0.07f, 0.04f, 0.28f) * (1 + 0.45f * beat);
            float alone = drawn == 0 ? 1.6f : 1f;
            cube(m, glow, hx, hy, hz, size * alone, lighten(s.color, 0.35f), Math.min(1, a * (0.6f + 0.6f * beat) * alone));
            Vector3f c = m.transformPosition(hx, hy, hz, new Vector3f());
            halos.add(new float[]{c.x, c.y, c.z, size * 5.5f * alone, s.color, Math.min(1, a * (0.25f + 0.45f * beat))});
        }
    }

    /** Beats a minute: slow for the calm, quicker for a hunter, racing for anything in a fight or hurt. */
    private static float bpm(LivingEntity e) {
        float bpm = e instanceof Player ? 72 : e instanceof Enemy ? 88 : 56;
        if (e instanceof Mob mob && mob.isAggressive()) bpm = 140;
        if (e instanceof Player p && (p.isSprinting() || p.swinging)) bpm = 110;
        if (e.hurtTime > 0) bpm += 40;
        if (e.getHealth() < e.getMaxHealth() * 0.3f) bpm *= 1.2f;
        return bpm;
    }

    /** A heart's double thump: 0 at rest, about 1 at the first beat, a smaller second one just after. */
    static float heartbeat(float ticks, float bpm, float phase) {
        float p = (ticks / 20f * bpm / 60f + phase) % 1f;
        float a = (p - 0.05f) / 0.045f, b = (p - 0.22f) / 0.05f;
        return (float) (Math.exp(-a * a) + 0.55 * Math.exp(-b * b));
    }

    // --- geometry ------------------------------------------------------------------------------------

    /** An axis-aligned block of light, shaded by face (lit top, darker underside) so it reads as solid. */
    private static void cube(Matrix4f m, VertexConsumer vc, float x, float y, float z, float h, int rgb, float alpha) {
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        float x0 = x - h, x1 = x + h, y0 = y - h, y1 = y + h, z0 = z - h, z1 = z + h;
        quad(m, vc, r, g, b, alpha, 1.0f, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(m, vc, r, g, b, alpha, 0.45f, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(m, vc, r, g, b, alpha, 0.8f, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(m, vc, r, g, b, alpha, 0.8f, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        quad(m, vc, r, g, b, alpha, 0.65f, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(m, vc, r, g, b, alpha, 0.65f, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
    }

    private static void quad(Matrix4f m, VertexConsumer vc, float r, float g, float b, float a, float shade,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        vc.vertex(m, ax, ay, az).color(r * shade, g * shade, b * shade, a).endVertex();
        vc.vertex(m, bx, by, bz).color(r * shade, g * shade, b * shade, a).endVertex();
        vc.vertex(m, cx, cy, cz).color(r * shade, g * shade, b * shade, a).endVertex();
        vc.vertex(m, dx, dy, dz).color(r * shade, g * shade, b * shade, a).endVertex();
    }

    /** A soft glow facing the camera, given in view space (x, y, z, size, rgb, alpha). */
    private static void halo(VertexConsumer vc, float[] o) {
        float x = o[0], y = o[1], z = o[2], s = o[3], a = o[5];
        int rgb = (int) o[4];
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        vc.vertex(x - s, y - s, z).color(r, g, b, a).uv(0, 1).endVertex();
        vc.vertex(x + s, y - s, z).color(r, g, b, a).uv(1, 1).endVertex();
        vc.vertex(x + s, y + s, z).color(r, g, b, a).uv(1, 0).endVertex();
        vc.vertex(x - s, y + s, z).color(r, g, b, a).uv(0, 0).endVertex();
    }

    private static float unit(long bits) {
        return (bits & 0x7FF) / 2047f;
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static int lighten(int rgb, float t) {
        return mix(rgb, 0xFFFFFF, t);
    }

    // --- ghosts --------------------------------------------------------------------------------------

    private static final Ghosts GHOSTS = new Ghosts();

    /**
     * Stands in for the buffers a model is drawn into, so a creature's (or block's) own renderer draws its shape for us:
     * every face it draws comes out as flat colour in the sense's glow, brighter where the face turns edge-on to the eye
     * and faint where it faces it, so the shape reads as a ghost of light with its outline and folds lit. Text (name
     * tags), shadows, enchantment glints and glowing-eye overlays are left out (they would print or double up), as is
     * anything not drawn as quads.
     */
    private static final class Ghosts implements MultiBufferSource, VertexConsumer {
        private static final Map<RenderType, Boolean> TAKEN = new IdentityHashMap<>();
        private float r, g, b, a;
        private double x, y, z;
        private float nx, ny, nz;
        private boolean hasNormal;
        /** Where the faces go: the glow batch. */
        VertexConsumer out = NOTHING;
        int drawn;

        void begin(int rgb, float alpha) {
            r = ((rgb >> 16) & 0xFF) / 255f;
            g = ((rgb >> 8) & 0xFF) / 255f;
            b = (rgb & 0xFF) / 255f;
            a = Mth.clamp(alpha, 0, 1);
            drawn = 0;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return TAKEN.computeIfAbsent(type, Ghosts::takes) ? this : NOTHING;
        }

        private static boolean takes(RenderType type) {
            if (type.mode() != VertexFormat.Mode.QUADS) return false;
            String n = name(type);
            return !(n.startsWith("text") || n.contains("shadow") || n.contains("glint") || n.equals("eyes")
                    || n.contains("swirl") || n.startsWith("outline") || n.startsWith("relicforge_sense"));
        }

        /**
         * A render type's own name. Only the name: the whole string ("RenderType[name:CompositeState[..., outlineProperty=
         * ...]]") names every shard and texture, so "outline" and "text" are in every one of them, and matching on it
         * left every model out (rf495 drew hearts alone).
         */
        static String name(RenderType type) {
            String s = type.toString();
            int open = s.indexOf('['), colon = open < 0 ? -1 : s.indexOf(':', open + 1);
            return open >= 0 && colon > open ? s.substring(open + 1, colon) : s;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
            hasNormal = false;
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            nx = x;
            ny = y;
            nz = z;
            hasNormal = true;
            return this;
        }

        @Override
        public void endVertex() {
            float k = 0.6f;
            if (hasNormal) {
                double len = Math.sqrt(x * x + y * y + z * z);
                if (len > 1e-4) {
                    // Rim light: how edge-on the face is to the eye (positions and normals are both in view space).
                    float facing = (float) Math.abs((x * nx + y * ny + z * nz) / len);
                    float rim = 1 - facing;
                    k = 0.18f + 0.95f * rim * rim;
                }
            }
            out.vertex(x, y, z).color(r, g, b, Math.min(1, a * k)).endVertex();
            drawn++;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }

    /** Swallows what a ghost leaves out. */
    private static final VertexConsumer NOTHING = new VertexConsumer() {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    };
}
