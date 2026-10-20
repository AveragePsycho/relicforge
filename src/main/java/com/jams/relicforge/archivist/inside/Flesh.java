package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.inside.cells.CellSpawning;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.FleshProgress;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Ring one's obstacles at play (blight/archivist-inside-design.md G3A, {@link FleshPlan}): the sphincter gates opening
 * and shutting on the Heart's beat (whoever a shutting leaf catches is thrust out, bruised), crust walls burnt through by
 * poured Font, the vein canals' currents (the local player's on their own client, every other creature's here), and the
 * cysts bursting into blighted cells as players pass and growing back. Scar pits and the rift need nothing ticked: the
 * pits are only ground, and the rift is {@link Hazards}'.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Flesh {
    private Flesh() {}

    /** How near a player a gate's change is drawn now (farther ones are put right when they next change). */
    static final double GATE_SEE = 112;

    /** Whether the gates were last drawn open; null before the first look. */
    private static Boolean shownGates;

    static void clear() {
        shownGates = null;
    }

    /** Every tick while anyone is inside. */
    static void tick(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        gates(level, s, inside);
        currents(level);
        if (s.time % 4 == 0) cysts(level, s, inside);
        if (s.time % 20 == 0) regrow(level, s);
    }

    // ---- sphincter gates -------------------------------------------------------------------------------------------

    static void gates(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        boolean open = FleshPlan.gatesOpen(s.time);
        if (shownGates != null && shownGates == open) return;
        boolean first = shownGates == null;
        shownGates = open;
        for (int d = 0; d < RingPlan.DISTRICTS; d++) {
            FleshPlan.District m = FleshPlan.of(d);
            int start = RingPlan.start(d);
            for (FleshPlan.Box b : m.gates) {
                double mid = start + b.midL();
                ServerPlayer near = null;
                for (ServerPlayer p : inside) {
                    if (Bands.ring(p.getZ()) != 1) continue;
                    double x = Inside.nearestCopy(mid, p.getX());
                    if (Math.hypot(x - p.getX(), b.midZ() - p.getZ()) < GATE_SEE) near = p;
                }
                if (near == null) continue;
                int r0 = start + b.l0();
                InsideWork.restampLoaded(level, r0, b.z0() - 1, r0 + b.l1() - b.l0() - 1, b.z1(), RingPlan.FLOOR + 1,
                        RingPlan.FLOOR + FleshPlan.GATE_H + 1);
                if (first) continue;
                double x = Inside.nearestCopy(mid, near.getX());
                Vec3 c = new Vec3(x, RingPlan.FLOOR + 1 + FleshPlan.GATE_H / 2.0, b.midZ());
                InsideCues.gateBeat(level, c, b.z1() - b.z0(), open);
                level.playSound(null, BlockPos.containing(c), open ? SoundEvents.WARDEN_HEARTBEAT : SoundEvents.SLIME_BLOCK_FALL,
                        SoundSource.BLOCKS, open ? 2.5f : 2f, open ? 0.5f : 0.4f);
                if (!open) pinch(level, start, b);
            }
        }
    }

    /** A shutting leaf thrusts whatever stands in it out to the nearer side, bruised. */
    static void pinch(ServerLevel level, int start, FleshPlan.Box b) {
        int mid = (b.l1() - b.l0()) / 2;
        for (int k = -1; k <= 1; k++) {
            double x0 = start + b.l0() + mid - 1 + k * (double) RingPlan.LEN, x1 = x0 + 2;
            AABB leaf = new AABB(x0, RingPlan.FLOOR + 1, b.z0(), x1, RingPlan.FLOOR + 1 + FleshPlan.GATE_H, b.z1());
            for (Entity e : level.getEntities((Entity) null, leaf, e -> e instanceof LivingEntity && e.isAlive())) {
                if (e instanceof Player p && (p.isSpectator() || p.isCreative())) continue;
                boolean back = e.getX() < x0 + 1;
                double to = back ? x0 - 2.6 : x1 + 2.6;
                e.teleportTo(to, e.getY(), e.getZ());
                e.setDeltaMovement((back ? -0.4 : 0.4), 0.25, 0);
                e.hurtMarked = true;
                e.hurt(ModDamageTypes.source(level, ModDamageTypes.KINETIC, null), FleshPlan.GATE_PINCH);
                if (e instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("message.relicforge.inside.gate_pinched"), true);
            }
        }
    }

    // ---- vein canals -----------------------------------------------------------------------------------------------

    /** The way a canal under {@code e} runs (+1 with the ring, -1 against), or 0 if it isn't standing in one. */
    public static int currentUnder(Entity e) {
        if (Bands.ring(e.getZ()) != 1 || e.getY() > RingPlan.FLOOR + 1.6 || e.getY() < RingPlan.FLOOR + 0.5 || e.isPassenger()) return 0;
        return FleshPlan.current((int) Math.floor(e.getX()), (int) Math.floor(e.getZ()));
    }

    /** Pushes {@code e} along a canal's current, if it's in one. */
    static void carry(Entity e) {
        int dir = currentUnder(e);
        if (dir == 0) return;
        Vec3 v = e.getDeltaMovement();
        e.setDeltaMovement(v.x + dir * FleshPlan.CANAL_PUSH, v.y, v.z);
    }

    /** The currents carry every creature and dropped thing here (players are carried by their own clients). */
    static void currents(ServerLevel level) {
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Player || !(e instanceof LivingEntity || e instanceof ItemEntity)) continue;
            carry(e);
        }
    }

    /** The local player is carried on their own client, so the current feels smooth; motes stream past them. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Player p = event.player;
        if (!p.level().isClientSide || !p.isLocalPlayer() || p.level().dimension() != Inside.LEVEL || p.isSpectator() || p.getAbilities().flying) return;
        carry(p);
    }

    /** A player standing in a canal: the Blight's light streams past them the way it runs (every half second). */
    static void canalCue(ServerLevel level, ServerPlayer p) {
        int dir = currentUnder(p);
        if (dir != 0) InsideCues.canalFlow(level, p.position(), dir);
    }

    // ---- crust walls -----------------------------------------------------------------------------------------------

    /**
     * {@code p} pours at block {@code pos} of ring one: if it's part of a crust wall not yet burnt through, the Font goes
     * into the wall. True if it was a crust wall (the use is spent on it).
     */
    static boolean pourCrust(ServerPlayer p, BlockPos pos) {
        int r = RingPlan.wrap(pos.getX()), z = pos.getZ();
        if (Math.abs(z + 0.5) >= RingPlan.HALF || pos.getY() < RingPlan.FLOOR || pos.getY() > RingPlan.FLOOR + FleshPlan.CRUST_LOW + 4) return false;
        int d = RingPlan.district(r), l = RingPlan.local(r);
        FleshPlan.District m = FleshPlan.of(d);
        int w = m.wall(l, z);
        if (w < 0 || m.ground(l, z) != Ground.CRUST) return false;
        MinecraftServer server = p.server;
        InsideState s = InsideState.of(server);
        ServerLevel level = p.serverLevel();
        if (s.flesh.burnt(d, w)) return true;
        double have = Beyond.share(server, p.getUUID());
        if (have <= 1e-6) {
            if (server.getTickCount() % 10 < 4) p.displayClientMessage(Component.translatable("message.relicforge.inside.no_font"), true);
            return true;
        }
        FleshProgress.Poured got = s.flesh.pourCrust(d, w, Math.min(have, InsideRules.POUR));
        if (got.used() <= 0) return true;
        Beyond.spendShare(p, got.used());
        s.setDirty();
        Pouring.beam(level, p, pos);
        InsideCues.crustBurn(level, Vec3.atCenterOf(pos), 0, false);
        if (!got.burnt()) {
            if (server.getTickCount() % 8 < 4) level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.4f);
            p.displayClientMessage(Component.translatable("message.relicforge.inside.poured_crust", (int) Math.round(s.flesh.burning(d, w) * 100)), true);
            return true;
        }
        // burnt through, right across
        FleshPlan.Box b = m.walls.get(w);
        int start = RingPlan.start(d);
        InsideWork.restamp(level, start + b.l0(), b.z0(), start + b.l1() - 1, b.z1() - 1, RingPlan.FLOOR, RingPlan.FLOOR + RingPlan.WALL);
        s.publish();
        double x = Inside.nearestCopy(start + b.midL(), p.getX());
        InsideCues.crustBurn(level, new Vec3(x, RingPlan.FLOOR + 1, b.midZ()), b.z1() - b.z0(), true);
        level.playSound(null, pos, SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 2f, 0.5f);
        level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 2f, 0.6f);
        Pouring.tellAll(server, Component.translatable("message.relicforge.inside.crust_burnt", d + 1));
        return true;
    }

    /** Test: every crust wall in district d burnt through. */
    static void burnAll(ServerLevel level, InsideState s, int d) {
        FleshPlan.District m = FleshPlan.of(d);
        int start = RingPlan.start(d);
        for (int w = 0; w < m.walls.size(); w++) {
            s.flesh.pourCrust(d, w, FleshPlan.CRUST);
            FleshPlan.Box b = m.walls.get(w);
            InsideWork.restamp(level, start + b.l0(), b.z0(), start + b.l1() - 1, b.z1() - 1, RingPlan.FLOOR, RingPlan.FLOOR + RingPlan.WALL);
        }
        s.setDirty();
        s.publish();
    }

    // ---- cysts -----------------------------------------------------------------------------------------------------

    /** Players passing near a whole cyst burst it (only where the Blight still holds the district). */
    static void cysts(ServerLevel level, InsideState s, List<ServerPlayer> inside) {
        int reach = (int) Math.ceil(FleshPlan.CYST_REACH);
        for (ServerPlayer p : inside) {
            if (p.isSpectator() || Bands.ring(p.getZ()) != 1 || p.getY() > RingPlan.FLOOR + 5) continue;
            int px = (int) Math.floor(p.getX()), pz = (int) Math.floor(p.getZ());
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    if (dx * dx + dz * dz > FleshPlan.CYST_REACH * FleshPlan.CYST_REACH) continue;
                    int r = RingPlan.wrap(px + dx), z = pz + dz;
                    if (Math.abs(z + 0.5) >= RingPlan.HALF) continue;
                    int d = RingPlan.district(r);
                    FleshPlan.District m = FleshPlan.of(d);
                    int i = m.cyst(RingPlan.local(r), z);
                    if (i < 0 || s.progress.districtClean(d) || !s.flesh.burstCyst(d, i, s.time)) continue;
                    burst(level, s, p, d, m, i);
                }
            }
        }
    }

    /** Cyst (d, i) bursts by {@code p}: its husk left in the floor, a gout of the Blight, and a few blighted cells. */
    static void burst(ServerLevel level, InsideState s, ServerPlayer p, int d, FleshPlan.District m, int i) {
        s.setDirty();
        FleshPlan.Box b = m.cysts.get(i);
        int start = RingPlan.start(d);
        redrawCyst(level, start, b);
        double x = Inside.nearestCopy(start + b.midL(), p.getX()), z = b.midZ();
        double rad = Math.max(b.l1() - b.l0(), b.z1() - b.z0()) / 2.0;
        InsideCues.cystBurst(level, new Vec3(x, RingPlan.FLOOR + 1, z), rad);
        level.playSound(null, BlockPos.containing(x, RingPlan.FLOOR + 1, z), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 2f, 0.5f);
        level.playSound(null, BlockPos.containing(x, RingPlan.FLOOR + 1, z), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 0.6f, 1.6f);
        if (CellSpawning.cystBorn(level, x, z, 48) >= 10) return;
        int size = (b.l1() - b.l0()) * (b.z1() - b.z0());
        int n = FleshPlan.CYST_CELLS + (size >= FleshPlan.CYST_BIG ? 1 : 0);
        for (int k = 0; k < n; k++) {
            CellMix.Kind kind = k == 2 ? CellMix.Kind.LANCER : CellMix.Kind.SWARMER;
            CellSpawning.fromCyst(level, x, z, rad, kind, d);
        }
    }

    /** Burst cysts grown back are drawn whole again. */
    static void regrow(ServerLevel level, InsideState s) {
        int[] back = s.flesh.regrow(s.time);
        if (back.length == 0) return;
        s.setDirty();
        for (int k : back) {
            int d = k / FleshPlan.MAX_CYSTS, i = k % FleshPlan.MAX_CYSTS;
            FleshPlan.District m = FleshPlan.of(d);
            if (i < m.cysts.size()) redrawCyst(level, RingPlan.start(d), m.cysts.get(i));
        }
    }

    static void redrawCyst(ServerLevel level, int start, FleshPlan.Box b) {
        InsideWork.restamp(level, start + b.l0(), b.z0(), start + b.l1() - 1, b.z1() - 1, RingPlan.FLOOR, RingPlan.FLOOR + 2);
    }

    /** Test: every cyst whole again. */
    static void regrowAll(ServerLevel level, InsideState s) {
        for (int k = 0; k < s.flesh.cystAt.length; k++) {
            if (s.flesh.cystAt[k] < 0) continue;
            s.flesh.cystAt[k] = -1;
            int d = k / FleshPlan.MAX_CYSTS, i = k % FleshPlan.MAX_CYSTS;
            FleshPlan.District m = FleshPlan.of(d);
            if (i < m.cysts.size()) redrawCyst(level, RingPlan.start(d), m.cysts.get(i));
        }
        s.setDirty();
    }

    /** What stands where {@code p} is, for the test command: the segment and its obstacle. */
    static String describe(ServerPlayer p) {
        int r = RingPlan.wrap((int) Math.floor(p.getX()));
        int d = RingPlan.district(r), l = RingPlan.local(r);
        String seg = "entry";
        for (var sg : RingPlan.layout(d).segments) if (l >= sg.l0() && l < sg.l1() && p.getZ() >= sg.z0() && p.getZ() < sg.z1()) seg = sg.type();
        Ground g = FleshPlan.of(d).ground(l, (int) Math.floor(p.getZ()));
        return seg + " (" + g.name().toLowerCase(java.util.Locale.ROOT) + " underfoot), gates " + (FleshPlan.gatesOpen(InsideState.of(p.server).time) ? "open" : "shut");
    }
}
