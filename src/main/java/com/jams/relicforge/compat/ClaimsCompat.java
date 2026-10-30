package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Optional Open Parties and Claims support, for the season claim purge: the chunks one player has claimed, by
 * dimension. Read through OPAC's server API by reflection (OpenPACServerAPI.get(server).getServerClaimsManager()
 * .getPlayerInfo(uuid), then each level of getStream() down to ChunkPos), so Relicforge neither needs OPAC to build
 * nor to run. Null when OPAC isn't installed or its API couldn't be read (logged once).
 */
public final class ClaimsCompat {
    private ClaimsCompat() {}

    public static final String MODID = "openpartiesandclaims";
    private static final String API = "xaero.pac.common.server.api.OpenPACServerAPI";
    private static Boolean loaded;
    private static boolean warned;

    public static boolean loaded() {
        if (loaded == null) loaded = ModList.get() != null && ModList.get().isLoaded(MODID);
        return loaded;
    }

    /** Dimension id -> the chunks {@code player} claimed there (packed ChunkPos longs); null if it can't be read. */
    public static Map<String, Set<Long>> claimed(MinecraftServer server, UUID player) {
        if (!loaded()) return null;
        try {
            Object api = Class.forName(API).getMethod("get", MinecraftServer.class).invoke(null, server);
            Object manager = call(api, "getServerClaimsManager");
            Object info = manager.getClass().getMethod("getPlayerInfo", UUID.class).invoke(manager, player);
            Map<String, Set<Long>> out = new LinkedHashMap<>();
            if (info != null) walk(info, null, out, 0);
            return out;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            if (!warned) {
                warned = true;
                RelicForge.LOGGER.warn("[Relicforge] season: couldn't read Open Parties and Claims' claims", e);
            }
            return null;
        }
    }

    /**
     * Player info streams (dimension, claims) entries; dimension claims stream position lists; position lists stream
     * ChunkPos. Walked by shape rather than by type name, so a renamed interface between OPAC versions still reads.
     */
    private static void walk(Object o, String dim, Map<String, Set<Long>> out, int depth) throws ReflectiveOperationException {
        if (o == null || depth > 4) return;
        if (o instanceof ChunkPos c) {
            if (dim != null) out.computeIfAbsent(dim, k -> new HashSet<>()).add(c.toLong());
            return;
        }
        if (o instanceof Map.Entry<?, ?> e) {
            walk(e.getValue(), String.valueOf(e.getKey()), out, depth + 1);
            return;
        }
        Object s = call(o, "getStream");
        if (!(s instanceof Stream<?> stream)) return;
        for (java.util.Iterator<?> it = stream.iterator(); it.hasNext(); ) walk(it.next(), dim, out, depth + 1);
    }

    private static Object call(Object o, String name) throws ReflectiveOperationException {
        Method m = o.getClass().getMethod(name);
        m.setAccessible(true);
        return m.invoke(o);
    }
}
