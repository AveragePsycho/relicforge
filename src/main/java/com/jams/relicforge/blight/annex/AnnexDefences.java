package com.jams.relicforge.blight.annex;

import com.jams.relicforge.blight.Defences;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.core.blight.works.Defence;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An Annex region's lens turrets (part 5, step 4): the Masts' and the Mast Forest's pickets. They act as a Hive's do
 * (charge, hold, fire), at anyone in the region in their sight; keeping low halves how far they see. A turret locking
 * on to you is noise: Attention climbs.
 */
final class AnnexDefences {
    private AnnexDefences() {}

    /** Every turret of a region (world positions), by cell; those near a player at the last look; who they may act at. */
    private static final Map<Integer, List<BlockPos>> ALL = new HashMap<>();
    private static final Map<Integer, List<BlockPos>> NEAR = new HashMap<>();
    private static final Map<Integer, List<ServerPlayer>> FOES = new HashMap<>();

    /** A region's turret state's key in {@link Defences} (well away from any Hive's or Hold floor's). */
    static long key(int cell) {
        return -0xA22E_0000L - cell;
    }

    /** Once a second, for a region with players: which turrets are near anyone, and at whom they may act. */
    static void second(ServerLevel annex, Breaches.Region r, List<ServerPlayer> here, long now) {
        List<BlockPos> all = ALL.computeIfAbsent(r.cell, c -> {
            int[] o = AnnexRegions.centre(c);
            List<BlockPos> got = new ArrayList<>();
            for (int[] t : r.plan().turrets()) got.add(new BlockPos(o[0] + t[0], t[1], o[1] + t[2]));
            return got;
        });
        double reach = Defence.TURRET_RANGE + 8;
        List<BlockPos> near = new ArrayList<>();
        int[] o = AnnexRegions.centre(r.cell);
        for (BlockPos t : all) {
            // A blinded Crown's forest sees nothing (step 4b).
            if (r.blind && r.plan().district(t.getX() - o[0], t.getZ() - o[1]) == com.jams.relicforge.core.blight.annex.AnnexPlan.District.MAST_FOREST) continue;
            for (ServerPlayer p : here) {
                if (p.distanceToSqr(t.getX() + 0.5, t.getY() + 0.5, t.getZ() + 0.5) < reach * reach) {
                    near.add(t);
                    break;
                }
            }
        }
        List<ServerPlayer> foes = new ArrayList<>();
        for (ServerPlayer p : here) if (!p.isCreative() && !p.isSpectator() && !r.inBubble(p.position(), now)) foes.add(p);
        if (near.isEmpty() || foes.isEmpty() || r.collapsed) {
            idle(annex, r.cell);
            return;
        }
        NEAR.put(r.cell, near);
        FOES.put(r.cell, foes);
    }

    /** Every tick: the near turrets of every region with someone in their way. */
    static void tick(MinecraftServer server) {
        if (NEAR.isEmpty()) return;
        ServerLevel annex = server.getLevel(Breaches.ANNEX);
        if (annex == null) return;
        Breaches b = Breaches.of(server);
        long now = annex.getGameTime();
        for (Breaches.Region r : b.regions()) {
            List<BlockPos> near = NEAR.get(r.cell);
            List<ServerPlayer> foes = FOES.get(r.cell);
            if (near == null || foes == null) continue;
            foes.removeIf(p -> !p.isAlive() || p.level() != annex || p.isRemoved());
            if (foes.isEmpty()) continue;
            int strain = com.jams.relicforge.core.blight.annex.AnnexPlan.strain(r.tier) + r.attention.strain();
            List<ServerPlayer> seen = Defences.annex(annex, key(r.cell), Aspect.ANNEX.colour, strain, near, foes,
                    p -> Defence.TURRET_RANGE * (p.isShiftKeyDown() ? 0.5 : 1), now);
            for (ServerPlayer p : seen) {
                if (r.inBubble(p.position(), now)) continue;
                r.attention.noise(Attention.Noise.SIGHT);
                p.displayClientMessage(Component.translatable("annex.relicforge.seen"), true);
            }
        }
    }

    /** Nobody for a region's turrets to act at: any lock they held lets go, and they're no longer ticked. */
    static void idle(ServerLevel annex, int cell) {
        List<BlockPos> near = NEAR.remove(cell);
        FOES.remove(cell);
        if (near == null) return;
        for (BlockPos p : near) {
            if (annex.isLoaded(p) && annex.getBlockEntity(p) instanceof com.jams.relicforge.blight.block.BlightTurretBlockEntity be && be.target >= 0) {
                be.target = -1;
                be.held = null;
                be.sync();
            }
        }
    }

    /** The server stopped: everything is forgotten (another world may reuse the cells). */
    static void clearAll() {
        for (Integer cell : List.copyOf(ALL.keySet())) Defences.forget(key(cell));
        for (Integer cell : List.copyOf(NEAR.keySet())) Defences.forget(key(cell));
        ALL.clear();
        NEAR.clear();
        FOES.clear();
    }

    /** A region closed: its turrets are forgotten. */
    static void forget(int cell) {
        ALL.remove(cell);
        NEAR.remove(cell);
        FOES.remove(cell);
        Defences.forget(key(cell));
    }
}
