package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.SlipMap;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dome.Dome;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * The slipstream (rf380, Jams 2026-10-15): the Backrooms run alongside the world outside, and faster. Every block a
 * player walks in there (any level) carries them {@link #SCALE} blocks out here, from the spot they went in at, the
 * way the Nether does. Only the distance they really travel counts: a fold, a passage between levels, a shuffle or a
 * pearl moves them without moving them out here.
 *
 * <p>Only a door the Staff Key opens from inside uses it ({@code StaffKey}); the Backrooms' own exits still lead back
 * where you came from. Where it lands: the same dimension they went in from, on open ground (no fluid, nothing to
 * suffocate in), inside the dome's wall. A walk long enough to carry them past the wall loops round and comes in from
 * the far side ({@link SlipMap}, 2026-10-22): out here, the Backrooms wrap.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Slipstream {
    private Slipstream() {}

    /** Blocks out there per block walked in here (the Nether's own 1:8). */
    public static final int SCALE = 8;
    /** A step longer than this in one tick isn't walking (a fold, a shuffle, a pearl): it doesn't count. */
    private static final double STEP = 4.0;
    /** Kept this far in from the dome wall's inner face (past its apron and the slope down to it). */
    private static final int WALL_MARGIN = Dome.APRON + Dome.BLEND + 64;
    /** How far round the mapped spot to look for somewhere to stand. */
    private static final int SEARCH = 24;

    /** Under {@link Player#PERSISTED_NBT_TAG}: how far they've walked since they went in, {X, Z}. */
    private static final String DRIFT = "RelicforgeSlip";

    private record Last(net.minecraft.resources.ResourceKey<Level> dim, double x, double z) {}

    private static final Map<UUID, Last> LAST = new HashMap<>();

    // --- the drift --------------------------------------------------------------------------------

    /** How far (x, z) a player has walked in the Backrooms since they last came in from outside. */
    public static double[] drift(Player player) {
        CompoundTag t = persisted(player).getCompound(DRIFT);
        // Before 2026-10-23 the Slip Stream relic kept its own record under this same key ({X, Z} where they went in,
        // BX/BZ where they arrived): that isn't a walk, and read as one it threw them hundreds of kilometres out.
        if (t.contains("BX")) return new double[] {0, 0};
        return new double[] {t.getDouble("X"), t.getDouble("Z")};
    }

    /** Starts the count again (they've just come in, here). */
    public static void reset(Player player) {
        persisted(player).remove(DRIFT);
        LAST.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (!Backrooms.inside(player.level()) || player.isSpectator()) return;
        Last last = LAST.put(player.getUUID(), new Last(player.level().dimension(), player.getX(), player.getZ()));
        if (last == null || !last.dim().equals(player.level().dimension())) return;
        double dx = player.getX() - last.x(), dz = player.getZ() - last.z();
        if (dx == 0 && dz == 0 || dx * dx + dz * dz > STEP * STEP) return;
        CompoundTag t = persisted(player).getCompound(DRIFT);
        t.putDouble("X", t.getDouble("X") + dx);
        t.putDouble("Z", t.getDouble("Z") + dz);
        persisted(player).put(DRIFT, t);
    }

    /** Coming in from outside starts the count; moving between levels carries it on. */
    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        LAST.remove(event.getEntity().getUUID());
        if (BackroomsLevels.of(event.getTo()) != null && BackroomsLevels.of(event.getFrom()) == null) reset(event.getEntity());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
    }

    // --- landing ----------------------------------------------------------------------------------

    /** Where the slipstream puts a player out: the level, where they stand, and the door beside them (null: no room for one). */
    public record Landing(ServerLevel level, Vec3 stand, float yaw, @Nullable BlockPos door, Direction doorFacing) {}

    /** Where a player's walk comes out, before anyone has looked at the ground there: the spot to search round and the way they face. */
    public record Aim(ServerLevel level, BlockPos centre, float yaw, int y) {
        /** Whether every chunk the search round {@link #centre} can touch has loaded (it never loads one on the spot). */
        public boolean ready() {
            int r = SEARCH + 1;
            for (int cx = (centre.getX() - r) >> 4; cx <= (centre.getX() + r) >> 4; cx++) {
                for (int cz = (centre.getZ() - r) >> 4; cz <= (centre.getZ() + r) >> 4; cz++) {
                    if (!level.hasChunk(cx, cz)) return false;
                }
            }
            return true;
        }
    }

    /**
     * Where {@code player}'s walk comes out: their way in plus {@link #SCALE} times their drift, looped back inside the
     * dome's wall ({@link SlipMap}) and kept inside the world border. Asks the chunks there to load, off the main thread ({@link Aim#ready()} says when they
     * have); {@link #land} then finds the ground. Null if they have no way in on record.
     */
    @Nullable
    public static Aim aim(ServerPlayer player) {
        DimensionTravel.Point from = DimensionTravel.returnPoint(player).orElse(null);
        if (from == null) return null;
        ServerLevel level = player.server.getLevel(from.dimension());
        if (level == null || DimensionTravel.ours(level.dimension())) return null;
        double[] d = drift(player);
        double[] xz = out(level, from, d);
        BlockPos centre = BlockPos.containing(xz[0], from.pos().y, xz[1]);
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(centre), 3, centre);
        // The heading they walked is the way they face coming out.
        float yaw = d[0] == 0 && d[1] == 0 ? from.yaw() : (float) Math.toDegrees(Math.atan2(-d[0], d[1]));
        return new Aim(level, centre, yaw, (int) from.pos().y);
    }

    /** Whether a walk of {@code drift} from {@code from} would carry them past the world's edge (the dome's wall, or the border). */
    public static boolean pastEdge(ServerLevel level, DimensionTravel.Point from, double[] drift) {
        double x = from.pos().x + drift[0] * SCALE, z = from.pos().z + drift[1] * SCALE;
        if (level.dimension().equals(Level.OVERWORLD) && Dome.wall()) {
            double reach = Math.max(0, Dome.radius() - WALL_MARGIN);
            return x * x + z * z > reach * reach;
        }
        var border = level.getWorldBorder();
        return x < border.getMinX() + 16 || x > border.getMaxX() - 16 || z < border.getMinZ() + 16 || z > border.getMaxZ() - 16;
    }

    /**
     * Where a walk of {@code drift} comes out in {@code level}, from the way in {@code from}: {@link #SCALE} times it
     * out from there, looped back inside the dome's wall (a walk that would carry them past it comes in from the far
     * side, {@link SlipMap}), then kept inside the world border. The Slip Stream relic surfaces here too.
     */
    public static double[] out(ServerLevel level, DimensionTravel.Point from, double[] drift) {
        double x = from.pos().x + drift[0] * SCALE, z = from.pos().z + drift[1] * SCALE;
        if (level.dimension().equals(Level.OVERWORLD) && Dome.wall()) {
            double[] at = SlipMap.loop(from.pos().x, from.pos().z, x, z, Math.max(0, Dome.radius() - WALL_MARGIN));
            x = at[0];
            z = at[1];
        }
        var border = level.getWorldBorder();
        x = Math.max(border.getMinX() + 16, Math.min(border.getMaxX() - 16, x));
        z = Math.max(border.getMinZ() + 16, Math.min(border.getMaxZ() - 16, z));
        return new double[] {x, z};
    }

    /**
     * Somewhere safe near {@code aim} (call once {@link Aim#ready()}): open ground the player may use and, beside it, room
     * for a door. {@code mayUse} says whether a spot may be stood on or a door stand there (claims, spawn protection): a
     * claimed spot is never landed on. Null if nowhere near will do: the caller falls back to the way home.
     */
    @Nullable
    public static Landing land(Aim aim, BiPredicate<ServerLevel, BlockPos> mayUse) {
        ServerLevel level = aim.level();
        BlockPos centre = aim.centre();
        // The door stands behind them.
        Direction ahead = Direction.fromYRot(aim.yaw()), behind = ahead.getOpposite();
        Landing fallback = null;
        for (int r = 0; r <= SEARCH; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos at = centre.offset(dx, 0, dz);
                    if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4)) continue;
                    BlockPos p = ground(level, at, aim.y());
                    if (p == null || !standable(level, p) || !mayUse.test(level, p)) continue;
                    // A door at your back, facing you (the side you came out of); failing that, any side with room.
                    for (Direction side : new Direction[] {behind, behind.getClockWise(), behind.getCounterClockWise(), ahead}) {
                        BlockPos door = p.relative(side);
                        if (!level.hasChunk(door.getX() >> 4, door.getZ() >> 4)) continue;
                        if (doorRoom(level, door) && mayUse.test(level, door) && mayUse.test(level, door.above())) {
                            return new Landing(level, Vec3.atBottomCenterOf(p), side.getOpposite().toYRot(), door, side.getOpposite());
                        }
                    }
                    if (fallback == null) fallback = new Landing(level, Vec3.atBottomCenterOf(p), aim.yaw(), null, ahead);
                }
            }
        }
        return fallback;
    }

    /** The feet spot of the column at {@code at}: the surface, or under a ceiling (the Nether) the nearest floor to {@code y}. */
    @Nullable
    private static BlockPos ground(ServerLevel level, BlockPos at, int y) {
        if (!level.dimensionType().hasCeiling()) {
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            return top.getY() <= level.getMinBuildHeight() ? null : top;
        }
        int ceiling = level.getMinBuildHeight() + level.getLogicalHeight() - 2;
        for (int dy = 0; dy < 64; dy++) {
            for (int sign : new int[] {1, -1}) {
                int py = y + dy * sign;
                if (py <= level.getMinBuildHeight() || py >= ceiling) continue;
                BlockPos p = new BlockPos(at.getX(), py, at.getZ());
                if (standable(level, p)) return p;
                if (dy == 0) break;
            }
        }
        return null;
    }

    /** Two blocks of open, dry air over firm ground that isn't burning, and no lava beside. */
    private static boolean standable(ServerLevel level, BlockPos p) {
        if (!open(level, p) || !open(level, p.above())) return false;
        BlockState floor = level.getBlockState(p.below());
        if (!floor.isFaceSturdy(level, p.below(), Direction.UP) || !floor.getFluidState().isEmpty()) return false;
        if (floor.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || floor.is(net.minecraft.tags.BlockTags.FIRE)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (level.getFluidState(p.relative(side)).is(FluidTags.LAVA) || level.getFluidState(p.relative(side).below()).is(FluidTags.LAVA)) return false;
        }
        return true;
    }

    private static boolean open(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty() && !s.is(net.minecraft.tags.BlockTags.FIRE)
                && !s.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH) && !s.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW);
    }

    /** Room for a door: two blocks that give way (air, grass, flowers; no fluid) on firm ground. */
    private static boolean doorRoom(ServerLevel level, BlockPos door) {
        for (BlockPos p : new BlockPos[] {door, door.above()}) {
            BlockState s = level.getBlockState(p);
            if (!(s.isAir() || s.canBeReplaced()) || !s.getFluidState().isEmpty() || s.hasBlockEntity()
                    || s.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock) return false;
        }
        return level.getBlockState(door.below()).isFaceSturdy(level, door.below(), Direction.UP);
    }

    private static CompoundTag persisted(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }
}
