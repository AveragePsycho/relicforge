package com.jams.relicforge.compat.create;

import com.jams.relicforge.core.rune.works.BrazierRules;
import com.jams.relicforge.rune.ManaSink;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** A Mana Brazier's charge and its once-a-second burn. */
public class ManaBrazierBlockEntity extends BlockEntity implements ManaSink {
    /** What a Brazier heats when it stands under it: Create's Basin and fluid tanks (boilers), by default. */
    public static final TagKey<Block> HEATS = TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
            new ResourceLocation("relicforge", "brazier_heats"));

    private double charge;

    public ManaBrazierBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    void serverTick() {
        if (!(level instanceof ServerLevel sl) || sl.getGameTime() % 20 != Math.floorMod(worldPosition.asLong(), 20)) return;
        BlockState state = getBlockState();
        boolean fierce = state.getValue(ManaBrazierBlock.FIERCE);
        boolean heating = sl.getBlockState(worldPosition.above()).is(HEATS);
        double bill = BrazierRules.bill(fierce, 1);
        int heat = BrazierRules.heat(fierce, heating, charge, bill);
        if (heat > 0) {
            charge -= bill;
            setChanged();
            if (sl.random.nextInt(3) == 0)
                sl.sendParticles(heat == 2 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME, worldPosition.getX() + 0.5,
                        worldPosition.getY() + 0.95, worldPosition.getZ() + 0.5, 1, 0.25, 0.02, 0.25, 0.005);
        }
        HeatLevel want = heat == 2 ? HeatLevel.SEETHING : heat == 1 ? HeatLevel.KINDLED : HeatLevel.NONE;
        if (state.getValue(BlazeBurnerBlock.HEAT_LEVEL) != want)
            sl.setBlock(worldPosition, state.setValue(BlazeBurnerBlock.HEAT_LEVEL, want), Block.UPDATE_ALL);
    }

    @Override
    public double manaCharge() {
        return charge;
    }

    @Override
    public double manaCap() {
        return BrazierRules.CAP;
    }

    @Override
    public void manaCharge(double charge) {
        this.charge = Math.max(0, Math.min(BrazierRules.CAP, charge));
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putDouble("Mana", charge);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        charge = tag.getDouble("Mana");
    }
}
