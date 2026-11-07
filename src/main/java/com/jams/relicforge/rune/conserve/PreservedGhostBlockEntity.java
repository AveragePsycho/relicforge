package com.jams.relicforge.rune.conserve;

import com.jams.relicforge.core.rune.works.ConservatorRules;
import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/** What a ghost was (its block and block entity), whether players had placed it, and when it regrows; saved. */
public class PreservedGhostBlockEntity extends BlockEntity {
    private BlockState original = Blocks.STONE.defaultBlockState();
    @Nullable
    private CompoundTag entity;
    private long at;
    private boolean placed;

    public PreservedGhostBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PRESERVED_GHOST.get(), pos, state);
    }

    public void setup(BlockState original, @Nullable CompoundTag entity, long at, boolean placed) {
        this.original = original;
        this.entity = entity;
        this.at = at;
        this.placed = placed;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public BlockState original() {
        return original;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PreservedGhostBlockEntity g) {
        if (level.getGameTime() >= g.at) g.regrow((ServerLevel) level);
    }

    /** Grows back: whatever stands in it is put out through its nearest face first. */
    void regrow(ServerLevel level) {
        BlockPos pos = worldPosition;
        AABB box = new AABB(pos);
        for (Entity e : level.getEntities((Entity) null, box, e -> !e.isSpectator() && !e.noPhysics)) {
            if (!e.getBoundingBox().intersects(box) || e.isPassenger()) continue;
            int[] d = ConservatorRules.pushOut(e.getX() - (pos.getX() + 0.5), e.getY() + e.getBbHeight() / 2 - (pos.getY() + 0.5),
                    e.getZ() - (pos.getZ() + 0.5));
            double half = e.getBbWidth() / 2 + 0.01;
            double x = d[0] == 0 ? e.getX() : pos.getX() + 0.5 + d[0] * (0.5 + half);
            double z = d[2] == 0 ? e.getZ() : pos.getZ() + 0.5 + d[2] * (0.5 + half);
            double y = d[1] > 0 ? pos.getY() + 1.0 : d[1] < 0 ? pos.getY() - e.getBbHeight() - 0.01 : e.getY();
            e.teleportTo(x, y, z);
            e.fallDistance = 0;
        }
        level.setBlock(pos, original, Block.UPDATE_ALL);
        if (entity != null) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null) {
                be.load(entity.copy());
                be.setChanged();
                level.sendBlockUpdated(pos, original, original, Block.UPDATE_CLIENTS);
            }
        }
        if (placed) com.jams.relicforge.realm.PlacedBlocks.get(level).mark(pos);
        level.playSound(null, pos, original.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6f, 0.75f);
        level.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.35, 0.35, 0.35, 0.6);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Original", NbtUtils.writeBlockState(original));
        if (entity != null) tag.put("Entity", entity);
        tag.putLong("At", at);
        tag.putBoolean("Placed", placed);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        var blocks = level != null ? level.holderLookup(Registries.BLOCK) : net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        original = NbtUtils.readBlockState(blocks, tag.getCompound("Original"));
        if (original.isAir()) original = Blocks.STONE.defaultBlockState();
        entity = tag.contains("Entity") ? tag.getCompound("Entity") : null;
        at = tag.getLong("At");
        placed = tag.getBoolean("Placed");
    }

    /** Clients only need what to draw. */
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.put("Original", NbtUtils.writeBlockState(original));
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
