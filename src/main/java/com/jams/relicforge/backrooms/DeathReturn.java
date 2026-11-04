package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Arrivals;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dying in the Backrooms (Jams 2026-11-03): you respawn as usual, but the next time you come into the Backrooms, by any
 * way in, you land on the level you died on, somewhere {@link #MIN} to {@link #MAX} blocks from where you fell, so your
 * body (the Corpse mod keeps it there) can be walked back to. Never on top of it, never further than {@link #LIMIT}.
 * Silent: the usual arrival darkness is the only tell. The way out still leads to where they came in from.
 * <p>
 * Audit 2026-11-04 Q4 A (Jams): every Backrooms death leaves a flag (kept through deaths and restarts, no expiry). A way
 * in picks one at random from the flags of everyone coming in together (the player and Crew-mates who came in within
 * {@link #TOGETHER} ticks of each other); that flag is used up, the others stay for later. The Crew goes with the player:
 * everyone in the group lands at the same spot, and a Crew-mate who comes in just after follows them there.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DeathReturn {
    private DeathReturn() {}

    /** How far from the body the walk back starts, at least and at most (blocks, flat). */
    public static final int MIN = 250, MAX = 700;
    /** How far from the body anyone may ever be set down. */
    public static final int LIMIT = 1000;
    /** Arrival spots tried before settling for open floor by the body itself. */
    private static final int TRIES = 8;
    /** Ticks within which Crew-mates coming in count as coming in together (and a late one still follows). */
    static final int TOGETHER = 200;
    /** Most flags kept (newest); only a respawn inside the Backrooms can pile them up. */
    static final int MOST = 16;
    /** The persisted list (copied through death) of where bodies lie. */
    private static final String BODIES = "RelicforgeBackroomsBodies";
    /** rf721's single flag, read once into the list. */
    private static final String BODY = "RelicforgeBackroomsBody";

    /** Where a player fell in the Backrooms: the level and the spot. */
    private record Fell(BackroomsLevels.Def level, BlockPos at) {}

    /** A walk back under way: where the group was set down, on which level, when, and who led it. */
    private record Lead(UUID leader, ResourceKey<Level> level, Vec3 at, long time) {}

    /** Come into the Backrooms this tick, waiting for the end of the tick (when the whole group is in). */
    private static final List<UUID> ARRIVING = new ArrayList<>();
    /** When each player last came into the Backrooms from outside (server ticks), and whether a walk back moved them. */
    private static final Map<UUID, Long> CAME_IN = new HashMap<>();
    private static final Set<UUID> MOVED = new HashSet<>();
    /** Recent walks back, for Crew-mates who come in just after. */
    private static final List<Lead> LEADS = new ArrayList<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        BackroomsLevels.Def d = BackroomsLevels.of(p.level());
        if (d == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("Level", d.id());
        t.putInt("X", p.getBlockX());
        t.putInt("Y", p.getBlockY());
        t.putInt("Z", p.getBlockZ());
        ListTag list = bodies(p);
        list.add(t);
        while (list.size() > MOST) list.remove(0);
    }

    /** Coming in from outside the Backrooms (any level of it, any way in): settled at the end of the tick. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        if (BackroomsLevels.of(event.getFrom()) != null || BackroomsLevels.of(event.getTo()) == null) return;
        CAME_IN.put(p.getUUID(), (long) p.server.getTickCount());
        MOVED.remove(p.getUUID());
        if (!ARRIVING.contains(p.getUUID())) ARRIVING.add(p.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ARRIVING.remove(id);
        CAME_IN.remove(id);
        MOVED.remove(id);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long now = server.getTickCount();
        LEADS.removeIf(l -> now - l.time() > TOGETHER);
        if (ARRIVING.isEmpty()) return;
        com.jams.relicforge.party.Crews crews = com.jams.relicforge.party.Crews.of(server);
        List<UUID> arriving = new ArrayList<>(ARRIVING);
        ARRIVING.clear();
        for (UUID id : arriving) {
            ServerPlayer p = present(server, id);
            if (p == null || MOVED.contains(id)) continue;
            // A Crew-mate's walk back just started: follow them there.
            Lead lead = null;
            for (Lead l : LEADS) if (crews.same(l.leader(), id)) lead = l;
            if (lead != null) {
                ServerLevel level = server.getLevel(lead.level());
                if (level != null) send(p, level, lead.at());
                continue;
            }
            // The group: this player and Crew-mates who came in with them and haven't been moved.
            List<ServerPlayer> group = new ArrayList<>();
            group.add(p);
            for (ServerPlayer o : server.getPlayerList().getPlayers()) {
                if (o == p || !crews.same(id, o.getUUID()) || MOVED.contains(o.getUUID())) continue;
                Long in = CAME_IN.get(o.getUUID());
                if (in != null && now - in <= TOGETHER && present(server, o.getUUID()) != null) group.add(o);
            }
            // One flag, at random, from everyone's.
            List<ServerPlayer> owners = new ArrayList<>();
            List<Integer> index = new ArrayList<>();
            for (ServerPlayer o : group) {
                ListTag list = bodies(o);
                for (int i = 0; i < list.size(); i++) {
                    owners.add(o);
                    index.add(i);
                }
            }
            if (owners.isEmpty()) continue;
            int pick = p.getRandom().nextInt(owners.size());
            ListTag list = bodies(owners.get(pick));
            CompoundTag t = list.getCompound(index.get(pick));
            list.remove((int) index.get(pick));
            BackroomsLevels.Def d = BackroomsLevels.byId(t.getString("Level"));
            if (d == null || (d == BackroomsLevels.ABYSS && !com.jams.relicforge.config.ServerConfig.abyss())) continue;
            Fell f = new Fell(d, new BlockPos(t.getInt("X"), t.getInt("Y"), t.getInt("Z")));
            ServerLevel level = server.getLevel(f.level().key());
            LevelPlan plan = BackroomsLevels.plan(f.level().id());
            if (level == null || plan == null) continue;
            Vec3 at = spot(level, plan, f, Seeds.combine(p.getUUID().getMostSignificantBits(), level.getGameTime()));
            if (at == null) continue; // nowhere to stand down there: where they came in stands
            level.getChunk((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4);
            for (ServerPlayer o : group) send(o, level, at);
            LEADS.add(new Lead(id, level.dimension(), at, now));
        }
    }

    /** {@code id} online, alive, still in the Backrooms. */
    @Nullable
    private static ServerPlayer present(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p == null || !p.isAlive() || p.isSpectator() || p.hasDisconnected() || BackroomsLevels.of(p.level()) == null) return null;
        return p;
    }

    private static void send(ServerPlayer p, ServerLevel level, Vec3 at) {
        MOVED.add(p.getUUID());
        DimensionTravel.send(p, level.dimension(), at, p.getRandom().nextFloat() * 360f);
    }

    /** {@code p}'s flags (rf721's single one moved in on first read). */
    private static ListTag bodies(ServerPlayer p) {
        CompoundTag data = persisted(p);
        if (!data.contains(BODIES, Tag.TAG_LIST)) data.put(BODIES, new ListTag());
        ListTag list = data.getList(BODIES, Tag.TAG_COMPOUND);
        if (data.contains(BODY, Tag.TAG_COMPOUND)) {
            list.add(data.getCompound(BODY));
            data.remove(BODY);
        }
        return list;
    }

    private static CompoundTag persisted(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    /** A spot on the fallen's level a walk from the body; open floor by the body if no arrival lands in reach. */
    @Nullable
    private static Vec3 spot(ServerLevel level, LevelPlan plan, Fell f, long salt) {
        SeededRandom r = new SeededRandom(Seeds.combine(salt, 0x4445415448L)).fork("death_return");
        int reach = Math.max(8, Math.min(plan.span() / 2, 150));
        for (int i = 0; i < TRIES; i++) {
            double angle = r.nextDouble() * Math.PI * 2, dist = r.nextDouble(MIN, MAX);
            int x = f.at().getX() + (int) Math.round(Math.cos(angle) * dist), z = f.at().getZ() + (int) Math.round(Math.sin(angle) * dist);
            int[] a = plan.arrival(Seeds.combine(salt, i), BackroomsLevels.epochs(f.level().id()), new Arrivals.Area(x, z, reach));
            if (within(a, f.at())) return new Vec3(a[0] + 0.5, a[1], a[2] + 0.5);
        }
        BlockPos open = BackroomsShuffle.openNear(level, f.at(), plan.height());
        return open == null ? null : new Vec3(open.getX() + 0.5, open.getY(), open.getZ() + 0.5);
    }

    /** Whether {@code a} lies within {@link #LIMIT} blocks (flat) of {@code body}. */
    static boolean within(int[] a, BlockPos body) {
        long dx = a[0] - body.getX(), dz = a[2] - body.getZ();
        return dx * dx + dz * dz <= (long) LIMIT * LIMIT;
    }

}
