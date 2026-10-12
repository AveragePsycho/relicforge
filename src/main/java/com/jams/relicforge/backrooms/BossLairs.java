package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.pieces.UnfinishedRoom;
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
 * Department Heads' lairs (rf278, backrooms/bosses/backrooms-bosses-design.md section 2). A lair is the Unfinished
 * Room {@link BackroomsLayout#lair} puts in a region at some epochs. Its boss isn't there until someone crosses the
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
        /** When the first entry found its boss missing (not saved), or -1 while it's been found. */
        long missingSince = -1, lastMiss;
        boolean closed;

        Lair(int rx, int rz, int epoch) {
            this.rx = rx;
            this.rz = rz;
            this.epoch = epoch;
        }
    }

    private final Map<Long, Lair> lairs = new HashMap<>();

    static long key(int rx, int rz, int epoch) {
        return Seeds.combine(Seeds.combine(rx, rz), epoch);
    }

    @Nullable
    static BossLairs get(ServerLevel level) {
        if (!Backrooms.lobby(level)) return null;
        return level.getDataStorage().computeIfAbsent(BossLairs::load, BossLairs::new, NAME);
    }

    // --- the threshold ---------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.lobby(level)) return;
        if (level.getGameTime() % 20 != 0) return;
        BackroomsLayout layout = Backrooms.layout();
        BossLairs d = get(level);
        if (layout == null || d == null) return;
        Epochs epochs = BackroomsLevels.epochs(BackroomsLevels.LOBBY.id());
        if (level.getGameTime() % 1200 == 0 && d.lairs.values().removeIf(l -> epochs.epoch(l.rx, l.rz) > l.epoch)) d.setDirty();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative() || level.getDifficulty() == Difficulty.PEACEFUL) continue;
            int floor = BackroomsLayout.floorOf(player.getBlockY());
            if (floor < 0 || floor >= BackroomsLayout.FLOORS) continue;
            BackroomsLayout.Placed pl = layout.sampler(floor, epochs).pieceAt(player.getBlockX(), player.getBlockZ());
            if (pl == null || !(pl.piece() instanceof UnfinishedRoom)) continue;
            Piece.Ctx c = pl.ctx();
            // Over the threshold: a step into the room, not in the doorway.
            if (player.getBlockX() <= c.ix0 || player.getBlockX() >= c.ix1 || player.getBlockZ() <= c.iz0 || player.getBlockZ() >= c.iz1) continue;
            int rx = layout.regionOf(player.getBlockX()), rz = layout.regionOf(player.getBlockZ());
            d.enter(level, layout, pl, rx, rz, epochs.epoch(rx, rz), player);
        }
    }

    private void enter(ServerLevel level, BackroomsLayout layout, BackroomsLayout.Placed pl, int rx, int rz, int epoch, ServerPlayer player) {
        long k = key(rx, rz, epoch);
        Lair l = lairs.get(k);
        if (l != null && l.closed) return;
        if (l != null && l.boss != null) {
            // It lives: if it's here, it's already coming. If it's gone (lost, or its chunk never saved it), it comes again,
            // but only once it has been missing for a while on end: entities load after the blocks do.
            if (level.getEntity(l.boss) instanceof DepartmentHead h && h.isAlive()) {
                l.missingSince = -1;
                if (h.getTarget() == null) h.setTarget(player);
                return;
            }
            long now = level.getGameTime();
            if (now - l.seen < 40) {   // it checked in a moment ago: it's about, out of reach of getEntity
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
        Piece.Ctx c = pl.ctx();
        int[] arena = {c.ix0, c.base(0), c.iz0, c.ix1, c.top() - 1, c.iz1};
        Vec3 at = farSide(level, c, player);
        long seed = Seeds.combine(level.getSeed(), Seeds.combine(Seeds.ofString("department_head"), k));
        DepartmentHead h = DepartmentHead.summon(level, at, BossSheet.LOBBY, seed, arena, new int[] {rx, rz, epoch}, player);
        if (h == null) return;
        l.boss = h.getUUID();
        l.seen = level.getGameTime();
        l.missingSince = -1;
        setDirty();
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < 48 * 48) {
                p.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.wake").withStyle(ChatFormatting.GOLD), true);
            }
        }
    }

    /** A spot on the floor across the room from where they came in. */
    private static Vec3 farSide(ServerLevel level, Piece.Ctx c, ServerPlayer player) {
        double cx = (c.ix0 + c.ix1 + 1) / 2.0, cz = (c.iz0 + c.iz1 + 1) / 2.0;
        double dx = cx - player.getX(), dz = cz - player.getZ();
        double len = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        int y = c.base(0) + 1;
        for (double t : new double[] {0.6, 0.4, 0.2, 0}) {
            double x = cx + dx / len * c.width * t * 0.5, z = cz + dz / len * c.depth * t * 0.5;
            BlockPos p = BlockPos.containing(x, y, z);
            if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) return new Vec3(p.getX() + 0.5, y, p.getZ() + 0.5);
        }
        return new Vec3(cx, y, cz);
    }

    // --- its boss ---------------------------------------------------------------------------------

    /** The boss checking in (every second): its lair knows it still lives. */
    public static void seen(ServerLevel level, int[] lair, DepartmentHead h) {
        BossLairs d = get(level);
        if (d == null) return;
        Lair l = d.lairs.get(key(lair[0], lair[1], lair[2]));
        if (l == null || l.closed) return;
        l.boss = h.getUUID();
        l.seen = level.getGameTime();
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
        BackroomsLayout layout = Backrooms.layout();
        if (d == null || layout == null) return false;
        int span = layout.span();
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
            l.closed = c.getBoolean("Closed");
            d.lairs.put(key(l.rx, l.rz, l.epoch), l);
        }
        return d;
    }
}
