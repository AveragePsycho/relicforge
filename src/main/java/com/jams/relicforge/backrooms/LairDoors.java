package com.jams.relicforge.backrooms;

import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * S20 A (rf657): leaving a lair dealt in sight. When its Head rises, every doorway in the arena's edge rolls shut
 * (steel shutters, the room's own sound), and Crew-mates close by outside are pulled in first so a closing door never
 * splits a group. Once the Head's first stage is down, the doorway farthest from it rolls back up: the staff exit, so
 * a group can bail. The Head dying, the fight resetting or the lair moving on opens the rest.
 */
final class LairDoors {
    private LairDoors() {}

    /** Most doorway blocks one lair shuts (an arena with more than this is open plan, and isn't shut). */
    static final int MOST = 900;
    /** How far outside a Crew-mate is pulled in from. */
    static final double PULL = 24;

    static boolean passable(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty()
                && level.getBlockEntity(p) == null;
    }

    /** The doorway blocks in the arena's edge: open, with open floor outside them. */
    static List<BlockPos> doorways(ServerLevel level, int[] a) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0]; x <= a[3]; x++)
                for (int z = a[2]; z <= a[5]; z++) {
                    boolean edgeX = x == a[0] || x == a[3], edgeZ = z == a[2] || z == a[5];
                    if (!edgeX && !edgeZ) continue;
                    m.set(x, y, z);
                    if (!level.isLoaded(m) || !passable(level, m)) continue;
                    Direction out1 = x == a[0] ? Direction.WEST : x == a[3] ? Direction.EAST : z == a[2] ? Direction.NORTH : Direction.SOUTH;
                    if (!passable(level, m.relative(out1))) continue;
                    out.add(m.immutable());
                    if (out.size() > MOST) return List.of();
                }
        return out;
    }

    static boolean inside(int[] a, Vec3 p) {
        return p.x > a[0] && p.x < a[3] + 1 && p.z > a[2] && p.z < a[5] + 1 && p.y >= a[1] - 1 && p.y <= a[4] + 1;
    }

    static void shut(ServerLevel level, BossLairs.Lair l, int[] a, ServerPlayer who, Mob head) {
        if (l.shut.length > 0) return;
        // Pull in the Crew close by outside, beside whoever came in.
        var crews = com.jams.relicforge.party.Crews.of(level.getServer());
        for (ServerPlayer o : level.players()) {
            if (o == who || o.isSpectator() || inside(a, o.position()) || o.distanceTo(who) > PULL || !crews.same(o.getUUID(), who.getUUID())) continue;
            o.teleportTo(who.getX(), who.getY(), who.getZ());
        }
        List<BlockPos> doors = doorways(level, a);
        if (doors.isEmpty()) return;
        Vec3 c = new Vec3((a[0] + a[3] + 1) / 2.0, who.getY(), (a[2] + a[5] + 1) / 2.0);
        List<Long> shut = new ArrayList<>();
        Set<BlockPos> heard = new HashSet<>();
        for (BlockPos p : doors) {
            // Anyone standing in the doorway is stepped through it, in.
            for (ServerPlayer o : level.getEntitiesOfClass(ServerPlayer.class, new net.minecraft.world.phys.AABB(p))) {
                Vec3 in = Vec3.atBottomCenterOf(p).add(c.subtract(Vec3.atBottomCenterOf(p)).multiply(1, 0, 1).normalize().scale(2));
                o.teleportTo(in.x, o.getY(), in.z);
            }
            level.setBlock(p, ModBlocks.LAIR_SHUTTER.get().defaultBlockState(), Block.UPDATE_ALL);
            shut.add(p.asLong());
            BlockPos ear = new BlockPos(p.getX() >> 3, p.getY() >> 3, p.getZ() >> 3);
            if (heard.add(ear)) level.playSound(null, p, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.5f);
        }
        l.shut = shut.stream().mapToLong(Long::longValue).toArray();
        l.exit = false;
    }

    /** The doorway (a run of shut blocks) farthest from the Head rolls up. */
    static void exit(ServerLevel level, BossLairs.Lair l, Mob head) {
        List<BlockPos> all = new ArrayList<>();
        for (long k : l.shut) all.add(BlockPos.of(k));
        if (all.isEmpty()) return;
        BlockPos far = all.get(0);
        for (BlockPos p : all) if (p.distSqr(head.blockPosition()) > far.distSqr(head.blockPosition())) far = p;
        // That doorway: every shut block joined to it.
        Set<BlockPos> door = new HashSet<>();
        List<BlockPos> todo = new ArrayList<>(List.of(far));
        Set<BlockPos> shut = new HashSet<>(all);
        while (!todo.isEmpty()) {
            BlockPos p = todo.remove(todo.size() - 1);
            if (!door.add(p)) continue;
            for (Direction d : Direction.values()) if (shut.contains(p.relative(d)) && !door.contains(p.relative(d))) todo.add(p.relative(d));
        }
        for (BlockPos p : door) if (level.getBlockState(p).is(ModBlocks.LAIR_SHUTTER.get())) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.playSound(null, far, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.2f, 0.6f);
        level.playSound(null, far, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.8f, 0.7f);
        l.shut = all.stream().filter(p -> !door.contains(p)).mapToLong(BlockPos::asLong).toArray();
        l.exit = true;
    }

    /** Every shut doorway rolls back up. */
    static void open(ServerLevel level, BossLairs.Lair l) {
        Set<BlockPos> heard = new HashSet<>();
        List<Long> later = new ArrayList<>();
        for (long k : l.shut) {
            BlockPos p = BlockPos.of(k);
            if (!level.isLoaded(p)) {
                later.add(k);   // unloaded: rolled up when it's next about
                continue;
            }
            if (!level.getBlockState(p).is(ModBlocks.LAIR_SHUTTER.get())) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            BlockPos ear = new BlockPos(p.getX() >> 3, p.getY() >> 3, p.getZ() >> 3);
            if (heard.add(ear)) level.playSound(null, p, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 0.6f);
        }
        l.shut = later.stream().mapToLong(Long::longValue).toArray();
        l.exit = false;
    }
}
