package com.jams.relicforge.compat.create;

import com.jams.relicforge.core.rune.works.GovernorRules;
import com.jams.relicforge.rune.Governors;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A Governor Shaft's generator: it turns at the speed its Governor sets each cycle and offers the stress capacity the
 * Governor's size gives. Left undriven (the Governor broken, uncarved or unloaded) it turns back into a plain shaft.
 */
public class GovernorShaftBlockEntity extends GeneratingKineticBlockEntity implements Governors.Shaft {
    /** Ticks without a Governor's cycle before it goes back to being a plain shaft (a cycle is 20). */
    static final int UNDRIVEN = 100;

    private float rpm, perRpm;
    /** For the Goggles readout (sent to clients): Mana spent a second and the keystone's fill. */
    private float manaRate, fill;
    /** Game time its Governor last drove it; -1 until the first tick after loading (so a reload doesn't drop it). */
    private long driven = -1;

    public GovernorShaftBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void initialize() {
        super.initialize();
        if (!hasSource() || Math.abs(getGeneratedSpeed()) > Math.abs(getTheoreticalSpeed())) updateGeneratedRotation();
    }

    @Override
    public float getGeneratedSpeed() {
        return convertToDirection(rpm, getBlockState().getValue(DirectionalKineticBlock.FACING));
    }

    @Override
    public float calculateAddedStressCapacity() {
        lastCapacityProvided = perRpm;
        return perRpm;
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = 0;
        return 0;
    }

    @Override
    public double carried() {
        // An overstressed network moves nothing, so it costs nothing.
        if (isOverStressed()) return 0;
        return GovernorRules.carried(stress, capacity, perRpm * Math.abs(getSpeed()));
    }

    @Override
    public void drive(float rpm, float perRpm) {
        if (level == null) return;
        driven = level.getGameTime();
        if (rpm == this.rpm && perRpm == this.perRpm) return;
        this.rpm = rpm;
        this.perRpm = perRpm;
        setChanged();
        updateGeneratedRotation();
    }

    @Override
    public void report(double manaPerSecond, double fill) {
        float r = (float) manaPerSecond, f = (float) fill;
        boolean show = Math.abs(r - manaRate) > 0.01f || Math.floor(f * 50) != Math.floor(this.fill * 50);
        manaRate = r;
        this.fill = f;
        if (show) sendData();
    }

    @Override
    public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        if (!tooltip.isEmpty()) tooltip.add(net.minecraft.network.chat.Component.empty());
        Goggles.header(tooltip, "relicforge.goggles.governor");
        Goggles.rate(tooltip, manaRate);
        Goggles.line(tooltip, 1, net.minecraft.network.chat.Component.translatable("relicforge.goggles.keystone", Goggles.percent(fill))
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        long now = level.getGameTime();
        if (driven < 0) driven = now;
        else if (now - driven > UNDRIVEN) {
            BlockState plain = CreateKinetics.shaft(getBlockState().getValue(DirectionalKineticBlock.FACING).getAxis());
            if (plain != null) level.setBlockAndUpdate(worldPosition, plain);
        }
    }

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        tag.putFloat("RfRpm", rpm);
        tag.putFloat("RfPerRpm", perRpm);
        tag.putFloat("RfManaRate", manaRate);
        tag.putFloat("RfFill", fill);
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        rpm = tag.getFloat("RfRpm");
        perRpm = tag.getFloat("RfPerRpm");
        manaRate = tag.getFloat("RfManaRate");
        fill = tag.getFloat("RfFill");
    }
}
