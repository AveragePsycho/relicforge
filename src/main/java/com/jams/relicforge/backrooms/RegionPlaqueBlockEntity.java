package com.jams.relicforge.backrooms;

import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.RegionCodes;
import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A region plaque's state: the wall it stands in for, and the codes of the two regions its faces look into (packed,
 * {@link RegionCodes#pack}). The server checks the codes every second and sends them on when a region has moved on; the
 * client notes when each face last changed, for the flaps' clatter.
 */
public class RegionPlaqueBlockEntity extends BlockEntity {
    static final int CHECK = 20;

    private BlockState look = Blocks.AIR.defaultBlockState();
    /** The codes on the face toward lower x (or z) and the one toward higher; -1 before the first check. */
    private int low = -1, high = -1;
    /** Client: game time each face's code last changed (for the flip), and the code before it. */
    public long lowFlipped = Long.MIN_VALUE, highFlipped = Long.MIN_VALUE;
    public int lowBefore = -1, highBefore = -1;

    public RegionPlaqueBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.REGION_PLAQUE.get(), pos, state);
    }

    public BlockState look() {
        return look;
    }

    public void setLook(BlockState look) {
        this.look = look;
        setChanged();
    }

    /** The code on the face toward {@code side} (negative: lower x or z). */
    public int code(boolean lowSide) {
        return lowSide ? low : high;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RegionPlaqueBlockEntity be) {
        if (level.getGameTime() % CHECK != (pos.asLong() & 0xF) || !(level instanceof ServerLevel server)) return;
        BackroomsLevels.Def d = BackroomsLevels.of(server);
        LevelPlan plan = BackroomsLevels.plan(server);
        if (d == null || plan == null) return;
        boolean alongX = state.getValue(RegionPlaqueBlock.AXIS) == Direction.Axis.X;
        int lowX = alongX ? pos.getX() - 1 : pos.getX(), lowZ = alongX ? pos.getZ() : pos.getZ() - 1;
        int lo = code(server, d, plan, lowX, lowZ), hi = code(server, d, plan, pos.getX(), pos.getZ());
        if (lo != be.low || hi != be.high) {
            be.low = lo;
            be.high = hi;
            be.setChanged();
            server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
        }
        witness(server, pos, alongX, be, d);
    }

    /** Within this many blocks, looking at a plaque puts its code in your Casebook (secrets step 3). */
    static final double READ = 7;

    /** Anyone near looking straight at a face gets that face's code as a card: the code they read, nothing more. */
    private static void witness(ServerLevel level, BlockPos pos, boolean alongX, RegionPlaqueBlockEntity be, BackroomsLevels.Def d) {
        net.minecraft.world.phys.Vec3 c = net.minecraft.world.phys.Vec3.atCenterOf(pos);
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(c) > READ * READ) continue;
            net.minecraft.world.phys.Vec3 to = c.subtract(p.getEyePosition()).normalize();
            if (p.getLookAngle().dot(to) < 0.97) continue;
            boolean lowSide = alongX ? p.getX() < pos.getX() + 0.5 : p.getZ() < pos.getZ() + 0.5;
            int code = be.code(!lowSide);   // a face names the room through the doorway (RegionPlaqueRenderer)
            if (code < 0) continue;
            com.jams.relicforge.secret.Casebook.witness(p, new com.jams.relicforge.core.secret.Evidence(
                    com.jams.relicforge.core.secret.Evidence.Kind.SIGN, -1, com.jams.relicforge.secret.WorldSecrets.of(level.getServer()).roll(),
                    RegionCodes.unpack(code), "plaque:" + d.id(), true, ""));
        }
    }

    /** The code of the region holding (x, z), packed. */
    static int code(ServerLevel level, BackroomsLevels.Def d, LevelPlan plan, int x, int z) {
        int rx = plan.regionOf(x), rz = plan.regionOf(z);
        int epoch = BackroomsShuffle.epochs(d.id()).epoch(rx, rz);
        return RegionCodes.pack(RegionCodes.code(com.jams.relicforge.secret.WorldSecrets.seed(level.getServer()), d.id(), rx, rz, epoch));
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Look", NbtUtils.writeBlockState(look));
        tag.putInt("Low", low);
        tag.putInt("High", high);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Look")) {
            var blocks = level != null ? level.holderLookup(Registries.BLOCK)
                    : net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
            look = NbtUtils.readBlockState(blocks, tag.getCompound("Look"));
        }
        int lo = tag.contains("Low") ? tag.getInt("Low") : -1, hi = tag.contains("High") ? tag.getInt("High") : -1;
        if (level != null && level.isClientSide) {
            long now = level.getGameTime();
            if (low != -1 && lo != low) { lowBefore = low; lowFlipped = now; }
            if (high != -1 && hi != high) { highBefore = high; highFlipped = now; }
        }
        low = lo;
        high = hi;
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
