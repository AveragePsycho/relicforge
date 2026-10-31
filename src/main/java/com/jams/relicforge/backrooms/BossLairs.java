package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Department Heads' lairs (rf279, backrooms/bosses/backrooms-bosses-design.md section 2). A lair is an arena a level's
 * plan names in a region at some epochs ({@code LevelPlan.lairArena}: the Lobby's Unfinished Room, rf282 the Parkade's
 * roof deck, a Boiler Rooms plant, a Pool Rooms lido). Its boss isn't there until someone crosses the
 * threshold: then it rises (the Mutant's arrival) somewhere across the room from them. While it lives, the region
 * holds still ({@link #pins}); once it dies the lair is "closed for refurbishment", empty until the region shuffles
 * away, and a later epoch may grow a fresh lair with a fresh boss.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BossLairs extends SavedData {
    static final String NAME = "relicforge_boss_lairs";

    /** A lair at one region and epoch: its boss (while it lives) and where it was last seen, or closed. */
    static final class Lair {
        final int rx, rz, epoch;
        @Nullable
        UUID boss;
        long seen;
        /** rf282: where its boss was last found (a BlockPos as a long; saved), or Long.MIN_VALUE before it ever was. */
        long lastPos = Long.MIN_VALUE;
        /** When the first entry found its boss missing (not saved), or -1 while it's been found. */
        long missingSince = -1, lastMiss;
        boolean closed;
        /** S20 (rf657): the doorways shut behind a dealt lair's fighters (shutter blocks), and whether its staff exit is open. */
        long[] shut = new long[0];
        boolean exit;

        Lair(int rx, int rz, int epoch) {
            this.rx = rx;
            this.rz = rz;
            this.epoch = epoch;
        }

        /** Notes where its boss stands; whether that's a new chunk (worth saving). */
        boolean at(net.minecraft.world.entity.Entity h) {
            BlockPos was = lastPos == Long.MIN_VALUE ? null : BlockPos.of(lastPos);
            lastPos = h.blockPosition().asLong();
            return was == null || (was.getX() >> 4) != (h.getBlockX() >> 4) || (was.getZ() >> 4) != (h.getBlockZ() >> 4);
        }
    }

    private final Map<Long, Lair> lairs = new HashMap<>();

    static long key(int rx, int rz, int epoch) {
        return Seeds.combine(Seeds.combine(rx, rz), epoch);
    }

    @Nullable
    static BossLairs get(ServerLevel level) {
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        if (def == null || BossSheet.of(def.id()) == null) return null;
        return level.getDataStorage().computeIfAbsent(BossLairs::load, BossLairs::new, NAME);
    }

    /** Arenas already worked out, by region and epoch (an empty array for none). Not saved. */
    private final Map<Long, int[]> arenas = new HashMap<>();
    private static final int[] NONE = new int[0];

    private int[] arena(LevelPlan plan, int rx, int rz, int epoch) {
        if (arenas.size() > 1024) arenas.clear();
        int[] a = arenas.computeIfAbsent(key(rx, rz, epoch), k -> {
            int[] got = plan.lairArena(rx, rz, epoch);
            return got == null ? NONE : got;
        });
        return a.length == 0 ? null : a;
    }

    // --- the threshold ---------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        if (level.getGameTime() % 20 != 0 || level.players().isEmpty()) return;
        BossLairs d = get(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (d == null || plan == null) return;
        BossSheet sheet = BossSheet.of(plan.id());
        Epochs epochs = BackroomsLevels.epochs(plan.id());
        if (level.getGameTime() % 1200 == 0 && d.lairs.values().removeIf(l -> {
            boolean gone = epochs.epoch(l.rx, l.rz) > l.epoch;
            if (gone) LairDoors.open(level, l);
            return gone;
        })) d.setDirty();
        // S20 (rf657): doors left shut by a lair whose fight is over (unloaded when it ended) roll up once they're about.
        if (level.getGameTime() % 100 == 0)
            for (Lair l : d.lairs.values())
                if (l.shut.length > 0 && (l.closed || l.boss == null)) {
                    LairDoors.open(level, l);
                    d.setDirty();
                }
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative() || level.getDifficulty() == Difficulty.PEACEFUL) continue;
            int rx = plan.regionOf(player.getBlockX()), rz = plan.regionOf(player.getBlockZ());
            int epoch = epochs.epoch(rx, rz);
            int[] a = d.arena(plan, rx, rz, epoch);
            if (!over(a, player)) continue;
            d.enter(level, sheet, a, rx, rz, epoch, player);
        }
    }

    /** Over the threshold: a step into the arena, not in its doorway. */
    private static boolean over(@Nullable int[] a, ServerPlayer player) {
        return a != null && player.getBlockX() > a[0] && player.getBlockX() < a[3] && player.getBlockZ() > a[2]
                && player.getBlockZ() < a[5] && player.getBlockY() >= a[1] && player.getBlockY() <= a[4];
    }

    private void enter(ServerLevel level, BossSheet sheet, int[] arena, int rx, int rz, int epoch, ServerPlayer player) {
        long k = key(rx, rz, epoch);
        Lair l = lairs.get(k);
        if (l != null && l.closed) return;
        if (l != null && l.boss != null) {
            // It lives: if it's here, it's already coming. If it's gone (lost, or its chunk never saved it), it comes again,
            // but only once it has been missing for a while on end: entities load after the blocks do.
            if (level.getEntity(l.boss) instanceof net.minecraft.world.entity.Mob h && h instanceof LairBoss && h.isAlive()) {
                l.missingSince = -1;
                l.at(h);
                if (h.getTarget() == null) h.setTarget(player);
                return;
            }
            long now = level.getGameTime();
            if (now - l.seen < 40) {   // it checked in a moment ago: it's about, out of reach of getEntity
                l.missingSince = -1;
                return;
            }
            // rf282: it only counts as missing where it could be found: on the Parkade's big roof it may stand in a section
            // nobody has loaded, and coming again there would make two. Where it was last seen must be loaded, creatures too.
            // The Leviathan swims twenty blocks a second and checks in once a second, so the chunks round that spot must be
            // loaded too: it may have gone on a chunk or two before it stopped (two of them came up this way).
            if (l.lastPos != Long.MIN_VALUE && !loadedRound(level, BlockPos.of(l.lastPos))) {
                l.missingSince = -1;
                return;
            }
            // Missing on every check (each second someone's in the room) for ten seconds running.
            if (l.missingSince < 0 || now - l.lastMiss > 40) l.missingSince = now;
            l.lastMiss = now;
            if (now - l.missingSince < 200) return;
        }
        if (l == null) {
            l = new Lair(rx, rz, epoch);
            lairs.put(k, l);
        }
        long seed = Seeds.combine(level.getSeed(), Seeds.combine(Seeds.ofString("department_head/" + sheet.level()), k));
        Vec3 at;
        net.minecraft.world.entity.Mob h;
        if (sheet == BossSheet.ABYSS) {
            // Abyss step 5: the Leviathan isn't in its room: it comes out of the fog at whoever came near its Sump.
            com.jams.relicforge.entity.Leviathan lv = com.jams.relicforge.entity.Leviathan.summon(level, sheet, seed, new int[] {rx, rz, epoch}, player);
            if (lv == null) return;
            h = lv;
            at = lv.position();
        } else {
            at = farSide(level, arena, player);
            h = DepartmentHead.summon(level, at, sheet, seed, arena.clone(), new int[] {rx, rz, epoch}, player);
            if (h == null) return;
        }
        l.boss = h.getUUID();
        l.seen = level.getGameTime();
        l.missingSince = -1;
        l.at(h);
        // S20 A (rf657): in a lair dealt in sight, the doors shut behind them.
        if (sheet != BossSheet.ABYSS && VisibleShifts.dealtLair(level, rx, rz, epoch)) LairDoors.shut(level, l, arena, player, h);
        setDirty();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < 64 * 64) {
                p.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.wake." + sheet.level()).withStyle(ChatFormatting.GOLD), true);
            }
        }
    }

    /** Whether the chunks within two of {@code at}'s are loaded, their creatures too. */
    private static boolean loadedRound(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at)) return false;
        int cx = at.getX() >> 4, cz = at.getZ() >> 4;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) if (!level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(cx + dx, cz + dz))) return false;
        return true;
    }

    /** A spot on the floor across the arena from where they came in: two blocks of air over something solid. */
    private static Vec3 farSide(ServerLevel level, int[] a, ServerPlayer player) {
        double cx = (a[0] + a[3] + 1) / 2.0, cz = (a[2] + a[5] + 1) / 2.0;
        double dx = cx - player.getX(), dz = cz - player.getZ();
        double len = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        double w = a[3] - a[0] + 1, d = a[5] - a[2] + 1;
        for (double t : new double[] {0.6, 0.45, 0.3, 0.15, 0}) {
            double x = cx + dx / len * w * t * 0.5, z = cz + dz / len * d * t * 0.5;
            for (int y = a[1] + 1; y < a[4] - 1; y++) {
                BlockPos p = BlockPos.containing(x, y, z);
                if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                        && level.getBlockState(p.below()).isSolidRender(level, p.below())) return new Vec3(p.getX() + 0.5, y, p.getZ() + 0.5);
            }
        }
        return new Vec3(cx, a[1] + 1, cz);
    }

    // --- rf293: test commands (/relicforge backrooms lair) ------------------------------------------

    /** A lair found by {@link #nearest}: its region and epoch, its arena box, and whether it's closed. */
    public record Found(int rx, int rz, int epoch, int[] arena, boolean closed) {}

    /**
     * The nearest lair open at its region's current epoch, searching out ring by ring up to {@code rings} regions from
     * (x, z): arenas only ({@code LevelPlan.lairArena}), nothing drawn. Null if none, or the level has no boss.
     */
    @Nullable
    public static Found nearest(ServerLevel level, int x, int z, int rings) {
        BossLairs d = get(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (d == null || plan == null) return null;
        Epochs epochs = BackroomsLevels.epochs(plan.id());
        int rx0 = plan.regionOf(x), rz0 = plan.regionOf(z);
        for (int r = 0; r <= rings; r++) {
            Found best = null;
            double bestD = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int rx = rx0 + dx, rz = rz0 + dz, ep = epochs.epoch(rx, rz);
                    int[] a = d.arena(plan, rx, rz, ep);
                    if (a == null) continue;
                    double ox = (a[0] + a[3]) / 2.0 - x, oz = (a[2] + a[5]) / 2.0 - z;
                    if (ox * ox + oz * oz >= bestD) continue;
                    bestD = ox * ox + oz * oz;
                    Lair l = d.lairs.get(key(rx, rz, ep));
                    best = new Found(rx, rz, ep, a.clone(), l != null && l.closed);
                }
            if (best != null) return best;
        }
        return null;
    }

    /**
     * Somewhere to stand just over an arena's threshold on the side nearest (x, z): two dry blocks of air over something
     * solid, two blocks in from the wall; the arena's middle if none is found close by.
     */
    public static Vec3 threshold(ServerLevel level, int[] a, double x, double z) {
        int px = (int) Math.floor(Math.max(a[0] + 2, Math.min(a[3] - 2, x)));
        int pz = (int) Math.floor(Math.max(a[2] + 2, Math.min(a[5] - 2, z)));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int r = 0; r <= 6; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int bx = px + dx, bz = pz + dz;
                    if (bx <= a[0] || bx >= a[3] || bz <= a[2] || bz >= a[5]) continue;
                    for (int y = a[1] + 1; y < a[4]; y++) {
                        if (open(level, p.set(bx, y, bz)) && open(level, p.set(bx, y + 1, bz))
                                && level.getBlockState(p.set(bx, y - 1, bz)).isFaceSturdy(level, p, net.minecraft.core.Direction.UP)) {
                            return new Vec3(bx + 0.5, y, bz + 0.5);
                        }
                    }
                }
        return new Vec3((a[0] + a[3] + 1) / 2.0, a[1] + 1, (a[2] + a[5] + 1) / 2.0);
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        net.minecraft.world.level.block.state.BlockState s = level.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }

    /**
     * Wakes the lair {@code player} stands in for them whatever their game mode (the threshold only wakes it for
     * survival and adventure players), by the threshold's own path. A line saying what happened.
     */
    public static String wake(ServerLevel level, ServerPlayer player) {
        BossLairs d = get(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        BossSheet sheet = plan == null ? null : BossSheet.of(plan.id());
        if (d == null || sheet == null) return "This level has no Department Head";
        int rx = plan.regionOf(player.getBlockX()), rz = plan.regionOf(player.getBlockZ());
        int epoch = BackroomsLevels.epochs(plan.id()).epoch(rx, rz);
        int[] a = d.arena(plan, rx, rz, epoch);
        if (!over(a, player)) return "You're not over a lair's threshold (/relicforge backrooms lair takes you to one)";
        Lair l = d.lairs.get(key(rx, rz, epoch));
        if (l != null && l.closed) return "This lair is closed (its boss died): /relicforge backrooms lair reopen";
        if (level.getDifficulty() == Difficulty.PEACEFUL) return "Not on Peaceful (a Department Head can't rise)";
        d.enter(level, sheet, a, rx, rz, epoch, player);
        l = d.lairs.get(key(rx, rz, epoch));
        if (l != null && l.boss != null && level.getEntity(l.boss) instanceof net.minecraft.world.entity.Mob h && h instanceof LairBoss b) {
            return "Awake: " + b.title().getString() + " at " + h.blockPosition().toShortString()
                    + (player.isCreative() ? " (it won't fight you in creative: /gamemode survival)" : "");
        }
        return "Its boss is about but not loaded, or missing (it comes again after 10 s missing): try again";
    }

    /** Opens every closed lair in the level again (their bosses can be fought again without a shuffle); how many. */
    public static int reopen(ServerLevel level) {
        BossLairs d = get(level);
        if (d == null) return 0;
        int n = (int) d.lairs.values().stream().filter(l -> l.closed).count();
        if (d.lairs.values().removeIf(l -> l.closed)) d.setDirty();
        return n;
    }

    // --- its boss ---------------------------------------------------------------------------------

    /**
     * The boss checking in (every second): its lair knows it still lives. False if it's a spare: its lair closed (its
     * twin died), or another boss of the lair is alive and about. It should go then (one lair, one boss).
     */
    public static boolean seen(ServerLevel level, int[] lair, net.minecraft.world.entity.Mob h) {
        BossLairs d = get(level);
        if (d == null) return true;
        Lair l = d.lairs.get(key(lair[0], lair[1], lair[2]));
        if (l == null) return true;
        if (l.closed) return false;
        if (l.boss != null && !h.getUUID().equals(l.boss)) {
            if (level.getEntity(l.boss) instanceof net.minecraft.world.entity.Mob o && o instanceof LairBoss && o.isAlive()) return false;
            d.setDirty();
        }
        l.boss = h.getUUID();
        l.seen = level.getGameTime();
        if (l.at(h)) d.setDirty();
        return true;
    }

    /** Its boss leaving the loaded world (its chunk unloading): where it was put away, exactly, for the next entry to look. */
    public static void left(ServerLevel level, int[] lair, net.minecraft.world.entity.Mob h) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.get(key(lair[0], lair[1], lair[2]));
        if (l == null || l.closed || !h.getUUID().equals(l.boss)) return;
        l.at(h);
        d.setDirty();
    }

    /** Its boss was taken away without dying: the lair is open again, for the next one to come up in. */
    public static void gone(ServerLevel level, int[] lair, UUID boss) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.get(key(lair[0], lair[1], lair[2]));
        if (l == null || l.closed || !boss.equals(l.boss)) return;
        l.boss = null;
        LairDoors.open(level, l);
        d.setDirty();
    }

    /** Its boss died: closed for refurbishment. */
    public static void closed(ServerLevel level, int[] lair) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.computeIfAbsent(key(lair[0], lair[1], lair[2]), k -> new Lair(lair[0], lair[1], lair[2]));
        l.closed = true;
        l.boss = null;
        LairDoors.open(level, l);
        d.setDirty();
        VisibleShifts.foldAway(level, lair[0], lair[1], lair[2]); // secrets step 2: folds away in sight once left
    }

    /**
     * Polish package 10: a Department Head has fallen. Everyone in its room (or near it) hears the department close, a
     * chime and the lights powering down, each at their own ear, and reads it: "... is closed for refurbishment."
     */
    public static <T extends net.minecraft.world.entity.Mob & LairBoss> void defeated(ServerLevel level, T h) {
        Component line = Component.translatable("message.relicforge.backrooms.boss.defeated", h.title()).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !h.inRoom(p, 8) && p.distanceToSqr(h) > 48 * 48) continue;
            p.playNotifySound(com.jams.relicforge.registry.ModSounds.HEAD_DEFEAT.get(), net.minecraft.sounds.SoundSource.HOSTILE, 1.0f, 1.0f);
            p.playNotifySound(com.jams.relicforge.registry.ModSounds.HEAD_DEFEAT_LAYER.get(), net.minecraft.sounds.SoundSource.HOSTILE, 0.9f, 1.0f);
            p.displayClientMessage(line, true);
        }
    }

    /** S20 (rf657): the lair {@code lair} of a boss: null if none is kept. */
    @Nullable
    static Lair lair(ServerLevel level, int[] lair) {
        BossLairs d = get(level);
        return d == null || lair == null ? null : d.lairs.get(key(lair[0], lair[1], lair[2]));
    }

    /** S20: its boss's first stage is down: the staff exit opens. */
    public static void staged(ServerLevel level, int[] lair, net.minecraft.world.entity.Mob h, int stage) {
        Lair l = lair(level, lair);
        if (l == null || stage < 1 || l.exit || l.shut.length == 0) return;
        LairDoors.exit(level, l, h);
        get(level).setDirty();
    }

    /** S20: the fight reset (everyone fell or left): the doors open again. */
    public static void reset(ServerLevel level, int[] lair) {
        Lair l = lair(level, lair);
        if (l == null || l.shut.length == 0) return;
        LairDoors.open(level, l);
        get(level).setDirty();
    }

    /** Whether a living boss's lair is in the box (a region of the level): if so, it holds still. */
    public static boolean pins(ServerLevel level, int x0, int z0, int x1, int z1) {
        BossLairs d = get(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (d == null || plan == null) return false;
        int span = plan.span();
        for (Lair l : d.lairs.values()) {
            if (l.closed || l.boss == null) continue;
            int lx = l.rx * span, lz = l.rz * span;
            if (lx <= x1 && lx + span - 1 >= x0 && lz <= z1 && lz + span - 1 >= z0) return true;
        }
        return false;
    }

    // --- saving -----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Lair l : lairs.values()) {
            CompoundTag t = new CompoundTag();
            t.putInt("RX", l.rx);
            t.putInt("RZ", l.rz);
            t.putInt("Epoch", l.epoch);
            if (l.boss != null) t.putUUID("Boss", l.boss);
            if (l.boss != null && l.lastPos != Long.MIN_VALUE) t.putLong("LastPos", l.lastPos);
            t.putBoolean("Closed", l.closed);
            if (l.shut.length > 0) t.putLongArray("Shut", l.shut);
            t.putBoolean("Exit", l.exit);
            list.add(t);
        }
        tag.put("Lairs", list);
        return tag;
    }

    static BossLairs load(CompoundTag tag) {
        BossLairs d = new BossLairs();
        for (Tag t : tag.getList("Lairs", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Lair l = new Lair(c.getInt("RX"), c.getInt("RZ"), c.getInt("Epoch"));
            if (c.hasUUID("Boss")) l.boss = c.getUUID("Boss");
            if (c.contains("LastPos", Tag.TAG_LONG)) l.lastPos = c.getLong("LastPos");
            l.closed = c.getBoolean("Closed");
            l.shut = c.getLongArray("Shut");
            l.exit = c.getBoolean("Exit");
            d.lairs.put(key(l.rx, l.rz, l.epoch), l);
        }
        return d;
    }
}
