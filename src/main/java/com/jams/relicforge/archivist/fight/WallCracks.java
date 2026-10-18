package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.core.archivist.fight.Bleed;
import com.jams.relicforge.core.archivist.fight.CrackShape;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.dome.Leak;
import com.jams.relicforge.dome.Pillar;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The wall cracks open (Act 1): at a few points round the 15,000 line an arm strikes the wall and splits it, the whole
 * way through, and at the far end of the split is the dark outside, a rift that takes you through ({@link CrackTravel}).
 * The first crack opens on the side of the dish where most people are; the rest round the circle from it. Each one
 * starts a Backrooms level bleeding in across the apron. Only the chunks that are loaded split at once; the rest split
 * as they load (and every block goes in the journal for the Godbox).
 */
public final class WallCracks {
    private WallCracks() {}

    /** A crack: its id, where round the wall (radians from +x), and a spot on the apron in front of its foot. */
    public record Site(int id, double angle, BlockPos foot) {}

    /** How long an arm takes to come down on the wall. */
    static final long LOWER = 100;

    /** Every crack open in this world. */
    public static List<Site> open(MinecraftServer server) {
        List<Site> out = new ArrayList<>();
        ServerLevel level = server.overworld();
        for (FightData.Crack c : FightData.of(server).cracks) out.add(new Site(c.id, c.angle, foot(level, c.angle)));
        return out;
    }

    /** A safe spot just inside the crack nearest {@code angle}, on the apron (for coming back from outside). */
    public static BlockPos returnPoint(ServerLevel overworld, double angle) {
        FightData d = FightData.of(overworld.getServer());
        double best = Double.MAX_VALUE, at = angle;
        for (FightData.Crack c : d.cracks) {
            double diff = Math.abs(Math.atan2(Math.sin(c.angle - angle), Math.cos(c.angle - angle)));
            if (diff < best) {
                best = diff;
                at = c.angle;
            }
        }
        return foot(overworld, at);
    }

    static BlockPos foot(ServerLevel level, double angle) {
        int r = Dome.radius() - 6;
        int x = (int) Math.floor(Math.cos(angle) * r), z = (int) Math.floor(Math.sin(angle) * r);
        int y = level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : Dome.APRON_Y;
        return new BlockPos(x, y, z);
    }

    /** Picks where the next crack goes, and sends an arm down to it. */
    static void begin(ServerLevel level, FightData d) {
        int n = d.cracks.size();
        double angle;
        if (n == 0) {
            double sx = 0, sz = 0;
            for (ServerPlayer p : level.players()) {
                sx += p.getX();
                sz += p.getZ();
            }
            angle = sx * sx + sz * sz > 1 ? Math.atan2(sz, sx) : level.getRandom().nextDouble() * Math.PI * 2;
        } else {
            angle = d.cracks.get(0).angle + n * Math.PI / 2 + (level.getRandom().nextDouble() - 0.5) * 0.5;
        }
        angle = clear(Math.atan2(Math.sin(angle), Math.cos(angle)));
        int radius = Dome.radius();
        FightData.Crack c = new FightData.Crack();
        c.id = d.id();
        c.angle = angle;
        c.shape = CrackShape.pick((int) Math.floor(angle * radius), level.getRandom().nextLong());
        d.cracks.add(c);
        d.setDirty();
        sync(level.getServer(), d);
        Arms.reach(level, Arms.CRACK, Math.cos(angle) * radius, Math.sin(angle) * radius, Dome.APRON_Y, LOWER, true, c.shape.width(), c.id);
    }

    /** Nudges an angle off any stair pillar or leak, so a crack splits plain wall. */
    static double clear(double angle) {
        int radius = Dome.radius();
        for (int tries = 0; tries < 40; tries++) {
            int u = (int) Math.floor(angle * radius);
            boolean blocked = false;
            for (int du = -40; du <= 40 && !blocked; du += 4) {
                if (Pillar.covering(u + du, radius) != Integer.MIN_VALUE || Leak.near(u + du, radius) != null) blocked = true;
            }
            if (!blocked) return angle;
            angle += 40.0 / radius;
            if (angle > Math.PI) angle -= 2 * Math.PI; // the same range Dome.around measures in
        }
        return angle;
    }

    /** The arm has struck: the crack opens, it's heard far off, and a level starts to bleed in from it. */
    static void split(ServerLevel level, FightData d, int crackId) {
        FightData.Crack c = null;
        for (FightData.Crack k : d.cracks) if (k.id == crackId) c = k;
        if (c == null || c.split) return;
        c.split = true;
        Vec3 at = new Vec3(Math.cos(c.angle) * Dome.radius(), Dome.APRON_Y, Math.sin(c.angle) * Dome.radius());
        for (ServerPlayer p : level.players()) {
            double dist = p.position().distanceTo(at);
            if (dist < 400) p.playNotifySound(SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4, 0.3f);
            // rf439: which way, and where its foot is, so it can be found
            int dir = Math.floorMod((int) Math.round(c.angle / (Math.PI / 4)), 8);
            BlockPos foot = foot(level, c.angle);
            p.displayClientMessage(Component.translatable(dist < 1500 ? "archivist.relicforge.crack_near" : "archivist.relicforge.crack_far",
                    Component.translatable("archivist.relicforge.dir." + dir)), true);
            p.sendSystemMessage(Component.translatable("archivist.relicforge.crack_at", Component.translatable("archivist.relicforge.dir." + dir),
                    foot.getX(), foot.getZ()));
        }
        Bleeds.start(d, Bleed.tongue(Dome.radius(), c.angle, level.getRandom().nextLong()), Integer.MIN_VALUE);
        d.setDirty();
        sync(level.getServer(), d);
    }

    /** rf439: every crack, for the painted wall ({@link FightPacket#CRACKS}). */
    static FightPacket packet(FightData d) {
        int[] ints = new int[d.cracks.size() * 6];
        for (int i = 0; i < d.cracks.size(); i++) {
            FightData.Crack c = d.cracks.get(i);
            int o = i * 6;
            ints[o] = c.id;
            ints[o + 1] = c.shape.u();
            ints[o + 2] = c.shape.height();
            ints[o + 3] = c.shape.width();
            ints[o + 4] = c.shape.seed();
            ints[o + 5] = c.split ? 1 : 0;
        }
        return new FightPacket(FightPacket.CRACKS, ints, new long[0], 0, 0);
    }

    static void sync(MinecraftServer server, FightData d) {
        com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.ALL.noArg(), packet(d));
    }

    static void sync(ServerPlayer p, FightData d) {
        com.jams.relicforge.network.ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p), packet(d));
    }

    /** Splits whichever of the cracks' chunks are loaded and not split yet, one chunk a tick. */
    static void tick(ServerLevel level, FightData d) {
        for (FightData.Crack c : d.cracks) {
            if (!c.split) {
                if (pending(c)) continue;
                split(level, d, c.id); // its arm was lost to a restart
            }
            for (long chunk : chunks(c)) {
                if (c.done.contains(chunk) || !level.hasChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk))) continue;
                carve(level, c, chunk);
                c.done.add(chunk);
                d.setDirty();
                return;
            }
            // rf439: and the same split in the dark between's wall, where it comes out onto the gallery
            ServerLevel beyond = level.getServer().getLevel(com.jams.relicforge.archivist.beyond.Beyond.LEVEL);
            if (beyond == null) continue;
            for (long chunk : beyondChunks(c)) {
                if (c.doneBeyond.contains(chunk) || !beyond.hasChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk))) continue;
                carveBeyond(beyond, c, chunk);
                c.doneBeyond.add(chunk);
                d.setDirty();
                return;
            }
        }
    }

    /** The dark between's wall chunks a crack comes out through. */
    static Set<Long> beyondChunks(FightData.Crack c) {
        Set<Long> out = new LinkedHashSet<>();
        int r0 = com.jams.relicforge.core.archivist.beyond.BeyondMap.DOME;
        int span = c.shape.width() * 3 + 2;
        for (int du = -span; du <= span; du += 4) {
            double th = c.angle + du / (double) r0;
            for (int r = r0 - 2; r <= r0 + com.jams.relicforge.core.archivist.beyond.BeyondMap.WALL + 2; r += 2) {
                out.add(ChunkPos.asLong((int) Math.floor(Math.cos(th) * r) >> 4, (int) Math.floor(Math.sin(th) * r) >> 4));
            }
        }
        return out;
    }

    /**
     * Splits the dark between's wall where a crack comes out: the same jagged split, its foot on the gallery, cut
     * through the wall with the rift at its inner end (stepping into it from out there takes you back in).
     */
    static void carveBeyond(ServerLevel level, FightData.Crack c, long chunk) {
        int inner = com.jams.relicforge.core.archivist.beyond.BeyondMap.DOME;
        int face = inner + com.jams.relicforge.core.archivist.beyond.BeyondMap.WALL;
        int base = com.jams.relicforge.core.archivist.beyond.BeyondMap.GALLERY_Y + 1, top = com.jams.relicforge.core.archivist.beyond.BeyondMap.WALL_TOP;
        int x0 = ChunkPos.getX(chunk) << 4, z0 = ChunkPos.getZ(chunk) << 4;
        BlockState rift = FightRegistry.RIFT.get().defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                double r = Math.sqrt((x + 0.5) * (x + 0.5) + (z + 0.5) * (z + 0.5));
                if (r < inner || r >= face) continue;
                double a = Math.atan2(z + 0.5, x + 0.5) - c.angle;
                a = Math.atan2(Math.sin(a), Math.cos(a));
                int u = c.shape.u() + (int) Math.floor(a * inner);
                boolean back = r < inner + 1;
                for (int v = 0; v < c.shape.height() && base + v <= top; v++) {
                    if (!c.shape.covers(u, v)) continue;
                    level.setBlock(p.set(x, base + v, z), back ? rift : air, 3);
                }
            }
        }
    }

    /** Whether an arm is still on its way down to this crack. */
    static boolean pending(FightData.Crack c) {
        for (Arms.Reach r : Arms.active()) if (r.kind == Arms.CRACK && r.payload == c.id && !r.acted) return true;
        return false;
    }

    /** The chunks a crack runs through, from just in front of the wall to just past its back. */
    static Set<Long> chunks(FightData.Crack c) {
        Set<Long> out = new LinkedHashSet<>();
        int radius = Dome.radius();
        int[] span = c.shape.span();
        for (int u = span[0]; u <= span[1]; u += 4) {
            double th = (u + 0.5) / radius;
            for (int r = radius - 2; r <= radius + Dome.THICK + 2; r += 4) {
                int x = (int) Math.floor(Math.cos(th) * r), z = (int) Math.floor(Math.sin(th) * r);
                out.add(ChunkPos.asLong(x >> 4, z >> 4));
            }
        }
        return out;
    }

    /**
     * Whether a block lies in the opening of a split crack, between the wall's front and the rift, so the wall's
     * turn-back ({@code DomeWall}) lets a player walk in as far as the dark.
     */
    public static boolean inside(MinecraftServer server, double x, double y, double z) {
        FightData d = FightData.of(server);
        if (d.cracks.isEmpty()) return false;
        int radius = Dome.radius();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        double r = Dome.column(bx, bz);
        if (r < radius - 2 || r >= radius + Dome.THICK + 1) return false;
        int u = Dome.around(bx, bz, radius), v = (int) Math.floor(y) - Dome.APRON_Y;
        for (FightData.Crack c : d.cracks) {
            if (!c.split) continue;
            for (int dv = 0; dv <= 1; dv++) if (c.shape.covers(u, v + dv)) return true;
        }
        return false;
    }

    /** Splits the crack through one chunk of wall: open air through it, the rift at its far end. */
    static void carve(ServerLevel level, FightData.Crack c, long chunk) {
        int radius = Dome.radius();
        int x0 = ChunkPos.getX(chunk) << 4, z0 = ChunkPos.getZ(chunk) << 4;
        BlockState rift = FightRegistry.RIFT.get().defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[] span = c.shape.span();
        boolean wall = Dome.wall();
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                double r = Dome.column(x, z);
                if (r < radius - 1 || r >= radius + Dome.THICK) continue;
                int u = Dome.around(x, z, radius);
                if (u < span[0] || u > span[1]) continue;
                boolean back = r >= radius + Dome.THICK - 1;
                if (!wall && r >= radius + 1) continue; // no wall: the rift stands alone where it would have been
                for (int v = 0; v < c.shape.height(); v++) {
                    if (!c.shape.covers(u, v)) continue;
                    p.set(x, Dome.APRON_Y + v, z);
                    if (!level.isInWorldBounds(p)) break;
                    FightBlocks.set(level, p, back || !wall ? rift : air);
                }
            }
        }
    }
}
