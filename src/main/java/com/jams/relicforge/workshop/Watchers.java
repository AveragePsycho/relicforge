package com.jams.relicforge.workshop;

import com.jams.relicforge.advancement.CodeAdvancements;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Workshop guidance T6 and T8 (Jams 2026-12-17): a station's guide pages are written into a reader's book once they've
 * met it, not only once they've worked it. Meeting it is either seeing it on the Traveller of a piece they carry, or
 * standing within 8 blocks while someone else plays its stage (a newcomer on a server learns the route by watching).
 * Both grant the display-less advancement workshop/seen/&lt;station&gt;, which the guide reads beside workshop/station/.
 */
public final class Watchers {
    private Watchers() {}

    /** How close a watcher stands, in blocks. */
    public static final double REACH = 8;

    /** The guide's name for a station: the Casting Forge's pages wait on the Casting Table. */
    static String page(String station) {
        return "relic_forge".equals(station) ? "casting_table" : station;
    }

    /** Someone opened {@code station}'s game at {@code at}: everyone else close enough has seen it worked. */
    public static void worked(ServerPlayer worker, BlockPos at, String station) {
        Vec3 c = Vec3.atCenterOf(at);
        for (ServerPlayer o : worker.serverLevel().players()) {
            if (o == worker || o.isSpectator() || o.distanceToSqr(c) > REACH * REACH) continue;
            CodeAdvancements.award(o, "workshop/seen/" + page(station));
        }
    }

    /** Every station on the Traveller of each workpiece {@code p} carries. */
    public static void carried(ServerPlayer p) {
        for (ItemStack s : p.getInventory().items) if (WorkpieceNbt.is(s)) route(p, s);
        if (WorkpieceNbt.is(p.getOffhandItem())) route(p, p.getOffhandItem());
    }

    private static void route(ServerPlayer p, ItemStack s) {
        WorkState w = WorkpieceNbt.read(s);
        for (Stage st : w.route()) CodeAdvancements.award(p, "workshop/seen/" + page(Station.next(w, st).id()));
    }
}
