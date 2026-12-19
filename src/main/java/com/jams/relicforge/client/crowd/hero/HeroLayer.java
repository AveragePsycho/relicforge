package com.jams.relicforge.client.crowd.hero;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.crowd.CrowdRenderer;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.hero.HeroSet;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.perf.PerfProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * The hero layer's Minecraft glue (horde rework W6): plugs into the crowd frame between pose and draw
 * ({@link CrowdFrame.Hero}), feeds {@link HeroSet} its block lookups once a client tick, and carves heroes' wounds
 * ({@link HeroCarve}) on the crowd's bake worker. The nearest 8 bodies within 12 blocks stand on the ground under
 * them, keep arms and heads out of walls, reach for their prey and show carved wounds; every other body is drawn
 * from its clips as before.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class HeroLayer implements CrowdFrame.Hero, HeroSet.Blocks {
    public static final HeroLayer LAYER = new HeroLayer();
    public static final int RENDER = PerfProbe.section("horde.render.hero");
    public static final int TICK = PerfProbe.section("horde.client.hero");
    public static final int COUNT_HEROES = PerfProbe.counter("count.crowd.heroes");

    final HeroSet set = new HeroSet();
    final HeroCarve carve = new HeroCarve();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private ClientLevel level;
    private long frameNs;
    private boolean probe;
    private float now;

    static {
        CrowdRenderer.FRAME.hero = LAYER;
    }

    private HeroLayer() {}

    // ------------------------------------------------------------------------------------------------- frame

    @Override
    public void begin(float t) {
        if (probe) {
            PerfProbe.CLIENT.add(RENDER, frameNs);
            PerfProbe.CLIENT.add(COUNT_HEROES, set.heroes);
        }
        probe = PerfProbe.CLIENT.enabled();
        frameNs = 0;
        now = t;
        set.begin(t);
        carve.pump(t);
    }

    @Override
    public BakedBody adjust(CrowdBodies bodies, int slot, BakedBody body, float[] world, int clip, float t) {
        long t0 = probe ? System.nanoTime() : 0;
        BakedBody out = body;
        if (set.adjust(bodies, slot, body, world, clip, t)) {
            int id = bodies.id[slot];
            carve.want(id, body, CrowdRenderer.baker());
            out = carve.drawn(id, body, t);
        }
        if (probe) frameNs += System.nanoTime() - t0;
        return out;
    }

    @Override
    public int lost(int agentId, BakedBody drawn, int lost) {
        return carve.lostMask(agentId, drawn, lost);
    }

    @Override
    public void event(int agentId, byte type, int arg) {
        if (type != AgentEvents.HIT && type != AgentEvents.LOST) return;
        // Every body's blows are kept (R5): one that walks into hero range later shows the wounds it already took.
        if (type == AgentEvents.HIT) carve.hit(agentId, arg, now);
        else carve.lost(agentId, arg, now);
    }

    // ------------------------------------------------------------------------------------------------- tick

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (CrowdRenderer.FRAME.hero != LAYER) CrowdRenderer.FRAME.hero = LAYER;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel lv = mc.level;
        if (lv == null) return;
        PerfProbe.CLIENT_TICK.begin(TICK);
        try {
            LAYER.level = lv;
            LAYER.set.tick(LAYER, lv.getGameTime());
        } finally {
            PerfProbe.CLIENT_TICK.end(TICK);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (!e.getLevel().isClientSide()) return;
        LAYER.set.clear();
        LAYER.carve.clear();
        LAYER.level = null;
    }

    // ------------------------------------------------------------------------------------------------- HeroSet.Blocks

    @Override
    public double ground(double x, double y, double z, double down) {
        ClientLevel lv = level;
        int bx = floor(x), bz = floor(z), top = floor(y), bottom = floor(y - down);
        for (int by = top; by >= bottom; by--) {
            pos.set(bx, by, bz);
            BlockState st = lv.getBlockState(pos);
            if (st.isAir()) continue;
            double h;
            if (st.isCollisionShapeFullBlock(lv, pos)) {
                h = by + 1;
            } else {
                VoxelShape sh = st.getCollisionShape(lv, pos);
                if (sh.isEmpty()) continue;
                h = by + sh.max(Direction.Axis.Y);
            }
            if (h <= y + 1e-4 && h >= y - down) return h;
        }
        return Double.NaN;
    }

    @Override
    public boolean solid(double x, double y, double z) {
        ClientLevel lv = level;
        int bx = floor(x), by = floor(y), bz = floor(z);
        pos.set(bx, by, bz);
        BlockState st = lv.getBlockState(pos);
        if (st.isAir()) return false;
        if (st.isCollisionShapeFullBlock(lv, pos)) return true;
        VoxelShape sh = st.getCollisionShape(lv, pos);
        if (sh.isEmpty()) return false;
        double fx = x - bx, fy = y - by, fz = z - bz;
        return fx >= sh.min(Direction.Axis.X) && fx <= sh.max(Direction.Axis.X) && fy >= sh.min(Direction.Axis.Y)
                && fy <= sh.max(Direction.Axis.Y) && fz >= sh.min(Direction.Axis.Z) && fz <= sh.max(Direction.Axis.Z);
    }

    @Override
    public boolean prey(double x, double y, double z, double r, double[] out3) {
        List<? extends Player> players = level.players();
        double best = r * r;
        Player got = null;
        for (int i = 0, n = players.size(); i < n; i++) {
            Player p = players.get(i);
            if (p.isSpectator() || !p.isAlive()) continue;
            double dx = p.getX() - x, dy = p.getY() - y, dz = p.getZ() - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < best) { best = d; got = p; }
        }
        if (got == null) return false;
        out3[0] = got.getX();
        out3[1] = got.getY() + got.getBbHeight() * 0.6;
        out3[2] = got.getZ();
        return true;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
