package com.jams.relicforge.rune;

import com.jams.relicforge.backrooms.Slipstream;
import com.jams.relicforge.core.interstice.SeamPlan;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.GateMouth;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.interstice.IntersticeData;
import com.jams.relicforge.interstice.IntersticeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Seam Gate (Nether/End step 8, design 4b.2): a Gatehouse with the Dragon Egg as its keystone (the egg set on the
 * keystone block, or framed on it). It needs no twin: it tears open onto the island of any Seam its carver has crossed
 * (picked on its Works page), and anyone may walk through it, so with one egg a world has one, a town-square build
 * the whole server uses to reach the Interstice's Seams. Crossing the Stitch on the far side is as it always is (one a
 * day, the toll). It pays a Gatehouse's opening and half its hold, as a frame on a Seam does.
 */
final class SeamGates {
    private SeamGates() {}

    /** Whether the Gatehouse whose keystone is at {@code pos} has the Dragon Egg set on it. */
    static boolean egged(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (level.getBlockState(p).is(Blocks.DRAGON_EGG)) return true;
        }
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(pos) && f.getItem().is(Items.DRAGON_EGG)) return true;
        }
        return false;
    }

    /** The Seam a known Strand ("i,j,way") carries, or null. */
    @Nullable
    static SeamPlan.Seam seam(StrandWeb web, String key) {
        String[] p = key.split(",");
        if (p.length != 3) return null;
        try {
            StrandWeb.Strand s = web.strand(Integer.parseInt(p[0]), Integer.parseInt(p[1]), StrandWeb.Way.valueOf(p[2]));
            return s == null ? null : SeamPlan.of(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The Seams its carver has crossed, as gate ends (their islands' middles in the End). */
    static List<Gatehouses.End> ends(MinecraftServer server, Inscription ins) {
        List<Gatehouses.End> out = new ArrayList<>();
        ServerLevel end = server.getLevel(Level.END);
        if (end == null) return out;
        StrandWeb web = IntersticeWorld.web(end.getSeed());
        for (String k : IntersticeData.of(server).known(ins.owner)) {
            SeamPlan.Seam s = seam(web, k);
            if (s != null) out.add(new Gatehouses.End(Level.END, new BlockPos(s.ix(), s.top() + 1, s.iz()), Direction.UP));
        }
        return out;
    }

    @Nullable
    static Gatehouses.End picked(MinecraftServer server, Inscription ins) {
        List<Gatehouses.End> list = ends(server, ins);
        if (list.isEmpty()) return null;
        int pick = Gatehouses.pick(ins);
        return list.get(pick < list.size() ? pick : 0);
    }

    /** A Seam Gate's cycle: open onto the picked Seam, hold, or close. */
    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        MinecraftServer server = c.level.getServer();
        Gatehouses.End here = Gatehouses.End.of(c.level, n.pos, n.dir);
        Gatehouses.Open mine = Gatehouses.OPEN.get(here);
        Gatehouses.End seam = picked(server, n.ins);
        String why = null;
        if (seam == null) why = "works.relicforge.status.seam_gate_none";
        else if (!n.on(c.level, c.now)) why = "works.relicforge.status.gated";
        if (mine != null && (why != null || !mine.to.equals(seam) || !mine.seam)) {
            Gatehouses.close(server, mine, true);
            mine = null;
            m.gateOpen = false;
            c.data.setDirty();
        }
        if (why != null) {
            m.status = why;
            if (m.gateOpen) {
                m.gateOpen = false;
                c.data.setDirty();
            }
            return;
        }
        if (mine == null) {
            if (Gatehouses.OPEN.containsKey(seam) || Gatehouses.heldBy(seam) != null) {
                m.status = "works.relicforge.status.gate_twin_busy";
                return;
            }
            mine = new Gatehouses.Open(here, seam, n.ins);
            mine.tear = true;
            mine.seam = true;
            Gatehouses.OPEN.put(here, mine);
        }
        mine.here = GateMouth.of(m.shape, n.face.side());
        mine.seed = n.pos.asLong();
        mine.rarity = Rarity.MYTHIC.ordinal();
        mine.delivery = "";
        mine.elements = List.of("void", "spatial");
        ServerLevel far = server.getLevel(seam.dim());
        if (far == null) {
            Gatehouses.fail(c, n, mine, "works.relicforge.status.gate_twin_gone");
            return;
        }
        if (!mine.ticket) {
            if (!ChunkHolds.fits(mine.owner, 2 * ChunkHolds.SITE)) {
                Gatehouses.fail(c, n, mine, "works.relicforge.status.chunk_budget");
                return;
            }
            Gatehouses.ticket(far, seam.pos(), true);
            mine.ticket = true;
        }
        if (!far.isLoaded(seam.pos())) {
            if (!mine.reaching) Gatehouses.fail(c, n, mine, "works.relicforge.status.gate_twin_gone");
            else m.status = "works.relicforge.status.gate_reaching";
            return;
        }
        double apart = GrandRules.apart(n.pos.getX(), n.pos.getY(), n.pos.getZ(), c.level.dimensionType().coordinateScale(),
                seam.pos().getX(), seam.pos().getY(), seam.pos().getZ(), far.dimensionType().coordinateScale());
        mine.hold = GrandRules.gateHold(apart, far != c.level) * Gatehouses.SEAM_HOLD;
        double before = n.ins.charge;
        if (mine.reaching) {
            double open = m.gateOpen && seam.encode().equals(n.ins.settings.get(Gatehouses.PAID)) ? 0 : GrandRules.GATE_OPEN;
            if (n.ins.charge < open) {
                m.status = "works.relicforge.status.no_mana";
                return;
            }
            float yaw = (float) Math.toDegrees(Math.atan2(-(seam.pos().getX() - n.pos.getX()), seam.pos().getZ() - n.pos.getZ()));
            Slipstream.Landing land = Slipstream.land(new Slipstream.Aim(far, seam.pos(), yaw, seam.pos().getY()), (lv, p) -> true);
            if (land == null) {
                Gatehouses.fail(c, n, mine, "works.relicforge.status.lode_no_ground");
                return;
            }
            mine.there = Lodestars.tear(land);
            mine.landing = BlockPos.containing(land.stand());
            Gatehouses.ticket(far, mine.landing, true);
            n.ins.charge -= open;
            n.ins.settings.put(Gatehouses.PAID, seam.encode());
            mine.reaching = false;
            m.gateOpen = true;
            c.data.setDirty();
            c.level.playSound(null, n.pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.7f, 0.7f);
            double[] t = mine.there.centre();
            far.playSound(null, BlockPos.containing(t[0], t[1], t[2]), SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.7f, 0.9f);
            Gatehouses.draw(c.level, mine, mine.here);
            Gatehouses.draw(far, mine, mine.there);
            for (ServerPlayer p : c.level.getEntitiesOfClass(ServerPlayer.class, new AABB(n.pos).inflate(16))) {
                com.jams.relicforge.interstice.NetherEndDeeds.award(p, "interstice/seam_gate");
            }
        }
        double hold = mine.hold * com.jams.relicforge.core.rune.works.WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < hold) {
            WorksRuntime.syncCharge(c, n, before);
            Gatehouses.fail(c, n, mine, "works.relicforge.status.no_mana");
            return;
        }
        n.ins.charge -= hold;
        c.data.setDirty();
        WorksRuntime.syncCharge(c, n, before);
        m.status = "works.relicforge.status.seam_gate_open";
    }

    static void notes(ServerLevel level, Inscription ins, List<Map<String, Object>> notes) {
        notes.add(Txt.of("works.relicforge.note.seam_gate"));
        if (ends(level.getServer(), ins).isEmpty()) notes.add(Txt.of("works.relicforge.note.seam_gate_none"));
    }

    /** Each Seam as a line for the page's picker: its room and where its island is. */
    static List<Map<String, Object>> labels(ServerLevel level, Inscription ins) {
        List<Map<String, Object>> out = new ArrayList<>();
        ServerLevel end = level.getServer().getLevel(Level.END);
        if (end == null) return out;
        StrandWeb web = IntersticeWorld.web(end.getSeed());
        for (String k : IntersticeData.of(level.getServer()).known(ins.owner)) {
            SeamPlan.Seam s = seam(web, k);
            if (s == null) continue;
            out.add(Txt.of("works.relicforge.gate.seam", Txt.lit(com.jams.relicforge.interstice.BlightRoad.roomName(s.room())), (double) s.ix(), (double) s.iz()));
        }
        return out;
    }
}
