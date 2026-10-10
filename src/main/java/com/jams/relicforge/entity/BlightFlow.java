package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Flows;
import com.jams.relicforge.core.blight.works.Flow;
import com.jams.relicforge.core.blight.works.HivePlan;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * A pulse along a conduit (rf216; part 4, the Works, step 5): a collar of the Hive's light sliding along a Work's
 * conduit cell by cell ({@link Flow}) in the way its matter flows, now and then carrying a block. Its path is synced
 * once, so the client moves it on its own; the server ends it where the pipe is cut (it fizzles there) or at the end.
 * Not saved.
 */
public class BlightFlow extends Entity {
    private static final EntityDataAccessor<CompoundTag> PATH = SynchedEntityData.defineId(BlightFlow.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightFlow.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockState> CARGO = SynchedEntityData.defineId(BlightFlow.class, EntityDataSerializers.BLOCK_STATE);

    private int[] xs = new int[0], ys = new int[0], zs = new int[0];
    private CompoundTag parsed;
    /** The last cell the server has looked at. */
    private int checked = -1;

    public BlightFlow(EntityType<? extends BlightFlow> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(List<BlockPos> path, int colour, BlockState cargo) {
        CompoundTag t = new CompoundTag();
        t.putLongArray("P", path.stream().mapToLong(BlockPos::asLong).toArray());
        entityData.set(PATH, t);
        entityData.set(COLOUR, colour);
        entityData.set(CARGO, cargo);
        Vec3 at = at(0);
        setPos(at.x, at.y, at.z);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(PATH, new CompoundTag());
        entityData.define(COLOUR, 0x46F0C8);
        entityData.define(CARGO, Blocks.AIR.defaultBlockState());
    }

    private void parse() {
        CompoundTag t = entityData.get(PATH);
        if (t == parsed) return;
        parsed = t;
        long[] ps = t.getLongArray("P");
        xs = new int[ps.length];
        ys = new int[ps.length];
        zs = new int[ps.length];
        for (int i = 0; i < ps.length; i++) {
            BlockPos p = BlockPos.of(ps[i]);
            xs[i] = p.getX();
            ys[i] = p.getY();
            zs[i] = p.getZ();
        }
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    public BlockState cargo() {
        return entityData.get(CARGO);
    }

    /** How many cells along its path it is. */
    public double along(float partial) {
        return (tickCount + partial) * HivePlan.FLOW_SPEED;
    }

    public Vec3 at(double s) {
        parse();
        double[] p = Flow.at(xs, ys, zs, s);
        return new Vec3(p[0], p[1], p[2]);
    }

    public double[] heading(double s) {
        parse();
        return Flow.heading(xs, ys, zs, s);
    }

    public int length() {
        parse();
        return xs.length;
    }

    @Override
    public void tick() {
        super.tick();
        double s = along(0);
        Vec3 at = at(s);
        setPos(at.x, at.y, at.z);
        if (!(level() instanceof ServerLevel sl)) return;
        int n = length();
        if (n == 0 || s >= n - 1) {
            discard();
            return;
        }
        // Each cell it comes into must still be pipe; a cut ends it there.
        int cell = (int) Math.floor(s + 0.5);
        for (int i = checked + 1; i <= cell && i < n; i++) {
            checked = i;
            BlockPos p = new BlockPos(xs[i], ys[i], zs[i]);
            if (!sl.isLoaded(p) || !Flows.pipe(sl.getBlockState(p))) {
                Flows.fizzle(sl, this, Vec3.atCenterOf(p));
                discard();
                return;
            }
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 96 * 96;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return new ClientboundAddEntityPacket(this);
    }
}
