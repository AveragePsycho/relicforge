package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.rune.ArrayClock;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Grooves;
import com.jams.relicforge.core.rune.works.ManaFlow;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.TransitPacket;
import com.jams.relicforge.network.WorksFxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runeworks at work: once a cycle ({@link WorksRules#CYCLE_TICKS}) each level's works faces in ticking chunks run.
 * Modules check their shape and work through their buffers; Intakes pull from containers in front; Outflows push
 * into containers in front, into an Intake pressed face to face, or along channels to Intakes (the nearest that can
 * take it, in turn with Split, Overflow ones last); conduit networks move Mana from Kilns to spenders to Cisterns;
 * Anchors pay to keep their chunks loaded. Items in channels arrive tick by tick ({@link WorksData}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorksRuntime {
    private WorksRuntime() {}

    /** Items a port moves each cycle. */
    static final int PORT_ITEMS = 16;
    /** Transits shown moving to clients each cycle, per level. */
    static final int SHOWN = 24;
    /** Destinations a Split outflow shares one cycle's items between. */
    static final int SPLIT_WAYS = 4;

    /** Anchors keeping chunks loaded, per level: keystone id to its block. */
    private static final Map<ResourceKey<Level>, Map<Long, BlockPos>> ANCHORED = new HashMap<>();

    public static void init() {
        // Tickets come back with the world; keep only those whose block still carries an Anchor keystone.
        ForgeChunkManager.setForcedChunkLoadingCallback(RelicForge.MODID, (level, helper) -> {
            InscriptionData data = InscriptionData.get(level);
            for (BlockPos pos : List.copyOf(helper.getBlockTickets().keySet())) {
                boolean anchor = false;
                for (Direction d : Direction.values()) {
                    Inscription ins = data.get(pos, d);
                    if (ins != null && ins.live() && Works.module(ins.compiled().program()) == ModuleKind.ANCHOR) anchor = true;
                }
                if (anchor && ServerConfig.runeworksAnchors()) {
                    ANCHORED.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(ArrayRuntime.id(pos, Direction.UP), pos);
                } else {
                    helper.removeAllTickets(pos);
                }
            }
        });
    }

    /** One works face this cycle. */
    static final class Node {
        final BlockPos pos;
        final Direction dir;
        final Cell.Face face;
        final Inscription ins;
        final Works.Role role;
        final Program p;
        final long id;
        Boolean on;
        List<ItemStack> frames;

        Node(InscriptionData.Face f, Works.Role role) {
            this.pos = f.pos();
            this.dir = f.face();
            this.face = WorksTerrain.face(f.pos(), f.face());
            this.ins = f.inscription();
            this.role = role;
            this.p = ins.compiled().program();
            this.id = ArrayRuntime.id(pos, dir);
        }

        /** Its gating triggers hold (or it has none). */
        boolean on(ServerLevel level, long now) {
            if (on == null) {
                if (p.triggers().isEmpty()) on = true;
                else {
                    ArrayRuntime.Sense sense = new ArrayRuntime.Sense(level, pos, dir, p, ins, now);
                    on = ArrayClock.holds(p, sense::holds);
                }
            }
            return on;
        }

        /** What a Filter lets through: the items framed on its block (none framed: everything). */
        boolean passes(ServerLevel level, ItemStack stack) {
            if (!Works.filtered(p)) return true;
            if (frames == null) {
                frames = new ArrayList<>();
                for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
                    if (!f.getPos().relative(f.getDirection().getOpposite()).equals(pos) || f.getItem().isEmpty()) continue;
                    frames.add(f.getItem());
                }
            }
            if (frames.isEmpty()) return true;
            for (ItemStack f : frames) {
                if (f.hasTag() ? ItemStack.isSameItemSameTags(f, stack) : ItemStack.isSameItem(f, stack)) return true;
            }
            return false;
        }

        ModuleKind kind() {
            return Works.module(p);
        }
    }

    /** One level's works as this cycle found them. */
    static final class Cycle {
        final ServerLevel level;
        final InscriptionData data;
        final WorksData transit;
        final WorksTerrain terrain;
        final long now;
        final Map<Cell.Face, Node> byFace = new LinkedHashMap<>();
        final List<Node> modules = new ArrayList<>(), intakes = new ArrayList<>(), outflows = new ArrayList<>();
        final Set<Cell.Face> channels = new HashSet<>(), conduits = new LinkedHashSet<>();
        /** Every block of each formed module, to its keystone. */
        final Map<Cell, Node> moduleAt = new HashMap<>();
        /** Ports past their module's cap: carved, but idle. */
        final Set<Node> spare = new HashSet<>();
        final Map<Long, Integer> bound;
        final Map<Long, Integer> leaving;
        final Set<Node> worked = new HashSet<>();
        /** The last item each keystone worked this cycle, for its particles. */
        final Map<Long, ItemStack> lastWorked = new HashMap<>();
        int shown;

        Cycle(ServerLevel level, InscriptionData data, WorksData transit, long now) {
            this.level = level;
            this.data = data;
            this.transit = transit;
            this.terrain = new WorksTerrain(level);
            this.now = now;
            this.bound = transit.bound();
            this.leaving = transit.leaving();
        }

        /** The module whose blocks include {@code pos}'s, or null. */
        Node module(BlockPos pos) {
            return moduleAt.get(WorksTerrain.cell(pos));
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        WorksData transit = WorksData.get(level);
        if (!transit.transits.isEmpty()) arrive(level, transit, now);
        if (now % WorksRules.CYCLE_TICKS != 0) return;
        InscriptionData data = InscriptionData.get(level);
        Map<Long, BlockPos> anchored = ANCHORED.get(level.dimension());
        if (data.isEmpty() && (anchored == null || anchored.isEmpty())) return;
        cycle(new Cycle(level, data, transit, now));
    }

    private static void cycle(Cycle c) {
        for (InscriptionData.Face f : c.data.all()) {
            Works.Role role = f.inscription().worksRole();
            if (role == null || !c.level.isPositionEntityTicking(f.pos())) continue;
            Node n = new Node(f, role);
            c.byFace.put(n.face, n);
            switch (role) {
                case MODULE -> c.modules.add(n);
                case INTAKE -> c.intakes.add(n);
                case OUTFLOW -> c.outflows.add(n);
                case CHANNEL -> c.channels.add(n.face);
                case CONDUIT -> c.conduits.add(n.face);
            }
        }
        for (Node n : c.modules) shape(c, n);
        capPorts(c);
        for (Node n : c.intakes) pull(c, n);
        for (Node n : c.modules) run(c, n);
        for (Node n : c.outflows) push(c, n);
        mana(c);
        anchors(c);
        for (Node n : c.worked) fx(c, n);
    }

    // --- modules -------------------------------------------------------------------------------------

    private static void shape(Cycle c, Node n) {
        ModuleState m = n.ins.module == null ? (n.ins.module = new ModuleState()) : n.ins.module;
        if (m.shape == null || ++m.sinceShaped >= WorksRules.RESHAPE_CYCLES) {
            Shapes.Shape was = m.shape;
            m.shape = Shapes.find(n.kind(), c.terrain, n.face.cell(), n.face.side());
            m.sinceShaped = 0;
            // Formed or broken: clients redraw its moving part.
            if (was == null || was.ok() != m.shape.ok() || was.size() != m.shape.size()) InscriptionService.sync(c.level, n.pos, n.dir);
        }
        if (!m.shape.ok()) {
            m.status = "works.relicforge.problem." + m.shape.problem();
            return;
        }
        for (Cell b : m.shape.blocks()) c.moduleAt.putIfAbsent(b, n);
        c.moduleAt.put(n.face.cell(), n);
    }

    /** A module takes as many ports as its tier allows; the rest (in carving order of their faces) stand idle. */
    private static void capPorts(Cycle c) {
        Map<Node, List<Node>> ports = new HashMap<>();
        for (List<Node> list : List.of(c.intakes, c.outflows)) {
            for (Node p : list) {
                Node m = c.module(p.pos);
                if (m != null) ports.computeIfAbsent(m, k -> new ArrayList<>()).add(p);
            }
        }
        ports.forEach((m, list) -> {
            int cap = Works.PORTS_BY_TIER[m.ins.module.shape.tier()];
            list.sort(Comparator.comparingLong(p -> p.id));
            for (int i = cap; i < list.size(); i++) c.spare.add(list.get(i));
        });
    }

    /** The Mana a keystone can hold. */
    static double cap(Inscription ins) {
        double slate = SlatePanel.MAX_CHARGE[ins.awl.rank()];
        ModuleKind kind = ins.live() ? Works.module(ins.compiled().program()) : null;
        if (kind == null || ins.module == null || ins.module.shape == null || !ins.module.shape.ok()) return slate;
        return WorksRules.keystoneCap(kind, ins.module.shape.size(), slate);
    }

    private static void run(Cycle c, Node n) {
        ModuleState m = n.ins.module;
        m.cycle++;
        m.worked[m.cycle % m.worked.length] = 0;
        if (!m.shape.ok() || !n.kind().handlesItems) return;
        if (!n.on(c.level, c.now)) {
            m.status = "works.relicforge.status.gated";
            return;
        }
        double rate = WorksRules.rate(n.kind(), m.shape.size(), m.shape.tier());
        m.progress += rate;
        double before = n.ins.charge, cap = cap(n.ins);
        int worked = 0;
        String status = "works.relicforge.status.working";
        ItemStack last = ItemStack.EMPTY;
        int passes = 0, skips = 0;
        while (m.progress >= 1) {
            if (m.in.isEmpty()) {
                status = worked > 0 ? status : "works.relicforge.status.idle";
                break;
            }
            if (m.roomOut() <= 0) {
                status = "works.relicforge.status.blocked";
                break;
            }
            ItemStack one = m.in.get(0).copyWithCount(1);
            WorksOps.Outcome o = WorksOps.work(c.level, n.kind(), one);
            if (o == null) {
                // Nothing it can do: it passes through, and costs no time.
                ModuleState.add(m.out, ModuleState.takeOne(m.in));
                if (++passes > WorksRules.BUFFER) break;
                continue;
            }
            double mana = o.mana();
            int heat = o.heat();
            String stuck = null;
            if (heat > 0) {
                // Smelting: on banked heat if there's enough, else on Mana.
                if (m.heat >= heat) mana = 0;
                else heat = 0;
            } else if (heat < 0 && m.heat >= WorksRules.MAX_HEAT) {
                stuck = "works.relicforge.status.hot";
            }
            if (mana > 0 && n.ins.charge < mana) stuck = "works.relicforge.status.no_mana";
            // Burning into Mana goes ahead while there's any room; what won't fit is lost.
            if (mana < 0 && n.ins.charge >= cap) stuck = "works.relicforge.status.full";
            if (stuck != null) {
                // That item can't be worked now: the next kind in line may (a coal behind ore that has no Mana to smelt).
                status = stuck;
                if (++skips >= m.in.size()) break;
                m.in.add(m.in.remove(0));
                continue;
            }
            skips = 0;
            status = "works.relicforge.status.working";
            n.ins.charge = Math.max(0, Math.min(Math.max(cap, n.ins.charge), n.ins.charge - mana));
            m.heat = Math.max(0, Math.min(WorksRules.MAX_HEAT, m.heat - heat));
            ModuleState.takeOne(m.in);
            for (ItemStack out : o.out()) ModuleState.add(m.out, out);
            m.progress -= 1;
            worked++;
            last = one;
        }
        // Time doesn't bank while it waits.
        m.progress = Math.min(m.progress, Math.max(1, rate));
        m.status = status;
        m.worked[m.cycle % m.worked.length] = worked;
        if (worked > 0) {
            c.worked.add(n);
            c.lastWorked.put(n.id, last);
        }
        if (worked > 0 || passes > 0) c.data.setDirty();
        syncCharge(c, n, before);
    }

    /** Tells clients when a keystone's charge has moved enough to show. */
    private static void syncCharge(Cycle c, Node n, double before) {
        double cap = Math.max(1, cap(n.ins));
        if (Math.floor(before / cap * 50) != Math.floor(n.ins.charge / cap * 50)) {
            c.data.setDirty();
            InscriptionService.sync(c.level, n.pos, n.dir);
        }
    }

    // --- ports ---------------------------------------------------------------------------------------

    /** A port's container: the one it's carved on (when it's not part of a module). */
    private static IItemHandler container(Cycle c, Node port) {
        return Machines.items(c.level, port.pos, port.dir);
    }

    /** An Intake pulls from the container in front of it. */
    private static void pull(Cycle c, Node n) {
        if (c.spare.contains(n) || !n.on(c.level, c.now)) return;
        IItemHandler from = Machines.items(c.level, n.pos.relative(n.dir), n.dir.getOpposite());
        if (from == null) return;
        Node module = c.module(n.pos);
        IItemHandler own = module == null ? container(c, n) : null;
        if (module == null && own == null) return;
        int left = PORT_ITEMS;
        for (int slot = 0; slot < from.getSlots() && left > 0; slot++) {
            ItemStack can = from.extractItem(slot, left, true);
            if (can.isEmpty() || !n.passes(c.level, can)) continue;
            int take;
            if (module != null) {
                if (!module.kind().handlesItems) return;
                take = Math.min(can.getCount(), module.ins.module.roomIn() - bound(c, module));
            } else {
                take = can.getCount() - ItemHandlerHelper.insertItemStacked(own, can, true).getCount();
            }
            if (take <= 0) continue;
            ItemStack got = from.extractItem(slot, take, false);
            if (module != null) ModuleState.add(module.ins.module.in, got);
            else {
                ItemStack back = ItemHandlerHelper.insertItemStacked(own, got, false);
                if (!back.isEmpty()) back = ItemHandlerHelper.insertItemStacked(from, back, false);
                if (!back.isEmpty()) Block.popResource(c.level, n.pos.relative(n.dir), back);
            }
            left -= got.getCount();
            c.data.setDirty();
        }
    }

    /** How many of {@code stack} the Intake {@code n} could take now (its module's room, or its container's). */
    private static int room(Cycle c, Node n, ItemStack stack) {
        if (c.spare.contains(n) || !n.on(c.level, c.now) || !n.passes(c.level, stack)) return 0;
        Node module = c.module(n.pos);
        if (module != null) {
            if (!module.kind().handlesItems) return 0;
            return Math.max(0, Math.min(stack.getCount(), module.ins.module.roomIn() - bound(c, module)));
        }
        IItemHandler own = container(c, n);
        if (own == null) return 0;
        // Room for what's already on its way as well as this.
        int bound = c.bound.getOrDefault(n.id, 0);
        ItemStack all = stack.copyWithCount(stack.getCount() + bound);
        int fits = all.getCount() - ItemHandlerHelper.insertItemStacked(own, all, true).getCount();
        return Math.max(0, Math.min(stack.getCount(), fits - bound));
    }

    /** Items on their way to any of {@code module}'s Intakes. */
    private static int bound(Cycle c, Node module) {
        int n = 0;
        for (Node in : c.intakes) if (c.module(in.pos) == module) n += c.bound.getOrDefault(in.id, 0);
        return n;
    }

    /** Puts {@code stack} into the module or container of the Intake at {@code pos, dir}; returns what wouldn't go. */
    private static ItemStack into(ServerLevel level, InscriptionData data, BlockPos pos, Direction dir, ItemStack stack) {
        Inscription ins = data.get(pos, dir);
        if (ins == null || ins.worksRole() != Works.Role.INTAKE) return stack;
        // The module it's part of: any keystone near enough whose shape holds this block.
        Inscription module = moduleOf(level, data, pos);
        if (module != null) {
            // Room was kept for it when it set off; if two intakes filled the same module meanwhile, it still goes in.
            ModuleState.add(module.module.in, stack);
            data.setDirty();
            return ItemStack.EMPTY;
        }
        IItemHandler own = Machines.items(level, pos, dir);
        return own == null ? stack : ItemHandlerHelper.insertItemStacked(own, stack, false);
    }

    /** The formed module keystone whose shape includes {@code pos}, looked up from the last cycle's shapes. */
    private static Inscription moduleOf(ServerLevel level, InscriptionData data, BlockPos pos) {
        Cell cell = WorksTerrain.cell(pos);
        for (InscriptionData.Face f : nearby(data, pos)) {
            Inscription ins = f.inscription();
            if (ins.worksRole() != Works.Role.MODULE) continue;
            ModuleKind kind = Works.module(ins.compiled().program());
            if (kind == null || !kind.handlesItems) continue;
            if (ins.module == null) ins.module = new ModuleState();
            if (ins.module.shape == null) {
                // Not looked over since the world loaded: do it now, so what arrives before the first cycle isn't dropped.
                Cell.Face at = WorksTerrain.face(f.pos(), f.face());
                ins.module.shape = Shapes.find(kind, new WorksTerrain(level), at.cell(), at.side());
                ins.module.sinceShaped = 0;
            }
            if (!ins.module.shape.ok()) continue;
            if (f.pos().equals(pos) || ins.module.shape.blocks().contains(cell)) return ins;
        }
        return null;
    }

    /** Faces carved in the chunks round {@code pos}'s (a module is never wider than that). */
    private static List<InscriptionData.Face> nearby(InscriptionData data, BlockPos pos) {
        List<InscriptionData.Face> out = new ArrayList<>();
        ChunkPos c = new ChunkPos(pos);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) out.addAll(data.inChunk(ChunkPos.asLong(c.x + dx, c.z + dz)));
        }
        return out;
    }

    /** An Outflow sends what its module made (or its container holds) on its way. */
    private static void push(Cycle c, Node n) {
        if (c.spare.contains(n) || !n.on(c.level, c.now)) return;
        Node module = c.module(n.pos);
        IItemHandler own = module == null ? container(c, n) : null;
        if (module == null && own == null) return;
        if (module != null && !module.kind().handlesItems) return;
        if (Works.overflow(n.p) && !(module != null ? module.ins.module.roomOut() <= WorksRules.BUFFER / 4 : full(own))) return;
        int budget = Math.min(PORT_ITEMS, WorksRules.MAX_TRANSIT - c.leaving.getOrDefault(n.id, 0));
        if (budget <= 0) return;
        ItemStack batch = take(c, n, module, own, budget, true);
        if (batch.isEmpty()) return;

        // Straight into a container in front, or an Intake pressed face to face.
        BlockPos front = n.pos.relative(n.dir);
        Node facing = c.byFace.get(new Cell.Face(WorksTerrain.cell(front), WorksTerrain.side(n.dir.getOpposite())));
        if (facing != null && facing.role == Works.Role.INTAKE) {
            int room = room(c, facing, batch);
            if (room > 0) {
                ItemStack moved = take(c, n, module, own, room, false);
                ItemStack back = into(c.level, c.data, facing.pos, facing.dir, moved);
                giveBack(c, n, module, own, back);
                c.worked.add(facing);
            }
            return;
        }
        IItemHandler ahead = Machines.items(c.level, front, n.dir.getOpposite());
        if (ahead != null && c.module(front) == null) {
            int fits = batch.getCount() - ItemHandlerHelper.insertItemStacked(ahead, batch, true).getCount();
            if (fits > 0) {
                ItemStack moved = take(c, n, module, own, fits, false);
                giveBack(c, n, module, own, ItemHandlerHelper.insertItemStacked(ahead, moved, false));
            }
            return;
        }

        // Along channels to Intakes.
        Map<Cell.Face, List<Cell.Face>> routes = new LinkedHashMap<>();
        for (List<Cell.Face> r : Grooves.routes(n.face, c.channels::contains,
                f -> c.byFace.containsKey(f) && c.byFace.get(f).role == Works.Role.INTAKE && !f.equals(n.face), c.terrain, WorksRules.ROUTE_LIMIT)) {
            routes.put(r.get(r.size() - 1), r);
        }
        if (routes.isEmpty()) return;
        List<Node> firsts = new ArrayList<>(), lasts = new ArrayList<>();
        for (Cell.Face end : routes.keySet()) {
            Node in = c.byFace.get(end);
            // Never back into the module it came out of.
            if (module != null && c.module(in.pos) == module) continue;
            (Works.overflow(in.p) ? lasts : firsts).add(in);
        }
        List<Node> order = new ArrayList<>(firsts);
        if (Works.split(n.p) && order.size() > 1) {
            int k = Math.floorMod(n.ins.turn++, order.size());
            List<Node> rotated = new ArrayList<>(order.subList(k, order.size()));
            rotated.addAll(order.subList(0, k));
            order = rotated;
        }
        order.addAll(lasts);
        int ways = Works.split(n.p) ? Math.max(1, Math.min(SPLIT_WAYS, firsts.size())) : 1;
        int share = Math.max(1, (batch.getCount() + ways - 1) / ways);
        int left = batch.getCount();
        for (Node dest : order) {
            if (left <= 0) break;
            int want = Math.min(left, Works.split(n.p) && firsts.contains(dest) ? share : left);
            int room = room(c, dest, batch.copyWithCount(want));
            if (room <= 0) continue;
            ItemStack moved = take(c, n, module, own, room, false);
            if (moved.isEmpty()) break;
            send(c, n, dest, routes.get(dest.face), moved);
            left -= moved.getCount();
        }
    }

    /** Up to {@code max} of the first item a port may pass, off its module's output or out of its container. */
    private static ItemStack take(Cycle c, Node n, Node module, IItemHandler own, int max, boolean simulate) {
        if (module != null) {
            List<ItemStack> out = module.ins.module.out;
            for (int i = 0; i < out.size(); i++) {
                ItemStack s = out.get(i);
                if (s.isEmpty() || !n.passes(c.level, s)) continue;
                int k = Math.min(max, s.getCount());
                if (simulate) return s.copyWithCount(k);
                ItemStack got = s.split(k);
                if (s.isEmpty()) out.remove(i);
                c.data.setDirty();
                return got;
            }
            return ItemStack.EMPTY;
        }
        for (int slot = 0; slot < own.getSlots(); slot++) {
            ItemStack can = own.extractItem(slot, max, true);
            if (can.isEmpty() || !n.passes(c.level, can)) continue;
            return simulate ? can : own.extractItem(slot, can.getCount(), false);
        }
        return ItemStack.EMPTY;
    }

    private static void giveBack(Cycle c, Node n, Node module, IItemHandler own, ItemStack back) {
        if (back.isEmpty()) return;
        if (module != null) {
            ModuleState.add(module.ins.module.out, back);
            return;
        }
        ItemStack left = ItemHandlerHelper.insertItemStacked(own, back, false);
        if (!left.isEmpty()) Block.popResource(c.level, n.pos.relative(n.dir), left);
    }

    private static boolean full(IItemHandler h) {
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    /** {@code stack} sets off along {@code path} for {@code dest}. */
    private static void send(Cycle c, Node from, Node dest, List<Cell.Face> path, ItemStack stack) {
        long arrive = c.now + (long) WorksRules.HOP_TICKS * Math.max(1, path.size() - 1);
        c.transit.add(new WorksData.Transit(stack, from.pos, from.dir, dest.pos, dest.dir, arrive));
        c.bound.merge(dest.id, stack.getCount(), Integer::sum);
        c.leaving.merge(from.id, stack.getCount(), Integer::sum);
        if (c.shown++ < SHOWN) {
            float[] pts = TransitPacket.flat(Grooves.waypoints(path));
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> c.level.getChunkAt(from.pos)),
                    new TransitPacket(stack.copyWithCount(1), (int) (arrive - c.now), pts));
        }
    }

    /** Stacks that reached the end of their channel go in; whatever won't drops at the Intake. */
    private static void arrive(ServerLevel level, WorksData transit, long now) {
        List<WorksData.Transit> due = transit.due(now);
        if (due.isEmpty()) return;
        InscriptionData data = InscriptionData.get(level);
        for (WorksData.Transit t : due) {
            if (!level.isLoaded(t.toPos)) {
                transit.add(new WorksData.Transit(t.stack, t.fromPos, t.fromFace, t.toPos, t.toFace, now + WorksRules.CYCLE_TICKS));
                continue;
            }
            ItemStack left = into(level, data, t.toPos, t.toFace, t.stack.copy());
            if (!left.isEmpty()) {
                Vec3 at = ArrayRuntime.faceCentre(t.toPos, t.toFace);
                Block.popResource(level, BlockPos.containing(at), left);
            }
        }
    }

    // --- Mana ----------------------------------------------------------------------------------------

    private static void mana(Cycle c) {
        if (c.conduits.isEmpty()) return;
        for (Set<Cell.Face> net : Grooves.networks(c.conduits, c.terrain)) {
            Map<Inscription, ManaFlow.Member> members = new LinkedHashMap<>();
            Map<Inscription, InscriptionData.Face> where = new HashMap<>();
            Set<Cell> tapped = new HashSet<>();
            for (Cell.Face f : net) tapped.add(f.cell());
            for (Cell cell : tapped) {
                Node m = c.moduleAt.get(cell);
                if (m != null && !members.containsKey(m.ins)) {
                    ManaFlow.Kind kind = switch (m.kind()) {
                        case KILN -> ManaFlow.Kind.MAKER;
                        case CISTERN -> ManaFlow.Kind.STORE;
                        default -> ManaFlow.Kind.SPENDER;
                    };
                    ManaFlow.Member member = new ManaFlow.Member(kind, m.ins.charge, cap(m.ins));
                    // A Kiln keeps enough to smelt on Mana for a while, and tops that up from Cisterns.
                    if (kind == ManaFlow.Kind.MAKER) member.keep = Math.min(member.cap, WorksRules.KILN_KEEP);
                    members.put(m.ins, member);
                    where.put(m.ins, new InscriptionData.Face(m.pos, m.dir, m.ins));
                }
                // Ordinary arrays carved on a tapped block are fed too.
                BlockPos pos = WorksTerrain.pos(cell);
                for (Direction d : Direction.values()) {
                    Inscription ins = c.data.get(pos, d);
                    if (ins == null || members.containsKey(ins) || !ins.live() || ins.worksRole() != null) continue;
                    members.put(ins, new ManaFlow.Member(ManaFlow.Kind.SPENDER, ins.charge, SlatePanel.MAX_CHARGE[ins.awl.rank()]));
                    where.put(ins, new InscriptionData.Face(pos, d, ins));
                }
            }
            if (members.size() < 2) continue;
            ManaFlow.balance(List.copyOf(members.values()), WorksRules.efficiency(net.size()));
            members.forEach((ins, m) -> {
                if (Math.abs(m.charge - ins.charge) < 1e-6) return;
                double before = ins.charge;
                ins.charge = m.charge;
                c.data.setDirty();
                double cap = Math.max(1, m.cap);
                InscriptionData.Face at = where.get(ins);
                if (Math.floor(before / cap * 50) != Math.floor(ins.charge / cap * 50)) InscriptionService.sync(c.level, at.pos(), at.face());
            });
        }
    }

    // --- Anchors -------------------------------------------------------------------------------------

    private static void anchors(Cycle c) {
        Map<Long, BlockPos> held = ANCHORED.computeIfAbsent(c.level.dimension(), k -> new HashMap<>());
        Set<Long> keep = new HashSet<>();
        double cost = ServerConfig.anchorManaPerSecond() * WorksRules.CYCLE_TICKS / 20.0;
        for (Node n : c.modules) {
            if (n.kind() != ModuleKind.ANCHOR) continue;
            ModuleState m = n.ins.module;
            long key = ArrayRuntime.id(n.pos, Direction.UP);
            if (!m.shape.ok()) continue;
            int ring = 0;
            for (Cell.Face f : Shapes.outerFaces(m.shape, c.terrain)) if (c.conduits.contains(f)) ring++;
            if (!ServerConfig.runeworksAnchors()) m.status = "works.relicforge.status.anchors_off";
            else if (ring < WorksRules.ANCHOR_RING) m.status = "works.relicforge.status.ring";
            else if (!n.on(c.level, c.now)) m.status = "works.relicforge.status.gated";
            else if (n.ins.charge < cost) m.status = "works.relicforge.status.no_mana";
            else {
                double before = n.ins.charge;
                n.ins.charge -= cost;
                c.data.setDirty();
                syncCharge(c, n, before);
                m.status = "works.relicforge.status.anchoring";
                keep.add(key);
                if (!held.containsKey(key)) {
                    held.put(key, n.pos);
                    tickets(c.level, n.pos, true);
                }
            }
        }
        // An Anchor that's gone, broken or run dry lets its chunks go. One whose own chunk isn't ticking can't be judged.
        for (Map.Entry<Long, BlockPos> e : List.copyOf(held.entrySet())) {
            if (keep.contains(e.getKey())) continue;
            if (!c.level.isPositionEntityTicking(e.getValue())) continue;
            held.remove(e.getKey());
            tickets(c.level, e.getValue(), false);
        }
    }

    private static void tickets(ServerLevel level, BlockPos pos, boolean add) {
        ChunkPos c = new ChunkPos(pos);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) ForgeChunkManager.forceChunk(level, RelicForge.MODID, pos, c.x + dx, c.z + dz, add, true);
        }
    }

    // --- effects, measuring, losing ------------------------------------------------------------------

    private static void fx(Cycle c, Node n) {
        if (n.role != Works.Role.MODULE) return;
        ItemStack last = c.lastWorked.getOrDefault(n.id, ItemStack.EMPTY);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> c.level.getChunkAt(n.pos)),
                new WorksFxPacket(n.kind().id, n.pos.asLong(), (byte) n.dir.get3DDataValue(), n.ins.module.shape.size(), last.copyWithCount(1)));
    }

    /**
     * How full what a face meets reads, 0 to 15 as a comparator would: the container in front, else the module or
     * container it's carved on (a module by its two buffers together).
     */
    static int measure(ServerLevel level, BlockPos pos, Direction face) {
        IItemHandler ahead = Machines.items(level, pos.relative(face), face.getOpposite());
        if (ahead != null) return ItemHandlerHelper.calcRedstoneFromInventory(ahead);
        Inscription module = moduleOf(level, InscriptionData.get(level), pos);
        if (module != null) {
            int n = ModuleState.count(module.module.in) + ModuleState.count(module.module.out);
            return n == 0 ? 0 : 1 + (int) Math.floor(14.0 * n / (2 * WorksRules.BUFFER));
        }
        IItemHandler own = Machines.items(level, pos, face);
        return own == null ? 0 : ItemHandlerHelper.calcRedstoneFromInventory(own);
    }

    /** A keystone's carving went (broken, blasted, scraped): what its buffers held drops. */
    static void spill(ServerLevel level, BlockPos pos, Inscription ins) {
        if (ins.module == null) return;
        for (ItemStack s : ins.module.spill()) Block.popResource(level, pos, s);
        ins.module.heat = 0;
    }

    /** What the slate shows about a works face. */
    static com.jams.relicforge.core.rune.works.WorksPanel.Status status(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        Works.Role role = ins.worksRole();
        if (role == null) return null;
        ModuleKind kind = role == Works.Role.MODULE ? Works.module(ins.compiled().program()) : null;
        ModuleState m = ins.module;
        Shapes.Shape shape = m == null ? null : m.shape;
        if (kind != null && shape == null) shape = Shapes.find(kind, new WorksTerrain(level), WorksTerrain.cell(pos), WorksTerrain.side(face));
        String status = m == null ? "works.relicforge.status.idle" : m.status;
        if (shape != null && !shape.ok()) status = "works.relicforge.problem." + shape.problem();
        boolean ok = shape != null && shape.ok();
        return new com.jams.relicforge.core.rune.works.WorksPanel.Status(role, kind, status, ok ? shape.size() : 0, ok ? shape.tier() : -1,
                ins.charge, cap(ins), m == null ? 0 : ModuleState.count(m.in), m == null ? 0 : ModuleState.count(m.out), m == null ? 0 : m.heat,
                m == null ? 0 : m.perMinute(), ok ? Works.PORTS_BY_TIER[shape.tier()] : 0);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ANCHORED.clear();
    }
}
