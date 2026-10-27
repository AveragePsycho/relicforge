package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.interstice.IntersticeLayout;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.core.interstice.UpStrand;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;

/**
 * Strands and Seams in an End made before them (NE4 A, doc 6b): worldgen only lays them into new chunks, so once a
 * player comes near an older chunk that should hold some and doesn't, it's drawn then, from the same layout. Each such
 * chunk is settled once (IntersticeData): found already standing, drawn, or left out because something a player built
 * is in it (a Strand then ends there in a stump). A few chunks a pass, so nobody feels it. {@code interstice.retrofit}
 * off: new chunks only (Jams's own server regenerates its End instead).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class IntersticeRetrofit {
    private IntersticeRetrofit() {}

    static final int EVERY = 40, RADIUS_CHUNKS = 8, BUDGET = 3;
    /** Mixed into a chunk's key for the Strand that goes up's own settling. */
    static final long UP = 0x5570_5374_7261_6E64L;
    /** Chunks with none of the Interstice in them, so they aren't worked out again every pass (this session only). */
    private static final Set<Long> EMPTY = new HashSet<>();

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0 || !ServerConfig.intersticeRetrofit() || !ServerConfig.intersticeStrands()) return;
        ServerLevel end = server.getLevel(net.minecraft.world.level.Level.END);
        if (end == null || end.players().isEmpty()) return;
        IntersticeData data = IntersticeData.of(server);
        StrandWeb web = IntersticeWorld.web(end.getSeed());
        if (EMPTY.size() > 200_000) EMPTY.clear();
        int budget = BUDGET;
        for (ServerPlayer p : end.players()) {
            ChunkPos at = p.chunkPosition();
            for (int dx = -RADIUS_CHUNKS; dx <= RADIUS_CHUNKS && budget > 0; dx++) {
                for (int dz = -RADIUS_CHUNKS; dz <= RADIUS_CHUNKS && budget > 0; dz++) {
                    int cx = at.x + dx, cz = at.z + dz;
                    long key = ChunkPos.asLong(cx, cz);
                    // Step 7: the Strand that goes up, into chunks settled before it was there.
                    long upKey = key ^ UP;
                    if (!data.settled(upKey) && end.getChunkSource().getChunkNow(cx, cz) != null
                            && UpStrand.touches(UpStrand.of(web), cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) {
                        data.settle(upKey);
                        budget--;
                        if (!PlacedBlocks.get(end).anyIn(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) IntersticeWorld.drawUp(end, cx, cz);
                    }
                    if (EMPTY.contains(key) || data.settled(key)) continue;
                    if (end.getChunkSource().getChunkNow(cx, cz) == null) continue;
                    if (!IntersticeLayout.any(web, cx, cz)) {
                        EMPTY.add(key);
                        continue;
                    }
                    budget--;
                    data.settle(key);
                    if (standing(end, web, cx, cz)) continue;
                    if (PlacedBlocks.get(end).anyIn(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) {
                        RelicForge.LOGGER.debug("Interstice: chunk {} {} left out, players built there", cx, cz);
                        continue;
                    }
                    IntersticeWorld.draw(end, cx, cz);
                }
            }
        }
    }

    /** Whether worldgen already laid it: any of the chunk's Strand blocks is where the layout puts one. */
    private static boolean standing(ServerLevel level, StrandWeb web, int cx, int cz) {
        boolean[] found = {false};
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        IntersticeLayout.drawChunk(web, cx, cz, new IntersticeLayout.Sink() {
            @Override
            public void cell(int x, int y, int z, int code) {
                if (found[0]) return;
                BlockState s = level.getBlockState(at.set(x, y, z));
                if (s.getBlock() instanceof StrandBlock) found[0] = true;
            }

            @Override
            public void block(int x, int y, int z, String state, boolean soft) {
                if (found[0] || state == null || !state.startsWith("relicforge:stitch")) return;
                if (level.getBlockState(at.set(x, y, z)).getBlock() instanceof StitchBlock) found[0] = true;
            }
        });
        return found[0];
    }
}
