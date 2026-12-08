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
public class ManaBrazierBlockEntity extends BlockEntity implements ManaSink, com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation {
    /** What a Brazier heats when it stands under it: Create's Basin and fluid tanks (boilers), by default. */
    public static final TagKey<Block> HEATS = TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
            new ResourceLocation("relicforge", "brazier_heats"));

    private double charge;
    /** The charge clients last saw (for the Goggles readout), in twentieths. */
    private int shown = -1;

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
        sync();
        HeatLevel want = heat == 2 ? HeatLevel.SEETHING : heat == 1 ? HeatLevel.KINDLED : HeatLevel.NONE;
        if (state.getValue(BlazeBurnerBlock.HEAT_LEVEL) != want)
            sl.setBlock(worldPosition, state.setValue(BlazeBurnerBlock.HEAT_LEVEL, want), Block.UPDATE_ALL);
    }

    /** Tells clients the charge when it has moved a twentieth of the cap. */
    private void sync() {
        int now = (int) Math.floor(charge / BrazierRules.CAP * 20);
        if (now == shown || level == null) return;
        shown = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putDouble("Mana", charge);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
        BlockState state = getBlockState();
        HeatLevel heat = state.getValue(BlazeBurnerBlock.HEAT_LEVEL);
        boolean fierce = state.getValue(ManaBrazierBlock.FIERCE);
        Goggles.header(tooltip, "relicforge.goggles.brazier");
        String word = heat == HeatLevel.SEETHING ? "seething" : heat.isAtLeast(HeatLevel.FADING) ? "kindled" : fierce ? "cold_seething" : "cold";
        Goggles.line(tooltip, 1, net.minecraft.network.chat.Component.translatable("relicforge.goggles.heat." + word)
                .withStyle(heat.isAtLeast(HeatLevel.FADING) ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.DARK_GRAY));
        if (heat.isAtLeast(HeatLevel.FADING)) Goggles.rate(tooltip, BrazierRules.bill(heat == HeatLevel.SEETHING, 1));
        Goggles.line(tooltip, 1, net.minecraft.network.chat.Component.translatable("relicforge.goggles.holds", Goggles.number(charge), Goggles.number(BrazierRules.CAP))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        return true;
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
