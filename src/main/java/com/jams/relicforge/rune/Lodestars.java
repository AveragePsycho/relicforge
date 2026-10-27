package com.jams.relicforge.rune;

import com.jams.relicforge.backrooms.Slipstream;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rune.works.GateMouth;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lodestar Gates at work (grand works step 2, rf403; design automation/grand-runeworks-design.md 2.2): a Resonant
 * Gatehouse frame under a Lodestar (three rings of frame blocks round a core block) that opens a tear onto any place
 * fixed with a {@link Bearings Bearing}, no frame needed at the far end. Its core block holds four Lattice Ingots (one
 * framed on each side) and a Mythic shard (framed under it, the lens); two Cisterns sit on its conduit network. While a
 * tear is open its rings eat a block of ice a minute and its lens 250 mB of stilled brew, both sent in through its
 * Intakes. It never opens into the Annex, a Hold or the pocket (fold rooms and Hold floors); the Backrooms it does
 * (Jams). The tear lands on safe ground near the bearing that its carver could build on, so they must be online to open it.
 */
final class Lodestars {
    private Lodestars() {}

    /** Works settings: the bearings it keeps ("bearing0".."bearing7", each "dimension|x|y|z|up"); the pick is the gate's. */
    static final String BEARING = "bearing";

    // --- the cycle ---------------------------------------------------------------------------------------

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Gatehouses.idle(c, n);
    }

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        MinecraftServer server = c.level.getServer();
        Gatehouses.End here = Gatehouses.End.of(c.level, n.pos, n.dir);
        Gatehouses.Open mine = Gatehouses.OPEN.get(here);
        Gatehouses.End bearing = picked(n.ins);
        BlockPos core = WorksTerrain.pos(Shapes.lodestarCore(WorksTerrain.cell(n.pos)));
        String why = null;
        if (bearing == null) why = "works.relicforge.status.lode_unbearing";
        else if (c.cisterns.getOrDefault(n.ins, 0) < GrandRules.LODE_CISTERNS) why = "works.relicforge.status.lode_cisterns";
        else if (lens(c.level, core) == null) why = "works.relicforge.status.lode_core";
        else if (Bearings.closedDimension(bearing.dim()) != null || Bearings.closed(c.level, n.pos) != null) why = "works.relicforge.status.lode_forbidden";
        else if (!n.on(c.level, c.now)) why = "works.relicforge.status.gated";
        if (mine != null && (why != null || !mine.to.equals(bearing))) {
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
        // Its feeds must be in before it reaches out.
        if (mine == null || mine.reaching) {
            if (ice(m) == 0) {
                m.status = "works.relicforge.status.lode_ice";
                if (mine != null) Gatehouses.fail(c, n, mine, m.status);
                return;
            }
            // A dreg too small for a sip would block the lens for good: it burns off.
            if (!m.tank.isEmpty() && m.tank.getAmount() < GrandRules.LODE_SIP) {
                m.tank = FluidStack.EMPTY;
                c.data.setDirty();
            }
            if (!lensFed(m)) {
                m.status = "works.relicforge.status.lode_lens";
                if (mine != null) Gatehouses.fail(c, n, mine, m.status);
                return;
            }
        }
        // After a failed reach it waits a while before trying again (so it doesn't hold the far chunks loaded for nothing).
        if (mine == null && WAIT.getOrDefault(here, Long.MIN_VALUE) > c.now) return;
        if (mine == null) {
            Gatehouses.Open other = Gatehouses.heldBy(bearing);
            if (Gatehouses.OPEN.containsKey(bearing) || (other != null && !other.from.equals(here))) {
                m.status = "works.relicforge.status.gate_twin_busy";
                return;
            }
            mine = new Gatehouses.Open(here, bearing, n.ins);
            mine.tear = true;
            mine.crossing = GrandRules.LODE_CROSSING;
            Gatehouses.OPEN.put(here, mine);
        }
        mine.here = GateMouth.of(m.shape, n.face.side());
        ItemStack shard = lens(c.level, core);
        mine.seed = n.pos.asLong();
        mine.rarity = Rarity.MYTHIC.ordinal();
        mine.delivery = "";
        mine.elements = shard == null ? List.of() : List.copyOf(RelicShardItem.affinity(shard));
        ServerLevel far = server.getLevel(bearing.dim());
        if (far == null) {
            Gatehouses.fail(c, n, mine, "works.relicforge.status.lode_gone");
            return;
        }
        double apart = GrandRules.apart(n.pos.getX(), n.pos.getY(), n.pos.getZ(), c.level.dimensionType().coordinateScale(),
                bearing.pos().getX(), bearing.pos().getY(), bearing.pos().getZ(), far.dimensionType().coordinateScale());
        boolean across = far != c.level;
        String paidFor = bearing.encode();
        double open = m.gateOpen && paidFor.equals(n.ins.settings.get(Gatehouses.PAID)) ? 0 : GrandRules.lodeOpen(apart, across);
        ServerPlayer owner = server.getPlayerList().getPlayer(n.ins.owner);
        if (mine.reaching) {
            // The cheap checks before the far chunks are asked for.
            if (owner == null) {
                failReach(c, n, mine, "works.relicforge.status.lode_owner_away");
                return;
            }
            if (n.ins.charge < open) {
                failReach(c, n, mine, "works.relicforge.status.no_mana");
                return;
            }
        }
        if (!mine.ticket) {
            // Audit 2026-10-25, P3: the bearing's chunks and the landing's count in the carver's chunk budget.
            if (!ChunkHolds.fits(mine.owner, 2 * ChunkHolds.SITE)) {
                failReach(c, n, mine, "works.relicforge.status.chunk_budget");
                return;
            }
            Gatehouses.ticket(far, bearing.pos(), true);
            mine.ticket = true;
        }
        if (!far.isLoaded(bearing.pos())) {
            if (!mine.reaching) Gatehouses.fail(c, n, mine, "works.relicforge.status.lode_gone");
            else m.status = "works.relicforge.status.gate_reaching";
            return;
        }
        mine.hold = GrandRules.lodeHold(across);
        double before = n.ins.charge;
        if (mine.reaching) {
            if (Bearings.closed(far, bearing.pos()) != null) {
                failReach(c, n, mine, "works.relicforge.status.lode_forbidden");
                return;
            }
            float yaw = (float) Math.toDegrees(Math.atan2(-(bearing.pos().getX() - n.pos.getX()), bearing.pos().getZ() - n.pos.getZ()));
            Slipstream.Landing land = Slipstream.land(new Slipstream.Aim(far, bearing.pos(), yaw, bearing.pos().getY()),
                    (lv, p) -> Bearings.closed(lv, p) == null && com.jams.relicforge.cast.Casters.mayEdit(lv, owner, p, null));
            if (land == null) {
                failReach(c, n, mine, "works.relicforge.status.lode_no_ground");
                return;
            }
            mine.there = tear(land);
            mine.landing = BlockPos.containing(land.stand());
            Gatehouses.ticket(far, mine.landing, true);
            n.ins.charge -= open;
            n.ins.settings.put(Gatehouses.PAID, paidFor);
            mine.reaching = false;
            m.gateOpen = true;
            c.data.setDirty();
            c.level.playSound(null, n.pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.7f, 0.9f);
            double[] t = mine.there.centre();
            far.playSound(null, BlockPos.containing(t[0], t[1], t[2]), SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.7f, 1.3f);
            Gatehouses.draw(c.level, mine, mine.here);
            Gatehouses.draw(far, mine, mine.there);
        }
        double hold = GrandWorks.upkeep(n.ins, mine.hold) * com.jams.relicforge.core.rune.works.WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < hold) {
            WorksRuntime.syncCharge(c, n, before);
            Gatehouses.fail(c, n, mine, "works.relicforge.status.no_mana");
            return;
        }
        n.ins.charge -= hold;
        // The rings run hot: a block of ice a minute. The lens drinks its brew in sips.
        if (m.cycle % GrandRules.LODE_ICE_CYCLES == 0 && !takeIce(m)) {
            WorksRuntime.syncCharge(c, n, before);
            Gatehouses.fail(c, n, mine, "works.relicforge.status.lode_ice");
            return;
        }
        if (m.cycle % GrandRules.lodeSipCycles() == 0) {
            if (!lensFed(m)) {
                WorksRuntime.syncCharge(c, n, before);
                Gatehouses.fail(c, n, mine, "works.relicforge.status.lode_lens");
                return;
            }
            m.tank = m.tank.getAmount() <= GrandRules.LODE_SIP ? FluidStack.EMPTY : new FluidStack(m.tank, m.tank.getAmount() - GrandRules.LODE_SIP);
        }
        c.data.setDirty();
        WorksRuntime.syncCharge(c, n, before);
        m.status = "works.relicforge.status.lode_open";
    }

    /** Gates waiting after a failed reach, until when (game time). */
    private static final Map<Gatehouses.End, Long> WAIT = new java.util.HashMap<>();
    /** How long a gate waits after a failed reach. */
    private static final int RETRY_TICKS = 200;

    static void clear() {
        WAIT.clear();
    }

    /** A tear that couldn't open: it closes, says why, and waits a while before trying again. */
    private static void failReach(WorksRuntime.Cycle c, WorksRuntime.Node n, Gatehouses.Open o, String why) {
        Gatehouses.fail(c, n, o, why);
        WAIT.put(o.from, c.now + RETRY_TICKS);
    }

    /** Whether an open tear's landing is still somewhere to stand, in a place tears may open. */
    static boolean stillSafe(ServerLevel far, Gatehouses.Open o) {
        if (o.landing == null || !far.isLoaded(o.landing)) return false;
        if (Bearings.closed(far, o.landing) != null) return false;
        for (BlockPos p : new BlockPos[] {o.landing, o.landing.above()}) {
            var s = far.getBlockState(p);
            if (!s.getCollisionShape(far, p).isEmpty() || s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return false;
        }
        return true;
    }

    /**
     * The tear's opening: one wide and two tall where the landing found room for a door (behind the spot it sets you on),
     * facing that spot; with no room for one, a step behind the spot.
     */
    static GateMouth tear(Slipstream.Landing land) {
        if (land.door() != null) {
            Side normal = WorksTerrain.side(land.doorFacing());
            return new GateMouth(land.door().getX() + 0.5, land.door().getY(), land.door().getZ() + 0.5, normal, GrandRules.TEAR_W, GrandRules.TEAR_H);
        }
        Side normal = WorksTerrain.side(Direction.fromYRot(land.yaw()));
        double back = GateMouth.CLEAR + 0.3;
        return new GateMouth(land.stand().x - normal.dx * back, land.stand().y, land.stand().z - normal.dz * back, normal,
                GrandRules.TEAR_W, GrandRules.TEAR_H);
    }

    // --- its feeds and core ----------------------------------------------------------------------------

    /** Ice its rings can eat: plain, packed or blue, a block each. */
    static boolean isIce(ItemStack s) {
        return s.is(Items.ICE) || s.is(Items.PACKED_ICE) || s.is(Items.BLUE_ICE);
    }

    private static int ice(ModuleState m) {
        int n = 0;
        for (ItemStack s : m.in) if (isIce(s)) n += s.getCount();
        return n;
    }

    private static boolean takeIce(ModuleState m) {
        for (int i = 0; i < m.in.size(); i++) {
            ItemStack s = m.in.get(i);
            if (!isIce(s)) continue;
            s.shrink(1);
            if (s.isEmpty()) m.in.remove(i);
            return true;
        }
        return false;
    }

    /** Whether the lens has a sip of stilled brew waiting. */
    private static boolean lensFed(ModuleState m) {
        return WorksFluids.isBrew(m.tank) && WorksFluids.stilled(m.tank) >= 1 && m.tank.getAmount() >= GrandRules.LODE_SIP;
    }

    /** The fluids a Lodestar's lens takes: stilled brew only. */
    static boolean accepts(FluidStack f) {
        return WorksFluids.isBrew(f) && WorksFluids.stilled(f) >= 1;
    }

    /**
     * The Mythic shard framed under the core block, when a Lattice Ingot is framed on each of its four sides too; null
     * while any is missing.
     */
    static ItemStack lens(ServerLevel level, BlockPos core) {
        int ingots = 0;
        ItemStack shard = null;
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(core).inflate(1))) {
            if (!f.getPos().relative(f.getDirection().getOpposite()).equals(core)) continue;
            ItemStack held = f.getItem();
            if (f.getDirection().getAxis().isHorizontal() && held.is(ModItems.LATTICE_INGOT.get())) ingots |= 1 << f.getDirection().get2DDataValue();
            else if (f.getDirection() == Direction.DOWN && held.getItem() instanceof RelicShardItem
                    && RelicShardItem.rarity(held).map(r -> r.ordinal() >= GrandRules.LODE_LENS_RARITY).orElse(false)) shard = held;
        }
        return Integer.bitCount(ingots) >= GrandRules.LODE_INGOTS ? shard : null;
    }

    // --- bearings ------------------------------------------------------------------------------------------

    static Inscription keystoneAt(ServerLevel level, Gatehouses.End end) {
        Inscription ins = InscriptionData.get(level).get(end.pos(), end.face());
        return isLodestar(ins) ? ins : null;
    }

    static boolean isLodestar(Inscription ins) {
        return ins != null && ins.worksRole() == Works.Role.MODULE && Works.module(ins.compiled().program()) == ModuleKind.LODESTAR;
    }

    static List<Gatehouses.End> bearings(Inscription ins) {
        List<Gatehouses.End> out = new ArrayList<>();
        for (int i = 0; i < GrandRules.LODE_BEARINGS; i++) {
            Gatehouses.End e = Gatehouses.End.decode(ins.settings.get(BEARING + i));
            if (e != null) out.add(e);
        }
        return out;
    }

    private static void setBearings(Inscription ins, List<Gatehouses.End> list) {
        for (int i = 0; i < GrandRules.LODE_BEARINGS; i++) {
            if (i < list.size()) ins.settings.put(BEARING + i, list.get(i).encode());
            else ins.settings.remove(BEARING + i);
        }
        if (Gatehouses.pick(ins) >= Math.max(1, list.size())) ins.settings.put(Gatehouses.PICK, "0");
    }

    static Gatehouses.End picked(Inscription ins) {
        List<Gatehouses.End> list = bearings(ins);
        if (list.isEmpty()) return null;
        int pick = Gatehouses.pick(ins);
        return list.get(pick < list.size() ? pick : 0);
    }

    /** A written Bearing used on a Lodestar Gate's keystone: the gate keeps it (and picks it). The gate must be the player's. */
    static void addBearing(ServerPlayer player, ServerLevel level, Inscription ins, Gatehouses.End bearing) {
        if (!player.getAbilities().instabuild && !ins.owner.equals(player.getUUID())) {
            Gatehouses.tell(player, "message.relicforge.lode.not_yours");
            return;
        }
        List<Gatehouses.End> list = bearings(ins);
        int at = list.indexOf(bearing);
        if (at < 0) {
            if (list.size() >= GrandRules.LODE_BEARINGS) {
                Gatehouses.tell(player, "message.relicforge.lode.full", GrandRules.LODE_BEARINGS);
                return;
            }
            list.add(bearing);
            at = list.size() - 1;
            setBearings(ins, list);
        }
        ins.settings.put(Gatehouses.PICK, String.valueOf(at));
        InscriptionData.get(level).setDirty();
        level.playSound(null, player.blockPosition(), SoundEvents.LODESTONE_COMPASS_LOCK, SoundSource.BLOCKS, 1f, 1f);
        Gatehouses.tell(player, "message.relicforge.lode.fixed", bearing.pos().getX(), bearing.pos().getY(), bearing.pos().getZ(),
                bearing.dim().location().getPath());
    }

    /** The Works page's forget button: the picked bearing goes. */
    static void forget(ServerLevel level, BlockPos pos, Inscription ins) {
        List<Gatehouses.End> list = bearings(ins);
        if (list.isEmpty()) return;
        list.remove(Math.min(Gatehouses.pick(ins), list.size() - 1));
        setBearings(ins, list);
        ins.settings.put(Gatehouses.PICK, "0");
        InscriptionData.get(level).setDirty();
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 1f, 0.7f);
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Direction face, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        if (bearings(ins).isEmpty()) notes.add(Txt.of("works.relicforge.note.lode_bearing"));
        notes.add(Txt.of("works.relicforge.note.lode_feeds", (double) ice(m), (double) (m.tank.isEmpty() ? 0 : m.tank.getAmount())));
        Gatehouses.Open o = Gatehouses.OPEN.get(Gatehouses.End.of(level, pos, face));
        if (o != null && !o.reaching) notes.add(Txt.of("works.relicforge.note.gate_hold", Math.round(o.hold * 10) / 10.0));
        Gatehouses.End b = picked(ins);
        ServerLevel far = b == null ? null : level.getServer().getLevel(b.dim());
        if (b != null && far != null && (o == null || o.reaching)) {
            double apart = GrandRules.apart(pos.getX(), pos.getY(), pos.getZ(), level.dimensionType().coordinateScale(),
                    b.pos().getX(), b.pos().getY(), b.pos().getZ(), far.dimensionType().coordinateScale());
            notes.add(Txt.of("works.relicforge.note.lode_open", (double) Math.round(GrandRules.lodeOpen(apart, far != level))));
        }
    }

    /** Each bearing as a line for the page's picker. */
    static List<Map<String, Object>> labels(ServerLevel level, BlockPos pos, Inscription ins) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Gatehouses.End e : bearings(ins)) {
            ServerLevel far = level.getServer().getLevel(e.dim());
            double apart = far == null ? 0 : GrandRules.apart(pos.getX(), pos.getY(), pos.getZ(), level.dimensionType().coordinateScale(),
                    e.pos().getX(), e.pos().getY(), e.pos().getZ(), far.dimensionType().coordinateScale());
            out.add(Txt.of("works.relicforge.gate.link", Txt.lit(e.dim().location().getPath()), (double) e.pos().getX(), (double) e.pos().getY(),
                    (double) e.pos().getZ(), (double) Math.round(apart)));
        }
        return out;
    }
}
