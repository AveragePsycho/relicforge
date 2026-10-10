package com.jams.relicforge.blight.block;

import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.entity.BlightHegemon;
import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A Model's block entity (rf230): the genome of the Hegemon it shows, drawn turning by the client's ModelRenderer. */
public class HegemonModelBlockEntity extends BlockEntity {
    private CompoundTag genome = new CompoundTag();
    private HegemonGenome parsed;

    public HegemonModelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HEGEMON_MODEL.get(), pos, state);
    }

    public HegemonGenome genome() {
        if (parsed == null && !genome.isEmpty()) parsed = BlightHegemon.read(genome);
        return parsed;
    }

    public CompoundTag genomeTag() {
        return genome;
    }

    public void setGenome(CompoundTag t) {
        genome = t == null ? new CompoundTag() : t.copy();
        parsed = null;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Genome", genome);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        genome = tag.getCompound("Genome");
        parsed = null;
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
