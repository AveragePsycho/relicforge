package com.jams.relicforge.pvp;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.LairBoss;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.pvp.PvpRules;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.PvpLookPacket;
import com.jams.relicforge.registry.ModSounds;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Backrooms PvP (pvp/backrooms-pvp-design.md section 3; P1A, P2A, P10A): where players may hurt each other.
 *
 * <p>Vanilla has one switch for the whole server, checked inside {@code ServerPlayer.hurt} before any event. So with
 * Backrooms PvP on, the switch is turned on at server start (what server.properties said is kept as {@link #vanilla})
 * and this refuses every player's blow on another that {@link PvpRules#allowed} doesn't allow, at the attack, before
 * anything is taken. Blows by a player's pet, summons or thralls count as theirs. Powers that work on a player without a
 * blow ask {@code Allies.pvp}, which asks {@link #allowed} too. Everything that used to read the server's switch for
 * "may this hurt players" asks {@link #pvpIn} instead.
 *
 * <p>Arriving on a Backrooms level (falling in, a fold, a key, a respawn, logging in down there) gives a few seconds no
 * player can hurt you; hurting a player ends it. Blows that land on it thunk, and the arrival's outline wavers like a
 * tube that hasn't caught (client.pvp.PvpLooks). Nothing is said.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PvpZones {
    private PvpZones() {}

    /** What server.properties said about PvP when the server started. */
    private static boolean vanilla = true;
    /** Arrival grace: until when (overworld game time). */
    private static final Map<UUID, Long> GRACE = new HashMap<>();
    /** When each player arrived on the level they're on (overworld game time). */
    private static final Map<UUID, Long> ARRIVED = new HashMap<>();
    /** A lair fight where a player stands, worked out once a tick: (tick, result). */
    private static final Map<UUID, long[]> LAIR = new HashMap<>();
    /** Levels whose players' looks changed (grace, Notice) and need sending. */
    private static final Set<ResourceKeyHolder> DIRTY = new HashSet<>();

    private record ResourceKeyHolder(net.minecraft.resources.ResourceKey<Level> key) {}

    @SubscribeEvent
    public static void onStarting(ServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        vanilla = server.isPvpAllowed();
        if ((ServerConfig.pvpBackrooms() || ServerConfig.pvpElsewhere() == PvpRules.Elsewhere.ON) && !vanilla) server.setPvpAllowed(true);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        GRACE.clear();
        ARRIVED.clear();
        FOUGHT.clear();
        ACCIDENT.clear();
        LAIR.clear();
        DIRTY.clear();
    }

    // --- the rule ------------------------------------------------------------------------------------------------

    /** In the Backrooms, where PvP is on (any level, the Abyss too). */
    public static boolean inZone(Entity e) {
        return ServerConfig.pvpBackrooms() && BackroomsLevels.is(e.level());
    }

    /** Whether players may be hurt by players at all here (for area powers and arrays that don't name who cast them). */
    public static boolean pvpIn(Level level) {
        if (level.isClientSide()) return true;
        if (ServerConfig.pvpBackrooms() && BackroomsLevels.is(level)) return true;
        return PvpRules.elsewhere(ServerConfig.pvpElsewhere(), vanilla);
    }

    /** Whether {@code a} and {@code b} may hurt each other here (both ways: neither's arrival grace is read). */
    public static boolean allowed(Player a, Player b) {
        if (a == b || a.level().isClientSide()) return true;
        // Crews (G4A): Crew-mates never fight, wherever they are.
        if (com.jams.relicforge.party.Crews.same(a, b)) return false;
        boolean inA = inZone(a), inB = inZone(b);
        boolean fight = inA && inB && !ServerConfig.pvpLairs() && (lairFight(a) || lairFight(b));
        return PvpRules.allowed(inA, inB, ServerConfig.pvpBackrooms(), ServerConfig.pvpLairs(), fight, ServerConfig.pvpElsewhere(), vanilla);
    }

    /** Whether {@code p} is in their arrival grace. */
    public static boolean graced(Player p) {
        Long until = GRACE.get(p.getUUID());
        return until != null && p.getServer() != null && p.getServer().overworld().getGameTime() < until;
    }

    /** Ticks since {@code p} arrived on the level they're on (a long time for anyone who has been there since before a restart). */
    public static long arrivedAgo(ServerPlayer p) {
        Long at = ARRIVED.get(p.getUUID());
        return at == null ? Long.MAX_VALUE / 2 : p.server.overworld().getGameTime() - at;
    }

    /** Whether a Department Head (or the Leviathan) is fighting in the room {@code p} stands in. */
    static boolean lairFight(Player p) {
        if (!(p.level() instanceof ServerLevel sl)) return false;
        long now = sl.getGameTime();
        long[] c = LAIR.get(p.getUUID());
        if (c != null && c[0] == now) return c[1] != 0;
        boolean fight = false;
        for (Mob m : sl.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(64), m -> m instanceof LairBoss && m.isAlive())) {
            boolean on = m.getTarget() instanceof Player || m.tickCount - m.getLastHurtByMobTimestamp() < 200;
            if (on && ((LairBoss) m).inRoom(p, 2)) {
                fight = true;
                break;
            }
        }
        LAIR.put(p.getUUID(), new long[] {now, fight ? 1 : 0});
        return fight;
    }

    /** The player whose blow this is: a player, or the owner of a pet, summon or thrall. Null for anything else. */
    @Nullable
    public static ServerPlayer playerBehind(@Nullable Entity e) {
        if (e == null) return null;
        if (e instanceof ServerPlayer p) return p;
        if (!(e.level() instanceof ServerLevel sl)) return null;
        UUID owner = null;
        if (e instanceof OwnableEntity o) owner = o.getOwnerUUID();
        if (owner == null && e instanceof Facsimile f) owner = f.thrallOwner();
        if (owner == null) owner = com.jams.relicforge.effect.Summons.ownerOf(e);
        if (owner == null && e instanceof com.jams.relicforge.entity.ManifestSpirit s && s.owner() != null) return s.owner() instanceof ServerPlayer sp ? sp : null;
        return owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
    }

    // --- blows -----------------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer victim)) return;
        ServerPlayer by = playerBehind(event.getSource().getEntity());
        if (by == null || by == victim) return;
        if (!allowed(by, victim)) {
            event.setCanceled(true);
            return;
        }
        // Polish audit P8 (Q12 A): an area hit spares someone you aren't fighting; only a direct blow starts a fight.
        long now = victim.server.overworld().getGameTime();
        boolean direct = direct(event.getSource(), by, victim);
        if (ServerConfig.pvpAreaSpares() && inZone(victim) && PvpRules.spared(direct, fought(by, victim), now)) {
            event.setCanceled(true);
            return;
        }
        if (graced(victim)) {
            event.setCanceled(true);
            thunk(victim);
            return;
        }
        if (direct) FOUGHT.put(pair(by.getUUID(), victim.getUUID()), now);
        if (graced(by)) endGrace(by);
    }

    // --- who's fighting whom (P8) --------------------------------------------------------------------------------

    /** The last direct blow between two players (either way), by the pair's {@link #pair} key: overworld game time. */
    private static final Map<String, Long> FOUGHT = new HashMap<>();

    private static String pair(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    /** When {@code a} and {@code b} last traded a direct blow, or Long.MIN_VALUE. */
    public static long fought(Player a, Player b) {
        Long at = FOUGHT.get(pair(a.getUUID(), b.getUUID()));
        return at == null ? Long.MIN_VALUE : at;
    }

    /** How far off the line of sight a power still counts as aimed at someone, past their own width. */
    static final double AIM_SLACK = 1.5;
    /** And how far away. */
    static final double AIM_REACH = 64;

    /**
     * Whether a blow is meant for {@code victim}: a melee swing, a shot, a pet's or thrall's bite, or a power whose
     * caster is looking right at them. Anything else (a blast's ring, a cloud, a field, a rain) is an area hit.
     */
    static boolean direct(net.minecraft.world.damagesource.DamageSource source, ServerPlayer by, ServerPlayer victim) {
        Entity hand = source.getDirectEntity();
        if (hand instanceof net.minecraft.world.entity.projectile.Projectile) return true;
        if (hand instanceof Mob) return true;
        if (hand == by && source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)) return true;
        if (by.level() != victim.level()) return false;
        net.minecraft.world.phys.Vec3 eye = by.getEyePosition(), look = by.getLookAngle();
        net.minecraft.world.phys.Vec3 to = victim.getBoundingBox().getCenter().subtract(eye);
        double along = to.dot(look);
        if (along <= 0 || along > AIM_REACH) return false;
        double off = to.subtract(look.scale(along)).length();
        return off <= AIM_SLACK + victim.getBbWidth() * 0.5;
    }

    /** P8: the next arrival of these players was an accident (falling in): their grace runs {@code pvp.accidentGrace}. */
    private static final Set<UUID> ACCIDENT = new HashSet<>();

    public static void byAccident(ServerPlayer p, boolean accident) {
        if (accident) ACCIDENT.add(p.getUUID());
        else ACCIDENT.remove(p.getUUID());
    }

    /** A blow on someone in their grace lands dead: the refusal's thunk where they stand, at most a few times a second. */
    private static final Map<UUID, Long> THUNKED = new HashMap<>();

    static void thunk(ServerPlayer victim) {
        long now = victim.serverLevel().getGameTime();
        Long last = THUNKED.get(victim.getUUID());
        if (last != null && now - last < 5) return;
        THUNKED.put(victim.getUUID(), now);
        victim.serverLevel().playSound(null, victim.getX(), victim.getY() + 1, victim.getZ(), ModSounds.juice("refuse"), SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    // --- arriving ------------------------------------------------------------------------------------------------

    static void arrive(ServerPlayer p) {
        if (!BackroomsLevels.is(p.level())) {
            ARRIVED.remove(p.getUUID());
            if (GRACE.remove(p.getUUID()) != null) dirty(p.level());
            return;
        }
        long now = p.server.overworld().getGameTime();
        ARRIVED.put(p.getUUID(), now);
        int secs = PvpRules.grace(ServerConfig.pvpArrivalGrace(), ServerConfig.pvpAccidentGrace(), ACCIDENT.remove(p.getUUID()));
        if (secs > 0 && inZone(p)) GRACE.put(p.getUUID(), now + secs * 20L);
        dirty(p.level());
    }

    static void endGrace(ServerPlayer p) {
        if (GRACE.remove(p.getUUID()) != null) dirty(p.level());
    }

    static void dirty(Level level) {
        DIRTY.add(new ResourceKeyHolder(level.dimension()));
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        DIRTY.add(new ResourceKeyHolder(event.getFrom()));
        arrive(p);
        dirty(p.level()); // and they need to see who's graced or Noticed where they've come
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) arrive(p);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) arrive(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        GRACE.remove(id);
        ARRIVED.remove(id);
        LAIR.remove(id);
        THUNKED.remove(id);
        ACCIDENT.remove(id);
        dirty(event.getEntity().level());
    }

    /** Graces running out, and the looks (who's graced, who's Noticed) sent to each Backrooms level that changed. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        if (now % 10 != 0) return;
        if (!GRACE.isEmpty()) {
            for (var it = GRACE.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (now < e.getValue()) continue;
                it.remove();
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p != null) dirty(p.level());
            }
        }
        if (now % 200 == 0) {
            LAIR.clear();
            THUNKED.clear();
            FOUGHT.values().removeIf(at -> now - at > PvpRules.FIGHT_TICKS);
        }
        if (DIRTY.isEmpty()) return;
        List<ResourceKeyHolder> todo = new ArrayList<>(DIRTY);
        DIRTY.clear();
        for (ResourceKeyHolder k : todo) {
            ServerLevel level = server.getLevel(k.key());
            if (level != null) sendLooks(level, now);
        }
    }

    /** Who on this level is graced and who is Noticed, to everyone on it (nothing for a level outside the Backrooms). */
    static void sendLooks(ServerLevel level, long now) {
        List<UUID> graced = new ArrayList<>(), noticed = new ArrayList<>();
        if (BackroomsLevels.is(level)) {
            PvpData data = PvpData.of(level.getServer());
            for (ServerPlayer p : level.players()) {
                if (graced(p)) graced.add(p.getUUID());
                if (data.noticed(p.getUUID(), now)) noticed.add(p.getUUID());
            }
        }
        PvpLookPacket packet = new PvpLookPacket(graced, noticed);
        for (ServerPlayer p : level.players()) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet);
    }
}
