package com.jams.relicforge.transcend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rank.FallenLadders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Fallen Ladders in a world made before them: worldgen only builds them into new chunks, so once a player comes near a
 * piece whose chunk is already made and it isn't standing there, it's built then (from the same layout and blocks as
 * FallenLadderFeature). Each piece is settled once (TranscendenceData): found standing, built, or left out because
 * something a player made is in its way.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FallenLadderRetrofit {
    private FallenLadderRetrofit() {}

    /** Ticks between looks round the players. */
    static final int EVERY = 100;
    /** How near a player a piece is built: about where its chunk loads, so it's mostly done before it's in sight. */
    static final int RADIUS = 256;
    /** The most a piece rises over its floor (a Ladder's tallest stump, its cap and figures), and how far it spreads. */
    static final int TALLEST = 36, SPREAD = 6;

    /** Blocks that mean a player built here (or a village did): a ruin is left out rather than built through them. */
    private static final List<TagKey<Block>> MADE = List.of(BlockTags.PLANKS, BlockTags.WOOL, BlockTags.BEDS, BlockTags.DOORS,
            BlockTags.STAIRS, BlockTags.SLABS, BlockTags.WALLS, BlockTags.FENCES, BlockTags.FENCE_GATES, BlockTags.TRAPDOORS,
            BlockTags.RAILS, BlockTags.CANDLES, BlockTags.BANNERS, BlockTags.ALL_SIGNS, BlockTags.WOOL_CARPETS,
            Tags.Blocks.GLASS, Tags.Blocks.GLASS_PANES, Tags.Blocks.STORAGE_BLOCKS);

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        int reach = FallenLadderFeature.reach();
        if (reach < 0) return;
        ServerLevel level = server.overworld();
        TranscendenceData data = TranscendenceData.of(server);
        for (ServerPlayer p : level.players()) {
            for (FallenLadders.Piece piece : FallenLadders.near(level.getSeed(), p.getBlockX(), p.getBlockZ(), RADIUS, reach)) {
                if (data.ruinSettled(piece.x(), piece.z())) continue;
                // Only a chunk that's whole and loaded now; otherwise next time.
                if (level.getChunkSource().getChunkNow(piece.x() >> 4, piece.z() >> 4) == null) continue;
                settle(level, piece);
                data.settleRuin(piece.x(), piece.z());
            }
        }
    }

    /** Builds {@code piece} if it isn't standing and nothing made is in its way. */
    private static void settle(ServerLevel level, FallenLadders.Piece piece) {
        if (standing(level, piece)) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, piece.x(), piece.z());
        if (y <= level.getMinBuildHeight() + 4 || y + TALLEST >= level.getMaxBuildHeight()) return;
        if (built(level, piece, y)) {
            RelicForge.LOGGER.debug("Fallen Ladder {} at {} {} left out: something built is in the way", piece.kind(), piece.x(), piece.z());
            return;
        }
        FallenLadderFeature.build(level, piece, y);
        RelicForge.LOGGER.debug("Fallen Ladder {} built into an older chunk at {} {}", piece.kind(), piece.x(), piece.z());
    }

    /**
     * Whether worldgen already put it there: a Ladder's stump cap tops the column two in from its middle; a Witness's
     * broken column tops its middle.
     */
    private static boolean standing(ServerLevel level, FallenLadders.Piece piece) {
        boolean ladder = piece.kind() == FallenLadders.Kind.LADDER;
        int x = piece.x(), z = ladder ? piece.z() + 2 : piece.z();
        BlockState top = level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z));
        return ladder ? top.is(Blocks.POLISHED_BLACKSTONE_BRICKS)
                : top.is(Blocks.STONE_BRICKS) || top.is(Blocks.CRACKED_STONE_BRICKS) || top.is(Blocks.MOSSY_STONE_BRICKS);
    }

    /** Whether anything a player (or a village) made stands where the piece would go. */
    private static boolean built(ServerLevel level, FallenLadders.Piece piece, int y) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -SPREAD; dx <= SPREAD; dx++) {
            for (int dz = -SPREAD; dz <= SPREAD; dz++) {
                for (int dy = -1; dy <= TALLEST; dy++) {
                    at.set(piece.x() + dx, y + dy, piece.z() + dz);
                    BlockState s = level.getBlockState(at);
                    if (s.isAir()) continue;
                    if (s.hasBlockEntity() || made(s)) return true;
                }
            }
        }
        return false;
    }

    private static boolean made(BlockState s) {
        if (RelicForge.MODID.equals(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace())) return true;
        for (TagKey<Block> t : MADE) if (s.is(t)) return true;
        return false;
    }
}
