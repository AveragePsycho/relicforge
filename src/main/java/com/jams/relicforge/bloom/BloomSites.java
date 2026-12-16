package com.jams.relicforge.bloom;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.city.CitySites;
import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStage;
import com.jams.relicforge.core.infected.BloomStrain;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Which Bloomed a body taken at a spot grows into (outbreak thread A): the strain from the building it was in
 * ({@link CitySites}), the stage from how deep into the city the spot is, the colours from the city's biome (any biome in
 * {@link #ASHEN} grows the ashen ones, every other city biome the overgrown).
 */
public final class BloomSites {
    private BloomSites() {}

    public static final TagKey<Biome> ASHEN = TagKey.create(Registries.BIOME, new ResourceLocation(RelicForge.MODID, "outbreak_city_ashen"));

    /** How far in from the city's edge, blocks, per 32-block cell (biome lookups are cheap but a horde asks often). */
    private static final Map<ServerLevel, Long2FloatOpenHashMap> EDGE = new WeakHashMap<>();
    private static final int CELL = 32, STEP = 16, REACH = 192;

    /** The kind for a body taken at {@code pos}; {@code roll} is a random long (the body's own seed will do). */
    public static BloomKind kindAt(ServerLevel level, BlockPos pos, long roll) {
        return kindAt(level, pos, CitySites.at(level, pos), roll);
    }

    private static BloomKind kindAt(ServerLevel level, BlockPos pos, CitySite site, long roll) {
        BloomStrain strain = BloomStrain.forSite(site, roll >>> 7);
        int biome = level.getBiome(pos).is(ASHEN) ? 1 : 0;
        double r = ((roll >>> 20) & 0xFFFF) / 65536.0;
        return new BloomKind(strain, BloomStage.at(edge(level, pos), r), biome);
    }

    /** The body seed {@code raw} stamped with the kind for {@code pos} and its building (BloomSiteHint, bits 48-55). */
    public static long stamp(ServerLevel level, BlockPos pos, long raw) {
        CitySite site = CitySites.at(level, pos);
        // The kind reads the raw seed's own bits; the site hint (clothes follow the building) goes in after.
        return com.jams.relicforge.core.infected.BloomSiteHint.stamp(kindAt(level, pos, site, raw).stamp(raw), site);
    }

    /** Blocks from {@code pos} to the nearest spot outside the city, looking eight ways (0 outside a city). */
    public static double edge(ServerLevel level, BlockPos pos) {
        if (!CityBiomes.city(level, pos)) return 0;
        long key = (long) Math.floorDiv(pos.getX(), CELL) << 32 | (Math.floorDiv(pos.getZ(), CELL) & 0xFFFFFFFFL);
        Long2FloatOpenHashMap map = EDGE.computeIfAbsent(level, l -> new Long2FloatOpenHashMap());
        if (map.containsKey(key)) return map.get(key);
        if (map.size() > 4096) map.clear();
        int cx = Math.floorDiv(pos.getX(), CELL) * CELL + CELL / 2, cz = Math.floorDiv(pos.getZ(), CELL) * CELL + CELL / 2;
        float found = REACH;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        outer:
        for (int d = STEP; d <= REACH; d += STEP) {
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                m.set(cx + Math.round(Math.cos(a) * d), pos.getY(), cz + Math.round(Math.sin(a) * d));
                if (!CityBiomes.city(level, m)) {
                    found = d;
                    break outer;
                }
            }
        }
        map.put(key, found);
        return found;
    }
}
