package com.jams.relicforge.horde;

import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.bloom.dress.DistrictAlert;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.city.CitySites;
import com.jams.relicforge.core.city.CitySite;
import com.jams.relicforge.core.horde.CityField;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The horde in a real Bloom city (core rules "Senses" and "Hordes in the world"), the part the test yard doesn't have:
 * <ul>
 *   <li><b>Finding the city.</b> Loaded chunks round each player are looked at once each: a chunk whose surface is a
 *   city biome makes its 32-block cell a city cell, its count seeded by how deep into the city it lies and what
 *   building stands there (hospitals, bases, metro and sewers hold more), and sheltered by its buildings.</li>
 *   <li><b>Regrowth.</b> While the outbreak is active a cleared cell grows back toward its count over about three
 *   days, deeper cells faster, never with a player close.</li>
 *   <li><b>Calls.</b> A party's district alert ({@link DistrictAlert}) past its thresholds sends a pack of 20 to 40,
 *   then a horde; both thresholds and sizes grow with the party. One horde per party at a time, then a rest. A cured
 *   city sends neither (sleepers and wanderers stay).</li>
 * </ul>
 */
final class CityHorde {
    /** Chunks looked at per player pass, and how far round each player the city is looked for. */
    static final int CLASSIFY_PER_PASS = 32, LOOK_CHUNKS = 12;
    /** Alert thresholds for a lone player (DistrictAlert's raw value, 0..10), and growth per extra party member. */
    static final float PACK_AT = 3.0f, HORDE_AT = 6.0f, PER_MEMBER = 0.25f;
    /** Pack and horde sizes for a lone player, and growth per extra member. */
    static final int PACK = 20, PACK_PER = 5, PACK_MAX = 40, HORDE = 150, HORDE_PER = 50;
    /** Ticks a party waits after a pack before another, and after a horde before the next (the rest). */
    static final int PACK_GAP = 1200, HORDE_REST = 6000;
    /** Ticks a district that called a horde waits before it may call another (N6). */
    static final int DISTRICT_COOLDOWN = 2400;
    /** Regrowth: share of a cell's base back per pass (every 100 ticks): full in about three days. */
    static final double REGROW_SHARE = 100.0 / (3 * 24000);

    private final HordeService.Instance in;
    private final ServerLevel level;
    private final LongOpenHashSet looked = new LongOpenHashSet();
    private final Map<UUID, Long> packAfter = new HashMap<>(), hordeAfter = new HashMap<>();
    private final Map<Long, Long> districtAfter = new HashMap<>();
    int packs, hordes;

    CityHorde(HordeService.Instance in) {
        this.in = in;
        this.level = in.level;
        for (int i = 0; i < in.city().cells(); i++) {
            long k = in.city().keyOf(i);
            int cx = CityField.cellX(k) * 2, cz = CityField.cellZ(k) * 2;
            // Cells already counted keep their numbers; their chunks needn't be looked at again.
            for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) looked.add(chunkKey(cx + a, cz + b));
        }
    }

    static long chunkKey(int cx, int cz) {
        return (long) cx << 32 | (cz & 0xFFFFFFFFL);
    }

    void tick(int tick, List<ServerPlayer> players) {
        if (tick % 20 == 3) look(players);
        if (tick % 100 == 41 && CityOutbreak.active(level.getServer())) regrow(players);
        if (tick % 20 == 11 && CityOutbreak.active(level.getServer())) calls(players);
    }

    /** Whether any player is within the city's pursuit reach (the horde runs only then). */
    boolean anyoneNear(List<ServerPlayer> players) {
        for (ServerPlayer p : players)
            if (in.city().withinReach(p.getX(), p.getZ(), in.director.tune.pursuitReach)) return true;
        return false;
    }

    // ---------------------------------------------------------------- finding the city

    private void look(List<ServerPlayer> players) {
        int budget = CLASSIFY_PER_PASS;
        for (ServerPlayer p : players) {
            int pcx = p.getBlockX() >> 4, pcz = p.getBlockZ() >> 4;
            for (int ring = 0; ring <= LOOK_CHUNKS && budget > 0; ring++)
                for (int dx = -ring; dx <= ring && budget > 0; dx++)
                    for (int dz = -ring; dz <= ring && budget > 0; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                        int cx = pcx + dx, cz = pcz + dz;
                        long ck = chunkKey(cx, cz);
                        if (looked.contains(ck) || !level.hasChunk(cx, cz)) continue;
                        looked.add(ck);
                        budget--;
                        int x = cx * 16 + 8, z = cz * 16 + 8;
                        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                        BlockPos at = new BlockPos(x, y, z);
                        if (!CityBiomes.city(level, at)) continue;
                        seed(at);
                    }
        }
    }

    /** Makes the cell round {@code at} a city cell (once), with its count and shelter. */
    private void seed(BlockPos at) {
        CityField f = in.city();
        long k = CityField.keyAt(at.getX(), at.getZ());
        if (f.isCity(k)) return;
        int cx = CityField.cellX(k), cz = CityField.cellZ(k);
        BlockPos centre = new BlockPos(cx * CityField.CELL + CityField.CELL / 2, at.getY(), cz * CityField.CELL + CityField.CELL / 2);
        CitySite site = CitySites.at(level, centre);
        double depth = Math.min(1, BloomSites.edge(level, centre) / 192.0);
        double mul = switch (site) {
            case HOSPITAL, MILITARY -> 1.4;
            case METRO, SEWER -> 1.3;
            case INDUSTRIAL -> 1.1;
            case NONE -> 0.8;
            default -> 1.0;
        };
        int base = (int) Math.round((10 + 30 * depth) * mul);
        float shelter = site.underground() ? 1f : site != CitySite.NONE ? 0.7f : 0.2f;
        f.addCell(cx, cz, shelter);
        f.setBase(k, base);
        f.add(k, base);
    }

    // ---------------------------------------------------------------- regrowth

    private void regrow(List<ServerPlayer> players) {
        double near2 = 128 * 128;
        in.city().regrow(REGROW_SHARE, k -> {
            // Deeper cells (the heart's side) come back faster.
            BlockPos c = new BlockPos(CityField.cellX(k) * CityField.CELL + 16, level.getSeaLevel(), CityField.cellZ(k) * CityField.CELL + 16);
            return 0.5 + Math.min(1, BloomSites.edge(level, c) / 192.0);
        }, k -> {
            double x = CityField.cellX(k) * CityField.CELL + 16, z = CityField.cellZ(k) * CityField.CELL + 16;
            for (ServerPlayer p : players) if (p.distanceToSqr(x, p.getY(), z) < near2) return true;
            return false;
        });
    }

    // ---------------------------------------------------------------- calls

    /** Players within 64 blocks of each other form a party. */
    static List<List<ServerPlayer>> parties(List<ServerPlayer> players) {
        List<List<ServerPlayer>> out = new ArrayList<>();
        boolean[] used = new boolean[players.size()];
        for (int i = 0; i < players.size(); i++) {
            if (used[i]) continue;
            List<ServerPlayer> party = new ArrayList<>();
            party.add(players.get(i));
            used[i] = true;
            for (int m = 0; m < party.size(); m++)
                for (int j = 0; j < players.size(); j++)
                    if (!used[j] && party.get(m).distanceToSqr(players.get(j)) < 64 * 64) {
                        used[j] = true;
                        party.add(players.get(j));
                    }
            out.add(party);
        }
        return out;
    }

    private void calls(List<ServerPlayer> players) {
        long now = level.getGameTime();
        for (List<ServerPlayer> party : parties(players)) {
            double x = 0, y = 0, z = 0;
            for (ServerPlayer p : party) { x += p.getX(); y += p.getY(); z += p.getZ(); }
            int n = party.size();
            x /= n; y /= n; z /= n;
            BlockPos at = BlockPos.containing(x, y, z);
            if (!in.city().withinReach(x, z, CityField.CELL)) continue;
            float alert = 0, playerAlert = 0;
            BlockPos loudest = at;
            for (ServerPlayer p : party) {
                alert = Math.max(alert, DistrictAlert.value(level, p.blockPosition()));
                float pa = DistrictAlert.playerValue(level, p.blockPosition());
                if (pa > playerAlert) { playerAlert = pa; loudest = p.blockPosition(); }
            }
            float scale = 1 + PER_MEMBER * (n - 1);
            // Called bodies sweep to where the noise came from and search there; they don't know where you are now (N6).
            net.minecraft.world.phys.Vec3 src = DistrictAlert.source(level, loudest);
            double sx = src != null ? src.x : x, sz = src != null ? src.z : z;
            long district = Math.floorDiv(loudest.getX(), 128) * 31L + Math.floorDiv(loudest.getZ(), 128);
            boolean night = HordeService.night(level);
            // A horde: only from what players did, only at night (by day the most a district sends is a pack, N9),
            // and a district rests a while after calling one.
            if (night && playerAlert >= HORDE_AT * scale && ready(hordeAfter, party, now) && districtAfter.getOrDefault(district, 0L) <= now) {
                int size = HORDE + HORDE_PER * (n - 1);
                in.director.call(sx, y, sz, size, true);
                in.director.city.noise(sx, sz, 192, 1f); // the city's crowd drifts toward it
                for (ServerPlayer p : party) { hordeAfter.put(p.getUUID(), now + HORDE_REST); packAfter.put(p.getUUID(), now + PACK_GAP); }
                districtAfter.put(district, now + DISTRICT_COOLDOWN);
                hordes++;
            } else if (alert >= PACK_AT * scale && ready(packAfter, party, now)) {
                int size = Math.min(PACK_MAX, PACK + PACK_PER * (n - 1));
                in.director.call(sx, y, sz, size, true);
                for (ServerPlayer p : party) packAfter.put(p.getUUID(), now + PACK_GAP);
                packs++;
            }
        }
    }

    private static boolean ready(Map<UUID, Long> after, List<ServerPlayer> party, long now) {
        for (ServerPlayer p : party) if (after.getOrDefault(p.getUUID(), 0L) > now) return false;
        return true;
    }
}
