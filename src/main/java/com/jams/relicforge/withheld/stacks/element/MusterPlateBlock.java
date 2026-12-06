package com.jams.relicforge.withheld.stacks.element;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.withheld.Leakers;
import com.jams.relicforge.withheld.stacks.Rooms;
import com.jams.relicforge.withheld.stacks.Stacks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * The muster point in a wing's watch room (rf797): a worn brass plate in the floor. The first player to cross it turns
 * out the watch: the wing's own kind of staff step out round the room, and now and then one of them uses the suite's
 * power on someone, the way leakers do outside. The ways on stay shut until the last of them is down.
 */
public class MusterPlateBlock extends Block {
    /** 0 waiting, 1 the watch is out, 2 stood down. */
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 2);
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 1, 15);
    /** The persistent tag on a watch's creatures: their plate. */
    public static final String WATCH = "relicforge_watch";
    /** Ticks between looks at how the fight stands; one look in this many, somebody leaks. */
    static final int LOOK = 30, LEAK_IN = 3;
    /** The watch: this many, and one more for each player in the room past the first, to at most. */
    static final int WATCH_SIZE = 3, MOST = 7;

    public MusterPlateBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(STAGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(STAGE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    /** Who stands a suite's watch. */
    static EntityType<? extends Mob>[] staff(Suite s) {
        @SuppressWarnings("unchecked")
        EntityType<? extends Mob>[] out = switch (s == null ? Suite.CONFISCATION : s) {
            case RIGGING -> new EntityType[] {EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER};
            case CONFISCATION -> new EntityType[] {EntityType.HUSK, EntityType.ZOMBIE, EntityType.STRAY};
            case PIPEWORK -> new EntityType[] {EntityType.WITHER_SKELETON, EntityType.BLAZE, EntityType.ZOMBIFIED_PIGLIN};
            case CRADLE -> new EntityType[] {EntityType.CAVE_SPIDER, EntityType.SPIDER, EntityType.ENDERMITE};
            case BALLAST -> new EntityType[] {EntityType.DROWNED, EntityType.DROWNED, EntityType.STRAY};
            case ABLATIVE -> new EntityType[] {EntityType.SKELETON, EntityType.VINDICATOR, EntityType.HUSK};
            case REFILING -> new EntityType[] {EntityType.VEX, EntityType.ZOMBIE, EntityType.SKELETON};
            case EXTRUDE -> new EntityType[] {EntityType.SILVERFISH, EntityType.SILVERFISH, EntityType.HUSK};
        };
        return out;
    }

    static AABB room(Level level, BlockPos pos) {
        int[] b = Rooms.box(level, pos);
        return new AABB(b[0] + 1, b[1] + 1, b[2] + 1, b[3], b[4], b[5]);
    }

    static List<Mob> watch(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(Mob.class, room(level, pos).inflate(24),
                m -> m.isAlive() && m.getPersistentData().contains(WATCH) && m.getPersistentData().getLong(WATCH) == pos.asLong());
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(level instanceof ServerLevel sl) || state.getValue(STAGE) != 0) return;
        if (!(entity instanceof ServerPlayer p) || p.isSpectator() || p.isCreative()) return;
        turnOut(sl, pos, state);
    }

    void turnOut(ServerLevel level, BlockPos pos, BlockState state) {
        AABB room = room(level, pos);
        int players = 0;
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && room.contains(p.position())) players++;
        int n = Math.min(MOST, WATCH_SIZE + Math.max(0, players - 1));
        Suite s = Stacks.is(level) ? Stacks.suiteAt(pos) : null;
        EntityType<? extends Mob>[] staff = staff(s);
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(room.minX, pos.getY(), room.minZ), BlockPos.containing(room.maxX - 1, pos.getY(), room.maxZ - 1))) {
            if (q.distManhattan(pos) < 4 || !level.getBlockState(q).isAir() || !level.getBlockState(q.above()).isAir()) continue;
            if (!level.getBlockState(q.below()).isFaceSturdy(level, q.below(), net.minecraft.core.Direction.UP)) continue;
            spots.add(q.immutable());
        }
        if (spots.isEmpty()) spots.add(pos.above());
        for (int i = 0; i < n; i++) {
            BlockPos at = spots.get(level.random.nextInt(spots.size()));
            Mob m = staff[i % staff.length].create(level);
            if (m == null) continue;
            m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            m.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
            m.setPersistenceRequired();
            m.getPersistentData().putLong(WATCH, pos.asLong());
            level.addFreshEntity(m);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.HOUSE_INK, new Vec3(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5), 0.45f, 3); // was POOF
        }
        level.setBlock(pos, state.setValue(STAGE, 1), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.4f, 0.6f);
        level.scheduleTick(pos, this, LOOK);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(STAGE) != 1) return;
        List<Mob> watch = watch(level, pos);
        if (watch.isEmpty()) {
            level.setBlock(pos, state.setValue(STAGE, 2), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 1f, 1.2f);
            Rooms.open(level, pos, SoundEvents.IRON_DOOR_OPEN);
            return;
        }
        Suite s = Stacks.is(level) ? Stacks.suiteAt(pos) : null;
        if (s != null && random.nextInt(LEAK_IN) == 0) {
            Mob m = watch.get(random.nextInt(watch.size()));
            ServerPlayer near = null;
            for (ServerPlayer p : level.players())
                if (!p.isSpectator() && !p.isCreative() && p.distanceToSqr(m) < 144 && m.hasLineOfSight(p) && (near == null || p.distanceToSqr(m) < near.distanceToSqr(m))) near = p;
            if (near != null) Leakers.leak(level, s, m, near);
        }
        level.scheduleTick(pos, this, LOOK);
    }
}
