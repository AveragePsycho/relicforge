package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.blight.BlightLoot;
import com.jams.relicforge.core.blight.HoldPlan;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.blight.ledger.Board;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.LedgerView;
import com.jams.relicforge.core.blight.ledger.Modifier;
import com.jams.relicforge.core.blight.ledger.Pay;
import com.jams.relicforge.core.blight.ledger.QuestKind;
import com.jams.relicforge.core.blight.ledger.Renown;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.network.LedgerHudPacket;
import com.jams.relicforge.network.LedgerOpenPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.stats.StatService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Ledger (part 2 section 5, part 3 section 9; rf228): contracts read off the world as it stands ({@link Board}),
 * taken at a Ledger board or from a village's Warden, tracked on the HUD, credited to everyone near on the same
 * contract when it happens (a Knot cut, a vein severed, a Sovereign or Hegemon killed), paid in Renown, Assimilation
 * XP, relics and ichor. Renown opens harder contracts. Kept on the overworld's data: every player's book, which Holds
 * and Spires have been surveyed and which Crucibles witnessed, and the Unmade (every Hegemon killed).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Ledger extends SavedData {
    private static final String NAME = RelicForge.MODID + "_ledger";
    /** How close another player must be to share in a contract's credit. */
    static final int PARTY = 48;
    /** How near its target a risk applies (no healing, hunted). */
    static final int NEAR = 160;
    /** How long the board's offers stand before they are read off the world again. */
    private static final int REFRESH = 100;
    /** Ticks crouched at a Crucible's threshold to witness it. */
    static final int WITNESS_TICKS = 100;

    static final class Book {
        int renown;
        final List<Contract> contracts = new ArrayList<>();
        String tracked;
        /** A Survey's rooms walked, a bit each, by contract key. */
        final Map<String, Long> masks = new HashMap<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Renown", renown);
            ListTag l = new ListTag();
            for (Contract c : contracts) l.add(LedgerData.contract(c));
            t.put("Contracts", l);
            if (tracked != null) t.putString("Tracked", tracked);
            CompoundTag m = new CompoundTag();
            masks.forEach(m::putLong);
            t.put("Masks", m);
            return t;
        }

        static Book load(CompoundTag t) {
            Book b = new Book();
            b.renown = t.getInt("Renown");
            for (Tag x : t.getList("Contracts", Tag.TAG_COMPOUND)) {
                Contract c = LedgerData.contract((CompoundTag) x);
                if (c != null) b.contracts.add(c);
            }
            if (t.contains("Tracked")) b.tracked = t.getString("Tracked");
            CompoundTag m = t.getCompound("Masks");
            for (String k : m.getAllKeys()) b.masks.put(k, m.getLong(k));
            return b;
        }

        Contract find(String key) {
            for (Contract c : contracts) if (c.offer().key().equals(key)) return c;
            return null;
        }
    }

    final Map<UUID, Book> books = new HashMap<>();
    private final Set<String> surveyed = new HashSet<>();
    private final Set<Integer> witnessed = new HashSet<>();
    private final List<LedgerView.Unmade> unmade = new ArrayList<>();
    /** rf292: the Department Heads let go in this world, oldest first, the last {@link LedgerView#BADGES} kept. */
    private final List<LedgerView.Badge> badges = new ArrayList<>();
    /** Someone's creatures in cocoons, and fallen players' things in Holds (rf231), by id; the last id given. */
    final Map<Long, LedgerQuests.Captive> captives = new HashMap<>();
    final Map<Long, LedgerQuests.Grave> graves = new HashMap<>();
    long nextId;
    // The board as last read off the world (not saved).
    private List<Board.Offer> offers = List.of();
    private Map<String, String> names = Map.of();
    private long offersAt = Long.MIN_VALUE;

    public static Ledger of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Ledger::load, Ledger::new, NAME);
    }

    /** A season turn (season soft wipe, Q7 B): the Unmade go to the Hall of Records with the Blight they came from. */
    public List<LedgerView.Unmade> seasonClearUnmade() {
        List<LedgerView.Unmade> was = List.copyOf(unmade);
        unmade.clear();
        setDirty();
        return was;
    }

    /** Season wipe: takes {@code id}'s book (Renown, contracts, masks) out as it saves (empty with none). */
    public CompoundTag seasonTake(UUID id) {
        Book b = books.remove(id);
        if (b == null) return new CompoundTag();
        setDirty();
        return b.save();
    }

    /** Season undo: puts back a book {@link #seasonTake} took. */
    public void seasonGive(UUID id, CompoundTag t) {
        if (t.isEmpty()) return;
        books.put(id, Book.load(t));
        setDirty();
    }

    private static Ledger load(CompoundTag t) {
        Ledger l = new Ledger();
        CompoundTag bs = t.getCompound("Books");
        for (String k : bs.getAllKeys()) {
            try {
                l.books.put(UUID.fromString(k), Book.load(bs.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        for (Tag x : t.getList("Surveyed", Tag.TAG_STRING)) l.surveyed.add(x.getAsString());
        for (int id : t.getIntArray("Witnessed")) l.witnessed.add(id);
        for (Tag x : t.getList("Unmade", Tag.TAG_COMPOUND)) l.unmade.add(LedgerData.unmade((CompoundTag) x));
        for (Tag x : t.getList("Badges", Tag.TAG_COMPOUND)) l.badges.add(LedgerData.badge((CompoundTag) x));
        for (Tag x : t.getList("Captives", Tag.TAG_COMPOUND)) {
            LedgerQuests.Captive c = LedgerQuests.Captive.load((CompoundTag) x);
            l.captives.put(c.id, c);
        }
        for (Tag x : t.getList("Graves", Tag.TAG_COMPOUND)) {
            LedgerQuests.Grave g = LedgerQuests.Grave.load((CompoundTag) x);
            l.graves.put(g.id, g);
        }
        l.nextId = t.getLong("NextId");
        return l;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        CompoundTag bs = new CompoundTag();
        books.forEach((k, b) -> bs.put(k.toString(), b.save()));
        t.put("Books", bs);
        ListTag s = new ListTag();
        for (String k : surveyed) s.add(StringTag.valueOf(k));
        t.put("Surveyed", s);
        t.putIntArray("Witnessed", witnessed.stream().mapToInt(Integer::intValue).toArray());
        ListTag u = new ListTag();
        for (LedgerView.Unmade x : unmade) u.add(LedgerData.unmade(x));
        t.put("Unmade", u);
        ListTag bl = new ListTag();
        for (LedgerView.Badge x : badges) bl.add(LedgerData.badge(x));
        t.put("Badges", bl);
        ListTag cs = new ListTag();
        for (LedgerQuests.Captive c : captives.values()) cs.add(c.save());
        t.put("Captives", cs);
        ListTag gs = new ListTag();
        for (LedgerQuests.Grave g : graves.values()) gs.add(g.save());
        t.put("Graves", gs);
        t.putLong("NextId", nextId);
        return t;
    }

    Book book(UUID id) {
        return books.computeIfAbsent(id, k -> new Book());
    }

    /** rf398: Renown from elsewhere (a Research Slip filed); says so if it brings a new rank, and the titles' slots follow. */
    public static void earnRenown(ServerPlayer p, int by) {
        if (by <= 0) return;
        Ledger l = of(p.server);
        Book b = l.book(p.getUUID());
        int was = Renown.rank(b.renown);
        b.renown += by;
        l.setDirty();
        int now = Renown.rank(b.renown);
        if (now > was) {
            p.sendSystemMessage(Component.translatable("ledger.relicforge.rank_up", Component.translatable("ledger.relicforge.rank." + Renown.RANKS[now])));
            com.jams.relicforge.research.Research.titlesChanged(p);
        }
        hud(p, l);
    }

    /** The contracts {@code p} has taken (New Leaf's Contractor). */
    public static List<Contract> contracts(ServerPlayer p) {
        Book b = of(p.server).books.get(p.getUUID());
        return b == null ? List.of() : List.copyOf(b.contracts);
    }

    public static int renown(ServerPlayer p) {
        Book b = of(p.server).books.get(p.getUUID());
        return b == null ? 0 : b.renown;
    }

    // --- the board, read off the world ----------------------------------------------------------------------------

    private static String dim(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> k) {
        return k.location().toString();
    }

    private static String aspectName(com.jams.relicforge.core.blight.Aspect a) {
        String id = a.id();
        return Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
    }

    /** Each Hold's first floor as planned (planning it isn't free), by hive and generation, for Surveys. */
    private static final Map<Long, HoldPlan.Floor> PLANS = new HashMap<>();

    /** Rooms on each Hold's first floor (planning it isn't free), by hive and generation. */
    private static final Map<Long, Integer> ROOMS = new HashMap<>();

    private void read(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        Holds hs = Holds.of(server);
        Set<Long> dug = new HashSet<>();
        List<Board.HoldFact> holds = new ArrayList<>();
        Map<String, String> n = new HashMap<>();
        for (Holds.Hold h : hs.holds()) {
            dug.add(h.hive);
            if (h.annex >= 0) continue; // the Underbelly's halls are the Annex's, not the Ledger's
            if (h.collapseAt >= 0 && h.crucible < 0) continue;
            int floors = 0, cut = 0;
            boolean dethroned = false, throne = false;
            for (Holds.Floor f : h.floors) {
                if (f.throne) {
                    throne = true;
                    dethroned = f.knotCut;
                } else {
                    floors++;
                    if (f.knotCut) cut++;
                }
            }
            Holds.Floor first = h.floors.isEmpty() ? null : h.floors.get(0);
            int rooms = 0;
            if (first != null && first.built) {
                long key = h.hive * 31 + first.generation;
                rooms = ROOMS.computeIfAbsent(key, k -> Math.min(31, first.plan(h).chambers().size()));
            }
            int strain = first == null ? 0 : first.strain;
            holds.add(new Board.HoldFact(h.hive, dim(h.dim), h.heart.getX(), h.heart.getY(), h.heart.getZ(), strain, floors, cut, rooms,
                    surveyed.contains("hold:" + h.hive), throne && cut >= floors, dethroned, h.crucible));
            String name = "Hold of the " + aspectName(h.aspect) + " Hive";
            for (QuestKind k : QuestKind.values()) n.put(Board.key(k, Board.TargetType.HOLD, h.hive), name);
        }
        List<Board.HiveFact> hives = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Hives.Hive h : Hives.of(level).all()) {
                if (dug.contains(h.id)) continue;
                hives.add(new Board.HiveFact(h.id, dim(level.dimension()), h.heart.getX(), h.heart.getY(), h.heart.getZ(), h.strain(level.getGameTime()),
                        h.sealed(level.getGameTime())));
                for (QuestKind k : new QuestKind[]{QuestKind.PURGE, QuestKind.HUNT, QuestKind.SEAL})
                    n.put(Board.key(k, Board.TargetType.HIVE, h.id), "The " + aspectName(h.aspect) + " Hive");
            }
        }
        List<Board.SpireFact> spires = new ArrayList<>();
        Convergences cs = Convergences.of(server);
        Crucibles crs = Crucibles.of(server);
        for (Convergences.Convergence c : cs.all()) {
            if (!c.active()) continue;
            int veins = c.stage == Convergences.STANDING && c.base != null ? c.plan().veins().size() : 0;
            Crucibles.Crucible cr = crs.byId(c.crucible);
            boolean open = cr != null && (cr.hegemon != null || cr.beaten);
            int y = c.base != null ? c.base.getY() : 64;
            spires.add(new Board.SpireFact(c.id, dim(c.dim), c.x, y, c.z, c.strain, veins, Integer.bitCount(c.severed), open, false,
                    surveyed.contains("spire:" + c.id)));
            String name = c.reprisal() ? "The Answer" : "The Spire of " + c.hives.length + " Hives";
            for (QuestKind k : QuestKind.values()) n.put(Board.key(k, Board.TargetType.SPIRE, c.id), name);
        }
        List<Board.CrucibleFact> crucibles = new ArrayList<>();
        for (Crucibles.Crucible c : crs.all()) {
            if (c.source == Crucibles.Source.DEBUG || c.source == Crucibles.Source.ANNEX || c.source == Crucibles.Source.UNDERBELLY || c.dim == null) continue;
            BlockPos at = c.anchor != null ? c.anchor : c.back != null ? c.back : c.origin;
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> d = c.anchor != null && c.anchorDim != null ? c.anchorDim
                    : c.back != null && c.backDim != null ? c.backDim : c.dim;
            if (at == null) continue;
            crucibles.add(new Board.CrucibleFact(c.id, dim(d), at.getX(), at.getY(), at.getZ(), c.strain + c.fed, c.built, c.hegemon != null, c.beaten,
                    witnessed.contains(c.id), c.source == Crucibles.Source.CONVERGENCE));
            String name = c.source == Crucibles.Source.CONVERGENCE ? "The Crucible under the Spire" : "The Crucible under the " + aspectName(c.aspect) + " Throne";
            for (QuestKind k : QuestKind.values()) n.put(Board.key(k, Board.TargetType.CRUCIBLE, c.id), name);
        }
        List<Board.CaptiveFact> captiveFacts = new ArrayList<>();
        List<Board.GraveFact> graveFacts = new ArrayList<>();
        List<Board.VillageFact> villages = new ArrayList<>();
        LedgerQuests.facts(server, this, captiveFacts, graveFacts, villages, n);
        List<Board.Offer> all = new ArrayList<>(Board.offers(new Board.Facts(hives, holds, spires, crucibles, captiveFacts, graveFacts, villages)));
        LedgerErrands.offers(server, all, n);
        offers = all;
        names = n;
        offersAt = now;
    }

    /** Something on the board changed: read it off the world again at the next chance. */
    void stale() {
        offersAt = Long.MIN_VALUE;
    }

    private void fresh(MinecraftServer server) {
        if (server.overworld().getGameTime() - offersAt >= REFRESH) read(server);
    }

    private boolean standing(Contract c, long now) {
        // An errand stands its three days whatever the board shows now (rf234).
        if (c.offer().kind().errand) return now - c.taken() < com.jams.relicforge.core.blight.ledger.Errands.LIFE;
        for (Board.Offer o : offers) if (o.kind() == c.offer().kind() && o.target() == c.offer().target()) return true;
        return false;
    }

    // --- the book, opened ----------------------------------------------------------------------------------------

    /** Opens the Ledger for {@code p}, as seen from {@code at} (a board, a Warden); {@code source} is a lang key. */
    public static void open(ServerPlayer p, BlockPos at, String source) {
        Ledger l = of(p.server);
        LedgerErrands.looked(p, at);
        com.jams.relicforge.archivist.Prelude.opened(p, at); // rf418
        l.read(p.server);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new LedgerOpenPacket(com.jams.relicforge.secret.Carriers.ledger(p, LedgerData.book(l.data(p, at, source))), true));
    }

    private LedgerView.Data data(ServerPlayer p, BlockPos at, String source) {
        Book b = book(p.getUUID());
        List<Board.Offer> near = Board.near(LedgerView.BARGAINER.equals(source) ? Board.big(offers) : offers, dim(p.level().dimension()), at.getX(), at.getZ(), 60);
        List<LedgerView.Unmade> u = new ArrayList<>(unmade);
        java.util.Collections.reverse(u);
        List<LedgerView.Badge> bs = new ArrayList<>(badges);
        java.util.Collections.reverse(bs);
        Map<String, String> nm = new HashMap<>();
        for (Board.Offer o : near) if (names.containsKey(o.key())) nm.put(o.key(), names.get(o.key()));
        for (Contract c : b.contracts) if (names.containsKey(c.offer().key())) nm.put(c.offer().key(), names.get(c.offer().key()));
        return new LedgerView.Data(b.renown, near, List.copyOf(b.contracts), b.tracked, nm, u, dim(p.level().dimension()), at.getX(), at.getZ(), source,
                com.jams.relicforge.blight.annex.Breaches.of(p.server).records(), com.jams.relicforge.blight.annex.Breaches.of(p.server).deepest(), bs,
                com.jams.relicforge.research.Research.page(p)).withJournal(com.jams.relicforge.archivist.Prelude.page(p))
                .withTranscended(com.jams.relicforge.transcend.TranscendenceData.of(p.server).ledgerRows())
                .withLeaves(com.jams.relicforge.leaf.NewLeaf.page(p, BOARD.equals(source) && p.blockPosition().closerThan(at, 12)
                        && p.level().getBlockState(at).getBlock() instanceof com.jams.relicforge.blight.block.LedgerBoardBlock))
                .withHalls(com.jams.relicforge.season.SeasonHall.rows(p.server));
    }

    /** Where the book was opened from a board (New Leaf: a page is turned only there). */
    private static final String BOARD = "ledger.relicforge.source.board";

    /** What the client asked from the book: take a contract, track one, or give one up. */
    public static void act(ServerPlayer p, LedgerView.Action.Kind kind, String key, int mods, BlockPos at, String source) {
        Ledger l = of(p.server);
        l.fresh(p.server);
        Book b = l.book(p.getUUID());
        switch (kind) {
            case NOTED -> com.jams.relicforge.secret.Carriers.ledgerSeen(p);
            case ACCEPT -> {
                if (!p.blockPosition().closerThan(at, 12)) break; // taken at the board (or Warden) it was opened at
                Board.Offer o = null;
                for (Board.Offer x : l.offers) if (x.key().equals(key)) o = x;
                int rank = Renown.rank(b.renown);
                if (o == null || b.find(key) != null || o.strain() > Renown.maxStrain(rank) || b.contracts.size() >= Renown.slots(rank)) break;
                // The Bargainer deals only in the big contracts, and pays half again for them.
                boolean bargain = LedgerView.BARGAINER.equals(source);
                if (bargain && (!Board.BIG.contains(o.kind())
                        || p.level().getEntitiesOfClass(com.jams.relicforge.entity.Bargainer.class, p.getBoundingBox().inflate(12)).isEmpty())) break;
                int risks = Modifier.bits(Modifier.of(mods)) & Modifier.bits(Modifier.risks(o));
                b.contracts.add(new Contract(o, risks | (bargain ? Modifier.bits(java.util.EnumSet.of(Modifier.BARGAIN)) : 0), 0, p.level().getGameTime()));
                if (b.tracked == null) b.tracked = key;
                p.displayClientMessage(Component.translatable("ledger.relicforge.taken_msg", Component.translatable(LedgerView.kindKey(o.kind()))), true);
                p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
            }
            case TRACK -> {
                Contract c = b.find(key);
                if (c == null) break;
                b.tracked = key;
                if (c.offer().dim().equals(dim(p.level().dimension())))
                    com.jams.relicforge.nav.Survey.setWaymark(p, new BlockPos(c.offer().x(), c.offer().y(), c.offer().z()));
            }
            case WEAR -> com.jams.relicforge.research.Research.wear(p, mods, key);
            case TURN -> {
                // New Leaf: "path|echo", at the board the book was opened at.
                if (!BOARD.equals(source) || !p.blockPosition().closerThan(at, 12)
                        || !(p.level().getBlockState(at).getBlock() instanceof com.jams.relicforge.blight.block.LedgerBoardBlock)) break;
                String[] pe = key.split("\\|", -1);
                com.jams.relicforge.leaf.NewLeaf.turn(p, com.jams.relicforge.core.leaf.Path.byId(pe[0]),
                        pe.length > 1 ? com.jams.relicforge.core.leaf.Echo.byId(pe[1]) : null);
            }
            case MARGIN -> {
                // New Leaf: the Margin's own screen; at a board it writes in ink.
                com.jams.relicforge.leaf.margin.MarginNet.send(p, at, source, true);
                return;
            }
            case READ -> com.jams.relicforge.archivist.Prelude.read(p, key);
            case SEND -> com.jams.relicforge.archivist.Prelude.send(p); // checks where the book really was opened
            case ABANDON -> {
                Contract c = b.find(key);
                if (c == null) break;
                b.contracts.remove(c);
                b.masks.remove(key);
                if (key.equals(b.tracked)) b.tracked = b.contracts.isEmpty() ? null : b.contracts.get(0).offer().key();
                p.displayClientMessage(Component.translatable("ledger.relicforge.abandoned", Component.translatable(LedgerView.kindKey(c.offer().kind()))), true);
            }
        }
        l.setDirty();
        hud(p, l);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new LedgerOpenPacket(LedgerData.book(l.data(p, at, source)), false));
    }

    // --- credit ----------------------------------------------------------------------------------------------------

    /**
     * Something a contract asks for happened at {@code at}: every player within {@code r} holding a contract of that
     * kind on that target is moved on by {@code by} (party credit).
     */
    public static void credit(ServerLevel level, QuestKind kind, long target, BlockPos at, double r, int by) {
        List<ServerPlayer> ps = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(at, r)) ps.add(p);
        credit(withCrews(ps), kind, target, by);
    }

    /** Crews: whoever earned credit, and their Crew-mates anywhere in the same dimension (party credit by Crew). */
    static List<ServerPlayer> withCrews(List<ServerPlayer> earned) {
        List<ServerPlayer> out = new ArrayList<>(earned);
        for (ServerPlayer p : earned) {
            for (ServerPlayer o : com.jams.relicforge.party.Crews.mates(p)) {
                if (o.level() == p.level() && !out.contains(o)) out.add(o);
            }
        }
        return out;
    }

    static void credit(List<ServerPlayer> players, QuestKind kind, long target, int by) {
        if (players.isEmpty()) return;
        Ledger l = of(players.get(0).server);
        for (ServerPlayer p : players) {
            Book b = l.books.get(p.getUUID());
            if (b == null) continue;
            for (int i = 0; i < b.contracts.size(); i++) {
                Contract c = b.contracts.get(i);
                if (c.offer().kind() != kind || c.offer().target() != target || c.done()) continue;
                Contract next = c.advanced(by);
                b.contracts.set(i, next);
                l.setDirty();
                if (next.done()) l.fulfil(p, b, next);
                else {
                    p.displayClientMessage(Component.translatable("ledger.relicforge.progress", Component.translatable(LedgerView.kindKey(kind)),
                            next.progress(), next.offer().goal()), true);
                    hud(p, l);
                }
                break;
            }
        }
    }

    /** A contract done: it pays. */
    private void fulfil(ServerPlayer p, Book b, Contract c) {
        b.contracts.removeIf(x -> x.offer().key().equals(c.offer().key()));
        b.masks.remove(c.offer().key());
        if (c.offer().key().equals(b.tracked)) b.tracked = b.contracts.isEmpty() ? null : b.contracts.get(0).offer().key();
        // New Leaf's Ascendancies: Contractor's double pay.
        Pay pay = com.jams.relicforge.leaf.ascend.AscendHooks.pay(p, c.pay());
        int was = Renown.rank(b.renown);
        b.renown += pay.renown();
        setDirty();
        StatService.award(p, pay.xp());
        SeededRandom rng = new SeededRandom(p.getRandom().nextLong());
        for (int i = 0; i < pay.relics(); i++) {
            Rarity rarity = BlightLoot.prizeRarity(pay.relicStrain(), rng);
            RelicGenome g = RelicContent.generator().generate(rarity, rng.nextLong(), Set.of());
            int level = BlightLoot.level(pay.relicStrain());
            if (level > 1) g = g.withLevel(level);
            ItemHandlerHelper.giveItemToPlayer(p, RelicNbt.toStack(g));
        }
        if (pay.ichor() > 0) ItemHandlerHelper.giveItemToPlayer(p, new ItemStack(ModItems.BLIGHT_ICHOR.get(), pay.ichor()));
        p.sendSystemMessage(Component.translatable("ledger.relicforge.done", Component.translatable(LedgerView.kindKey(c.offer().kind())), pay.renown()));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.1f);
        int now = Renown.rank(b.renown);
        if (now > was) {
            p.sendSystemMessage(Component.translatable("ledger.relicforge.rank_up", Component.translatable("ledger.relicforge.rank." + Renown.RANKS[now])));
            com.jams.relicforge.research.Research.titlesChanged(p); // more title slots
        }
        com.jams.relicforge.research.Milestones.contract(p, c, pay);
        com.jams.relicforge.leaf.ascend.AscendHooks.contract(p, c, pay);
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/contract");
        if (c.modifiers().stream().anyMatch(m -> m.risk)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "ledger/risky_contract");
        if (c.offer().kind() == QuestKind.SURVEY) {
            surveyed.add((c.offer().type() == Board.TargetType.SPIRE ? "spire:" : "hold:") + c.offer().target());
            offersAt = Long.MIN_VALUE;
        }
        hud(p, this);
    }

    // --- the hooks -------------------------------------------------------------------------------------------------

    /** A Knot cut on a Hold's floor. */
    static void knotCut(ServerLevel level, long hive, BlockPos at) {
        credit(level, QuestKind.CUT, hive, at, PARTY, 1);
    }

    /** A Hold's Sovereign fell: everyone on its floors. */
    static void dethroned(MinecraftServer server, Holds.Hold hold) {
        List<ServerPlayer> below = Holds.below(server, hold);
        com.jams.relicforge.leaf.ascend.AscendHooks.dethroned(below);
        credit(withCrews(below), QuestKind.DETHRONE, hold.hive, 1);
    }

    /** A Hegemon fell in its Crucible: everyone in it, and the Unmade gets its name. */
    static void unmade(ServerLevel level, Crucibles.Crucible c, com.jams.relicforge.entity.BlightHegemon h) {
        List<ServerPlayer> in = Crucibles.inside(level, c);
        credit(withCrews(in), QuestKind.UNMAKE, c.id, 1);
        com.jams.relicforge.blight.spine.Spine.reach(com.jams.relicforge.blight.spine.Spine.presentAround(in), com.jams.relicforge.core.blight.spine.Step.HEGEMON);
        StringBuilder party = new StringBuilder();
        for (ServerPlayer p : in) party.append(party.length() == 0 ? "" : ", ").append(p.getGameProfile().getName());
        com.jams.relicforge.core.blight.hegemon.HegemonGenome g = h.genome();
        Ledger l = of(level.getServer());
        l.unmade.add(new LedgerView.Unmade(g != null ? g.name() : h.getDisplayName().getString(), g != null ? g.strain() : c.strain + c.fed,
                g != null ? cap(g.locomotion().name()) : "?", party.length() == 0 ? "no one" : party.toString(),
                level.getServer().overworld().getDayTime() / 24000 + 1));
        l.setDirty();
    }

    /** rf292: a Department Head was let go; its name badge joins the row on the Unmade page. */
    public static void badge(MinecraftServer server, String title, int colour, long day) {
        Ledger l = of(server);
        l.badges.add(new LedgerView.Badge(title, colour, day));
        while (l.badges.size() > LedgerView.BADGES) l.badges.remove(0);
        l.setDirty();
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.charAt(0) + s.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private static final Map<UUID, Integer> WATCHING = new HashMap<>();

    /**
     * A player crouched at a Crucible's threshold before its Hegemon has risen, every 5 ticks: long enough and they
     * have seen what it will be (its name and class in the Ledger, and a Witness contract done).
     */
    static void watch(ServerLevel level, Crucibles.Crucible c, ServerPlayer p, com.jams.relicforge.core.blight.hegemon.HegemonGenome g) {
        int t = WATCHING.merge(p.getUUID(), 5, Integer::sum);
        if (t % 20 == 0) SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(c.centre().getX() + 0.5, c.centre().getY() + 4, c.centre().getZ() + 0.5), 4.5f, 2); // was SCULK_SOUL
        if (t < WITNESS_TICKS) return;
        WATCHING.remove(p.getUUID());
        Ledger l = of(level.getServer());
        if (l.witnessed.add(c.id)) {
            l.setDirty();
            l.offersAt = Long.MIN_VALUE;
        }
        p.sendSystemMessage(Component.translatable("ledger.relicforge.witnessed", g.name(), cap(g.locomotion().name())));
        credit(List.of(p), QuestKind.WITNESS, c.id, 1);
    }

    static void unwatch(ServerPlayer p) {
        WATCHING.remove(p.getUUID());
    }

    @SubscribeEvent
    public static void onKill(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        Blight.State s = Blight.get(mob);
        if (s == null || s.stage() < Strain.BLIGHTED || mob.getPersistentData().getBoolean(BlightBehaviour.BUD)) return;
        List<ServerPlayer> ps = new ArrayList<>();
        for (ServerPlayer p : player.serverLevel().players()) if (p == player || p.distanceTo(player) <= PARTY) ps.add(p);
        credit(withCrews(ps), QuestKind.PURGE, s.hive(), 1);
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Ledger l = of(p.server);
        Book b = l.books.get(p.getUUID());
        if (b == null) return;
        for (Contract c : List.copyOf(b.contracts)) {
            if (!c.modifiers().contains(Modifier.ONE_LIFE)) continue;
            b.contracts.remove(c);
            b.masks.remove(c.offer().key());
            if (c.offer().key().equals(b.tracked)) b.tracked = null;
            p.sendSystemMessage(Component.translatable("ledger.relicforge.torn", Component.translatable(LedgerView.kindKey(c.offer().kind()))));
            l.setDirty();
        }
        hud(p, l);
    }

    /** rf398: the contract risks that bite {@code p} where they stand now (Research reads them as qualifiers). */
    public static java.util.Set<Modifier> risksHere(ServerPlayer p) {
        Book b = of(p.server).books.get(p.getUUID());
        java.util.Set<Modifier> out = java.util.EnumSet.noneOf(Modifier.class);
        if (b == null || b.contracts.isEmpty()) return out;
        for (Modifier m : Modifier.values()) if (risk(p, b, m)) out.add(m);
        return out;
    }

    /** Whether a risk taken on a contract applies to {@code p} where they stand. */
    private static boolean risk(ServerPlayer p, Book b, Modifier m) {
        String d = dim(p.level().dimension());
        for (Contract c : b.contracts) {
            if (!c.modifiers().contains(m)) continue;
            Board.Offer o = c.offer();
            // A Backrooms errand: anywhere in the Backrooms.
            if (com.jams.relicforge.core.blight.ledger.Errands.backrooms(o)) {
                if (com.jams.relicforge.backrooms.Backrooms.inside(p.level())) return true;
                continue;
            }
            boolean near = o.dim().equals(d) && Math.hypot(p.getX() - o.x(), p.getZ() - o.z()) <= NEAR;
            // An errand with a place (a trap, a structure): near it. One without (a forge, a brew) has nowhere to bite.
            if (o.kind().errand) {
                if (near && !o.dim().isEmpty()) return true;
                continue;
            }
            // Near its target in the world, or anywhere in the pocket below (its floors and Crucibles).
            if (o.dim().equals(d) ? near : p.level().dimension().equals(com.jams.relicforge.dimension.ModDimensions.POCKET))
                return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Book b = of(p.server).books.get(p.getUUID());
        if (b != null && !b.contracts.isEmpty() && risk(p, b, Modifier.NO_HEALING)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        if (now % 20 != 3) return;
        Ledger l = of(server);
        boolean read = now - l.offersAt >= REFRESH * 2;
        if (read) l.read(server);
        LedgerQuests.tick(server, l, now);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Book b = l.books.get(p.getUUID());
            if (b == null || b.contracts.isEmpty()) continue;
            // Contracts whose target is gone lapse (the Hive died, the Spire faded, someone else got there first).
            if (read) {
                for (Contract c : List.copyOf(b.contracts)) {
                    if (c.done() || l.standing(c, now)) continue;
                    b.contracts.remove(c);
                    b.masks.remove(c.offer().key());
                    if (c.offer().key().equals(b.tracked)) b.tracked = null;
                    p.sendSystemMessage(Component.translatable("ledger.relicforge.lapsed", Component.translatable(LedgerView.kindKey(c.offer().kind()))));
                    l.setDirty();
                }
            }
            rushed(p, l, b, now);
            survey(p, l, b);
            LedgerErrands.tick(p, l, b);
            if (now % 100 == 3 && risk(p, b, Modifier.HUNTED)) hunt(p);
            hud(p, l);
        }
    }

    /** Rushed contracts not done within their day are torn up. */
    private static void rushed(ServerPlayer p, Ledger l, Book b, long now) {
        for (Contract c : List.copyOf(b.contracts)) {
            if (c.done() || !c.modifiers().contains(Modifier.RUSHED) || now - c.taken() < Modifier.RUSH) continue;
            b.contracts.remove(c);
            b.masks.remove(c.offer().key());
            if (c.offer().key().equals(b.tracked)) b.tracked = null;
            p.sendSystemMessage(Component.translatable("ledger.relicforge.rushed_out", Component.translatable(LedgerView.kindKey(c.offer().kind()))));
            l.setDirty();
        }
    }

    /** Surveys: rooms walked on a Hold's first floor, or a Spire seen from close. */
    private static void survey(ServerPlayer p, Ledger l, Book b) {
        for (Contract c : List.copyOf(b.contracts)) {
            if (c.offer().kind() != QuestKind.SURVEY) continue;
            if (c.offer().type() == Board.TargetType.SPIRE) {
                if (c.offer().dim().equals(dim(p.level().dimension())) && Math.hypot(p.getX() - c.offer().x(), p.getZ() - c.offer().z()) <= 64)
                    credit(List.of(p), QuestKind.SURVEY, c.offer().target(), 1);
                continue;
            }
            Holds.Hold h = Holds.of(p.server).of(c.offer().target());
            if (h == null || h.floors.isEmpty()) continue;
            Holds.Floor f = h.floors.get(0);
            if (!f.built || f.origin == null || !p.level().dimension().equals(f.dim)) continue;
            HoldPlan.Floor plan = PLANS.computeIfAbsent(h.hive * 31 + f.generation, k -> f.plan(h));
            long mask = b.masks.getOrDefault(c.offer().key(), 0L), was = mask;
            for (int i = 0; i < plan.chambers().size() && i < 31; i++) {
                HoldPlan.Chamber ch = plan.chambers().get(i);
                if (p.blockPosition().closerThan(f.origin.offset(ch.x(), ch.y(), ch.z()), ch.rx() + 3)) mask |= 1L << i;
            }
            if (mask == was) continue;
            b.masks.put(c.offer().key(), mask);
            int walked = Long.bitCount(mask) - Long.bitCount(was);
            credit(List.of(p), QuestKind.SURVEY, c.offer().target(), walked);
        }
    }

    /** Hunted: the nearest of the Hive's creatures is told where you are (in the Backrooms, the nearest Facsimile). */
    private static void hunt(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        double r = 40 * com.jams.relicforge.research.TitleOddities.notice(p); // rf398: titles' notice quirks
        if (com.jams.relicforge.backrooms.Backrooms.inside(level)) {
            if (p.isCreative() || p.isSpectator()) return;
            com.jams.relicforge.entity.Facsimile near = null;
            for (com.jams.relicforge.entity.Facsimile f : level.getEntitiesOfClass(com.jams.relicforge.entity.Facsimile.class, new AABB(p.blockPosition()).inflate(r, 16, r),
                    f -> f.isAlive() && !f.isThrall() && f.getTarget() == null))
                if (near == null || f.distanceToSqr(p) < near.distanceToSqr(p)) near = f;
            if (near != null) near.setTarget(p);
            return;
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(p.blockPosition()).inflate(r, 16, r), m -> Blight.get(m) != null)) {
            Blight.State s = Blight.get(m);
            if (s != null && s.stage() >= Strain.BLIGHTED) {
                HiveMind.alert(m, s, p);
                return;
            }
        }
    }

    // --- the HUD ---------------------------------------------------------------------------------------------------

    private static final Map<UUID, String> SENT = new HashMap<>();

    /** The tracked contract's line, sent when it changes. */
    static void hud(ServerPlayer p, Ledger l) {
        Book b = l.books.get(p.getUUID());
        Contract c = b == null || b.tracked == null ? null : b.find(b.tracked);
        CompoundTag t = new CompoundTag();
        if (c != null) {
            t = LedgerData.contract(c);
            String n = l.names.get(c.offer().key());
            if (n != null) t.putString("Name", n);
        }
        String sig = t.toString();
        if (sig.equals(SENT.get(p.getUUID()))) return;
        SENT.put(p.getUUID(), sig);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new LedgerHudPacket(t));
    }

    @SubscribeEvent
    public static void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            SENT.remove(p.getUUID());
            hud(p, of(p.server));
        }
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
        WATCHING.remove(event.getEntity().getUUID());
    }

    /** A village's Warden posts the Ledger instead of trading. */
    @SubscribeEvent
    public static void onInteract(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof net.minecraft.world.entity.npc.Villager v)
                || v.getVillagerData().getProfession() != com.jams.relicforge.registry.ModVillagers.LEDGER_WARDEN.get() || v.isBaby()) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer p && event.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) {
            v.playSound(SoundEvents.VILLAGER_TRADE, 1f, v.getVoicePitch());
            if (com.jams.relicforge.research.ResearchSlipItem.file(p, event.getHand()) || LedgerErrands.turnIn(p, event.getHand())) return;
            open(p, v.blockPosition(), "ledger.relicforge.source.warden");
        }
    }

    // --- for the debug command -------------------------------------------------------------------------------------

    public static String describe(ServerPlayer p) {
        Ledger l = of(p.server);
        l.read(p.server);
        Book b = l.book(p.getUUID());
        return "Ledger: " + l.offers.size() + " offers, renown " + b.renown + " (" + Renown.RANKS[Renown.rank(b.renown)] + "), "
                + b.contracts.size() + " contracts, " + l.unmade.size() + " unmade; " + LedgerQuests.describe(p.server) + "; "
                + LedgerErrands.describe(p.server);
    }

    /** Renown earned outside a contract (the Annex's sites, step 7): a rank reached is told, the HUD kept up. */
    public void earn(ServerPlayer p, int n) {
        if (n <= 0) return;
        Book b = book(p.getUUID());
        int was = Renown.rank(b.renown);
        b.renown += n;
        setDirty();
        int now = Renown.rank(b.renown);
        if (now > was) p.sendSystemMessage(Component.translatable("ledger.relicforge.rank_up", Component.translatable("ledger.relicforge.rank." + Renown.RANKS[now])));
        hud(p, this);
    }

    public static void addRenown(ServerPlayer p, int n) {
        Ledger l = of(p.server);
        Book b = l.book(p.getUUID());
        b.renown = Math.max(0, b.renown + n);
        com.jams.relicforge.research.Research.titlesChanged(p);
        l.setDirty();
    }

    /** Completes every contract {@code p} holds (for trying out the pay). */
    public static int finishAll(ServerPlayer p) {
        Ledger l = of(p.server);
        Book b = l.book(p.getUUID());
        int n = 0;
        for (Contract c : List.copyOf(b.contracts)) {
            l.fulfil(p, b, c.advanced(c.offer().goal()));
            n++;
        }
        return n;
    }
}
