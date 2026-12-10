package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.rune.ArrayClock;
import com.jams.relicforge.core.rune.Program;
import com.jams.relicforge.core.rune.SlatePanel;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.FocusTable;
import com.jams.relicforge.core.rune.works.Neighbours;
import com.jams.relicforge.core.rune.works.Grooves;
import com.jams.relicforge.core.rune.works.ManaFlow;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.TransitPacket;
import com.jams.relicforge.network.WorksFluidPacket;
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
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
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
 *
 * <p>Step 3: ports move fluid too, along troughs (at once, a port's measure a cycle); a module's focus bends what it
 * does (core.rune.works.FocusTable) and modules side by side speed or steam each other (core.rune.works.Neighbours);
 * Mould, Chiller, Still and Cauldron work their tanks as well as their items.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorksRuntime {
    private WorksRuntime() {}

    /** Items a port moves each cycle. */
    static final int PORT_ITEMS = 16;
    /** Transits shown moving to clients each cycle, per level. */
    static final int SHOWN = 24;
    /** Where an element's name is in the lang file. */
    private static final String ELEMENT_KEY = "relicforge.element.";
    /** Works settings (Inscription.settings): an Etcher's operation, an Appraise or Cull port's bar. */
    static final String OP = "op", BAR = "bar";
    /** Destinations a Split outflow shares one cycle's items between. */
    static final int SPLIT_WAYS = 4;

    /** An Anchor keeping chunks loaded: its block, and whose it is (rf391: Anchors are capped per carver). */
    private record Held(BlockPos pos, java.util.UUID owner) {}

    /** Anchors keeping chunks loaded, per level: keystone id to its block. */
    private static final Map<ResourceKey<Level>, Map<Long, Held>> ANCHORED = new HashMap<>();

    public static void init() {
        // Tickets come back with the world; keep only those whose block still carries an Anchor keystone.
        ForgeChunkManager.setForcedChunkLoadingCallback(RelicForge.MODID, (level, helper) -> {
            InscriptionData data = InscriptionData.get(level);
            for (BlockPos pos : List.copyOf(helper.getBlockTickets().keySet())) {
                java.util.UUID owner = null;
                for (Direction d : Direction.values()) {
                    Inscription ins = data.get(pos, d);
                    if (ins != null && ins.live() && Works.module(ins.compiled().program()) == ModuleKind.ANCHOR) owner = ins.owner;
                }
                if (owner != null && ServerConfig.runeworksAnchors()) {
                    // Held again for now; its first cycle judges it (its Mana, its ring, its carver's cap) and lets go if it must.
                    ANCHORED.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(ArrayRuntime.id(pos, Direction.UP), new Held(pos, owner));
                } else {
                    helper.removeAllTickets(pos);
                }
            }
            // Warband holds (audit 2026-10-25, P3) are tickets by hold id; the holds' own save says which still stand.
            com.jams.relicforge.warband.WarbandHolds.validate(level, helper);
        });
    }

    /** Chunks {@code owner}'s Anchors keep loaded now, across every level (audit 2026-10-25, P3: {@link ChunkHolds}). */
    static int anchoredChunks(java.util.UUID owner) {
        int n = 0;
        for (Map<Long, Held> m : ANCHORED.values()) for (Held h : m.values()) if (h.owner().equals(owner)) n += ChunkHolds.SITE;
        return n;
    }

    /** Every Anchor holding chunks now: its level, block and owner (for {@code /relicforge works anchors}). */
    static List<Object[]> anchored() {
        List<Object[]> out = new ArrayList<>();
        ANCHORED.forEach((dim, m) -> m.values().forEach(h -> out.add(new Object[] {dim, h.pos(), h.owner()})));
        return out;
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
        /** An Appraise or Cull port's mark, read off its frames and bar this cycle. */
        com.jams.relicforge.core.rune.works.Appraisal.Mark mark;
        /** A keystone's this cycle: its focus's element and bend, what its neighbours do to it, whether it's warm. */
        String element;
        FocusTable.Bend bend = FocusTable.Bend.PLAIN;
        Neighbours.Effect near = Neighbours.Effect.NONE;
        boolean heated, cracked;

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

        /**
         * What a port lets through: a Filter, items like those framed on its block (none framed: everything); an Appraise,
         * gear that hits the mark framed there at its bar; a Cull, everything an Appraise would hold back.
         */
        boolean passes(ServerLevel level, ItemStack stack) {
            if (Works.appraised(p)) {
                framed(level);
                if (mark == null) mark = WorksGear.mark(frames, com.jams.relicforge.core.rune.works.Appraisal.bar(ins.settings.get(BAR)));
                // rf391: a piece too dear for any Etcher to etch again counts as a hit, so a Cull never sends it back round.
                boolean hit = WorksGear.hits(stack, mark) || WorksGear.tooDear(stack);
                if (hit == Works.culled(p)) return false;
            }
            if (!Works.filtered(p)) return true;
            framed(level);
            boolean any = false;
            for (ItemStack f : frames) {
                if (Works.appraised(p) && WorksGear.gear(f)) continue; // an Appraise mark, not a Filter's item
                any = true;
                if (f.hasTag() ? ItemStack.isSameItemSameTags(f, stack) : ItemStack.isSameItem(f, stack)) return true;
            }
            return !any;
        }

        ModuleKind kind() {
            return Works.module(p);
        }

        /** The first item framed on its block (a Mould's shape), or empty. */
        ItemStack framed(ServerLevel level) {
            if (frames == null) {
                frames = new ArrayList<>();
                for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
                    if (!f.getPos().relative(f.getDirection().getOpposite()).equals(pos) || f.getItem().isEmpty()) continue;
                    frames.add(f.getItem());
                }
            }
            return frames.isEmpty() ? ItemStack.EMPTY : frames.get(0);
        }

        /** What a Filter lets through of fluids: a framed bucket (or tank) passes its own fluid; nothing framed, everything. */
        boolean passes(ServerLevel level, FluidStack fluid) {
            // A fluid is never gear: an Appraise port holds it back, a Cull port lets it by.
            if (Works.appraised(p)) return Works.culled(p) && (!Works.filtered(p) || passesFilter(level, fluid));
            return passesFilter(level, fluid);
        }

        private boolean passesFilter(ServerLevel level, FluidStack fluid) {
            if (!Works.filtered(p)) return true;
            framed(level);
            if (frames.isEmpty()) return true;
            for (ItemStack f : frames) {
                if (FluidUtil.getFluidContained(f).map(in -> in.isFluidEqual(fluid)).orElse(false)) return true;
            }
            return false;
        }

        /** Its Mana per item worked, bent by its focus and neighbours (Mana a Kiln makes is bent by its fuel bend alone). */
        double cost(double mana) {
            return mana > 0 ? mana * bend.mana() * near.mana() * WritService.blots(ins) : mana;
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
        final List<Node> modules = new ArrayList<>(), intakes = new ArrayList<>(), outflows = new ArrayList<>(), gathers = new ArrayList<>();
        final Set<Cell.Face> channels = new HashSet<>(), conduits = new LinkedHashSet<>(), troughs = new HashSet<>();
        /** Every block of each formed module, to its keystone. */
        final Map<Cell, Node> moduleAt = new HashMap<>();
        /** Compound walls this cycle: each host's partner module under each of its writ's cells on a partner's frame. */
        final Map<Node, Map<Long, Node>> partners = new HashMap<>();
        /** rf403: formed Cisterns on each grand keystone's conduit network (a Lodestar Gate needs two). */
        final Map<Inscription, Integer> cisterns = new HashMap<>();
        /** rf405: each Ley Wellspring's conduit networks (its loop is the one that closes round it); rf407 a Stormspire's (its stakes). */
        final Map<Inscription, List<Set<Cell.Face>>> nets = new HashMap<>();
        /** This cycle's conduit networks (worked out once, for bells and for Mana). */
        List<Set<Cell.Face>> conduitNets;
        /** Each module on a conduit network, to that network's bells (design automation/writ-language, "Signals"). */
        final Map<Node, Long> bellNet = new HashMap<>();
        /** Ports past their module's cap: carved, but idle (the newest carved first, rf391). */
        final Set<Node> spare = new HashSet<>();
        /** Each formed module's ports, oldest carved first (rf391). */
        final Map<Node, List<Node>> ports = new HashMap<>();
        /** Ports that moved something this cycle (rf391, for their pages). */
        final Set<Node> moved = new HashSet<>();
        final Map<Long, Integer> bound;
        final Map<Long, Integer> leaving;
        final Set<Node> worked = new HashSet<>();
        /** Keystones steam cracked this cycle: they come apart once the cycle is done with them. */
        final List<Node> cracks = new ArrayList<>();
        /** The last item each keystone worked this cycle, for its particles. */
        final Map<Long, ItemStack> lastWorked = new HashMap<>();
        /** rf355: the block a Bore last broke or a Reaper last reaped, for the show. */
        final Map<Long, BlockPos> lastTarget = new HashMap<>();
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

        /** Every port this cycle. */
        List<Node> allPorts() {
            List<Node> out = new ArrayList<>(intakes);
            out.addAll(outflows);
            out.addAll(gathers);
            return out;
        }
    }

    /** Mana a Kiln makes burning one of {@code one} (0 if a Kiln doesn't burn it): the Research Floor's boilers burn the same. */
    public static double kilnMana(net.minecraft.world.item.ItemStack one) {
        return WorksOps.burnMana(one.copyWithCount(1));
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        WorksData transit = WorksData.get(level);
        if (!transit.transits.isEmpty()) arrive(level, transit, now);
        if (now % WorksRules.CYCLE_TICKS != 0) return;
        InscriptionData data = InscriptionData.get(level);
        Map<Long, Held> anchored = ANCHORED.get(level.dimension());
        if (data.isEmpty() && (anchored == null || anchored.isEmpty())) return;
        cycle(new Cycle(level, data, transit, now));
    }

    /**
     * Blocks broken or blown up in each dimension since its last cycle: modules within {@link #BROKEN_REACH} look their
     * shape over at once, so a broken machine stops on the next cycle rather than up to {@link WorksRules#RESHAPE_CYCLES} later.
     */
    private static final Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, java.util.List<BlockPos>> BROKEN = new HashMap<>();
    private static final int BROKEN_REACH = 12, BROKEN_MAX = 256;

    /** A block at {@code pos} went (InscriptionService's break and blast hooks). */
    static void broke(ServerLevel level, BlockPos pos) {
        java.util.List<BlockPos> l = BROKEN.computeIfAbsent(level.dimension(), k -> new java.util.ArrayList<>());
        if (l.size() < BROKEN_MAX) l.add(pos.immutable());
    }

    private static boolean brokenNear(Cycle c, BlockPos pos) {
        java.util.List<BlockPos> l = BROKEN.get(c.level.dimension());
        if (l == null) return false;
        for (BlockPos b : l) if (b.distManhattan(pos) <= BROKEN_REACH * 2 && b.closerThan(pos, BROKEN_REACH)) return true;
        return false;
    }

    private static void cycle(Cycle c) {
        // rf391: chunks out of ticking range are skipped before their faces are listed (worldgen traps are carved all
        // over a world, and most sit far from anyone), as rf357 did for arrays.
        for (long chunk : c.data.chunks()) {
            if (!c.level.isPositionEntityTicking(new ChunkPos(chunk).getWorldPosition())) continue;
            for (InscriptionData.Face f : c.data.inChunk(chunk)) note(c, f);
        }
        for (Node n : c.modules) shape(c, n);
        BROKEN.remove(c.level.dimension());
        compounds(c);
        capPorts(c);
        bends(c);
        Couplings.tend(c.level, c.intakes, c.outflows); // Create integration
        for (Node n : c.intakes) {
            pull(c, n);
            pullFluid(c, n);
        }
        for (Node n : c.gathers) gather(c, n);
        bellNets(c);
        for (Node n : c.modules) run(c, n);
        for (Node n : c.outflows) {
            push(c, n);
            pushFluid(c, n);
        }
        portStatus(c);
        mana(c);
        GrandWorks.cycle(c);
        anchors(c);
        for (Node n : c.worked) fx(c, n);
        for (Node n : c.cracks) crack(c, n);
        overlay(c);
    }

    /** One carved face found this cycle: a works face is taken into it. */
    private static void note(Cycle c, InscriptionData.Face f) {
        Works.Role role = f.inscription().worksRole();
        if (role == null) return;
        // Audit 2026-10-25 (P3): its block carried off with nothing seeing (a contraption, an Enderman, a quarry) and only
        // air left: the carving goes, its focus and buffers spilled, rather than stranded where nothing can open it.
        if (c.level.getBlockState(f.pos()).isAir()) {
            InscriptionService.lose(c.level, f.pos());
            return;
        }
        // Put to sleep by an admin (/relicforge works sleep): none of its owner's works run, so Anchors and gates let go.
        if (WorksOwners.asleep(c.level.getServer(), f.inscription().owner)) {
            if (f.inscription().module != null) f.inscription().module.status = "works.relicforge.status.admin_asleep";
            return;
        }
        Node n = new Node(f, role);
        c.byFace.put(n.face, n);
        switch (role) {
            case MODULE -> c.modules.add(n);
            case INTAKE -> c.intakes.add(n);
            case OUTFLOW -> c.outflows.add(n);
            case CHANNEL -> c.channels.add(n.face);
            case CONDUIT -> c.conduits.add(n.face);
            case TROUGH -> c.troughs.add(n.face);
            case GATHER -> c.gathers.add(n);
        }
    }

    /**
     * What each port did this cycle, for its Works page (rf391): moving things, idle, waiting on its triggers, standing
     * idle past its module's cap, or on nothing it can work with (no formed module or container under it).
     */
    private static void portStatus(Cycle c) {
        for (Node n : c.allPorts()) {
            String st;
            if (c.spare.contains(n)) st = "works.relicforge.status.port_spare";
            else if (!n.on(c.level, c.now)) st = "works.relicforge.status.gated";
            else if (c.moved.contains(n)) st = "works.relicforge.status.port_moving";
            else if (n.role != Works.Role.GATHER && c.module(n.pos) == null && container(c, n) == null && ownFluids(c.level, n.pos, n.dir) == null) {
                st = "works.relicforge.status.port_loose";
            } else st = "works.relicforge.status.port_idle";
            n.ins.portStatus = st;
        }
    }

    /** How far the awl overlay reaches. */
    static final double OVERLAY_REACH = 24;

    /** Players holding an awl see each module near them: what it is and what it's doing (step 5, rf354). */
    private static void overlay(Cycle c) {
        if (c.modules.isEmpty()) return;
        for (net.minecraft.server.level.ServerPlayer p : c.level.players()) {
            if (!(p.getMainHandItem().getItem() instanceof com.jams.relicforge.artifact.ArtifactAwlItem)
                    && !(p.getOffhandItem().getItem() instanceof com.jams.relicforge.artifact.ArtifactAwlItem)) continue;
            List<com.jams.relicforge.network.WorksOverlayPacket.Entry> near = new ArrayList<>();
            for (Node n : c.modules) {
                if (near.size() >= com.jams.relicforge.network.WorksOverlayPacket.MAX) break;
                if (n.pos.distToCenterSqr(p.position()) > OVERLAY_REACH * OVERLAY_REACH || !Rubbings.readable(p, n.ins)) continue;
                ModuleState m = n.ins.module;
                if (m == null) continue;
                double cap = cap(n.ins);
                near.add(new com.jams.relicforge.network.WorksOverlayPacket.Entry(n.pos.asLong(), (byte) n.dir.get3DDataValue(), n.kind().id,
                        n.cracked ? "works.relicforge.status.cracked" : m.status, m.perMinute(),
                        cap <= 0 ? 0 : (int) Math.round(100 * Math.min(1, n.ins.charge / cap)), List.copyOf(m.gaps)));
            }
            if (!near.isEmpty()) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new com.jams.relicforge.network.WorksOverlayPacket(near));
        }
    }

    // --- modules -------------------------------------------------------------------------------------

    private static void shape(Cycle c, Node n) {
        ModuleState m = n.ins.module == null ? (n.ins.module = new ModuleState()) : n.ins.module;
        if (m.shape == null || ++m.sinceShaped >= WorksRules.RESHAPE_CYCLES || brokenNear(c, n.pos)) {
            Shapes.Shape was = m.shape;
            byte[] read = m.reading == null ? null : m.reading.marks();
            String ran = m.trace == null ? "" : WritService.path(m.trace);
            // Writs: a module carved since they came in sleeps until its writ reads whole.
            m.shape = WritService.gate(n.kind(), n.ins, c.terrain, Shapes.find(n.kind(), c.terrain, n.face.cell(), n.face.side()));
            m.sinceShaped = 0;
            // Formed or broken: clients redraw its moving part (and its writ, lit as it now reads).
            if (was == null || was.ok() != m.shape.ok() || was.size() != m.shape.size()
                    || !java.util.Arrays.equals(read, m.reading == null ? null : m.reading.marks())
                    || !ran.equals(m.trace == null ? "" : WritService.path(m.trace))) InscriptionService.sync(c.level, n.pos, n.dir);
            // rf401: forming one counts toward the Smith's Guide's Grand Works pages.
            if (m.shape.ok() && (was == null || !was.ok())) WorksBuilt.formed(c.level.getServer(), n.ins.owner, n.kind());
            if (m.shape.ok() && (was == null || !was.ok()) && n.kind().grand()) {
                net.minecraft.server.level.ServerPlayer sp = c.level.getServer().getPlayerList().getPlayer(n.ins.owner);
                if (sp != null) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "workshop/grand_work_built");
            }
        }
        if (!m.shape.ok()) {
            m.status = "works.relicforge.problem." + m.shape.problem();
            return;
        }
        for (Cell b : m.shape.blocks()) c.moduleAt.putIfAbsent(b, n);
        c.moduleAt.put(n.face.cell(), n);
        if (n.kind().grand()) WorksFrames.hold(c.level, n.pos, frameBox(n, m.shape), n.ins.owner, c.now);
    }

    /**
     * Compound walls (design automation/writ-language): a module formed but with no writ of its own whose frame a
     * neighbour's writ-language writ runs onto becomes that writ's partner. The host's cells on the partner's frame read
     * as the partner's glyphs, and their deeds are worked by the partner (its recipes, heat and Mana) on the host's hand,
     * with no ports or buffer between. A partner left without a host waits on a writ again.
     */
    private static void compounds(Cycle c) {
        java.util.Set<Node> taken = new java.util.HashSet<>();
        for (Node a : c.modules) {
            ModuleState m = a.ins.module;
            Writ w = a.ins.writ;
            if (m == null || m.shape == null || !m.shape.ok() || m.partner || taken.contains(a) || !compoundable(a.kind()) || m.grid == null || m.grid.seal() == null
                    || w == null || !w.lang) continue;
            Map<Long, Node> under = new HashMap<>();
            Map<Long, ModuleKind> kinds = new HashMap<>();
            for (Node b : c.modules) {
                ModuleState bm = b.ins.module;
                if (b == a || taken.contains(b) || bm == null || bm.formed == null || !bm.formed.ok() || !partnerable(b.kind())) continue;
                if (bm.grid != null && bm.grid.seal() != null || !b.ins.needsWrit || !WritService.lang(b.ins, b.kind())) continue;
                if (!a.ins.owner.equals(b.ins.owner) && !com.jams.relicforge.party.Crews.of(c.level.getServer()).same(a.ins.owner, b.ins.owner)) continue;
                boolean any = false;
                for (long k : m.grid.cells()) {
                    if (!bm.formed.blocks().contains(WorksTerrain.cell(w.pos(com.jams.relicforge.core.rune.works.WritGrid.spot(k))))) continue;
                    under.put(k, b);
                    kinds.put(k, b.kind());
                    any = true;
                }
                if (any) taken.add(b);
            }
            if (!kinds.equals(m.compoundKinds)) {
                m.compoundKinds = Map.copyOf(kinds);
                // Its partners' cells read as their glyphs.
                var glyphs = WritService.glyphs(w, a.kind(), m.compoundKinds);
                glyphs.keySet().retainAll(m.grid.cells());
                m.grid = new com.jams.relicforge.core.rune.works.WritGrid(m.grid.cells(), glyphs, m.grid.seal()).joined(m.grid.fused(), m.grid.great());
                InscriptionService.sync(c.level, a.pos, a.dir);
            }
            if (!under.isEmpty()) c.partners.put(a, under);
        }
        for (Node b : c.modules) {
            ModuleState bm = b.ins.module;
            if (bm == null) continue;
            boolean now = taken.contains(b);
            if (now) {
                bm.shape = bm.formed;
                for (Cell blk : bm.shape.blocks()) c.moduleAt.putIfAbsent(blk, b);
                c.moduleAt.put(b.face.cell(), b);
            } else if (bm.partner) {
                bm.shape = new Shapes.Shape(b.kind(), WritService.PROBLEM, java.util.Set.of(), java.util.Set.of(), 0, 0);
                bm.status = "works.relicforge.problem." + WritService.PROBLEM;
            }
            if (bm.partner != now) InscriptionService.sync(c.level, b.pos, b.dir);
            bm.partner = now;
        }
    }

    /** Whether a module of {@code kind} can share a compound wall: an item module working stack by stack, with no loop of its own. */
    private static boolean compoundable(ModuleKind kind) {
        return kind.handlesItems && !kind.grand() && kind != ModuleKind.TENDER && !WorksQuill.looped(kind);
    }

    /** A module another's wall can run onto as a partner: a looped one too, its Deed I its loop, fed from the host's buffer. */
    private static boolean partnerable(ModuleKind kind) {
        return compoundable(kind) || kind.handlesItems && WorksQuill.looped(kind);
    }

    /** The box round a formed grand work's blocks, two out, where the frames it reads hang. */
    private static net.minecraft.world.phys.AABB frameBox(Node n, Shapes.Shape shape) {
        int x0 = n.pos.getX(), y0 = n.pos.getY(), z0 = n.pos.getZ(), x1 = x0, y1 = y0, z1 = z0;
        for (Cell b : shape.blocks()) {
            x0 = Math.min(x0, b.x());
            y0 = Math.min(y0, b.y());
            z0 = Math.min(z0, b.z());
            x1 = Math.max(x1, b.x());
            y1 = Math.max(y1, b.y());
            z1 = Math.max(z1, b.z());
        }
        return new net.minecraft.world.phys.AABB(x0 - 2, y0 - 2, z0 - 2, x1 + 3, y1 + 3, z1 + 3);
    }

    /**
     * A module takes as many ports as its tier allows; the rest stand idle, the newest carved first (rf391: it was their
     * place in the world before, so which port died looked random). Its page says how many wait.
     */
    private static void capPorts(Cycle c) {
        for (Node p : c.allPorts()) {
            Node m = c.module(p.pos);
            if (m != null) c.ports.computeIfAbsent(m, k -> new ArrayList<>()).add(p);
        }
        for (Node m : c.modules) m.ins.module.sparePorts = 0;
        c.ports.forEach((m, list) -> {
            int cap = Works.PORTS_BY_TIER[m.ins.module.shape.tier()];
            list.sort(Comparator.<Node>comparingLong(p -> p.ins.order).thenComparingLong(p -> p.id));
            for (int i = cap; i < list.size(); i++) c.spare.add(list.get(i));
            m.ins.module.sparePorts = Math.max(0, list.size() - cap);
        });
    }

    /** The Mana a keystone can hold. */
    static double cap(Inscription ins) {
        double slate = SlatePanel.MAX_CHARGE[ins.awl.rank()];
        ModuleKind kind = ins.live() ? Works.module(ins.compiled().program()) : null;
        if (kind == null || ins.module == null || ins.module.shape == null || !ins.module.shape.ok()) return slate;
        return WorksRules.keystoneCap(kind, ins.module.shape.size(), slate);
    }

    // --- foci and neighbours ---------------------------------------------------------------------------

    /** Each formed module's focus bend, what its neighbours do to it, whether it's warm; steam wears keystones. */
    private static void bends(Cycle c) {
        List<Node> formed = new ArrayList<>();
        List<Neighbours.Module> shapes = new ArrayList<>();
        for (Node n : c.modules) {
            ModuleState m = n.ins.module;
            if (!m.shape.ok()) continue;
            // Writs: a focus is only bent in while the writ names its element.
            n.element = WritService.stale(n.ins) ? null : WritService.element(n.ins);
            n.bend = RelicContent.focusTable().bend(n.element, n.kind());
            formed.add(n);
            shapes.add(new Neighbours.Module(m.shape.blocks(), n.element, n.kind() == ModuleKind.KILN && m.heat > 0));
        }
        if (formed.isEmpty()) return;
        Map<Neighbours.Module, Neighbours.Effect> near = Neighbours.of(shapes, RelicContent.synergies());
        for (int i = 0; i < formed.size(); i++) {
            Node n = formed.get(i);
            ModuleState m = n.ins.module;
            n.near = near.get(shapes.get(i));
            boolean needs = n.kind() == ModuleKind.CAULDRON || n.kind() == ModuleKind.STILL;
            n.heated = needs && (n.bend.heat() || n.near.warmed() || Shapes.heated(m.shape, c.terrain));
            m.warm = n.heated;
            if (!n.near.steam()) continue;
            m.wear++;
            c.data.setDirty();
            if (m.wear >= WorksRules.CRACK_CYCLES) c.cracks.add(n);
        }
    }

    /** Steam has cracked a keystone: its last rune is gone, so the module comes apart until it's carved again. */
    private static void crack(Cycle c, Node n) {
        Inscription ins = n.ins;
        spill(c.level, n.pos, ins);
        ins.module = null;
        if (!ins.strokes.isEmpty()) ins.strokes.remove(ins.strokes.size() - 1);
        ins.changed();
        if (ins.empty()) c.data.remove(n.pos, n.dir);
        else c.data.setDirty();
        n.cracked = true;
        c.level.playSound(null, n.pos, net.minecraft.sounds.SoundEvents.DEEPSLATE_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.6f);
        Vec3 at = ArrayRuntime.faceCentre(n.pos, n.dir);
        c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, at.x, at.y, at.z, 16, 0.3, 0.3, 0.3, 0.02);
        InscriptionService.sync(c.level, n.pos, n.dir);
    }

    // --- working -------------------------------------------------------------------------------------

    private static void run(Cycle c, Node n) {
        ModuleState m = n.ins.module;
        m.cycle++;
        m.worked[m.cycle % m.worked.length] = 0;
        m.inked[m.cycle % m.inked.length] = 0;
        ModuleKind kind = n.kind();
        // Emblems step 3: a Concord works only when a player attunes it; each cycle it says whether it could.
        if (kind == ModuleKind.CONCORD && !n.cracked && m.shape.ok()) Concords.cycle(c.level, n.pos, n.ins);
        // Nether step 1: a Plenum Tap draws off the Main under its hatch.
        if (kind == ModuleKind.TAP) {
            if (!n.cracked && m.shape.ok()) PlenumTaps.run(c, n);
            return;
        }
        // Vault dungeons step 2: a Conservator keeps its order up while it's whole and can pay.
        if (kind == ModuleKind.CONSERVATOR) {
            if (!n.cracked && m.shape.ok()) Conservators.run(c, n);
            else Conservators.idle(c, n);
            return;
        }
        // Create integration: a Mana Governor turns the shaft against its keystone.
        if (kind == ModuleKind.GOVERNOR) {
            if (!n.cracked && m.shape.ok()) Governors.run(c, n);
            return;
        }
        // Grand works (rf401) do their own work (rune.GrandWorks), after Mana has moved.
        if (kind.grand()) return;
        if (n.cracked || !m.shape.ok() || !(kind.handlesItems || kind == ModuleKind.STILL || kind == ModuleKind.TICKER)) return;
        if (!n.on(c.level, c.now)) {
            m.status = "works.relicforge.status.gated";
            return;
        }
        // rf409: a Quickening Engine's area runs it faster.
        // A writ-language writ bends its focus in only where it imbues a deed (WorksQuill), so the focus doesn't speed the whole module.
        boolean quill = m.grid != null && WorksQuill.quilled(kind, m.grid);
        double rate = WorksRules.rate(kind, m.shape.size(), m.shape.tier()) * (quill ? 1 : n.bend.speed()) * n.near.speed() * Quickening.factor(c.level, n.pos);
        m.progress += rate;
        // A compound wall's partner: its host's writ works its deeds, so it only keeps time.
        if (m.partner) {
            m.progress = Math.min(m.progress, Math.max(1, rate));
            m.status = "works.relicforge.status.partner";
            return;
        }
        double before = n.ins.charge, cap = cap(n.ins);
        Work w = new Work();
        // Fluids first (a Mould casts, a Chiller freezes, a Still distils), then items.
        // A quilled Still distils only where its writ's Deed I says.
        if (kind == ModuleKind.MOULD || kind == ModuleKind.CHILL || kind == ModuleKind.STILL && !quill) fluids(c, n, w);
        // A Tender or a Ticker without a writ does nothing (neither has a craft of its own to fall back on).
        if ((kind == ModuleKind.TENDER || kind == ModuleKind.TICKER) && !quill) {
            m.status = "works.relicforge.status.idle";
            return;
        }
        if (quill) WorksQuill.run(c, n, w, cap);
        else if (WorksQuill.looped(kind)) ownLoop(c, n, w);
        else if (kind.handlesItems) items(c, n, w, cap);
        if (kind == ModuleKind.CAULDRON) steep(c, n, w);
        // Time doesn't bank while it waits.
        m.progress = Math.min(m.progress, Math.max(1, rate));
        m.status = w.status != null ? w.status : w.worked > 0 ? "works.relicforge.status.working" : "works.relicforge.status.idle";
        m.worked[m.cycle % m.worked.length] = w.worked;
        if (w.worked > 0) {
            c.worked.add(n);
            c.lastWorked.put(n.id, w.last);
        }
        if (w.worked > 0 || w.passes > 0) c.data.setDirty();
        syncCharge(c, n, before);
    }

    /**
     * The work of a module with a loop of its own (an Etcher etches, a Reliquary condenses and feeds, a Bore digs, a Reaper
     * reaps, a Still distils): all of it, or, as a writ's Deed I does it, what the quill hands it.
     */
    static void ownLoop(Cycle c, Node n, Work w) {
        switch (n.kind()) {
            case ETCHER -> etcher(c, n, w);
            case RELIQUARY -> reliquary(c, n, w);
            case BORE -> WorksField.bore(c, n, w);
            case REAPER -> WorksField.reaper(c, n, w);
            case STILL -> fluids(c, n, w);
            default -> {}
        }
    }

    /** One module's cycle so far: what it worked, why it stopped, the last thing it worked (for its particles). */
    static final class Work {
        int worked, passes;
        String status;
        ItemStack last = ItemStack.EMPTY;
    }

    /** Pays {@code mana} (already bent) out of a keystone's charge, if it has it. */
    private static boolean pay(Node n, double mana) {
        if (mana <= 0) return true;
        if (n.ins.charge < mana) return false;
        n.ins.charge -= mana;
        return true;
    }

    /** The item loop: the head of the queue worked one at a time while there's time and room. */
    private static void items(Cycle c, Node n, Work w, double cap) {
        ModuleState m = n.ins.module;
        ModuleKind kind = n.kind();
        WorksOps.Ctx ctx = new WorksOps.Ctx(c.level, kind, m.shape.tier(), n.bend, n.heated, m);
        int skips = 0;
        Boolean burnsKept = null;
        while (m.progress >= 1) {
            if (m.in.isEmpty()) break;
            if (m.roomOut() <= 0) {
                w.status = "works.relicforge.status.blocked";
                break;
            }
            ItemStack head = m.in.get(0);
            if (kind == ModuleKind.MOULD && stock(head, n.framed(c.level))) {
                // Bottles and buckets wait for the fluid to fill them.
                if (++skips >= m.in.size()) break;
                m.in.add(m.in.remove(0));
                continue;
            }
            ItemStack one = head.copyWithCount(1);
            // rf391: a Kiln lets a named, levelled or etched relic by, unless a Filter on its Intakes has a relic framed.
            boolean spared = WorksGear.transcendent(head)
                    || kind == ModuleKind.KILN && WorksGear.kept(head) && !(burnsKept != null ? burnsKept : (burnsKept = burnsKept(c, n)));
            WorksOps.Outcome o = spared ? null : WorksOps.work(ctx, one);
            if (o == null) {
                // Nothing it can do: it passes through, and costs no time.
                ModuleState.add(m.out, ModuleState.takeOne(m.in));
                if (++w.passes > WorksRules.BUFFER) break;
                continue;
            }
            double mana = n.cost(o.mana());
            int heat = o.heat();
            String stuck = null;
            if (o == WorksOps.Outcome.COLD) stuck = "works.relicforge.status.cold";
            else if (heat > 0) {
                // Smelting: on banked heat if there's enough, else on Mana.
                if (m.heat >= heat) mana = 0;
                else heat = 0;
            } else if (heat < 0 && m.heat >= WorksRules.MAX_HEAT) {
                stuck = "works.relicforge.status.hot";
            }
            if (stuck == null && mana > 0 && n.ins.charge < mana) stuck = "works.relicforge.status.no_mana";
            // Burning into Mana goes ahead while there's any room; what won't fit is lost.
            if (stuck == null && mana < 0 && n.ins.charge >= cap) stuck = "works.relicforge.status.full";
            if (stuck == null && o.uses() > 1 && ModuleState.countSame(m.in, head) < o.uses()) stuck = "works.relicforge.status.gathering";
            if (stuck == null && !o.fluid().isEmpty() && !fits(m.made, o.fluid(), WorksRules.TANK)) stuck = "works.relicforge.status.tank_full";
            if (stuck == null && o.toPot() && ModuleState.countSame(m.pot, head) >= com.jams.relicforge.core.alchemy.BrewPlan.PER_STACK) {
                stuck = "works.relicforge.status.pot_full";
            }
            if (stuck != null) {
                // That item can't be worked now: the next kind in line may (a coal behind ore that has no Mana to smelt).
                w.status = stuck;
                if (++skips >= m.in.size()) break;
                m.in.add(m.in.remove(0));
                continue;
            }
            skips = 0;
            w.status = null;
            n.ins.charge = Math.max(0, Math.min(Math.max(cap, n.ins.charge), n.ins.charge - mana));
            m.heat = Math.max(0, Math.min(WorksRules.MAX_HEAT, m.heat - heat));
            ItemStack proto = head.copy();
            ModuleState.takeSame(m.in, proto, Math.max(1, o.uses()));
            if (o.toPot()) ModuleState.add(m.pot, one);
            m.charges = Math.max(0, m.charges + o.charges());
            if (!o.fluid().isEmpty()) m.made = fill(m.made, o.fluid());
            for (ItemStack out : o.out()) ModuleState.add(m.out, out);
            m.progress -= 1;
            w.worked++;
            w.last = one;
        }
    }

    /** A Kiln burns kept relics too when one of its Intakes is a Filter with a relic framed on it (rf391). */
    private static boolean burnsKept(Cycle c, Node kiln) {
        for (Node p : c.ports.getOrDefault(kiln, List.of())) {
            if (p.role != Works.Role.INTAKE || !Works.filtered(p.p)) continue;
            p.framed(c.level);
            for (ItemStack f : p.frames) if (f.getItem() instanceof com.jams.relicforge.item.RelicItem) return true;
        }
        return false;
    }

    /**
     * An Etcher's loop (rf353): the first piece of gear in its intake buffer is etched by the operation set on its Works
     * page, paid for with Mana and the shards (and Lattice Ingots) waiting beside it, steered by a catalyst flask if one
     * waits too. Anything that's neither gear nor a supply passes through; so does gear there's nothing to do to.
     */
    private static void etcher(Cycle c, Node n, Work w) {
        ModuleState m = n.ins.module;
        com.jams.relicforge.core.rune.works.Etching.Op op = com.jams.relicforge.core.rune.works.Etching.Op.byId(n.ins.settings.get(OP));
        m.manaScale = n.cost(1); // what a hand etching pays too
        while (m.progress >= 1 && !m.in.isEmpty()) {
            if (m.roomOut() <= 0) {
                w.status = "works.relicforge.status.blocked";
                return;
            }
            int gi = -1;
            boolean passed = false;
            for (int i = 0; i < m.in.size(); i++) {
                ItemStack s = m.in.get(i);
                if (WorksGear.gear(s)) {
                    gi = i;
                    break;
                }
                if (!WorksGear.supply(s)) {
                    passOut(m, i);
                    w.passes++;
                    passed = true;
                    break;
                }
            }
            if (passed) continue;
            if (gi < 0) {
                // Only supplies, and the buffer's full of them with no gear to spend them on: let the oldest go.
                if (m.roomIn() <= 0) {
                    passOut(m, 0);
                    w.passes++;
                    continue;
                }
                return;
            }
            ItemStack gear = m.in.get(gi);
            int ci = -1;
            for (int i = 0; i < m.in.size() && ci < 0; i++) if (WorksGear.catalyst(m.in.get(i))) ci = i;
            WorksGear.Plan plan = WorksGear.plan(gear, op, ci < 0 ? com.jams.relicforge.core.rune.works.Etching.Steer.NONE
                    : WorksGear.steer(m.in.get(ci)), 0);
            if (plan == null) {
                // Nothing to do to it (no flaw to scour, nothing else that fits): out it goes as it came.
                ModuleState.add(m.out, m.in.remove(gi));
                w.passes++;
                continue;
            }
            var cost = plan.cost();
            int shards = 0, lattice = 0;
            for (ItemStack s : m.in) {
                if (WorksGear.pays(s, cost)) shards += s.getCount();
                if (s.is(com.jams.relicforge.registry.ModItems.LATTICE_INGOT.get())) lattice += s.getCount();
            }
            double mana = n.cost(cost.mana());
            if (cost.shards() + cost.lattice() + 1 > WorksRules.BUFFER) {
                // Etched so often its price no longer fits beside it: it goes out as it is, and an Appraise lets it by (rf391).
                ModuleState.add(m.out, m.in.remove(gi));
                w.passes++;
                w.status = "works.relicforge.status.too_dear";
                continue;
            }
            if (shards < cost.shards() || lattice < cost.lattice()) {
                w.status = "works.relicforge.status.supplies";
                if (m.roomIn() <= 0) {
                    // A full buffer that can't pay: what this etching can't spend makes room.
                    int junk = -1;
                    for (int i = 0; i < m.in.size() && junk < 0; i++) {
                        ItemStack s = m.in.get(i);
                        boolean useful = i == gi || i == ci || WorksGear.pays(s, cost)
                                || cost.lattice() > 0 && s.is(com.jams.relicforge.registry.ModItems.LATTICE_INGOT.get());
                        if (!useful) junk = i;
                    }
                    passOut(m, junk >= 0 ? junk : gi);
                    w.passes++;
                    continue;
                }
                return;
            }
            if (n.ins.charge < mana) {
                w.status = "works.relicforge.status.no_mana";
                return;
            }
            n.ins.charge -= mana;
            m.in.remove(gi);
            if (ci >= 0) {
                ItemStack cat = m.in.get(ci > gi ? ci - 1 : ci);
                cat.shrink(1);
            }
            int needShards = cost.shards(), needLattice = cost.lattice();
            for (ItemStack s : m.in) {
                if (needShards > 0 && WorksGear.pays(s, cost)) {
                    int k = Math.min(needShards, s.getCount());
                    s.shrink(k);
                    needShards -= k;
                } else if (needLattice > 0 && s.is(com.jams.relicforge.registry.ModItems.LATTICE_INGOT.get())) {
                    int k = Math.min(needLattice, s.getCount());
                    s.shrink(k);
                    needLattice -= k;
                }
            }
            m.in.removeIf(ItemStack::isEmpty);
            ModuleState.add(m.out, plan.result());
            m.progress -= 1;
            w.worked++;
            w.last = plan.result();
            w.status = null;
        }
    }

    /**
     * The item frame holding a relic on a Reliquary's centre block, or null. A Forge Heart isn't fed here: it keeps an entry
     * of what it eats, and only does that at the Spatial Core.
     */
    private static ItemFrame framedRelic(ServerLevel level, Shapes.Shape shape) {
        for (Cell centre : shape.space()) {
            BlockPos cp = WorksTerrain.pos(centre);
            for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(cp).inflate(1))) {
                if (!f.getPos().relative(f.getDirection().getOpposite()).equals(cp)) continue;
                var g = WorksGear.relic(f.getItem());
                if (g.isPresent() && !com.jams.relicforge.core.rank.ForgeHeart.is(g.get())) return f;
            }
        }
        return null;
    }

    /** Moves stack {@code i} of a module's intake buffer to its out buffer, as much of it as there's room for. */
    private static void passOut(ModuleState m, int i) {
        ItemStack s = m.in.get(i);
        int k = Math.max(1, Math.min(s.getCount(), m.roomOut()));
        ModuleState.add(m.out, s.split(k));
        if (s.isEmpty()) m.in.remove(i);
    }

    /**
     * A Reliquary's loop (rf353): ten shards of one rank condense into a relic; a relic is fed to the relic framed on its
     * centre block (sacrifice levelling, as at the Spatial Core), or passes through when nothing's framed there or it's
     * maxed. Anything else passes through.
     */
    private static void reliquary(Cycle c, Node n, Work w) {
        ModuleState m = n.ins.module;
        ItemFrame target = null;
        boolean looked = false;
        int skips = 0;
        while (m.progress >= 1 && !m.in.isEmpty()) {
            if (m.roomOut() <= 0) {
                w.status = "works.relicforge.status.blocked";
                return;
            }
            ItemStack head = m.in.get(0);
            if (head.getItem() instanceof com.jams.relicforge.item.RelicShardItem) {
                var rank = com.jams.relicforge.item.RelicShardItem.rarity(head).orElse(null);
                int have = 0;
                for (ItemStack s : m.in) {
                    if (s.getItem() instanceof com.jams.relicforge.item.RelicShardItem
                            && com.jams.relicforge.item.RelicShardItem.rarity(s).orElse(null) == rank) have += s.getCount();
                }
                if (rank == null) {
                    ModuleState.add(m.out, m.in.remove(0));
                    w.passes++;
                    continue;
                }
                if (have < com.jams.relicforge.core.generation.RelicGenerator.SHARDS_PER_RELIC) {
                    // Waits for ten; other kinds behind it may still be worked.
                    w.status = "works.relicforge.status.shards";
                    if (++skips >= m.in.size()) return;
                    m.in.add(m.in.remove(0));
                    continue;
                }
                double mana = n.cost(WorksRules.CONDENSE_MANA[rank.ordinal()]);
                if (n.ins.charge < mana) {
                    w.status = "works.relicforge.status.no_mana";
                    return;
                }
                n.ins.charge -= mana;
                long base = com.jams.relicforge.core.random.Seeds.combine(com.jams.relicforge.core.random.Seeds.combine(
                        c.level.getServer().overworld().getSeed(), n.pos.asLong()), c.now * 31 + m.cycle);
                List<com.jams.relicforge.core.generation.RelicGenerator.Shard> shards = new ArrayList<>();
                int need = com.jams.relicforge.core.generation.RelicGenerator.SHARDS_PER_RELIC;
                for (ItemStack s : m.in) {
                    if (need <= 0 || !(s.getItem() instanceof com.jams.relicforge.item.RelicShardItem)
                            || com.jams.relicforge.item.RelicShardItem.rarity(s).orElse(null) != rank) continue;
                    int k = Math.min(need, s.getCount());
                    var affinity = com.jams.relicforge.item.RelicShardItem.affinity(s);
                    for (int j = 0; j < k; j++) {
                        shards.add(new com.jams.relicforge.core.generation.RelicGenerator.Shard(
                                com.jams.relicforge.core.random.Seeds.combine(base, shards.size()), rank, affinity));
                    }
                    s.shrink(k);
                    need -= k;
                }
                m.in.removeIf(ItemStack::isEmpty);
                ItemStack relic = com.jams.relicforge.item.RelicNbt.toStack(RelicContent.generator().fromShards(shards));
                ModuleState.add(m.out, relic);
                m.progress -= 1;
                w.worked++;
                w.last = relic;
                skips = 0;
                w.status = null;
                continue;
            }
            var fodder = WorksGear.relic(head);
            if (fodder.isPresent() && !looked) {
                looked = true;
                target = framedRelic(c.level, m.shape);
            }
            if (fodder.isPresent() && target != null) {
                ItemStack aim = target.getItem().copy();
                var plan = com.jams.relicforge.item.Sacrifice.preview(aim, List.of(head));
                if (plan.isPresent() && plan.get().used() > 0) {
                    double mana = n.cost(WorksRules.FEED_MANA);
                    if (n.ins.charge < mana) {
                        w.status = "works.relicforge.status.no_mana";
                        return;
                    }
                    n.ins.charge -= mana;
                    com.jams.relicforge.item.RelicNbt.setProgress(aim, com.jams.relicforge.item.RelicNbt.fromStack(aim).orElseThrow(), plan.get().after());
                    target.setItem(aim);
                    m.in.remove(0);
                    m.progress -= 1;
                    w.worked++;
                    w.last = head;
                    skips = 0;
                    w.status = null;
                    continue;
                }
            }
            ModuleState.add(m.out, m.in.remove(0));
            w.passes++;
        }
    }

    /** What a Mould keeps back to fill, for the shape framed on it: glass bottles for a bottle or flask, buckets for a bucket. */
    private static boolean stock(ItemStack s, ItemStack shape) {
        if (s.is(net.minecraft.world.item.Items.GLASS_BOTTLE)) {
            return shape.is(net.minecraft.world.item.Items.GLASS_BOTTLE) || shape.is(net.minecraft.world.item.Items.POTION)
                    || shape.getItem() instanceof com.jams.relicforge.item.FlaskItem;
        }
        return s.is(net.minecraft.world.item.Items.BUCKET) && shape.getItem() instanceof net.minecraft.world.item.BucketItem;
    }

    /** Whether {@code add} fits into a tank holding {@code tank} of {@code cap}. */
    static boolean fits(FluidStack tank, FluidStack add, int cap) {
        if (tank.isEmpty()) return add.getAmount() <= cap;
        return tank.isFluidEqual(add) && tank.getAmount() + add.getAmount() <= cap;
    }

    /** {@code add} poured into {@code tank} (the caller checked it fits); returns the tank. */
    static FluidStack fill(FluidStack tank, FluidStack add) {
        if (tank.isEmpty()) return add.copy();
        tank.grow(add.getAmount());
        return tank;
    }

    /** {@code mb} drawn off {@code tank}; returns what's left. */
    private static FluidStack drain(FluidStack tank, int mb) {
        if (tank.getAmount() <= mb) return FluidStack.EMPTY;
        tank.shrink(mb);
        return tank;
    }

    /**
     * A Mould casts the shape framed on it, a Chiller freezes what's in its tank, a Still distils a brew to its heart
     * (and lets any other fluid through).
     */
    private static void fluids(Cycle c, Node n, Work w) {
        ModuleState m = n.ins.module;
        ModuleKind kind = n.kind();
        double mana = n.cost(WorksRules.manaPerItem(kind));
        if (kind == ModuleKind.STILL) {
            if (!n.heated) {
                w.status = "works.relicforge.status.cold";
                return;
            }
            int coil = 0;
            for (Cell.Face f : Shapes.coilFaces(m.shape)) if (c.conduits.contains(f)) coil++;
            if (coil < m.shape.size()) {
                w.status = "works.relicforge.status.coil";
                return;
            }
        }
        while (m.progress >= 1 && !m.tank.isEmpty()) {
            Casting cast = casting(c, n);
            if (cast == null) {
                if (kind == ModuleKind.STILL && !WorksFluids.isBrew(m.tank)) {
                    // Not a brew: it runs on through unchanged.
                    int k = Math.min(m.tank.getAmount(), WorksRules.TANK - (m.made.isEmpty() ? 0 : m.made.getAmount()));
                    FluidStack part = new FluidStack(m.tank, k);
                    if (k <= 0 || !fits(m.made, part, WorksRules.TANK)) {
                        w.status = "works.relicforge.status.tank_full";
                        return;
                    }
                    m.made = fill(m.made, part);
                    m.tank = drain(m.tank, k);
                    w.passes++;
                    continue;
                }
                if (w.status == null) w.status = kind == ModuleKind.MOULD ? "works.relicforge.status.mould_shape" : "works.relicforge.status.no_fluid";
                return;
            }
            if (m.tank.getAmount() < cast.mb()) {
                w.status = "works.relicforge.status.no_fluid";
                return;
            }
            if (cast.stock() != null && ModuleState.countSame(m.in, cast.stock()) < 1) {
                w.status = "works.relicforge.status.no_stock";
                return;
            }
            if (!cast.item().isEmpty() && m.roomOut() <= 0 || cast.fluid() != null && !fits(m.made, cast.fluid(), WorksRules.TANK)) {
                w.status = "works.relicforge.status.blocked";
                return;
            }
            if (!pay(n, mana)) {
                w.status = "works.relicforge.status.no_mana";
                return;
            }
            if (cast.stock() != null) ModuleState.takeSame(m.in, cast.stock(), 1);
            m.tank = drain(m.tank, cast.mb());
            if (!cast.item().isEmpty()) ModuleState.add(m.out, cast.item());
            if (cast.fluid() != null) m.made = fill(m.made, cast.fluid());
            m.progress -= 1;
            w.worked++;
            if (!cast.item().isEmpty()) w.last = cast.item();
        }
    }

    /** One working of a fluid: {@code mb} of the tank, maybe one of {@code stock} from the items, into an item or a fluid. */
    private record Casting(int mb, ItemStack stock, ItemStack item, FluidStack fluid) {}

    /** What the module would make of its tank now, or null. */
    private static Casting casting(Cycle c, Node n) {
        ModuleState m = n.ins.module;
        FluidStack t = m.tank;
        switch (n.kind()) {
            case MOULD -> {
                ItemStack shape = n.framed(c.level);
                if (shape.isEmpty()) return null;
                if (WorksFluids.isMolten(t)) {
                    net.minecraft.world.item.Item metal = WorksFluids.sourceItem(t);
                    if (metal == null) return null;
                    if (shape.is(net.minecraftforge.common.Tags.Items.INGOTS)) return new Casting(WorksRules.INGOT_MB, null, new ItemStack(metal), null);
                    // Emblems step 3: a relic, blank or emblem framed is the pattern for an emblem's blank, four ingots of the metal.
                    if (com.jams.relicforge.item.EmblemBlankItem.pattern(shape)) {
                        var id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(metal);
                        return id == null ? null : new Casting(WorksRules.BLANK_MB, null, com.jams.relicforge.item.EmblemBlankItem.of(id.toString()), null);
                    }
                    if (shape.is(net.minecraftforge.common.Tags.Items.NUGGETS)) {
                        ItemStack nuggets = WorksCrafting.loosen(c.level, metal);
                        return nuggets.is(net.minecraftforge.common.Tags.Items.NUGGETS)
                                ? new Casting(WorksRules.NUGGET_MB, null, nuggets.copyWithCount(1), null) : null;
                    }
                    if (shape.is(net.minecraftforge.common.Tags.Items.STORAGE_BLOCKS)) {
                        ItemStack block = WorksCrafting.compact(c.level, metal, 3);
                        return block.isEmpty() ? null : new Casting(WorksRules.BLOCK_MB, null, block.copyWithCount(1), null);
                    }
                    return null;
                }
                boolean bottle = shape.is(net.minecraft.world.item.Items.GLASS_BOTTLE) || shape.getItem() instanceof com.jams.relicforge.item.FlaskItem
                        || shape.is(net.minecraft.world.item.Items.POTION);
                ItemStack glass = new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE);
                if (WorksFluids.isBrew(t) && bottle) {
                    return WorksFluids.brewOf(t).map(b -> new Casting(WorksRules.FLASK_MB, glass,
                            WorksFluids.stilledFlask(com.jams.relicforge.item.FlaskItem.of(b, c.level.getGameTime()), t), null)).orElse(null);
                }
                if (t.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER) && bottle) {
                    return new Casting(WorksRules.FLASK_MB, glass, net.minecraft.world.item.alchemy.PotionUtils.setPotion(
                            new ItemStack(net.minecraft.world.item.Items.POTION), net.minecraft.world.item.alchemy.Potions.WATER), null);
                }
                if (shape.getItem() instanceof net.minecraft.world.item.BucketItem) {
                    ItemStack bucket = FluidUtil.getFilledBucket(new FluidStack(t, 1000));
                    return bucket.isEmpty() ? null : new Casting(1000, new ItemStack(net.minecraft.world.item.Items.BUCKET), bucket, null);
                }
                return null;
            }
            case CHILL -> {
                if (t.getFluid().isSame(net.minecraft.world.level.material.Fluids.LAVA)) {
                    return new Casting(WorksRules.FREEZE_MB, null, new ItemStack(net.minecraft.world.item.Items.OBSIDIAN), null);
                }
                if (t.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER)) {
                    return new Casting(WorksRules.FREEZE_MB, null, new ItemStack(net.minecraft.world.item.Items.ICE), null);
                }
                net.minecraft.world.item.Item metal = WorksFluids.sourceItem(t);
                return metal == null ? null : new Casting(WorksRules.INGOT_MB, null, new ItemStack(metal), null);
            }
            case STILL -> {
                return WorksFluids.brewOf(t).map(b -> new Casting(WorksRules.STILL_MB, null, ItemStack.EMPTY,
                        WorksFluids.stilled(WorksFluids.brew(heart(b), WorksRules.STILL_MB / 2), WorksFluids.stilled(t) + 1))).orElse(null);
            }
            default -> {
                return null;
            }
        }
    }

    /** A brew's heart: the same potion with its toxicity cut ({@link WorksRules#HEART_TOXICITY}), never below the least a brew carries. */
    static com.jams.relicforge.core.alchemy.Brew heart(com.jams.relicforge.core.alchemy.Brew b) {
        double tox = Math.max(com.jams.relicforge.core.alchemy.Brewing.MIN_TOXICITY, b.toxicity() * WorksRules.HEART_TOXICITY);
        return new com.jams.relicforge.core.alchemy.Brew(b.seed(), b.name(), b.rarity(), b.quality(), b.form(), b.base(), b.elements(),
                b.effects(), tox, b.keepDays(), b.sealWhen(), b.sealHow());
    }

    /**
     * A Cauldron's pot becomes a brew, as the Athanor would make it at Plain quality, once it's warm, has a base
     * (water in the bowl or the tank, or honey or spirit in the pot) and either has four of each reagent or nothing
     * more is coming. A pot that will never brew (no effect in it) is tipped out.
     */
    private static void steep(Cycle c, Node n, Work w) {
        ModuleState m = n.ins.module;
        if (m.pot.isEmpty()) return;
        boolean more = false;
        int most = com.jams.relicforge.core.alchemy.BrewPlan.PER_STACK;
        // More is coming only if it can still get into the pot.
        for (ItemStack s : m.in) {
            if (com.jams.relicforge.alchemy.Lab.reagent(s).isPresent() && !WorksOps.purifier(s) && ModuleState.countSame(m.pot, s) < most) more = true;
        }
        boolean full = true;
        for (ItemStack s : m.pot) {
            boolean isBase = com.jams.relicforge.alchemy.Lab.reagent(s).map(com.jams.relicforge.core.alchemy.Reagent::isBase).orElse(false);
            if (!isBase && ModuleState.countSame(m.pot, s) < most) full = false;
        }
        if (more && !full) return;
        if (!n.heated) {
            w.status = "works.relicforge.status.cold";
            return;
        }
        List<com.jams.relicforge.core.alchemy.BrewPlan.Input> inputs = new ArrayList<>();
        boolean base = false;
        for (ItemStack s : m.pot) {
            var r = com.jams.relicforge.alchemy.Lab.reagent(s).orElse(null);
            if (r == null) continue;
            if (r.isBase()) base = true;
            inputs.add(new com.jams.relicforge.core.alchemy.BrewPlan.Input(r, s.getCount()));
        }
        boolean tankWater = m.tank.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER) && m.tank.getAmount() >= 1000;
        boolean bowlWater = Shapes.water(m.shape, c.terrain) > 0;
        if (!base && (tankWater || bowlWater)) {
            var water = RelicContent.reagents().forItem("minecraft:water_bucket");
            if (water != null) inputs.add(new com.jams.relicforge.core.alchemy.BrewPlan.Input(water, 1));
        }
        int tier = m.shape.tier();
        var plan = com.jams.relicforge.core.alchemy.BrewPlan.of(inputs, WorksRules.CAULDRON_FLASKS[tier],
                com.jams.relicforge.core.workshop.WorkshopTier.values()[tier]);
        if (!plan.ok()) {
            if (plan.problem() == com.jams.relicforge.core.alchemy.BrewPlan.Problem.NO_BASE && more) return;
            if (plan.problem() == com.jams.relicforge.core.alchemy.BrewPlan.Problem.NO_BASE) {
                w.status = "works.relicforge.status.no_base";
                return;
            }
            // It will never brew: out it goes, as it came in.
            for (ItemStack s : m.pot) ModuleState.add(m.out, s);
            m.pot.clear();
            w.status = "works.relicforge.status.spoiled";
            c.data.setDirty();
            return;
        }
        if (!m.made.isEmpty()) {
            w.status = "works.relicforge.status.tank_full";
            return;
        }
        double mana = n.cost(WorksRules.manaPerItem(ModuleKind.CAULDRON) * 4);
        if (!pay(n, mana)) {
            w.status = "works.relicforge.status.no_mana";
            return;
        }
        var state = com.jams.relicforge.core.alchemy.BrewState.of(plan, com.jams.relicforge.core.workshop.WorkshopTier.values()[tier],
                WorksOps.RNG.nextLong());
        state.skipped = true;
        var brew = com.jams.relicforge.core.alchemy.Brewing.finish(state);
        m.made = WorksFluids.brew(brew, com.jams.relicforge.core.alchemy.Brewing.flasks(state) * WorksRules.FLASK_MB);
        // The reagents it used; anything past four of a kind stays for the next.
        for (var use : plan.uses()) {
            if (use.reagent().isBase() && !base) continue;
            for (ItemStack s : List.copyOf(m.pot)) {
                var r = com.jams.relicforge.alchemy.Lab.reagent(s).orElse(null);
                if (r != null && r.id().equals(use.reagent().id())) {
                    // A bucket or bottle a reagent came in is handed back.
                    ItemStack left = s.copyWithCount(1).getCraftingRemainingItem();
                    int took = ModuleState.takeSame(m.pot, s, use.count());
                    if (!left.isEmpty()) for (int k = 0; k < took; k++) ModuleState.add(m.out, left.copy());
                    break;
                }
            }
        }
        if (!base && !bowlWater && tankWater) m.tank = drain(m.tank, 1000);
        w.worked++;
        c.data.setDirty();
    }

    /** Tells clients when a keystone's charge has moved enough to show. */
    static void syncCharge(Cycle c, Node n, double before) {
        double cap = Math.max(1, cap(n.ins));
        if (Math.floor(before / cap * 50) != Math.floor(n.ins.charge / cap * 50)) {
            c.data.setDirty();
            InscriptionService.sync(c.level, n.pos, n.dir);
        }
    }

    // --- ports ---------------------------------------------------------------------------------------

    /** A port's container: the one it's carved on (when it's not part of a module). */
    private static IItemHandler container(Cycle c, Node port) {
        return ownItems(c.level, port.pos, port.dir);
    }

    // Create integration: a port whose stone was swapped for a Coupling (Couplings) works through the Coupling's buffer
    // as if it were the container in front; the Coupling itself is never the container a port is carved on.

    /** The coupled buffer on a port's face, or null. */
    private static com.jams.relicforge.block.coupling.CouplingBlockEntity.Face coupled(Level level, BlockPos pos, Direction dir) {
        return level.getBlockEntity(pos) instanceof com.jams.relicforge.block.coupling.CouplingBlockEntity cb ? cb.face(dir) : null;
    }

    /** What a port meets in front: its Coupling's buffer, else the container there. */
    private static IItemHandler aheadItems(Level level, BlockPos pos, Direction dir) {
        var f = coupled(level, pos, dir);
        return f != null ? f.items : Machines.items(level, pos.relative(dir), dir.getOpposite());
    }

    private static IFluidHandler aheadFluids(Level level, BlockPos pos, Direction dir) {
        var f = coupled(level, pos, dir);
        return f != null ? f.fluid : fluidsAt(level, pos.relative(dir), dir.getOpposite());
    }

    /** The container a port is carved on (none for a Coupling). */
    private static IItemHandler ownItems(Level level, BlockPos pos, Direction dir) {
        return level.getBlockEntity(pos) instanceof com.jams.relicforge.block.coupling.CouplingBlockEntity ? null : Machines.items(level, pos, dir);
    }

    private static IFluidHandler ownFluids(Level level, BlockPos pos, Direction dir) {
        return level.getBlockEntity(pos) instanceof com.jams.relicforge.block.coupling.CouplingBlockEntity ? null : fluidsAt(level, pos, dir);
    }

    /** An Intake pulls from the container in front of it. */
    private static void pull(Cycle c, Node n) {
        if (c.spare.contains(n) || !n.on(c.level, c.now)) return;
        IItemHandler from = aheadItems(c.level, n.pos, n.dir);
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
                if (!takes(module, can)) continue;
                take = Math.min(can.getCount(), module.ins.module.roomIn() - bound(c, module));
            } else {
                take = can.getCount() - ItemHandlerHelper.insertItemStacked(own, can, true).getCount();
            }
            if (take <= 0) continue;
            ItemStack got = from.extractItem(slot, take, false);
            if (module != null) ModuleState.add(arrivals(module.ins.module, n.ins), got);
            else {
                ItemStack back = ItemHandlerHelper.insertItemStacked(own, got, false);
                if (!back.isEmpty()) back = ItemHandlerHelper.insertItemStacked(from, back, false);
                if (!back.isEmpty()) Block.popResource(c.level, n.pos.relative(n.dir), back);
            }
            if (!got.isEmpty()) c.moved.add(n);
            left -= got.getCount();
            c.data.setDirty();
        }
    }

    /** How many of {@code stack} the Intake {@code n} could take now (its module's room, or its container's). */
    private static int room(Cycle c, Node n, ItemStack stack) {
        if (c.spare.contains(n) || !n.on(c.level, c.now) || !n.passes(c.level, stack)) return 0;
        Node module = c.module(n.pos);
        if (module != null) {
            if (!module.kind().handlesItems || !takes(module, stack)) return 0;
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

    /** Whether a module takes this kind of item at all (rf403: a Lodestar Gate only ice, for its rings). */
    private static boolean takes(Node module, ItemStack stack) {
        if (module.kind() == ModuleKind.BREACH) return false; // it only gives (rf415)
        if (module.kind() == ModuleKind.APOTHEOSIS) return Apotheoses.takes(module.ins.module, stack);
        if (module.kind() == ModuleKind.WITNESS) return Witnesses.takes(module.ins, stack);
        return module.kind() != ModuleKind.LODESTAR && module.kind() != ModuleKind.REACTOR || Lodestars.isIce(stack);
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
            ModuleState.add(arrivals(module.module, ins), stack);
            data.setDirty();
            return ItemStack.EMPTY;
        }
        IItemHandler own = ownItems(level, pos, dir);
        return own == null ? stack : ItemHandlerHelper.insertItemStacked(own, stack, false);
    }

    /** A port's numeral (design automation/writ-language): 1 to 4, 0 for none. */
    static int numeral(Inscription port) {
        return com.jams.relicforge.core.rune.works.WorksPanel.numeral(port.settings.get(com.jams.relicforge.core.rune.works.WorksPanel.NUMERAL));
    }

    /** Where items coming in through Intake {@code intake} wait: a writ-language module keeps a numbered Intake's apart. */
    private static List<ItemStack> arrivals(ModuleState m, Inscription intake) {
        return m.grid != null ? m.inFor(numeral(intake)) : m.in;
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
                WorksTerrain t = new WorksTerrain(level);
                ins.module.shape = WritService.gate(kind, ins, t, Shapes.find(kind, t, at.cell(), at.side()));
                ins.module.sinceShaped = 0;
            }
            if (!ins.module.shape.ok()) continue;
            if (f.pos().equals(pos) || ins.module.shape.blocks().contains(cell)) return ins;
        }
        return null;
    }

    /** Faces carved in the chunks round {@code pos}'s (a module is never wider than that). */
    static List<InscriptionData.Face> nearby(InscriptionData data, BlockPos pos) {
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
        push(c, n, module, own);
    }

    /**
     * A Gather (rf354) pulls dropped items from round its face: into the module or container it's carved on, like an
     * Intake from the world; on any other block, along channels to Intakes (or into a container in front), like an Outflow.
     */
    private static void gather(Cycle c, Node n) {
        if (c.spare.contains(n) || !n.on(c.level, c.now)) return;
        BlockPos front = n.pos.relative(n.dir);
        List<net.minecraft.world.entity.item.ItemEntity> found = c.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new AABB(front).inflate(WorksRules.GATHER_REACH), e -> e.isAlive() && !e.getItem().isEmpty() && !e.hasPickUpDelay()
                        && !e.getPersistentData().getBoolean(DEATH_DROP) && seen(c.level, n, e));
        if (found.isEmpty()) return;
        Node module = c.module(n.pos);
        IItemHandler own = module == null ? container(c, n) : null;
        if (module == null && own == null) {
            // Sent on along channels: the channel's own transit shows it, so no arc as well.
            push(c, n, null, new Dropped(found, (e, got) -> {}));
            return;
        }
        if (module != null && !module.kind().handlesItems) return;
        IItemHandler ground = new Dropped(found, (e, got) -> flyIn(c, n, e, got));
        int left = PORT_ITEMS;
        for (int slot = 0; slot < ground.getSlots() && left > 0; slot++) {
            ItemStack can = ground.extractItem(slot, left, true);
            if (can.isEmpty() || !n.passes(c.level, can) || (module != null && !takes(module, can))) continue;
            int take = module != null ? Math.min(can.getCount(), module.ins.module.roomIn() - bound(c, module))
                    : can.getCount() - ItemHandlerHelper.insertItemStacked(own, can, true).getCount();
            if (take <= 0) continue;
            ItemStack got = ground.extractItem(slot, take, false);
            if (module != null) ModuleState.add(module.ins.module.in, got);
            else {
                ItemStack back = ItemHandlerHelper.insertItemStacked(own, got, false);
                if (!back.isEmpty()) Block.popResource(c.level, front, back);
            }
            left -= got.getCount();
            c.worked.add(n);
            c.moved.add(n);
            c.data.setDirty();
        }
    }

    /** On an item a player dropped by dying (rf391): a Gather leaves it be, for its owner to come back for. */
    static final String DEATH_DROP = "relicforge_death_drop";

    /** Whether a player dropped this by dying (a Gather, standing or moving, leaves it be). */
    static boolean deathDrop(net.minecraft.world.entity.item.ItemEntity e) {
        return e.getPersistentData().getBoolean(DEATH_DROP);
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onPlayerDrops(net.minecraftforge.event.entity.living.LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer)) return;
        for (net.minecraft.world.entity.item.ItemEntity e : event.getDrops()) e.getPersistentData().putBoolean(DEATH_DROP, true);
    }

    /** rf355: what a Gather picks up is seen flying in an arc from where it lay to the face. */
    private static void flyIn(Cycle c, Node n, net.minecraft.world.entity.item.ItemEntity e, ItemStack got) {
        if (c.shown++ >= SHOWN) return;
        Vec3 from = e.position().add(0, 0.2, 0), to = ArrayRuntime.faceCentre(n.pos, n.dir);
        Vec3 mid = from.add(to).scale(0.5).add(0, 0.6 + from.distanceTo(to) * 0.15, 0);
        float[] pts = TransitPacket.flat(List.of(new double[] {from.x, from.y, from.z}, new double[] {mid.x, mid.y, mid.z},
                new double[] {to.x, to.y, to.z}));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> c.level.getChunkAt(n.pos)),
                new TransitPacket(got.copyWithCount(1), 6 + (int) Math.round(from.distanceTo(to) * 2), pts));
    }

    /** A Gather reaches only what it can see: nothing through a wall (into the next room, or a neighbour's). */
    private static boolean seen(ServerLevel level, Node n, net.minecraft.world.entity.item.ItemEntity e) {
        Vec3 from = ArrayRuntime.faceCentre(n.pos, n.dir).add(n.dir.getStepX() * 0.05, n.dir.getStepY() * 0.05, n.dir.getStepZ() * 0.05);
        Vec3 to = e.position().add(0, 0.15, 0);
        var hit = level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, null));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().equals(e.blockPosition());
    }

    /** Dropped items as a container a Gather takes from (it puts nothing back: what it can't send stays on the ground). */
    private record Dropped(List<net.minecraft.world.entity.item.ItemEntity> items,
                           java.util.function.BiConsumer<net.minecraft.world.entity.item.ItemEntity, ItemStack> took) implements IItemHandler {
        @Override
        public int getSlots() {
            return items.size();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return items.get(slot).getItem();
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            net.minecraft.world.entity.item.ItemEntity e = items.get(slot);
            ItemStack has = e.getItem();
            if (!e.isAlive() || has.isEmpty() || amount <= 0) return ItemStack.EMPTY;
            int k = Math.min(amount, has.getCount());
            if (simulate) return has.copyWithCount(k);
            ItemStack left = has.copy();
            ItemStack got = left.split(k);
            took.accept(e, got);
            if (left.isEmpty()) e.discard();
            else e.setItem(left);
            return got;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return false;
        }
    }

    /** What an Outflow or a Gather sends: off {@code module}'s output, or out of {@code own}. */
    private static void push(Cycle c, Node n, Node module, IItemHandler own) {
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
                if (back.getCount() < moved.getCount()) {
                    c.moved.add(n);
                    c.moved.add(facing);
                }
            }
            return;
        }
        IItemHandler ahead = aheadItems(c.level, n.pos, n.dir);
        if (ahead != null && c.module(front) == null) {
            int fits = batch.getCount() - ItemHandlerHelper.insertItemStacked(ahead, batch, true).getCount();
            if (fits > 0) {
                ItemStack moved = take(c, n, module, own, fits, false);
                giveBack(c, n, module, own, ItemHandlerHelper.insertItemStacked(ahead, moved, false));
                if (!moved.isEmpty()) c.moved.add(n);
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
        int ratio = com.jams.relicforge.core.rune.works.WorksPanel.ratio(n.ins.settings.get(com.jams.relicforge.core.rune.works.WorksPanel.RATIO));
        if (Works.split(n.p) && ratio > 1 && firsts.size() > 1) {
            // rf391: a Split set to a ratio. Each of its Intakes gets its share; Overflow ones take what wasn't sent.
            List<Node> ways = firsts.subList(0, Math.min(SPLIT_WAYS, firsts.size()));
            int[] want = WorksRules.ratioShares(ways.size(), ratio, batch.getCount(), n.ins.turn);
            n.ins.turn += batch.getCount();
            int left = batch.getCount();
            for (int i = 0; i < ways.size(); i++) {
                if (want[i] <= 0) continue;
                Node dest = ways.get(i);
                int room = room(c, dest, batch.copyWithCount(want[i]));
                if (room <= 0) continue;
                ItemStack moved = take(c, n, module, own, room, false);
                if (moved.isEmpty()) return;
                send(c, n, dest, routes.get(dest.face), moved);
                left -= moved.getCount();
            }
            for (Node dest : lasts) {
                if (left <= 0) return;
                int room = room(c, dest, batch.copyWithCount(left));
                if (room <= 0) continue;
                ItemStack moved = take(c, n, module, own, room, false);
                if (moved.isEmpty()) return;
                send(c, n, dest, routes.get(dest.face), moved);
                left -= moved.getCount();
            }
            return;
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
            // An Outflow carved with a numeral sends what a Give with its numeral sent first.
            ModuleState m = module.ins.module;
            int num = n.role == Works.Role.OUTFLOW ? numeral(n.ins) : 0;
            for (List<ItemStack> out : num > 0 && m.outPort.containsKey(num) ? List.of(m.outPort.get(num), m.out) : List.of(m.out)) {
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
        c.moved.add(from);
        c.moved.add(dest);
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

    /**
     * Stacks that reached the end of their channel go in. rf391: whatever won't goes back where it came from (its
     * module's output, or its container), or waits at the Intake for room while the Intake is still carved; only a stack
     * with neither end left drops.
     */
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
            if (left.isEmpty()) continue;
            left = home(level, data, t.fromPos, t.fromFace, left);
            if (left.isEmpty()) continue;
            Inscription to = data.get(t.toPos, t.toFace);
            if (to != null && to.worksRole() == Works.Role.INTAKE) {
                transit.add(new WorksData.Transit(left, t.fromPos, t.fromFace, t.toPos, t.toFace, now + WorksRules.CYCLE_TICKS));
                continue;
            }
            Vec3 at = ArrayRuntime.faceCentre(t.toPos, t.toFace);
            Block.popResource(level, BlockPos.containing(at), left);
        }
    }

    /** A stack its Intake wouldn't take, back to the module or container of the Outflow it left (rf391); returns what wouldn't go. */
    private static ItemStack home(ServerLevel level, InscriptionData data, BlockPos pos, Direction dir, ItemStack stack) {
        if (!level.isLoaded(pos)) return stack;
        Inscription from = data.get(pos, dir);
        if (from == null || from.worksRole() != Works.Role.OUTFLOW) return stack;
        Inscription module = moduleOf(level, data, pos);
        if (module != null) {
            ModuleState.add(module.module.out, stack);
            data.setDirty();
            return ItemStack.EMPTY;
        }
        IItemHandler own = ownItems(level, pos, dir);
        return own == null ? stack : ItemHandlerHelper.insertItemStacked(own, stack, false);
    }

    // --- fluids along troughs ---------------------------------------------------------------------------

    /** The fluid tanks of the block at {@code pos}, seen from {@code side}, or null. */
    static IFluidHandler fluidsAt(Level level, BlockPos pos, Direction side) {
        var be = level.getBlockEntity(pos);
        return be == null ? null : be.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().orElse(null);
    }

    /** Fluid a port moves a cycle: its module's tier's measure, or the least for a port on a container. */
    private static int portFluid(Cycle c, Node port) {
        Node m = c.module(port.pos);
        return WorksRules.PORT_FLUID[m == null ? 0 : Math.max(0, Math.min(2, m.ins.module.shape.tier()))];
    }

    /** How much a module's input tank holds: a Cistern's hollow's worth, else one tank. */
    private static int tankCap(Node module) {
        return module.kind() == ModuleKind.CISTERN ? module.ins.module.shape.size() * WorksRules.CISTERN_FLUID_PER_BLOCK : WorksRules.TANK;
    }

    /** Pours up to {@code stack} into a module's input tank; returns how much went (or would). */
    private static int fillModule(Node module, FluidStack stack, boolean simulate) {
        if (!module.kind().handlesFluids || stack.isEmpty() || !accepts(module.kind(), stack)) return 0;
        ModuleState m = module.ins.module;
        if (!m.tank.isEmpty() && !m.tank.isFluidEqual(stack)) return 0;
        int k = Math.min(stack.getAmount(), tankCap(module) - (m.tank.isEmpty() ? 0 : m.tank.getAmount()));
        if (k <= 0) return 0;
        if (!simulate) m.tank = fill(m.tank, new FluidStack(stack, k));
        return k;
    }

    /** The fluids each module can use: anything it couldn't would sit in its tank for good. */
    static boolean accepts(ModuleKind kind, FluidStack f) {
        boolean water = f.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER);
        boolean lava = f.getFluid().isSame(net.minecraft.world.level.material.Fluids.LAVA);
        return switch (kind) {
            case CAULDRON -> water;
            case LODESTAR -> Lodestars.accepts(f);
            case GARDEN -> Gardens.accepts(f);
            case CHILL -> water || lava || WorksFluids.isMolten(f);
            case MOULD -> water || WorksFluids.isBrew(f) || WorksFluids.isMolten(f) || !net.minecraftforge.fluids.FluidUtil.getFilledBucket(new FluidStack(f, 1000)).isEmpty();
            default -> true;
        };
    }

    /** Draws up to {@code max} out of a module: a Cistern's store, else what it made. */
    private static FluidStack drainModule(Node module, int max, boolean simulate) {
        ModuleState m = module.ins.module;
        boolean store = module.kind() == ModuleKind.CISTERN;
        FluidStack from = store ? m.tank : m.made;
        if (from.isEmpty() || max <= 0) return FluidStack.EMPTY;
        FluidStack out = new FluidStack(from, Math.min(max, from.getAmount()));
        if (!simulate) {
            FluidStack left = drain(from, out.getAmount());
            if (store) m.tank = left;
            else m.made = left;
        }
        return out;
    }

    /**
     * An Intake draws fluid from the tank in front of it into its module, or into the tank it's carved on. With no tank
     * in front, it draws from the world: a water source without end, a lava source a bucket's worth at a time (the
     * source is used up).
     */
    private static void pullFluid(Cycle c, Node n) {
        if (c.spare.contains(n) || !n.on(c.level, c.now)) return;
        BlockPos front = n.pos.relative(n.dir);
        Node module = c.module(n.pos);
        IFluidHandler own = module == null ? ownFluids(c.level, n.pos, n.dir) : null;
        if (module == null && own == null || module != null && !module.kind().handlesFluids) return;
        IFluidHandler from = aheadFluids(c.level, n.pos, n.dir);
        if (from == null) {
            pullSource(c, n, front, module, own);
            return;
        }
        FluidStack can = from.drain(portFluid(c, n), IFluidHandler.FluidAction.SIMULATE);
        if (can.isEmpty() || !n.passes(c.level, can)) return;
        int k = module != null ? fillModule(module, can, true) : own.fill(can, IFluidHandler.FluidAction.SIMULATE);
        if (k <= 0) return;
        FluidStack got = from.drain(new FluidStack(can, k), IFluidHandler.FluidAction.EXECUTE);
        if (got.isEmpty()) return;
        if (module != null) fillModule(module, got, false);
        else own.fill(got, IFluidHandler.FluidAction.EXECUTE);
        c.moved.add(n);
        c.data.setDirty();
    }

    private static void pullSource(Cycle c, Node n, BlockPos front, Node module, IFluidHandler own) {
        var fluid = c.level.getFluidState(front);
        if (!fluid.isSource()) return;
        boolean water = fluid.is(net.minecraft.tags.FluidTags.WATER), lava = fluid.is(net.minecraft.tags.FluidTags.LAVA);
        if (!water && !lava) return;
        FluidStack can = new FluidStack(water ? net.minecraft.world.level.material.Fluids.WATER : net.minecraft.world.level.material.Fluids.LAVA,
                water ? portFluid(c, n) : 1000);
        if (!n.passes(c.level, can)) return;
        int k = module != null ? fillModule(module, can, true) : own.fill(can, IFluidHandler.FluidAction.SIMULATE);
        // Lava comes a whole source at a time, or not at all.
        if (k <= 0 || lava && k < 1000) return;
        if (lava) {
            if (!(c.level.getBlockState(front).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) return;
            if (!Machines.allowed(c.level, n.ins.owner, front, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState())) return;
            c.level.setBlockAndUpdate(front, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        FluidStack got = new FluidStack(can, k);
        if (module != null) fillModule(module, got, false);
        else own.fill(got, IFluidHandler.FluidAction.EXECUTE);
        c.moved.add(n);
        c.data.setDirty();
    }

    /** How much of {@code stack} the Intake {@code n} could take now. */
    private static int fluidRoom(Cycle c, Node n, FluidStack stack) {
        if (c.spare.contains(n) || !n.on(c.level, c.now) || !n.passes(c.level, stack)) return 0;
        Node module = c.module(n.pos);
        if (module != null) return fillModule(module, stack, true);
        IFluidHandler own = ownFluids(c.level, n.pos, n.dir);
        return own == null ? 0 : own.fill(stack, IFluidHandler.FluidAction.SIMULATE);
    }

    private static void fluidInto(Cycle c, Node n, FluidStack stack) {
        if (!stack.isEmpty()) c.moved.add(n);
        Node module = c.module(n.pos);
        if (module != null) fillModule(module, stack, false);
        else {
            IFluidHandler own = ownFluids(c.level, n.pos, n.dir);
            if (own != null) own.fill(stack, IFluidHandler.FluidAction.EXECUTE);
        }
        c.data.setDirty();
    }

    /** An Outflow sends its module's fluid (or its tank's) into a tank in front, an Intake face to face, or along troughs. */
    private static void pushFluid(Cycle c, Node n) {
        if (c.spare.contains(n) || !n.on(c.level, c.now)) return;
        Node module = c.module(n.pos);
        IFluidHandler own = module == null ? ownFluids(c.level, n.pos, n.dir) : null;
        if (module == null && own == null || module != null && !module.kind().handlesFluids) return;
        int budget = portFluid(c, n);
        FluidStack batch = module != null ? drainModule(module, budget, true) : own.drain(budget, IFluidHandler.FluidAction.SIMULATE);
        if (batch.isEmpty() || !n.passes(c.level, batch)) return;
        if (Works.overflow(n.p) && module != null && module.kind() != ModuleKind.CISTERN
                && module.ins.module.made.getAmount() < WorksRules.TANK * 3 / 4) return;

        BlockPos front = n.pos.relative(n.dir);
        Node facing = c.byFace.get(new Cell.Face(WorksTerrain.cell(front), WorksTerrain.side(n.dir.getOpposite())));
        if (facing != null && facing.role == Works.Role.INTAKE) {
            int room = fluidRoom(c, facing, batch);
            if (room > 0) fluidInto(c, facing, takeFluid(c, n, module, own, room));
            return;
        }
        IFluidHandler ahead = aheadFluids(c.level, n.pos, n.dir);
        if (ahead != null && c.module(front) == null) {
            int fits = ahead.fill(batch, IFluidHandler.FluidAction.SIMULATE);
            if (fits > 0) {
                FluidStack moved = takeFluid(c, n, module, own, fits);
                int went = ahead.fill(moved, IFluidHandler.FluidAction.EXECUTE);
                if (went > 0) c.moved.add(n);
                if (went < moved.getAmount()) giveBackFluid(module, own, new FluidStack(moved, moved.getAmount() - went));
            }
            return;
        }

        Map<Cell.Face, List<Cell.Face>> routes = new LinkedHashMap<>();
        for (List<Cell.Face> r : Grooves.routes(n.face, c.troughs::contains,
                f -> c.byFace.containsKey(f) && c.byFace.get(f).role == Works.Role.INTAKE && !f.equals(n.face), c.terrain, WorksRules.ROUTE_LIMIT)) {
            routes.put(r.get(r.size() - 1), r);
        }
        if (routes.isEmpty()) return;
        List<Node> firsts = new ArrayList<>(), lasts = new ArrayList<>();
        for (Cell.Face end : routes.keySet()) {
            Node in = c.byFace.get(end);
            if (module != null && c.module(in.pos) == module) continue;
            (Works.overflow(in.p) ? lasts : firsts).add(in);
        }
        int ratio = com.jams.relicforge.core.rune.works.WorksPanel.ratio(n.ins.settings.get(com.jams.relicforge.core.rune.works.WorksPanel.RATIO));
        if (Works.split(n.p) && ratio > 1 && firsts.size() > 1) {
            // rf391: shared by the Split's ratio, as items are; Overflow Intakes take what's left.
            List<Node> ways = new ArrayList<>(firsts.subList(0, Math.min(SPLIT_WAYS, firsts.size())));
            int[] want = WorksRules.ratioAmounts(ways.size(), ratio, batch.getAmount(), n.ins.turn++);
            int left = batch.getAmount();
            List<Node> all = new ArrayList<>(ways);
            all.addAll(lasts);
            for (int i = 0; i < all.size() && left > 0; i++) {
                Node dest = all.get(i);
                int ask = i < ways.size() ? Math.min(left, want[i]) : left;
                if (ask <= 0) continue;
                int room = fluidRoom(c, dest, new FluidStack(batch, ask));
                if (room <= 0) continue;
                FluidStack moved = takeFluid(c, n, module, own, room);
                if (moved.isEmpty()) return;
                fluidInto(c, dest, moved);
                left -= moved.getAmount();
                showFluid(c, n, routes.get(dest.face), moved);
            }
            return;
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
        int share = Math.max(1, (batch.getAmount() + ways - 1) / ways);
        int left = batch.getAmount();
        for (Node dest : order) {
            if (left <= 0) break;
            int want = Math.min(left, Works.split(n.p) && firsts.contains(dest) ? share : left);
            int room = fluidRoom(c, dest, new FluidStack(batch, want));
            if (room <= 0) continue;
            FluidStack moved = takeFluid(c, n, module, own, room);
            if (moved.isEmpty()) break;
            fluidInto(c, dest, moved);
            left -= moved.getAmount();
            showFluid(c, n, routes.get(dest.face), moved);
        }
    }

    /** Fluid sent along a trough is shown to clients running down it. */
    private static void showFluid(Cycle c, Node n, List<Cell.Face> path, FluidStack moved) {
        if (c.shown++ >= SHOWN) return;
        int ticks = WorksRules.HOP_TICKS * Math.max(1, path.size() - 1);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> c.level.getChunkAt(n.pos)),
                new WorksFluidPacket(new FluidStack(moved, 1), ticks, TransitPacket.flat(Grooves.waypoints(path))));
    }

    /** Fluid a tank wouldn't take after all, back where it came from. */
    private static void giveBackFluid(Node module, IFluidHandler own, FluidStack back) {
        if (back.isEmpty()) return;
        if (module == null) {
            own.fill(back, IFluidHandler.FluidAction.EXECUTE);
            return;
        }
        ModuleState m = module.ins.module;
        if (module.kind() == ModuleKind.CISTERN) m.tank = fill(m.tank, back);
        else m.made = fill(m.made, back);
    }

    private static FluidStack takeFluid(Cycle c, Node n, Node module, IFluidHandler own, int max) {
        c.data.setDirty();
        c.moved.add(n);
        return module != null ? drainModule(module, max, false) : own.drain(max, IFluidHandler.FluidAction.EXECUTE);
    }

    // --- Mana ----------------------------------------------------------------------------------------

    /** This cycle's conduit networks. */
    private static List<Set<Cell.Face>> conduitNets(Cycle c) {
        if (c.conduitNets == null) c.conduitNets = c.conduits.isEmpty() ? List.of() : Grooves.networks(c.conduits, c.terrain);
        return c.conduitNets;
    }

    /** Which network's bells each module rings: a network is known by its first face, so its bells last from cycle to cycle. */
    private static void bellNets(Cycle c) {
        for (Set<Cell.Face> net : conduitNets(c)) {
            long key = Long.MAX_VALUE;
            for (Cell.Face f : net) key = Math.min(key, WorksTerrain.pos(f.cell()).asLong() * 6 + f.side().ordinal());
            for (Cell.Face f : net) {
                Node m = c.moduleAt.get(f.cell());
                if (m != null) c.bellNet.putIfAbsent(m, key);
            }
        }
    }

    private static void mana(Cycle c) {
        if (c.conduits.isEmpty()) return;
        for (Set<Cell.Face> net : conduitNets(c)) {
            Map<Inscription, ManaFlow.Member> members = new LinkedHashMap<>();
            Map<Inscription, InscriptionData.Face> where = new HashMap<>();
            Set<Cell> tapped = new HashSet<>();
            for (Cell.Face f : net) tapped.add(f.cell());
            Set<Inscription> onNet = new HashSet<>();
            int stores = 0;
            for (Cell cell : tapped) {
                Node m = c.moduleAt.get(cell);
                if (m != null && onNet.add(m.ins) && m.kind() == ModuleKind.CISTERN && m.ins.module.shape != null && m.ins.module.shape.ok()) stores++;
            }
            for (Inscription ins : onNet) {
                ModuleKind k = ins.module == null || ins.module.shape == null ? null : ins.module.shape.kind();
                if (k != null && k.grand()) c.cisterns.merge(ins, stores, Math::max);
                if (k == ModuleKind.WELLSPRING || k == ModuleKind.SPIRE || k == ModuleKind.WARD || k == ModuleKind.APOTHEOSIS) c.nets.computeIfAbsent(ins, x -> new ArrayList<>()).add(net);
            }
            for (Cell cell : tapped) {
                Node m = c.moduleAt.get(cell);
                if (m != null && !members.containsKey(m.ins)) {
                    ManaFlow.Kind kind = switch (m.kind()) {
                        case KILN, TAP -> ManaFlow.Kind.MAKER;
                        case CISTERN -> ManaFlow.Kind.STORE;
                        // rf401: the far end of an open gate hands on the Mana that came through, as a Cistern would
                        // (not back onto the network of the gate that opened it).
                        case GATEHOUSE -> {
                            Inscription payer = Gatehouses.relayFor(m.ins);
                            yield payer != null && !onNet.contains(payer) ? ManaFlow.Kind.STORE : ManaFlow.Kind.SPENDER;
                        }
                        // rf405: a Wellspring takes Mana in only to wake; awake, it gives all it draws up.
                        case WELLSPRING, REACTOR, SPIRE -> m.ins.module.awake ? ManaFlow.Kind.MAKER : ManaFlow.Kind.SPENDER;
                        default -> ManaFlow.Kind.SPENDER;
                    };
                    ManaFlow.Member member = new ManaFlow.Member(kind, m.ins.charge, cap(m.ins));
                    // A Kiln keeps enough to smelt on Mana for a while, and tops that up from Cisterns.
                    if (kind == ManaFlow.Kind.MAKER && m.kind() == ModuleKind.KILN) member.keep = Math.min(member.cap, WorksRules.KILN_KEEP);
                    // rf407: a Stormspire keeps enough to turn the day, so its page's sky calls can be paid for.
                    if (kind == ManaFlow.Kind.MAKER && m.kind() == ModuleKind.SPIRE) member.keep = Math.min(member.cap, com.jams.relicforge.core.rune.works.GrandRules.SPIRE_DAY);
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
            // Create integration: a Mana Brazier (or any ManaSink) standing against a tapped block draws off the network.
            Map<ManaSink, ManaFlow.Member> sinks = new java.util.IdentityHashMap<>();
            for (Cell cell : tapped) {
                BlockPos pos = WorksTerrain.pos(cell);
                for (Direction d : Direction.values()) {
                    BlockPos at = pos.relative(d);
                    if (!c.level.isLoaded(at)) continue;
                    if (c.level.getBlockEntity(at) instanceof ManaSink sink && !sinks.containsKey(sink))
                        sinks.put(sink, new ManaFlow.Member(ManaFlow.Kind.SPENDER, sink.manaCharge(), sink.manaCap()));
                }
            }
            // "A working lab" step 5: a run of a player's own grooves into the House's mains on the Research Floor draws
            // on them (secret.FloorMains), as a maker would.
            com.jams.relicforge.secret.FloorMains.Tap tap = com.jams.relicforge.secret.FloorMains.tap(c.level, net, c.data);
            ManaFlow.Member house = tap == null ? null : new ManaFlow.Member(ManaFlow.Kind.MAKER, tap.offer(), tap.offer());
            if (members.size() + sinks.size() + (house == null ? 0 : 1) < 2) continue;
            List<ManaFlow.Member> all = new ArrayList<>(members.values());
            all.addAll(sinks.values());
            if (house != null) all.add(house);
            ManaFlow.balance(all, WorksRules.efficiency(PlenumTaps.conduits(c.level, net.size())));
            sinks.forEach((sink, m) -> {
                if (Math.abs(m.charge - sink.manaCharge()) > 1e-6) sink.manaCharge(m.charge);
            });
            if (house != null && tap.offer() - house.charge > 1e-6) com.jams.relicforge.secret.FloorMains.siphon(c.level, tap, tap.offer() - house.charge);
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
        Map<Long, Held> held = ANCHORED.computeIfAbsent(c.level.dimension(), k -> new HashMap<>());
        Set<Long> keep = new HashSet<>();
        double cost = ServerConfig.anchorManaPerSecond() * WorksRules.CYCLE_TICKS / 20.0;
        List<Node> anchors = new ArrayList<>();
        for (Node n : c.modules) if (n.kind() == ModuleKind.ANCHOR && n.ins.module.shape.ok()) anchors.add(n);
        if (anchors.isEmpty() && held.isEmpty()) return;
        // rf391: each carver may run only so many Anchors, across every level (their awl's rank and the server's cap);
        // the ones they carved first run first. Those held elsewhere, or here out of reach of this cycle, count.
        Map<java.util.UUID, Integer> running = new HashMap<>();
        ANCHORED.forEach((dim, m) -> m.values().forEach(h -> {
            if (dim != c.level.dimension() || !c.level.isPositionEntityTicking(h.pos())) running.merge(h.owner(), 1, Integer::sum);
        }));
        anchors.sort(Comparator.<Node>comparingLong(n -> n.ins.order).thenComparingLong(n -> n.id));
        for (Node n : anchors) {
            ModuleState m = n.ins.module;
            long key = ArrayRuntime.id(n.pos, Direction.UP);
            int ring = 0;
            for (Cell.Face f : Shapes.outerFaces(m.shape, c.terrain)) if (c.conduits.contains(f)) ring++;
            int may = Works.anchors(n.ins.awl.rank(), ServerConfig.maxAnchorsPerPlayer());
            if (!ServerConfig.runeworksAnchors()) m.status = "works.relicforge.status.anchors_off";
            else if (ring < WorksRules.ANCHOR_RING) m.status = "works.relicforge.status.ring";
            else if (!n.on(c.level, c.now)) m.status = "works.relicforge.status.gated";
            else if (running.getOrDefault(n.ins.owner, 0) >= may) m.status = "works.relicforge.status.anchor_cap";
            // Audit 2026-10-25, P3: an owner long gone lets their chunks go, and every hold shares one chunk budget.
            else if (WorksOwners.idle(c.level.getServer(), n.ins.owner)) m.status = "works.relicforge.status.owner_idle";
            else if (!held.containsKey(key) && !ChunkHolds.fits(n.ins.owner, ChunkHolds.SITE)) m.status = "works.relicforge.status.chunk_budget";
            else if (n.ins.charge < cost * WritService.blots(n.ins)) m.status = "works.relicforge.status.no_mana";
            else {
                double before = n.ins.charge;
                n.ins.charge -= cost * WritService.blots(n.ins);
                c.data.setDirty();
                syncCharge(c, n, before);
                m.status = "works.relicforge.status.anchoring";
                running.merge(n.ins.owner, 1, Integer::sum);
                keep.add(key);
                if (!held.containsKey(key)) {
                    held.put(key, new Held(n.pos, n.ins.owner));
                    tickets(c.level, n.pos, true);
                }
            }
        }
        // An Anchor that's gone, broken, run dry or over its carver's cap lets its chunks go. One whose own chunk isn't
        // ticking can't be judged.
        for (Map.Entry<Long, Held> e : List.copyOf(held.entrySet())) {
            if (keep.contains(e.getKey())) continue;
            if (!c.level.isPositionEntityTicking(e.getValue().pos())) continue;
            held.remove(e.getKey());
            tickets(c.level, e.getValue().pos(), false);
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
                new WorksFxPacket(n.kind().id, n.pos.asLong(), (byte) n.dir.get3DDataValue(), n.ins.module.shape.size(), last.copyWithCount(1),
                        c.lastTarget.containsKey(n.id) ? c.lastTarget.get(n.id).asLong() : WorksFxPacket.NO_TARGET, n.ins.module.worked[n.ins.module.cycle % n.ins.module.worked.length]));
    }

    /**
     * How full what a face meets reads, 0 to 15 as a comparator would: the container in front, else the module or
     * container it's carved on (a module by its two buffers together).
     */
    static int measure(ServerLevel level, BlockPos pos, Direction face) {
        IItemHandler ahead = aheadItems(level, pos, face);
        if (ahead != null) return ItemHandlerHelper.calcRedstoneFromInventory(ahead);
        Inscription module = moduleOf(level, InscriptionData.get(level), pos);
        if (module != null) {
            int n = ModuleState.count(module.module.in) + ModuleState.count(module.module.out);
            return n == 0 ? 0 : 1 + (int) Math.floor(14.0 * n / (2 * WorksRules.BUFFER));
        }
        IItemHandler own = ownItems(level, pos, face);
        return own == null ? 0 : ItemHandlerHelper.calcRedstoneFromInventory(own);
    }

    /**
     * A keystone's carving went (broken, blasted, scraped, cracked): what its buffers held drops, and rf391 its fluid
     * goes back into the world rather than vanishing (a full Cistern held 125 buckets).
     */
    static void spill(ServerLevel level, BlockPos pos, Inscription ins) {
        if (ins.module == null) return;
        ModuleState m = ins.module;
        FluidStack tank = m.tank.copy(), made = m.made.copy();
        for (ItemStack s : m.spill()) Block.popResource(level, pos, s);
        m.heat = 0;
        pour(level, ins.owner, pos, m.shape, tank);
        pour(level, ins.owner, pos, m.shape, made);
    }

    /**
     * Fluid out of a broken module: molten metal sets into ingots and nuggets; water, lava and any fluid with a block
     * fill the module's hollow from the bottom up, a bucket a block, where its carver may build (what's left over is
     * lost); a brew, with nothing to hold it, is lost.
     */
    private static void pour(ServerLevel level, java.util.UUID owner, BlockPos pos, Shapes.Shape shape, FluidStack f) {
        if (f.isEmpty()) return;
        if (WorksFluids.isMolten(f)) {
            net.minecraft.world.item.Item metal = WorksFluids.sourceItem(f);
            if (metal == null) return;
            int ingots = f.getAmount() / WorksRules.INGOT_MB;
            for (int k = ingots; k > 0; k -= 64) Block.popResource(level, pos, new ItemStack(metal, Math.min(64, k)));
            ItemStack nuggets = WorksCrafting.loosen(level, metal);
            int bits = (f.getAmount() - ingots * WorksRules.INGOT_MB) / WorksRules.NUGGET_MB;
            if (bits > 0 && nuggets.is(net.minecraftforge.common.Tags.Items.NUGGETS)) Block.popResource(level, pos, nuggets.copyWithCount(bits));
            return;
        }
        if (WorksFluids.isBrew(f) || shape == null || !shape.ok()) return;
        net.minecraft.world.level.block.state.BlockState source = f.getFluid().defaultFluidState().createLegacyBlock();
        if (source.isAir() || !f.getFluid().defaultFluidState().isSource()) return;
        List<Cell> space = new ArrayList<>(shape.space());
        space.sort(Comparator.comparingInt(Cell::y));
        int buckets = f.getAmount() / 1000;
        for (Cell cell : space) {
            if (buckets <= 0) break;
            BlockPos at = WorksTerrain.pos(cell);
            if (!level.isLoaded(at) || !level.getBlockState(at).isAir() || !Machines.allowed(level, owner, at, source)) continue;
            level.setBlockAndUpdate(at, source);
            buckets--;
        }
    }

    /** What the slate shows about a works face. */
    static com.jams.relicforge.core.rune.works.WorksPanel.Status status(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        Works.Role role = ins.worksRole();
        if (role == null) return null;
        ModuleKind kind = role == Works.Role.MODULE ? Works.module(ins.compiled().program()) : null;
        ModuleState m = ins.module;
        Shapes.Shape shape = m == null ? null : m.shape;
        if (kind != null && shape == null) shape = Shapes.find(kind, new WorksTerrain(level), WorksTerrain.cell(pos), WorksTerrain.side(face));
        String status = m != null ? m.status : ins.portStatus != null && role.port() ? ins.portStatus : "works.relicforge.status.idle";
        if (shape != null && !shape.ok()) status = "works.relicforge.problem." + shape.problem();
        boolean ok = shape != null && shape.ok();
        List<com.jams.relicforge.core.rune.works.WorksPanel.Tank> tanks = new ArrayList<>();
        List<Map<String, Object>> notes = new ArrayList<>();
        if (kind != null && ok && m != null) {
            if (kind.handlesFluids) {
                int tankCap = kind == ModuleKind.CISTERN ? shape.size() * WorksRules.CISTERN_FLUID_PER_BLOCK : WorksRules.TANK;
                tanks.add(tank(m.tank, tankCap));
                if (kind == ModuleKind.STILL || kind == ModuleKind.CAULDRON) tanks.add(tank(m.made, WorksRules.TANK));
            }
            notes(level, pos, face, ins, kind, shape, m, notes);
        }
        String scores = kind != null && ok && m != null && kind.handlesItems && kind != ModuleKind.TENDER && ins.writ != null && ins.writ.lang
                ? WorksQuill.scores(level.getServer(), kind, ins) : null;
        return new com.jams.relicforge.core.rune.works.WorksPanel.Status(role, kind, status, ok ? shape.size() : 0, ok ? shape.tier() : -1,
                ins.charge, cap(ins), m == null ? 0 : ModuleState.count(m.in), m == null ? 0 : ModuleState.count(m.out), m == null ? 0 : m.heat,
                m == null ? 0 : m.perMinute(), ok ? Works.PORTS_BY_TIER[shape.tier()] : 0, tanks, notes, Map.copyOf(ins.settings),
                role.port() && Works.appraised(ins.compiled().program()), role == Works.Role.OUTFLOW && Works.split(ins.compiled().program()),
                kind == ModuleKind.GATEHOUSE ? Gatehouses.linkLabels(level, pos, ins) : kind == ModuleKind.LODESTAR ? Lodestars.labels(level, pos, ins) : List.of(),
                scores);
    }

    private static com.jams.relicforge.core.rune.works.WorksPanel.Tank tank(FluidStack f, int cap) {
        if (f.isEmpty()) return new com.jams.relicforge.core.rune.works.WorksPanel.Tank(null, 0, cap, 0);
        return new com.jams.relicforge.core.rune.works.WorksPanel.Tank(WorksFluids.panelName(f), f.getAmount(), cap, fluidColour(f));
    }

    /** A gauge colour for a fluid, on the server (no textures here): molten metal glows, brews purple, water blue, lava orange. */
    private static int fluidColour(FluidStack f) {
        if (WorksFluids.isMolten(f)) return 0xF08A3C;
        if (WorksFluids.isBrew(f)) return WorksFluids.brewOf(f).map(com.jams.relicforge.alchemy.BrewColours::of).orElse(0x9A6FD0);
        if (f.getFluid().isSame(net.minecraft.world.level.material.Fluids.LAVA)) return 0xFF7A1E;
        return 0x3F76E4;
    }

    /** The slate's extra lines for a formed module: its focus, its neighbours, warmth, a Cauldron's purifier and pot, a Mould's shape. */
    private static void notes(ServerLevel level, BlockPos pos, Direction face, Inscription ins, ModuleKind kind, Shapes.Shape shape, ModuleState m,
                              List<Map<String, Object>> notes) {
        var g = ins.focusGenome();
        String element = g == null || g.elements().isEmpty() ? null : g.elements().get(0);
        if (element != null) {
            // Writs: an element its writ doesn't name isn't bent in.
            boolean bent = !WritService.stale(ins) && !RelicContent.focusTable().bend(element, kind).plain();
            notes.add(Txt.of(bent ? "works.relicforge.note.focus" : "works.relicforge.note.focus_plain", Txt.of(ELEMENT_KEY + element)));
        }
        // Its temperament, one word, for a module its quill reads in the writ language.
        if (ins.writ != null && ins.writ.lang) notes.add(Txt.of("works.relicforge.note.temper", Txt.of("works.relicforge.temper." + WorksQuill.temper(ins, pos).id)));
        WorksTerrain terrain = new WorksTerrain(level);
        if (kind == ModuleKind.BORE) notes.add(Txt.of("works.relicforge.depth", (double) m.depth));
        if (kind == ModuleKind.CAULDRON || kind == ModuleKind.STILL) {
            boolean warm = m.warm || Shapes.heated(shape, terrain) || (!WritService.stale(ins) && RelicContent.focusTable().bend(element, kind).heat());
            notes.add(Txt.of(warm ? "works.relicforge.note.warm" : "works.relicforge.note.needs_heat"));
        }
        if (kind == ModuleKind.CAULDRON) {
            if (m.charges > 0) notes.add(Txt.of("works.relicforge.note.charges", (double) m.charges));
            if (!m.pot.isEmpty()) notes.add(Txt.of("works.relicforge.note.pot", (double) ModuleState.count(m.pot)));
            if (Shapes.water(shape, terrain) > 0) notes.add(Txt.of("works.relicforge.note.bowl_water"));
        }
        if (kind == ModuleKind.STILL) notes.add(Txt.of("works.relicforge.note.coil", (double) shape.size()));
        if (kind.grand()) GrandWorks.notes(level, pos, face, ins, kind, m, notes);
        if (kind == ModuleKind.CONSERVATOR) Conservators.notes(level, ins, m, notes);
        if (m.sparePorts > 0) {
            notes.add(Txt.of("works.relicforge.note.spare_ports", (double) m.sparePorts, Txt.of("works.relicforge.tier." + shape.tier()),
                    (double) Works.PORTS_BY_TIER[shape.tier()]));
        }
        if (m.wear > 0) {
            notes.add(Txt.of("works.relicforge.note.wear", (double) Math.min(100, Math.round(100.0 * m.wear / WorksRules.CRACK_CYCLES))));
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ANCHORED.clear();
        WorksCrafting.clear();
    }
}
