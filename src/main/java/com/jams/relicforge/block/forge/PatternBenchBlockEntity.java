package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * rf750: the Pattern Bench, where molds are pressed from clay. It presses every plain artifact mold from the start;
 * patterns it has learned ({@link #learn}) are kept here, on the bench. That is the hook for patterns found in the
 * world (the relic thread's delivery-lean matrices): a found pattern used on the bench teaches it, and the bench can
 * press it from then on ({@link com.jams.relicforge.workshop.Patterns}).
 */
public class PatternBenchBlockEntity extends BlockEntity {
    private final Set<String> learned = new LinkedHashSet<>();

    public PatternBenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PATTERN_BENCH.get(), pos, state);
    }

    /** The patterns this bench has learned, by id ("matrix:projectile", say). */
    public Set<String> learned() {
        return Collections.unmodifiableSet(learned);
    }

    /** Teaches the bench a pattern; false if it knew it already. */
    public boolean learn(String id) {
        if (id == null || id.isEmpty() || !learned.add(id)) return false;
        setChanged();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ListTag l = new ListTag();
        for (String s : learned) l.add(StringTag.valueOf(s));
        tag.put("Learned", l);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        learned.clear();
        ListTag l = tag.getList("Learned", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) learned.add(l.getString(i));
    }
}
