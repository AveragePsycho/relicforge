package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Mimic;
import com.jams.relicforge.core.backrooms.Mimics;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.pieces.MimicRoom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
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
 * Puts copies of players' haunts ({@link HauntTracker}) into the Lobby (rf151). Every half minute or so, near
 * each player in there, a region a few away is promised a copy for the next time it shuffles: nearly always
 * one of that player's own haunts, now and then someone else's. The promise is always for an epoch the region
 * hasn't been drawn at yet, so nothing changes in front of anyone; once the region has moved past it, it's
 * forgotten. Walking into a copy the first time: the owner knows the room, and sometimes something is
 * waiting in it (a Facsimile, or a mimic dressed as part of the room).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BackroomsMimics {
    private BackroomsMimics() {}

    static final int EVERY = 600;
    /** Chance per player per try; how many promised copies may be pending near one player. */
    static final double TRY = 0.35;
    static final int NEAR_LIMIT = 2;
    /** How far (in regions) a promised copy goes: out of reach of the warm ring, within about 300 blocks. */
    static final int RING_MIN = 2, RING_MAX = 4;
    /** Chance the copy is someone else's; chance a copy holds something when you first walk in. */
    static final double OTHERS = 0.15, LURE = 0.4;

    /**
     * A copy promised to a region at an epoch; secrets step 2: or a lair dealt there ({@code lair}, {@code mimic} null),
     * and the storey it goes on ({@code floor}, -1 anywhere), so a dealt piece stands on its watcher's storey.
     */
    record Promise(int rx, int rz, int epoch, Mimic mimic, int floor, boolean lair) {
        Promise(int rx, int rz, int epoch, Mimic mimic) {
            this(rx, rz, epoch, mimic, -1, false);
        }

        long key() {
            return key(rx, rz, epoch);
        }

        static long key(int rx, int rz, int epoch) {
            return Seeds.combine(Seeds.combine(rx, rz), epoch);
        }
    }

    /** What the generator sees: replaced whole on every change, so any thread can read it. */
    private static volatile Map<Long, Promise> view = Map.of();
    public static final Mimics SOURCE = new Mimics() {
        @Override
        public Mimic at(int rx, int rz, int epoch) {
            Promise p = view.get(Promise.key(rx, rz, epoch));
            return p == null ? null : p.mimic();
        }

        @Override
        public int floor(int rx, int rz, int epoch) {
            Promise p = view.get(Promise.key(rx, rz, epoch));
            return p == null ? -1 : p.floor();
        }

        @Override
        public boolean lair(int rx, int rz, int epoch) {
            Promise p = view.get(Promise.key(rx, rz, epoch));
            return p != null && p.lair();
        }
    };

    static final class Data extends SavedData {
        static final String NAME = "relicforge_backrooms_mimics";
        final List<Promise> promises = new ArrayList<>();

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag l = new ListTag();
            for (Promise p : promises) {
                CompoundTag t = new CompoundTag();
                t.putInt("RX", p.rx());
                t.putInt("RZ", p.rz());
                t.putInt("Epoch", p.epoch());
                if (p.mimic() != null) t.put("Copy", HauntTracker.write(p.mimic()));
                t.putInt("Floor", p.floor());
                t.putBoolean("Lair", p.lair());
                l.add(t);
            }
            tag.put("Promises", l);
            return tag;
        }

        static Data load(CompoundTag tag) {
            Data d = new Data();
            for (Tag t : tag.getList("Promises", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                Mimic m = c.contains("Copy") ? HauntTracker.read(c.getCompound("Copy")) : null;
                boolean lair = c.getBoolean("Lair");
                int floor = c.contains("Floor") ? c.getInt("Floor") : -1;
                if (m != null || lair) d.promises.add(new Promise(c.getInt("RX"), c.getInt("RZ"), c.getInt("Epoch"), m, floor, lair));
            }
            return d;
        }

        void publish() {
            Map<Long, Promise> m = new HashMap<>();
            for (Promise p : promises) m.put(p.key(), p);
            view = Map.copyOf(m);
            setDirty();
        }
    }

    @Nullable
    static Data data(ServerLevel level) {
        if (!Backrooms.lobby(level)) return null;
        return level.getDataStorage().computeIfAbsent(Data::load, Data::new, Data.NAME);
    }

    /** The Lobby loading: its promises go to the generator before any chunk is drawn. */
    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && Backrooms.lobby(level)) {
            Data d = data(level);
            if (d != null) d.publish();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && Backrooms.lobby(level)) view = Map.of();
    }

    /** Players inside a copy they've already been greeted in (cleared when the copy goes). */
    private static final Map<Long, Set<UUID>> VISITED = new HashMap<>();

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.lobby(level)) return;
        BackroomsLayout layout = Backrooms.layout();
        Data d = data(level);
        if (layout == null || d == null) return;
        Epochs epochs = BackroomsLevels.epochs(BackroomsLevels.LOBBY.id());
        long now = level.getGameTime();
        if (now % 20 == 0) visit(level, layout, epochs);
        if (now % EVERY != 0) return;
        // Forget promises their regions have moved past.
        boolean changed = d.promises.removeIf(p -> epochs.epoch(p.rx(), p.rz()) > p.epoch());
        VISITED.keySet().removeIf(k -> d.promises.stream().noneMatch(p -> p.key() == k));
        RandomSource r = level.getRandom();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || r.nextDouble() >= TRY) continue;
            changed |= promise(level, layout, epochs, d, player, r, false) != null;
        }
        if (changed) d.publish();
    }

    /**
     * Promises a copy of one of {@code player}'s haunts (or, now and then, someone else's) to a region a few
     * away, for its next epoch. {@code force}: no odds or limits, the nearest ring (the op command).
     *
     * @return the promise, or null
     */
    @Nullable
    static Promise promise(ServerLevel level, BackroomsLayout layout, Epochs epochs, Data d, ServerPlayer player, RandomSource r, boolean force) {
        int prx = layout.regionOf(player.getBlockX()), prz = layout.regionOf(player.getBlockZ());
        if (!force) {
            long near = d.promises.stream().filter(p -> Math.max(Math.abs(p.rx() - prx), Math.abs(p.rz() - prz)) <= RING_MAX + 1).count();
            if (near >= NEAR_LIMIT) return null;
        }
        Mimic m = pick(level, player, r, force);
        if (m == null) return null;
        for (int attempt = 0; attempt < 8; attempt++) {
            int ring = force ? RING_MIN : RING_MIN + r.nextInt(RING_MAX - RING_MIN + 1);
            int side = r.nextInt(4), along = r.nextInt(2 * ring + 1) - ring;
            int rx = prx + (side == 0 ? -ring : side == 1 ? ring : along);
            int rz = prz + (side == 2 ? -ring : side == 3 ? ring : along);
            if (d.promises.stream().anyMatch(p -> p.rx() == rx && p.rz() == rz)) continue;
            int next = epochs.epoch(rx, rz) + 1;
            Promise p = new Promise(rx, rz, next, m);
            d.promises.add(p);
            layout.forget(rx, rz, next);
            return p;
        }
        return null;
    }

    /**
     * Secrets step 2: deals region (rx, rz)'s next epoch to {@code player}, who is about to watch it shift in: a copy
     * of one of their haunts (now and then someone else's), or with {@code lair} a Department Head's lair, on their
     * storey. False if there's no copy to give. The region must not have been drawn at {@code epoch} yet.
     */
    static boolean deal(ServerLevel level, ServerPlayer player, int rx, int rz, int epoch, boolean lair) {
        BackroomsLayout layout = Backrooms.layout();
        Data d = data(level);
        if (layout == null || d == null) return false;
        Mimic m = lair ? null : pick(level, player, level.getRandom(), false);
        if (!lair && m == null) return false;
        // Only what was promised to that epoch or later: a copy standing there now stays till the region moves on.
        d.promises.removeIf(p -> p.rx() == rx && p.rz() == rz && p.epoch() >= epoch);
        d.promises.add(new Promise(rx, rz, epoch, m, BackroomsLayout.floorOf(player.getBlockY()), lair));
        d.publish();
        layout.forget(rx, rz, epoch);
        return true;
    }

    /** Mostly one of the player's own copies (the hotter, the likelier); now and then anyone's. */
    @Nullable
    static Mimic pick(ServerLevel level, ServerPlayer player, RandomSource r, boolean force) {
        List<Mimic> own = HauntTracker.copies(level.getServer(), player.getUUID());
        if (!own.isEmpty() && (force || r.nextDouble() >= OTHERS)) {
            // Hottest first: the first gets the best odds.
            for (Mimic m : own) if (force || r.nextDouble() < 0.5) return m;
            return own.get(0);
        }
        List<UUID> others = new ArrayList<>(HauntTracker.owners(level.getServer()));
        others.remove(player.getUUID());
        if (others.isEmpty()) return own.isEmpty() ? null : own.get(0);
        List<Mimic> theirs = HauntTracker.copies(level.getServer(), others.get(r.nextInt(others.size())));
        return theirs.isEmpty() ? null : theirs.get(r.nextInt(theirs.size()));
    }

    /** For the op command: a copy of your newest haunt put two regions off and shown now. Returns where. */
    @Nullable
    public static BlockPos showNow(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BackroomsLayout layout = Backrooms.layout();
        Data d = data(level);
        if (layout == null || d == null) return null;
        Epochs epochs = BackroomsLevels.epochs(BackroomsLevels.LOBBY.id());
        Promise p = promise(level, layout, epochs, d, player, level.getRandom(), true);
        if (p == null) return null;
        d.publish();
        BackroomsShuffle.bump(level, p.rx(), p.rz());
        for (BackroomsLayout.Placed pl : layout.placements(p.rx(), p.rz(), p.epoch())) {
            if (pl != null && pl.piece() instanceof MimicRoom room) {
                int[] s = room.showcase(pl.ctx());
                return new BlockPos(s[0], s[1], s[2]);
            }
        }
        return new BlockPos(p.rx() * layout.span() + layout.span() / 2, BackroomsLayout.base(0) + 1, p.rz() * layout.span() + layout.span() / 2);
    }

    /** Stepping into a copy for the first time: the owner knows it; and sometimes something is in there. */
    private static void visit(ServerLevel level, BackroomsLayout layout, Epochs epochs) {
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            int floor = BackroomsLayout.floorOf(player.getBlockY());
            if (floor < 0 || floor >= BackroomsLayout.FLOORS) continue;
            BackroomsLayout.Placed pl = layout.sampler(floor, epochs).pieceAt(player.getBlockX(), player.getBlockZ());
            if (pl == null || !(pl.piece() instanceof MimicRoom room)) continue;
            int rx = layout.regionOf(player.getBlockX()), rz = layout.regionOf(player.getBlockZ());
            long key = Promise.key(rx, rz, epochs.epoch(rx, rz));
            if (!VISITED.computeIfAbsent(key, k -> new HashSet<>()).add(player.getUUID())) continue;
            Mimic m = room.mimic();
            // Secrets carriers (rf653): a copy-room clue goes up in here, the one thing theirs doesn't have.
            int[] o = room.origin(pl.ctx());
            com.jams.relicforge.secret.Clues.inMimic(level, player, new BlockPos(o[0], o[1], o[2]),
                    new BlockPos(o[0] + m.sx - 1, o[1] + m.sy - 1, o[2] + m.sz - 1));
            // No line (audit BR4 A): the room itself is the tell.
            if (level.getDifficulty() != Difficulty.PEACEFUL && level.getRandom().nextDouble() < LURE) lure(level, pl, room, player);
        }
    }

    /** Something waiting in the copy: out of the player's sight if it can be, a mimic half the time. */
    private static void lure(ServerLevel level, BackroomsLayout.Placed pl, MimicRoom room, ServerPlayer player) {
        Mimic m = room.mimic();
        int[] o = room.origin(pl.ctx());
        RandomSource r = level.getRandom();
        boolean mimic = r.nextBoolean();
        for (int attempt = 0; attempt < 24; attempt++) {
            int u = r.nextInt(m.sx), v = r.nextInt(m.sz), y = 1 + r.nextInt(Math.max(1, m.sy - 2));
            if (!Tile.open(m.tile(u, y, v)) || y + 1 >= m.sy || !Tile.open(m.tile(u, y + 1, v)) || Tile.open(m.tile(u, y - 1, v))) continue;
            BlockPos at = new BlockPos(o[0] + u, o[1] + y, o[2] + v);
            if (at.distSqr(player.blockPosition()) < 16 || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) continue;
            Vec3 c = Vec3.atCenterOf(at.above());
            boolean seen = level.clip(new ClipContext(player.getEyePosition(), c, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
                    .getType() == HitResult.Type.MISS;
            if (seen && attempt < 16) continue;
            Mob f = (mimic ? ModEntities.MIMIC_FACSIMILE.get() : ModEntities.FACSIMILE.get()).create(level);
            if (f == null) return;
            f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360, 0);
            f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            if (!level.noCollision(f)) {
                f.discard();
                continue;
            }
            level.addFreshEntityWithPassengers(f);
            return;
        }
    }
}
