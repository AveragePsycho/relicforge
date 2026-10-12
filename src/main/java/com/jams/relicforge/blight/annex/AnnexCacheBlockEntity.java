package com.jams.relicforge.blight.annex;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What a death cache holds: a fallen player's own things (never their haul), and whose they were. */
public class AnnexCacheBlockEntity extends BlockEntity {
    private final List<ItemStack> items = new ArrayList<>();
    private String owner = "";
    private UUID ownerId = new UUID(0, 0);

    public AnnexCacheBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ANNEX_CACHE.get(), pos, state);
    }

    void fill(List<ItemStack> things, String owner, UUID ownerId) {
        items.clear();
        for (ItemStack s : things) if (!s.isEmpty()) items.add(s.copy());
        this.owner = owner;
        this.ownerId = ownerId;
        setChanged();
    }

    /** Empties the cache: what was in it. */
    List<ItemStack> take() {
        List<ItemStack> out = new ArrayList<>(items);
        items.clear();
        setChanged();
        return out;
    }

    String owner() {
        return owner;
    }

    UUID ownerId() {
        return ownerId;
    }

    @Override
    protected void saveAdditional(CompoundTag t) {
        super.saveAdditional(t);
        ListTag l = new ListTag();
        for (ItemStack s : items) l.add(s.save(new CompoundTag()));
        t.put("Items", l);
        t.putString("Owner", owner);
        t.putUUID("OwnerId", ownerId);
    }

    @Override
    public void load(CompoundTag t) {
        super.load(t);
        items.clear();
        for (Tag s : t.getList("Items", Tag.TAG_COMPOUND)) {
            ItemStack stack = ItemStack.of((CompoundTag) s);
            if (!stack.isEmpty()) items.add(stack);
        }
        owner = t.getString("Owner");
        if (t.hasUUID("OwnerId")) ownerId = t.getUUID("OwnerId");
    }
}
