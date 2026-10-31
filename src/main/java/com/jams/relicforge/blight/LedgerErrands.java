package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.Errands;
import com.jams.relicforge.core.blight.ledger.QuestKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.rune.InscriptionData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The Ledger's errands in the world (rf234; the offers themselves are core {@link Errands}): the day's asks, wild rune
 * traps near players, and structures near where the book was opened; and the hooks that move them on (the forge, the
 * altar, the lab, the Backrooms' doors and levels, kills, rune traps unfocused, items handed in at a board or Warden).
 * Errands are a player's own: no party credit.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LedgerErrands {
    private LedgerErrands() {}

    /** Wild traps further than this from every player aren't posted; at most this many per dimension. */
    static final int TRAP_NEAR = 384, TRAPS_PER_DIM = 6;
    /** How far a Delve looks from where the book is opened (chunks), and how long what it found stands. */
    static final int DELVE_CHUNKS = 96;
    /** How long the Delve search may run each server tick. */
    static final long DELVE_BUDGET_NANOS = 2_000_000L;
    static final long DELVE_STANDS = 24000;
    static final int DELVE_CELL = 512, DELVE_MAX = 30;


    // --- the board -------------------------------------------------------------------------------------------------

    /** Adds the errands to the board and their names. */
    static void offers(MinecraftServer server, List<Board.Offer> out, Map<String, String> names) {
        ServerLevel over = server.overworld();
        long day = over.getDayTime() / 24000;
        List<Board.Offer> add = new ArrayList<>(Errands.daily(day, over.getSeed()));
        add.addAll(com.jams.relicforge.interstice.BlightRoad.platingOffers(server, day));
        for (ServerLevel level : server.getAllLevels()) traps(level, add);
        long now = over.getGameTime();
        DelveSites sites = DelveSites.of(server);
        if (sites.cells.values().removeIf(s -> now - s.at() > DELVE_STANDS || now < s.at())) sites.setDirty();
        Set<String> seen = new HashSet<>();
        for (DelveSites.Cell s : sites.cells.values()) for (Board.Offer o : s.offers()) if (seen.add(o.key())) add.add(o);
        for (Board.Offer o : add) names.put(o.key(), Errands.name(o));
        out.addAll(add);
    }

    private static String dim(ResourceKey<Level> k) {
        return k.location().toString();
    }

    private static void traps(ServerLevel level, List<Board.Offer> out) {
        if (level.players().isEmpty()) return;
        InscriptionData data = InscriptionData.get(level);
        if (data.isEmpty()) return;
        List<InscriptionData.Face> near = new ArrayList<>();
        for (InscriptionData.Face f : data.all()) {
            // Still armed: its relic set and its runes not yet scraped away.
            if (!f.inscription().wild() || f.inscription().focus.isEmpty() || f.inscription().strokes.isEmpty()) continue;
            for (ServerPlayer p : level.players()) {
                if (p.blockPosition().closerThan(f.pos(), TRAP_NEAR)) {
                    near.add(f);
                    break;
                }
            }
        }
        near.sort(Comparator.comparingDouble(f -> nearest(level, f.pos())));
        String d = dim(level.dimension());
        int difficulty = BackroomsLevels.is(level) ? 50 : 25;
        Set<Long> ids = new HashSet<>();
        for (InscriptionData.Face f : near) {
            if (ids.size() >= TRAPS_PER_DIM) break;
            Board.Offer o = Errands.trap(d, f.pos().getX(), f.pos().getY(), f.pos().getZ(), difficulty);
            if (ids.add(o.target())) out.add(o);
        }
    }

    private static double nearest(ServerLevel level, BlockPos at) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) best = Math.min(best, p.blockPosition().distSqr(at));
        return best;
    }

    /**
     * The book opened at {@code at}: find the structures a Delve could ask for near it, once a day per stretch of land.
     * Only queued here (rf399): the search runs a little each tick in {@link #onServerTick}, as it stalled the server.
     */
    static void looked(ServerPlayer p, BlockPos at) {
        ServerLevel level = p.serverLevel();
        if (BackroomsLevels.is(level) || level.dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET)) return;
        String d = dim(level.dimension());
        String cell = d + "@" + Math.floorDiv(at.getX(), DELVE_CELL) + "," + Math.floorDiv(at.getZ(), DELVE_CELL);
        long now = p.server.overworld().getGameTime();
        DelveSites sites = DelveSites.of(p.server);
        DelveSites.Cell had = sites.cells.get(cell);
        if (had != null && now - had.at() <= DELVE_STANDS && now >= had.at()) return;
        sites.queue(cell, level.dimension(), at);
    }

    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || event.getServer() == null) return;
        MinecraftServer server = event.getServer();
        // The nearest three places found, for the board.
        if (DelveSites.of(server).step(server, server.overworld().getGameTime(), DELVE_CHUNKS, 3, DELVE_MAX, DELVE_BUDGET_NANOS)) Ledger.of(server).stale();
    }

    // --- credit ----------------------------------------------------------------------------------------------------

    /** Moves on each of {@code p}'s errands of {@code kind} whose ask {@code ok} accepts; true if any moved. */
    private static boolean credit(ServerPlayer p, QuestKind kind, Predicate<Contract> ok, int by) {
        Ledger.Book b = Ledger.of(p.server).books.get(p.getUUID());
        if (b == null) return false;
        boolean any = false;
        for (Contract c : List.copyOf(b.contracts)) {
            if (c.offer().kind() != kind || c.done() || !ok.test(c)) continue;
            Ledger.credit(List.of(p), kind, c.offer().target(), by);
            any = true;
        }
        return any;
    }

    private static Errands.Spec spec(Contract c) {
        return Errands.Spec.parse(c.offer().spec());
    }

    /** A relic reached {@code level} at the altar. */
    public static void tempered(ServerPlayer p, int level) {
        credit(p, QuestKind.TEMPER, c -> level >= spec(c).num("level"), 1);
    }

    /** Something came off the forge. */
    public static void forged(ServerPlayer p, ItemStack result) {
        Optional<RelicGenome> r = RelicNbt.fromStack(result);
        if (r.isPresent()) {
            RelicGenome g = r.get();
            credit(p, QuestKind.FORGE, c -> Errands.relic(spec(c), g.rarity(), g.elements(), g.roles()), 1);
            return;
        }
        ArtifactNbt.fromStack(result).ifPresent(a -> credit(p, QuestKind.ARMOURER, c -> artifact(spec(c), a), 1));
    }

    private static boolean artifact(Errands.Spec s, ArtifactGenome a) {
        return Errands.artifact(s, a.kind().category.id(), a.kind().name(), a.quality(), a.material());
    }

    /** A brew sealed at the lab. */
    public static void brewed(ServerPlayer p, Brew brew) {
        Set<String> kinds = new HashSet<>();
        for (BrewEffect e : brew.effects()) {
            Aspects.Kind k = Aspects.kind(e.aspect());
            if (k != null) kinds.add(k.name().toLowerCase(java.util.Locale.ROOT));
        }
        credit(p, QuestKind.BREW, c -> Errands.brew(spec(c), brew.rarity(), kinds), 1);
    }

    /** Out through an EXIT door. */
    public static void escaped(ServerPlayer p) {
        credit(p, QuestKind.WAY_OUT, c -> true, 1);
    }

    /** In persistent data: the Mains whose gauges a player has read for a Gauges errand (newest last). */
    static final String GAUGES_READ = "relicforge_gauges_read";

    /** {@code p} stood by a gauge on Main {@code edge}: a reading, if it's a Main they haven't read lately. */
    public static void gaugeRead(ServerPlayer p, long edge) {
        long[] had = p.getPersistentData().getLongArray(GAUGES_READ);
        for (long e : had) if (e == edge) return;
        if (!credit(p, QuestKind.GAUGES, c -> true, 1)) return;
        long[] now = java.util.Arrays.copyOfRange(had, Math.max(0, had.length - (Errands.NETHER_GAUGES * 2 - 1)), had.length + 1);
        now[now.length - 1] = edge;
        p.getPersistentData().putLongArray(GAUGES_READ, now);
    }

    /** {@code p} broke a piece of the Blight's plating off a Main. */
    public static void salvaged(ServerPlayer p) {
        credit(p, QuestKind.SALVAGE, c -> true, 1);
    }

    /** {@code p} cut a root. */
    public static void rootCut(ServerPlayer p) {
        credit(p, QuestKind.ROOT_CUT, c -> true, 1);
    }

    /** {@code p} cut a segment of Strand {@code strand}'s plating clean (Nether/End step 7). */
    public static void platingCut(ServerPlayer p, long strand) {
        String id = Long.toString(strand);
        credit(p, QuestKind.PLATING, c -> spec(c).get("strand").equals(id), 1);
    }

    /** A wild rune trap's focus taken out. */
    public static void disarmed(ServerPlayer p, ServerLevel level, BlockPos pos) {
        long id = Errands.trapId(dim(level.dimension()), pos.getX(), pos.getY(), pos.getZ());
        credit(p, QuestKind.DISARM, c -> c.offer().target() == id, 1);
        Ledger.of(p.server).stale();
    }

    /**
     * A wild rune trap's stone broken or blasted with the trap still armed (Jams 2026-10-31): every open Disarm contract
     * on it fails, whoever or whatever broke it. Its holders feel the page tear; nothing is spelled out in chat.
     */
    public static void trapLost(ServerLevel level, BlockPos pos) {
        MinecraftServer server = level.getServer();
        long id = Errands.trapId(dim(level.dimension()), pos.getX(), pos.getY(), pos.getZ());
        Ledger l = Ledger.of(server);
        boolean any = false;
        for (Map.Entry<java.util.UUID, Ledger.Book> e : l.books.entrySet()) {
            Ledger.Book b = e.getValue();
            boolean torn = false;
            for (Contract c : List.copyOf(b.contracts)) {
                if (c.done() || c.offer().kind() != QuestKind.DISARM || c.offer().target() != id) continue;
                b.contracts.remove(c);
                b.masks.remove(c.offer().key());
                if (c.offer().key().equals(b.tracked)) b.tracked = null;
                torn = true;
            }
            if (!torn) continue;
            any = true;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("ledger.relicforge.trap_broken",
                    net.minecraft.network.chat.Component.translatable(com.jams.relicforge.core.blight.ledger.LedgerView.kindKey(QuestKind.DISARM)))
                    .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.6f);
            Ledger.hud(p, l);
        }
        if (any) l.setDirty();
        l.stale();
    }

    /**
     * What {@code p} holds, handed in for a Commission or a Requisition; true if it was taken (the board or Warden then
     * doesn't open).
     */
    public static boolean turnIn(ServerPlayer p, InteractionHand hand) {
        ItemStack held = p.getItemInHand(hand);
        if (held.isEmpty()) return false;
        if (held.is(com.jams.relicforge.interstice.IntersticeRegistry.STRAND_FIBRE.get()) && fibre(p, held)) return true;
        if (com.jams.relicforge.interstice.Filings.turnIn(p, held)) return true;
        Optional<RelicGenome> r = RelicNbt.fromStack(held);
        boolean took = false;
        if (r.isPresent()) {
            RelicGenome g = r.get();
            took = first(p, QuestKind.COMMISSION, c -> Errands.relic(spec(c), g.rarity(), g.elements(), g.roles()));
        } else {
            Optional<ArtifactGenome> a = ArtifactNbt.fromStack(held);
            if (a.isPresent()) took = first(p, QuestKind.REQUISITION, c -> artifact(spec(c), a.get()));
        }
        if (!took) return false;
        held.shrink(1);
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1.2f);
        p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 0.9f);
        return true;
    }

    /** Strand fibre handed in for a Fibre errand: as much of the stack as the errand still wants. */
    private static boolean fibre(ServerPlayer p, ItemStack held) {
        Ledger.Book b = Ledger.of(p.server).books.get(p.getUUID());
        if (b == null) return false;
        for (Contract c : List.copyOf(b.contracts)) {
            if (c.offer().kind() != QuestKind.FIBRE || c.done()) continue;
            int take = Math.min(held.getCount(), c.offer().goal() - c.progress());
            if (take <= 0) continue;
            Ledger.credit(List.of(p), QuestKind.FIBRE, c.offer().target(), take);
            held.shrink(take);
            p.playNotifySound(SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1.2f);
            return true;
        }
        return false;
    }

    /** Credits only the first matching contract (one item answers one errand). */
    private static boolean first(ServerPlayer p, QuestKind kind, Predicate<Contract> ok) {
        Ledger.Book b = Ledger.of(p.server).books.get(p.getUUID());
        if (b == null) return false;
        for (Contract c : List.copyOf(b.contracts)) {
            if (c.offer().kind() != kind || c.done() || !ok.test(c)) continue;
            Ledger.credit(List.of(p), kind, c.offer().target(), 1);
            return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BackroomsLevels.Def d = BackroomsLevels.of(event.getTo());
        if (d != null) credit(p, QuestKind.DESCEND, c -> spec(c).get("level").equals(d.id()), 1);
    }

    @SubscribeEvent
    public static void onKill(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || dead instanceof ServerPlayer) return;
        if (dead instanceof Facsimile f && !f.isThrall()) {
            boolean mutant = dead instanceof MutantFacsimile;
            boolean inside = Backrooms.inside(dead.level());
            credit(p, QuestKind.CULL, c -> spec(c).get("where").equals("mutant") ? mutant : inside, 1);
        }
        if (RelicBearer.get(dead).map(RelicBearer::elite).orElse(false)) credit(p, QuestKind.BOUNTY, c -> true, 1);
    }

    /** Each second for each player with errands: regions of a level charted, structures reached. */
    static void tick(ServerPlayer p, Ledger l, Ledger.Book b) {
        ServerLevel level = p.serverLevel();
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        String here = dim(level.dimension());
        for (Contract c : List.copyOf(b.contracts)) {
            Board.Offer o = c.offer();
            if (o.kind() == QuestKind.CHART && d != null && spec(c).get("level").equals(d.id())) {
                // A region: a 32-block stretch of one storey, one bit of 64 each.
                long cell = ((long) (p.getBlockX() >> 5) * 73856093L) ^ ((long) (p.getBlockZ() >> 5) * 19349663L) ^ ((long) (p.getBlockY() >> 3) * 83492791L);
                long bit = 1L << Math.floorMod(cell, 64);
                long mask = b.masks.getOrDefault(o.key(), 0L);
                if ((mask & bit) != 0) continue;
                b.masks.put(o.key(), mask | bit);
                l.setDirty();
                Ledger.credit(List.of(p), QuestKind.CHART, o.target(), 1);
            } else if (o.kind() == QuestKind.DELVE && o.dim().equals(here) && Math.hypot(p.getX() - o.x(), p.getZ() - o.z()) <= 192) {
                String id = spec(c).get("structure");
                var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
                Structure s = reg.get(new ResourceLocation(id));
                if (s != null && level.structureManager().getStructureWithPieceAt(p.blockPosition(), s).isValid())
                    Ledger.credit(List.of(p), QuestKind.DELVE, o.target(), 1);
            }
        }
    }

    /** For the debug command: the day's errands, and what's posted from the world. */
    public static String describe(MinecraftServer server) {
        List<Board.Offer> all = new ArrayList<>();
        offers(server, all, new java.util.HashMap<>());
        long traps = all.stream().filter(o -> o.kind() == QuestKind.DISARM).count(), delves = all.stream().filter(o -> o.kind() == QuestKind.DELVE).count();
        return "errands " + all.size() + " (" + traps + " traps, " + delves + " structures)";
    }
}
