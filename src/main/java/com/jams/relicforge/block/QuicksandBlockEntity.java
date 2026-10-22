package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.UUID;

/** What a quicksand block was, whose it is, and when it sets again (saved, so a restart doesn't strand it). */
public class QuicksandBlockEntity extends BlockEntity {
    private BlockState original = Blocks.SAND.defaultBlockState();
    private long until, born;
    @Nullable
    private UUID owner;
    private boolean deep;
    /** rf295: cast by a player on a server with PvP off, so other players walk on it as its caster does. */
    private boolean sparesPlayers;

    public QuicksandBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.QUICKSAND.get(), pos, state);
    }

    public void setup(BlockState original, long born, long until, @Nullable UUID owner, boolean deep, boolean sparesPlayers) {
        this.sparesPlayers = sparesPlayers;
        this.original = original;
        this.born = born;
        this.until = until;
        this.owner = owner;
        this.deep = deep;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Cast on again while loose: it stays loose at least until {@code later}. */
    public void extend(long later) {
        if (later > until) {
            until = later;
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide()) {
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.jams.relicforge.client.vfx.Sand.track(this));
        }
    }

    public BlockState original() {
        return original;
    }

    public long born() {
        return born;
    }

    public boolean deep() {
        return deep;
    }

    /**
     * The caster walks on their own quicksand, and (rf295) so does any player the caster may not harm: PvP off on
     * the server, or a team without friendly fire. Asked on both sides, since a player's own client moves them.
     */
    public boolean spares(LivingEntity e) {
        if (owner == null) return false;
        if (owner.equals(e.getUUID())) return true;
        if (!(e instanceof Player victim)) return false;
        if (sparesPlayers) return true;
        Player by = level == null ? null : level.getPlayerByUUID(owner);
        return by != null && !com.jams.relicforge.support.Allies.pvp(by, victim);
    }

    /** Is the block above loose too (so this one is under the surface)? */
    public boolean buried() {
        return level != null && level.getBlockState(worldPosition.above()).is(ModBlocks.QUICKSAND.get());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, QuicksandBlockEntity q) {
        if (level.getGameTime() >= q.until) q.set((ServerLevel) level);
    }

    /**
     * Sets back into the block it was. Whoever is in it is pushed up to the first open space above;
     * with Deep, a creature (never a player) whose head is still under stays where it is: entombed.
     */
    void set(ServerLevel level) {
        BlockPos pos = worldPosition;
        BlockPos top = pos;
        while (level.getBlockState(top.above()).is(ModBlocks.QUICKSAND.get())) top = top.above();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos))) {
            boolean under = e.getEyeY() < top.getY() + 1;
            if (deep && under && !(e instanceof Player)) continue;
            BlockPos up = pos.above();
            while (up.getY() < level.getMaxBuildHeight() && !level.getBlockState(up).is(ModBlocks.QUICKSAND.get())
                    && !level.getBlockState(up).getCollisionShape(level, up).isEmpty()) up = up.above();
            // Above the loose layers too: they set this same tick or soon after.
            while (level.getBlockState(up).is(ModBlocks.QUICKSAND.get())) up = up.above();
            e.teleportTo(e.getX(), up.getY() + 0.01, e.getZ());
            e.fallDistance = 0;
        }
        level.setBlock(pos, original, Block.UPDATE_ALL);
        if (!level.getBlockState(pos.above()).is(ModBlocks.QUICKSAND.get())) {
            level.playSound(null, pos, original.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.5f, 0.7f);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Original", NbtUtils.writeBlockState(original));
        tag.putLong("Until", until);
        tag.putLong("Born", born);
        tag.putBoolean("Deep", deep);
        tag.putBoolean("SparesPlayers", sparesPlayers);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        var blocks = level != null ? level.holderLookup(Registries.BLOCK)
                : net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        original = NbtUtils.readBlockState(blocks, tag.getCompound("Original"));
        if (original.isAir()) original = Blocks.SAND.defaultBlockState();
        until = tag.getLong("Until");
        born = tag.getLong("Born");
        deep = tag.getBoolean("Deep");
        sparesPlayers = tag.getBoolean("SparesPlayers");
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
