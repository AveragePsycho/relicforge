package com.jams.relicforge.bloom.dress;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.city.CityBiomes;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Wakes vent stalks near players: every two seconds each player in a city looks for stalk tops within
 * {@link #REACH} blocks (whole sections without one are skipped from their palettes), and a stalk not vented in the last
 * half minute may flare. Nothing ticks on the stalks themselves.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StalkVents {
    private StalkVents() {}

    static final int REACH = 8;
    static final int EVERY = 40;
    static final long REST = 600;
    private static final Map<ServerLevel, Long2LongOpenHashMap> VENTED = new WeakHashMap<>();

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || p.isSpectator()) return;
        if ((p.tickCount + p.getId()) % EVERY != 0) return;
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        if (!CityBiomes.city(level, at)) return;
        StalkBlock stalk = (StalkBlock) BloomBlocks.STALK.get();
        Long2LongOpenHashMap vented = VENTED.computeIfAbsent(level, l -> new Long2LongOpenHashMap());
        long now = level.getGameTime();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int sx = SectionPos.blockToSectionCoord(at.getX() - REACH); sx <= SectionPos.blockToSectionCoord(at.getX() + REACH); sx++)
            for (int sz = SectionPos.blockToSectionCoord(at.getZ() - REACH); sz <= SectionPos.blockToSectionCoord(at.getZ() + REACH); sz++) {
                LevelChunk c = level.getChunkSource().getChunkNow(sx, sz);
                if (c == null) continue;
                for (int sy = SectionPos.blockToSectionCoord(at.getY() - REACH); sy <= SectionPos.blockToSectionCoord(at.getY() + REACH); sy++) {
                    int idx = c.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= c.getSectionsCount()) continue;
                    LevelChunkSection s = c.getSection(idx);
                    if (s.hasOnlyAir() || !s.maybeHas(st -> st.is(stalk))) continue;
                    int x0 = Math.max(sx << 4, at.getX() - REACH), x1 = Math.min((sx << 4) + 15, at.getX() + REACH);
                    int y0 = Math.max(sy << 4, at.getY() - REACH), y1 = Math.min((sy << 4) + 15, at.getY() + REACH);
                    int z0 = Math.max(sz << 4, at.getZ() - REACH), z1 = Math.min((sz << 4) + 15, at.getZ() + REACH);
                    for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                        BlockState st = s.getBlockState(x & 15, y & 15, z & 15);
                        if (!st.is(stalk) || st.getValue(StalkBlock.HALF) != DoubleBlockHalf.UPPER) continue;
                        m.set(x, y, z);
                        long k = m.asLong();
                        if (now - vented.getOrDefault(k, -REST) < REST) continue;
                        if (level.random.nextInt(3) != 0) continue;
                        vented.put(k, now);
                        if (vented.size() > 4096) vented.clear();
                        StalkBlock.flare(level, m.immutable(), st);
                    }
                }
            }
    }
}
