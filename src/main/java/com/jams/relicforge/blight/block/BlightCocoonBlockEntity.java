package com.jams.relicforge.blight.block;

import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Who is in the cocoon, which Hive took them, and when they come back out. */
public class BlightCocoonBlockEntity extends BlockEntity {
    private String type = "";
    private long hive, hatch;
    /** Someone's villager, horse or pet (rf231): what it was, to let it out alive, and its Rescue's id. */
    private CompoundTag body;
    private long captive;

    public BlightCocoonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLIGHT_COCOON.get(), pos, state);
    }

    /** Hatches at its next chance (its Hive Lord calls it). */
    public void hatchNow() {
        hatch = 0;
        setChanged();
    }

    /** Hatches at game time {@code at} (a Hold's Larder, woken by a passer-by). */
    public void hatchAt(long at) {
        hatch = at;
        setChanged();
    }

    public void setup(String type, long hive, long hatch) {
        this.type = type;
        this.hive = hive;
        this.hatch = hatch;
        setChanged();
    }

    /** Holds someone's creature for a Rescue: it hatches at {@code hatch} unless it's got out first. */
    public void hold(CompoundTag body, long captive, long hatch) {
        this.body = body;
        this.captive = captive;
        this.hatch = hatch;
        setChanged();
    }

    public CompoundTag body() {
        return body;
    }

    public long captive() {
        return captive;
    }

    public String victim() {
        return type;
    }

    /** It's out (freed or lost): nothing more to let out. */
    public void release() {
        body = null;
        setChanged();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, BlightCocoonBlockEntity be) {
        if (!(level instanceof ServerLevel server) || server.getGameTime() < be.hatch || (server.getGameTime() + pos.asLong()) % 20 != 0) return;
        if (be.body != null) com.jams.relicforge.blight.LedgerQuests.lost(server, be);
        Hives.hatch(server, pos, be.type, be.hive);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putString("Victim", type);
        tag.putLong("Hive", hive);
        tag.putLong("Hatch", hatch);
        if (body != null) {
            tag.put("Body", body);
            tag.putLong("Captive", captive);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        type = tag.getString("Victim");
        hive = tag.getLong("Hive");
        hatch = tag.getLong("Hatch");
        body = tag.contains("Body") ? tag.getCompound("Body") : null;
        captive = tag.getLong("Captive");
    }
}
