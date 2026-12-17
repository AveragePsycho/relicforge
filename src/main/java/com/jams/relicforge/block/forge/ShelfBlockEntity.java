package com.jams.relicforge.block.forge;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** rf750: a Shelf by the Casting Forge: three stacks of meltables the kiln is loaded from by hand. */
public class ShelfBlockEntity extends HeldItemsBlockEntity {
    public static final int SLOTS = 3;

    /** Workshop guidance T5: a site shelf still to set out its stranger's job (SitePlans.SITE_JOB in its tags). */
    private boolean siteJob;

    public ShelfBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SHELF.get(), pos, state, SLOTS);
    }

    @Override
    public void load(net.minecraft.nbt.CompoundTag tag) {
        super.load(tag);
        siteJob = tag.contains(com.jams.relicforge.core.site.SitePlans.SITE_JOB);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag) {
        super.saveAdditional(tag);
        if (siteJob) tag.putString(com.jams.relicforge.core.site.SitePlans.SITE_JOB, "1");
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (!siteJob || !(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
        // Set out on the next server tick, once the chunk is fully in the world.
        sl.getServer().execute(() -> {
            if (!siteJob || isRemoved()) return;
            siteJob = false;
            if (get(0).isEmpty()) set(0, com.jams.relicforge.workshop.SiteJobs.make(sl.getRandom()));
            else setChanged();
        });
    }
}
