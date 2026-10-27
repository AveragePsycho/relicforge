package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.interstice.IntersticeLayout;
import com.jams.relicforge.core.interstice.StrandWeb;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Lays the Interstice's blocks into a chunk (core.interstice.IntersticeLayout decides them): worldgen
 * (IntersticeFeature) and the retrofit both come here, so a chunk comes out the same either way. Never writes outside
 * the chunk it's drawing.
 */
public final class IntersticeWorld {
    private IntersticeWorld() {}

    private record Kept(long worldSeed, StrandWeb web) {}

    private static volatile Kept kept;

    /** The web of the world with this seed (kept: one world runs at a time). */
    public static StrandWeb web(long worldSeed) {
        Kept k = kept;
        if (k == null || k.worldSeed() != worldSeed) kept = k = new Kept(worldSeed, StrandWeb.of(worldSeed));
        return k.web();
    }

    private static final ConcurrentHashMap<String, BlockState> PARSED = new ConcurrentHashMap<>();
    private static final BlockState[] CELLS = new BlockState[256];

    /** A layout's block-state string, parsed once (air, with a log line, if it doesn't parse). */
    public static BlockState parse(String s) {
        return PARSED.computeIfAbsent(s, k -> {
            try {
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), k, false).blockState();
            } catch (Exception e) {
                RelicForge.LOGGER.warn("Interstice: no block state {}", k);
                return Blocks.AIR.defaultBlockState();
            }
        });
    }

    /** A Strand cell's block state. */
    public static BlockState cell(int code) {
        BlockState s = CELLS[code & 255];
        if (s != null) return s;
        Direction.Axis axis = StrandWeb.alongZ(code) ? Direction.Axis.Z : Direction.Axis.X;
        RoomKind room = RoomKind.of(StrandWeb.room(code));
        s = StrandWeb.kind(code) == StrandWeb.BINDING
                ? IntersticeRegistry.STRAND_BINDING.get().defaultBlockState().setValue(RoomKind.PROPERTY, room).setValue(StrandBlock.AXIS, axis)
                : IntersticeRegistry.STRAND_BUNDLE.get().defaultBlockState().setValue(RoomKind.PROPERTY, room).setValue(StrandBlock.AXIS, axis)
                .setValue(StrandBlock.TWIST, StrandWeb.twist(code));
        CELLS[code & 255] = s;
        return s;
    }

    /** What a soft block may take the place of: air, the End's own stone and plants, loose stuff. Never an End city. */
    static boolean soft(BlockState here) {
        if (here.isAir() || here.is(Blocks.END_STONE) || here.is(Tags.Blocks.END_STONES)) return true;
        if (here.is(Blocks.CHORUS_PLANT) || here.is(Blocks.CHORUS_FLOWER)) return true;
        return here.canBeReplaced() && here.getFluidState().isEmpty();
    }

    /** Draws chunk (cx, cz) into {@code level}. */
    public static void draw(WorldGenLevel level, int cx, int cz) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight() - 1;
        IntersticeLayout.drawChunk(web(level.getSeed()), cx, cz, new IntersticeLayout.Sink() {
            @Override
            public void cell(int x, int y, int z, int code) {
                put(x, y, z, IntersticeWorld.cell(code), true);
            }

            @Override
            public void block(int x, int y, int z, String state, boolean softly) {
                put(x, y, z, state == null ? Blocks.AIR.defaultBlockState() : parse(state), softly);
            }

            private void put(int x, int y, int z, BlockState s, boolean softly) {
                if (y < minY || y > maxY) return;
                at.set(x, y, z);
                BlockState here = level.getBlockState(at);
                if (here.hasBlockEntity()) return;
                if (softly && !soft(here)) return;
                level.setBlock(at, s, Block.UPDATE_CLIENTS);
            }
        });
    }

    /** Draws only the Strand that goes up into chunk (cx, cz) (its retrofit into Ends drawn before step 7). */
    public static void drawUp(WorldGenLevel level, int cx, int cz) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight() - 1;
        StrandWeb web = web(level.getSeed());
        com.jams.relicforge.core.interstice.UpStrand.draw(com.jams.relicforge.core.interstice.UpStrand.of(web), web.webSeed(), cx << 4, cz << 4,
                (cx << 4) + 15, (cz << 4) + 15, (x, y, z, state, softly) -> {
                    if (y < minY || y > maxY) return;
                    at.set(x, y, z);
                    BlockState here = level.getBlockState(at);
                    if (here.hasBlockEntity() || softly && !soft(here)) return;
                    level.setBlock(at, parse(state), Block.UPDATE_CLIENTS);
                });
    }

    /** How far from a Seam's island middle a Gatehouse counts as built on it. */
    static final int ON_SEAM = 40;

    /** Whether {@code pos} (in the End) is on a Seam's island whose room is the one {@code to} is (design 5.4). */
    public static boolean seamTo(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos,
                                 net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> to) {
        if (level.dimension() != net.minecraft.world.level.Level.END || !com.jams.relicforge.config.ServerConfig.intersticeStrands()) return false;
        com.jams.relicforge.core.interstice.Room room = Traffic.room(to);
        if (room == null) return false;
        var seam = com.jams.relicforge.core.interstice.IntersticeLayout.seamNear(web(level.getSeed()), pos.getX(), pos.getZ(), ON_SEAM);
        return seam != null && seam.room() == room;
    }

    /** Whether {@code pos} (in the End) is at the Annex's Seam: its caged Breach Gate (step 6's Breach bonus). */
    public static boolean annexSeam(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (level.dimension() != net.minecraft.world.level.Level.END) return false;
        int r = com.jams.relicforge.core.interstice.SeamPlan.RADIUS + 4;
        for (com.jams.relicforge.core.interstice.StrandWeb.Strand s : web(level.getSeed()).strandsIn(pos.getX() - 64, pos.getZ() - 64, pos.getX() + 64, pos.getZ() + 64, 0)) {
            if (s.room != com.jams.relicforge.core.interstice.Room.ANNEX) continue;
            var seam = com.jams.relicforge.core.interstice.SeamPlan.of(s);
            if (Math.abs(seam.ix() - pos.getX()) <= r && Math.abs(seam.iz() - pos.getZ()) <= r && Math.abs(seam.top() - pos.getY()) <= r) return true;
        }
        return false;
    }
}
