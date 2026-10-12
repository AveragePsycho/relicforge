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

        Lair(int rx, int rz, int epoch) {
            this.rx = rx;
            this.rz = rz;
            this.epoch = epoch;
        }

        /** Notes where its boss stands; whether that's a new chunk (worth saving). */
        boolean at(DepartmentHead h) {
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
        if (level.getGameTime() % 1200 == 0 && d.lairs.values().removeIf(l -> epochs.epoch(l.rx, l.rz) > l.epoch)) d.setDirty();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative() || level.getDifficulty() == Difficulty.PEACEFUL) continue;
            int rx = plan.regionOf(player.getBlockX()), rz = plan.regionOf(player.getBlockZ());
            int epoch = epochs.epoch(rx, rz);
            int[] a = d.arena(plan, rx, rz, epoch);
            // Over the threshold: a step into the arena, not in its doorway.
            if (a == null || player.getBlockX() <= a[0] || player.getBlockX() >= a[3] || player.getBlockZ() <= a[2]
                    || player.getBlockZ() >= a[5] || player.getBlockY() < a[1] || player.getBlockY() > a[4]) continue;
            d.enter(level, sheet, a, rx, rz, epoch, player);
        }
    }

    private void enter(ServerLevel level, BossSheet sheet, int[] arena, int rx, int rz, int epoch, ServerPlayer player) {
        long k = key(rx, rz, epoch);
        Lair l = lairs.get(k);
        if (l != null && l.closed) return;
        if (l != null && l.boss != null) {
            // It lives: if it's here, it's already coming. If it's gone (lost, or its chunk never saved it), it comes again,
            // but only once it has been missing for a while on end: entities load after the blocks do.
            if (level.getEntity(l.boss) instanceof DepartmentHead h && h.isAlive()) {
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
            if (l.lastPos != Long.MIN_VALUE) {
                BlockPos last = BlockPos.of(l.lastPos);
                if (!level.isLoaded(last) || !level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(last))) {
                    l.missingSince = -1;
                    return;
                }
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
        Vec3 at = farSide(level, arena, player);
        long seed = Seeds.combine(level.getSeed(), Seeds.combine(Seeds.ofString("department_head/" + sheet.level()), k));
        DepartmentHead h = DepartmentHead.summon(level, at, sheet, seed, arena.clone(), new int[] {rx, rz, epoch}, player);
        if (h == null) return;
        l.boss = h.getUUID();
        l.seen = level.getGameTime();
        l.missingSince = -1;
        l.at(h);
        setDirty();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < 64 * 64) {
                p.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.wake." + sheet.level()).withStyle(ChatFormatting.GOLD), true);
            }
        }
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

    // --- its boss ---------------------------------------------------------------------------------

    /** The boss checking in (every second): its lair knows it still lives. */
    public static void seen(ServerLevel level, int[] lair, DepartmentHead h) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.get(key(lair[0], lair[1], lair[2]));
        if (l == null || l.closed) return;
        if (!h.getUUID().equals(l.boss)) d.setDirty();
        l.boss = h.getUUID();
        l.seen = level.getGameTime();
        if (l.at(h)) d.setDirty();
    }

    /** Its boss was taken away without dying: the lair is open again, for the next one to come up in. */
    public static void gone(ServerLevel level, int[] lair, UUID boss) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.get(key(lair[0], lair[1], lair[2]));
        if (l == null || l.closed || !boss.equals(l.boss)) return;
        l.boss = null;
        d.setDirty();
    }

    /** Its boss died: closed for refurbishment. */
    public static void closed(ServerLevel level, int[] lair) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.computeIfAbsent(key(lair[0], lair[1], lair[2]), k -> new Lair(lair[0], lair[1], lair[2]));
        l.closed = true;
        l.boss = null;
        d.setDirty();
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
            d.lairs.put(key(l.rx, l.rz, l.epoch), l);
        }
        return d;
    }
}
