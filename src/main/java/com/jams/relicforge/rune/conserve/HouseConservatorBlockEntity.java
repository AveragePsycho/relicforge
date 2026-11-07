package com.jams.relicforge.rune.conserve;

import com.jams.relicforge.core.rune.works.ConservatorRules;
import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rune.Conservators;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * A House Conservator's box (how far it reaches each way from itself), its orders, and whether its Font reached it last
 * time it looked. Kept in its block entity so a structure file carries them into every room built from it.
 */
public class HouseConservatorBlockEntity extends BlockEntity {
    /** It looks for its Font this often (ticks), and its order holds this long past each look. */
    static final int LOOK = 20, HOLD = 50;

    private int hx = ConservatorRules.HOUSE_HALF, hy = ConservatorRules.HOUSE_HALF, hz = ConservatorRules.HOUSE_HALF;
    private int orders = ConservatorRules.HOUSE_DEFAULT;
    private boolean fed;

    public HouseConservatorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HOUSE_CONSERVATOR.get(), pos, state);
    }

    /** The key its order is kept under. */
    public static String key(BlockPos pos) {
        return "house:" + pos.asLong();
    }

    public void set(int hx, int hy, int hz) {
        this.hx = ConservatorRules.houseHalf(hx);
        this.hy = ConservatorRules.houseHalf(hy);
        this.hz = ConservatorRules.houseHalf(hz);
        setChanged();
    }

    public void orders(int orders) {
        this.orders = orders & ConservatorRules.ALL;
        setChanged();
    }

    public int[] half() {
        return new int[] {hx, hy, hz};
    }

    public int orders() {
        return orders;
    }

    public boolean fed() {
        return fed;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HouseConservatorBlockEntity c) {
        if ((level.getGameTime() + pos.asLong()) % LOOK != 0) return;
        ServerLevel sl = (ServerLevel) level;
        boolean now = c.orders != 0 && font(sl, pos);
        if (now) {
            Conservators.house(sl, key(pos), ConservatorRules.box(pos.getX(), pos.getY(), pos.getZ(), c.hx, c.hy, c.hz), c.orders,
                    level.getGameTime() + HOLD);
        } else if (c.fed) {
            Conservators.lift(sl, key(pos));
            level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.2f, 0.6f);
        }
        if (now != c.fed) {
            c.fed = now;
            c.setChanged();
        }
    }

    /** Whether a House Font touches it, or touches a run of House Conduits that does. */
    static boolean font(ServerLevel level, BlockPos from) {
        Deque<BlockPos> open = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        open.add(from);
        seen.add(from);
        while (!open.isEmpty()) {
            BlockPos p = open.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!seen.add(n) || !level.isLoaded(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(ModBlocks.HOUSE_FONT.get())) return true;
                if (s.is(ModBlocks.HOUSE_CONDUIT.get()) && seen.size() <= ConservatorRules.CONDUIT_REACH * 6) open.add(n);
            }
        }
        return false;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putIntArray("Half", new int[] {hx, hy, hz});
        tag.putInt("Orders", orders);
        tag.putBoolean("Fed", fed);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        int[] h = tag.getIntArray("Half");
        if (h.length == 3) {
            hx = ConservatorRules.houseHalf(h[0]);
            hy = ConservatorRules.houseHalf(h[1]);
            hz = ConservatorRules.houseHalf(h[2]);
        }
        if (tag.contains("Orders")) orders = tag.getInt("Orders") & ConservatorRules.ALL;
        fed = tag.getBoolean("Fed");
    }
}
