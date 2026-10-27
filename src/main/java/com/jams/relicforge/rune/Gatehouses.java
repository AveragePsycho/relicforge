package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.GateMouth;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.Side;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Gatehouses at work (grand works, rf401): two upright frames, anywhere, paired by laying a rubbing of one's keystone on
 * the other's. While one is on (its keystone's triggers hold, or it has none), awake and paired, it opens onto its
 * twin: a standing portal its carver and their allies walk through, items and fluid sent in through its Intakes come
 * out of its twin's Outflows (both ways), and Mana runs on into the twin's conduit network. The gate that opened pays:
 * {@link GrandRules#GATE_OPEN} to open, a hold each second by how far apart they are, and each crossing. The twin's
 * chunk is kept loaded while it's open. A Resonant gate keeps up to three pairings and opens onto the one picked on
 * its Works page.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Gatehouses {
    /** What holding a gate open costs from a frame on a Seam, into that Seam's room (Nether/End design 5.4). */
    static final double SEAM_HOLD = 0.5;

    private Gatehouses() {}

    /** Works settings: the pairings ("link0".."link2", each "dimension|x|y|z|face"), and which is picked ("gate"). */
    static final String LINK = "link", PICK = "gate";
    /** The twin a gate last paid to open onto: coming back up open onto that same twin is free. */
    static final String PAID = "gate_paid";
    /** The Works page button that unpairs the picked pairing (both ends). */
    public static final String UNLINK = "gate_unlink";
    /** Ticks between redraws of an open gate's membrane, and between hums. */
    static final int REDRAW = 8, HUM = 80;

    /** One end of a pairing: a Gatehouse keystone, wherever it is. */
    public record End(ResourceKey<Level> dim, BlockPos pos, Direction face) {
        String encode() {
            return dim.location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ() + "|" + face.getName();
        }

        static End decode(String s) {
            if (s == null) return null;
            String[] p = s.split("\\|");
            if (p.length != 5) return null;
            ResourceLocation dim = ResourceLocation.tryParse(p[0]);
            Direction face = Direction.byName(p[4]);
            if (dim == null || face == null) return null;
            try {
                return new End(ResourceKey.create(Registries.DIMENSION, dim), new BlockPos(Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                        Integer.parseInt(p[3])), face);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        static End of(ServerLevel level, BlockPos pos, Direction face) {
            return new End(level.dimension(), pos.immutable(), face);
        }
    }

    /** An open gate: the end that opened it and pays, its twin, both openings, and what it looks like. */
    static final class Open {
        final End from, to;
        final Inscription payer;
        final UUID owner;
        GateMouth here, there;
        long seed;
        int rarity;
        String delivery;
        List<String> elements;
        double hold;
        /** Still reaching for its twin (its chunk loading): not yet paid for or open. */
        boolean reaching = true;
        /** The ticket on the twin's chunk is in. */
        boolean ticket;
        /** A Lodestar Gate's tear (rf403): no keystone at the far end, which is a free-standing rift at a bearing. */
        boolean tear;
        /** A Seam Gate's (step 8): a tear onto a Seam's island from a Gatehouse with the Dragon Egg; anyone passes. */
        boolean seam;
        /** Mana each living thing costs to cross. */
        double crossing = GrandRules.GATE_CROSSING;
        /** A tear's own landing spot, its chunks kept loaded too (it can lie a chunk or two off the bearing). */
        BlockPos landing;

        Open(End from, End to, Inscription payer) {
            this.from = from;
            this.to = to;
            this.payer = payer;
            this.owner = payer.owner;
        }
    }

    /** Gates open or opening, by the end that opened them. */
    static final Map<End, Open> OPEN = new HashMap<>();

    /**
     * Whether an open Seam Gate (step 8) has an end within {@code reach} of {@code at}: its Gatehouse or its landing on the
     * Seam's island. A Knotted relic's partner is picked again there (evolve.Evolve).
     */
    public static boolean nearSeamGate(Level level, net.minecraft.world.phys.Vec3 at, double reach) {
        for (Open o : OPEN.values()) {
            if (!o.seam || o.reaching) continue;
            if (o.from.dim() == level.dimension() && o.from.pos().getCenter().distanceTo(at) <= reach) return true;
            if (o.to.dim() == level.dimension() && o.landing != null && o.landing.getCenter().distanceTo(at) <= reach) return true;
        }
        return false;
    }
    /** Creatures just come out of a gate, and the tick until which no gate takes them. */
    private static final Map<UUID, Long> RESTING = new HashMap<>();
    private static long ticks;

    // --- the cycle ---------------------------------------------------------------------------------------

    /** A Gatehouse that can't run this cycle (unformed, asleep, no core, turned off): it closes if it was open. */
    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        End here = End.of(c.level, n.pos, n.dir);
        Open o = OPEN.get(here);
        if (o != null) close(c.level.getServer(), o, true);
        if (n.ins.module != null && n.ins.module.gateOpen) {
            n.ins.module.gateOpen = false;
            c.data.setDirty();
        }
    }

    /** A formed, awake Gatehouse's cycle: open, hold, pass things through, or close. */
    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        if (SeamGates.egged(c.level, n.pos)) {
            SeamGates.run(c, n);
            return;
        }
        ModuleState m = n.ins.module;
        MinecraftServer server = c.level.getServer();
        End here = End.of(c.level, n.pos, n.dir);
        Open mine = OPEN.get(here);
        // Opened from the far side: that end runs it.
        Open held = heldBy(here);
        if (held != null && mine == null) {
            m.status = held.reaching ? "works.relicforge.status.gate_reaching" : "works.relicforge.status.gate_held";
            return;
        }
        int ring = 0;
        for (Cell.Face f : Shapes.gateRing(m.shape, n.face.side())) if (c.conduits.contains(f)) ring++;
        String why = null;
        End twin = picked(n.ins, m.shape.tier());
        if (ring < Shapes.gateRing(m.shape, n.face.side()).size()) why = "works.relicforge.status.gate_ring";
        else if (twin == null) why = "works.relicforge.status.gate_unpaired";
        else if (!n.on(c.level, c.now)) why = "works.relicforge.status.gated";
        if (mine != null && (why != null || !mine.to.equals(twin))) {
            close(server, mine, true);
            mine = null;
            m.gateOpen = false;
            c.data.setDirty();
        }
        if (why != null) {
            m.status = why;
            // Shut, it pays to open again (a gate left open over a restart doesn't).
            if (m.gateOpen) {
                m.gateOpen = false;
                c.data.setDirty();
            }
            return;
        }
        if (mine == null) {
            // One gate to an opening: a twin already open, or held open by another gate, is busy.
            Open other = heldBy(twin);
            if (OPEN.containsKey(twin) || (other != null && !other.from.equals(here))) {
                m.status = "works.relicforge.status.gate_twin_busy";
                if (m.gateOpen) {
                    m.gateOpen = false;
                    c.data.setDirty();
                }
                return;
            }
            mine = new Open(here, twin, n.ins);
            OPEN.put(here, mine);
        }
        mine.here = GateMouth.of(m.shape, n.face.side());
        RelicGenome g = n.ins.focusGenome();
        mine.seed = g.seed();
        mine.rarity = g.rarity().ordinal();
        mine.delivery = g.delivery();
        mine.elements = g.elements();
        ServerLevel far = server.getLevel(twin.dim());
        if (far == null) {
            fail(c, n, mine, "works.relicforge.status.gate_twin_gone");
            return;
        }
        if (!mine.ticket) {
            // Audit 2026-10-25, P3: the twin's chunks count in its carver's chunk budget, with their Anchors.
            if (!ChunkHolds.fits(mine.owner, ChunkHolds.SITE)) {
                fail(c, n, mine, "works.relicforge.status.chunk_budget");
                return;
            }
            ticket(far, twin.pos(), true);
            mine.ticket = true;
        }
        if (!far.isLoaded(twin.pos())) {
            if (!mine.reaching) fail(c, n, mine, "works.relicforge.status.gate_twin_gone");
            else m.status = "works.relicforge.status.gate_reaching";
            return;
        }
        Inscription other = twinAt(far, twin);
        Shapes.Shape shape = other == null ? null
                : Shapes.find(ModuleKind.GATEHOUSE, new WorksTerrain(far), WorksTerrain.cell(twin.pos()), WorksTerrain.side(twin.face()));
        if (other == null || !shape.ok()) {
            fail(c, n, mine, "works.relicforge.status.gate_twin_gone");
            return;
        }
        mine.there = GateMouth.of(shape, WorksTerrain.side(twin.face()));
        double apart = GrandRules.apart(n.pos.getX(), n.pos.getY(), n.pos.getZ(), c.level.dimensionType().coordinateScale(),
                twin.pos().getX(), twin.pos().getY(), twin.pos().getZ(), far.dimensionType().coordinateScale());
        mine.hold = GrandRules.gateHold(apart, far != c.level);
        // Nether/End step 7 (design 5.4): a frame on a Seam's island pays half for routes into that Seam's room.
        if (com.jams.relicforge.interstice.IntersticeWorld.seamTo(c.level, n.pos, far.dimension())) mine.hold *= SEAM_HOLD;
        double before = n.ins.charge;
        if (mine.reaching) {
            // Coming back up after a restart or its chunk reloading, a gate left open doesn't pay to open again.
            double open = m.gateOpen && twin.encode().equals(n.ins.settings.get(PAID)) ? 0 : GrandRules.GATE_OPEN;
            if (n.ins.charge < open) {
                m.status = "works.relicforge.status.no_mana";
                return;
            }
            n.ins.charge -= open;
            n.ins.settings.put(PAID, twin.encode());
            mine.reaching = false;
            m.gateOpen = true;
            c.data.setDirty();
            c.level.playSound(null, n.pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.5f, 1.6f);
            far.playSound(null, twin.pos(), SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 0.5f, 1.6f);
            draw(c.level, mine, mine.here);
            draw(far, mine, mine.there);
        }
        double hold = GrandWorks.upkeep(n.ins, mine.hold) * WorksRules.CYCLE_TICKS / 20.0;
        if (n.ins.charge < hold) {
            fail(c, n, mine, "works.relicforge.status.no_mana");
            return;
        }
        n.ins.charge -= hold;
        if (other.module == null) other.module = new ModuleState();
        send(c, n.ins, n.ins.module, other.module, far);
        send(c, n.ins, other.module, n.ins.module, c.level);
        relay(n.ins, other, apart);
        c.data.setDirty();
        InscriptionData.get(far).setDirty();
        WorksRuntime.syncCharge(c, n, before);
        m.status = "works.relicforge.status.gate_open";
    }

    /** A gate that can't hold: it closes, and says why. */
    static void fail(WorksRuntime.Cycle c, WorksRuntime.Node n, Open o, String why) {
        close(c.level.getServer(), o, !o.reaching);
        n.ins.module.gateOpen = false;
        n.ins.module.status = why;
        c.data.setDirty();
    }

    /** Items and fluid waiting at one end go out of the other, paid for by the gate that opened. */
    private static void send(WorksRuntime.Cycle c, Inscription payer, ModuleState from, ModuleState to, ServerLevel toLevel) {
        int left = GrandRules.GATE_ITEMS;
        while (!from.in.isEmpty() && left > 0 && to.roomOut() > 0 && payer.charge >= GrandRules.GATE_PER_STACK) {
            ItemStack head = from.in.get(0);
            int k = Math.min(Math.min(left, head.getCount()), to.roomOut());
            ItemStack moved = head.split(k);
            if (head.isEmpty()) from.in.remove(0);
            ModuleState.add(to.out, moved);
            payer.charge -= GrandRules.GATE_PER_STACK;
            left -= k;
        }
        if (from.tank.isEmpty()) return;
        FluidStack f = from.tank;
        if (!to.made.isEmpty() && !to.made.isFluidEqual(f)) return;
        int room = WorksRules.TANK - (to.made.isEmpty() ? 0 : to.made.getAmount());
        int k = Math.min(Math.min(GrandRules.GATE_FLUID, f.getAmount()), room);
        double cost = GrandRules.GATE_PER_BUCKET * k / 1000.0;
        if (k <= 0 || payer.charge < cost) return;
        payer.charge -= cost;
        to.made = WorksRuntime.fill(to.made, new FluidStack(f, k));
        from.tank = f.getAmount() - k <= 0 ? FluidStack.EMPTY : new FluidStack(f, f.getAmount() - k);
    }

    /**
     * Mana runs on from the gate that opened into its twin, which hands it to its own network as a Cistern would
     * ({@link #relayFor}). The opener keeps enough back to hold the gate a minute; what crosses loses a long conduit's share.
     */
    private static void relay(Inscription payer, Inscription twin, double apart) {
        Open o = null;
        for (Open x : OPEN.values()) if (x.payer == payer) o = x;
        double keep = Math.max(GrandRules.GATE_OPEN, o == null ? 0 : o.hold * 60);
        double spare = payer.charge - keep;
        double cap = WorksRuntime.cap(twin);
        double room = cap - twin.charge;
        if (spare <= 1 || room <= 1) return;
        double eff = WorksRules.efficiency(WorksRules.FREE_CONDUITS * 2);
        double arrive = Math.min(room, spare * eff);
        payer.charge -= arrive / eff;
        twin.charge += arrive;
    }

    /**
     * The keystone of the gate that opened onto {@code ins}, when {@code ins} is the far end of an open gate (null when
     * it isn't): on its own network the far end gives out the Mana that came through, as a Cistern would.
     */
    static Inscription relayFor(Inscription ins) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return null;
        for (Open o : OPEN.values()) {
            if (o.reaching || o.tear) continue;
            ServerLevel far = server.getLevel(o.to.dim());
            if (far != null && twinAt(far, o.to) == ins) return o.payer;
        }
        return null;
    }

    /** The open gate whose twin is {@code end}, if one is. */
    static Open heldBy(End end) {
        for (Open o : OPEN.values()) if (o.to.equals(end)) return o;
        return null;
    }

    /** The live Gatehouse keystone at {@code end}, or null. */
    static Inscription twinAt(ServerLevel level, End end) {
        Inscription ins = InscriptionData.get(level).get(end.pos(), end.face());
        if (ins == null || ins.worksRole() != Works.Role.MODULE) return null;
        return Works.module(ins.compiled().program()) == ModuleKind.GATEHOUSE ? ins : null;
    }

    /** The pairing a gate opens onto: the one picked on its page, among those its tier lets it keep. */
    static End picked(Inscription ins, int tier) {
        List<End> links = links(ins);
        int keep = GrandRules.GATE_LINKS[Math.max(0, Math.min(2, tier))];
        int pick = pick(ins);
        if (pick >= links.size() || pick >= keep) pick = 0;
        return links.isEmpty() ? null : links.get(pick);
    }

    static int pick(Inscription ins) {
        try {
            return Math.max(0, Integer.parseInt(ins.settings.getOrDefault(PICK, "0")));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A gate's pairings, in the order they were made. */
    static List<End> links(Inscription ins) {
        List<End> out = new ArrayList<>();
        for (int i = 0; i < GrandRules.GATE_LINKS[2]; i++) {
            End e = End.decode(ins.settings.get(LINK + i));
            if (e != null) out.add(e);
        }
        return out;
    }

    private static void setLinks(Inscription ins, List<End> links) {
        for (int i = 0; i < GrandRules.GATE_LINKS[2]; i++) {
            if (i < links.size()) ins.settings.put(LINK + i, links.get(i).encode());
            else ins.settings.remove(LINK + i);
        }
        if (pick(ins) >= Math.max(1, links.size())) ins.settings.put(PICK, "0");
    }

    // --- pairing -----------------------------------------------------------------------------------------

    /** What a rubbing of a Gatehouse's keystone remembers: where that keystone is (rf401). */
    static final String RUBBED_GATE = "Gate";

    /** A rubbing taken of a Gatehouse's keystone is written with where it is, so laying it on another pairs the two. */
    static void rubbed(ItemStack rubbing, ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        if (!isGate(ins) || !Rubbings.full(rubbing)) return;
        rubbing.getTag().getCompound(Rubbings.TAG).putString(RUBBED_GATE, End.of(level, pos, face).encode());
    }

    /** Where the Gatehouse keystone a rubbing was taken of stands, or null when it wasn't one. */
    private static String rubbedGate(ItemStack rubbing) {
        if (!Rubbings.full(rubbing)) return null;
        String s = rubbing.getTag().getCompound(Rubbings.TAG).getString(RUBBED_GATE);
        return s.isEmpty() ? null : s;
    }

    /** Whether a rubbing remembers a Gatehouse's keystone. */
    static boolean pairs(ItemStack rubbing) {
        return rubbedGate(rubbing) != null;
    }

    static boolean isGate(Inscription ins) {
        return ins != null && ins.worksRole() == Works.Role.MODULE && Works.module(ins.compiled().program()) == ModuleKind.GATEHOUSE;
    }

    /**
     * Lays a Gatehouse's rubbing on another Gatehouse's keystone: the two are paired (the new pairing picked on the one
     * it was laid on). Both must be the player's own. Returns whether it said anything (it always does on a gate).
     */
    static boolean pair(ServerPlayer player, ItemStack rubbing, ServerLevel level, BlockPos pos, Direction face, Inscription target) {
        End there = End.decode(rubbedGate(rubbing)), here = End.of(level, pos, face);
        if (there == null || !isGate(target)) return false;
        if (there.equals(here)) {
            tell(player, "message.relicforge.gate.same");
            return true;
        }
        ServerLevel otherLevel = player.server.getLevel(there.dim());
        Inscription other = otherLevel == null ? null : twinAt(otherLevel, there);
        if (other == null) {
            tell(player, "message.relicforge.gate.gone");
            return true;
        }
        boolean op = player.getAbilities().instabuild;
        if (!op && (!target.owner.equals(player.getUUID()) || !other.owner.equals(player.getUUID()))) {
            tell(player, "message.relicforge.gate.not_yours");
            return true;
        }
        List<End> mineLinks = links(target), theirs = links(other);
        if (mineLinks.contains(there)) {
            tell(player, "message.relicforge.gate.already");
            return true;
        }
        int max = GrandRules.GATE_LINKS[2];
        boolean known = theirs.contains(here);
        if (mineLinks.size() >= max || (!known && theirs.size() >= max)) {
            tell(player, "message.relicforge.gate.full", max);
            return true;
        }
        mineLinks.add(there);
        if (!known) theirs.add(here);
        setLinks(target, mineLinks);
        setLinks(other, theirs);
        target.settings.put(PICK, String.valueOf(mineLinks.size() - 1));
        InscriptionData.get(level).setDirty();
        InscriptionData.get(otherLevel).setDirty();
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, 0.8f);
        player.displayClientMessage(Component.translatable("message.relicforge.gate.paired", there.pos().getX(), there.pos().getY(),
                there.pos().getZ(), Component.literal(there.dim().location().getPath())).withStyle(ChatFormatting.DARK_AQUA), true);
        return true;
    }

    /** The Works page's unpair button: the picked pairing goes from both ends. */
    static void unlink(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        List<End> links = links(ins);
        if (links.isEmpty()) return;
        int pick = Math.min(pick(ins), links.size() - 1);
        End gone = links.remove(pick);
        setLinks(ins, links);
        ins.settings.put(PICK, "0");
        InscriptionData.get(level).setDirty();
        ServerLevel far = level.getServer().getLevel(gone.dim());
        Inscription other = far == null ? null : InscriptionData.get(far).get(gone.pos(), gone.face());
        if (other != null) {
            List<End> theirs = links(other);
            theirs.remove(End.of(level, pos, face));
            setLinks(other, theirs);
            InscriptionData.get(far).setDirty();
        }
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 1f, 0.7f);
    }

    // --- every tick: crossing, drawing --------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || OPEN.isEmpty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ticks++;
        Iterator<Open> it = OPEN.values().iterator();
        List<Open> dropped = new ArrayList<>();
        while (it.hasNext()) {
            Open o = it.next();
            ServerLevel here = server.getLevel(o.from.dim()), far = server.getLevel(o.to.dim());
            // The opening end gone out of reach (nobody near): the gate stands closed until it's back, its twin let go.
            if (here == null || far == null || !here.isPositionEntityTicking(o.from.pos())) {
                dropped.add(o);
                continue;
            }
            // Its keystone scraped or broken since the last cycle: it shuts now, not when the next cycle notices.
            ModuleState pm = o.payer.module;
            Inscription key = o.tear && !o.seam ? Lodestars.keystoneAt(here, o.from) : twinAt(here, o.from);
            if (ticks % 20 == 0 && (key != o.payer || pm == null || !pm.awake || pm.shape == null || !pm.shape.ok()
                    || WorksOwners.asleep(server, o.owner))) {
                dropped.add(o);
                continue;
            }
            if (o.reaching || o.here == null || o.there == null) continue;
            // A tear has no frame to break: its landing filled in, or its place closed since, and it shuts.
            if (o.tear && ticks % 20 == 0 && !Lodestars.stillSafe(far, o)) {
                dropped.add(o);
                continue;
            }
            if (ticks % REDRAW == 0) {
                draw(here, o, o.here);
                draw(far, o, o.there);
            }
            if (ticks % HUM == 0) {
                hum(here, o.here);
                hum(far, o.there);
            }
            cross(server, o, here, o.here, far, o.there);
            cross(server, o, far, o.there, here, o.here);
        }
        for (Open o : dropped) close(server, o, false);
        if (!RESTING.isEmpty()) RESTING.values().removeIf(until -> until < ticks);
    }

    /** Sends whoever stepped into {@code in} out of {@code out}. */
    private static void cross(MinecraftServer server, Open o, ServerLevel inLevel, GateMouth in, ServerLevel outLevel, GateMouth out) {
        double[] c = in.centre();
        Side across = in.across();
        double hx = Math.abs(across.dx) * in.w() / 2.0 + Math.abs(in.normal().dx) * 0.5;
        double hz = Math.abs(across.dz) * in.w() / 2.0 + Math.abs(in.normal().dz) * 0.5;
        AABB box = new AABB(c[0] - hx, in.y0() - 0.5, c[2] - hz, c[0] + hx, in.y0() + in.h(), c[2] + hz);
        ServerPlayer owner = server.getPlayerList().getPlayer(o.owner);
        for (Entity e : inLevel.getEntities((Entity) null, box, e -> mayPass(o, owner, e))) {
            if (RESTING.containsKey(e.getUUID()) || !in.inside(e.getX(), e.getY(), e.getZ())) continue;
            if (e instanceof Projectile && inLevel != outLevel) continue;
            boolean living = e instanceof LivingEntity;
            if (living && o.payer.charge < o.crossing) continue;
            // A tear is a door's width: nothing bigger goes through it either way.
            if (o.tear && (e.getBbHeight() > GrandRules.TEAR_H || e.getBbWidth() > GrandRules.TEAR_W + 0.4)) continue;
            Vec3 was = e.position();
            Vec3 v = e instanceof ServerPlayer p ? p.position().subtract(p.xo, p.yo, p.zo) : e.getDeltaMovement();
            double along = v.x * in.normal().dx + v.z * in.normal().dz;
            boolean forward = Math.abs(along) > 1e-3 ? along > 0 : in.depth(e.xo, e.zo) < 0;
            double deg = in.turn(out);
            // A tear's back is wherever the landing found room for it: whoever goes in comes out of its front, turned to face away.
            if (o.tear && out == o.there && !forward) {
                forward = true;
                deg += 180;
            }
            double[] at = in.exit(out, e.getX(), e.getY(), e.getZ(), forward, e.getBbWidth() / 2, e.getBbHeight());
            // Never into a wall: something built across the far side holds them back.
            if (!outLevel.noCollision(e.getDimensions(e.getPose()).makeBoundingBox(at[0], at[1], at[2]))) continue;
            double[] h = com.jams.relicforge.core.gate.GateTurn.turn(v.x, v.z, deg);
            Entity arrived = carry(e, outLevel, new Vec3(at[0], at[1], at[2]), new Vec3(h[0], v.y, h[1]), (float) (e.getYRot() + deg));
            if (arrived == null) continue;
            arrived.fallDistance = 0;
            RESTING.put(arrived.getUUID(), ticks + GrandRules.GATE_REST_TICKS);
            if (living) {
                o.payer.charge -= o.crossing;
                ServerLevel payerLevel = server.getLevel(o.from.dim());
                if (payerLevel != null) InscriptionData.get(payerLevel).setDirty();
                com.jams.relicforge.effect.RelicSounds.play(inLevel, was.x, was.y, was.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.4f);
                com.jams.relicforge.effect.RelicSounds.play(outLevel, at[0], at[1], at[2], SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.2f);
            }
        }
    }

    /** Its carver and their allies, their pets and thralls, dropped items and their own shots: no one else. */
    private static boolean mayPass(Open o, ServerPlayer owner, Entity e) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof ItemEntity) return true;
        if (e instanceof Projectile p) {
            if (p.getDeltaMovement().lengthSqr() < 0.01) return false;
            return p.getOwner() instanceof LivingEntity l && mayPass(o, owner, l);
        }
        if (!(e instanceof LivingEntity l) || com.jams.relicforge.cast.EffectPrimitives.boss(l)) return false;
        MinecraftServer server = l.getServer();
        // A Seam Gate is the whole server's (step 8): anyone walks through it.
        if (server == null || (!o.seam && !WorksAllies.ally(server, o.owner, l))) return false;
        // Into (or out of) someone's estate, only those the estate admits (rf412).
        for (End end : List.of(o.from, o.to)) {
            ServerLevel lv = server.getLevel(end.dim());
            if (lv != null && !Demesnes.admitsAt(lv, end.pos(), l)) return false;
        }
        return true;
    }

    /** Moves {@code e} to {@code dest} in {@code to}, moving and facing as given. Null if it couldn't go. */
    private static Entity carry(Entity e, ServerLevel to, Vec3 dest, Vec3 motion, float yaw) {
        if (e instanceof ServerPlayer p) {
            boolean same = p.level() == to;
            p.teleportTo(to, dest.x, dest.y, dest.z, yaw, p.getXRot());
            // Another mod may refuse the trip to another dimension.
            if (p.level() != to) return null;
            // Nether/End step 7: a trip counts for "in transit", and one inside a dimension pulses on its room's Strand
            // too (a trip between dimensions already does: interstice.Traffic).
            com.jams.relicforge.interstice.Transit.mark(p);
            if (same) {
                com.jams.relicforge.core.interstice.Room room = com.jams.relicforge.interstice.Traffic.room(to.dimension());
                if (room != null) com.jams.relicforge.interstice.Traffic.pulse(p.server.getLevel(net.minecraft.world.level.Level.END), room, false, p.getRandom().nextLong());
            }
            p.setDeltaMovement(motion);
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
            return p;
        }
        if (e.level() == to) {
            e.teleportTo(dest.x, dest.y, dest.z);
            e.setYRot(yaw);
            e.setYHeadRot(yaw);
            e.setDeltaMovement(motion);
            e.hurtMarked = true;
            return e;
        }
        to.getChunk(BlockPos.containing(dest));
        return e.changeDimension(to, new ITeleporter() {
            @Override
            public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                return new PortalInfo(dest, motion, yaw, entity.getXRot());
            }

            @Override
            public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
                return false;
            }
        });
    }

    // --- opening, closing, drawing -------------------------------------------------------------------------

    /** Shuts a gate: its twin's chunk let go, and (when {@code shown}) its membrane pinched shut at both ends. */
    static void close(MinecraftServer server, Open o, boolean shown) {
        OPEN.remove(o.from);
        ServerLevel here = server == null ? null : server.getLevel(o.from.dim()), far = server == null ? null : server.getLevel(o.to.dim());
        if (o.ticket && far != null) ticket(far, o.to.pos(), false);
        if (o.landing != null && far != null) ticket(far, o.landing, false);
        o.landing = null;
        o.ticket = false;
        if (!shown || o.reaching) return;
        if (here != null && o.here != null) shut(here, o, o.here);
        if (far != null && o.there != null) shut(far, o, o.there);
    }

    /** Chunks {@code owner}'s open gates and tears keep loaded at their far ends (audit 2026-10-25, P3: {@link ChunkHolds}). */
    static int heldChunks(UUID owner) {
        int n = 0;
        for (Open o : OPEN.values()) {
            if (!o.owner.equals(owner)) continue;
            if (o.ticket) n += ChunkHolds.SITE;
            if (o.landing != null) n += ChunkHolds.SITE;
        }
        return n;
    }

    /** Every gate or tear open now, for {@code /relicforge works list}: its opening end, far end and owner. */
    static List<Open> open() {
        return List.copyOf(OPEN.values());
    }

    static void ticket(ServerLevel level, BlockPos pos, boolean add) {
        // The chunks round the twin's keystone too: a wide frame often stands across a chunk border.
        ChunkPos c = new ChunkPos(pos);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) ForgeChunkManager.forceChunk(level, RelicForge.MODID, pos, c.x + dx, c.z + dz, add, true);
        }
    }

    static void draw(ServerLevel level, Open o, GateMouth m) {
        // A tear's far end is a ragged rift, not a framed membrane.
        vfx(level, o, m, o.tear && m == o.there ? VfxPacket.Kind.PORTAL : VfxPacket.Kind.FRAME_PORTAL);
    }

    private static void shut(ServerLevel level, Open o, GateMouth m) {
        vfx(level, o, m, VfxPacket.Kind.PORTAL_CLOSE);
        double[] c = m.centre();
        level.playSound(null, BlockPos.containing(c[0], c[1], c[2]), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.7f, 1.3f);
    }

    private static void vfx(ServerLevel level, Open o, GateMouth m, VfxPacket.Kind kind) {
        double[] c = m.centre();
        Vec3 centre = new Vec3(c[0], c[1], c[2]);
        Vec3 facing = centre.add(m.normal().dx, 0, m.normal().dz);
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(c[0], c[1], c[2], 96, level.dimension())),
                new VfxPacket(kind, o.seed, o.rarity, o.delivery, o.elements, centre, facing, m.w() / 2f, m.h() / 2f));
    }

    private static void hum(ServerLevel level, GateMouth m) {
        double[] c = m.centre();
        com.jams.relicforge.effect.RelicSounds.play(level, c[0], c[1], c[2], SoundEvents.PORTAL_AMBIENT, SoundSource.AMBIENT, 0.15f, 1.3f);
    }

    static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.DARK_AQUA), true);
    }

    // --- its page ------------------------------------------------------------------------------------------

    /** The Works page's lines for a Gatehouse: its pairings (the picked one marked), and what holding it open costs. */
    static void notes(ServerLevel level, BlockPos pos, Direction face, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        if (SeamGates.egged(level, pos)) {
            SeamGates.notes(level, ins, notes);
            return;
        }
        List<End> links = links(ins);
        if (links.isEmpty()) {
            notes.add(Txt.of("works.relicforge.note.gate_pair"));
            return;
        }
        Open o = OPEN.get(End.of(level, pos, face));
        if (o != null && !o.reaching) notes.add(Txt.of("works.relicforge.note.gate_hold", Math.round(o.hold * 10) / 10.0));
        int keep = m.shape == null || !m.shape.ok() ? 1 : GrandRules.GATE_LINKS[m.shape.tier()];
        if (links.size() > keep) notes.add(Txt.of("works.relicforge.note.gate_spare", (double) keep));
    }

    /** Each pairing as a line for the page's picker: where the twin stands and how far off. */
    static List<Map<String, Object>> linkLabels(ServerLevel level, BlockPos pos, Inscription ins) {
        if (SeamGates.egged(level, pos)) return SeamGates.labels(level, ins);
        List<Map<String, Object>> out = new ArrayList<>();
        for (End e : links(ins)) {
            ServerLevel far = level.getServer().getLevel(e.dim());
            double apart = far == null ? 0 : GrandRules.apart(pos.getX(), pos.getY(), pos.getZ(), level.dimensionType().coordinateScale(),
                    e.pos().getX(), e.pos().getY(), e.pos().getZ(), far.dimensionType().coordinateScale());
            out.add(Txt.of("works.relicforge.gate.link", Txt.lit(e.dim().location().getPath()), (double) e.pos().getX(), (double) e.pos().getY(),
                    (double) e.pos().getZ(), (double) Math.round(apart)));
        }
        return out;
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        OPEN.clear();
        Lodestars.clear();
        RESTING.clear();
    }
}
