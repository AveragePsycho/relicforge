package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.nav.Clew;
import com.jams.relicforge.core.nav.SandTable;
import com.jams.relicforge.core.nav.SurveyRules;
import com.jams.relicforge.network.SurveyPacket;
import com.jams.relicforge.network.WaymarkPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Navigation on the client (rf101): survey maps rising out of the ground, threads rolling out to waymarks,
 * the ring of dust a survey sends over the land and the dust it leaves on what it found, and your own waymark
 * stake. Pins on a map follow the creatures they stand for while the client can see them.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientSurvey {
    private ClientSurvey() {}

    private static final int MAX_TABLES = 6, MAX_CLEWS = 6;
    private static final int PULSE_TICKS = 36;

    private record Pulse(double x, double y, double z, double radius, int[] age) {}

    private static final List<SandTable> TABLES = new ArrayList<>();
    private static final Map<Integer, SandTable> BY_CASTER = new HashMap<>();
    private static final List<Clew> CLEWS = new ArrayList<>();
    private static final List<Pulse> PULSES = new ArrayList<>();
    /** Entity id to the client tick its dust is gone. */
    private static final Map<Integer, Long> DUSTED = new HashMap<>();
    private static BlockPos stake;
    private static BlockPos home;
    private static long ticks;

    public static void survey(SurveyPacket m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (m.reshape()) {
            // rf112: World Shaper: the caster's standing model heaves to the shaped land.
            SandTable standing = BY_CASTER.get(m.caster());
            if (standing != null && TABLES.contains(standing)) {
                standing.reshape(m.heights(), m.colours());
                standing.extend(m.life());
            }
            return;
        }
        if (TABLES.size() >= MAX_TABLES) TABLES.remove(0);
        SandTable table = new SandTable(new double[]{m.ox(), m.oy(), m.oz()}, m.cx(), m.cz(), SandTable.span(m.radius()),
                m.heights(), m.colours(), m.pins(), m.mark() == null ? null : new double[]{m.mark()[0] + 0.5, m.mark()[1], m.mark()[2] + 0.5},
                m.life(), m.seed());
        TABLES.add(table);
        BY_CASTER.put(m.caster(), table);
        PULSES.add(new Pulse(m.cx(), m.cy(), m.cz(), m.radius(), new int[1]));
        for (int id : m.dusted()) DUSTED.put(id, ticks + SurveyRules.DUST_TICKS + (long) PULSE_TICKS);
    }

    public static void clew(com.jams.relicforge.network.ClewPacket m) {
        if (Minecraft.getInstance().level == null || m.route().size() < 2) return;
        if (CLEWS.size() >= MAX_CLEWS) CLEWS.remove(0);
        CLEWS.add(new Clew(m.route(), m.arrives(), SurveyRules.CLEW_TICKS, thread(m.colour())));
    }

    public static void waymark(WaymarkPacket m) {
        stake = m.set() ? new BlockPos(m.x(), m.y(), m.z()) : null;
        home = m.home() ? new BlockPos(m.hx(), m.hy(), m.hz()) : null;
    }

    /** Your waymark stake in this dimension, or null (rf386: the minimap's flag). */
    @javax.annotation.Nullable
    public static BlockPos stake() {
        return stake;
    }

    /** Home in this dimension (your bed, else the world's spawn in the overworld), or null (rf386: the minimap's hearth). */
    @javax.annotation.Nullable
    public static BlockPos home() {
        return home;
    }

    /** A thread is mostly red whatever the relic, with the relic's colour worked in. */
    private static int thread(int rgb) {
        int r = (((rgb >> 16) & 0xFF) + 0xB0 * 2) / 3, g = (((rgb >> 8) & 0xFF) + 0x24 * 2) / 3, b = ((rgb & 0xFF) + 0x24 * 2) / 3;
        return (r << 16) | (g << 8) | b;
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    private static void clear() {
        TABLES.clear();
        BY_CASTER.clear();
        CLEWS.clear();
        PULSES.clear();
        DUSTED.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            stake = null;
            home = null;
            return;
        }
        if (mc.isPaused()) return;
        ticks++;
        ClientLevel level = mc.level;
        for (SandTable t : TABLES) {
            t.tick();
            // Pins keep up with what they stand for.
            List<SandTable.Pin> moved = new ArrayList<>();
            for (SandTable.Pin p : t.pins()) {
                // Only creatures move; ore, chests, graves and beds have no entity (id -1).
                Entity e = p.id() < 0 ? null : level.getEntity(p.id());
                moved.add(e == null || !e.isAlive() ? p : new SandTable.Pin(p.kind(), p.id(), e.getX(), e.getZ(), p.rgb()));
            }
            t.setPins(moved);
        }
        TABLES.removeIf(SandTable::gone);
        BY_CASTER.values().removeIf(t -> !TABLES.contains(t));
        for (Clew c : CLEWS) c.tick();
        CLEWS.removeIf(Clew::gone);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        RandomSource rng = level.random;
        for (Iterator<Pulse> it = PULSES.iterator(); it.hasNext(); ) {
            Pulse p = it.next();
            if (++p.age[0] > PULSE_TICKS) {
                it.remove();
                continue;
            }
            pulse(level, p, cam, rng);
        }
        DUSTED.entrySet().removeIf(e -> e.getValue() < ticks);
        BlockState sand = Blocks.SAND.defaultBlockState();
        for (Map.Entry<Integer, Long> d : DUSTED.entrySet()) {
            Entity e = level.getEntity(d.getKey());
            if (e == null || (ticks + d.getKey()) % 3 != 0) continue;
            AABB box = e.getBoundingBox();
            level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, sand),
                    box.minX + rng.nextDouble() * box.getXsize(), box.maxY + 0.05, box.minZ + rng.nextDouble() * box.getZsize(), 0, 0, 0);
        }
    }

    /** The ring of dust rolling out over the ground, kicking up the ground's own grit as it passes. */
    private static void pulse(ClientLevel level, Pulse p, Vec3 cam, RandomSource rng) {
        double k = p.age[0] / (double) PULSE_TICKS;
        double r = p.radius * (1 - (1 - k) * (1 - k));
        int count = (int) Math.min(120, Math.max(8, 2 * Math.PI * r / 1.6));
        double offset = rng.nextDouble();
        for (int n = 0; n < count; n++) {
            double a = 2 * Math.PI * (n + offset) / count;
            double x = p.x + Math.cos(a) * r, z = p.z + Math.sin(a) * r;
            if ((x - cam.x) * (x - cam.x) + (z - cam.z) * (z - cam.z) > 64 * 64) continue;
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            if (!level.hasChunkAt(new BlockPos(bx, (int) p.y, bz))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            if (Math.abs(y - p.y) > 14) y = groundNear(level, bx, (int) Math.floor(p.y), bz);
            if (y == Integer.MIN_VALUE) continue;
            BlockState under = level.getBlockState(new BlockPos(bx, y - 1, bz));
            if (under.isAir()) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, under), x, y + 0.05, z,
                    Math.cos(a) * 0.15, 0.12 + rng.nextDouble() * 0.1, Math.sin(a) * 0.15);
        }
    }

    private static int groundNear(ClientLevel level, int x, int y, int z) {
        for (int dy = 6; dy > -10; dy--) {
            BlockPos p = new BlockPos(x, y + dy, z);
            if (!level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) return y + dy + 1;
        }
        return Integer.MIN_VALUE;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (TABLES.isEmpty() && CLEWS.isEmpty() && stake == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        var camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        double partial = event.getPartialTick();
        for (SandTable t : TABLES) {
            double[] o = t.origin();
            if (cam.distanceToSqr(o[0], o[1], o[2]) > 96 * 96) continue;
            t.draw(new FormDraw(pose, buffers, cam, camera, LevelRenderer.getLightColor(mc.level, BlockPos.containing(o[0], o[1] + 0.5, o[2])), 0), partial);
        }
        for (Clew c : CLEWS) {
            c.draw(new FormDraw(pose, buffers, cam, camera, LevelRenderer.getLightColor(mc.level, BlockPos.containing(cam)), 0), partial);
        }
        if (stake != null && cam.distanceToSqr(stake.getX() + 0.5, stake.getY(), stake.getZ() + 0.5) < 192 * 192) {
            drawStake(new FormDraw(pose, buffers, cam, camera, LevelRenderer.getLightColor(mc.level, stake), 0),
                    stake.getX() + 0.5, stake.getY(), stake.getZ() + 0.5, ticks + partial);
        }
        buffers.endBatch(ClientForms.LIT);
    }

    /** The waymark: a split wooden stake driven into the ground with a red pennant snapping on it. */
    private static void drawStake(FormDraw sink, double x, double y, double z, double t) {
        double w = 0.06, top = y + 1.5;
        int wood = 0x7A5A36, dark = 0x5A4026;
        sink.quad(new double[]{x - w, y - 0.2, z - w}, new double[]{x + w, y - 0.2, z - w}, new double[]{x + w, top, z - w}, new double[]{x - w, top, z - w}, wood, 1f);
        sink.quad(new double[]{x - w, y - 0.2, z + w}, new double[]{x + w, y - 0.2, z + w}, new double[]{x + w, top, z + w}, new double[]{x - w, top, z + w}, dark, 1f);
        sink.quad(new double[]{x - w, y - 0.2, z - w}, new double[]{x - w, y - 0.2, z + w}, new double[]{x - w, top, z + w}, new double[]{x - w, top, z - w}, dark, 1f);
        sink.quad(new double[]{x + w, y - 0.2, z - w}, new double[]{x + w, y - 0.2, z + w}, new double[]{x + w, top, z + w}, new double[]{x + w, top, z - w}, wood, 1f);
        // The pennant: three strips, each a little behind the one before, so it ripples.
        double len = 0.7, high = 0.35;
        double[] prevTop = {x, top - 0.02, z}, prevBot = {x, top - 0.02 - high, z};
        for (int k = 1; k <= 3; k++) {
            double f = k / 3.0;
            double sway = Math.sin(t * 0.3 - k * 0.9) * 0.08 * f;
            double h = high * (1 - f * 0.85);
            double mid = top - 0.02 - high / 2;
            double[] nt = {x + len * f, mid + h / 2, z + sway}, nb = {x + len * f, mid - h / 2, z + sway};
            sink.quad(prevTop, nt, nb, prevBot, k % 2 == 0 ? 0xA81818 : 0xC42222, 1f);
            prevTop = nt;
            prevBot = nb;
        }
    }
}
