package com.jams.relicforge.party;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.party.CrewRules;
import com.jams.relicforge.network.CrewSyncPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crews (the party system, core.party.CrewRules): who is in which Crew, kept on the overworld's data so a Crew outlasts
 * logouts and restarts. A Crew is one side: {@link #same} is what support.Allies, targeting and damage ask.
 *
 * <p>Forming one never needs chat or commands: sneak and use an empty hand on a player to offer them a place
 * ({@link CrewEvents}); they take it by doing the same back, or from the Crew page. Offers live 30 s and aren't saved.
 */
public final class Crews extends SavedData {
    private static final String NAME = RelicForge.MODID + "_crews";

    /** One Crew. Members are in joining order; names are the last ones seen, for showing members who are away. */
    public static final class Crew {
        public final int id;
        String name;
        final int colour;
        UUID leader;
        final List<UUID> members = new ArrayList<>();
        final Map<UUID, String> names = new HashMap<>();
        /** Game time the leader was last here (for handing the lead on after {@link CrewRules#LEADER_AWAY_TICKS}). */
        long leaderSeen;

        Crew(int id, String name, int colour, UUID leader) {
            this.id = id;
            this.name = name;
            this.colour = colour;
            this.leader = leader;
        }

        public String name() {
            return name;
        }

        public int colour() {
            return CrewRules.colour(colour);
        }

        public UUID leader() {
            return leader;
        }

        public List<UUID> members() {
            return List.copyOf(members);
        }

        public String nameOf(UUID u) {
            return names.getOrDefault(u, "?");
        }

        public boolean has(UUID u) {
            return members.contains(u);
        }
    }

    /** An offer of a place, to someone, from a member (or someone with no Crew yet), lapsing at {@code until}. */
    record Offer(UUID from, long until) {}

    final Map<Integer, Crew> crews = new LinkedHashMap<>();
    final Map<UUID, Integer> byMember = new HashMap<>();
    /** When each player who left a Crew may join one again (game time). */
    final Map<UUID, Long> locked = new HashMap<>();
    /** When two players stopped being Crew-mates (game time), for PvP rewards: a recent Crew-mate pays nothing. */
    final Map<UUID, Map<UUID, Long>> parted = new HashMap<>();
    int nextId = 1;
    int nextColour;
    /** Offers waiting, by whom they're to. Not saved. */
    final Map<UUID, List<Offer>> offers = new HashMap<>();

    @Nullable
    private static Crews cached;
    @Nullable
    private static MinecraftServer cachedFor;

    public static Crews of(MinecraftServer server) {
        if (cached == null || cachedFor != server) {
            cached = server.overworld().getDataStorage().computeIfAbsent(Crews::load, Crews::new, NAME);
            cachedFor = server;
        }
        return cached;
    }

    /** The running server's Crews, or null on a client or before a server is up. */
    @Nullable
    static Crews current() {
        MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
        return s == null ? null : of(s);
    }

    static void forget() {
        cached = null;
        cachedFor = null;
    }

    // --- asking -----------------------------------------------------------------------------------------------------

    @Nullable
    public Crew crewOf(UUID player) {
        Integer id = byMember.get(player);
        return id == null ? null : crews.get(id);
    }

    /** {@code p}'s Crew, server side; null with none, or on a client. */
    @Nullable
    public static Crew of(Player p) {
        if (p.level().isClientSide || p.getServer() == null) return null;
        return of(p.getServer()).crewOf(p.getUUID());
    }

    /** Whether two players (by id) share a Crew. Not the same player. */
    public boolean same(UUID a, UUID b) {
        if (a == null || b == null || a.equals(b)) return false;
        Integer x = byMember.get(a);
        return x != null && x.equals(byMember.get(b));
    }

    /**
     * Whether {@code a} and {@code b} are on one Crew's side: both players in one Crew, or either one owned by such a
     * player (a pet, a thrall, a summon, a dominated creature, a Manifest spirit). Server side only; false on a client
     * and for a player and themselves (or their own things: those are the caller's business).
     */
    public static boolean same(@Nullable Entity a, @Nullable Entity b) {
        if (a == null || b == null || a.level().isClientSide) return false;
        UUID x = side(a), y = side(b);
        if (x == null || y == null || x.equals(y)) return false;
        Crews c = current();
        return c != null && c.same(x, y);
    }

    /** Whose side an entity is on: a player's own id, the player who owns a creature, or null. */
    @Nullable
    public static UUID side(Entity e) {
        if (e instanceof Player p) return p.getUUID();
        if (e instanceof com.jams.relicforge.entity.ManifestSpirit s && s.owner() != null) return s.owner().getUUID();
        if (e instanceof com.jams.relicforge.entity.Facsimile f && f.thrallOwner() != null) return f.thrallOwner();
        UUID summoner = com.jams.relicforge.effect.Summons.ownerOf(e);
        if (summoner != null) return summoner;
        if (e instanceof net.minecraft.world.entity.LivingEntity l) {
            net.minecraft.world.entity.LivingEntity master = com.jams.relicforge.rite.DominionService.master(l);
            if (master instanceof Player p) return p.getUUID();
        }
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return o.getOwnerUUID();
        return null;
    }

    /** {@code p}'s Crew-mates who are online, not {@code p}. */
    public static List<ServerPlayer> mates(ServerPlayer p) {
        Crew c = of(p);
        List<ServerPlayer> out = new ArrayList<>();
        if (c == null) return out;
        for (UUID u : c.members) {
            if (u.equals(p.getUUID())) continue;
            ServerPlayer o = p.server.getPlayerList().getPlayer(u);
            if (o != null) out.add(o);
        }
        return out;
    }

    /**
     * {@code p} and their Crew-mates in {@code p}'s level within {@code radius} of {@code at}, alive and playing; just
     * {@code p} with no Crew (or nobody near). Spectators never count; {@code p} always does.
     */
    public static List<ServerPlayer> near(ServerPlayer p, Vec3 at, double radius) {
        List<ServerPlayer> out = new ArrayList<>();
        out.add(p);
        double r2 = radius * radius;
        for (ServerPlayer o : mates(p)) {
            if (o.level() != p.level() || o.isSpectator() || !o.isAlive()) continue;
            if (o.position().distanceToSqr(at) <= r2) out.add(o);
        }
        return out;
    }

    /**
     * Whether {@code a} and {@code b} are Crew-mates now, or were within {@link CrewRules#RECENT_MATE_TICKS} (a kill
     * between them pays no PvP reward; Backrooms PvP asks this).
     */
    public static boolean recentMates(MinecraftServer server, UUID a, UUID b) {
        Crews c = of(server);
        if (c.same(a, b)) return true;
        Long t = c.parted.getOrDefault(a, Map.of()).get(b);
        return t != null && CrewRules.recentMate(t, now(server));
    }

    public static int cap() {
        return ServerConfig.crewSize();
    }

    static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    // --- offers -------------------------------------------------------------------------------------------------------

    /** What came of an offer or an answer, for the one who made it (shown without chat: a refusal's thunk and its line). */
    public enum Result { OFFERED, JOINED, FORMED, FULL, LOCKED, ALREADY, FIGHTING, NO_OFFER, NOT_LEADER }

    /** Offers waiting for {@code to}, freshest last, lapsed ones dropped. */
    List<Offer> offersTo(UUID to, long now) {
        List<Offer> list = offers.get(to);
        if (list == null) return List.of();
        list.removeIf(o -> o.until <= now);
        if (list.isEmpty()) {
            offers.remove(to);
            return List.of();
        }
        return List.copyOf(list);
    }

    /**
     * {@code from} offers {@code to} a place. If {@code to} has an offer from {@code from} already waiting, the reverse,
     * this is taking it instead (the way two players sneak-use each other to form a Crew).
     */
    public Result offer(ServerPlayer from, ServerPlayer to) {
        long now = now(from.server);
        if (offersTo(from.getUUID(), now).stream().anyMatch(o -> o.from.equals(to.getUUID()))) return accept(from, to.getUUID());
        if (same(from.getUUID(), to.getUUID())) return Result.ALREADY;
        if (CrewEvents.fighting(from, now) || CrewEvents.fighting(to, now)) return Result.FIGHTING;
        Crew mine = crewOf(from.getUUID());
        if (mine != null && !CrewRules.room(mine.members.size(), cap())) return Result.FULL;
        if (crewOf(to.getUUID()) != null && mine != null) return Result.ALREADY; // two Crews: one must leave first
        List<Offer> list = offers.computeIfAbsent(to.getUUID(), k -> new ArrayList<>());
        list.removeIf(o -> o.from.equals(from.getUUID()));
        list.add(new Offer(from.getUUID(), now + CrewRules.OFFER_TICKS));
        sync(to);
        return Result.OFFERED;
    }

    /**
     * {@code to} takes {@code from}'s offer: joins {@code from}'s Crew, or, if {@code from} has none, the two form one
     * (led by {@code from}); if {@code to} leads a Crew and {@code from} has none, {@code from} joins {@code to}'s.
     */
    public Result accept(ServerPlayer to, UUID from) {
        MinecraftServer server = to.server;
        long now = now(server);
        if (offersTo(to.getUUID(), now).stream().noneMatch(o -> o.from.equals(from))) return Result.NO_OFFER;
        ServerPlayer offerer = server.getPlayerList().getPlayer(from);
        if (offerer == null) return Result.NO_OFFER;
        if (CrewEvents.fighting(to, now) || CrewEvents.fighting(offerer, now)) return Result.FIGHTING;
        Crew theirs = crewOf(from), mine = crewOf(to.getUUID());
        Result r;
        if (theirs != null && mine != null) r = Result.ALREADY;
        else if (theirs != null) r = join(theirs, to, now);
        else if (mine != null) r = join(mine, offerer, now);
        else {
            if (!CrewRules.unlocked(locked.getOrDefault(to.getUUID(), 0L), now)) r = Result.LOCKED;
            else if (!CrewRules.unlocked(locked.getOrDefault(from, 0L), now)) r = Result.LOCKED;
            else {
                Crew c = new Crew(nextId++, "", nextColour++, from);
                c.leaderSeen = now;
                c.name = offerer.getGameProfile().getName() + "'s Crew";
                crews.put(c.id, c);
                add(c, offerer);
                add(c, to);
                r = Result.FORMED;
            }
        }
        if (r == Result.JOINED || r == Result.FORMED) {
            dropOffers(to.getUUID(), from);
            dropOffers(from, to.getUUID());
            setDirty();
            syncCrew(server, crewOf(to.getUUID()));
        }
        sync(to);
        return r;
    }

    /** {@code to} lets {@code from}'s offer go. */
    public void ignore(ServerPlayer to, UUID from) {
        dropOffers(to.getUUID(), from);
        sync(to);
    }

    private void dropOffers(UUID to, UUID from) {
        List<Offer> list = offers.get(to);
        if (list == null) return;
        list.removeIf(o -> o.from.equals(from));
        if (list.isEmpty()) offers.remove(to);
    }

    private Result join(Crew c, ServerPlayer p, long now) {
        if (crewOf(p.getUUID()) != null) return Result.ALREADY;
        if (!CrewRules.unlocked(locked.getOrDefault(p.getUUID(), 0L), now)) return Result.LOCKED;
        if (!CrewRules.room(c.members.size(), cap())) return Result.FULL;
        add(c, p);
        return Result.JOINED;
    }

    private void add(Crew c, ServerPlayer p) {
        c.members.add(p.getUUID());
        c.names.put(p.getUUID(), p.getGameProfile().getName());
        byMember.put(p.getUUID(), c.id);
        offers.remove(p.getUUID());
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/crew");
    }

    // --- leaving, the lead, the name --------------------------------------------------------------------------------

    /** {@code who} leaves their Crew (or is put out of it): locked out of Crews for a while, parted from the rest. */
    public void leave(MinecraftServer server, UUID who) {
        Crew c = crewOf(who);
        if (c == null) return;
        long now = now(server);
        c.members.remove(who);
        byMember.remove(who);
        locked.put(who, CrewRules.lockUntil(now, ServerConfig.crewRejoinLockMinutes()));
        for (UUID u : c.members) {
            parted.computeIfAbsent(who, k -> new HashMap<>()).put(u, now);
            parted.computeIfAbsent(u, k -> new HashMap<>()).put(who, now);
        }
        if (c.members.size() < 2) {
            // A Crew of one is no Crew: the last one standing is let go too (without a lock: they didn't leave).
            for (UUID u : c.members) byMember.remove(u);
            crews.remove(c.id);
            List<UUID> last = List.copyOf(c.members);
            c.members.clear();
            for (UUID u : last) sync(server, u);
        } else {
            if (c.leader.equals(who)) {
                c.leader = CrewRules.nextLeader(c.members, who, u -> server.getPlayerList().getPlayer(u) != null);
                c.leaderSeen = now;
            }
            syncCrew(server, c);
        }
        sync(server, who);
        setDirty();
    }

    /** The leader puts {@code who} out. */
    public Result kick(ServerPlayer leader, UUID who) {
        Crew c = crewOf(leader.getUUID());
        if (c == null || !c.leader.equals(leader.getUUID()) || !c.has(who) || who.equals(leader.getUUID())) return Result.NOT_LEADER;
        leave(leader.server, who);
        return Result.JOINED;
    }

    /** The leader hands the lead to {@code who}. */
    public Result promote(ServerPlayer leader, UUID who) {
        Crew c = crewOf(leader.getUUID());
        if (c == null || !c.leader.equals(leader.getUUID()) || !c.has(who)) return Result.NOT_LEADER;
        c.leader = who;
        c.leaderSeen = now(leader.server);
        setDirty();
        syncCrew(leader.server, c);
        return Result.JOINED;
    }

    /** The leader names the Crew (cut to {@link CrewRules#NAME_MAX}; empty keeps the name it has). */
    public Result rename(ServerPlayer leader, String name) {
        Crew c = crewOf(leader.getUUID());
        if (c == null || !c.leader.equals(leader.getUUID())) return Result.NOT_LEADER;
        String clean = CrewRules.cleanName(name);
        if (clean.isEmpty()) return Result.NOT_LEADER;
        c.name = clean;
        setDirty();
        syncCrew(leader.server, c);
        return Result.JOINED;
    }

    /** Once a second: lapsed offers go, and a leader away too long hands the lead to someone here. */
    void tick(MinecraftServer server) {
        long now = now(server);
        // Over a snapshot, and syncing after: sync reads offersTo, which drops emptied lists from the map.
        List<UUID> lapsed = new ArrayList<>();
        for (UUID to : List.copyOf(offers.keySet())) {
            List<Offer> list = offers.get(to);
            if (list == null) continue;
            if (list.removeIf(o -> o.until <= now)) lapsed.add(to);
            if (list.isEmpty()) offers.remove(to);
        }
        for (UUID to : lapsed) sync(server, to);
        for (Crew c : List.copyOf(crews.values())) {
            if (server.getPlayerList().getPlayer(c.leader) != null) {
                c.leaderSeen = now;
                continue;
            }
            if (now - c.leaderSeen < CrewRules.LEADER_AWAY_TICKS) continue;
            UUID next = CrewRules.nextLeader(c.members, c.leader, u -> server.getPlayerList().getPlayer(u) != null);
            if (next == null || server.getPlayerList().getPlayer(next) == null) continue;
            c.leader = next;
            c.leaderSeen = now;
            setDirty();
            syncCrew(server, c);
        }
        // Old partings are of no more use.
        if (server.getTickCount() % 6000 == 0) {
            parted.values().forEach(m -> m.values().removeIf(t -> !CrewRules.recentMate(t, now)));
            parted.values().removeIf(Map::isEmpty);
            locked.values().removeIf(t -> t <= now);
            setDirty();
        }
    }

    /** A member logged in: their name may have changed. */
    void seen(ServerPlayer p) {
        Crew c = crewOf(p.getUUID());
        if (c == null) return;
        String n = p.getGameProfile().getName();
        if (!n.equals(c.names.get(p.getUUID()))) {
            c.names.put(p.getUUID(), n);
            setDirty();
        }
    }

    /** Game ticks before {@code p} may join a Crew (0 when free). */
    public long lockLeft(ServerPlayer p) {
        return Math.max(0, locked.getOrDefault(p.getUUID(), 0L) - now(p.server));
    }

    // --- telling clients ----------------------------------------------------------------------------------------------

    /** Tells every member of {@code c} who is online how their Crew stands. */
    void syncCrew(MinecraftServer server, @Nullable Crew c) {
        if (c == null) return;
        for (UUID u : c.members) sync(server, u);
    }

    void sync(MinecraftServer server, UUID who) {
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (p != null) sync(p);
    }

    /** Tells {@code p} their Crew (or none) and the offers waiting for them. */
    public void sync(ServerPlayer p) {
        long now = now(p.server);
        Crew c = crewOf(p.getUUID());
        List<CrewSyncPacket.Member> members = new ArrayList<>();
        if (c != null) {
            for (UUID u : c.members) members.add(new CrewSyncPacket.Member(u, c.nameOf(u), p.server.getPlayerList().getPlayer(u) != null));
        }
        List<CrewSyncPacket.OfferView> os = new ArrayList<>();
        for (Offer o : offersTo(p.getUUID(), now)) {
            ServerPlayer from = p.server.getPlayerList().getPlayer(o.from);
            Crew theirs = crewOf(o.from);
            os.add(new CrewSyncPacket.OfferView(o.from, from == null ? "?" : from.getGameProfile().getName(),
                    theirs == null ? "" : theirs.name, (int) Math.max(0, o.until - now)));
        }
        CrewSyncPacket msg = c == null
                ? new CrewSyncPacket(0, "", 0, null, members, os, (int) Math.min(Integer.MAX_VALUE, lockLeft(p)), cap())
                : new CrewSyncPacket(c.id, c.name, c.colour(), c.leader, members, os, (int) Math.min(Integer.MAX_VALUE, lockLeft(p)), cap());
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
    }

    // --- saving -------------------------------------------------------------------------------------------------------

    private static Crews load(CompoundTag t) {
        Crews d = new Crews();
        d.nextId = Math.max(1, t.getInt("NextId"));
        d.nextColour = t.getInt("NextColour");
        for (Tag x : t.getList("Crews", Tag.TAG_COMPOUND)) {
            CompoundTag ct = (CompoundTag) x;
            try {
                Crew c = new Crew(ct.getInt("Id"), ct.getString("Name"), ct.getInt("Colour"), ct.getUUID("Leader"));
                c.leaderSeen = ct.getLong("LeaderSeen");
                for (Tag m : ct.getList("Members", Tag.TAG_COMPOUND)) {
                    CompoundTag mt = (CompoundTag) m;
                    UUID u = mt.getUUID("Id");
                    c.members.add(u);
                    c.names.put(u, mt.getString("Name"));
                    d.byMember.put(u, c.id);
                }
                if (c.members.size() >= 2) d.crews.put(c.id, c);
                else for (UUID u : c.members) d.byMember.remove(u);
            } catch (RuntimeException bad) {
                RelicForge.LOGGER.warn("Skipping an unreadable Crew: {}", bad.toString());
            }
        }
        CompoundTag lk = t.getCompound("Locked");
        for (String k : lk.getAllKeys()) {
            try {
                d.locked.put(UUID.fromString(k), lk.getLong(k));
            } catch (IllegalArgumentException ignored) {
            }
        }
        CompoundTag pt = t.getCompound("Parted");
        for (String k : pt.getAllKeys()) {
            try {
                Map<UUID, Long> m = new HashMap<>();
                CompoundTag inner = pt.getCompound(k);
                for (String j : inner.getAllKeys()) m.put(UUID.fromString(j), inner.getLong(j));
                d.parted.put(UUID.fromString(k), m);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t) {
        t.putInt("NextId", nextId);
        t.putInt("NextColour", nextColour);
        ListTag cs = new ListTag();
        for (Crew c : crews.values()) {
            CompoundTag ct = new CompoundTag();
            ct.putInt("Id", c.id);
            ct.putString("Name", c.name);
            ct.putInt("Colour", c.colour);
            ct.putUUID("Leader", c.leader);
            ct.putLong("LeaderSeen", c.leaderSeen);
            ListTag ms = new ListTag();
            for (UUID u : c.members) {
                CompoundTag mt = new CompoundTag();
                mt.putUUID("Id", u);
                mt.putString("Name", c.nameOf(u));
                ms.add(mt);
            }
            ct.put("Members", ms);
            cs.add(ct);
        }
        t.put("Crews", cs);
        CompoundTag lk = new CompoundTag();
        locked.forEach((k, v) -> lk.putLong(k.toString(), v));
        t.put("Locked", lk);
        CompoundTag pt = new CompoundTag();
        parted.forEach((k, m) -> {
            CompoundTag inner = new CompoundTag();
            m.forEach((j, v) -> inner.putLong(j.toString(), v));
            pt.put(k.toString(), inner);
        });
        t.put("Parted", pt);
        return t;
    }
}
